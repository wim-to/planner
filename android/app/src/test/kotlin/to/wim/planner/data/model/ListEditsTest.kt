package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ListEditsTest {
    private data class Item(val id: String, val text: String)

    private val a = Item("a", "one")
    private val b = Item("b", "two")
    private fun edits() = ListEdits<Item> { it.id }

    @Test
    fun `a change made during a load stays, one made before it doesn't`() {
        val e = edits()
        e.record(100, listOf(a), listOf(a.copy(text = "edited")))
        assertEquals(listOf(a.copy(text = "edited"), b), e.apply(listOf(a, b), 100, 200))
        val loaded = listOf(a, b)
        assertSame(loaded, e.apply(loaded, 101, 200))
    }

    @Test
    fun `an item made during a load is added, one deleted then stays gone`() {
        val e = edits()
        e.record(100, listOf(a), listOf(a, b))
        e.record(110, listOf(a, b), listOf(b))
        assertEquals(listOf(b), e.apply(listOf(a), 90, 200))
        assertEquals("the load has it already: once", listOf(b), e.apply(listOf(b), 90, 200))
    }

    @Test
    fun `an item made and then edited during a load is still added`() {
        val e = edits()
        e.record(100, emptyList(), listOf(b))
        e.record(120, listOf(b), listOf(b.copy(text = "later")))
        assertEquals(listOf(a, b.copy(text = "later")), e.apply(listOf(a), 90, 200))
    }

    @Test
    fun `an edited item the load no longer has stays gone`() {
        val e = edits()
        e.record(100, listOf(a), listOf(a.copy(text = "edited")))
        assertEquals(emptyList<Item>(), e.apply(emptyList(), 90, 200))
    }

    @Test
    fun `a change saved after the load started counts, though it was shown before`() {
        val e = edits()
        val edited = a.copy(text = "edited")
        e.record(100, listOf(a), listOf(edited))
        assertEquals(listOf(a), e.apply(listOf(a), 105, 200))
        e.saved(110, edited)
        assertEquals(listOf(edited), e.apply(listOf(a), 105, 200))
        assertEquals(listOf(edited), e.since(105))
    }

    @Test
    fun `an item made offline is found under its real id`() {
        val e = edits()
        e.record(100, emptyList(), listOf(Item("tmp", "new")))
        // Hours later it is sent: the load that sent it started before it had its real id.
        e.sent(5_000, "tmp", Item("real", "new"), until = 65_000)
        assertEquals(listOf(Item("real", "new")), e.apply(emptyList(), 4_990, 5_100))
        // For a minute its service's own list may miss it; one that has it counts.
        assertEquals(listOf(Item("real", "new")), e.apply(emptyList(), 6_000, 6_100))
        assertEquals(listOf(Item("real", "changed")), e.apply(listOf(Item("real", "changed")), 6_000, 6_100))
        assertEquals(emptyList<Item>(), e.apply(emptyList(), 70_000, 70_100))
        // Deleted here in that minute: gone.
        e.record(7_000, listOf(Item("real", "new")), emptyList())
        assertEquals(emptyList<Item>(), e.apply(listOf(Item("real", "new")), 6_900, 7_100))
        assertEquals(emptyList<Item>(), e.apply(emptyList(), 7_050, 7_100))
    }

    /** Notion's query answers a page as it was for a moment after a save (audit 2026-12-23, round 3). */
    @Test
    fun `a load just after a save lays it over the old value, not over a newer one`() {
        val e = ListEdits<Item>(merge = { now, before, after -> if (now.text == before.text) after else now }) { it.id }
        val edited = a.copy(text = "edited")
        e.saved(100, edited, before = a, until = 160)
        assertEquals(listOf(edited, b), e.apply(listOf(a, b), 150, 155))
        assertEquals(listOf(edited), e.overOld(listOf(a), 150))
        assertEquals("changed elsewhere since", listOf(a.copy(text = "other")), e.apply(listOf(a.copy(text = "other")), 150, 155))
        assertEquals("long after it", listOf(a), e.apply(listOf(a), 170, 175))
        e.saved(110, edited.copy(text = "again"), before = edited, until = 170)
        assertEquals("both saves", listOf(a.copy(text = "again")), e.overOld(listOf(a), 150))
    }

    @Test
    fun `a deleted item the load still has stays gone for a moment`() {
        val e = edits()
        e.deleted(100, a, 160)
        assertEquals(listOf(b), e.apply(listOf(a, b), 150, 155))
        assertEquals(listOf(a, b), e.apply(listOf(a, b), 170, 175))
    }
}
