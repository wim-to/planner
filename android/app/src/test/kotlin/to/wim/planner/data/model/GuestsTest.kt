package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guests in the Afspraak form, the same rules as Windows' `guests.test.js`. */
class GuestsTest {
    @Test
    fun `plausible e-mail addresses only`() {
        assertTrue(Guests.isEmail("an@voorbeeld.be"))
        assertTrue(Guests.isEmail(" an.peeters+x@mail.co.uk "))
        assertFalse(Guests.isEmail("an@voorbeeld"))
        assertFalse(Guests.isEmail("an voorbeeld.be"))
        assertFalse(Guests.isEmail("@voorbeeld.be"))
        assertFalse(Guests.isEmail(""))
    }

    @Test
    fun `add splits on commas and spaces, skips duplicates and your own address, keeps invalid text`() {
        val known = listOf(Guest("piet@x.be", "Piet Janssens"))
        val r = Guests.add(listOf(Guest("An@x.be")), "an@x.be, piet@x.be; ik@x.be nope, Jan Peeters <jan@x.be>", own = listOf("IK@x.be"), known = known)
        assertEquals(listOf(Guest("An@x.be"), Guest("jan@x.be", "Jan Peeters"), Guest("piet@x.be", "Piet Janssens")), r.list)
        assertEquals("nope", r.rest)
        assertEquals(listOf("An@x.be", "jan@x.be"), Guests.remove(r.list, "PIET@x.be").map { it.email })
    }

    @Test
    fun `changed only when the set of addresses differs`() {
        assertFalse(Guests.changed(listOf(Guest("a@x.be")), listOf(Guest("A@x.be"))))
        assertTrue(Guests.changed(emptyList(), listOf(Guest("a@x.be"))))
        assertTrue(Guests.changed(listOf(Guest("a@x.be"), Guest("b@x.be")), listOf(Guest("a@x.be"))))
        assertFalse(Guests.changed(emptyList(), emptyList()))
    }

    @Test
    fun `editable for a new event, as organizer, or without guests, not for an invitation`() {
        assertTrue(Guests.canEdit(isNew = true, organizerSelf = false, hasGuests = true))
        assertTrue(Guests.canEdit(isNew = false, organizerSelf = true, hasGuests = true))
        assertTrue(Guests.canEdit(isNew = false, organizerSelf = false, hasGuests = false))
        assertFalse(Guests.canEdit(isNew = false, organizerSelf = false, hasGuests = true))
    }

    @Test
    fun `the form list leaves out you and rooms`() {
        val attendees = listOf(Attendee("ik@x.be", self = true), Attendee("zaal@resource.calendar.google.com", resource = true), Attendee("a@x.be", "An"))
        assertEquals(listOf(Guest("a@x.be", "An")), Guests.of(attendees))
    }

    private fun ev(vararg a: Attendee) = CalEvent("c", "e", "x", start = 0, end = 1, attendees = a.toList())

    @Test
    fun `suggestions from loaded events, once each, name or address, a match at the start first`() {
        val events = listOf(
            ev(Attendee("ik@x.be", self = true), Attendee("bart@x.be"), Attendee("an.peeters@x.be", "An Peeters")),
            ev(Attendee("BART@x.be", "Bart Maes"), Attendee("room@r.be", resource = true), Attendee("jan@anvers.be", "Jan")),
        )
        val known = Guests.known(events)
        assertEquals(listOf(Guest("bart@x.be", "Bart Maes"), Guest("an.peeters@x.be", "An Peeters"), Guest("jan@anvers.be", "Jan")), known)
        assertEquals(listOf("an.peeters@x.be", "jan@anvers.be"), Guests.suggest(known, "an").map { it.email })
        assertEquals(listOf("an.peeters@x.be"), Guests.suggest(known, "peet").map { it.email })
        assertEquals(emptyList<Guest>(), Guests.suggest(known, "maes", exclude = listOf(Guest("Bart@x.be"))))
        assertEquals(emptyList<Guest>(), Guests.suggest(known, " "))
        assertEquals(1, Guests.suggest(known, "x", limit = 1).size)
    }

    @Test
    fun `attendees keep existing entries untouched, add new ones as email and name`() {
        val raw = PlannerJson.parseToJsonElement(
            """[{"email":"ik@x.be","self":true,"organizer":true,"responseStatus":"accepted"},
               {"email":"a@x.be","responseStatus":"accepted","displayName":"An","comment":"ok"},
               {"email":"b@x.be","responseStatus":"declined"},
               {"email":"room@r.be","resource":true,"responseStatus":"accepted"}]""",
        ).jsonArray
        val out = Guests.merge(raw, listOf(Guest("A@x.be", "Other"), Guest("c@x.be", "Cas"), Guest("d@x.be")))
        val expected = PlannerJson.parseToJsonElement("""[{"email":"c@x.be","displayName":"Cas"},{"email":"d@x.be"}]""").jsonArray
        assertEquals(listOf(raw[0], raw[1], raw[3], expected[0], expected[1]), out.toList())
        assertEquals(listOf(raw[0], raw[3]), Guests.merge(raw, emptyList()).toList())
        assertEquals("c@x.be", (Guests.merge(emptyList(), listOf(Guest("c@x.be")))[0] as JsonObject).jsonObject.s("email"))
    }

    @Test
    fun `only what the form changed is written, on the list as Google has it now`() {
        fun raw(json: String) = PlannerJson.parseToJsonElement(json).jsonArray
        fun emails(list: List<kotlinx.serialization.json.JsonElement>) = list.map { it.jsonObject.s("email") }
        val before = listOf(Guest("a@x.be"), Guest("b@x.be"))
        // c added elsewhere, b taken out elsewhere; here a goes and d comes.
        assertEquals(listOf("c@x.be", "d@x.be"), emails(Guests.merge(raw("""[{"email":"a@x.be"},{"email":"c@x.be"}]"""), listOf(Guest("b@x.be"), Guest("d@x.be")), before)))
        // Made optional elsewhere stays optional.
        val now = raw("""[{"email":"a@x.be","optional":true},{"email":"b@x.be"}]""")
        assertEquals(now.toList(), Guests.merge(now, before, before).toList())
    }
}
