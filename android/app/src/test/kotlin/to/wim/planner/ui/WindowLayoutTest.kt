package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WindowLayoutTest {
    @Test
    fun `a tablet and a phone on its side have the tasks beside the calendar`() {
        assertEquals(true, WindowLayout.wide(840f, 1200f))
        assertEquals(true, WindowLayout.wide(780f, 360f))
        assertEquals(true, WindowLayout.wide(640f, 360f))
        assertEquals(false, WindowLayout.wide(360f, 780f))
        // A tablet upright, and a very small window of a split screen.
        assertEquals(false, WindowLayout.wide(673f, 841f))
        assertEquals(false, WindowLayout.wide(400f, 300f))
    }

    @Test
    fun `the calendar keeps at least half`() {
        assertEquals(360f, WindowLayout.listWidth(840f), 0f)
        assertEquals(350f, WindowLayout.listWidth(780f), 0f)
        assertEquals(280f, WindowLayout.listWidth(640f), 0f)
    }
}
