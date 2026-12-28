package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarPlacementTest {
    @Test
    fun `the toolbar and plus stand in the middle together`() {
        // Five buttons: 272 wide, 8 apart from "+" (56).
        assertEquals((411f - 336f) / 2, ToolbarPlacement.edge(411f, 5), 0f)
        assertEquals(12f, ToolbarPlacement.edge(360f, 5), 0f)
    }

    @Test
    fun `a narrow phone takes the space between the buttons, not from them`() {
        assertEquals(4 to 8, ToolbarPlacement.spacing(360f, 5))
        assertEquals(0 to 4, ToolbarPlacement.spacing(320f, 5))
        assertEquals((320f - 312f) / 2, ToolbarPlacement.edge(320f, 5), 0f)
        assertEquals(0f, ToolbarPlacement.edge(300f, 5), 0f)
    }

    @Test
    fun `it leaves on scrolling down and returns on scrolling up a little`() {
        val s = ScrollAway(hideAfter = 40f, showAfter = 24f)
        s.scrolled(-30f)
        assertFalse(s.away)
        s.scrolled(-15f)
        assertTrue(s.away)
        s.scrolled(20f)
        assertTrue(s.away)
        s.scrolled(5f)
        assertFalse(s.away)
    }

    @Test
    fun `turning round starts counting again`() {
        val s = ScrollAway(40f, 24f)
        s.scrolled(-35f)
        s.scrolled(2f)
        s.scrolled(-35f)
        assertFalse(s.away)
    }

    @Test
    fun `a pull with nothing to scroll only brings it back`() {
        val s = ScrollAway(40f, 24f)
        s.scrolled(0f, spare = -200f)
        assertFalse(s.away)
        s.scrolled(-50f)
        assertTrue(s.away)
        s.scrolled(0f, spare = 30f)
        assertFalse(s.away)
    }

    @Test
    fun `another view shows it again`() {
        val s = ScrollAway(40f, 24f)
        s.scrolled(-50f)
        s.show()
        assertFalse(s.away)
        s.scrolled(-30f)
        assertFalse(s.away)
    }
}
