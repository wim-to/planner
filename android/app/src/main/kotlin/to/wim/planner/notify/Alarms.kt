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
import to.wim.planner.data.model.Reminders
import java.time.LocalDate
import java.time.ZoneId

/**
 * Schedules the computed reminders as alarms (exact where the system allows it, else inexact)
 * and the periodic background refresh. The ids of scheduled alarms are kept in a device-only
 * file (not backed up) so a reschedule can cancel the ones that are gone.
 */
object Alarms {
    private const val PREFS = "planner_alarms"
    private const val KEY_IDS = "ids"
    /** Shown notifications as "<id>\t<time>", so one that comes late is shown once ([Reminders.build]). */
    private const val KEY_FIRED = "fired"
    private const val FIRED_KEEP_MS = 3 * 24 * 60 * 60_000L

    /**
     * The ids of the notifications shown lately, with the time from which on they are known
     * ([Reminders.firedSince]). The very first time that time is [now]: what the version before
     * showed is unknown, so nothing that passed before comes late.
     */
    fun fired(ctx: Context, now: Long = System.currentTimeMillis()): Pair<Set<String>, Long> {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getStringSet(KEY_FIRED, null)
        val kept = Reminders.startFired(raw, now)
        if (raw == null) prefs.edit { putStringSet(KEY_FIRED, kept) }
        return Reminders.firedIds(kept) to Reminders.firedSince(kept)
    }

    /** When the reminders were last planned and the phone was last off ([Reminders.markRun]). */
    private const val KEY_RUN = "run"

    /** Notes that the reminders are planned at [now], [loaded]: on data loaded since the start; returns when the phone was last off. */
    fun gap(ctx: Context, loaded: Boolean, now: Long = System.currentTimeMillis()): Reminders.Gap? {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val kept = Reminders.markRun(prefs.getString(KEY_RUN, null), now, now - android.os.SystemClock.elapsedRealtime(), loaded)
        prefs.edit { putString(KEY_RUN, kept) }
        return Reminders.gapOf(kept)
    }

    /** Notes that [id] was shown; entries older than a few days are dropped. */
    fun markFired(ctx: Context, id: String, now: Long = System.currentTimeMillis()) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val kept = prefs.getStringSet(KEY_FIRED, emptySet()).orEmpty().filter {
            val at = it.substringAfter('\t', "").toLongOrNull() ?: 0
            now - at < FIRED_KEEP_MS && it.substringBefore('\t') != id
        }
        prefs.edit { putStringSet(KEY_FIRED, (kept + "$id\t$now").toSet()) }
    }
    /** Snoozed reminders as "<id>\t<due>\t<reminder>", so a restart or a stop doesn't lose them ([to.wim.planner.data.model.NotifyRestore]). */
    private const val KEY_SNOOZED = "snoozed"
    /** Reminder notifications that show as "<id>\t<shown at>\t<reminder>\t<bundle>", to bring back after a restart, a stop or a crash. */
    private const val KEY_SHOWING = "showing"
    private val lock = Any()
    private val scheduleLock = Any()

    /** A reminder kept with its time (due for a snooze, shown for one that shows) and, for one that shows, its bundle ([NotifyGroups.keyFor]). */
    data class Kept(val reminder: Reminder, val time: Long, val bundle: String? = null)

    private fun read(ctx: Context, key: String): List<Kept> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(key, emptySet()).orEmpty().mapNotNull { line ->
            val p = line.split('\t', limit = 4)
            if (p.size < 3) return@mapNotNull null
            val time = p[1].toLongOrNull() ?: return@mapNotNull null
            decode(p[2])?.let { Kept(it, time, p.getOrNull(3)) }
        }

    private fun write(ctx: Context, key: String, list: List<Kept>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putStringSet(key, list.mapTo(HashSet()) { "${it.reminder.id}\t${it.time}\t${encode(it.reminder)}" + it.bundle?.let { b -> "\t$b" }.orEmpty() })
        }
    }

    private fun change(ctx: Context, key: String, block: (List<Kept>) -> List<Kept>) = synchronized(lock) {
        val old = read(ctx, key)
        val new = block(old)
        if (new != old) write(ctx, key, new)
    }

    /** The snoozed reminders, each with when it is due. */
    fun snoozed(ctx: Context): List<Kept> = synchronized(lock) { read(ctx, KEY_SNOOZED) }

    /** Snoozes [r] until [at]: kept, and its alarm set ([setSnooze]). */
    fun snooze(ctx: Context, r: Reminder, at: Long) {
        change(ctx, KEY_SNOOZED) { list -> list.filter { it.reminder.id != r.id } + Kept(r, at) }
        setSnooze(ctx, r, at)
    }

    /** The snooze of [id] went off (or is no longer needed). */
    fun unsnooze(ctx: Context, id: String) = change(ctx, KEY_SNOOZED) { list -> list.filter { it.reminder.id != id } }

    /** The snooze of [id] is no longer needed: its alarm goes too. */
    fun dropSnooze(ctx: Context, id: String) {
        unsnooze(ctx, id)
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(SNOOZE_PREFIX + id)
        ctx.getSystemService(AlarmManager::class.java)
            ?.cancel(PendingIntent.getBroadcast(ctx, (SNOOZE_PREFIX + id).hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    /** The alarm that shows [r] again at [at], through [ReminderReceiver]; its own action, so rescheduling the regular alarms never cancels it. */
    private fun setSnooze(ctx: Context, r: Reminder, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val i = Intent(ctx, ReminderReceiver::class.java)
            .setAction(SNOOZE_PREFIX + r.id)
            .putExtra(ReminderReceiver.EXTRA_REMINDER, encode(r))
        val pi = PendingIntent.getBroadcast(ctx, (SNOOZE_PREFIX + r.id).hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val exact = (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) &&
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }.isSuccess
        if (!exact) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** The action of a snooze's alarm: this and the reminder's id. */
    const val SNOOZE_PREFIX = "snooze:"

    /** [r]'s notification shows in [bundle] (since [now], or since it first showed when it comes back). */
    fun showing(ctx: Context, r: Reminder, bundle: String, now: Long = System.currentTimeMillis()) =
        change(ctx, KEY_SHOWING) { list ->
            val since = list.firstOrNull { it.reminder.id == r.id }?.time ?: now
            list.filter { it.reminder.id != r.id } + Kept(r, since, bundle)
        }

    /** The reminder notification [id] ([Reminder.id]'s hash) is gone: swiped away, tapped, answered or replaced. */
    fun gone(ctx: Context, id: Int) = change(ctx, KEY_SHOWING) { list -> list.filter { it.reminder.id.hashCode() != id } }

    /** The reminder notifications that showed and were not taken away, each with when it first showed. */
    fun shown(ctx: Context): List<Kept> = synchronized(lock) { read(ctx, KEY_SHOWING) }

    /** Keeps only [keep] of the shown ones. */
    fun keepShown(ctx: Context, keep: (Kept) -> Boolean) = change(ctx, KEY_SHOWING) { list -> list.filter(keep) }

    /** Signing out: the snoozes and the reminders to come belong to the account that leaves. */
    fun forget(ctx: Context) {
        snoozed(ctx).forEach { dropSnooze(ctx, it.reminder.id) }
        change(ctx, KEY_SHOWING) { emptyList() }
        schedule(ctx, emptyList())
    }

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
        // One at a time: two runs that read the same old ids could each cancel only part of them.
        synchronized(scheduleLock) { scheduleNow(ctx, reminders) }
    }

    private fun scheduleNow(ctx: Context, reminders: List<Reminder>) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()
        val keep = reminders.sortedBy { it.at }.take(Reminders.MAX_ALARMS)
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
        // Also just after midnight: the widgets then show the new day, on a phone without a network too.
        val zone = ZoneId.systemDefault()
        val midnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        renew(ctx, am, minOf(Reminders.renewAt(keep, reminders.size, System.currentTimeMillis()), midnight + 60_000))
        // Snoozes again: Android forgets every alarm on a restart and when Planner is stopped.
        val time = System.currentTimeMillis()
        snoozed(ctx).forEach { setSnooze(ctx, it.reminder, to.wim.planner.data.model.NotifyRestore.snoozeAt(it.time, time)) }
    }

    /**
     * Plans the reminders again at [at] from the stored data ([ClockReceiver.ACTION_RENEW]): the
     * alarms reach only two days and 64 ahead, and the refresh that renews them needs a network and
     * can wait for hours in Doze. Without it a phone offline for days ran out of reminders.
     */
    private fun renew(ctx: Context, am: AlarmManager, at: Long) {
        val pi = PendingIntent.getBroadcast(
            ctx,
            RENEW_REQUEST,
            Intent(ctx, ClockReceiver::class.java).setAction(ClockReceiver.ACTION_RENEW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private const val RENEW_REQUEST = 0x504C4E57

    /**
     * Redraws the widgets when a timer that started at [start] reaches its first hour (the widget's
     * Chronometer writes mm:ss until then, [to.wim.planner.widget.WidgetClock]); null or a timer
     * past its hour cancels it. Replaces the timer service's tick (issue #217).
     */
    fun widgetHour(ctx: Context, start: Long?, now: Long = System.currentTimeMillis()) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx,
            WIDGET_HOUR_REQUEST,
            Intent(ctx, ClockReceiver::class.java).setAction(ClockReceiver.ACTION_WIDGET_HOUR),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = start?.plus(60 * 60_000L)
        if (at == null || at <= now) {
            am.cancel(pi)
            return
        }
        val exact = (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) &&
            runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC, at, pi) }.isSuccess
        if (!exact) am.setAndAllowWhileIdle(AlarmManager.RTC, at, pi)
    }

    private const val WIDGET_HOUR_REQUEST = 0x504C4E48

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
     * One refresh now, once there is a network. On Android 12 and later it is an expedited job:
     * those start at once, also for an app Android ranks as rarely used, where an ordinary job can
     * wait for hours (Wim, 2026-12-05: the widget stayed behind). Where that isn't possible (older
     * Android, or the day's quota for expedited jobs used up) an ordinary job a few seconds from now.
     * A refresh already running is not stopped: it runs once more when done ([RefreshGate]).
     */
    fun refreshSoon(ctx: Context, toggl: Boolean = false) {
        if (!Background.gate.request(toggl)) return
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        // A waiting refresh that already asks Toggl keeps asking it.
        val askToggl = toggl || js.getPendingJob(REFRESH_SOON_JOB)?.extras?.getBoolean(EXTRA_TOGGL) == true
        fun builder() = JobInfo.Builder(REFRESH_SOON_JOB, ComponentName(ctx, RefreshJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setExtras(PersistableBundle().apply { putBoolean(EXTRA_TOGGL, askToggl) })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val ok = runCatching { js.schedule(builder().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS }.getOrDefault(false)
            if (ok) return
        }
        js.schedule(builder().setMinimumLatency(SOON_DELAY_MS).build())
    }

    /** The refresh-soon job's extra: Toggl time changed, so ask Toggl at once. */
    const val EXTRA_TOGGL = "toggl"

    fun encode(r: Reminder): String = PlannerJson.encodeToString(Stored.serializer(), stored(r))

    fun decode(s: String?): Reminder? = s?.let { runCatching { PlannerJson.decodeFromString(Stored.serializer(), it) }.getOrNull() }?.let(::reminder)

    private fun stored(r: Reminder): Stored = Stored(r.id, r.at, r.kind.name, r.title, r.whenMs, r.allDay, r.target, r.hours, r.detail, r.group, r.parts.map(::stored))

    private fun reminder(it: Stored): Reminder =
        Reminder(it.id, it.at, runCatching { ReminderKind.valueOf(it.kind) }.getOrDefault(ReminderKind.EVENT), it.title, it.whenMs, it.allDay, it.target, it.hours, it.detail, it.group, it.parts.map(::reminder))

    @kotlinx.serialization.Serializable
    private data class Stored(
        val id: String,
        val at: Long,
        val kind: String,
        val title: String,
        val whenMs: Long,
        val allDay: Boolean,
        val target: String,
        val hours: Int,
        val detail: String = "",
        val group: String = "",
        val parts: List<Stored> = emptyList(),
    )
}
