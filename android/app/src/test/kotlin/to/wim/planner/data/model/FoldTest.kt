package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FoldTest {
    @Test
    fun projectKeyMatchesTimeColumns() {
        assertEquals("p:a", Fold.projectKey("a"))
        assertEquals("p:", Fold.projectKey(null))
        assertEquals("p:", Fold.projectKey("none"))
        assertEquals(TimeColumn(null, emptyList(), 0).key, Fold.projectKey(null))
    }

    @Test
    fun categoryKeysDiffer() {
        assertEquals("c:Medicatie", Fold.categoryKey("Medicatie"))
        assertEquals("c:", Fold.categoryKey(""))
        assertEquals("paused", Fold.categoryKey(null))
    }

    @Test
    fun setShutsAndOpens() {
        assertEquals(setOf("p:a"), Fold.set(emptySet(), "p:a", true))
        assertEquals(setOf("p:a"), Fold.set(setOf("p:a"), "p:a", true))
        assertEquals(setOf("p:b"), Fold.set(setOf("p:a", "p:b"), "p:a", false))
    }
}
