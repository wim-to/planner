package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.PropDef
import java.time.LocalDate
import java.time.ZoneId

/** The same scenarios as windows/src/lib/meetingNotes.test.js: both apps follow one set of rules. */
class MeetingNotesTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDate.of(y, m, d).atTime(h, min).atZone(zone).toInstant().toEpochMilli()

    private val schema = NotionSchema(
        "db", "Verslagen", "Naam", null, null,
        listOf(
            PropDef("Naam", "title"), PropDef("Aangemaakt", "created_time"), PropDef("Deadline", "date"),
            PropDef("Datum", "date"), PropDef("Eigenaar", "people"), PropDef("Deelnemers", "people"),
        ),
    )

    private val ev = CalEvent(
        "c", "e", "Weekoverleg", start = at(2026, 12, 10, 9, 30), end = at(2026, 12, 10, 10, 30),
        htmlLink = "https://www.google.com/calendar/event?eid=x",
        attendees = listOf(
            Attendee("Me@Example.com", self = true),
            Attendee("ann@example.com", name = "Ann"),
            Attendee("room@resource.calendar.google.com", resource = true),
            Attendee("ANN@example.com"),
        ),
    )

    @Test fun readsTheLinkedNoteAndKeepsItOffline() {
        val raw = json("""{"id":"e","summary":"T","start":{"dateTime":"2026-12-10T10:00:00+01:00"},"end":{"dateTime":"2026-12-10T11:00:00+01:00"},"extendedProperties":{"private":{"plannerNote":"abc","plannerNoteTitle":"Overleg"}}}""")
        val e = GoogleCalendarClient.parseEvent("c", raw, zone)!!
        assertEquals("abc", e.noteId)
        assertEquals("Overleg", e.noteTitle)
        val again = GoogleCalendarClient.parseEvent("c", GoogleCalendarClient.rawEvent(e, zone), zone)!!
        assertEquals("abc", again.noteId)
        assertEquals("Overleg", again.noteTitle)
        val none = GoogleCalendarClient.parseEvent("c", json("""{"id":"e","summary":"T","start":{"date":"2026-12-10"},"end":{"date":"2026-12-11"},"extendedProperties":{"private":{"plannerNote":"","plannerNoteTitle":"x"}}}"""), zone)!!
        assertNull(none.noteId)
        assertNull(none.noteTitle)
    }

    @Test fun linksAndUnlinksOnYourOwnCopy() {
        assertEquals(json("""{"extendedProperties":{"private":{"plannerNote":"p1","plannerNoteTitle":"Overleg"}}}"""), MeetingNotes.fields("p1" to "Overleg"))
        assertEquals(json("""{"extendedProperties":{"private":{"plannerNote":"","plannerNoteTitle":""}}}"""), MeetingNotes.fields(null))
    }

    @Test fun guessesTheDateAndAttendeesFields() {
        val c = MeetingNotes.detect("db", "Verslagen", schema, "1")
        assertEquals(NotesConfig("db", "Verslagen", "Naam", "Datum", "Deelnemers", "1"), c)
        val other = MeetingNotes.detect("d", "", NotionSchema("d", "", "Name", null, null, listOf(PropDef("Wanneer?", "date"), PropDef("Owner", "people"))), null)
        assertEquals("Wanneer?", other.date)
        assertNull(other.people)
    }

    @Test fun onlyAWritableEventOfAProjectWithADatabaseLinks() {
        val n = NotesConfig("d")
        assertTrue(MeetingNotes.canLink(writable = true, isSlot = false, isStatus = false, notes = n))
        assertFalse(MeetingNotes.canLink(writable = false, isSlot = false, isStatus = false, notes = n))
        assertFalse(MeetingNotes.canLink(writable = true, isSlot = true, isStatus = false, notes = n))
        assertFalse(MeetingNotes.canLink(writable = true, isSlot = false, isStatus = true, notes = n))
        assertFalse(MeetingNotes.canLink(writable = true, isSlot = false, isStatus = false, notes = null))
        assertEquals(n, MeetingNotes.ofProject(listOf(Project("a", "A", "#000000", notes = n), Project("b", "B", "#000000")), "a"))
        assertNull(MeetingNotes.ofProject(listOf(Project("b", "B", "#000000")), "b"))
        assertNull(MeetingNotes.ofProject(listOf(Project("a", "A", "#000000", notes = n)), null))
    }

    @Test fun aNewNoteGetsTitleDateAndTheGuestsThatAreNotionPeople() {
        val guests = MeetingNotes.guests(ev)
        assertEquals(listOf(MeetingNotes.Guest("Me@Example.com", "me@example.com"), MeetingNotes.Guest("Ann", "ann@example.com")), guests)
        val ids = MeetingNotes.peopleFor(guests, listOf(Person("u1", "Ann", "ANN@example.com"), Person("u2", "Bob", "bob@example.com"), Person("u3", "X")))
        assertEquals(listOf("u1"), ids)
        val props = MeetingNotes.properties(NotesConfig("d", title = "Naam", date = "Datum", people = "Deelnemers"), ev, ids, "(geen titel)", zone)
        assertEquals(
            json("""{"Naam":{"title":[{"text":{"content":"Weekoverleg"}}]},"Datum":{"date":{"start":"2026-12-10T09:30:00+01:00","end":"2026-12-10T10:30:00+01:00"}},"Deelnemers":{"people":[{"id":"u1"}]}}"""),
            props,
        )
        val bare = MeetingNotes.properties(NotesConfig("d", title = "Name", people = "P"), ev.copy(title = ""), emptyList(), "(geen titel)", zone)
        assertEquals(setOf("Name"), bare.keys)
        assertEquals(json("""{"Name":{"title":[{"text":{"content":"(geen titel)"}}]}}"""), bare)
    }

    @Test fun anAllDayNoteHasDatesOnly() {
        assertEquals(mapOf("start" to "2026-12-10"), MeetingNotes.date(CalEvent("c", "e", "T", start = at(2026, 12, 10), end = at(2026, 12, 11), allDay = true), zone))
        assertEquals(mapOf("start" to "2026-12-10", "end" to "2026-12-12"), MeetingNotes.date(CalEvent("c", "e", "T", start = at(2026, 12, 10), end = at(2026, 12, 13), allDay = true), zone))
    }

    @Test fun theBodyLinksTheEventAndListsTheGuests() {
        val body = MeetingNotes.body(ev, "Afspraak in Google Agenda", "Deelnemers")
        assertEquals(4, body.size)
        val first = body[0] as JsonObject
        assertEquals(JsonPrimitive(ev.htmlLink!!), first.o("paragraph").a("rich_text").first().let { it as JsonObject }.o("text").o("link")!!["url"])
        assertEquals(JsonPrimitive("Deelnemers"), (body[1] as JsonObject).o("heading_3").a("rich_text").first().let { it as JsonObject }.o("text")!!["content"])
        assertEquals(JsonPrimitive("Ann"), (body[3] as JsonObject).o("bulleted_list_item").a("rich_text").first().let { it as JsonObject }.o("text")!!["content"])
        assertEquals(0, MeetingNotes.body(ev.copy(htmlLink = "javascript:x", attendees = emptyList()), "e", "g").size)
    }

    @Test fun theNotesToLinkStartWithThatDay() {
        val cfg = NotesConfig("d", title = "Naam", date = "Datum")
        fun page(id: String, title: String, date: String?, extra: String = "") = json(
            """{"id":"$id"$extra,"properties":{"Naam":{"type":"title","title":[{"plain_text":"$title"}]},"Datum":{"type":"date","date":${if (date == null) "null" else "{\"start\":\"$date\"}"}}}}""",
        )
        val list = MeetingNotes.rank(
            listOf(
                page("a", "Vorige week", "2026-12-03"), page("b", "Geen datum", null), page("c", "Vandaag B", "2026-12-10T14:00:00+01:00"),
                page("d", "Vandaag A", "2026-12-10"), page("e", "Morgen", "2026-12-11"), page("f", "Weg", "2026-12-10", ",\"archived\":true"),
            ),
            cfg, LocalDate.of(2026, 12, 10), zone,
        )
        assertEquals(listOf("d", "c", "e", "a", "b"), list.map { it.id })
        assertEquals("Vandaag A", list[0].title)
    }

    @Test fun theNotesQuerySortsByTheDateField() {
        assertEquals(Json.parseToJsonElement("""[{"property":"Datum","direction":"descending"}]"""), MeetingNotes.sorts(NotesConfig("d", date = "Datum")))
        assertEquals(Json.parseToJsonElement("""[{"timestamp":"created_time","direction":"descending"}]"""), MeetingNotes.sorts(NotesConfig("d")))
        assertEquals("https://www.notion.so/1234", MeetingNotes.url("12-34"))
    }

    @Test fun theNotesDatabaseSurvivesTheSettingsRoundTrip() {
        val doc = json("""{"v":1,"projects":[{"id":"p1","name":"A","color":"#3949AB","sources":[],"notes":{"db":"d","dbTitle":"Verslagen","title":"Naam","date":"Datum","people":null,"acct":"a1234567890","extra":5}},{"id":"p2","name":"B","color":"#3949AB","sources":[]}]}""")
        val s = SettingsCodec.decode(doc)
        assertEquals(NotesConfig("d", "Verslagen", "Naam", "Datum", null, "a1234567890", s.projects[0].notes!!.raw), s.projects[0].notes)
        assertNull(s.projects[1].notes)
        val out = SettingsCodec.encode(s)
        val p1 = out.a("projects")[0] as JsonObject
        assertEquals(JsonPrimitive(5), p1.o("notes")!!["extra"])
        assertEquals(JsonPrimitive("Datum"), p1.o("notes")!!["date"])
        // A project without the key stays without it.
        assertFalse("notes" in (out.a("projects")[1] as JsonObject))
    }
}
