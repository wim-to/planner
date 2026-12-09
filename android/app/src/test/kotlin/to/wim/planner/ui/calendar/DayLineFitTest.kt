package to.wim.planner.ui.calendar

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DayLineFitTest {
    @Test
    fun `all icons when they fit, else as many as fit with +n, never none`() {
        // 14 + 4 + 14 = 32: both, no "+n".
        assertEquals(2 to false, iconsThatFit(32.dp, listOf(1, 1)))
        // Three need 50; in 40 one icon and "+2" (14 + 4 + 14 = 32).
        assertEquals(1 to true, iconsThatFit(40.dp, listOf(1, 1, 1)))
        // Four need 68; in 50 two icons and "+2" (14 + 4 + 14 + 4 + 14 = 50).
        assertEquals(2 to true, iconsThatFit(50.dp, listOf(1, 1, 1, 1)))
        // A count takes room too: an icon with "2" and another need 14 + 8 + 4 + 14 = 40.
        assertEquals(2 to false, iconsThatFit(40.dp, listOf(2, 1)))
        assertEquals(1 to false, iconsThatFit(39.dp, listOf(2, 1)))
        // A narrow month cell: only the first icon, so the day still shows it has something.
        assertEquals(1 to false, iconsThatFit(22.dp, listOf(1, 1)))
        assertEquals(1 to false, iconsThatFit(10.dp, listOf(1, 1)))
        assertEquals(0 to false, iconsThatFit(40.dp, emptyList()))
    }
}
