package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class ChipLayoutTest {
    private fun lay(height: Float, count: Int) = ChipLayout.of(height, count, 20f, 18f)

    @Test
    fun aShortSlotStillShowsAllItsTasks() {
        // Same cases as chipLayout on Windows and the web.
        assertEquals(ChipLayout.Layout(true, 0, listOf(1, 1)), lay(96f, 2))
        assertEquals(ChipLayout.Layout(false, 0, listOf(2)), lay(48f, 2))
        assertEquals(ChipLayout.Layout(false, 0, listOf(1, 1)), lay(56f, 2))
        assertEquals(ChipLayout.Layout(false, 0, listOf(3, 2)), lay(56f, 5))
        assertEquals(ChipLayout.Layout(false, 3, emptyList()), lay(24f, 3))
        assertEquals(ChipLayout.Layout(false, 0, emptyList()), lay(24f, 0))
        assertEquals(ChipLayout.Layout(true, 0, emptyList()), lay(48f, 0))
    }

    @Test
    fun aDropLandsWhereTheChipsAreDrawn() {
        // One per line under the time: by height.
        val rows = lay(96f, 2)
        assertEquals(0, ChipLayout.indexAt(rows, 2, 0.5f, 0.5f))
        assertEquals(0, ChipLayout.indexAt(rows, 2, 1.2f, 0.5f))
        assertEquals(1, ChipLayout.indexAt(rows, 2, 1.8f, 0.5f))
        assertEquals(2, ChipLayout.indexAt(rows, 2, 3.5f, 0.5f))
        // Side by side: by the chip's middle.
        val side = lay(56f, 5)
        assertEquals(0, ChipLayout.indexAt(side, 5, 0.5f, 0.1f))
        assertEquals(2, ChipLayout.indexAt(side, 5, 0.5f, 0.6f))
        assertEquals(4, ChipLayout.indexAt(side, 5, 1.5f, 0.6f))
        assertEquals(5, ChipLayout.indexAt(side, 5, 2.5f, 0.1f))
        // On the title's line: the title takes the first part.
        val header = lay(24f, 3)
        assertEquals(0, ChipLayout.indexAt(header, 3, -0.5f, 0.2f))
        assertEquals(3, ChipLayout.indexAt(header, 3, -0.5f, 0.95f))
    }
}
