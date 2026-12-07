package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.LocalDateTime
import java.time.ZoneId

/** A timed event from 0:00 to 0:00 is shown as all-day; Google keeps its times. */
class WholeDaysTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun ms(d: Int, h: Int = 0, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()

    private fun google(json: String) = GoogleCalendarClient.parseEvent("cal", Json.parseToJsonElement(json) as JsonObject, zone)!!
    private fun timed(start: String, end: String) =
        google("""{"id":"t","summary":"Trip","start":{"dateTime":"$start","timeZone":"Europe/Brussels"},"end":{"dateTime":"$end"}}""")

    @Test
    fun `only 0 00 to 0 00 counts as whole days`() {
        assertTrue(Dates.isWholeDays(ms(8), ms(9), zone))
        assertTrue(Dates.isWholeDays(ms(8), ms(11), zone))
        assertFalse(Dates.isWholeDays(ms(8), ms(8), zone))
        assertFalse(Dates.isWholeDays(ms(8), ms(8, 23, 59), zone))
        assertFalse(Dates.isWholeDays(ms(8, 9), ms(9), zone))
        assertFalse(Dates.isWholeDays(ms(8), ms(9, 0, 30), zone))
    }

    @Test
    fun `midnight to midnight over several days is shown as all-day`() {
        val e = timed("2026-12-08T00:00:00+01:00", "2026-12-11T00:00:00+01:00")
        assertTrue(e.allDay)
        assertTrue(e.timedAllDay)
        assertEquals(ms(8), e.start)
        assertEquals(ms(11), e.end)
        val meeting = timed("2026-12-08T10:00:00+01:00", "2026-12-08T11:00:00+01:00")
        assertFalse(meeting.allDay)
        assertFalse(meeting.timedAllDay)
        // Midnight elsewhere is not midnight here.
        assertFalse(timed("2026-12-08T00:00:00-05:00", "2026-12-09T00:00:00-05:00").allDay)
        val holiday = google("""{"id":"h","start":{"date":"2026-12-08"},"end":{"date":"2026-12-09"}}""")
        assertTrue(holiday.allDay)
        assertFalse(holiday.timedAllDay)
    }

    @Test
    fun `Google keeps its times when it is moved or written back`() {
        val e = timed("2026-12-08T00:00:00+01:00", "2026-12-09T00:00:00+01:00")
        assertFalse(GoogleCalendarClient.asDates(e))
        val moved = EventDraft(e.title, ms(10), ms(11), true)
        val fields = GoogleCalendarClient.changedFields(e, moved, zone)
        assertNotNull((fields["start"] as JsonObject)["dateTime"])
        assertNull((fields["start"] as JsonObject)["date"])
        // The answer to an offline change reads back the same.
        assertEquals(e, GoogleCalendarClient.parseEvent("cal", GoogleCalendarClient.rawEvent(e, zone), zone))
        // A timed event switched to all-day is written as dates.
        val meeting = timed("2026-12-08T10:00:00+01:00", "2026-12-08T11:00:00+01:00")
        assertTrue(GoogleCalendarClient.asDates(meeting, true))
    }

    @Test
    fun `a phone calendar event from midnight to midnight is shown as all-day too`() {
        val row = DeviceEventRow(7, "Trip", "", "", ms(8), ms(10), allDay = false, free = false, declined = false, uid = null, recurring = false)
        val e = DeviceCalendars.event(row, "device:1", zone)
        assertTrue(e.allDay)
        assertEquals(ms(8), e.start)
        assertEquals(ms(10), e.end)
        assertFalse(DeviceCalendars.event(row.copy(end = ms(9, 12)), "device:1", zone).allDay)
    }
}
