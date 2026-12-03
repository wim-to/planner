package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactsTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    @Test
    fun `a person gives one guest per address, with the primary name`() {
        val p = json(
            """{"names":[{"displayName":"Old"},{"displayName":"An Peeters","metadata":{"primary":true}}],
            "emailAddresses":[{"value":" an@werk.be "},{"value":"an@thuis.be"},{"value":"no-at"},{}]}""",
        )
        assertEquals(listOf(Guest("an@werk.be", "An Peeters"), Guest("an@thuis.be", "An Peeters")), Contacts.guestsOf(p))
        assertEquals(listOf(Guest("x@y.be", "")), Contacts.guestsOf(json("""{"emailAddresses":[{"value":"x@y.be"}]}""")))
        assertEquals(emptyList<Guest>(), Contacts.guestsOf(json("{}")))
    }

    @Test
    fun `merging keeps every address once, case ignored, and fills a missing name`() {
        val merged = Contacts.merge(listOf(Guest("A@b.be")), listOf(Guest("a@B.be", "An"), Guest("c@d.be", "Cis")), listOf(Guest("c@d.be", "Other")))
        assertEquals(listOf(Guest("A@b.be", "An"), Guest("c@d.be", "Cis")), merged)
    }

    @Test
    fun `contacts show up as suggestions by name or address`() {
        val known = Contacts.merge(listOf(Guest("an@x.be")), listOf(Guest("an@x.be", "Ann Peeters"), Guest("jos@x.be", "Jos Vermeulen")))
        assertEquals(listOf("an@x.be"), Guests.suggest(known, "peet").map { it.email })
        assertEquals(listOf("Jos Vermeulen"), Guests.suggest(known, "jos").map { it.name })
    }
}
