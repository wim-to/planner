package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.Routine
import java.time.LocalDate
import java.time.ZoneId

/** The same cases as windows/src/lib/scheduleWeeks.test.js. */
class ScheduleWeeksTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun dec(d: Int): LocalDate = LocalDate.of(2026, 12, 1).plusDays(d - 1L)
    private fun ms(d: Int, h: Int = 0) = dec(d).atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun item(id: String, start: Long, end: Long, allDay: Boolean, label: DayLabels.Kind? = null, overdue: Boolean = false) =
        AgendaItem(id, id, start, end, allDay, null, event = CalEvent("c", id, id, start = start, end = end, allDay = allDay), label = label, overdue = overdue)

    private fun whole(id: String, from: Int, until: Int, label: DayLabels.Kind? = null) = item(id, ms(from), ms(until + 1), true, label)
    private fun timed(id: String, d: Int) = item(id, ms(d, 9), ms(d, 10), false)

    private fun list(from: Int, count: Int, items: List<AgendaItem>) = (0 until count).map { i ->
        val day = dec(from + i)
        day to items.filter { it.start < Dates.startOfDay(day.plusDays(1), zone) && it.end > Dates.startOfDay(day, zone) }
    }

    @Test
    fun `an item of whole days spans them, an item of one day or with a few hours does not`() {
        assertEquals(ScheduleWeeks.Span(dec(29), dec(31)), ScheduleWeeks.span(whole("a", 29, 31), zone))
        assertNull(ScheduleWeeks.span(whole("a", 29, 29), zone))
        assertNull(ScheduleWeeks.span(timed("a", 29), zone))
        assertNull(ScheduleWeeks.span(whole("a", 29, 31, DayLabels.Kind.LOCATION), zone))
        assertNull(ScheduleWeeks.span(item("a", ms(29), ms(31), true, overdue = true), zone))
    }

    @Test
    fun `the list has a block per week, with every day of it`() {
        val weeks = ScheduleWeeks.weeks(list(28, 14, emptyList()), 1, zone)
        assertEquals(listOf(Triple(dec(28), dec(34), 7), Triple(dec(35), dec(41), 7)), weeks.map { Triple(it.start, it.end, it.days.size) })
        // Sunday first.
        assertEquals(listOf(dec(27) to 7, dec(34) to 1), ScheduleWeeks.weeks(list(27, 8, emptyList()), 7, zone).map { it.start to it.days.size })
        // A day that still loads is no empty one.
        assertNull(ScheduleWeeks.weeks(listOf(dec(28) to null), 1, zone)[0].days[0].long)
    }

    @Test
    fun `an item of several days is on every day of it, and says which day that is`() {
        val trip = whole("trip", 30, 36)
        val (one, two) = ScheduleWeeks.weeks(list(28, 14, listOf(trip, timed("call", 30))), 1, zone)
        assertEquals(listOf(0, 0, 1, 1, 1, 1, 1), one.days.map { it.long!!.size })
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0), two.days.map { it.long!!.size })
        assertEquals(listOf("call"), one.days[2].items.map { it.key })
        assertEquals(ScheduleWeeks.Part(6, 7), ScheduleWeeks.part(trip, two.days[0].day, zone))
        assertNull(ScheduleWeeks.part(timed("call", 30), dec(30), zone))
    }

    @Test
    fun `one with times says when it starts and ends, one that only passes midnight is an ordinary item`() {
        val fair = item("fair", ms(29, 18), ms(31, 16), false)
        assertEquals(
            listOf(ScheduleWeeks.Part(1, 3, from = ms(29, 18)), ScheduleWeeks.Part(2, 3), ScheduleWeeks.Part(3, 3, until = ms(31, 16))),
            (29..31).map { ScheduleWeeks.part(fair, dec(it), zone) },
        )
        assertNull(ScheduleWeeks.span(item("party", ms(29, 18), ms(30, 2), false), zone))
    }

    @Test
    fun `whole days above the hours say which day it is, an old task brought to today does not`() {
        assertEquals(ScheduleWeeks.Part(2, 3), ScheduleWeeks.part(ms(29), ms(32), dec(30), zone))
        assertNull(ScheduleWeeks.part(ms(29), ms(30), dec(29), zone))
        assertNull(ScheduleWeeks.part(ms(10), ms(12), dec(30), zone))
    }

    @Test
    fun `several of them keep their order from day to day, also one of a compact calendar`() {
        val (week) = ScheduleWeeks.weeks(list(28, 7, listOf(whole("b", 29, 30, DayLabels.Kind.CALENDAR), whole("a", 28, 31), whole("c", 29, 31))), 1, zone)
        assertEquals(listOf("a", "acb", "acb", "ac", "", "", ""), week.days.map { d -> d.long!!.joinToString("") { it.key } })
        assertEquals(0, week.days[1].labels.size)
    }

    @Test
    fun `a week of the small month has two lines at most, and a block for everything else`() {
        val items = listOf(whole("a", 28, 31), whole("b", 28, 30), whole("c", 28, 29)) + (0 until 10).map { timed("t$it", 28) } + whole("home", 28, 28, DayLabels.Kind.LOCATION)
        val routine = CalMoment("r", "2026-12-30", Routine(name = "r"), null, "planned", null)
        val small = ScheduleWeeks.small(list(28, 7, items).map { it.second }, List(7) { if (it == 2) listOf(routine) else emptyList() }, zone) { null }
        assertEquals(listOf(listOf("a", 0, 3, 0), listOf("b", 0, 2, 1)), small.lines.map { listOf(it.item.key, it.first, it.last, it.line) })
        assertEquals(listOf(8, 1, 1, 0, 0, 0, 0), small.blocks.map { it.size })
        assertEquals("c", (small.blocks[0][0] as AgendaItem).key)
        assertEquals(routine, small.blocks[2][0])
    }
}
