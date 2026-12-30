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

    @Test
    fun `the clock shrinks to fit its width and never grows past its own size`() {
        assertEquals(30f, WidgetClock.size(200f, 7, 30f), 0.01f)
        assertEquals(58f / (7 * 0.53f), WidgetClock.size(58f, 7, 18f), 0.01f)
        assertEquals(8f, WidgetClock.size(5f, 8, 18f), 0.01f)
    }

    @Test
    fun `only whole lines count, and one always shows`() {
        assertEquals(2, WidgetClock.lines(44f, 16f))
        assertEquals(1, WidgetClock.lines(44f, 32f))
        assertEquals(1, WidgetClock.lines(10f, 16f))
    }

    @Test
    fun `text in a place of a fixed size grows to 1,3 times at most`() {
        assertEquals(12f, WidgetClock.capped(12f, 1f), 0.01f)
        assertEquals(12f, WidgetClock.capped(12f, 1.3f), 0.01f)
        assertEquals(12f * 1.3f, WidgetClock.capped(12f, 2f) * 2f, 0.01f)
    }

    @Test
    fun `text in a small place never gets a line higher than that place`() {
        assertEquals(12f, WidgetClock.fitted(12f, 22f, 1f), 0.01f)
        assertEquals(10f, WidgetClock.fitted(12f, 12f, 1f), 0.01f)
        assertEquals(10f, WidgetClock.fitted(12f, 12f, 1.5f) * 1.5f, 0.01f)
    }

    @Test
    fun `a line grows with a large text size and never gets lower than its own height`() {
        assertEquals(18f, WidgetClock.line(18f, 12f, 1f), 0.01f)
        assertEquals(30f, WidgetClock.line(18f, 12f, 2f), 0.01f)
    }
}
