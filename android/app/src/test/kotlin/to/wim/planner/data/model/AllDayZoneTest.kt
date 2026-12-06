package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** All-day events stay on their own dates when the phone travels to another time zone. */
class AllDayZoneTest {
    private val brussels = ZoneId.of("Europe/Brussels")
    private val newYork = ZoneId.of("America/New_York")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun google(json: String, zone: ZoneId) =
        GoogleCalendarClient.parseEvent("cal", Json.parseToJsonElement(json) as JsonObject, zone)!!

    private val holiday = """{"id":"h","summary":"Holiday","start":{"date":"2026-12-24"},"end":{"date":"2026-12-27"}}"""
    private val meeting = """{"id":"m","summary":"Meeting","start":{"dateTime":"2026-12-24T14:00:00+01:00","timeZone":"Europe/Brussels"},"end":{"dateTime":"2026-12-24T15:00:00+01:00"}}"""

    @Test
    fun `an all-day event placed in Brussels keeps its dates in New York and Tokyo`() {
        val loaded = google(holiday, brussels)
        // Without following the zone it would start on the 23rd in New York.
        assertEquals(LocalDate.of(2026, 12, 23), Dates.dayOf(loaded.start, newYork))
        for (zone in listOf(newYork, tokyo)) {
            val moved = AllDayZone.event(loaded, brussels, zone)
            assertEquals(LocalDate.of(2026, 12, 24), Dates.dayOf(moved.start, zone))
            assertEquals(LocalDate.of(2026, 12, 27), Dates.dayOf(moved.end, zone))
            // The same as loading it in that zone.
            assertEquals(google(holiday, zone), moved)
        }
    }

    @Test
    fun `there and back again ends where it started`() {
        val loaded = google(holiday, brussels)
        val back = AllDayZone.event(AllDayZone.event(loaded, brussels, tokyo), tokyo, brussels)
        assertEquals(loaded, back)
    }

    @Test
    fun `a timed event keeps its moment, shown in the new zone`() {
        val loaded = google(meeting, brussels)
        assertSame(loaded, AllDayZone.event(loaded, brussels, newYork))
        assertEquals(8, Instant.ofEpochMilli(loaded.start).atZone(newYork).hour)
    }

    @Test
    fun `nothing moves in the same zone or without all-day events, so the list stays the same`() {
        val list = listOf(google(holiday, brussels), google(meeting, brussels))
        assertSame(list, AllDayZone.events(list, brussels, brussels))
        val timed = listOf(list[1])
        assertSame(timed, AllDayZone.events(timed, brussels, newYork))
        val moved = AllDayZone.events(list, brussels, newYork)
        assertEquals(list[1], moved[1])
        assertEquals(LocalDate.of(2026, 12, 24), Dates.dayOf(moved[0].start, newYork))
    }

    @Test
    fun `an all-day event on the night the clocks change stays one day`() {
        val day = """{"id":"d","start":{"date":"2026-03-29"},"end":{"date":"2026-03-30"}}"""
        val moved = AllDayZone.event(google(day, newYork), newYork, brussels)
        assertEquals(Dates.startOfDay(LocalDate.of(2026, 3, 29), brussels), moved.start)
        assertEquals(Dates.startOfDay(LocalDate.of(2026, 3, 30), brussels), moved.end)
    }

    @Test
    fun `a saved zone that is missing or unknown reads as null`() {
        assertNull(AllDayZone.zoneOf(null))
        assertNull(AllDayZone.zoneOf("Mars/Olympus"))
        assertEquals(tokyo, AllDayZone.zoneOf("Asia/Tokyo"))
    }
}

/** The loaded data (and the saved copy) follows the phone's time zone. */
class PlacedInTest {
    private val brussels = ZoneId.of("Europe/Brussels")
    private val newYork = ZoneId.of("America/New_York")

    private val day = CalEvent("c", "d", "Day", start = Dates.startOfDay(LocalDate.of(2026, 12, 24), brussels), end = Dates.startOfDay(LocalDate.of(2026, 12, 25), brussels), allDay = true)
    private val timed = CalEvent("c", "t", "Timed", start = 1_000_000, end = 2_000_000)

    @Test
    fun `a copy saved in Brussels and opened in New York has its all-day events on their dates, also in the coming days`() {
        val saved = to.wim.planner.data.repo.PlannerData(events = listOf(day, timed), ahead = listOf(day), zone = "Europe/Brussels")
        val opened = to.wim.planner.data.repo.PlannerRepository.placedIn(saved, newYork)
        assertEquals("America/New_York", opened.zone)
        assertEquals(LocalDate.of(2026, 12, 24), Dates.dayOf(opened.events[0].start, newYork))
        assertEquals(LocalDate.of(2026, 12, 25), Dates.dayOf(opened.events[0].end, newYork))
        assertEquals(LocalDate.of(2026, 12, 24), Dates.dayOf(opened.ahead[0].start, newYork))
        assertSame(timed, opened.events[1])
    }

    @Test
    fun `the same zone changes nothing, and a copy without a zone is stamped as it is`() {
        val saved = to.wim.planner.data.repo.PlannerData(events = listOf(day), zone = "Europe/Brussels")
        assertSame(saved, to.wim.planner.data.repo.PlannerRepository.placedIn(saved, brussels))
        val old = to.wim.planner.data.repo.PlannerData(events = listOf(day))
        val stamped = to.wim.planner.data.repo.PlannerRepository.placedIn(old, newYork)
        assertEquals("America/New_York", stamped.zone)
        assertSame(old.events, stamped.events)
    }
}
