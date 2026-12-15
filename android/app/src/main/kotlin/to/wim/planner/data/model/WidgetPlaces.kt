package to.wim.planner.data.model

/**
 * What the place widgets show (docs/redesign/desktop-watch-widgets.md section 3), picked out of
 * [PlaceViews] without Android so it runs on the JVM: the Routines widget's groups, the Project
 * widget and the small Overzicht widget.
 */
object WidgetPlaces {
    /**
     * The Routines widget's rows per project in the project order (redesign step 3), "Zonder
     * project" last, when they belong to more than one; otherwise one group without a heading (null).
     * Within a group the rows keep their order (the ones with something left first).
     */
    fun routineGroups(rows: List<WidgetRoutine>, projects: List<Project>): List<Pair<Project?, List<WidgetRoutine>>> {
        if (rows.isEmpty()) return emptyList()
        val byProject = rows.groupBy { Routines.projectOf(it.routine, projects)?.id }
        if (byProject.size < 2) return listOf(null to rows)
        return projects.mapNotNull { p -> byProject[p.id]?.let { p to it } } + listOfNotNull(byProject[null]?.let { null to it })
    }

    /**
     * The Project widget: [project]'s goal for the week ([goal]; null without one), whether it
     * [tracks] time (▶ / ■ and Blok plannen), its open [tasks] for today (at a time first, in time
     * order, then Nog te doen's), its [late] tasks and its routines of today ([routines], the Routines
     * widget's rows). [plus]: what "+" makes, a task, or a routine for a project with only routines.
     */
    data class ProjectToday(
        val project: Project,
        val goal: GoalRow?,
        val tracks: Boolean,
        val tasks: List<Task>,
        val late: List<PlaceViews.LateTask>,
        val routines: List<WidgetRoutine>,
        val plus: NewKind,
    ) {
        /** Nothing to show under the header. */
        val empty: Boolean get() = tasks.isEmpty() && late.isEmpty() && routines.isEmpty()
    }

    fun projectToday(
        project: Project,
        today: PlaceViews.Today,
        rows: List<WidgetRoutine>,
        projects: List<Project>,
        goal: GoalRow? = null,
        allRoutines: List<Routine> = emptyList(),
    ): ProjectToday {
        val mine = { t: Task -> t.projectId == project.id }
        val timed = (today.now?.tasks.orEmpty() + today.later.flatMap { listOfNotNull(it.item.task) + it.item.tasks }).filter { !it.done }
        val tasks = (timed + today.todo.mapNotNull { it.task }).filter(mine).distinctBy { it.id }
        val late = today.late.filter { mine(it.task) }
        val routines = rows.filter { Routines.projectOf(it.routine, projects)?.id == project.id }
        val hasRoutines = allRoutines.any { !it.paused && Routines.projectOf(it, projects)?.id == project.id }
        val tracks = project.time != null || project.toggl != null
        val plus = if (project.sources.isEmpty() && hasRoutines) NewKind.ROUTINE else NewKind.TASK
        return ProjectToday(project, goal?.takeIf { tracks }, tracks, tasks, late, routines, plus)
    }

    /**
     * The small (2×2) Overzicht widget: the week's [tracked] time against all weekly goals together
     * ([goal]; null without any), routines done of due ([routinesDone], [routinesDue]; null without
     * routines) and the [late] tasks.
     */
    data class Compact(val tracked: Long?, val goal: Long?, val routinesDone: Int?, val routinesDue: Int?, val late: Int)

    fun compact(o: PlaceViews.Overview): Compact {
        val goals = o.cards.mapNotNull { it.goal }
        return Compact(
            o.totals.time?.minutes,
            goals.takeIf { it.isNotEmpty() }?.sumOf { it.goal },
            o.totals.routines?.done,
            o.totals.routines?.total,
            o.totals.tasks.late,
        )
    }

    /**
     * The Nu widget's line under a running timer: the block or appointment it runs in (Vandaag's Nu
     * card), null when it runs on its own.
     */
    fun blockName(today: PlaceViews.Today): String? =
        today.now?.takeIf { it.timer != null }?.item?.item?.title?.takeIf { it.isNotBlank() }
}
