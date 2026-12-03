package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StartViewTest {
    private val today = LocalDate.of(2026, 12, 3)

    @Test
    fun opensOnToday() {
        assertEquals(today, StartView.anchor(null, today))
        assertEquals(today, StartView.anchor("not a date", today))
    }

    @Test
    fun aTestRunCanNameTheDay() {
        assertEquals(LocalDate.of(2026, 12, 28), StartView.anchor("2026-12-28", today))
    }

    @Test
    fun backOnTodayOnlyAfterBeingAwayAWhile() {
        val t = 1_000_000_000L
        assertFalse(StartView.backToToday(null, t))
        assertFalse(StartView.backToToday(t, t + StartView.AWAY_MS - 1))
        assertTrue(StartView.backToToday(t, t + StartView.AWAY_MS))
    }
}
