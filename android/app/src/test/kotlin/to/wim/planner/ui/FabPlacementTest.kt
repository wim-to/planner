package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FabPlacementTest {
    @Test
    fun `plus rides up with the Taken sheet and never below its own place`() {
        assertEquals(0, FabPlacement.rise(2000, 300, 1700f))
        assertEquals(-400, FabPlacement.rise(2000, 300, 1300f))
        assertEquals(0, FabPlacement.rise(2000, 300, 1900f))
    }

    @Test
    fun `plus sits on the timer bar's line where they share the bottom edge`() {
        assertEquals(true, FabPlacement.besideTimerBar(wide = false, onCalendar = true))
        assertEquals(true, FabPlacement.besideTimerBar(wide = true, onCalendar = false))
        assertEquals(false, FabPlacement.besideTimerBar(wide = true, onCalendar = true))
        // No timer or beside the bar: 16dp above the bottom, level with the bar (as high as "+"); else above it.
        assertEquals(96, FabPlacement.bottom(80, timerShown = false, besideBar = true))
        assertEquals(96, FabPlacement.bottom(80, timerShown = true, besideBar = true))
        assertEquals(16 + 56 + 16, FabPlacement.bottom(0, timerShown = true, besideBar = false))
    }

    @Test
    fun `the full month leaves the timer bar's room free under its handle`() {
        assertEquals(56 + 16, FabPlacement.barRoom(besideFab = true))
        assertEquals(56 + 8, FabPlacement.barRoom(besideFab = false))
    }

    @Test
    fun `a snackbar keeps above plus while it shows`() {
        // "+" 16dp above the bottom: the snackbar starts 8dp above its top.
        assertEquals(16 + 56 + 8, FabPlacement.snackbarLift(fabVisible = true, fabAbove = 16))
        assertEquals(0, FabPlacement.snackbarLift(fabVisible = false, fabAbove = 16))
    }

    @Test
    fun `over the Taken sheet a snackbar sits just above plus, not twice the peek higher (issue 255)`() {
        // "+" 16dp above the sheet's 128dp peek: lifted 208dp from the bottom, 80dp from the sheet's top edge.
        val lift = FabPlacement.snackbarLift(fabVisible = true, fabAbove = 128 + 16)
        assertEquals(16 + 56 + 8, FabPlacement.overSheet(lift, peek = 128))
        assertEquals(0, FabPlacement.overSheet(0, peek = 128))
    }

    @Test
    fun `the timer bar stands level with plus beside it`() {
        assertEquals(FabPlacement.bottom(0, timerShown = true, besideBar = true), FabPlacement.barBottom(besideFab = true))
        assertEquals(FabPlacement.FAB, FabPlacement.BAR_HEIGHT)
        assertEquals(8, FabPlacement.barBottom(besideFab = false))
    }

    @Test
    fun `the toolbar and plus fade while the drawer is pulled up and are gone before it is open`() {
        assertEquals(1f, FabPlacement.overSheetAlpha(rise = 0, travel = 1000), 0.001f)
        assertEquals(1f, FabPlacement.overSheetAlpha(rise = -200, travel = 1000), 0.001f)
        assertEquals(0.5f, FabPlacement.overSheetAlpha(rise = -500, travel = 1000), 0.001f)
        assertEquals(0f, FabPlacement.overSheetAlpha(rise = -800, travel = 1000), 0.001f)
        assertEquals(0f, FabPlacement.overSheetAlpha(rise = -1000, travel = 1000), 0.001f)
        // Not measured yet: on the shut drawer they show, on an open one they don't.
        assertEquals(1f, FabPlacement.overSheetAlpha(rise = 0, travel = 0), 0.001f)
        assertEquals(0f, FabPlacement.overSheetAlpha(rise = -10, travel = 0), 0.001f)
    }
}
