package to.wim.planner.data.model

/**
 * The tick circle (ui/components/TickCircle.kt, Wim 2026-12-16) as the widgets and the watch draw
 * it: a ring in the item's colour, filled as a pie per moment or per +1, filled with a check when
 * done. The same rules as the phone's task rows and RoutineTick, without Compose.
 */
object TickMarks {
    /** A task's ring: half filled while in progress (a Notion "in progress" or a ClickUp custom status), a check when done. */
    fun task(statusGroup: String?, done: Boolean): TickState = TickState(
        progress = if (!done && (statusGroup == "in_progress" || statusGroup == "custom")) 0.5f else 0f,
        done = done,
        canTick = false,
        canSkip = false,
        count = false,
    )

    /**
     * A row of the Routines widget or the watch ([Routines.widgetRows]) as the phone's tick
     * ([Routines.tickState]): a paused routine shows an empty ring; a count routine fills per +1
     * and shows the check once its target is reached (it can still go up); a routine of today fills
     * per moment done or skipped and shows the check when none is left, a cross when all were skipped.
     */
    fun routine(row: WidgetRoutine): TickState {
        val c = row.count
        if (row.routine.paused) return TickState(0f, done = false, canTick = false, canSkip = false, count = c != null)
        if (c != null) {
            val progress = (c.done.toFloat() / c.target.coerceAtLeast(1)).coerceIn(0f, 1f)
            return TickState(progress, done = c.done >= c.target, canTick = true, canSkip = false, count = true)
        }
        val states = row.states
        if (states.isEmpty()) return TickState(0f, done = false, canTick = false, canSkip = false, count = false)
        val closed = states.count { it.state == "done" || it.state == "skipped" }
        val left = closed < states.size
        return TickState(closed.toFloat() / states.size, done = !left, canTick = left, canSkip = left, count = false, skipped = states.all { it.state == "skipped" })
    }

    /** A planned routine moment in a widget's agenda ([CalMoment.state]): a check once done, a cross once skipped, else an empty ring. */
    fun moment(state: String?): TickState =
        TickState(0f, done = state == "done" || state == "skipped", canTick = false, canSkip = false, count = false, skipped = state == "skipped")

    /** The colour a routine shows in, as on the phone (RoutineCalendar.routineCatColor): its project's, else its category's. */
    fun routineColor(r: Routine, settings: PlannerSettings): String? =
        RoutineEvents.place(r, settings.routines?.cats.orEmpty(), settings.projects).color

    /** The colour a task's ring takes, as on the phone (CalendarModel.taskColor): its source's own, else its project's. */
    fun taskColor(t: Task, settings: PlannerSettings): String? =
        SourceColors.taskColor(settings.project(t.projectId), t.sourceKey)

    /** [progress] in steps of a tenth, so a drawn ring can be kept and drawn again for the same look. */
    fun step(progress: Float): Int = Math.round(progress.coerceIn(0f, 1f) * 10f)
}

/**
 * What a widget opens on the phone: one of the app's four places, in the bottom bar's order
 * (Calendar, Tasks, Routines, Time). Each is "tab:<MainTab id>" (MainScreen's open target).
 */
object PlaceTargets {
    const val CALENDAR = "tab:calendar"
    const val TASKS = "tab:tasks"
    const val ROUTINES = "tab:routines"
    const val TIME = "tab:time"

    val ALL = listOf(CALENDAR, TASKS, ROUTINES, TIME)
}
