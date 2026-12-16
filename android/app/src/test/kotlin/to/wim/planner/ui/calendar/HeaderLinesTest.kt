package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderLinesTest {
    @Test
    fun `only the lines the days on screen need`() {
        // Three pages of a 3-day view: before, on screen (3..5), after.
        val none = List(9) { 0L }
        val noLabels = List(9) { 0 }
        assertEquals(HeaderLines.Lines(logged = false, labels = false), HeaderLines.of(none, noLabels, 3, 3))
        // Logged time on one day on screen: the time line for all of them; a label on the next page doesn't count.
        val time = none.toMutableList().also { it[4] = 3_600_000L }
        val labelLater = noLabels.toMutableList().also { it[7] = 1 }
        assertEquals(HeaderLines.Lines(logged = true, labels = false), HeaderLines.of(time, labelLater, 3, 3))
        // Logged time on the page before only: no time line.
        val timeBefore = none.toMutableList().also { it[2] = 60_000L }
        val labelOn = noLabels.toMutableList().also { it[5] = 2 }
        assertEquals(HeaderLines.Lines(logged = false, labels = true), HeaderLines.of(timeBefore, labelOn, 3, 3))
    }

    @Test
    fun `the all-day row only when something is on it or a drop needs it`() {
        assertEquals(HeaderLines.AllDay.NONE, HeaderLines.allDay(0, dragging = false))
        assertEquals(HeaderLines.AllDay.DROP, HeaderLines.allDay(0, dragging = true))
        assertEquals(HeaderLines.AllDay.ITEMS, HeaderLines.allDay(2, dragging = false))
        assertEquals(HeaderLines.AllDay.ITEMS, HeaderLines.allDay(1, dragging = true))
    }
}
