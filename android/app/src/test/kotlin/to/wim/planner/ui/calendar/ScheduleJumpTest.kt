package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ScheduleJumpTest {
    private val today = LocalDate.of(2026, 12, 5)

    @Test
    fun vandaagScrollsToTodaysRow() {
        val days = listOf(today.minusDays(20), today.minusDays(3), today, today.plusDays(2))
        assertEquals(2, ScheduleJump.index(days, today))
    }

    @Test
    fun withoutTodayItGoesToTheFirstDayAfterIt() {
        assertEquals(1, ScheduleJump.index(listOf(today.minusDays(1), today.plusDays(1)), today))
    }

    @Test
    fun aListThatEndsBeforeTodayHasNoRow() {
        assertEquals(-1, ScheduleJump.index(listOf(today.minusDays(2)), today))
        assertEquals(-1, ScheduleJump.index(emptyList(), today))
    }
}
