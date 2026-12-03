package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.ui.calendar.SwipeSlop.Owner

class SwipeSlopTest {
    private fun owner(dx: Float, dy: Float, heldMs: Long = 100) = SwipeSlop.owner(dx, dy, slop = 21f, heldMs = heldMs, longPressMs = 400)

    @Test
    fun `within the slop nothing is decided yet`() {
        assertEquals(Owner.UNDECIDED, owner(18f, 2f))
        assertEquals(Owner.UNDECIDED, owner(-10f, 15f))
    }

    @Test
    fun `one big move past the slop both ways goes to the direction moved most`() {
        // As on the emulator in the week of 28 December: the first move after a slow frame.
        assertEquals(Owner.SIDEWAYS, owner(-196f, 27f))
        assertEquals(Owner.SIDEWAYS, owner(150f, -90f))
        assertEquals(Owner.OTHER, owner(30f, 60f))
    }

    @Test
    fun `an up or down move is the vertical scroll's`() {
        assertEquals(Owner.OTHER, owner(5f, 40f))
        assertEquals(Owner.OTHER, owner(25f, -25f))
    }

    @Test
    fun `a finger held still is a long press, never a swipe`() {
        assertEquals(Owner.OTHER, owner(3f, 2f, heldMs = 400))
        // Once it moved sideways in time, it stays a swipe.
        assertEquals(Owner.SIDEWAYS, owner(40f, 2f, heldMs = 500))
    }
}
