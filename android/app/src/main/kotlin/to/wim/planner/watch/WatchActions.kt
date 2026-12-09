package to.wim.planner.watch

import to.wim.planner.PlannerApp
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.model.ExtraFields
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
    suspend fun run(app: PlannerApp, action: WatchAction): WatchResult {
        fun answer(ok: Boolean, problem: String? = null) = WatchResult(action.id, ok, if (ok) null else problem)
        val repo = app.repository
        val data = repo.state.value.data
        return when (action.type) {
            WatchAction.STOP -> answerOf(action.id, problemOf(Background.stopTimer(app, action.target ?: return answer(false, WatchResult.GONE))))

            WatchAction.START -> {
                val running = repo.runningEntry()
                if (running != null) {
                    // The watch asked "switch?" first; without that the running timer stays.
                    if (!action.switch) return answer(false, WatchResult.FAILED)
                    val problem = problemOf(Background.stopTimer(app, running.id))
                    if (problem != null) return answer(false, problem)
                }
                val target = action.target ?: return answer(false, WatchResult.GONE)
                if (action.kind == WatchStart.ENTRY) {
                    val entry = (data.recent + data.entries).firstOrNull { it.id == target } ?: return answer(false, WatchResult.GONE)
                    val d = TimeTracking.restartDetails(entry)
                    val cfg = repo.settings.value.project(d.projectId)?.time
                    if ((cfg?.descriptionRequired == true && d.description.isBlank()) || TimeTracking.taskMissing(cfg, d.taskId)) return answer(false, WatchResult.ON_PHONE)
                    answer(repo.startTimer(d.projectId, d.description, null, d.opdrachtId, null, d.extraValues, taskPageId = d.taskId) != null, WatchResult.FAILED)
                } else {
                    val task = data.tasks.firstOrNull { it.id == target } ?: return answer(false, WatchResult.GONE)
                    val cfg = repo.settings.value.project(task.projectId)?.time ?: return answer(false, WatchResult.ON_PHONE)
                    if (TimeTracking.taskMissing(cfg, task.takeIf { it.kind == SourceKind.NOTION }?.id)) return answer(false, WatchResult.ON_PHONE)
                    // As ▶ on a task in the app: the opdracht that can be chosen alone, the fields' default values.
                    val opdracht = if (cfg.opdracht != null) {
                        TimeTracking.pickOpdracht(repo.opdrachtOptions(task.projectId, task).map { it.first }, app.device.get(DeviceKeys.OPDRACHT + task.id))
                    } else null
                    val values = if (cfg.extraProps.any { it.defaultValue != null }) ExtraFields.initialValues(repo.extraDefs(task.projectId)) else emptyMap()
                    answer(repo.startTimer(task.projectId, task.title, task, opdracht, null, values) != null, WatchResult.FAILED)
                }
            }

            WatchAction.COMPLETE -> {
                val task = data.tasks.firstOrNull { it.id == action.target } ?: return answer(false, WatchResult.GONE)
                if (!repo.canComplete(task)) return answer(false, WatchResult.ON_PHONE)
                answer(repo.completeTask(task), WatchResult.FAILED)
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
                val (deadline, plan) = WatchData.newTaskDates(day, day != null && repo.newTaskHasDeadline(projectId, sourceKey), ZoneId.systemDefault())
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

            else -> answer(false, WatchResult.FAILED)
        }
    }

    private fun problemOf(stop: Background.Stop): String? = when (stop) {
        Background.Stop.STOPPED -> null
        Background.Stop.ON_PHONE -> WatchResult.ON_PHONE
        Background.Stop.FAILED -> WatchResult.FAILED
        Background.Stop.GONE -> WatchResult.GONE
    }

    private fun answerOf(id: String, problem: String?) = WatchResult(id, problem == null, problem)
}
