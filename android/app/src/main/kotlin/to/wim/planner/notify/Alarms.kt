package to.wim.planner.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.core.content.edit
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind

/**
 * Schedules the computed reminders as alarms (exact where the system allows it, else inexact)
 * and the periodic background refresh. The ids of scheduled alarms are kept in a device-only
 * file (not backed up) so a reschedule can cancel the ones that are gone.
 */
object Alarms {
    private const val PREFS = "planner_alarms"
    private const val KEY_IDS = "ids"
    /** Far above the ids WorkManager (used by Glance) hands out, which count up from 0. */
    const val REFRESH_JOB = 0x504C4E52
    /** A one-off refresh soon after a calendar changed elsewhere (push from the Planner server). */
    const val REFRESH_SOON_JOB = 0x504C4E53
    /** The shortest period Android allows; the system still groups it with other apps' work. */
    private const val REFRESH_MINUTES = 15L
    /** Several changes in a row (a moved series, a busy morning) become one load. */
    private const val SOON_DELAY_MS = 5_000L

    fun exactAllowed(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }

    private fun pending(ctx: Context, r: Reminder?, id: String): PendingIntent {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction("reminder:$id")
        if (r != null) i.putExtra(ReminderReceiver.EXTRA_REMINDER, encode(r))
        return PendingIntent.getBroadcast(ctx, id.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Replaces the scheduled alarms with [reminders]. */
    fun schedule(ctx: Context, reminders: List<Reminder>) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()
        val keep = reminders.take(64)
        val now = keep.map { it.id }.toSet()
        (old - now).forEach { am.cancel(pending(ctx, null, it)) }
        for (r in keep) {
            val pi = pending(ctx, r, r.id)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                try {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
                } catch (_: SecurityException) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
            }
        }
        prefs.edit { putStringSet(KEY_IDS, now) }
    }

    /** Every ~15 minutes with a network: sync, load, reschedule, refresh the widgets. */
    fun scheduleRefresh(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        // A job left from an older version with the old period is replaced once.
        val pending = js.getPendingJob(REFRESH_JOB)
        if (pending != null && pending.intervalMillis <= REFRESH_MINUTES * 60_000) return
        js.schedule(
            JobInfo.Builder(REFRESH_JOB, ComponentName(ctx, RefreshJob::class.java))
                .setPeriodic(REFRESH_MINUTES * 60_000)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build(),
        )
    }

    /**
     * One refresh a few seconds from now, once there is a network. Asking again before it ran
     * starts the wait over, so a burst of changes is loaded once.
     */
    fun refreshSoon(ctx: Context, toggl: Boolean = false) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        // A waiting refresh that already asks Toggl keeps asking it.
        val askToggl = toggl || js.getPendingJob(REFRESH_SOON_JOB)?.extras?.getBoolean(EXTRA_TOGGL) == true
        js.schedule(
            JobInfo.Builder(REFRESH_SOON_JOB, ComponentName(ctx, RefreshJob::class.java))
                .setMinimumLatency(SOON_DELAY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setExtras(PersistableBundle().apply { putBoolean(EXTRA_TOGGL, askToggl) })
                .build(),
        )
    }

    /** The refresh-soon job's extra: Toggl time changed, so ask Toggl at once. */
    const val EXTRA_TOGGL = "toggl"

    fun encode(r: Reminder): String = PlannerJson.encodeToString(Stored.serializer(), Stored(r.id, r.at, r.kind.name, r.title, r.whenMs, r.allDay, r.target, r.hours))

    fun decode(s: String?): Reminder? = s?.let { runCatching { PlannerJson.decodeFromString(Stored.serializer(), it) }.getOrNull() }?.let {
        Reminder(it.id, it.at, runCatching { ReminderKind.valueOf(it.kind) }.getOrDefault(ReminderKind.EVENT), it.title, it.whenMs, it.allDay, it.target, it.hours)
    }

    @kotlinx.serialization.Serializable
    private data class Stored(val id: String, val at: Long, val kind: String, val title: String, val whenMs: Long, val allDay: Boolean, val target: String, val hours: Int)
}
