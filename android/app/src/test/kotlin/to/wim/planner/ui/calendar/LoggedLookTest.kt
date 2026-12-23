package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class LoggedLookTest {
    @Test
    fun `a phone's Week and 3 dagen keep the timer icon in front of the logged time`() {
        // Week on a 411 dp phone: (411 - 48) / 7 is about 52 dp per day.
        assertEquals(LoggedLook(icon = true, closedUp = true), LoggedLook.of(52f))
        assertEquals(LoggedLook(icon = true, closedUp = false), LoggedLook.of(120f))
    }

    @Test
    fun `only a column too narrow for icon and length drops the icon`() {
        assertEquals(LoggedLook(icon = false, closedUp = true), LoggedLook.of(36f))
        assertEquals(true, LoggedLook.of(LoggedLook.ICON_BELOW).icon)
        // German's "2Std.30" (about 38 dp) in a week of 45 dp a day.
        assertEquals(LoggedLook(icon = false, closedUp = true), LoggedLook.of(45f, 42f, 38f))
        assertEquals(LoggedLook(icon = true, closedUp = true), LoggedLook.of(52f, 42f, 38f))
        // Large text in a wider column.
        assertEquals(LoggedLook(icon = true, closedUp = true), LoggedLook.of(100f, 90f, 80f))
    }
}
