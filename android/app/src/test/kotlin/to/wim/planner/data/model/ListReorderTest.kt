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
}
