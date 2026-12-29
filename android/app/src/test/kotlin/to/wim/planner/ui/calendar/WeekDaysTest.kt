package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeekDaysTest {
    private val monday = LocalDate.of(2026, 12, 14)

    @Test
    fun `a dropped item lands on the day under it`() {
        val days = (0L..6L).map { monday.plusDays(it) }
        assertEquals(monday, WeekDays.at(0f, 700f, days))
        assertEquals(monday.plusDays(3), WeekDays.at(350f, 700f, days))
        assertEquals(monday.plusDays(6), WeekDays.at(699f, 700f, days))
        assertNull(WeekDays.at(700f, 700f, days))
        assertNull(WeekDays.at(-1f, 700f, days))
        assertNull(WeekDays.at(0f, 0f, days))
    }
}
