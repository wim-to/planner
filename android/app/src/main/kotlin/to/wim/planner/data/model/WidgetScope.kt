package to.wim.planner.data.model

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

    fun withCal(id: String, shown: Boolean) = copy(hiddenCals = if (shown) hiddenCals - id else hiddenCals + id)

    fun withProject(id: String, shown: Boolean) = copy(hiddenProjects = if (shown) hiddenProjects - id else hiddenProjects + id)

    /** Two lines: the hidden calendar ids, then the hidden project ids, each separated by tabs. */
    fun encode(): String = hiddenCals.sorted().joinToString(SEP) + "\n" + hiddenProjects.sorted().joinToString(SEP)

    companion object {
        const val PREFIX = "widget_"
        private const val SEP = "\t"

        /** The device store key of the widget with [appWidgetId]. */
        fun key(appWidgetId: Int) = "$PREFIX$appWidgetId"

        /** Null when the widget was never set up: it then shows what it showed before (#173). */
        fun decode(text: String?): WidgetScope? {
            if (text == null) return null
            val lines = text.split("\n")
            fun ids(i: Int) = lines.getOrNull(i).orEmpty().split(SEP).filter { it.isNotBlank() }.toSet()
            return WidgetScope(ids(0), ids(1))
        }
    }
}
