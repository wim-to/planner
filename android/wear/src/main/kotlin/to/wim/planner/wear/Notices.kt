package to.wim.planner.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.wearable.Wearable
import androidx.core.content.edit
import to.wim.planner.watch.ReminderRules
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchNotice
import to.wim.planner.watch.WatchReminder

/**
 * The phone's reminders as the watch's own notifications (Wim, 2026-12-07): a tap opens the
 * appointment or task in the watch app instead of "Open on phone". The phone sends them only while
 * this watch declares [WatchCodec.WATCH_CAPABILITY] ([advertise]: notifications allowed here) and
 * then keeps its own copy off the watch, so each reminder shows once; without it Android copies the
 * phone's notification as before. Swiping it away here also clears it on the phone (the same
 * dismissal id). The watch also has its own alarm for each coming reminder ([WatchAlarms]), so they
 * come while the phone is out of reach; whichever comes first shows, the other is left out.
 */
object Notices {
    private const val CH_EVENTS = "events"
    private const val CH_TASKS = "tasks"
    private const val CH_ROUTINES = "routines"
    private const val CH_TIMER_ALERT = "timer_alert"

    /** Notifications are allowed for Planner on this watch. */
    fun canShow(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * Tells the phone whether to send reminders here: declares [WatchCodec.WATCH_CAPABILITY] while
     * [canShow], takes it away when not. Called when the app opens and when a reminder comes in.
     */
    suspend fun advertise(context: Context) {
        val client = Wearable.getCapabilityClient(context.applicationContext)
        // Adding one that is there, or removing one that isn't, only fails: nothing to do then.
        runCatching {
            if (canShow(context)) client.addLocalCapability(WatchCodec.WATCH_CAPABILITY).await()
            else client.removeLocalCapability(WatchCodec.WATCH_CAPABILITY).await()
        }
    }

    private const val SHOWN = "planner_notices_shown"
    private const val SHOWN_KEEP_MS = 3 * 24 * 60 * 60_000L

    /** When the reminder [id] last showed here (from the phone or the watch's own alarm); null: not lately. */
    fun shownAt(context: Context, id: String): Long? =
        context.getSharedPreferences(SHOWN, Context.MODE_PRIVATE).getLong(id, 0).takeIf { it > 0 }

    private fun markShown(context: Context, id: String, now: Long) {
        val prefs = context.getSharedPreferences(SHOWN, Context.MODE_PRIVATE)
        prefs.edit {
            prefs.all.forEach { (key, value) -> if (value !is Long || now - value > SHOWN_KEEP_MS) remove(key) }
            putLong(id, now)
        }
    }

    /**
     * The phone sent [n]: show it, unless the watch's own alarm just did. False when notifications
     * are not allowed here (the phone's own copy is then needed).
     */
    fun show(context: Context, n: WatchNotice, now: Long = System.currentTimeMillis()): Boolean {
        val app = context.applicationContext
        if (!canShow(app)) return false
        synchronized(this) {
            if (!ReminderRules.showFromPhone(now, shownAt(app, n.id))) return true
            return post(app, n).also { if (it) markShown(app, n.id, now) }
        }
    }

    /** The watch's own alarm for [r] went off: show it, unless the phone's copy already came. */
    fun showOwn(context: Context, r: WatchReminder, now: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        if (!canShow(app)) return
        synchronized(this) {
            if (!ReminderRules.showOwn(r.at, now, shownAt(app, r.notice.id))) return
            if (post(app, r.notice)) markShown(app, r.notice.id, now)
        }
    }

    private fun post(app: Context, n: WatchNotice): Boolean {
        val manager = NotificationManagerCompat.from(app)
        // Channel names in the phone app's language, as the rest of the watch.
        val words = PhoneLook.context(app, WatchStore.current(app))
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CH_EVENTS, words.getString(R.string.channel_events), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TASKS, words.getString(R.string.channel_tasks), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_ROUTINES, words.getString(R.string.channel_routines), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TIMER_ALERT, words.getString(R.string.channel_timer_alert), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
        val (channel, icon) = when (n.kind) {
            WatchNotice.EVENT, WatchNotice.BIRTHDAY -> CH_EVENTS to R.drawable.ic_notify_event
            WatchNotice.TIMER -> CH_TIMER_ALERT to R.drawable.ic_notify_timer
            WatchNotice.ROUTINE -> CH_ROUTINES to R.drawable.ic_notify_routine
            else -> CH_TASKS to R.drawable.ic_notify_task
        }
        val code = n.id.hashCode()
        val open = Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.NOTICE + n.target)
            .setAction("notice:${n.id}")
        val notification = NotificationCompat.Builder(app, channel)
            .setSmallIcon(icon)
            // Android 17 shows the app icon on a notification; this one keeps its own (as the phone).
            .apply { if (android.os.Build.VERSION.SDK_INT >= 37) addExtras(android.os.Bundle().apply { putBoolean(android.app.Notification.EXTRA_PREFER_SMALL_ICON, true) }) }
            .setContentTitle(n.title.ifBlank { words.getString(R.string.no_title) })
            .setContentText(n.text)
            .setWhen(n.whenMs)
            .setShowWhen(n.showWhen)
            .setCategory(if (n.kind == WatchNotice.EVENT) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(PendingIntent.getActivity(app, code, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .extend(NotificationCompat.WearableExtender().setDismissalId(WatchCodec.dismissalId(n.id)))
            // What it reminds of, so a later "Blijven herinneren" reminder can take its place.
            .addExtras(android.os.Bundle().apply { putStringArray(EXTRA_PARTS, ReminderRules.ids(n).toTypedArray()) })
            .build()
        return try {
            manager.notify(code, notification)
            clearReplaced(app, code, ReminderRules.ids(n))
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private const val EXTRA_PARTS = "to.wim.planner.parts"

    /**
     * "Blijven herinneren" reminds of a routine again every 30 minutes: the earlier notification of
     * the same moment goes once the new one shows ([ReminderRules.replaces], as on the phone).
     */
    private fun clearReplaced(app: Context, code: Int, ids: List<String>) {
        if (ids.none { ReminderRules.routineMoment(it) != null }) return
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.activeNotifications
                .filter { it.id != code && it.tag == null }
                .filter { ReminderRules.replaces(ids, it.notification.extras.getStringArray(EXTRA_PARTS)?.toList().orEmpty()) }
                .forEach { nm.cancel(it.id) }
        }
    }
}
