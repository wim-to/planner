package to.wim.planner.data.model

import java.time.ZoneId

/**
 * The default order of tasks in every list and picker (Wim, 2026-12-11): deadline first, then
 * planning (a whole day at its start), tasks without either after those with one, then by title.
 * Windows: lib/taskOrder.js.
 */
object TaskOrder {
    /** The order; [tie] breaks a tie before the title (Taken's deadline groups: the project's place in the settings). */
    fun comparator(zone: ZoneId, tie: Comparator<Task>? = null): Comparator<Task> {
        val byDates = compareBy<Task, Long?>(nullsLast()) { Dates.parse(it.deadlineFull ?: it.deadline, zone) }
            .thenBy(nullsLast()) { Dates.parse(it.ps, zone) }
        return (if (tie != null) byDates.then(tie) else byDates).thenBy { it.title.lowercase() }
    }

    /** [tasks] in the default order. */
    fun sorted(tasks: List<Task>, zone: ZoneId = ZoneId.systemDefault()): List<Task> = tasks.sortedWith(comparator(zone))
}
