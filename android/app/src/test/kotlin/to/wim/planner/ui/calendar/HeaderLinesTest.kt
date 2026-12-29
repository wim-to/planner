package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderLinesTest {
    @Test
    fun `six lines before the row folds, fewer in a low window`() {
        assertEquals(6, HeaderLines.maxLines(800f, 24f))
        assertEquals(5, HeaderLines.maxLines(320f, 24f))
        assertEquals(3, HeaderLines.maxLines(150f, 24f))
        // Larger text takes more room per line.
        assertEquals(4, HeaderLines.maxLines(480f, 44f))
    }

    @Test
    fun `the all-day row only when something is on it or a drop needs it`() {
        assertEquals(HeaderLines.AllDay.NONE, HeaderLines.allDay(0, dragging = false))
        assertEquals(HeaderLines.AllDay.DROP, HeaderLines.allDay(0, dragging = true))
        assertEquals(HeaderLines.AllDay.ITEMS, HeaderLines.allDay(2, dragging = false))
        assertEquals(HeaderLines.AllDay.ITEMS, HeaderLines.allDay(1, dragging = true))
    }

    @Test
    fun dateTapMakesWholeDayItemOnlyInDag() {
        assertEquals(HeaderLines.DateTap.NEW_ALL_DAY, HeaderLines.dateTap(1))
        assertEquals(HeaderLines.DateTap.OPEN_DAY, HeaderLines.dateTap(3))
        assertEquals(HeaderLines.DateTap.OPEN_DAY, HeaderLines.dateTap(7))
    }
}
