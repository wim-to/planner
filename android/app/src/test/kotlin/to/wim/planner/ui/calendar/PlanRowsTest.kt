package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.repo.PlannerData
import to.wim.planner.data.repo.PlannerState
import java.time.LocalDate
import java.time.ZoneId

class PlanRowsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val today = LocalDate.of(2026, 12, 5)

    private fun rows(vararg days: LocalDate, from: LocalDate = days.first(), to: LocalDate = days.last()) =
        PlanRows(days.map { PlanRow(it, emptyList(), emptyList(), false) }, from, to, today)

    @Test
    fun `a day asked for is its row, or the first after it`() {
        val r = rows(today.minusDays(20), today.minusDays(3), today, today.plusDays(2))
        assertEquals(2, r.index(today))
        assertEquals(2, r.todayRow)
        assertEquals(3, r.index(today.plusDays(1)))
        assertEquals(-1, r.index(today.plusDays(3)))
        assertEquals(-1, rows(today.minusDays(2)).todayRow)
    }

    @Test
    fun `the list holds the loaded days, also those without a row`() {
        val r = rows(today, from = today.minusDays(7), to = today.plusDays(7))
        assertTrue(r.holds(today.plusDays(7)))
        assertFalse(r.holds(today.plusDays(8)))
        assertFalse(PlanRows(emptyList(), null, null, today).holds(today))
    }

    @Test
    fun `more is wanted on the side that is running out`() {
        val days = (0L until 60L).map { today.plusDays(it) }
        val r = rows(*days.toTypedArray())
        assertTrue(r.wants(5, later = false, scrolling = false))
        assertFalse(r.wants(5, later = true, scrolling = false))
        assertTrue(r.wants(40, later = true, scrolling = false))
        assertFalse(r.wants(40, later = false, scrolling = false))
        assertFalse(PlanRows(emptyList(), null, null, today).wants(0, later = true, scrolling = true))
    }

    @Test
    fun `only loaded days get a row, a month starts once`() {
        val at = { d: LocalDate -> Dates.startOfDay(d, zone) }
        val event = { d: LocalDate -> CalEvent("work", d.toString(), "Feestdag", start = at(d), end = at(d.plusDays(1)), allDay = true) }
        val first = LocalDate.of(2026, 12, 1)
        val far = LocalDate.of(2027, 1, 4)
        val data = PlannerData(
            calendars = listOf(CalendarInfo("work", "Werk")),
            events = listOf(event(first.plusDays(1)), event(far), event(far.plusDays(1)), event(far.plusDays(40))),
            rangeFrom = at(first), rangeTo = at(far.plusDays(10)),
        )
        val model = CalendarModel(PlannerState(data = data), PlannerSettings(), at(today), zone)
        val r = PlanRows.of((0L until 90L).map { first.plusDays(it) }, model, today)
        assertEquals(listOf(first.plusDays(1), today, far, far.plusDays(1)), r.list.map { it.day })
        assertEquals(listOf(true, false, true, false), r.list.map { it.month })
        assertTrue(r.holds(far.plusDays(9)))
        assertFalse(r.holds(far.plusDays(10)))
    }

    @Test
    fun `a day with only a planned routine has its row (audit 2026-12-29, round 7)`() {
        val days = (0L until 30L).map { today.plusDays(it) }
        val planned = today.plusDays(9)
        val pills = Routine(id = "r1", name = "Pillen", times = listOf("08:00"))
        val data = PlannerData(rangeFrom = Dates.startOfDay(today, zone), rangeTo = Dates.startOfDay(today.plusDays(30), zone))
        val model = CalendarModel(
            PlannerState(data = data), PlannerSettings(), Dates.startOfDay(today, zone), zone,
            routines = listOf(pills), routineLogs = listOf(RoutineLog("l1", pills.key, planned.toString(), "08:00", "planned", 1)),
        )
        val r = PlanRows.of(days, model, today)
        assertEquals(listOf(today, planned), r.list.map { it.day })
        assertEquals(1, r.list.last().moments.size)
    }
}
