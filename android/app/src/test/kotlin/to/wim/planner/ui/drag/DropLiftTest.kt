package to.wim.planner.ui.drag

import org.junit.Assert.assertEquals
import org.junit.Test

class DropLiftTest {
    @Test
    fun `a block from a list hangs above the finger`() {
        // A short block: all of it and the gap. A long one: its first hour and the gap.
        assertEquals(30f + 16f, DropLift.of(y = 500f, day = 1248f, block = 30f, most = 52f, gap = 16f), 0.001f)
        assertEquals(52f + 16f, DropLift.of(y = 500f, day = 1248f, block = 200f, most = 52f, gap = 16f), 0.001f)
    }

    @Test
    fun `the last quarter of the day stays within reach`() {
        assertEquals(30f + 6f, DropLift.of(y = 1242f, day = 1248f, block = 30f, most = 52f, gap = 16f), 0.001f)
        assertEquals(30f, DropLift.of(y = 1248f, day = 1248f, block = 30f, most = 52f, gap = 16f), 0.001f)
    }
}
