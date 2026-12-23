package to.wim.planner.notify

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import to.wim.planner.PlannerApp
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.Reminders
import to.wim.planner.data.model.WatchData
import to.wim.planner.watch.WatchSync
import to.wim.planner.widget.Widgets

/** An alarm went off: show its notification (only when the thing it is about still exists). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sent = Alarms.decode(intent.getStringExtra(EXTRA_REMINDER)) ?: return
        val snoozed = intent.action?.startsWith(Alarms.SNOOZE_PREFIX) == true
        if (snoozed) Alarms.unsnooze(context, sent.id)
        // A combined reminder stands for its parts too, so none of them comes late on its own.
        Reminders.shownIds(sent).forEach { Alarms.markFired(context, it) }
        if (!Notifications.canShow(context)) return
        // Planner's watch app shows it itself when it can, so a tap opens it there (Wim, 2026-12-07);
        // otherwise Android copies the phone's notification to the watch, as before.
        val app = context.applicationContext as PlannerApp
        val done = goAsync()
        app.appScope.launch {
            try {
                app.ensureStarted()
                // Done or ticked off since it was snoozed; an event that was moved says its new time.
                val r = if (snoozed) Restore.standing(app, sent) ?: return@launch else sent
                // Whatever goes wrong with its buttons, the reminder itself still shows.
                val buttons = runCatching { QuickActionReceiver.actionsFor(app, r) }.getOrDefault(Notifications.Buttons(emptyList()))
                // The watch's copy gets the same buttons, those that work there (Wim, 2026-12-18).
                val notice = notice(context, r, buttons)
                // Or the watch has its own alarm for it (also when the phone can't reach it now).
                val onWatch = runCatching { WatchSync.notice(app, notice) || WatchSync.watchHas(app, r.id, r.parts.map { it.id }) }.getOrDefault(false)
                if (!runCatching { Notifications.showReminder(context, r, onWatch, buttons) }.getOrDefault(false)) {
                    Notifications.showReminder(context, r, onWatch)
                }
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        const val EXTRA_REMINDER = "reminder"

        /** [r] as the watch shows it. */
        fun notice(context: Context, r: Reminder, buttons: Notifications.Buttons) =
            WatchData.notice(r, Notifications.reminderText(context, r), Notifications.reminderTitle(context, r), buttons.actions.map { it.name }, Alarms.encode(r))
    }
}

/**
 * Stop (or retry stopping) the running timer from its notification. It writes to Notion itself,
 * so it works with the app closed; a failed stop shows a failed state with Retry.
 */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_STOP) return
        val id = intent.getStringExtra(EXTRA_ENTRY) ?: return
        val app = context.applicationContext as PlannerApp
        val done = goAsync()
        app.appScope.launch {
            try {
                Background.stopTimer(app, id)
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        const val ACTION_STOP = "to.wim.planner.STOP_TIMER"
        const val EXTRA_ENTRY = "entry"
    }
}

/**
 * After a restart or an update: schedule the refresh, the alarms and the snoozes again. Starting
 * Planner's process for it brings back the reminders that were showing ([Restore], from [Background.watch]).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as PlannerApp
        val done = goAsync()
        app.appScope.launch {
            try {
                Alarms.scheduleRefresh(app)
                app.ensureStarted()
                Background.update(app)
                // What changed while the phone was off, and the reminders that wait for it.
                Alarms.refreshSoon(app)
            } finally {
                done.finish()
            }
        }
    }
}

/**
 * The phone's time zone or clock changed (travelling, or set by hand). Android tells only
 * receivers in the manifest for these two. All-day events go back on their own dates, the
 * reminders are planned again and the widgets redrawn at once, then the shown days are loaded
 * again in the new zone.
 */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlannerApp
        if (intent.action == ACTION_WIDGET_HOUR) {
            val done = goAsync()
            app.appScope.launch {
                try {
                    app.ensureStarted()
                    Widgets.updateAll(app)
                } finally {
                    done.finish()
                }
            }
            return
        }
        if (intent.action == ACTION_RENEW || intent.action == ACTION_EXACT_ALLOWED) {
            // Planned again from what is stored: the next days' reminders, or now exact ones.
            val done = goAsync()
            app.appScope.launch {
                try {
                    app.ensureStarted()
                    // Building the reminders from thousands of events: not on the main thread.
                    withContext(Dispatchers.Default) { runCatching { Background.update(app) } }
                } finally {
                    done.finish()
                }
            }
            return
        }
        if (intent.action != Intent.ACTION_TIMEZONE_CHANGED && intent.action != Intent.ACTION_TIME_CHANGED) return
        val done = goAsync()
        app.appScope.launch {
            try {
                app.ensureStarted()
                app.repository.followZone()
                Background.update(app)
                Background.changedElsewhere(app)
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        /** A running timer reached its first hour: the widgets redraw ([Alarms.widgetHour]). */
        const val ACTION_WIDGET_HOUR = "to.wim.planner.WIDGET_HOUR"

        /** Plan the reminders again from the stored data ([Alarms.schedule]). */
        const val ACTION_RENEW = "to.wim.planner.RENEW_REMINDERS"

        /** Exact alarms were allowed: the reminders set before as inexact ones are set again, exact. */
        const val ACTION_EXACT_ALLOWED = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
    }
}

/** The periodic background refresh (~15 min) and the one-off refresh after a calendar changed elsewhere. */
class RefreshJob : JobService() {
    /** Per job id: the periodic refresh and the one-off run in this same service, at times together. */
    private val jobs = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext as PlannerApp
        jobs[params.jobId] = app.appScope.launch {
            var toggl = params.extras.getBoolean(Alarms.EXTRA_TOGGL)
            var ok = true
            Background.gate.start()
            try {
                // A change that came in while this ran is loaded right after it.
                while (true) {
                    ok = runCatching { Background.refresh(app, toggl) }.isSuccess && ok
                    toggl = Background.gate.next() ?: break
                }
            } finally {
                Background.gate.done()
            }
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        jobs.remove(params.jobId)?.cancel()
        return true
    }
}
