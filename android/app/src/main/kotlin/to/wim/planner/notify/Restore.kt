package to.wim.planner.notify

import to.wim.planner.PlannerApp
import kotlinx.coroutines.launch
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.NotifyRestore
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.Reminders
import to.wim.planner.watch.WatchSync
import java.time.ZoneId

/**
 * Brings back the reminder notifications that Android took away with a restart of the phone, a
 * stopped Planner or a crash (Wim, 2026-12-16; rules in [NotifyRestore]). Runs when Planner's
 * process starts: one that still shows is left as it is, one the user swiped away, tapped or
 * answered was already forgotten ([Alarms.gone]).
 */
object Restore {
    suspend fun shown(app: PlannerApp) {
        app.ensureStarted()
        if (!Notifications.canShow(app)) return
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        // Done since: taken away, as it may only be snoozed and would then come back.
        Alarms.shown(app).filter { over(app, it.reminder) }.forEach { Notifications.cancelReminder(app, it.reminder.id.hashCode()) }
        Alarms.keepShown(app) { NotifyRestore.keep(it.reminder, it.time, now, zone) && standing(app, it.reminder) != null }
        val showing = runCatching {
            app.getSystemService(android.app.NotificationManager::class.java)?.activeNotifications.orEmpty().filter { it.tag == null }.map { it.id }.toSet()
        }.getOrDefault(emptySet())
        for (k in Alarms.shown(app)) {
            if (k.reminder.id.hashCode() in showing) continue
            QuickActionReceiver.show(app, k.reminder)
        }
    }

    /**
     * Takes away the shown reminders whose task, event, timer or routine moment was meanwhile
     * done, stopped, deleted or declined: in the app, on another device or by the assistant, and on
     * the watch too. One of an event that was moved says its new time.
     */
    suspend fun clearDone(app: PlannerApp) {
        val gone = ArrayList<String>()
        for (k in Alarms.shown(app)) {
            val now = standing(app, k.reminder)
            if (now == null) {
                // Snoozed, so perhaps never seen: only when it was surely done, not when it can't be found.
                if (!Notifications.inSight(app, k.reminder.id.hashCode()) && !over(app, k.reminder)) continue
                Notifications.cancelReminder(app, k.reminder.id.hashCode())
                gone += Notifications.dismissIds(k.reminder)
            } else if (now != k.reminder) {
                val watchHasOwn = QuickActionReceiver.localOnly(app, now.id.hashCode())
                QuickActionReceiver.show(app, now)
                if (watchHasOwn) app.appScope.launch { WatchSync.notice(app, ReminderReceiver.notice(app, now, QuickActionReceiver.actionsFor(app, now)).copy(quiet = true)) }
            }
        }
        // On its own: a refresh that a newer one takes over must not take the message to the watch along.
        if (gone.isNotEmpty()) app.appScope.launch { WatchSync.dismiss(app, gone) }
    }

    /** [r] as it still stands: itself, with the new time of its event that was moved, or null when it is over. */
    fun standing(app: PlannerApp, r: Reminder): Reminder? =
        if (stillDue(app, r)) r else NotifyRestore.eventMoved(r, app.repository.state.value.data.eventsAhead, System.currentTimeMillis())

    /** Whether everything [r] is about was surely done or skipped ([NotifyRestore.over]). */
    private fun over(app: PlannerApp, r: Reminder): Boolean {
        val st = app.routines.state.value
        val tasks = app.repository.state.value.data.tasks + app.repository.doneHere.values
        return NotifyRestore.over(r, tasks, st.list, st.all, app.routines.now(), app.repository.settings.value.weekStart)
    }

    /** Whether what [r] is about is still there and not done: a task in the loaded list, a routine moment not ticked off. */
    fun stillDue(app: PlannerApp, r: Reminder): Boolean {
        val parts = if (r.combined) r.parts else listOf(r)
        return parts.any { p -> partDue(app, p) }
    }

    private fun partDue(app: PlannerApp, r: Reminder): Boolean {
        if (r.target.startsWith("task:")) {
            val tasks = app.repository.state.value.data.tasks
            // Made offline and sent since: it has its real id now.
            if (Outbox.TEMP in r.target && tasks.none { "task:${it.id}" == r.target }) return true
            return tasks.isEmpty() || tasks.any { NotifyRestore.taskStands(r, it) }
        }
        val data = app.repository.state.value.data
        if (r.target.startsWith("event:")) {
            // A calendar that couldn't be loaded says nothing about what is gone.
            val failed = "cal:" + r.target.removePrefix("event:").substringBefore('|') in app.repository.state.value.errors
            return NotifyRestore.eventStands(r, data.eventsAhead) { !failed && it >= data.rangeFrom && it < data.rangeTo }
        }
        // A running timer is in every load, whenever it started: one that isn't there was stopped or deleted.
        // Started offline and sent since: it has its real id now.
        if (r.target.startsWith("time:")) return (data.entries + app.repository.state.value.toggl).firstOrNull { "time:${it.id}" == r.target }?.running ?: (data.updatedAt == null || Outbox.TEMP in r.target)
        if (Reminders.routineMoment(r.id) == null) return true
        val st = app.routines.state.value
        if (!st.loaded) return true
        return NotifyRestore.routineStands(r, st.list, st.all, app.routines.now(), app.repository.settings.value.weekStart)
    }
}
