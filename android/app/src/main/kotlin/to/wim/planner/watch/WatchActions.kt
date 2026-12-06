package to.wim.planner.watch

import to.wim.planner.PlannerApp
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.notify.Background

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
