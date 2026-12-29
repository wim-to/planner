package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeekDaysTest {
    private val monday = LocalDate.of(2026, 12, 14)

    @Test
    fun `a day shows its own week`() {
        assertEquals((0L..6L).map { monday.plusDays(it) }, WeekDays.of(monday.plusDays(6), 1))
        // A week that starts on Sunday.
        assertEquals(monday.minusDays(1), WeekDays.of(monday, 7).first())
    }

    @Test
    fun `the row always starts on the first day of the week`() {
        // Three days from Saturday run into the next week: the row stays on the week they start in (issue #512).
        (0L..6L).forEach { assertEquals(monday, WeekDays.of(monday.plusDays(it), 1).first()) }
        assertEquals(monday.plusDays(7), WeekDays.of(monday.plusDays(7), 1).first())
        assertEquals(monday.minusDays(1), WeekDays.of(monday.plusDays(5), 7).first())
    }

    @Test
    fun `a dropped item lands on the day under it`() {
        val days = WeekDays.of(monday, 1)
        assertEquals(monday, WeekDays.at(0f, 700f, days))
        assertEquals(monday.plusDays(3), WeekDays.at(350f, 700f, days))
        assertEquals(monday.plusDays(6), WeekDays.at(699f, 700f, days))
        assertNull(WeekDays.at(700f, 700f, days))
        assertNull(WeekDays.at(-1f, 700f, days))
        assertNull(WeekDays.at(0f, 0f, days))
    }
}
