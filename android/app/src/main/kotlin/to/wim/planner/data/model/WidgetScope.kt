package to.wim.planner.data.model

import to.wim.planner.data.repo.PlannerState
import to.wim.planner.watch.WatchFilter

/**
 * What one placed widget leaves out (Wim, 2026-12-07, #173): its own calendars and projects,
 * chosen when it is placed or with a long press on it, apart from the app's filters. Kept on this
 * phone only (device store, key [key]); the calendars come from the ones on in Settings.
 * Plain, so it runs on the JVM.
 */
data class WidgetScope(val hiddenCals: Set<String> = emptySet(), val hiddenProjects: Set<String> = emptySet()) {
    fun calShown(id: String) = id !in hiddenCals

    fun projectShown(id: String) = id !in hiddenProjects

    fun events(list: List<CalEvent>): List<CalEvent> = if (hiddenCals.isEmpty()) list else list.filter { calShown(it.calendarId) }

    fun tasks(list: List<Task>): List<Task> = if (hiddenProjects.isEmpty()) list else list.filter { projectShown(it.projectId) }

    fun entries(list: List<TimeEntry>): List<TimeEntry> = if (hiddenProjects.isEmpty()) list else list.filter { projectShown(it.projectId) }

    /** [st] with only what this choice shows: the calendars' events, the projects' tasks and time. */
    fun state(st: PlannerState): PlannerState {
        if (hiddenCals.isEmpty() && hiddenProjects.isEmpty()) return st
        val d = st.data
        val data = d.copy(
            events = events(d.events),
            ahead = events(d.ahead),
            tasks = tasks(d.tasks),
            entries = entries(d.entries),
            recent = entries(d.recent),
        )
        return st.copy(data = data, toggl = entries(st.toggl))
    }

    fun withCal(id: String, shown: Boolean) = copy(hiddenCals = if (shown) hiddenCals - id else hiddenCals + id)

    fun withProject(id: String, shown: Boolean) = copy(hiddenProjects = if (shown) hiddenProjects - id else hiddenProjects + id)

    /** [list] without the routines of the hidden projects (the Routines widget; routines follow their project). */
    fun routines(list: List<Routine>, projects: List<Project>): List<Routine> =
        if (hiddenProjects.isEmpty()) list else list.filter { projectShown(Routines.projectIdOf(it, projects)) }

    /** Two lines: the hidden calendar ids, then the hidden project ids, each separated by tabs. */
    fun encode(): String = hiddenCals.sorted().joinToString(SEP) + "\n" + hiddenProjects.sorted().joinToString(SEP)

    companion object {
        const val PREFIX = "widget_"
        private const val SEP = "\t"

        /** The calendars on in Settings, and the slot calendars: the ones a widget or the watch can show. */
        fun calendars(calendars: List<CalendarInfo>, settings: PlannerSettings): List<CalendarInfo> =
            CalendarOrder.sort(calendars.filter { settings.cal[it.id]?.on != false || it.id in settings.plannerCalendars }, settings)

        /** What the watch leaves out ([WatchFilter], chosen on the watch), as a widget's choice. */
        fun of(filter: WatchFilter?): WidgetScope =
            if (filter == null) WidgetScope() else WidgetScope(filter.hiddenCals.toSet(), filter.hiddenProjects.toSet())

        /** The device store key of the widget with [appWidgetId]. */
        fun key(appWidgetId: Int) = "$PREFIX$appWidgetId"

        /** Null when the widget was never set up: it then shows what it showed before (#173). */
        fun decode(text: String?): WidgetScope? {
            if (text == null) return null
            val lines = text.split("\n")
            fun ids(i: Int) = lines.getOrNull(i).orEmpty().split(SEP).filter { it.isNotBlank() }.toSet()
            // A third line of routine categories of before is left out: the widget follows projects now.
            return WidgetScope(ids(0), ids(1))
        }
    }
}
