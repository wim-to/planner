package to.wim.planner.data.model

/**
 * The user's order of the calendars (Settings › Agenda's › Volgorde, top-level `calOrder`; Wim,
 * 2026-12-12): lists, the filter and calendar choices show the calendars in this order. The same
 * rules are in windows/src/lib/calendars.js (orderCalendars).
 */
object CalendarOrder {
    /** [calendars] with the ones in [order] first, then the rest with your own before the others, each as given. */
    fun sort(calendars: List<CalendarInfo>, order: List<String>): List<CalendarInfo> {
        val (mine, other) = SharedCalendars.group(calendars)
        val at = HashMap<String, Int>()
        order.forEachIndexed { i, id -> at.putIfAbsent(id, i) }
        return (mine + other).withIndex()
            .sortedBy { (i, c) -> at[c.id] ?: (order.size + i) }
            .map { it.value }
    }

    /** [calendars] in the order of [settings]. */
    fun sort(calendars: List<CalendarInfo>, settings: PlannerSettings): List<CalendarInfo> = sort(calendars, settings.calOrder)
}
