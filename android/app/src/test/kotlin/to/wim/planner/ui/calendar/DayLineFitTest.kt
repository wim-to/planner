package to.wim.planner.ui.calendar

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DayLineFitTest {
    @Test
    fun `all icons when they fit, else as many as fit with +n, never none`() {
        // 14 + 4 + 14 = 32: both, no "+n".
        assertEquals(2 to false, iconsThatFit(32.dp, 2))
        // Three need 50; in 40 one icon and "+2" (14 + 4 + 14 = 32).
        assertEquals(1 to true, iconsThatFit(40.dp, 3))
        // Four need 68; in 50 two icons and "+2" (14 + 4 + 14 + 4 + 14 = 50).
        assertEquals(2 to true, iconsThatFit(50.dp, 4))
        // A narrow month cell: only the first icon, so the day still shows it has something.
        assertEquals(1 to false, iconsThatFit(22.dp, 2))
        assertEquals(1 to false, iconsThatFit(10.dp, 2))
        assertEquals(0 to false, iconsThatFit(40.dp, 0))
    }

    @Test
    fun `slots cap the icons, and a column too narrow for them falls back to what fits`() {
        // Phone week: three places; five icons are two and "+3".
        assertEquals(2 to 3, iconSlots(200.dp, 5, 3))
        assertEquals(3 to 0, iconSlots(200.dp, 3, 3))
        // Phone month: two places and no "+n".
        assertEquals(2 to 0, iconSlots(200.dp, 5, 2, more = false))
        // A narrow column: as many as fit.
        assertEquals(1 to 2, iconSlots(40.dp, 3, 3))
    }
}
