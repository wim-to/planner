package to.wim.planner.ui.drag

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldTrackerTest {
    @Test
    fun jitterAroundTheStartIsAHold() {
        val h = HoldTracker()
        h.start(100f, 200f)
        // Back and forth by a few pixels: the path is far longer than the slop.
        listOf(106f to 203f, 96f to 205f, 105f to 196f, 97f to 197f, 101f to 201f).forEach { (x, y) -> h.move(x, y) }
        assertTrue(h.isHold(21f))
    }

    @Test
    fun movingAwayIsADragEvenWhenItComesBack() {
        val h = HoldTracker()
        h.start(100f, 200f)
        h.move(100f, 240f)
        h.move(100f, 201f)
        assertFalse(h.isHold(21f))
    }

    @Test
    fun aLostFingerIsADrag() {
        val h = HoldTracker()
        h.start(0f, 0f)
        h.lost()
        assertFalse(h.isHold(21f))
    }

    @Test
    fun startResets() {
        val h = HoldTracker()
        h.start(0f, 0f)
        h.move(0f, 100f)
        h.start(0f, 0f)
        assertTrue(h.isHold(21f))
    }
}
