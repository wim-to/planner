package to.wim.planner.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import to.wim.planner.MainActivity
import to.wim.planner.R
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.ui.Format

/** Channels and the notifications Planner shows (spec section 6, "Meldingen"). */
object Notifications {
    const val CH_EVENTS = "events"
    const val CH_TASKS = "tasks"
    const val CH_TIMER = "timer"
    const val CH_TIMER_ALERT = "timer_alert"
    const val TIMER_ID = 1
    const val EXTRA_OPEN = "open"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_EVENTS, ctx.getString(R.string.channel_events), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TASKS, ctx.getString(R.string.channel_tasks), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TIMER, ctx.getString(R.string.channel_timer), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
                NotificationChannel(CH_TIMER_ALERT, ctx.getString(R.string.channel_timer_alert), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /** Opens the app at [target] ("event:<key>", "task:<id>", "time:<id>", "new:…"). */
    fun openIntent(ctx: Context, target: String?, request: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (target != null) i.putExtra(EXTRA_OPEN, target).setAction("open:$target")
        return PendingIntent.getActivity(ctx, request, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun canPost(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun showReminder(ctx: Context, r: Reminder) {
        if (!canPost(ctx)) return
        val text = when (r.kind) {
            ReminderKind.EVENT, ReminderKind.PLANNING -> if (r.allDay) ctx.getString(R.string.all_day) else Format.time(r.whenMs)
            ReminderKind.DEADLINE -> ctx.getString(R.string.notify_deadline_text, if (r.allDay) Format.dayMedium(java.time.Instant.ofEpochMilli(r.whenMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) else Format.time(r.whenMs))
            ReminderKind.LONG_RUNNING -> ctx.resources.getQuantityString(R.plurals.notify_long_running_text, r.hours, r.hours)
        }
        val channel = when (r.kind) {
            ReminderKind.EVENT -> CH_EVENTS
            ReminderKind.LONG_RUNNING -> CH_TIMER_ALERT
            else -> CH_TASKS
        }
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(r.title.ifBlank { ctx.getString(R.string.no_title) })
            .setContentText(text)
            .setWhen(r.whenMs)
            .setShowWhen(r.kind != ReminderKind.LONG_RUNNING)
            .setCategory(if (r.kind == ReminderKind.EVENT) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openIntent(ctx, r.target, r.id.hashCode()))
            .setAutoCancel(true)
            .build()
        post(ctx, r.id.hashCode(), n)
    }

    /**
     * The ongoing notification while a timer runs: live elapsed time, Stop and Open. With
     * [stopOpensApp] (a required description is empty) Stop opens the timer in the app instead.
     * [color] is the project's colour (accent of the notification).
     */
    fun showTimer(ctx: Context, e: TimeEntry, projectName: String?, problem: String? = null, stopOpensApp: Boolean = false, color: Int? = null) {
        val failed = problem != null && !stopOpensApp
        if (!canPost(ctx)) return
        val stop = if (stopOpensApp) openIntent(ctx, "time:${e.id}", TIMER_ID + 2) else PendingIntent.getBroadcast(
            ctx,
            0,
            Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_STOP).putExtra(TimerReceiver.EXTRA_ENTRY, e.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CH_TIMER)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(e.description.ifBlank { projectName ?: ctx.getString(R.string.time) })
            .setContentText(problem ?: projectName.orEmpty())
            .setWhen(e.start)
            .setUsesChronometer(!failed)
            .setShowWhen(true)
            .setOngoing(true)
            // As Time Tracker: the running timer (project and description) also shows on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .apply { if (color != null) setColor(color) }
            .setContentIntent(openIntent(ctx, "time:${e.id}", TIMER_ID))
            .addAction(0, ctx.getString(if (failed) R.string.action_retry else R.string.timer_stop), stop)
            .addAction(0, ctx.getString(R.string.action_open), openIntent(ctx, "time:${e.id}", TIMER_ID + 1))
            .build()
        post(ctx, TIMER_ID, n)
    }

    fun hideTimer(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(TIMER_ID)

    private fun post(ctx: Context, id: Int, n: android.app.Notification) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
            // The user took the permission away; nothing to show.
        }
    }
}
