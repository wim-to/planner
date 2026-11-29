package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarRangeTest {
    @Test
    fun swipeInThreeDaysMovesByTheColumnsDragged() {
        assertEquals(1, CalendarRange.swipeDays(-130f, 300f, 3, false))
        assertEquals(2, CalendarRange.swipeDays(210f, 300f, 3, false))
        assertEquals(3, CalendarRange.swipeDays(-400f, 300f, 3, false))
    }

    @Test
    fun shortSwipeStaysUnlessFlung() {
        assertEquals(0, CalendarRange.swipeDays(-30f, 300f, 3, false))
        assertEquals(1, CalendarRange.swipeDays(-30f, 300f, 3, true))
    }

    @Test
    fun stepStillMovesAWholePeriod() {
        val d = LocalDate.of(2026, 12, 3)
        assertEquals(d.plusDays(3), CalendarRange.step(CalView.THREE_DAYS, d, true))
        assertEquals(d.plusWeeks(1), CalendarRange.step(CalView.WEEK, d, true))
    }

    @Test
    fun `the load window covers the whole month from the week before to the week after`() {
        // Sunday 29 November 2026, weeks start on Monday (1).
        val day = CalendarRange.days(CalView.DAY, LocalDate.of(2026, 11, 29), 1)
        val (from, end) = CalendarRange.loadWindow(day, 1)
        assertEquals(LocalDate.of(2026, 10, 19), from)
        assertEquals(LocalDate.of(2026, 12, 14), end)
        // Every view of a day in that month fits inside, so switching views needs no load.
        for (v in CalView.entries) {
            val days = CalendarRange.days(v, LocalDate.of(2026, 11, 10), 1)
            assertTrue(v.name, !days.first().isBefore(from) && days.last().isBefore(end))
        }
    }

    @Test
    fun `a 3-day view across a month end loads both months`() {
        val days = CalendarRange.days(CalView.THREE_DAYS, LocalDate.of(2026, 11, 30), 1)
        val (from, end) = CalendarRange.loadWindow(days, 1)
        assertEquals(LocalDate.of(2026, 10, 19), from)
        assertEquals(LocalDate.of(2027, 1, 11), end)
    }
}
