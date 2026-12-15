package to.wim.planner.data.model

/**
 * The calendar a project's time slots are kept in (Wim, 2026-12-15: every project has one). A
 * project that never chose one uses the main Google account's own calendar; the choice is saved
 * on the project the first time a slot is made, so the slot is recognised as that project's.
 * Windows/web: lib/slotCal.js.
 */
object SlotCalendar {
    /** The main account's own calendar that can be written to, or null (no Google account yet). */
    fun default(calendars: List<CalendarInfo>): String? {
        val own = calendars.filter { it.primary && it.writable }
        return (own.firstOrNull { it.acct == "main" } ?: own.firstOrNull())?.id
    }

    /** The project's time slot calendar: its own choice, else the default. Null only without a calendar. */
    fun of(project: Project?, calendars: List<CalendarInfo>): String? =
        if (project == null) null else project.slotCal ?: default(calendars)
}
