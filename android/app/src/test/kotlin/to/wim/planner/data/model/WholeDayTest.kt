package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WholeDayTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.of(2026, 12, 24)
    private val from = Dates.startOfDay(day, zone)
    private val to = Dates.startOfDay(day.plusDays(1), zone)

    private fun event(cal: String, title: String, days: Long = 1, start: Long = from) =
        CalEvent(cal, title, title, start = start, end = start + days * Dates.DAY, allDay = true)

    @Test
    fun `items follow the order of the calendars, then the longest, then the first`() {
        val rank = mapOf("birthdays" to 0, "work" to 1)
        val items = listOf(
            event("work", "Beurs"),
            event("work", "Reis", days = 5),
            event("birthdays", "Lisa"),
            event("work", "Reis van gisteren", days = 5, start = from - Dates.DAY),
            event("birthdays", "Jan"),
        )
        assertEquals(listOf("Jan", "Lisa", "Reis van gisteren", "Reis", "Beurs"), items.sortedBy { WholeDay.place(it, rank) }.map { it.title })
    }

    @Test
    fun `an unknown calendar comes last, tasks and routines after every event`() {
        val task = Task(id = "t", kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "s", title = "Bellen")
        val places = listOf(
            WholeDay.placeMoment(0, "Lopen"), WholeDay.place(task, from, false), WholeDay.place(task, from, true),
            WholeDay.place(event("gone", "Weg"), mapOf("work" to 0)), WholeDay.place(event("work", "Beurs"), mapOf("work" to 0)),
        )
        assertEquals(places.reversed(), places.sorted())
    }

    @Test
    fun `out of office for some hours stays a block, for the whole day it stands above the hours`() {
        val hours = CalEvent("work", "a", "Weg", start = from + 9 * Dates.HOUR, end = from + 12 * Dates.HOUR, eventType = StatusEvents.AWAY)
        assertFalse(WholeDay.covers(hours, from, to))
        assertTrue(WholeDay.covers(hours.copy(start = from - Dates.DAY, end = to), from, to))
        assertTrue(WholeDay.covers(hours.copy(eventType = StatusEvents.WORK_LOCATION), from, to))
        assertFalse(WholeDay.covers(hours.copy(eventType = "default"), from, to))
        assertTrue(WholeDay.covers(event("work", "Beurs"), from, to))
    }

    @Test
    fun `an event with times of a day or longer is one bar above the hours, a shorter one stays in them (Wim, 2026-12-29)`() {
        val trip = CalEvent("work", "a", "Reis", start = from + 19 * Dates.HOUR, end = from + 19 * Dates.HOUR + 3 * Dates.DAY)
        assertTrue(WholeDay.long(trip))
        assertTrue(WholeDay.long(trip.copy(end = trip.start + Dates.DAY)))
        assertFalse(WholeDay.long(trip.copy(end = trip.start + Dates.DAY - Dates.MINUTE)))
        // Past midnight, but short.
        assertFalse(WholeDay.long(trip.copy(end = trip.start + 7 * Dates.HOUR)))
        assertFalse(WholeDay.long(event("work", "Beurs", days = 5)))
        // It takes its place in the order of the calendars.
        val rank = mapOf("birthdays" to 0, "work" to 1)
        assertEquals(listOf("Lisa", "Reis", "Beurs"), listOf(event("work", "Beurs"), trip, event("birthdays", "Lisa")).sortedBy { WholeDay.place(it, rank) }.map { it.title })
    }

    @Test
    fun `holidays and birthdays are no appointments`() {
        assertTrue(WholeDay.isNote("nl.be#holiday@group.v.calendar.google.com"))
        assertTrue(WholeDay.isNote("me@example.com#birthdays"))
        assertFalse(WholeDay.isNote("me@example.com"))
    }
}
