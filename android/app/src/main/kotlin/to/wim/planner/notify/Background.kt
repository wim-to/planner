package to.wim.planner.notify

import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Reminders
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.ui.components.hexColor
import to.wim.planner.widget.Widgets
import java.time.ZoneId

/** Keeps alarms, the timer notification and the widgets in step with the loaded data. */
object Background {
    /** Days the background refresh loads: enough for the reminders and the week widget. */
    private const val DAYS = 8L

    /** A stop from the notification that did not go through: (entry id, message), kept until it does. */
    @Volatile private var problem: Pair<String, String>? = null

    /** Reacts to every change of the data or the settings, a second after it settles. */
    fun watch(app: PlannerApp) {
        app.appScope.launch {
            combine(app.repository.state, app.repository.settings) { s, set -> s.data to set }.collectLatest {
                delay(1000)
                update(app)
            }
        }
    }

    /** Reschedules the reminders, shows or hides the timer notification, refreshes the widgets. */
    suspend fun update(app: PlannerApp) {
        val repo = app.repository
        val d = repo.state.value.data
        val settings = repo.settings.value
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val reminders = if (app.accounts.isConnected(Service.GOOGLE)) {
            Reminders.build(ScheduleInput(d.calendars, d.events, d.tasks, d.entries), settings, now, zone)
        } else {
            emptyList()
        }
        Alarms.schedule(app, reminders)
        val run = TimeTracking.current(d.entries)
        if (run != null) {
            Notifications.showTimer(
                app,
                run,
                settings.project(run.projectId)?.name,
                problem?.takeIf { it.first == run.id }?.second,
                stopOpensApp = TimeTracking.stopNeedsApp(settings.project(run.projectId)?.time, run),
                color = settings.project(run.projectId)?.color?.let { hexColor(it).toArgb() },
            )
        } else {
            problem = null
            Notifications.hideTimer(app)
        }
        Widgets.updateAll(app)
    }

    /** The periodic refresh: sync both documents and load the coming days (not while the app is open). */
    suspend fun refresh(app: PlannerApp) {
        app.ensureStarted()
        if (!app.accounts.isConnected(Service.GOOGLE)) return
        app.repository.syncDocs()
        if (!app.foreground) {
            val zone = ZoneId.systemDefault()
            val today = Dates.dayOf(System.currentTimeMillis(), zone)
            app.repository.refresh(Dates.startOfDay(today, zone), Dates.startOfDay(today.plusDays(DAYS), zone))
        }
        update(app)
    }

    /** Stop from the notification. An opdracht that cannot be chosen alone sends the user to the app. */
    suspend fun stopTimer(app: PlannerApp, entryId: String) {
        app.ensureStarted()
        val repo = app.repository
        val entry = repo.state.value.data.entries.firstOrNull { it.id == entryId && it.running }
        if (entry == null) {
            Notifications.hideTimer(app)
            return
        }
        val settings = repo.settings.value
        val cfg = settings.project(entry.projectId)?.time
        val projectName = settings.project(entry.projectId)?.name
        // A required description or extra field can only be filled in in the app.
        if (TimeTracking.stopNeedsApp(cfg, entry)) {
            val needsDescription = cfg?.descriptionRequired == true && entry.description.isBlank()
            problem = entry.id to app.getString(if (needsDescription) R.string.timer_needs_description else R.string.timer_needs_fields)
            Notifications.showTimer(app, entry, projectName, problem?.second, stopOpensApp = true)
            return
        }
        var opdracht: String? = null
        if (cfg?.opdracht != null && entry.opdrachtIds.isEmpty()) {
            val task = entry.taskIds.firstOrNull()?.let { id -> repo.state.value.data.tasks.firstOrNull { it.id == id } }
            val options = repo.opdrachtOptions(entry.projectId, task).map { it.first }
            opdracht = TimeTracking.pickOpdracht(options, task?.let { app.device.get("opdracht_" + it.id) })
            if (opdracht == null && options.isNotEmpty()) {
                problem = entry.id to app.getString(R.string.timer_needs_opdracht)
                Notifications.showTimer(app, entry, projectName, problem?.second)
                return
            }
        }
        if (repo.stopTimer(entry, opdracht)) {
            problem = null
            Notifications.hideTimer(app)
        } else {
            problem = entry.id to app.getString(R.string.timer_stop_failed)
            Notifications.showTimer(app, entry, projectName, problem?.second)
        }
    }
}
