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
    fun `plus and the timer bar step aside before the drawer pushes them into the status bar`() {
        assertEquals(true, FabPlacement.fitsAboveSheet(sheetTop = 1000f, need = 200, topLimit = 300))
        assertEquals(true, FabPlacement.fitsAboveSheet(sheetTop = 500f, need = 200, topLimit = 300))
        assertEquals(false, FabPlacement.fitsAboveSheet(sheetTop = 499f, need = 200, topLimit = 300))
    }
}
