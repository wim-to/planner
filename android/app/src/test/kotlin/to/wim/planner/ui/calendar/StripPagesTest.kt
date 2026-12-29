package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StripPagesTest {
    @Test
    fun `the month folds to the line of the chosen day`() {
        // December 2026 starts on a Tuesday.
        assertEquals(0, StripPages.line(LocalDate.of(2026, 12, 1), 1))
        assertEquals(0, StripPages.line(LocalDate.of(2026, 12, 6), 1))
        assertEquals(1, StripPages.line(LocalDate.of(2026, 12, 7), 1))
        assertEquals(4, StripPages.line(LocalDate.of(2026, 12, 31), 1))
        // With Sunday first, the 6th starts the second line.
        assertEquals(1, StripPages.line(LocalDate.of(2026, 12, 6), 7))
    }

    @Test
    fun `a swipe over the week row goes a whole week, to the same day of the week`() {
        val day = LocalDate.of(2026, 12, 30)
        val here = MonthGrid.indexOf(day, 1)
        assertEquals(day, StripPages.day(here, day, 1))
        assertEquals(day.plusWeeks(1), StripPages.day(here + 1, day, 1))
        assertEquals(day.minusWeeks(2), StripPages.day(here - 2, day, 1))
    }
}
