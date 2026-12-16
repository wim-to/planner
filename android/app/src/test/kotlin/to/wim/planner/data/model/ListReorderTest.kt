package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ListReorderTest {
    @Test
    fun `a dragged row moves one place for every half row it passes, within the list`() {
        assertEquals(1, ListReorder.target(1, 20f, 100f, 3))
        assertEquals(2, ListReorder.target(1, 60f, 100f, 3))
        assertEquals(0, ListReorder.target(1, -60f, 100f, 3))
        assertEquals(2, ListReorder.target(0, 900f, 100f, 3))
        assertEquals(0, ListReorder.target(2, -900f, 100f, 3))
        assertEquals(0, ListReorder.target(0, 50f, 0f, 3))
    }

    @Test
    fun `move puts the item at its new place`() {
        assertEquals(listOf("b", "c", "a"), ListReorder.move(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), ListReorder.move(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), ListReorder.move(listOf("a", "b"), 0, 5))
    }

    @Test
    fun `the rows a held row passes step aside`() {
        // Row 1 held over place 3: rows 2 and 3 move up one, the others stay.
        assertEquals(listOf(0, 0, -1, -1, 0), (0..4).map { ListReorder.shift(it, 1, 3) })
        // Row 3 held over place 1: rows 1 and 2 move down one.
        assertEquals(listOf(0, 1, 1, 0, 0), (0..4).map { ListReorder.shift(it, 3, 1) })
        // Nothing held, or held over its own place: nothing moves.
        assertEquals(listOf(0, 0, 0), (0..2).map { ListReorder.shift(it, -1, 0) })
        assertEquals(listOf(0, 0, 0), (0..2).map { ListReorder.shift(it, 1, 1) })
    }

    @Test
    fun `a row held near the page's edge scrolls it`() {
        assertEquals(-12f, ListReorder.edgeScroll(130f, 100f, 1000f, 56f, 12f), 0f)
        assertEquals(12f, ListReorder.edgeScroll(980f, 100f, 1000f, 56f, 12f), 0f)
        assertEquals(0f, ListReorder.edgeScroll(500f, 100f, 1000f, 56f, 12f), 0f)
        // A viewport too low for two edges never scrolls.
        assertEquals(0f, ListReorder.edgeScroll(120f, 100f, 200f, 56f, 12f), 0f)
    }

    @Test
    fun withinKeepsOtherItemsInPlace() {
        // b and d (one project's) swap; a, c and e (others') stay where they were.
        assertEquals(listOf("a", "d", "c", "b", "e"), ListReorder.within(listOf("a", "b", "c", "d", "e"), listOf("d", "b")))
        // An item the full list lacks goes at the end.
        assertEquals(listOf("a", "b", "x"), ListReorder.within(listOf("a", "b"), listOf("x", "b")))
    }
}
