package to.wim.planner.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Twins of the web app's lib/icons.test.js. */
class IconSearchTest {
    // The keys settings and Notion already hold: they must stay in the set.
    private val kept = listOf(
        "cake", "flag", "celebration", "gift", "school", "beach", "recycle", "trash", "sport", "fitness", "music", "ticket",
        "star", "heart", "pets", "people", "health", "money", "food", "leaf", "tree", "car", "luggage", "event",
        "pill", "drop", "run", "bed", "moon", "plant", "broom", "book", "save", "repeat",
    )

    @Test fun `icons - the set is large, has 7 groups and keeps every older key`() {
        assertTrue(IconSearch.KEYS.size >= 250)
        assertEquals(7, IconCatalog.GROUPS.size)
        kept.forEach { assertTrue(it, IconSearch.isIcon(it)) }
        IconCatalog.GROUPS.forEach { assertTrue(it, IconSearch.groupIcons(it).isNotEmpty()) }
        assertFalse(IconSearch.isIcon("nope"))
        assertFalse(IconSearch.isIcon(null))
    }

    @Test fun `icons - names in the app language, English when unknown`() {
        assertEquals("Pil", IconSearch.name("pill", "nl-BE"))
        assertEquals("Pill", IconSearch.name("pill", "en-GB"))
        assertEquals("Pill", IconSearch.name("pill", "xx"))
        assertEquals("fr", IconSearch.termLang("fr"))
        assertEquals("", IconSearch.name("nope", "nl"))
    }

    @Test fun `icons - search in the app language and English, accents and case ignored`() {
        assertNull(IconSearch.search("  ", "nl"))
        assertEquals("pill", IconSearch.search("pil", "nl")!!.first())
        assertTrue("pill" in IconSearch.search("medicine", "nl")!!)
        assertTrue("dog" in IconSearch.search("hond", "nl")!!)
        assertTrue("coffee" in IconSearch.search("CAFE", "fr")!!)
        assertTrue("coffee" in IconSearch.search("café", "en")!!)
        assertTrue("laundry" in IconSearch.search("was", "nl")!!)
        assertTrue("dog" in IconSearch.search("hond uit", "nl")!!)
        assertEquals(emptyList<String>(), IconSearch.search("zzzqqq", "nl"))
    }

    @Test fun `icons - an icon whose name starts with the query comes first`() {
        assertEquals("trash", IconSearch.search("vuil", "nl")!!.first())
        assertEquals("ere", IconSearch.fold("Ère"))
    }

    @Test fun `icons - in use - once each, unknown keys left out`() {
        assertEquals(listOf("pill", "dog", "cake"), IconSearch.used(listOf("pill", "nope", "dog"), listOf("pill", "cake", null)))
    }

    @Test fun `icons - every key has a Material icon`() {
        IconSearch.KEYS.forEach { assertTrue(it, IconSet.find(it) != null) }
        assertNull(IconSet.find("nope"))
    }
}
