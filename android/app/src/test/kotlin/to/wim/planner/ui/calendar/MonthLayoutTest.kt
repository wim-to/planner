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
}
