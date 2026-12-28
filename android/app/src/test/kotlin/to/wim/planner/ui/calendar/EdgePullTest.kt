package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

/** The same rules for a finger as windows/src/lib/edgePull.test.js. */
class EdgePullTest {
    private val pull = 96f
    private val p = EdgePull(pull)
    private fun end(y: Float) = p.touch(y, top = false, end = true)
    private fun top(y: Float) = p.touch(y, top = true, end = false)
    private fun inside(y: Float) = p.touch(y, top = false, end = false)

    @Test
    fun `a finger has to pull on past the end, and gets one day per touch`() {
        assertEquals(0, inside(500f))
        assertEquals(0, end(400f))
        assertEquals(0, end(400f - pull + 1))
        assertEquals(1, end(400f - pull))
        assertEquals(0, end(0f))
        p.lift()
        assertEquals(0, top(100f))
        assertEquals(-1, top(100f + pull))
    }

    @Test
    fun `hours that fit on the screen take a pull either way`() {
        p.touch(300f, top = true, end = true)
        assertEquals(-1, p.touch(300f + pull, top = true, end = true))
    }

    @Test
    fun `scrolling back into the hours forgets the pull`() {
        end(400f)
        end(350f)
        inside(420f)
        assertEquals(0, end(380f))
        assertEquals(0, end(300f))
        assertEquals(1, end(284f))
    }
}
