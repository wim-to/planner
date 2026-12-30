package to.wim.planner.ui.calendar

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthLayoutTest {
    /** By the order the items are listed in: "1" before "a", as the calendars' order would say. */
    private val natural = naturalOrder<String>()

    private fun week(days: List<List<String>>, fit: Int) = MonthLayout.week(days, fit, { it }, natural)

    @Test
    fun `an item on several days is one bar above the one-day items (Wim, 2026-12-30)`() {
        val w = week(listOf(listOf("a"), listOf("vakantie", "b"), listOf("vakantie"), listOf("vakantie", "c"), emptyList(), emptyList(), emptyList()), 4)
        val bar = w.bars.single { it.item == "vakantie" }
        assertEquals(1, bar.first)
        assertEquals(3, bar.last)
        // On top, though b and c come first in the order: above the bar they would leave an empty line on its other days.
        assertEquals(0, bar.line)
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
    fun theLinesADayUsesCountBarsAboveAndTheMoreLine() {
        val busy = listOf("1", "2", "3", "4", "5")
        val w = week(listOf(busy, listOf("lang"), listOf("lang", "x")) + List(4) { emptyList() }, 4)
        assertEquals(4, w.linesUsed(0))
        assertEquals(1, w.linesUsed(1))
        assertEquals(2, w.linesUsed(2))
        assertEquals(0, w.linesUsed(3))
    }

    @Test
    fun aDayWhoseItemsJustFitShowsThemAll() {
        val w = week(listOf(listOf("1", "2", "3")) + List(6) { emptyList() }, 3)
        assertEquals(3, w.bars.size)
        assertEquals(0, w.hidden[0])
    }

    @Test
    fun aBarMakesRoomOnlyOnTheDayThatIsFull() {
        // With room for 1 line Monday shows only "+N more"; the bar stays on Tuesday, which has room.
        val w = week(listOf(listOf("bar", "1", "2"), listOf("bar")) + List(5) { emptyList() }, 1)
        assertEquals(listOf(MonthLayout.Bar("bar", 1, 1, 0)), w.bars)
        assertEquals(3, w.hidden[0])
        assertEquals(0, w.moreLine[0])
        assertEquals(0, w.hidden[1])
    }

    @Test
    fun `one full day takes no long event off the days with room (Wim, 2026-12-30)`() {
        fun layout(full: Int) = folding(listOf(1, 3, 0, 1, 1, 1, 1).mapIndexed { c, k -> listOf("a1", "a2") + List(if (c == full) 5 else k) { "m$c$it" } }, 6)
        // The last day is full: its one-day items make room, the bars stay whole.
        val end = layout(6)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 2), end.hidden.toList())
        assertEquals(listOf(MonthLayout.Bar("a1", 0, 6, 0), MonthLayout.Bar("a2", 0, 6, 1)), end.bars.filter { it.item.startsWith("a") })
        assertEquals(listOf("m60", "m61", "m62"), end.bars.filter { it.first == 6 }.map { it.item })
        // Too many bars on the days in the middle: they make room there only, and go on beside them.
        val cut = folding(listOf(listOf("a1"), listOf("a1", "a0"), listOf("a0", "a1"), listOf("a1")), 1)
        assertEquals(listOf(MonthLayout.Bar("a1", 0, 0, 0), MonthLayout.Bar("a1", 3, 3, 0)), cut.bars)
        assertEquals(listOf(0, 2, 2, 0), cut.hidden.toList())
    }

    @Test
    fun aBarItsNeighboursPushTooLowTakesTheFreeLineAboveIt() {
        // The last day has two items; "z" would be on a third line, under a bar that starts low.
        val w = week(listOf(listOf("a", "b"), listOf("b", "c"), listOf("c", "z")), 2)
        assertArrayEquals(IntArray(3), w.hidden)
        assertEquals(listOf("b" to 0, "c" to 1, "a" to 1, "z" to 0), w.bars.map { it.item to it.line })
    }

    @Test
    fun aGapAboveIsNotFilledByALaterCalendar() {
        // "z" of the last calendar on Tuesday stays under the bar, though the line above it is free on Wednesday.
        val w = week(listOf(listOf("a"), listOf("a", "m"), listOf("m", "z")) + List(4) { emptyList() }, 9)
        assertEquals(listOf("a" to 0, "m" to 1, "z" to 2), w.bars.map { it.item to it.line })
    }

    @Test
    fun withATimeTheOnesOverMidnightGoFirst() {
        val w = MonthLayout.week(listOf(listOf("day", "one"), listOf("late", "night"), listOf("night", "two")), 9, { it }, natural) { it == "day" }
        assertEquals(mapOf("day" to 0, "one" to 1, "night" to 0, "late" to 1, "two" to 1), w.bars.associate { it.item to it.line })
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
        val bars = MonthLayout.pages(days, 7, { it }, natural)
        // The trip is cut at the page edge; on the shown page everything sits on the first line.
        assertEquals(listOf(5 to 6, 7 to 7, 8 to 8), bars.map { it.first to it.last }.sortedBy { it.first })
        assertEquals(1, MonthLayout.linesOn(bars, 7, 1))
        assertEquals(0, MonthLayout.linesOn(bars, 7, 2))
    }

    @Test
    fun aBusyNeighbourPageDoesNotGrowTheShownPage() {
        val days = List(3) { d -> if (d == 0) listOf("a", "b", "c") else if (d == 1) listOf("x") else emptyList() }
        val bars = MonthLayout.pages(days, 1, { it }, natural)
        assertEquals(3, MonthLayout.linesOn(bars, 1, 0))
        assertEquals(1, MonthLayout.linesOn(bars, 1, 1))
        assertEquals(0, MonthLayout.linesOn(bars, 1, 2))
    }

    @Test
    fun theAllDayRowFoldsToThreeLinesWithMoreOnTheLast() {
        // A week view: a holiday across Monday to Wednesday, three birthdays on Monday, a routine
        // moment on Tuesday under the holiday, nothing more on the other days.
        val w = week(listOf(listOf("a feestdag", "b1", "b2", "b3"), listOf("a feestdag", "routine"), listOf("a feestdag")) + List(4) { emptyList() }, 3)
        assertEquals(listOf("a feestdag", "b1", "routine"), w.bars.map { it.item })
        // Monday: two left out, "+2" on its third line; Tuesday and Wednesday keep everything.
        assertEquals(2, w.hidden[0])
        assertEquals(2, w.moreLine[0])
        assertEquals(0, w.hidden[1])
        assertEquals(0, w.hidden[2])
    }

    @Test
    fun aFoldedAllDayRowKeepsABarOnTheDayWithRoom() {
        // The bar runs from a full Monday into Tuesday: the one-day items make room.
        val w = week(listOf(listOf("a", "b", "c", "reis"), listOf("reis")), 3)
        assertEquals(listOf(MonthLayout.Bar("reis", 0, 1, 0), MonthLayout.Bar("a", 0, 0, 1)), w.bars)
        assertEquals(listOf(2, 0), w.hidden.toList())
    }

    @Test
    fun anAllDayRowThatFitsStaysWhole() {
        val w = week(listOf(listOf("a", "b", "c"), emptyList(), emptyList()), 3)
        assertEquals(3, w.bars.size)
        assertArrayEquals(IntArray(3), w.hidden)
    }

    /** All-day items start with "a". */
    private fun folding(days: List<List<String>>, fit: Int) = MonthLayout.week(days, fit, { it }, natural, folds = { it.startsWith("a") }, whole = { it.startsWith("a") })

    @Test
    fun `all-day events make room first, one line at a time (Wim, 2026-12-29)`() {
        val day = listOf(listOf("a1", "a2", "a3", "a4", "m1", "m2"))
        fun shown(fit: Int) = folding(day, fit).let { w -> w.bars.map { it.item } to w.hidden[0] }
        assertEquals(listOf("a1", "a2", "a3", "a4", "m1", "m2") to 0, shown(6))
        assertEquals(listOf("a1", "a2", "m1", "m2") to 2, shown(5))
        assertEquals(listOf("a1", "m1", "m2") to 3, shown(4))
        // One all-day event left: only now the others fold.
        assertEquals(listOf("a1", "m1") to 4, shown(3))
        // Without anything with a time they fold as before.
        assertEquals(listOf("a1", "a2") to 2, folding(listOf(listOf("a1", "a2", "a3", "a4")), 3).let { w -> w.bars.map { it.item } to w.hidden[0] })
    }

    @Test
    fun `an all-day event of several days makes room only where there is too little`() {
        val w = folding(listOf(listOf("a1", "a2", "m1", "m2"), listOf("a2")), 3)
        assertEquals(listOf("a2" to 1, "m1" to 0), w.bars.map { it.item to it.last })
        assertEquals(listOf(2, 0), w.hidden.toList())
        assertEquals(listOf(2, 0), w.moreLine.toList())
    }
}
