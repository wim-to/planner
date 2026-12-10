package to.wim.planner.data.model

/**
 * "Timer starten" on an event or time slot that belongs to a project (Wim, 2026-12-10).
 * Windows/web: lib/eventTimer.js (the same rules).
 */
object EventTimer {
    /** What the new-timer form starts with: the project, the description and the linked task. */
    data class Start(val projectId: String, val description: String, val task: Task?)

    /**
     * What a timer started from [event] fills in, or null when it has no project that tracks time.
     * The project: a slot's own ([slotProjectId], [isSlot]), else the event's (Project row), else the
     * project of its first open linked task that tracks time. The linked task: the first open Notion
     * task of that project among the event's [tasks] (a slot's in its order, a meeting's linked
     * tasks; a time entry links only to a Notion page). The description: the event's title; for a
     * slot, whose title is its project's name, the linked task's title (empty without one).
     * Out of office and a working location never start a timer.
     */
    fun of(event: CalEvent, isSlot: Boolean, slotProjectId: String?, tasks: List<Task>, projects: List<Project>): Start? {
        if (event.eventType == StatusEvents.AWAY || event.eventType == StatusEvents.WORK_LOCATION) return null
        val timed = NewKinds.timerProjects(projects)
        val open = tasks.filter { !it.done }
        val project = when {
            isSlot -> timed.firstOrNull { it.id == slotProjectId }
            event.projectId != null -> timed.firstOrNull { it.id == event.projectId }
            else -> open.firstNotNullOfOrNull { t -> timed.firstOrNull { it.id == t.projectId } }
        } ?: return null
        val task = if (NewKinds.isToggl(project)) null else open.firstOrNull { it.projectId == project.id && it.kind == SourceKind.NOTION }
        return Start(project.id, if (isSlot) task?.title.orEmpty() else event.title, task)
    }
}
