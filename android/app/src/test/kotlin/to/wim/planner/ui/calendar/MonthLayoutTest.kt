package to.wim.planner.ui.calendar

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthLayoutTest {
    private fun week(days: List<List<String>>, fit: Int) = MonthLayout.week(days, fit) { it }

    @Test
    fun anItemOnSeveralDaysIsOneBarOnTheTopLine() {
        val w = week(listOf(listOf("a"), listOf("vakantie", "b"), listOf("vakantie"), listOf("vakantie", "c"), emptyList(), emptyList(), emptyList()), 4)
        val bar = w.bars.single { it.item == "vakantie" }
        assertEquals(1, bar.first)
        assertEquals(3, bar.last)
        assertEquals(0, bar.line)
        // The day's own items go below it; Monday's has the top line to itself.
        assertEquals(1, w.bars.single { it.item == "b" }.line)
        assertEquals(1, w.bars.single { it.item == "c" }.line)
        assertEquals(0, w.bars.single { it.item == "a" }.line)
        assertArrayEquals(IntArray(7), w.hidden)
    }

    @Test
    fun aFullDayShowsOneLineLessAndMore() {
        val busy = listOf("1", "2", "3", "4", "5")
        val w = week(listOf(busy, listOf("x")) + List(5) { emptyList() }, 4)
        assertEquals(listOf("1", "2", "3", "x"), w.bars.map { it.item })
        assertEquals(2, w.hidden[0])
        assertEquals(3, w.moreLine[0])
        assertEquals(0, w.hidden[1])
    }

    @Test
    fun aDayWhoseItemsJustFitShowsThemAll() {
        val w = week(listOf(listOf("1", "2", "3")) + List(6) { emptyList() }, 3)
        assertEquals(3, w.bars.size)
        assertEquals(0, w.hidden[0])
    }

    @Test
    fun aBarLeftOutOnOneDayCountsAsMoreOnEachOfItsDays() {
        // Monday is full; the two-day bar from Monday to Tuesday is long, so it is placed first, but
        // with room for 1 line Monday shows only "+N more", so the bar is left out on Tuesday too.
        val w = week(listOf(listOf("bar", "1", "2"), listOf("bar")) + List(5) { emptyList() }, 1)
        assertEquals(emptyList<String>(), w.bars.map { it.item })
        assertEquals(3, w.hidden[0])
        assertEquals(1, w.hidden[1])
        assertEquals(0, w.moreLine[1])
    }

    @Test
    fun aBarOverSeveralPagesIsCutAtEachPageEdge() {
        // Day view: the day before, the day shown and the day after are pages of one day each.
        val bars = listOf(MonthLayout.Bar("trip", 0, 2, 0), MonthLayout.Bar("x", 1, 1, 1))
        val cut = MonthLayout.splitPages(bars, 1)
        assertEquals(listOf(0 to 0, 1 to 1, 2 to 2, 1 to 1), cut.map { it.first to it.last })
        // Week view, a bar from Saturday to the next Tuesday.
        val week = MonthLayout.splitPages(listOf(MonthLayout.Bar("trip", 12, 15, 0)), 7)
        assertEquals(listOf(12 to 13, 14 to 15), week.map { it.first to it.last })
    }

    @Test
    fun eachPageOfTheDayViewsIsLaidOutOnItsOwn() {
        // Week view over three pages: a trip from Saturday to Monday of the shown week, and a lone
        // event on Tuesday of the shown week.
        val days = List(21) { d ->
            buildList {
                if (d in 5..7) add("trip")
                if (d == 8) add("lunch")
            }
        }
        val bars = MonthLayout.pages(days, 7) { it }
        // The trip is cut at the page edge; on the shown page everything sits on the first line.
        assertEquals(listOf(5 to 6, 7 to 7, 8 to 8), bars.map { it.first to it.last })
        assertEquals(1, MonthLayout.linesOn(bars, 7, 1))
        assertEquals(0, MonthLayout.linesOn(bars, 7, 2))
    }

    @Test
    fun aBusyNeighbourPageDoesNotGrowTheShownPage() {
        val days = List(3) { d -> if (d == 0) listOf("a", "b", "c") else if (d == 1) listOf("x") else emptyList() }
        val bars = MonthLayout.pages(days, 1) { it }
        assertEquals(3, MonthLayout.linesOn(bars, 1, 0))
        assertEquals(1, MonthLayout.linesOn(bars, 1, 1))
        assertEquals(0, MonthLayout.linesOn(bars, 1, 2))
    }
}
