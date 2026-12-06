package to.wim.planner.data.model

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {
    private fun ids(): () -> String {
        var n = 0
        return { "session-${++n}" }
    }

    @Test
    fun `locale is the app's language and the phone's region`() {
        assertEquals(mapOf("language" to "nl", "region" to "be"), Places.locale("nl", "nl-BE"))
        assertEquals(mapOf("language" to "en", "region" to "gb"), Places.locale("en", "en_GB"))
        assertEquals(mapOf("language" to "fr"), Places.locale("fr", "fr"))
        assertEquals(emptyMap<String, String>(), Places.locale("", ""))
    }

    @Test
    fun `three characters or more, not the picked place again`() {
        assertFalse(Places.shouldSearch("ca"))
        assertTrue(Places.shouldSearch(" caf "))
        assertFalse(Places.shouldSearch("Café Mokka, Kerkstraat 1", "Café Mokka, Kerkstraat 1"))
        assertFalse(Places.shouldSearch("x".repeat(201)))
    }

    @Test
    fun `one session for the suggestions, ended by the pick`() = runBlocking {
        val seen = mutableListOf<Pair<String, JsonObject>>()
        val search = PlaceSearch(
            call = { path, body ->
                seen += path to body
                if (path == "autocomplete") {
                    200 to PlannerJson.parseToJsonElement("""{"suggestions":[{"id":"p1","main":"Café Mokka","secondary":"Antwerpen","text":"Café Mokka, Antwerpen"},{"id":"","main":"x"}]}""") as JsonObject
                } else {
                    200 to jsonOf("location" to "Café Mokka, Kerkstraat 1, 2000 Antwerpen")
                }
            },
            where = { Places.locale("nl", "nl-BE") },
            newId = ids(),
        )
        assertEquals(emptyList<PlaceSuggestion>(), search.suggest("ca"))
        assertTrue(seen.isEmpty())
        val list = search.suggest("café")
        assertEquals(listOf(PlaceSuggestion("p1", "Café Mokka", "Antwerpen", "Café Mokka, Antwerpen")), list)
        search.suggest("café mo")
        assertEquals("Café Mokka, Kerkstraat 1, 2000 Antwerpen", search.pick(list[0]))
        search.suggest("kerk")
        assertEquals(
            listOf("autocomplete session-1", "autocomplete session-1", "pick session-1", "autocomplete session-2"),
            seen.map { (p, b) -> "$p ${b.s("session")}" },
        )
        assertEquals(jsonOf("input" to "café", "session" to "session-1", "language" to "nl", "region" to "be"), seen[0].second)
        assertEquals("p1", seen[2].second.s("id"))
    }

    @Test
    fun `not set up on the server - no suggestions and no more asking`() = runBlocking {
        var calls = 0
        val search = PlaceSearch(call = { _, _ -> calls++; 503 to jsonOf("error" to "not_configured") }, newId = ids())
        assertEquals(emptyList<PlaceSuggestion>(), search.suggest("café"))
        assertFalse(search.available)
        search.suggest("café mokka")
        assertEquals(1, calls)
    }

    @Test
    fun `offline or a failed pick keeps the suggestion text`() = runBlocking {
        val search = PlaceSearch(call = { _, _ -> 0 to null }, newId = ids())
        assertEquals(emptyList<PlaceSuggestion>(), search.suggest("café"))
        assertEquals("Café Mokka, Antwerpen", search.pick(PlaceSuggestion("p1", "Café Mokka", "", "Café Mokka, Antwerpen")))
    }

    @Test
    fun `reset starts a new session`() = runBlocking {
        val sessions = mutableListOf<String?>()
        val search = PlaceSearch(call = { _, b -> sessions += b.s("session"); 200 to jsonOf("suggestions" to emptyList<Any>()) }, newId = ids())
        search.suggest("café")
        search.reset()
        search.suggest("café")
        assertEquals(listOf("session-1", "session-2"), sessions)
    }
}
