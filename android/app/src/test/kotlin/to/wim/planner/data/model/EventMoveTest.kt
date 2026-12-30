package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Dragging an event to another day, as on Windows and the website (eventMove.test.js). */
class EventMoveTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)
    private fun midnight(y: Int, m: Int, d: Int) = Dates.startOfDay(day(y, m, d), zone)
    private fun allDay(from: LocalDate, until: LocalDate) =
        CalEvent("cal", "e", "Trip", start = Dates.startOfDay(from, zone), end = Dates.startOfDay(until, zone), allDay = true)

    @Test
    fun `an all-day event moves to the day it starts on now`() {
        val e = allDay(day(2026, 12, 14), day(2026, 12, 15))
        assertEquals(midnight(2026, 12, 17) to midnight(2026, 12, 18), EventMove.startOn(e, day(2026, 12, 17), zone))
        assertEquals(midnight(2026, 12, 11) to midnight(2026, 12, 12), EventMove.startOn(e, day(2026, 12, 11), zone))
    }

    @Test
    fun `a multi-day event keeps its length and the day it was picked up on`() {
        // Monday to Wednesday, picked up on Tuesday (the bar's second day) and let go on Friday: Thursday to Saturday.
        val e = allDay(day(2026, 12, 14), day(2026, 12, 17))
        val grab = EventMove.grabMinutes(e, day(2026, 12, 14), x = 150f, dayPx = 100f, span = 3, zone = zone)
        val start = EventMove.startDay(day(2026, 12, 18), grab)
        assertEquals(day(2026, 12, 17), start)
        assertEquals(midnight(2026, 12, 17) to midnight(2026, 12, 20), EventMove.startOn(e, start, zone))
    }

    @Test
    fun `a bar that began before the days shown counts the days before it`() {
        // Started on Saturday; the week shown starts on Monday, picked up there.
        val e = allDay(day(2026, 12, 12), day(2026, 12, 16))
        val grab = EventMove.grabMinutes(e, day(2026, 12, 14), x = 10f, dayPx = 100f, span = 2, zone = zone)
        assertEquals(day(2026, 12, 13), EventMove.startDay(day(2026, 12, 15), grab))
    }

    @Test
    fun `an event with times over several days moves by its bar and keeps its times (Wim, 2026-12-29)`() {
        // Monday 19:30 to Thursday 19:00, picked up on Wednesday and let go on Friday.
        val e = CalEvent("cal", "t", "Trip", start = Dates.at(day(2026, 12, 14), 19 * 60 + 30, zone), end = Dates.at(day(2026, 12, 17), 19 * 60, zone))
        assertTrue(EventMove.byDays(e))
        assertFalse(EventMove.byDays(e.copy(end = e.start + 3 * Dates.HOUR)))
        val grab = EventMove.grabMinutes(e, day(2026, 12, 14), x = 250f, dayPx = 100f, span = 4, zone = zone)
        val start = EventMove.startDay(day(2026, 12, 18), grab)
        assertEquals(day(2026, 12, 16), start)
        val moved = EventMove.shiftDays(e, 2, zone)
        assertEquals(Dates.at(day(2026, 12, 16), 19 * 60 + 30, zone) to Dates.at(day(2026, 12, 19), 19 * 60, zone), moved)
    }

    @Test
    fun `a move over a clock change stays on whole days`() {
        val e = allDay(day(2026, 3, 27), day(2026, 3, 28))
        assertEquals(midnight(2026, 3, 31) to midnight(2026, 4, 1), EventMove.startOn(e, day(2026, 3, 31), zone))
    }

    @Test
    fun `a timed event keeps its times on another day`() {
        val start = Dates.at(day(2026, 12, 14), 9 * 60 + 30, zone)
        val e = CalEvent("cal", "m", "Meeting", start = start, end = start + 90 * Dates.MINUTE)
        val (s, end) = EventMove.shiftDays(e, 2, zone)
        assertEquals(Dates.at(day(2026, 12, 16), 9 * 60 + 30, zone), s)
        assertEquals(s + 90 * Dates.MINUTE, end)
    }

    @Test
    fun `only your own events on a writable calendar drag, never a birthday`() {
        val e = allDay(day(2026, 12, 14), day(2026, 12, 15))
        assertTrue(EventMove.canDrag(e, writable = true))
        assertFalse(EventMove.canDrag(e, writable = false))
        assertFalse(EventMove.canDrag(e.copy(eventType = "birthday"), writable = true))
        assertFalse(EventMove.canDrag(e.copy(organizerSelf = false, attendees = listOf(Attendee("a@b.c"))), writable = true))
    }

    @Test
    fun `an invitation whose guest list is hidden can't be dragged (audit 2026-12-23, round 8)`() {
        val e = CalEvent("c", "e", "Overleg", start = 0, end = 3_600_000, attendees = listOf(Attendee("me@x.be", self = true)))
        assertFalse(EventMove.canDrag(e.copy(organizerSelf = false), writable = true))
        assertTrue(EventMove.canDrag(e, writable = true))
        assertTrue(EventMove.canDrag(e.copy(organizerSelf = false, attendees = emptyList()), writable = true))
    }

    @Test
    fun `a task over several days or past midnight is held on one of them, an overdue one is not`() {
        fun task(ps: String, pe: String?) = Task(id = "t", kind = SourceKind.NOTION, url = "u", projectId = "p", sourceKey = "s", title = "t", statusGroup = "to_do", ps = ps, pe = pe)
        val monday = day(2026, 12, 14)
        fun grab(t: Task, today: LocalDate) = EventMove.grabDays(t, today, monday, x = 150f, dayPx = 100f, span = 3, zone = zone)
        val days = task("2026-12-14", "2026-12-16")
        assertEquals(1L, grab(days, monday))
        assertEquals(1L, grab(task("2026-12-14T19:30:00+01:00", "2026-12-17T19:00:00+01:00"), monday))
        assertEquals(0L, grab(days, day(2026, 12, 20)))
        // One night, picked up in its second day's row (audit 2026-12-29, round 7).
        val night = task("2026-12-14T23:00:00+01:00", "2026-12-15T01:00:00+01:00")
        fun row(t: Task, day: LocalDate) = EventMove.grabDays(t, monday, day, 0f, 1f, 1, zone)
        assertEquals(1L, row(night, monday.plusDays(1)))
        assertEquals(0L, row(night, monday))
        assertEquals(0L, row(task("2026-12-14T09:00:00+01:00", "2026-12-14T10:00:00+01:00"), monday))
    }
}
