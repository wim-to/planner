package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class DayDotsTest {
    private data class Item(val start: Long, val end: Long, val color: String)

    private fun dots(items: List<Item>) = DayDots.colors(100L, 200L, items, Item::start, Item::end, Item::color)

    @Test
    fun `one dot per colour, in time order, at most three`() {
        val items = listOf(
            Item(150, 160, "blue"),
            Item(110, 120, "red"),
            Item(130, 140, "red"),
            Item(170, 180, "green"),
            Item(190, 195, "yellow"),
        )
        assertEquals(listOf("red", "blue", "green"), dots(items))
    }

    @Test
    fun `only what overlaps the day counts`() {
        // Ends as the day starts, starts as it ends: neither is on it. An all-day span over it is.
        val items = listOf(Item(50, 100, "a"), Item(200, 300, "b"), Item(0, 1000, "c"))
        assertEquals(listOf("c"), dots(items))
    }
}
