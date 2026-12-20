package to.wim.planner.widget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetWakeTest {
    @Test
    fun `the first screen on draws the list widgets`() {
        assertTrue(WidgetWake().due(10_000))
    }

    @Test
    fun `screen on and unlock right after it draw them once`() {
        val wake = WidgetWake()
        assertTrue(wake.due(10_000))
        assertFalse(wake.due(11_500))
        assertFalse(wake.due(12_999))
    }

    @Test
    fun `the next unlock draws them again`() {
        val wake = WidgetWake()
        assertTrue(wake.due(10_000))
        assertTrue(wake.due(13_000))
        assertTrue(wake.due(600_000))
    }

    @Test
    fun `a clock that went back (a restart) never blocks a draw`() {
        val wake = WidgetWake()
        assertTrue(wake.due(600_000))
        assertTrue(wake.due(1_000))
    }
}
