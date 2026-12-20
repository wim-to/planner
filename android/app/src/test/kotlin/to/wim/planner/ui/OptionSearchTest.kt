package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionSearchTest {
    @Test
    fun `a menu gets a search field only above the threshold`() {
        assertEquals(8, OptionSearch.SEARCH_ABOVE)
        assertFalse(OptionSearch.searchable(8))
        assertTrue(OptionSearch.searchable(9))
        assertFalse(OptionSearch.searchable(0))
    }

    @Test
    fun `matching ignores case and accents, and every word must be there`() {
        assertEquals("uber cafe", OptionSearch.fold("  Über Café "))
        assertTrue(OptionSearch.matches("Café Brussel", "cafe"))
        assertTrue(OptionSearch.matches("Klant: Over Kortrijk", "kort klant"))
        assertFalse(OptionSearch.matches("Klant: Over Kortrijk", "kort gent"))
        assertTrue(OptionSearch.matches("Iets", ""))
        assertTrue(OptionSearch.matches("Iets", "   "))
    }

    @Test
    fun `filtering keeps the order`() {
        val options = listOf(1, 2, 3)
        val labels = listOf("Planning", "Facturen", "Plantjes")
        assertEquals(listOf(1, 3), OptionSearch.filter(options, labels, "plan"))
        assertEquals(options, OptionSearch.filter(options, labels, ""))
    }

    @Test
    fun `options found only by typing come after the listed ones (Wim, 2026-12-20)`() {
        val own = listOf("Offerte")
        val more = listOf("Factuur", "Offerte Ander")
        assertEquals(own, OptionSearch.shown(own, own, more, more, "", search = true))
        assertEquals(listOf("Offerte", "Offerte Ander"), OptionSearch.shown(own, own, more, more, "offerte", search = true))
        assertEquals(listOf("Factuur"), OptionSearch.shown(own, own, more, more, "fact", search = true))
    }
}
