package to.wim.planner.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetClockTest {
    @Test
    fun `under an hour the hour is put in front, after it the Chronometer writes it itself`() {
        assertEquals("0:%s", WidgetClock.format(0))
        assertEquals("0:%s", WidgetClock.format(3_599_999))
        assertEquals("%s", WidgetClock.format(3_600_000))
        assertEquals("%s", WidgetClock.format(10 * 3_600_000L))
    }

    @Test
    fun `the widget is redrawn once, when the first hour is reached`() {
        assertTrue(WidgetClock.reachedHour(3_599_000, 3_600_000))
        assertFalse(WidgetClock.reachedHour(3_598_000, 3_599_000))
        assertFalse(WidgetClock.reachedHour(3_600_000, 3_601_000))
        assertFalse(WidgetClock.reachedHour(7_199_000, 7_200_000))
    }
}
