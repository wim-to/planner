package to.wim.planner.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderScrollTest {
    @Test
    fun `scrolling down slides the header away, never further than its height`() {
        assertEquals(-40f, HeaderScroll.offset(0f, 200f, -40f))
        assertEquals(-200f, HeaderScroll.offset(-180f, 200f, -40f))
        // The header used only the 20px it still had; the list scrolls the rest.
        assertEquals(-20f, HeaderScroll.used(-180f, 200f, -40f))
        assertEquals(0f, HeaderScroll.used(-200f, 200f, -40f))
    }

    @Test
    fun `the first scroll up brings the header back, wherever the list is`() {
        assertEquals(-170f, HeaderScroll.offset(-200f, 200f, 30f))
        assertEquals(0f, HeaderScroll.offset(-10f, 200f, 30f))
        assertEquals(10f, HeaderScroll.used(-10f, 200f, 30f))
        // Shown already: a pull at the top goes on to the list and pull to refresh.
        assertEquals(0f, HeaderScroll.used(0f, 200f, 30f))
    }

    @Test
    fun `a header without height never moves`() {
        assertEquals(0f, HeaderScroll.offset(0f, 0f, -50f))
    }
}
