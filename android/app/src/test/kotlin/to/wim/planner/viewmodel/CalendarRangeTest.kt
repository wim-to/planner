package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarRangeTest {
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

class SwipeColumnsTest {
    @Test
    fun `the 3-day view settles on the nearest day column, a fling glides further`() {
        // 100 px per column; dragged 130 px to the left: one day forward.
        assertEquals(1, CalendarRange.swipeColumns(-130f, 0f, 100f, 1, 3))
        assertEquals(-2, CalendarRange.swipeColumns(180f, 0f, 100f, 1, 3))
        // A short drag with a fast fling to the left glides two columns on.
        assertEquals(2, CalendarRange.swipeColumns(-40f, -800f, 100f, 1, 3))
        // Never more than the columns drawn either side.
        assertEquals(3, CalendarRange.swipeColumns(-900f, -3000f, 100f, 1, 3))
    }

    @Test
    fun `day and week move a whole period or stay`() {
        // Week: 7 columns of 50 px. Less than half a week stays, more goes a whole week.
        assertEquals(0, CalendarRange.swipeColumns(-100f, 0f, 50f, 7, 7))
        assertEquals(7, CalendarRange.swipeColumns(-200f, 0f, 50f, 7, 7))
        assertEquals(-7, CalendarRange.swipeColumns(60f, 1500f, 50f, 7, 7))
    }

    @Test
    fun `the Planning list grows by four weeks`() {
        val d = java.time.LocalDate.of(2026, 12, 2)
        assertEquals(28, CalendarRange.days(CalView.SCHEDULE, d, 1).size)
        assertEquals(56, CalendarRange.days(CalView.SCHEDULE, d, 1, 8).size)
        assertEquals(7, CalendarRange.days(CalView.WEEK, d, 1, 8).size)
    }
}
