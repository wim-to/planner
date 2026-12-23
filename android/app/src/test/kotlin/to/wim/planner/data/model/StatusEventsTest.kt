package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.LocalDate
import java.time.ZoneId

/** Out of office, focus time and working location (StatusEvents; Windows: statusEvents.test.js). */
class StatusEventsTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private fun parse(extra: String, start: String = """{"dateTime":"2026-12-07T09:00:00+01:00"}""", end: String = """{"dateTime":"2026-12-07T12:00:00+01:00"}""") =
        GoogleCalendarClient.parseEvent("wim@firma.be", json("""{"id":"e","summary":"","start":$start,"end":$end$extra}"""), zone)!!

    @Test
    fun `status fields are read from Google`() {
        val away = parse(""","eventType":"outOfOffice","outOfOfficeProperties":{"autoDeclineMode":"declineAllConflictingInvitations","declineMessage":"Op reis"}""")
        assertTrue(away.autoDecline)
        assertEquals("Op reis", away.declineMessage)
        assertNull(away.place)
        val focus = parse(""","eventType":"focusTime","focusTimeProperties":{"autoDeclineMode":"declineNone"}""")
        assertFalse(focus.autoDecline)
        val office = parse(""","eventType":"workingLocation","workingLocationProperties":{"type":"officeLocation","officeLocation":{"label":"Gent"}}""")
        assertEquals(StatusEvents.OFFICE, office.place)
        assertEquals("Gent", office.placeLabel)
        val custom = parse(""","eventType":"workingLocation","workingLocationProperties":{"customLocation":{"label":"Café"}}""")
        assertEquals(StatusEvents.CUSTOM, custom.place)
        val home = parse(""","eventType":"workingLocation","workingLocationProperties":{"type":"homeOffice","homeOffice":{}}""")
        assertEquals(StatusEvents.HOME, home.place)
        assertNull(parse("").place)
    }

    @Test
    fun `the offline answer keeps the status fields`() {
        val office = parse(""","eventType":"workingLocation","workingLocationProperties":{"type":"officeLocation","officeLocation":{"label":"Gent"}}""")
        assertEquals(office, GoogleCalendarClient.parseEvent("wim@firma.be", GoogleCalendarClient.rawEvent(office, zone), zone))
        val away = parse(""","eventType":"outOfOffice","outOfOfficeProperties":{"autoDeclineMode":"declineOnlyNewConflictingInvitations","declineMessage":"Weg"}""")
        assertEquals(away, GoogleCalendarClient.parseEvent("wim@firma.be", GoogleCalendarClient.rawEvent(away, zone), zone))
    }

    @Test
    fun `status events only on your own primary calendar of a work account`() {
        assertTrue(StatusEvents.canHold(CalendarInfo("wim@firma.be", "Wim", accessRole = "owner", primary = true)))
        assertFalse(StatusEvents.canHold(CalendarInfo("wim@gmail.com", "Wim", accessRole = "owner", primary = true)))
        assertFalse(StatusEvents.canHold(CalendarInfo("x@googlemail.com", "X", accessRole = "owner", primary = true)))
        assertFalse(StatusEvents.canHold(CalendarInfo("team@group.calendar.google.com", "Team", accessRole = "owner")))
        assertFalse(StatusEvents.canHold(CalendarInfo("baas@firma.be", "Baas", accessRole = "writer", primary = true)))
        assertFalse(StatusEvents.canHold(CalendarInfo("wim@firma.be#birthdays", "V", accessRole = "owner", primary = true, birthdays = true)))
        assertFalse(StatusEvents.canHold(null))
    }

    @Test
    fun `a new status event gets the fields and times Google asks`() {
        val day = Dates.startOfDay(LocalDate.of(2026, 12, 7), zone)
        val away = GoogleCalendarClient.body(
            EventDraft("Weg", day, day + 3 * Dates.DAY, true, location = "Gent", guests = listOf(Guest("a@b.be")), statusType = StatusEvents.AWAY, status = StatusEvents.Settings(autoDecline = true, declineMessage = " Op reis ")),
            zone,
        )
        assertEquals("outOfOffice", away["eventType"]!!.jsonPrimitive.content)
        assertEquals("opaque", away["transparency"]!!.jsonPrimitive.content)
        // Whole days of out of office are midnight to midnight, no guests or place.
        assertEquals("2026-12-07T00:00:00+01:00", (away["start"] as JsonObject)["dateTime"]!!.jsonPrimitive.content)
        assertEquals("2026-12-10T00:00:00+01:00", (away["end"] as JsonObject)["dateTime"]!!.jsonPrimitive.content)
        assertNull(away["attendees"])
        assertNull(away["location"])
        val props = away["outOfOfficeProperties"] as JsonObject
        assertEquals("declineOnlyNewConflictingInvitations", props["autoDeclineMode"]!!.jsonPrimitive.content)
        assertEquals("Op reis", props["declineMessage"]!!.jsonPrimitive.content)

        val focus = GoogleCalendarClient.body(EventDraft("", day + 9 * Dates.HOUR, day + 11 * Dates.HOUR, false, statusType = StatusEvents.FOCUS), zone)
        assertEquals("declineNone", (focus["focusTimeProperties"] as JsonObject)["autoDeclineMode"]!!.jsonPrimitive.content)
        assertEquals("doNotDisturb", (focus["focusTimeProperties"] as JsonObject)["chatStatus"]!!.jsonPrimitive.content)

        // An all-day working location is one day.
        val loc = GoogleCalendarClient.body(
            EventDraft("Kantoor", day, day + 2 * Dates.DAY, true, statusType = StatusEvents.WORK_LOCATION, status = StatusEvents.Settings(place = StatusEvents.OFFICE, placeLabel = "Gent")),
            zone,
        )
        assertEquals("2026-12-08", (loc["end"] as JsonObject)["date"]!!.jsonPrimitive.content)
        assertEquals("transparent", loc["transparency"]!!.jsonPrimitive.content)
        assertEquals("public", loc["visibility"]!!.jsonPrimitive.content)
        val w = loc["workingLocationProperties"] as JsonObject
        assertEquals("officeLocation", w["type"]!!.jsonPrimitive.content)
        assertEquals("Gent", (w["officeLocation"] as JsonObject)["label"]!!.jsonPrimitive.content)
        // An ordinary event has none of them.
        assertNull(GoogleCalendarClient.body(EventDraft("x", day, day + Dates.HOUR, false), zone)["eventType"])
    }

    @Test
    fun `an edit writes the status settings only when they changed`() {
        val away = parse(""","eventType":"outOfOffice","outOfOfficeProperties":{"autoDeclineMode":"declineNone"}""")
        val same = EventDraft(away.title, away.start, away.end, false, statusType = away.eventType, status = StatusEvents.Settings())
        assertTrue(GoogleCalendarClient.changedFields(away, same, zone).isEmpty())
        val on = same.copy(status = StatusEvents.Settings(autoDecline = true))
        assertEquals(setOf("outOfOfficeProperties"), GoogleCalendarClient.changedFields(away, on, zone).keys)
        // Busy or free stays Google's.
        assertTrue(GoogleCalendarClient.changedFields(away, same.copy(free = true), zone).isEmpty())
    }

    @Test
    fun `a working location is named after its place`() {
        val words = mapOf(StatusEvents.HOME to "Thuis", StatusEvents.OFFICE to "Kantoor", StatusEvents.CUSTOM to "Elders")
        assertEquals("Thuis", StatusEvents.placeName(StatusEvents.HOME, "", "", words))
        assertEquals("Gent", StatusEvents.placeName(StatusEvents.OFFICE, "Gent", "Office", words))
        assertEquals("Elders", StatusEvents.placeName(StatusEvents.CUSTOM, "", "", words))
        assertEquals("Home", StatusEvents.placeName(StatusEvents.HOME, "", "Home", words))
    }

    @Test
    fun `out of office and a working location take no tasks and have no block menu`() {
        val away = parse(""","eventType":"outOfOffice"""")
        val focus = parse(""","eventType":"focusTime"""")
        val loc = parse(""","eventType":"workingLocation"""")
        assertTrue(StatusEvents.takesNoTasks(away))
        assertFalse(StatusEvents.takesNoTasks(focus))
        assertTrue(StatusEvents.takesNoTasks(loc))
        assertTrue(BlockMenu.actions(BlockMenu.Kind.STATUS, false, true, 0).isEmpty())
    }

    @Test
    fun `a text that was emptied is written as empty on an event that exists (audit 2026-12-23)`() {
        val none = StatusEvents.Settings(place = StatusEvents.OFFICE)
        assertEquals("""{"autoDeclineMode":"declineNone","declineMessage":null}""", StatusEvents.props(StatusEvents.AWAY, none, edit = true).getValue("outOfOfficeProperties").toString())
        assertEquals("""{"type":"officeLocation","officeLocation":{"label":null}}""", StatusEvents.props(StatusEvents.WORK_LOCATION, none, edit = true).getValue("workingLocationProperties").toString())
        assertEquals("""{"autoDeclineMode":"declineNone"}""", StatusEvents.props(StatusEvents.AWAY, none).getValue("outOfOfficeProperties").toString())
    }

    @Test
    fun `what Google keeps and Planner has no choice for stays when something else changes`() {
        val o = PlannerJson.parseToJsonElement("""{"eventType":"focusTime","focusTimeProperties":{"autoDeclineMode":"declineAllConflictingInvitations","declineMessage":"Druk","chatStatus":"available"}}""") as kotlinx.serialization.json.JsonObject
        val s = StatusEvents.fromGoogle(o)!!
        assertEquals(o.o("focusTimeProperties"), StatusEvents.props(StatusEvents.FOCUS, s)["focusTimeProperties"])
        val off = StatusEvents.props(StatusEvents.FOCUS, s.copy(autoDecline = false))["focusTimeProperties"] as kotlinx.serialization.json.JsonObject
        assertEquals("declineNone", off.s("autoDeclineMode"))
    }

    @Test
    fun `who made an event survives the offline answer`() {
        val e = parse(""","creator":{"email":"wim@firma.be"}""")
        assertEquals("wim@firma.be", e.creator)
        assertEquals(e, GoogleCalendarClient.parseEvent("wim@firma.be", GoogleCalendarClient.rawEvent(e, zone), zone))
    }
}
