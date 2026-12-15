package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventCopyTest {
    private val calendars = listOf(
        CalendarInfo("work", "Werk", acct = "main"),
        CalendarInfo("slots", "Tijdsloten", acct = "main"),
        CalendarInfo("private", "Privé", acct = "a0000000001"),
    )

    @Test
    fun `an event is copied only between calendars of different Google accounts`() {
        assertFalse(EventCopy.acrossAccounts(calendars, "work", "slots"))
        assertTrue(EventCopy.acrossAccounts(calendars, "private", "slots"))
        assertTrue(EventCopy.acrossAccounts(calendars, "slots", "private"))
        // An unknown calendar: a move is tried, so its error is shown and nothing is copied.
        assertFalse(EventCopy.acrossAccounts(calendars, "gone", "slots"))
        assertFalse(EventCopy.acrossAccounts(calendars, "work", "gone"))
    }

    @Test
    fun `the copy takes every field that can be written and leaves Google's own`() {
        val raw = PlannerJson.parseToJsonElement(
            """{"id":"e1","etag":"x","htmlLink":"h","iCalUID":"u","status":"confirmed","recurringEventId":"m","organizer":{"email":"me@x","self":true},
              "summary":"Overleg","description":"Agenda","location":"Kantoor",
              "start":{"dateTime":"2026-12-03T10:00:00+01:00","timeZone":"Europe/Brussels"},"end":{"dateTime":"2026-12-03T11:00:00+01:00","timeZone":"Europe/Brussels"},
              "transparency":"transparent","visibility":"private","colorId":"5",
              "reminders":{"useDefault":false,"overrides":[{"method":"popup","minutes":10}]},
              "conferenceData":{"conferenceId":"abc","entryPoints":[{"entryPointType":"video","uri":"https://meet.google.com/abc"}]},
              "attendees":[{"email":"me@x","self":true,"organizer":true,"responseStatus":"accepted"},{"email":"you@x","displayName":"You","optional":true,"responseStatus":"needsAction","id":"9"},{"displayName":"no mail"}]}""",
        ).jsonObject
        val expected = PlannerJson.parseToJsonElement(
            """{"summary":"Overleg","description":"Agenda","location":"Kantoor",
              "start":{"dateTime":"2026-12-03T10:00:00+01:00","timeZone":"Europe/Brussels"},"end":{"dateTime":"2026-12-03T11:00:00+01:00","timeZone":"Europe/Brussels"},
              "transparency":"transparent","visibility":"private","colorId":"5",
              "reminders":{"useDefault":false,"overrides":[{"method":"popup","minutes":10}]},
              "conferenceData":{"conferenceId":"abc","entryPoints":[{"entryPointType":"video","uri":"https://meet.google.com/abc"}]},
              "attendees":[{"email":"me@x","responseStatus":"accepted"},{"email":"you@x","displayName":"You","optional":true,"responseStatus":"needsAction"}]}""",
        ).jsonObject
        assertEquals(expected, EventCopy.body(raw))
        assertEquals(setOf("summary", "start"), EventCopy.body(PlannerJson.parseToJsonElement("""{"id":"e","summary":"x","start":{"date":"2026-12-03"}}""").jsonObject).keys)
    }
}
