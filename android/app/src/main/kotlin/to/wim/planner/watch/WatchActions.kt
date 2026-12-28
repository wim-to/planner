package to.wim.planner.watch

import to.wim.planner.PlannerApp
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.model.EventTimer
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.WatchData
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.notify.Background
import java.time.LocalDate
import java.time.ZoneId

/** What a [WatchAction] does on the phone, with the same checks as the app's own buttons. */
object WatchActions {
    suspend fun run(app: PlannerApp, action: WatchAction): WatchResult =
        if (action.type == WatchAction.START) app.repository.startOnce { runNow(app, action) } ?: WatchResult(action.id, false, WatchResult.FAILED) else runNow(app, action)

    private suspend fun runNow(app: PlannerApp, action: WatchAction): WatchResult {
        fun answer(ok: Boolean, problem: String? = null) = WatchResult(action.id, ok, if (ok) null else problem)
        val repo = app.repository
        val data = repo.state.value.data
        return when (action.type) {
            WatchAction.STOP -> answerOf(action.id, problemOf(Background.stopTimer(app, action.target ?: return answer(false, WatchResult.GONE))))

            WatchAction.START -> {
                val running = repo.runningEntry()
                // The watch asked "switch?" first; without that the running timer stays.
                if (running != null && !action.switch) return answer(false, WatchResult.FAILED)
                // The watch doesn't show Toggl's timers, so the phone asks for those.
                if (repo.timerRuns() && !action.switch) return answer(false, WatchResult.ON_PHONE)
                // Stops the running timer; only called once it is clear that the new one can start
                // (audit 2026-12-22, round 11). Answers the problem, or null.
                suspend fun stopRunning(): String? {
                    for (t in repo.state.value.toggl.filter { it.running }) repo.stopTogglTimer(t, quiet = true) ?: return WatchResult.ON_PHONE
                    return running?.let { problemOf(Background.stopTimer(app, it.id)) }
                }
                val target = action.target ?: return answer(false, WatchResult.GONE)
                if (action.kind == WatchStart.ENTRY) {
                    val entry = (data.recent + data.entries).firstOrNull { it.id == target } ?: return answer(false, WatchResult.GONE)
                    val d = TimeTracking.restartDetails(entry)
                    val cfg = repo.settings.value.project(d.projectId)?.time
                    if (cfg?.ready != true) return answer(false, WatchResult.ON_PHONE)
                    if (TimeTracking.needsForm(cfg, d.description, d.taskId)) return answer(false, WatchResult.ON_PHONE)
                    stopRunning()?.let { return answer(false, it) }
                    answer(repo.startTimer(d.projectId, d.description, null, d.opdrachtId, null, d.extraValues, taskPageId = d.taskId) != null, WatchResult.FAILED)
                } else if (action.kind == WatchStart.EVENT) {
                    // An event's or slot's "Timer starten" (EventTimer): its project, title and first task.
                    val st = repo.withAhead(repo.state.value)
                    val settings = repo.settings.value
                    val e = st.data.events.firstOrNull { it.key == target } ?: return answer(false, WatchResult.GONE)
                    val tasks = st.membership.members[e.key].orEmpty()
                    val slot = Slots.isSlot(e, settings)
                    val project = WatchData.eventTimeProject(e, slot, tasks, settings) ?: return answer(false, WatchResult.ON_PHONE)
                    val start = EventTimer.of(e, slot, if (slot) Slots.parse(e, settings).projectId else null, tasks, settings.projects) ?: return answer(false, WatchResult.ON_PHONE)
                    startChecked(app, project.id, start.description, start.task, ::stopRunning)?.let { return answer(false, it) }
                    answer(true)
                } else {
                    val task = data.tasks.firstOrNull { it.id == target } ?: return answer(false, WatchResult.GONE)
                    startChecked(app, task.projectId, task.title, task, ::stopRunning)?.let { return answer(false, it) }
                    answer(true)
                }
            }

            WatchAction.COMPLETE -> {
                val task = data.tasks.firstOrNull { it.id == action.target } ?: return answer(false, WatchResult.GONE)
                complete(app, action, listOf(task))
            }

            WatchAction.NEW_EVENT -> {
                // As Maken in the phone's new-appointment form, with what the watch asked: no guests, busy.
                val title = action.title?.trim().orEmpty()
                val cal = data.calendars.firstOrNull { it.id == action.calendar && it.writable } ?: return answer(false, WatchResult.GONE)
                val day = action.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val (start, end) = when {
                    day != null -> WatchData.allDay(day, ZoneId.systemDefault())
                    action.start != null && action.end != null && action.end > action.start -> action.start to action.end
                    else -> return answer(false, WatchResult.FAILED)
                }
                if (title.isEmpty()) return answer(false, WatchResult.FAILED)
                answer(repo.createEvent(cal.id, EventDraft(title, start, end, day != null)) != null, WatchResult.FAILED)
            }

            WatchAction.NEW_TASK -> {
                // As Maken in the phone's new-task form: the database's fields at their default values.
                val title = action.title?.trim().orEmpty()
                val projectId = action.project ?: return answer(false, WatchResult.GONE)
                val sourceKey = action.source ?: return answer(false, WatchResult.GONE)
                val src = repo.settings.value.project(projectId)?.sources?.firstOrNull { it.key == sourceKey } ?: return answer(false, WatchResult.GONE)
                if (title.isEmpty()) return answer(false, WatchResult.FAILED)
                val day = action.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                // The one day asked for is Google's date where that is the planning, also where the phone's form has a deadline.
                val planned = src is GoogleTasksSource && TaskDates.model(src).planField == TaskDates.DATE
                val (deadline, plan) = WatchData.newTaskDates(day, day != null && !planned && repo.newTaskDates(projectId, sourceKey).deadline != GtaskTimes.Access.NONE, ZoneId.systemDefault())
                val fields = if (src is NotionSource) repo.newTaskFields(projectId, sourceKey) else emptyList()
                answer(repo.createTask(projectId, sourceKey, title, null, deadline, plan, fields, ExtraFields.initialValues(fields)) != null, WatchResult.FAILED)
            }

            WatchAction.RESPOND -> {
                // As Versturen after Ja / Nee / Misschien on the phone: Google mails the organizer.
                val response = action.response?.takeIf { it in WatchData.ANSWERS } ?: return answer(false, WatchResult.FAILED)
                val event = repo.withAhead(repo.state.value).data.events.firstOrNull { it.key == action.target } ?: return answer(false, WatchResult.GONE)
                if (event.attendees.none { it.self }) return answer(false, WatchResult.GONE)
                answer(repo.respond(event, response), WatchResult.FAILED)
            }

            WatchAction.ROUTINE -> {
                // As Gedaan / +1 on the Routines tab: the next moment of today, or one more.
                val store = app.routines
                if (!store.ready()) return answer(false, WatchResult.ON_PHONE)
                if (!store.state.value.loaded || store.state.value.error != null) store.load()
                val r = store.state.value.list.firstOrNull { it.key == action.target } ?: return answer(false, WatchResult.GONE)
                answer(runCatching { store.tick(r) != null }.getOrDefault(false), WatchResult.FAILED)
            }

            // A button on a reminder's notification on the watch: as the phone's own button.
            WatchAction.QUICK -> to.wim.planner.notify.QuickActionReceiver.fromWatch(app, action)

            else -> answer(false, WatchResult.FAILED)
        }
    }

    private fun problemOf(stop: Background.Stop): String? = when (stop) {
        Background.Stop.STOPPED -> null
        Background.Stop.ON_PHONE -> WatchResult.ON_PHONE
        Background.Stop.FAILED -> WatchResult.FAILED
        Background.Stop.GONE -> WatchResult.GONE
    }

    /**
     * Ticks [tasks] off for the watch ([WatchAction.COMPLETE], a reminder's Voltooien): the watch
     * asked first. A database without its done status chosen: the watch asks which one
     * ([WatchResult.CHOOSE]) and sends it along; the phone keeps it as that database's choice, as its
     * own "Taak voltooien?" does (Wim 2026-12-19: no more "Rond af op je telefoon" for that).
     */
    suspend fun complete(app: PlannerApp, action: WatchAction, tasks: List<Task>): WatchResult {
        val repo = app.repository
        val choices = tasks.map { repo.completeChoices(it) }
        return when (val step = WatchComplete.step(tasks.all { repo.canComplete(it) }, choices, action.status)) {
            WatchComplete.OnPhone -> WatchResult(action.id, false, WatchResult.ON_PHONE)
            is WatchComplete.Choose -> WatchResult(action.id, false, WatchResult.CHOOSE, step.choices)
            is WatchComplete.Go -> {
                val ok = tasks.zip(choices).map { (t, asks) ->
                    runCatching { repo.completeTask(t, step.status.takeIf { asks.isNotEmpty() }) }.getOrDefault(false)
                }.all { it }
                WatchResult(action.id, ok, if (ok) null else WatchResult.FAILED)
            }
        }
    }

    private fun answerOf(id: String, problem: String?) = WatchResult(id, problem == null, problem)

    /**
     * Starts a timer (from the watch or a widget) as ▶ on a task in the app does: the opdracht that can be chosen alone, the
     * fields' default values. Null when it started, else the problem ([WatchResult.ON_PHONE] when a
     * description, task or Toggl's choices need the app).
     */
    suspend fun startChecked(app: PlannerApp, projectId: String, description: String, task: Task?, stopRunning: suspend () -> String? = { null }): String? {
        val repo = app.repository
        val cfg = repo.settings.value.project(projectId)?.time?.takeIf { it.ready } ?: return WatchResult.ON_PHONE
        if (TimeTracking.needsForm(cfg, description, task?.takeIf { it.kind == SourceKind.NOTION }?.id)) return WatchResult.ON_PHONE
        val opdracht = if (cfg.opdracht != null) {
            TimeTracking.pickOpdracht(repo.opdrachtOptions(projectId, task).map { it.first }, task?.let { app.device.get(DeviceKeys.OPDRACHT + it.id) })
        } else null
        val values = if (cfg.extraProps.any { it.defaultValue != null }) ExtraFields.initialValues(repo.extraDefs(projectId)) else emptyMap()
        stopRunning()?.let { return it }
        return if (repo.startTimer(projectId, description, task, opdracht, null, values) != null) null else WatchResult.FAILED
    }
}
