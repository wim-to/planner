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
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchNotice

/**
 * The phone's reminders as the watch's own notifications (Wim, 2026-12-07): a tap opens the
 * appointment or task in the watch app instead of "Open on phone". The manifest turns Android's
 * copy of the phone's notifications off, so each reminder shows once; swiping it away here also
 * clears it on the phone (the same dismissal id).
 */
object Notices {
    private const val CH_EVENTS = "events"
    private const val CH_TASKS = "tasks"
    private const val CH_TIMER_ALERT = "timer_alert"

    fun show(context: Context, n: WatchNotice) {
        val app = context.applicationContext
        if (ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = NotificationManagerCompat.from(app)
        // Channel names in the phone app's language, as the rest of the watch.
        val words = PhoneLook.context(app, WatchStore.current(app))
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CH_EVENTS, words.getString(R.string.channel_events), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TASKS, words.getString(R.string.channel_tasks), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TIMER_ALERT, words.getString(R.string.channel_timer_alert), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
        val (channel, icon) = when (n.kind) {
            WatchNotice.EVENT, WatchNotice.BIRTHDAY -> CH_EVENTS to R.drawable.ic_notify_event
            WatchNotice.TIMER -> CH_TIMER_ALERT to R.drawable.ic_notify_timer
            else -> CH_TASKS to R.drawable.ic_notify_task
        }
        val code = n.id.hashCode()
        val open = Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.NOTICE + n.target)
            .setAction("notice:${n.id}")
        val notification = NotificationCompat.Builder(app, channel)
            .setSmallIcon(icon)
            .setContentTitle(n.title.ifBlank { words.getString(R.string.no_title) })
            .setContentText(n.text)
            .setWhen(n.whenMs)
            .setShowWhen(n.showWhen)
            .setCategory(if (n.kind == WatchNotice.EVENT) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(PendingIntent.getActivity(app, code, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .extend(NotificationCompat.WearableExtender().setDismissalId(WatchCodec.dismissalId(n.id)))
            .build()
        runCatching { manager.notify(code, notification) }
    }
}
