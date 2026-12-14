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
        // No timer: 16dp above the bottom; beside the bar: centred on its 64dp line (8dp margin); else above it.
        assertEquals(96, FabPlacement.bottom(80, timerShown = false, besideBar = true))
        assertEquals(92, FabPlacement.bottom(80, timerShown = true, besideBar = true))
        assertEquals(16 + 80, FabPlacement.bottom(0, timerShown = true, besideBar = false))
    }

    @Test
    fun `Vandaag sits left of plus with level bottoms, above the timer bar when plus is on its line`() {
        assertEquals(true, FabPlacement.todayBeside(timerShown = false, besideBar = true))
        assertEquals(true, FabPlacement.todayBeside(timerShown = true, besideBar = false))
        assertEquals(false, FabPlacement.todayBeside(timerShown = true, besideBar = true))
        // 16dp margin + 56dp "+" + 12dp gap from the edge beside "+"; else the usual 16dp.
        assertEquals(84, FabPlacement.todayEnd(beside = true))
        assertEquals(16, FabPlacement.todayEnd(beside = false))
        // Beside: the same bottom as "+". Above the bar: past its 64dp line and margins, 16dp more.
        assertEquals(96, FabPlacement.todayBottom(80, fabBottom = 96, beside = true))
        assertEquals(80 + 8 + 8 + 64 + 16, FabPlacement.todayBottom(80, fabBottom = 92, beside = false))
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
}
