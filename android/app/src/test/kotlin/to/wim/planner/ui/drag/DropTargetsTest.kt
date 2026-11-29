package to.wim.planner.ui.drag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DropTargetsTest {
    private val meeting = DropTargets.Area("m", 0f, 100f, 200f, 260f, takes = true)
    private val plain = DropTargets.Area("e", 0f, 100f, 300f, 400f, takes = false)
    private val left = DropTargets.Area("a", 0f, 50f, 500f, 600f, takes = true)
    private val right = DropTargets.Area("b", 50f, 100f, 500f, 600f, takes = true)

    @Test
    fun `a finger inside a slot or meeting lands in it`() {
        assertEquals("m", DropTargets.host(listOf(meeting, plain), 40f, 230f, 16f))
    }

    @Test
    fun `just above or below still snaps onto it`() {
        assertEquals("m", DropTargets.host(listOf(meeting), 40f, 190f, 16f))
        assertEquals("m", DropTargets.host(listOf(meeting), 40f, 272f, 16f))
        assertNull(DropTargets.host(listOf(meeting), 40f, 150f, 16f))
    }

    @Test
    fun `an event that takes no tasks is never a host`() {
        assertNull(DropTargets.host(listOf(plain), 40f, 350f, 16f))
    }

    @Test
    fun `side by side events, the one under the finger`() {
        assertEquals("a", DropTargets.host(listOf(left, right), 20f, 550f, 16f))
        assertEquals("b", DropTargets.host(listOf(left, right), 80f, 550f, 16f))
    }
}
