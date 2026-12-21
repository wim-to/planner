package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FormRebaseTest {
    @Test
    fun `a field not touched here takes the value changed elsewhere`() {
        assertEquals("Done", FormRebase.field("Open", "Open", "Done"))
        assertEquals("Busy", FormRebase.field("Busy", "Open", "Done"))
        assertEquals("Open", FormRebase.field("Open", "Open", "Open"))
    }

    @Test
    fun `people added or removed here go on top of the change elsewhere`() {
        assertEquals(setOf("b", "c", "d"), FormRebase.set(setOf("b", "d"), setOf("a", "b"), setOf("a", "b", "c")))
        assertEquals(setOf("c"), FormRebase.set(setOf("a"), setOf("a"), setOf("c")))
    }
}
