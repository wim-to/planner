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
import to.wim.planner.data.model.QuickAction
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.ui.Format
import to.wim.planner.watch.ReminderRules
import to.wim.planner.watch.WatchCodec

/** Channels and the notifications Planner shows (spec section 6, "Meldingen"). */
object Notifications {
    const val CH_EVENTS = "events"
    const val CH_TASKS = "tasks"
    /** Routines' own channel and icon (Wim, 2026-12-14); they stay in the tasks bundle ([NotifyGroups]). */
    const val CH_ROUTINES = "routines"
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
                NotificationChannel(CH_ROUTINES, ctx.getString(R.string.channel_routines), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TIMER, ctx.getString(R.string.channel_timer), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
                NotificationChannel(CH_TIMER_ALERT, ctx.getString(R.string.channel_timer_alert), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /** The notification to take away when the app opens (a quick action that opens the app). */
    const val EXTRA_CANCEL = "cancel"

    /** A reminder notification's extra: the reminder ids it is about ([to.wim.planner.data.model.Reminders.partIds]). */
    const val EXTRA_PARTS = "to.wim.planner.parts"

    /** A reminder notification's tap: the notification [Reminder.id]'s hash, which then doesn't come back after a restart. */
    const val EXTRA_TAPPED = "tapped"

    /**
     * Opens the app at [target] ("event:<key>", "task:<id>", "time:<id>", "new:…"); [cancel]: a
     * notification it clears; [tapped]: the reminder notification this is the tap of.
     */
    fun openIntent(ctx: Context, target: String?, request: Int, cancel: Int? = null, tapped: Int? = null, dismiss: List<String> = emptyList()): PendingIntent {
        val i = MainActivity.tap(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (target != null) i.putExtra(EXTRA_OPEN, target).setAction(if (cancel != null) "plan:$target" else "open:$target")
        if (cancel != null) i.putExtra(EXTRA_CANCEL, cancel)
        if (tapped != null) i.putExtra(EXTRA_TAPPED, tapped)
        // The watch's copy goes when this one is tapped or opened by a button.
        if (dismiss.isNotEmpty()) i.putExtra(EXTRA_DISMISS, dismiss.toTypedArray())
        return PendingIntent.getActivity(ctx, request, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun canPost(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /**
     * What [r]'s notification says under its title (also sent to the watch). [now]: when it shows;
     * a birthday counts the days from then (the watch's list is written ahead, for [Reminder.at]).
     */
    fun reminderText(context: Context, r: Reminder, now: Long = System.currentTimeMillis()): String {
        val ctx = context.inAppLanguage()
        return reminderTextIn(ctx, r, now)
    }

    /**
     * The title of [r]'s notification: its own, or for reminders of the same moment combined
     * ([to.wim.planner.data.model.Reminders.combine]) how many with the project or category: "3 taken · Werk".
     */
    fun reminderTitle(context: Context, r: Reminder): String {
        if (!r.combined) return r.title
        val res = context.inAppLanguage().resources
        val n = r.parts.size
        return when {
            !r.routinesGroup -> res.getQuantityString(R.plurals.notify_group_tasks, n, n, r.title)
            r.title.isBlank() -> res.getQuantityString(R.plurals.notify_group_routines_plain, n, n)
            else -> res.getQuantityString(R.plurals.notify_group_routines, n, n, r.title)
        }
    }

    /** A combined reminder's lines: each part's title with what its own notification says. */
    private fun lines(ctx: Context, r: Reminder, now: Long): List<String> =
        r.parts.map { p -> "${p.title.ifBlank { ctx.getString(R.string.no_title) }} · ${reminderTextIn(ctx, p, now)}" }

    private fun reminderTextIn(ctx: Context, r: Reminder, now: Long = System.currentTimeMillis()): String = if (r.combined) {
        r.parts.joinToString(", ") { it.title.ifBlank { ctx.getString(R.string.no_title) } }
    } else when (r.kind) {
        ReminderKind.EVENT, ReminderKind.PLANNING -> if (r.allDay) ctx.getString(R.string.all_day) else Format.time(r.whenMs)
        ReminderKind.OVERDUE -> ctx.getString(R.string.notify_overdue_text, Format.dayMedium(Dates.dayOf(r.whenMs, java.time.ZoneId.systemDefault())))
        ReminderKind.DEADLINE -> ctx.getString(R.string.notify_deadline_text, if (r.allDay) Format.dayMedium(java.time.Instant.ofEpochMilli(r.whenMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) else Format.time(r.whenMs))
        ReminderKind.LONG_RUNNING -> ctx.resources.getQuantityString(R.plurals.notify_long_running_text, r.hours, r.hours)
        ReminderKind.ROUTINE -> if (to.wim.planner.data.model.Reminders.isSupply(r)) ctx.getString(R.string.notify_routine_supply, r.detail) else if (to.wim.planner.data.model.Reminders.isCount(r)) ctx.getString(R.string.notify_routine_count, r.hours) else ctx.getString(R.string.notify_routine_text, Format.time(r.whenMs))
        ReminderKind.BIRTHDAY -> {
            val zone = java.time.ZoneId.systemDefault()
            val days = java.time.temporal.ChronoUnit.DAYS.between(Dates.dayOf(now, zone), Dates.dayOf(r.whenMs, zone)).toInt()
            when {
                days <= 0 -> ctx.getString(R.string.today)
                days == 1 -> ctx.getString(R.string.group_tomorrow)
                else -> ctx.resources.getQuantityString(R.plurals.notify_birthday_in, days, days)
            }
        }
    }

    /** Android lets Planner show notifications here (switched on and, from Android 13, allowed). */
    fun canShow(ctx: Context): Boolean = canPost(ctx) && hasPermission(ctx)

    /** A reminder's quick actions ([to.wim.planner.data.model.QuickActions]) and what Route and Deelnemen open. */
    data class Buttons(val actions: List<QuickAction>, val location: String? = null, val joinUrl: String? = null)

    /**
     * Shows [r]; false when Android doesn't let Planner show notifications. [onWatch]: Planner's watch
     * app shows it itself (WatchSync.notice), so Android doesn't copy this one to the watch too.
     * [actions]: its buttons; [problem]: why a button did not go through (instead of the usual text);
     * [quiet]: shown again after a button, without a sound.
     */
    fun showReminder(context: Context, r: Reminder, onWatch: Boolean = false, actions: Buttons = Buttons(emptyList()), problem: String? = null, quiet: Boolean = false): Boolean {
        if (!canPost(context)) return false
        val ctx = context.inAppLanguage()
        val text = problem ?: reminderTextIn(ctx, r)
        val channel = when (r.kind) {
            ReminderKind.EVENT, ReminderKind.BIRTHDAY -> CH_EVENTS
            ReminderKind.LONG_RUNNING -> CH_TIMER_ALERT
            ReminderKind.ROUTINE -> CH_ROUTINES
            else -> CH_TASKS
        }
        // The status bar shows what it is about with the tab's icon: Kalender, Taken, Routines or Tijd.
        val icon = when (r.kind) {
            ReminderKind.EVENT, ReminderKind.BIRTHDAY -> R.drawable.ic_notify_event
            ReminderKind.LONG_RUNNING -> R.drawable.ic_notify_timer
            ReminderKind.ROUTINE -> R.drawable.ic_notify_routine
            else -> R.drawable.ic_notify_task
        }
        // Snoozed (by Android or another app): back in its own bundle, else only a new, empty summary shows.
        val bundle = NotifyGroups.hiddenBundle(kept(ctx), shown(ctx), r.id.hashCode()) ?: bundleKey(ctx, r.kind)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(icon)
            .ownIcon()
            .setGroup(bundle)
            .setContentTitle(reminderTitle(ctx, r).ifBlank { ctx.getString(R.string.no_title) })
            .setContentText(text)
            .apply {
                // Combined: one line per task or routine when expanded.
                if (r.combined && problem == null) {
                    setStyle(NotificationCompat.InboxStyle().also { s -> lines(ctx, r, System.currentTimeMillis()).forEach { s.addLine(it) } })
                    setNumber(r.parts.size)
                }
            }
            .setWhen(r.whenMs)
            .setShowWhen(r.kind != ReminderKind.LONG_RUNNING && r.kind != ReminderKind.BIRTHDAY)
            .setCategory(if (r.kind == ReminderKind.EVENT) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openIntent(ctx, r.target, r.id.hashCode(), tapped = r.id.hashCode(), dismiss = dismissIds(r)))
            .setAutoCancel(true)
            // Swiped away: it stays away after a restart ([Alarms.showing]).
            .setDeleteIntent(QuickActionReceiver.pending(ctx, QuickActionReceiver.ACTION_DISMISSED, r))
            // Without the watch app's own copy, Android copies this one to the watch ("Open on phone").
            .setLocalOnly(onWatch)
            // With it, swiping one away clears both. One id per showing: Wear OS drops a new one with a dismissed id.
            .extend(NotificationCompat.WearableExtender().setDismissalId(WatchCodec.dismissalId(r.id, r.at)))
            // What it reminds of, so a later "Blijven herinneren" reminder can take its place.
            .addExtras(android.os.Bundle().apply { putStringArray(EXTRA_PARTS, to.wim.planner.data.model.Reminders.partIds(r).toTypedArray()) })
            .setSilent(quiet)
            .apply {
                for (a in actions.actions) {
                    val pi = QuickActionReceiver.intentFor(ctx, a, r, actions.location, actions.joinUrl) ?: continue
                    addAction(0, ctx.getString(label(a, r.combined, r.kind)), pi)
                }
            }
            .build()
        return NotifyGroups.post({ postSummary(ctx, r.kind, bundle, onWatch) }) { post(ctx, r.id.hashCode(), n) }
            .also {
                if (it) {
                    // Kept until it is taken away, so it comes back after a restart, a stop or a crash.
                    Alarms.showing(ctx, r, bundle)
                    clearReplaced(ctx, r.id.hashCode(), to.wim.planner.data.model.Reminders.partIds(r))
                }
            }
    }

    /**
     * "Blijven herinneren" reminds of a routine again every 30 minutes: the notification of an earlier
     * reminder of the same moment goes once the new one shows ([ReminderRules.replaces], Wim,
     * 2026-12-14), so they don't pile up. Cleared after the new one is posted, so its bundle is
     * never left without a notification (Android would then take its summary away).
     */
    private fun clearReplaced(ctx: Context, id: Int, parts: List<String>) {
        if (parts.none { ReminderRules.routineMoment(it) != null }) return
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
        runCatching {
            nm.activeNotifications
                .filter { it.id != id && it.tag == null }
                .filter { ReminderRules.replaces(parts, it.notification.extras.getStringArray(EXTRA_PARTS)?.toList().orEmpty()) }
                .forEach {
                    cancel(ctx, null, it.id)
                    Alarms.gone(ctx, it.id)
                }
        }
        // Those that are snoozed go too, else they all come back at once.
        cancelHidden(ctx) { it.id.hashCode() != id && ReminderRules.replaces(parts, to.wim.planner.data.model.Reminders.partIds(it)) }
    }

    /** Takes away the reminders for which [which] holds that are out of sight but not gone ([NotifyGroups.hiddenBundle]). */
    private fun cancelHidden(ctx: Context, which: (Reminder) -> Boolean) {
        val showing = shown(ctx).filter { it.tag == null }.map { it.id }.toSet()
        Alarms.shown(ctx).map { it.reminder }
            .filter { it.id.hashCode() !in showing && which(it) }
            .forEach { cancelReminder(ctx, it.id.hashCode()) }
    }

    /** Whether the reminder notification [id] shows; one that was not taken away and doesn't is snoozed. */
    fun inSight(ctx: Context, id: Int): Boolean = shown(ctx).any { it.id == id && it.tag == null }

    /** The reminders that were not taken away, as [NotifyGroups] needs them. */
    private fun kept(ctx: Context): List<NotifyGroups.Kept> = Alarms.shown(ctx).map { NotifyGroups.Kept(it.reminder.id.hashCode(), it.bundle) }

    /** The group key for a new notification of [kind] ([NotifyGroups.keyFor]). */
    fun bundleKey(ctx: Context, kind: ReminderKind): String {
        val group = NotifyGroups.of(kind)
        val showing = shown(ctx).filter { it.id == group.summaryId }.map { it.group }
        return NotifyGroups.keyFor(group, showing, System.currentTimeMillis())
    }

    /**
     * The summary of [kind]'s own bundle [bundle] (#175): without one Android stacks every kind
     * together under the app icon. Posted before each notification of the bundle
     * ([NotifyGroups.post]), with the bundle as its tag ([NotifyGroups.keyFor]). [onlyIfMissing]:
     * leaves a summary that is showing as it is (a quick action's answer, which stays on the phone).
     */
    fun postSummary(context: Context, kind: ReminderKind, bundle: String, onWatch: Boolean = false, onlyIfMissing: Boolean = false) {
        val group = NotifyGroups.of(kind)
        if (onlyIfMissing && isShowing(context, bundle, group.summaryId)) return
        val ctx = context.inAppLanguage()
        // Only routines in the bundle: the summary is the Routines one, not an empty "Taken".
        val routines = NotifyGroups.routinesOnly(shown(ctx), bundle, kind == ReminderKind.ROUTINE, CH_ROUTINES)
        val (channel, icon, label) = when {
            group == NotifyGroups.Group.EVENTS -> Triple(CH_EVENTS, R.drawable.ic_notify_event, R.string.channel_events)
            routines -> Triple(CH_ROUTINES, R.drawable.ic_notify_routine, R.string.channel_routines)
            else -> Triple(CH_TASKS, R.drawable.ic_notify_task, R.string.channel_tasks)
        }
        val summary = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(icon)
            .ownIcon()
            .setContentTitle(ctx.getString(label))
            .setGroup(bundle)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(true)
            .setAutoCancel(true)
            .setLocalOnly(onWatch)
            .build()
        post(ctx, group.summaryId, summary, tag = bundle)
    }

    /** Planner's notifications that show now ([NotifyGroups.Shown]), without those just taken away; empty when Android doesn't say. */
    private fun shown(ctx: Context): List<NotifyGroups.Shown> {
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return emptyList()
        return runCatching {
            val all = nm.activeNotifications.map { sbn ->
                val n = sbn.notification
                NotifyGroups.Shown(sbn.id, sbn.tag, n.group, n.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0, n.channelId)
            }
            leaving.without(all, android.os.SystemClock.elapsedRealtime())
        }.getOrDefault(emptyList())
    }

    /**
     * Takes away the reminder notification [id] (a button's answer or the reminder itself), and with
     * it its bundle's summary when it was the last one there ([NotifyGroups.summariesLeft]), so no
     * empty "Taken" notification shows for a moment. Also when both are snoozed
     * ([NotifyGroups.bundleLeft]): Android then drops the hidden copies.
     */
    fun cancelReminder(ctx: Context, id: Int) {
        val shown = shown(ctx)
        NotifyGroups.summariesLeft(shown, id).forEach { cancel(ctx, it.tag, it.id) }
        NotifyGroups.bundleLeft(kept(ctx), shown, id)?.let { b -> NotifyGroups.ofBundle(b)?.let { cancel(ctx, b, it.summaryId) } }
        cancel(ctx, null, id)
        Alarms.gone(ctx, id)
    }

    private val leaving = NotifyGroups.Leaving()

    private fun cancel(ctx: Context, tag: String?, id: Int) {
        leaving.add(tag, id, android.os.SystemClock.elapsedRealtime())
        NotificationManagerCompat.from(ctx).cancel(tag, id)
    }

    /**
     * The watch took its copy of a reminder away (swiped, tapped or a button; [ReminderRules.dismissedBy]):
     * the phone's goes too, and doesn't come back after a restart.
     */
    fun dismissedElsewhere(ctx: Context, ids: List<String>) {
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return
        val hashes = ids.map { it.hashCode() }.toSet()
        runCatching {
            nm.activeNotifications
                .filter { it.tag == null && it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }
                .filter { it.id in hashes || ReminderRules.dismissedBy(ids, null, it.notification.extras.getStringArray(EXTRA_PARTS)?.toList().orEmpty()) }
                .forEach { cancelReminder(ctx, it.id) }
        }
        // Not a snoozed one: hiding the phone's copy can clear the watch's, and then nobody has seen it.
    }

    /** The ids the watch gets when [r]'s notification is taken away here ([to.wim.planner.watch.WatchSync.dismiss]). */
    fun dismissIds(r: Reminder): List<String> = (to.wim.planner.data.model.Reminders.partIds(r) + r.id).distinct()

    /** A reminder notification's extra: the ids for the watch when it is tapped or opened by a button ([dismissIds]). */
    const val EXTRA_DISMISS = "dismiss"

    private fun isShowing(ctx: Context, tag: String, id: Int): Boolean = shown(ctx).any { it.id == id && it.tag == tag }

    /**
     * A button's label; on a combined reminder ([all]) Voltooien, Gedaan and Overslaan are for all of
     * them. Snooze says how long: 15 minutes for an event or birthday, 30 for the rest ([kind]).
     */
    private fun label(a: QuickAction, all: Boolean = false, kind: ReminderKind = ReminderKind.EVENT): Int = when (a) {
        QuickAction.COMPLETE if all -> R.string.action_complete_all
        QuickAction.DONE if all -> R.string.action_done_all
        QuickAction.SKIP if all -> R.string.action_skip_all
        QuickAction.JOIN -> R.string.join_call
        QuickAction.ROUTE -> R.string.action_route
        QuickAction.SNOOZE -> if (to.wim.planner.data.model.QuickActions.snoozesShort(kind)) R.string.action_snooze else R.string.action_snooze_long
        QuickAction.START -> R.string.timer_start
        QuickAction.COMPLETE -> R.string.action_complete
        QuickAction.TOMORROW -> R.string.group_tomorrow
        QuickAction.PLAN -> R.string.action_plan
        QuickAction.STOP -> R.string.timer_stop
        QuickAction.DONE -> R.string.routine_done
        QuickAction.SKIP -> R.string.routine_skip
        QuickAction.ADD -> R.string.routine_plus_one
    }

    /** What the running-timer notification shows. */
    data class TimerSpec(
        val entryId: String,
        val start: Long,
        val title: String,
        /** The line under the title: the description, or the problem when stopping did not work. */
        val text: String?,
        /** The expanded notification's lines: description, start time and problem. */
        val body: String,
        val problem: String?,
        val failed: Boolean,
        val stopOpensApp: Boolean,
        val color: Int?,
    )

    /**
     * The ongoing notification while a timer runs: the project as its title with the description
     * under it (expanded: the whole description and when it started), the timer as its icon,
     * Android's clock counting the elapsed time, the project's colour as accent and one Stop button;
     * a tap opens the timer. From Android 16 it is a Live Update. With
     * [stopOpensApp] (a required description or field is empty) Stop opens the timer in the app instead.
     */
    fun showTimer(context: Context, e: TimeEntry, projectName: String?, problem: String? = null, stopOpensApp: Boolean = false, color: Int? = null) {
        if (!canPost(context)) return
        val ctx = context.inAppLanguage()
        val lines = TimerText.lines(projectName, e.description, ctx.getString(R.string.time))
        val spec = TimerSpec(
            entryId = e.id,
            start = e.start,
            title = lines.title,
            text = problem?.takeIf { it.isNotBlank() } ?: lines.text,
            body = TimerText.body(lines.text, ctx.getString(R.string.timer_since, Format.time(e.start)), problem),
            problem = problem,
            failed = problem != null && !stopOpensApp,
            stopOpensApp = stopOpensApp,
            color = color,
        )
        // A plain notification, no foreground service: nothing in Planner runs while the timer does.
        post(ctx, TIMER_ID, timerNotification(ctx, spec))
    }

    /**
     * The notification for [spec]. Android's own clock counts the elapsed time, in the header and in
     * the Live Update's status bar chip, so nothing in Planner runs while a timer does (issue #217).
     */
    fun timerNotification(context: Context, spec: TimerSpec): android.app.Notification {
        val ctx = context.inAppLanguage()
        val stop = if (spec.stopOpensApp) openIntent(ctx, "time:${spec.entryId}", TIMER_ID + 2) else PendingIntent.getBroadcast(
            ctx,
            0,
            Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_STOP).putExtra(TimerReceiver.EXTRA_ENTRY, spec.entryId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(ctx, CH_TIMER)
            .setSmallIcon(R.drawable.ic_notify_timer)
            .ownIcon()
            .setContentTitle(spec.title)
            .setContentText(spec.text)
            // Expanded: the whole description over several lines (a Live Update allows this style).
            .setStyle(NotificationCompat.BigTextStyle().bigText(spec.body))
            .setWhen(spec.start)
            .setShowWhen(true)
            .setUsesChronometer(!spec.failed)
            .setOngoing(true)
            // Android 16+: a Live Update (top of the lock screen and shade, a chip with the time in the
            // status bar). Android only promotes it when it is not colourised.
            .setRequestPromotedOngoing(true)
            // Planner's watch app shows the timer itself (as a Live Update on Wear OS 7); Android
            // would otherwise copy this Live Update to the watch too.
            .setLocalOnly(true)
            // As Time Tracker: the running timer (project and description) also shows on the lock screen.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .apply { if (spec.color != null) setColor(spec.color) }
            .setContentIntent(openIntent(ctx, "time:${spec.entryId}", TIMER_ID))
            .addAction(R.drawable.ic_w_stop, ctx.getString(if (spec.failed) R.string.action_retry else R.string.timer_stop), stop)
            .build()
    }

    /** Signing out: every notification of the account goes, with its snoozes and the alarms to come. */
    fun forget(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancelAll()
        Alarms.forget(ctx)
    }

    fun hideTimer(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(TIMER_ID)
    }

    private fun hasPermission(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun post(ctx: Context, id: Int, n: android.app.Notification, tag: String? = null): Boolean {
        if (!hasPermission(ctx)) return false
        return try {
            leaving.back(tag, id)
            NotificationManagerCompat.from(ctx).notify(tag, id, n)
            true
        } catch (_: SecurityException) {
            // The user took the permission away; nothing to show.
            false
        }
    }
}
