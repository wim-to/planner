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
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.ui.Format
import to.wim.planner.watch.WatchCodec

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

    /** What [r]'s notification says under its title (also sent to the watch). */
    fun reminderText(ctx: Context, r: Reminder): String = when (r.kind) {
        ReminderKind.EVENT, ReminderKind.PLANNING -> if (r.allDay) ctx.getString(R.string.all_day) else Format.time(r.whenMs)
        ReminderKind.OVERDUE -> ctx.getString(R.string.notify_overdue_text, Format.dayMedium(Dates.dayOf(r.whenMs, java.time.ZoneId.systemDefault())))
        ReminderKind.DEADLINE -> ctx.getString(R.string.notify_deadline_text, if (r.allDay) Format.dayMedium(java.time.Instant.ofEpochMilli(r.whenMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) else Format.time(r.whenMs))
        ReminderKind.LONG_RUNNING -> ctx.resources.getQuantityString(R.plurals.notify_long_running_text, r.hours, r.hours)
        ReminderKind.BIRTHDAY -> {
            val zone = java.time.ZoneId.systemDefault()
            val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(zone), Dates.dayOf(r.whenMs, zone)).toInt()
            when {
                days <= 0 -> ctx.getString(R.string.today)
                days == 1 -> ctx.getString(R.string.group_tomorrow)
                else -> ctx.resources.getQuantityString(R.plurals.notify_birthday_in, days, days)
            }
        }
    }

    /** Android lets Planner show notifications here (switched on and, from Android 13, allowed). */
    fun canShow(ctx: Context): Boolean = canPost(ctx) && hasPermission(ctx)

    /**
     * Shows [r]; false when Android doesn't let Planner show notifications. [onWatch]: Planner's watch
     * app shows it itself (WatchSync.notice), so Android doesn't copy this one to the watch too.
     */
    fun showReminder(ctx: Context, r: Reminder, onWatch: Boolean = false): Boolean {
        if (!canPost(ctx)) return false
        val text = reminderText(ctx, r)
        val channel = when (r.kind) {
            ReminderKind.EVENT, ReminderKind.BIRTHDAY -> CH_EVENTS
            ReminderKind.LONG_RUNNING -> CH_TIMER_ALERT
            else -> CH_TASKS
        }
        // The status bar shows what it is about with the tab's icon: Kalender, Taken or Tijd.
        val icon = when (r.kind) {
            ReminderKind.EVENT, ReminderKind.BIRTHDAY -> R.drawable.ic_notify_event
            ReminderKind.LONG_RUNNING -> R.drawable.ic_notify_timer
            else -> R.drawable.ic_notify_task
        }
        val group = NotifyGroups.of(r.kind)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(icon)
            .ownIcon()
            .setGroup(group.key)
            .setContentTitle(r.title.ifBlank { ctx.getString(R.string.no_title) })
            .setContentText(text)
            .setWhen(r.whenMs)
            .setShowWhen(r.kind != ReminderKind.LONG_RUNNING && r.kind != ReminderKind.BIRTHDAY)
            .setCategory(if (r.kind == ReminderKind.EVENT) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openIntent(ctx, r.target, r.id.hashCode()))
            .setAutoCancel(true)
            // Without the watch app's own copy, Android copies this one to the watch ("Open on phone").
            .setLocalOnly(onWatch)
            // With it, swiping one away clears both.
            .extend(NotificationCompat.WearableExtender().setDismissalId(WatchCodec.dismissalId(r.id)))
            .build()
        if (!post(ctx, r.id.hashCode(), n)) return false
        // The kind's own bundle (#175): without a summary Android stacks every kind together.
        val label = when (group) {
            NotifyGroups.Group.EVENTS -> R.string.channel_events
            NotifyGroups.Group.BIRTHDAYS -> R.string.calendar_birthdays
            NotifyGroups.Group.TASKS -> R.string.channel_tasks
            NotifyGroups.Group.TIMER -> R.string.channel_timer_alert
        }
        val summary = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(icon)
            .ownIcon()
            .setContentTitle(ctx.getString(label))
            .setGroup(group.key)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(true)
            .setAutoCancel(true)
            .setLocalOnly(onWatch)
            .build()
        post(ctx, group.summaryId, summary)
        return true
    }

    /** What the running-timer notification shows. */
    data class TimerSpec(
        val entryId: String,
        val start: Long,
        val title: String,
        val problem: String?,
        val failed: Boolean,
        val stopOpensApp: Boolean,
        val color: Int?,
    )

    @Volatile var timer: TimerSpec? = null
        private set

    /**
     * The ongoing notification while a timer runs, laid out as in Time Tracker: "Project –
     * description" with the timer as its icon, the elapsed time ticking as 00:12:34, the project's colour and one Stop button;
     * a tap opens the timer. With [stopOpensApp] (a required description or field is empty) Stop
     * opens the timer in the app instead. Without a foreground service Android shows the colour
     * only as an accent and counts the time in the header ([timerNotification] with ticking = false).
     */
    fun showTimer(ctx: Context, e: TimeEntry, projectName: String?, problem: String? = null, stopOpensApp: Boolean = false, color: Int? = null) {
        if (!canPost(ctx)) return
        val spec = TimerSpec(
            entryId = e.id,
            start = e.start,
            title = TimerText.title(projectName, e.description, ctx.getString(R.string.time)),
            problem = problem,
            failed = problem != null && !stopOpensApp,
            stopOpensApp = stopOpensApp,
            color = color,
        )
        timer = spec
        // Time Tracker shows the timer from a foreground service: colourised, ticking every second.
        if (!TimerService.start(ctx)) post(ctx, TIMER_ID, timerNotification(ctx, spec, ticking = false))
    }

    /** The notification for [spec]: [ticking] when the service rewrites the elapsed time every second. */
    fun timerNotification(ctx: Context, spec: TimerSpec, ticking: Boolean): android.app.Notification {
        val stop = if (spec.stopOpensApp) openIntent(ctx, "time:${spec.entryId}", TIMER_ID + 2) else PendingIntent.getBroadcast(
            ctx,
            0,
            Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_STOP).putExtra(TimerReceiver.EXTRA_ENTRY, spec.entryId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val seconds = (System.currentTimeMillis() - spec.start) / 1000
        return NotificationCompat.Builder(ctx, CH_TIMER)
            .setSmallIcon(R.drawable.ic_notify_timer)
            .ownIcon()
            .setContentTitle(spec.title)
            .apply {
                if (ticking) {
                    setContentText(TimerText.text(seconds, spec.problem)).setShowWhen(false)
                } else {
                    // No service to redraw it: Android's own clock counts in the header.
                    setContentText(spec.problem.orEmpty()).setWhen(spec.start).setShowWhen(true).setUsesChronometer(!spec.failed)
                }
            }
            .setOngoing(true)
            // As Time Tracker: the running timer (project and description) also shows on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .apply { if (spec.color != null) setColor(spec.color).setColorized(true) }
            .setContentIntent(openIntent(ctx, "time:${spec.entryId}", TIMER_ID))
            .addAction(R.drawable.ic_w_stop, ctx.getString(if (spec.failed) R.string.action_retry else R.string.timer_stop), stop)
            .build()
    }

    fun hideTimer(ctx: Context) {
        timer = null
        TimerService.stop(ctx)
        NotificationManagerCompat.from(ctx).cancel(TIMER_ID)
    }

    private fun hasPermission(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun post(ctx: Context, id: Int, n: android.app.Notification): Boolean {
        if (!hasPermission(ctx)) return false
        return try {
            NotificationManagerCompat.from(ctx).notify(id, n)
            true
        } catch (_: SecurityException) {
            // The user took the permission away; nothing to show.
            false
        }
    }
}
