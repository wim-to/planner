package to.wim.planner.data.model

import java.time.ZoneId

/**
 * Keeps all-day events on their own dates when the phone's time zone changes (travelling).
 * An all-day event is kept as midnight in the zone it was placed in; after a zone change that
 * moment falls on another day, so it is placed at midnight of the same dates in the new zone.
 * Timed events are moments and stay as they are: they are shown in the phone's zone.
 */
object AllDayZone {
    fun event(e: CalEvent, from: ZoneId, to: ZoneId): CalEvent {
        if (!e.allDay || from == to) return e
        val first = Dates.dayOf(e.start, from)
        val after = Dates.dayOf(e.end, from).let { if (it.isAfter(first)) it else first.plusDays(1) }
        return e.copy(start = Dates.startOfDay(first, to), end = Dates.startOfDay(after, to))
    }

    /** The same list when nothing moves, so nothing is redrawn. */
    fun events(list: List<CalEvent>, from: ZoneId, to: ZoneId): List<CalEvent> =
        if (from == to || list.none { it.allDay }) list else list.map { event(it, from, to) }

    /** A zone id as saved, or null when it is missing or unknown. */
    fun zoneOf(id: String?): ZoneId? = id?.let { runCatching { ZoneId.of(it) }.getOrNull() }
}
