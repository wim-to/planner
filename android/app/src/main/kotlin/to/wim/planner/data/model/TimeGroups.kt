package to.wim.planner.data.model

/** One block of the time list per project; [project] is null for entries without a (known) project. */
data class TimeGroup(val project: Project?, val entries: List<TimeEntry>, val minutes: Long)

/**
 * Time entries grouped per project (the "Per project groeperen" switch in "Tijd", synced setting
 * groupByProject; the same rules as the Windows app and the website). Groups follow the project order
 * of the settings, the entries without a project (or of a removed one) form the last group, the order
 * of the entries inside a group is the order they came in.
 */
object TimeGroups {
    fun byProject(entries: List<TimeEntry>, projects: List<Project>, now: Long): List<TimeGroup> {
        val known = projects.map { it.id }.toSet()
        val byKey = entries.groupBy { if (it.projectId in known) it.projectId else null }
        val groups = projects.mapNotNull { p -> byKey[p.id]?.let { TimeGroup(p, it, TimeTracking.minutes(it, now)) } }
        val rest = byKey[null]
        return if (rest != null) groups + TimeGroup(null, rest, TimeTracking.minutes(rest, now)) else groups
    }
}
