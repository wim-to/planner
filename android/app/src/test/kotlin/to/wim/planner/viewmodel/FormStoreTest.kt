package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class FormStoreTest {
    @Test
    fun `keeps the first value made for a key`() {
        val store = FormStore()
        val first = store.get("title") { StringBuilder("a") }
        val again = store.get("title") { StringBuilder("b") }
        assertSame(first, again)
        assertEquals(1, store.size)
    }

    @Test
    fun `a dropped key starts again`() {
        val store = FormStore()
        store.get("title") { "typed" }
        store.drop("title")
        assertEquals(0, store.size)
        assertEquals("new", store.get("title") { "new" })
    }

    @Test
    fun `keys do not share values`() {
        val store = FormStore()
        assertEquals("a", store.get("one") { "a" })
        assertEquals("b", store.get("two") { "b" })
    }

    @Test
    fun `the minute clock only moves when the minute does`() {
        assertEquals(120_000L, minuteOf(120_000L))
        assertEquals(120_000L, minuteOf(179_999L))
        assertEquals(180_000L, minuteOf(180_000L))
        assertEquals(-60_000L, minuteOf(-1L))
    }
}
