package to.wim.planner.wear

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.AtomicFile
import androidx.core.content.edit
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import to.wim.planner.watch.ReminderRules
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchReminder
import to.wim.planner.watch.WatchReminders
import to.wim.planner.watch.WatchScheduled

/**
 * The watch's own alarms for the phone's coming reminders (Wim, 2026-12-12), so they also come
 * while the phone is out of reach. The phone hands the list over ([WatchCodec.REMINDERS_PATH]);
 * the watch sets an alarm for each and tells the phone which ones it has
 * ([WatchCodec.SCHEDULED_PATH]), so the phone keeps those off the watch. When the phone is in reach
 * its reminder comes too: [Notices.show] lets each through once ([ReminderRules]).
 */
object WatchAlarms {
    private const val FILE = "reminders.json"
    private const val PREFS = "planner_watch_alarms"
    private const val KEY_IDS = "ids"
    const val EXTRA_ID = "id"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * The phone's list comes in on the listener's thread while an alarm can go off on the main
     * thread: one at a time, so an alarm never reads a list that is half written.
     */
    private val lock = Any()

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.filesDir, FILE))

    /**
     * The phone's list came in: keep it and set the alarms again. A reminder that is due but hasn't
     * gone off here yet stays ([ReminderRules.merge]), so its alarm isn't cancelled.
     */
    fun receive(context: Context, bytes: ByteArray, now: Long = System.currentTimeMillis()) {
        val incoming = WatchCodec.reminders(bytes) ?: return
        val app = context.applicationContext
        synchronized(lock) {
            val kept = incoming.copy(list = ReminderRules.merge(stored(app), incoming.list, now))
            // Written aside and then swapped in: a failed write leaves the last list as it was.
            val f = file(app)
            val out = runCatching { f.startWrite() }.getOrNull()
            if (out != null) {
                runCatching { out.write(WatchCodec.encode(kept)) }
                    .onSuccess { f.finishWrite(out) }
                    .onFailure { f.failWrite(out) }
            }
            scheduleLocked(app, now)
        }
    }

    /** Forgets every reminder, also one that is due now (signed out on the phone). */
    fun clear(context: Context, now: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        synchronized(lock) {
            file(app).delete()
            scheduleLocked(app, now)
        }
    }

    /** The last list the phone sent; empty before the first. */
    fun stored(context: Context): List<WatchReminder> {
        return runCatching { WatchCodec.reminders(file(context).readFully()) }.getOrNull()?.list.orEmpty()
    }

    /**
     * Sets an alarm for every reminder still ahead and cancels the ones that are gone. Without
     * notifications allowed here there are none: the phone's own then come through, as before.
     */
    fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        synchronized(lock) { scheduleLocked(context, now) }
    }

    private fun scheduleLocked(context: Context, now: Long) {
        val app = context.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val due = if (Notices.canShow(app)) ReminderRules.due(stored(app), now, { Notices.shownFor(app, it) }) { Notices.shownAt(app, it) } else emptyList()
        val ids = due.map { it.notice.id }.toSet()
        (prefs.getStringSet(KEY_IDS, emptySet()).orEmpty() - ids).forEach { am.cancel(pending(app, it)) }
        for (r in due) {
            val pi = pending(app, r.notice.id)
            val exact = (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) &&
                runCatching { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi) }.isSuccess
            // Without the exact alarm permission Android may bring it a few minutes late.
            if (!exact) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
        }
        prefs.edit { putStringSet(KEY_IDS, ids) }
        // With the parts of each combined one: the phone may combine the same moment differently.
        tellPhone(app, ids + due.flatMap { it.notice.parts })
    }

    /**
     * The alarm for [id] went off: show it, unless it was already shown or is gone from the list,
     * and every other one whose moment has come and that Android held back ([ReminderRules.toShow]).
     */
    fun fire(context: Context, id: String, now: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val due = synchronized(lock) {
            val list = stored(app)
            if (list.none { it.notice.id == id }) return
            ReminderRules.toShow(list, now, { Notices.shownFor(app, it) }) { Notices.shownAt(app, it) }
        }
        // One that fails to show doesn't keep the others back.
        due.forEach { runCatching { Notices.showOwn(app, it, now) } }
    }

    private fun pending(context: Context, id: String): PendingIntent {
        val i = Intent(context, ReminderAlarmReceiver::class.java).setAction("reminder:$id").putExtra(EXTRA_ID, id)
        return PendingIntent.getBroadcast(context, id.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Which reminders this watch shows itself, on the Data Layer for the phone (sent when they meet). */
    private fun tellPhone(context: Context, ids: Set<String>) {
        val request = PutDataRequest.create(WatchCodec.SCHEDULED_PATH)
            .setData(WatchCodec.encode(WatchScheduled(ids.sorted())))
            .setUrgent()
        // Nothing changed: the Data Layer sends nothing. No Play services: the phone's own come through.
        scope.launch { runCatching { Wearable.getDataClient(context).putDataItem(request).await() } }
    }
}

/** A reminder's alarm on the watch went off. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(WatchAlarms.EXTRA_ID) ?: return
        WatchAlarms.fire(context, id)
    }
}

/** After the watch restarts or the app is updated, Android has dropped the alarms: set them again. */
class WatchBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        WatchAlarms.schedule(context)
        // The ongoing timer's notification, the tiles and the complications too.
        Surfaces.update(context)
    }
}
