package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderLinesTest {
    @Test
    fun `items fill the first free line of their day, no line per kind`() {
        // One page of three days: logged time on day 0, a birthday icon on day 2, an all-day event on day 1.
        val top = listOf(listOf("time0"), emptyList(), listOf("cake2"))
        val bars = listOf(MonthLayout.Bar("event1", 1, 1, 0))
        val out = HeaderLines.stack(top, bars, List(3) { emptyList() }, 3).associate { it.item to it.line }
        // All on the first line: the event doesn't go under the cake of another day.
        assertEquals(mapOf("time0" to 0, "cake2" to 0, "event1" to 0), out)
    }

    @Test
    fun `a bar over several days goes under what any of them holds, moments last`() {
        val top = listOf(listOf("time0", "line0"), emptyList(), emptyList())
        val bars = listOf(MonthLayout.Bar("trip", 0, 2, 0), MonthLayout.Bar("one", 1, 1, 1))
        val after = listOf(emptyList(), emptyList(), listOf("moment2"))
        val out = HeaderLines.stack(top, bars, after, 3).associate { it.item to it.line }
        assertEquals(mapOf("time0" to 0, "line0" to 1, "trip" to 2, "one" to 0, "moment2" to 0), out)
    }

    @Test
    fun `pages stack on their own`() {
        // Six columns in pages of three: the bar on the second page takes its first line.
        val top = listOf(listOf("a", "b"), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val out = HeaderLines.stack(top, listOf(MonthLayout.Bar("x", 3, 4, 0)), List(6) { emptyList() }, 3).associate { it.item to it.line }
        assertEquals(0, out["x"])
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
