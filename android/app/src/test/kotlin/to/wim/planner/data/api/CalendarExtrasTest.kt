package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.model.PlannerJson
import java.time.ZoneId

/** Reminders, recurrence, join links and RSVP from the Google Calendar API. */
class CalendarExtrasTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private fun event(extra: String) = GoogleCalendarClient.parseEvent(
        "work",
        json("""{"id":"e1","summary":"Overleg","start":{"dateTime":"2026-11-28T10:00:00+01:00"},"end":{"dateTime":"2026-11-28T11:00:00+01:00"}$extra}"""),
        zone,
    )!!

    @Test
    fun `a calendar's default popup reminders are read, other methods skipped`() {
        val c = GoogleCalendarClient.parseCalendar(
            json("""{"id":"work","summary":"Werk","defaultReminders":[{"method":"popup","minutes":10},{"method":"email","minutes":60},{"method":"popup","minutes":30}]}"""),
        )!!
        assertEquals(listOf(10, 30), c.defaultReminders)
    }

    @Test
    fun `an event uses the calendar defaults unless it has overrides`() {
        assertNull(event("").reminders)
        assertNull(event(""","reminders":{"useDefault":true}""").reminders)
        assertEquals(listOf(5), event(""","reminders":{"useDefault":false,"overrides":[{"method":"popup","minutes":5},{"method":"email","minutes":1}]}""").reminders)
        assertEquals(emptyList<Int>(), event(""","reminders":{"useDefault":false}""").reminders)
    }

    @Test
    fun `the series and the video link are read`() {
        val e = event(""","recurringEventId":"abc","conferenceData":{"entryPoints":[{"entryPointType":"phone","uri":"tel:1"},{"entryPointType":"video","uri":"https://meet.example/x"}]}""")
        assertEquals("abc", e.recurringEventId)
        assertEquals(true, e.recurring)
        assertEquals("https://meet.example/x", e.joinUrl)
        assertEquals("https://meet.google.com/abc", event(""","hangoutLink":"https://meet.google.com/abc"""").joinUrl)
    }

    @Test
    fun `an RSVP changes only your own response`() {
        val list = json("""{"a":[{"email":"me@x","self":true,"responseStatus":"needsAction"},{"email":"you@x","responseStatus":"accepted"}]}""")["a"]!!.jsonArray
        val out = GoogleCalendarClient.withResponse(list, "tentative")
        assertEquals("tentative", (out[0] as JsonObject)["responseStatus"]!!.jsonPrimitive.content)
        assertEquals(list[1], out[1])
        val e = event(""","attendees":[{"email":"boss@x","organizer":true},{"email":"me@x","self":true,"responseStatus":"declined"}]""")
        assertEquals("me@x", e.selfAttendee?.email)
        assertEquals(true, e.declined)
    }

    @Test
    fun `a new event's guests are written as email and name, nothing without guests`() {
        val draft = EventDraft("Overleg", 0, 3_600_000, false, guests = listOf(to.wim.planner.data.model.Guest("an@x.be", "An"), to.wim.planner.data.model.Guest("bo@x.be")))
        val body = GoogleCalendarClient.body(draft, zone)
        assertEquals(json("""{"a":[{"email":"an@x.be","displayName":"An"},{"email":"bo@x.be"}]}""")["a"], body["attendees"])
        assertNull(GoogleCalendarClient.body(draft.copy(guests = emptyList()), zone)["attendees"])
        assertNull(GoogleCalendarClient.body(draft.copy(guests = null), zone)["attendees"])
        val e = event(""","organizer":{"self":true},"attendees":[{"email":"me@x","self":true,"organizer":true},{"email":"an@x.be","displayName":"An"}]""")
        assertEquals(listOf("an@x.be"), e.guests.map { it.email })
        assertEquals(true, e.organizerSelf)
    }

    @Test
    fun `the occurrences of a series are read with where the series has them, deleted ones included`() = kotlinx.coroutines.runBlocking {
        val store = to.wim.planner.data.auth.MemoryTokenStore().apply {
            save(to.wim.planner.data.auth.Service.GOOGLE, to.wim.planner.data.auth.Accounts.MAIN, to.wim.planner.data.auth.StoredAccount("g", "r", null))
        }
        val accounts = to.wim.planner.data.auth.Accounts(store, to.wim.planner.data.auth.FakeAuthApi())
        val pages = ArrayDeque(
            listOf(
                """{"nextPageToken":"p2","items":[
                  {"id":"m_1","status":"cancelled","originalStartTime":{"dateTime":"2026-11-26T10:00:00+01:00"}},
                  {"id":"m_2","start":{"dateTime":"2026-12-03T14:00:00+01:00"},"originalStartTime":{"dateTime":"2026-12-03T10:00:00+01:00"}}]}""",
                """{"items":[{"id":"m_3","start":{"dateTime":"2026-12-10T10:00:00+01:00"}}]}""",
            ),
        )
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, pages.removeFirst()) }
        val client = GoogleCalendarClient(ServiceCaller(http, accounts, to.wim.planner.data.auth.Service.GOOGLE))
        val starts = client.instanceStarts("work", "m", zone)
        fun at(text: String) = to.wim.planner.data.model.Dates.parse(text, zone)
        assertEquals(listOf(at("2026-11-26T10:00:00+01:00"), at("2026-12-03T10:00:00+01:00"), at("2026-12-10T10:00:00+01:00")), starts)
        assertEquals(true, http.requests[0].contains("/events/m/instances?showDeleted=true"))
        assertEquals(true, http.requests[1].contains("pageToken=p2"))
    }

    @Test
    fun `birthdays are a read-only calendar of their own, read from the primary calendar`() = kotlinx.coroutines.runBlocking {
        val store = to.wim.planner.data.auth.MemoryTokenStore().apply {
            save(to.wim.planner.data.auth.Service.GOOGLE, to.wim.planner.data.auth.Accounts.MAIN, to.wim.planner.data.auth.StoredAccount("g", "r", null))
        }
        val accounts = to.wim.planner.data.auth.Accounts(store, to.wim.planner.data.auth.FakeAuthApi())
        val bday = """{"id":"b1","eventType":"birthday","summary":"Jan","start":{"date":"2026-12-09"},"end":{"date":"2026-12-10"},"reminders":{"useDefault":false}}"""
        val http = FakeHttp { _, url, _, _ ->
            when {
                url.contains("calendarList") -> HttpResponse(200, """{"items":[{"id":"me@x","summary":"Ik","primary":true,"accessRole":"owner"},{"id":"o@x","accessRole":"reader"}]}""")
                url.contains("/events?") -> HttpResponse(200, """{"items":[$bday]}""")
                else -> HttpResponse(200, bday)
            }
        }
        val client = GoogleCalendarClient(ServiceCaller(http, accounts, to.wim.planner.data.auth.Service.GOOGLE))
        val cals = client.calendars()
        assertEquals(listOf("me@x", "me@x#birthdays", "o@x"), cals.map { it.id })
        assertEquals(listOf(false, true, false), cals.map { it.birthdays })
        assertEquals(false, cals[1].writable)
        val list = client.events("me@x#birthdays", 0L, 1L, zone)
        assertEquals("me@x#birthdays", list.single().calendarId)
        assertEquals(true, http.requests.last().contains("/calendars/me%40x/events?"))
        assertEquals(true, http.requests.last().contains("&eventTypes=birthday"))
        client.events("me@x", 0L, 1L, zone)
        assertEquals(false, http.requests.last().contains("eventTypes=birthday"))
        assertEquals("me@x#birthdays", client.event("me@x#birthdays", "b1", zone)?.calendarId)
        // The same id asked as an ordinary event of the primary calendar is not one.
        assertNull(client.event("me@x", "b1", zone))
        assertEquals("me@x", GoogleCalendarClient.sourceCalendar("me@x#birthdays"))
    }

    @Test
    fun `a calendar colour goes to Google with readable text`() {
        val light = GoogleCalendarClient.colorBody("#FAD165")
        assertEquals("#fad165", light["backgroundColor"]!!.jsonPrimitive.content)
        assertEquals("#000000", light["foregroundColor"]!!.jsonPrimitive.content)
        assertEquals("#ffffff", GoogleCalendarClient.colorBody("#123456")["foregroundColor"]!!.jsonPrimitive.content)
    }

    @Test
    fun `Google's own calendar colours are read and written as Google Calendar shows them`() {
        val all = to.wim.planner.data.model.SettingsCodec.CALENDAR_COLORS
        assertEquals(24, all.size)
        assertEquals(24, all.map { it.key }.toSet().size)
        assertEquals((1..24).toList(), all.map { it.id.toInt() }.sorted())
        // The eleven event colours are among them, with the same colour.
        to.wim.planner.data.model.SettingsCodec.GOOGLE_COLORS.forEach { (key, c) -> assertEquals(key, c, all.first { it.key == key }.color) }
        // The API reports Peacock as the old #9fe1e7: Planner shows Google's #039BE5.
        assertEquals("#039BE5", GoogleCalendarClient.parseCalendar(json("""{"id":"a","backgroundColor":"#9fe1e7"}"""))!!.color)
        // The owner of a shared secondary calendar comes with the calendar list.
        assertEquals("ik@x.be", GoogleCalendarClient.parseCalendar(json("""{"id":"a","dataOwner":"ik@x.be"}"""))!!.dataOwner)
        assertEquals("#795548", GoogleCalendarClient.calendarColor("#AC725E"))
        assertEquals("#123456", GoogleCalendarClient.calendarColor("#123456"))
        // Picking Cocoa writes Google's own Cocoa (colorId 1), so Google shows it by name.
        val cocoa = GoogleCalendarClient.colorBody("#795548")
        assertEquals("1", cocoa["colorId"]!!.jsonPrimitive.content)
        assertEquals("#ac725e", cocoa["backgroundColor"]!!.jsonPrimitive.content)
        // Google refuses any text colour but black or white ("Invalid foreground color"), even the
        // #1d1d1d its own colour list names: every colour Planner offers must go out with one of them.
        all.forEach { c ->
            assertEquals(c.key, "#000000", GoogleCalendarClient.colorBody(c.color)["foregroundColor"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun `saving the event dialog writes only the fields that were changed`() {
        val e = event(""","description":"Agenda","location":"Gent"""")
        val same = EventDraft(e.title, e.start, e.end, e.allDay, description = e.description, location = e.location, free = e.free)
        assertEquals(emptyMap<String, Any>(), GoogleCalendarClient.changedFields(e, same, zone))
        val renamed = GoogleCalendarClient.changedFields(e, same.copy(title = "Nieuw"), zone)
        assertEquals(setOf("summary"), renamed.keys)
        val moved = GoogleCalendarClient.changedFields(e, same.copy(start = e.start + 3_600_000, end = e.end + 3_600_000, free = true), zone)
        assertEquals(setOf("start", "end", "transparency"), moved.keys)
    }
}
