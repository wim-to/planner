package to.wim.planner.data.model

import java.time.LocalDate

/**
 * One list of tasks and routines in the calendar's drawer (Wim, 2026-12-15: "both are for planning
 * or ticking off"). Grouped by when ([byWhen]: a routine's plan section goes in the deadline group
 * of the same span) or per project ([byProject]: a routine in the project that holds its category).
 * Windows: lib/todoList.js.
 */
object TodoList {
    /** A group of the list by when: its tasks still to plan and its routines. */
    data class WhenGroup(val group: DeadlineGroup, val tasks: List<Task>, val routines: List<Routine>)

    /** A group of the list per project (null: no project). */
    data class ProjectGroup(val projectId: String?, val project: Project?, val tasks: List<Task>, val routines: List<Routine>)

    /** The deadline group of a routine plan section ([Routines.planSections]). */
    fun groupOf(kind: String): DeadlineGroup = when (kind) {
        "today", "day" -> DeadlineGroup.Today
        "week" -> DeadlineGroup.RestOfWeek
        "month" -> DeadlineGroup.RestOfMonth
        else -> DeadlineGroup.Later
    }

    /**
     * Tasks by deadline group and routines by period, together in the groups' order; each routine once.
     * Those not due [today] (section "other") go by their next date, as a task with that deadline (Wim,
     * 2026-12-27), the soonest first; without one: Later.
     */
    fun byWhen(taskGroups: List<TaskGroup>, sections: List<PlanSection>, today: LocalDate, weekStart: Int = 1): List<WhenGroup> {
        val seen = HashSet<String>()
        val routines = HashMap<DeadlineGroup, MutableList<Routine>>()
        for (s in sections) {
            val due = if (s.kind == "other") s.routines.associateWith { Routines.nextDue(it, today) } else emptyMap()
            for (r in s.routines.sortedBy { due[it] ?: LocalDate.MAX }) {
                if (!seen.add(r.id.orEmpty())) continue
                val group = due[r]?.let { TaskGrouping.groupOf(it, today, weekStart) } ?: groupOf(s.kind)
                routines.getOrPut(group) { mutableListOf() }.add(r)
            }
        }
        val tasks = taskGroups.associate { it.group to it.open }
        return DeadlineGroup.entries.mapNotNull { g ->
            val t = tasks[g].orEmpty()
            val r = routines[g].orEmpty()
            if (t.isEmpty() && r.isEmpty()) null else WhenGroup(g, t, r)
        }
    }

    /** Tasks and routines per project, in the projects' order; the rest (no project) last. */
    fun byProject(tasks: List<ProjectTasks>, routines: List<Routine>, projects: List<Project>): List<ProjectGroup> {
        val known = projects.map { it.id }.toSet()
        val byTask = tasks.associateBy { it.projectId?.takeIf { id -> id in known } }
        val byRoutine = routines.groupBy { RoutineEvents.routineProject(it, projects)?.id }
        val out = projects.mapNotNull { p ->
            val t = byTask[p.id]?.tasks.orEmpty()
            val r = byRoutine[p.id].orEmpty()
            if (t.isEmpty() && r.isEmpty()) null else ProjectGroup(p.id, p, t, r)
        }
        val restT = byTask[null]?.tasks.orEmpty()
        val restR = byRoutine[null].orEmpty()
        return if (restT.isEmpty() && restR.isEmpty()) out else out + ProjectGroup(null, null, restT, restR)
    }
}
