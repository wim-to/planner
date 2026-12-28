package to.wim.planner.ui.drag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same rules as windows/src/lib/dragDwell.test.js. */
class DragDwellTest {
    private val d = DragDwell()
    private fun over(on: String?, now: Long) = d.over(on, 100, now)

    @Test
    fun `what an item is held on opens, passing over it does not`() {
        assertFalse(over("a", 0))
        assertFalse(over(null, 50))
        assertFalse(over("a", 60))
        assertFalse(over("a", 159))
        assertFalse(over("b", 160))
        assertEquals(0.5f, d.progress("b", 210), 0.001f)
        assertEquals(0f, d.progress("a", 210), 0f)
        assertTrue(over("b", 260))
    }

    @Test
    fun `what lies under the finger after opening counts only once the finger left it`() {
        over("week", 0)
        assertTrue(over("week", 100))
        for (t in 116L..2000L step 16) assertFalse(over("close", t))
        assertFalse(over(null, 2010))
        assertFalse(over("close", 2020))
        assertTrue(over("close", 2120))
    }

    @Test
    fun `with nothing under it after opening, the next thing counts at once`() {
        over("week", 0)
        assertTrue(over("week", 100))
        val still = 100 + DragDwell.SETTLE
        assertFalse(over(null, still - 1))
        assertFalse(over("day", still))
        assertTrue(over("day", still + 100))
    }

    @Test
    fun `a stage that came in by itself skips what lies there too, a new drag starts clean`() {
        d.opened(0)
        assertFalse(over("date", 10))
        assertFalse(over("date", 1000))
        d.reset()
        assertFalse(over("date", 1001))
        assertTrue(over("date", 1101))
    }
}
