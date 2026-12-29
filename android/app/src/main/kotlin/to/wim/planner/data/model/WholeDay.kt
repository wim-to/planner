package to.wim.planner.data.model

import to.wim.planner.watch.DayPart

/**
 * What takes a line above the hours (Wim, 2026-12-29: all-day events look like normal events, only
 * slimmer, and the Compact setting with its icons is gone) and in which order. Windows: lib/wholeDay.js.
 */
object WholeDay {
    /** Google's public holiday calendars end in this ("nl.be#holiday@group.v.calendar.google.com"). */
    private const val HOLIDAYS = "#holiday@group.v.calendar.google.com"

    /** Planner's birthdays calendar ends in this (GoogleCalendarClient.BIRTHDAYS). */
    private const val BIRTHDAYS = "#birthdays"

    /** Google's holiday calendars and the birthdays calendars: their days are no appointments. */
    fun isNote(calId: String): Boolean = calId.endsWith(HOLIDAYS) || calId.endsWith(BIRTHDAYS)

    /** A working location: on almost every workday, so Maand, the widgets and the watch leave it out. */
    fun isLocation(e: CalEvent?): Boolean = e?.eventType == StatusEvents.WORK_LOCATION

    /**
     * Whether [e] stands above the hours on the day [from, to): an all-day event, a working location, and
     * out of office that covers the whole day (for some hours it stays a striped block).
     */
    fun covers(e: CalEvent, from: Long, to: Long): Boolean =
        e.allDay || isLocation(e) || (e.eventType == StatusEvents.AWAY && e.start <= from && e.end >= to)

    /**
     * Whether something with times from [start] to [end] takes a day or longer: in Dag, 3 dagen and Week it is one bar
     * above the hours, with its times unchanged (Wim, 2026-12-29). Windows: isLong.
     */
    fun long(start: Long, end: Long): Boolean = DayPart.long(start, end)

    fun long(e: CalEvent): Boolean = !e.allDay && long(e.start, e.end)

    /**
     * Where an item for the whole day goes among the others: events in the order of the calendars
     * (`calOrder`; Wim, 2026-12-29), the longest first within a calendar, then by start; after them open
     * tasks brought to today, then tasks planned for the day.
     */
    data class Place(val group: Int, val calendar: Int, val length: Long, val start: Long, val title: String) : Comparable<Place> {
        override fun compareTo(other: Place): Int = ORDER.compare(this, other)
    }

    private val ORDER: Comparator<Place> = compareBy<Place>({ it.group }, { it.calendar }, { -it.length }, { it.start }, { it.title.lowercase() })

    /** Each calendar's place in the order of the lists ([CalendarOrder]). */
    fun rank(calendars: List<CalendarInfo>, settings: PlannerSettings): Map<String, Int> =
        CalendarOrder.sort(calendars, settings).withIndex().associate { (i, c) -> c.id to i }

    fun place(e: CalEvent, rank: Map<String, Int>): Place = Place(0, rank[e.calendarId] ?: Int.MAX_VALUE, e.end - e.start, e.start, e.title)

    /** [overdue]: brought to today, its planned day has passed. */
    fun place(t: Task, start: Long, overdue: Boolean): Place = Place(if (overdue) 1 else 2, 0, 0, start, t.title)

    /** A routine's moment for the whole day: under all the others, in its own order. */
    fun placeMoment(index: Int, title: String): Place = Place(3, 0, 0, index.toLong(), title)
}
