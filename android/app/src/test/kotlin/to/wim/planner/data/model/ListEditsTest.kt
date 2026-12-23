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
        assertEquals(listOf(a.copy(text = "edited"), b), e.apply(listOf(a, b), 100))
        val loaded = listOf(a, b)
        assertSame(loaded, e.apply(loaded, 101))
    }

    @Test
    fun `an item made during a load is added, one deleted then stays gone`() {
        val e = edits()
        e.record(100, listOf(a), listOf(a, b))
        e.record(110, listOf(a, b), listOf(b))
        assertEquals(listOf(b), e.apply(listOf(a), 90))
        assertEquals("the load has it already: once", listOf(b), e.apply(listOf(b), 90))
    }

    @Test
    fun `an item made and then edited during a load is still added`() {
        val e = edits()
        e.record(100, emptyList(), listOf(b))
        e.record(120, listOf(b), listOf(b.copy(text = "later")))
        assertEquals(listOf(a, b.copy(text = "later")), e.apply(listOf(a), 90))
    }

    @Test
    fun `an edited item the load no longer has stays gone`() {
        val e = edits()
        e.record(100, listOf(a), listOf(a.copy(text = "edited")))
        assertEquals(emptyList<Item>(), e.apply(emptyList(), 90))
    }

    @Test
    fun `a change saved after the load started counts, though it was shown before`() {
        val e = edits()
        val edited = a.copy(text = "edited")
        e.record(100, listOf(a), listOf(edited))
        assertEquals(listOf(a), e.apply(listOf(a), 105))
        e.saved(110, edited)
        assertEquals(listOf(edited), e.apply(listOf(a), 105))
        assertEquals(listOf(edited), e.since(105))
    }

    @Test
    fun `an item made offline is found under its real id`() {
        val e = edits()
        e.record(100, emptyList(), listOf(Item("tmp", "new")))
        e.rename("tmp", "real") { it.copy(id = "real") }
        assertEquals(listOf(Item("real", "new")), e.apply(listOf(Item("real", "old")), 90))
        assertEquals(listOf(Item("real", "new")), e.apply(emptyList(), 90))
    }
}
