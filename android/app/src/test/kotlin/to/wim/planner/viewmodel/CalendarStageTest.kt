package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** The same rules as windows/src/lib/calendarStage.test.js. */
class CalendarStageTest {
    private val m = CalView.MONTH
    private val w = CalView.WEEK
    private val stops = mapOf(m to 280f, w to 60f)

    @Test
    fun `two stages, the list of an older version is the month`() {
        assertEquals(listOf(m, w), CalendarStage.STAGES)
        assertEquals(m, CalendarStage.of(CalView.SCHEDULE))
        assertEquals(m, CalendarStage.of(m))
        for (v in listOf(w, CalView.DAY, CalView.THREE_DAYS)) assertEquals(w, CalendarStage.of(v))
        assertEquals(listOf(w, m), listOf(m, w).map(CalendarStage::other))
    }

    @Test
    fun `an open list of tasks brings the hours, unless the month was opened again since`() {
        assertEquals(w, CalendarStage.of(m, sheetOpen = true, sheetWeek = true))
        assertEquals(m, CalendarStage.of(m, sheetOpen = true, sheetWeek = false))
        assertEquals(m, CalendarStage.of(m, sheetOpen = false, sheetWeek = true))
        assertEquals(w, CalendarStage.of(w, sheetOpen = false, sheetWeek = true))
    }

    @Test
    fun `a handle pulled a little stays, further it lets go in the other stage`() {
        assertEquals(m, CalendarStage.release(stops, m, 255f))
        assertEquals(w, CalendarStage.release(stops, m, 240f))
        assertEquals(w, CalendarStage.release(stops, w, 85f))
        assertEquals(m, CalendarStage.release(stops, w, 95f))
        // Nothing further that way.
        assertEquals(m, CalendarStage.release(stops, m, 400f))
    }

    @Test
    fun `in a very low window more than half the way is enough`() {
        val low = mapOf(m to 80f, w to 40f)
        assertEquals(m, CalendarStage.release(low, m, 62f))
        assertEquals(w, CalendarStage.release(low, m, 58f))
    }

    @Test
    fun `Vandaag counts a small month scrolled to another month as away`() {
        val today = java.time.LocalDate.of(2026, 12, 28)
        assertEquals(true, CalendarStage.onMonth(null, today))
        assertEquals(true, CalendarStage.onMonth(today.withDayOfMonth(1), today))
        assertEquals(false, CalendarStage.onMonth(today.plusMonths(1), today))
    }

    @Test
    fun `while pulled the stage nearest to the finger shows`() {
        assertEquals(m, CalendarStage.nearest(stops, 200f))
        assertEquals(w, CalendarStage.nearest(stops, 100f))
    }

    @Test
    fun `overlapping hours count once`() {
        val h = 3_600_000L
        assertEquals(0, CalendarStage.plannedMinutes(emptyList()))
        assertEquals(180, CalendarStage.plannedMinutes(listOf(9 * h to 11 * h, 10 * h to 12 * h, 10 * h to 11 * h)))
        assertEquals(120, CalendarStage.plannedMinutes(listOf(13 * h to 14 * h, 9 * h to 10 * h)))
    }

    @Test
    fun `the small month keeps the chosen day in sight`() {
        assertEquals(10, CalendarStage.smallMonthTop(10, 12, 5))
        assertEquals(11, CalendarStage.smallMonthTop(10, 15, 5))
        assertEquals(14, CalendarStage.smallMonthTop(10, 15, 2))
        assertEquals(8, CalendarStage.smallMonthTop(10, 8, 5))
    }

    @Test
    fun `the arrows go to the first of a month, today in its own month`() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals(LocalDate.of(2027, 1, 1), CalendarStage.stepMonth(today, true, today))
        assertEquals(today, CalendarStage.stepMonth(LocalDate.of(2027, 1, 31), false, today))
    }
}
