package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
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
}
