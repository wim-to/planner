package to.wim.planner.ui.calendar

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DayLineFitTest {
    @Test
    fun `all icons when they fit, else as many as fit with the dot, never none`() {
        // 14 + 4 + 14 = 32: both, no dot.
        assertEquals(2 to false, iconsThatFit(32.dp, 2))
        // Three need 50; in 40 two icons and the dot (14 + 4 + 14 + 4 + 4 = 40).
        assertEquals(2 to true, iconsThatFit(40.dp, 3))
        assertEquals(1 to true, iconsThatFit(39.dp, 3))
        // A phone's month cell (33 dp): one icon and the dot, so hidden icons are never invisible.
        assertEquals(1 to true, iconsThatFit(33.dp, 3))
        // Too narrow even for that: still the first icon and the dot.
        assertEquals(1 to true, iconsThatFit(10.dp, 2))
        assertEquals(0 to false, iconsThatFit(40.dp, 0))
    }

    @Test
    fun `slots cap the icons, the rest hides behind the dot`() {
        // Phone week, wide column: three places; five icons are three and the dot.
        assertEquals(3 to 2, iconSlots(200.dp, 5, 3))
        assertEquals(3 to 0, iconSlots(200.dp, 3, 3))
        // Phone month with 14 dp icons: two and the dot don't fit, so one icon and the dot.
        assertEquals(2 to 0, iconSlots(33.dp, 2, 2))
        assertEquals(1 to 4, iconSlots(33.dp, 5, 2))
        // With the month's small icons (12 dp, 2 dp apart): two icons and the dot (Wim, 2026-12-12).
        assertEquals(2 to 3, iconSlots(33.dp, 5, 2, SMALL_ICON, SMALL_GAP))
        assertEquals(2 to 3, iconSlots(32.dp, 5, 2, SMALL_ICON, SMALL_GAP))
        assertEquals(1 to 4, iconSlots(31.dp, 5, 2, SMALL_ICON, SMALL_GAP))
        // A narrow week column (45 dp): two icons and the dot.
        assertEquals(2 to 3, iconSlots(45.dp, 5, 3))
    }
}
