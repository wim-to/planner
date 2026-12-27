package to.wim.planner.data.model

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The same cases as Windows' weather.test.js. */
class WeatherTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun day(d: Int) = LocalDate.of(2026, 12, 1).plusDays(d - 1L)
    private fun at(d: Int, h: Int = 0, m: Int = 0) = Dates.at(day(d), h * 60 + m, zone)
    private val now = at(27, 9, 30)
    private fun event(cal: String = "me@x", type: String = "default") = CalEvent(calendarId = cal, id = "e", title = "", start = 0, end = 1, eventType = type)

    @Test
    fun `not birthdays, holidays, status events or the phone's own calendars`() {
        assertTrue(Weather.eventHas(event()))
        assertTrue(Weather.eventHas(event(type = "fromGmail")))
        for (type in listOf("birthday", "outOfOffice", "focusTime", "workingLocation")) assertFalse(type, Weather.eventHas(event(type = type)))
        assertFalse(Weather.eventHas(event(cal = "nl.be#holiday@group.v.calendar.google.com")))
        assertFalse("events of the phone's own calendars stay on it", Weather.eventHas(event(cal = "device:3")))
    }

    @Test
    fun `the location and home go along, the server chooses`() {
        val item = Weather.Item(at(28, 10), at(28, 11), location = " Gent ")
        assertEquals(jsonOf("location" to "Gent", "home" to "Brugge", "start" to at(28, 10), "end" to at(28, 11)), Weather.query(item, " Brugge ", now, zone))
        assertEquals(jsonOf("home" to "Brugge", "start" to at(28, 10), "end" to at(28, 11)), Weather.query(item.copy(location = ""), "Brugge", now, zone))
        assertNull(Weather.query(item.copy(location = ""), "", now, zone))
    }

    @Test
    fun `a weather app opens at the day, or as it is for several days`() {
        fun item(d: Int, h: Int) = Weather.Item(at(d, h), at(d, h + 1))
        assertEquals(0, Weather.dayAhead(listOf(item(27, 8)), now, zone))
        assertEquals(1, Weather.dayAhead(listOf(item(28, 0)), now, zone))
        assertEquals("two moments on one day", 3, Weather.dayAhead(listOf(item(30, 8), item(30, 18)), now, zone))
        assertNull(Weather.dayAhead(listOf(item(28, 8), item(30, 8)), now, zone))
        assertNull(Weather.dayAhead(emptyList(), now, zone))
        assertEquals("a trip that already started", 0, Weather.dayAhead(listOf(Weather.Item(at(25), at(30), allDay = true)), now, zone))
    }

    @Test
    fun `from now up to a week ahead`() {
        fun q(start: Long, end: Long) = Weather.query(Weather.Item(start, end), "Gent", now, zone)
        assertNull(q(at(27, 8), at(27, 9)))
        assertNotNull(q(at(27, 9), at(27, 10)))
        assertNotNull(q(at(34, 23), at(35, 1)))
        assertNull(q(at(35), at(35, 1)))
        assertNull(q(at(28, 11), at(28, 10)))
    }

    @Test
    fun `whole days by date, the first still to come`() {
        fun q(from: Int, to: Int) = Weather.query(Weather.Item(at(from), at(to), allDay = true), "Gent", now, zone)
        assertEquals(jsonOf("home" to "Gent", "date" to "2026-12-29"), q(29, 30))
        assertEquals(jsonOf("home" to "Gent", "date" to "2026-12-27"), q(25, 30))
        assertEquals(jsonOf("home" to "Gent", "date" to "2026-12-27"), q(27, 28))
        assertNull(q(26, 27))
    }

    @Test
    fun `a planned moment of a routine as an item`() {
        fun m(start: Int?, end: Int?, days: Int = 0) = Weather.moment(PlanFields(day(28), start, end, days), 20, zone)
        assertEquals(Weather.Item(at(28, 18), at(28, 18, 45)), m(1080, 1125))
        assertEquals(Weather.Item(at(28, 18), at(28, 18, 20)), m(1080, null))
        assertEquals(Weather.Item(at(28, 23, 30), at(29)), m(1410, 0))
        assertEquals(Weather.Item(at(28, 23, 30), at(29)), m(1410, 1440))
        assertEquals(Weather.Item(at(28, 23, 30), at(29)), m(1410, 0, days = 1))
        assertEquals(Weather.Item(at(28), at(29), allDay = true), m(null, null))
        assertNull(Weather.moment(PlanFields(null, null, null), 20, zone))
    }

    @Test
    fun `the settings keep the home location and a category's weather`() {
        val doc = PlannerJson.parseToJsonElement("""{"home":" Gent ","routines":{"db":"a","log":"b","cats":{"Lopen":{"weather":true,"minutes":30},"Pillen":{"minutes":5}}}}""") as JsonObject
        val s = SettingsCodec.decode(doc)
        assertEquals("Gent", s.home)
        assertTrue(Weather.categoryHas(s, "Lopen"))
        assertFalse(Weather.categoryHas(s, "Pillen"))
        assertFalse(Weather.categoryHas(s, null))
        val out = SettingsCodec.encode(s)
        assertEquals("Gent", out.s("home"))
        val cats = out.o("routines").o("cats")
        assertEquals(true, cats.o("Lopen").b("weather"))
        assertFalse("weather" in cats.o("Pillen")!!)
        assertFalse("home" in SettingsCodec.encode(PlannerSettings()))
        // Cleared here: written as empty, so the other devices clear it too.
        assertEquals("", SettingsCodec.encode(s.copy(home = "")).s("home"))
    }

    @Test
    fun `the weather app's link has the place and the day, and never a guess`() {
        fun at(place: String, lat: Double?, lon: Double?) = WeatherInfo("rain", 8, 70, true, place, lat, lon)
        val gent = at("Gent", 51.05, 3.72)
        val before = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("nl-BE")) // A decimal comma.
        try {
            assertEquals("expressiveweather://open?lat=51.05&lon=3.72&name=Gent&day=2", Weather.appLink(listOf(gent), 2))
        } finally {
            java.util.Locale.setDefault(before)
        }
        assertEquals("expressiveweather://open?lat=-22.91&lon=-43.2&name=S%C3%A3o%20Jo%C3%A3o%20%26%20Co&day=0", Weather.appLink(listOf(at("São João & Co", -22.91, -43.2)), 0))
        assertEquals("moments on several days", "expressiveweather://open?lat=51.05&lon=3.72&name=Gent", Weather.appLink(listOf(gent, gent.copy(temp = 5)), null))
        assertEquals("no name", "expressiveweather://open?lat=0.0&lon=0.0&day=1", Weather.appLink(listOf(at("", 0.0, 0.0)), 1))
        assertEquals("an older server", "expressiveweather://open?day=1", Weather.appLink(listOf(at("Gent", null, null)), 1))
        assertEquals("different places", "expressiveweather://open?day=1", Weather.appLink(listOf(gent, at("Brugge", 51.21, 3.22)), 1))
        assertEquals("expressiveweather://open", Weather.appLink(emptyList(), null))
    }

    @Test
    fun `the position is read only when it is whole and possible`() {
        fun read(position: String) = Weather.decode(PlannerJson.parseToJsonElement("""{"weather":{"kind":"rain","temp":8,"rain":70,"day":true,"place":"Gent"$position}}""") as JsonObject)!!.let { it.lat to it.lon }
        assertEquals(51.05 to -3.0, read(""","lat":51.05,"lon":-3"""))
        for (x in listOf("", ""","lat":51.05""", ""","lat":null,"lon":3.72""", ""","lat":95,"lon":3.72""", ""","lat":"NaN","lon":3.72""")) assertEquals(x, null to null, read(x))
    }

    @Test
    fun `an answer is kept for half an hour, a failure is asked again`() = runBlocking {
        var clock = 0L
        var answer: Pair<Int, JsonObject?> = 0 to null
        val seen = mutableListOf<Pair<String, JsonObject>>()
        val w = WeatherSearch(call = { path, body -> seen += path to body; answer }, where = { mapOf("language" to "nl") }, now = { clock })
        val q = jsonOf("home" to "Gent", "date" to "2026-12-28")
        assertNull(w.get(q))
        answer = 200 to (PlannerJson.parseToJsonElement("""{"weather":{"kind":"rain","temp":8,"rain":70,"day":true,"place":"Gent"}}""") as JsonObject)
        val info = WeatherInfo("rain", 8, 70, true, "Gent")
        assertEquals(info, w.get(q))
        assertEquals(info, w.get(q))
        assertEquals(2, seen.size)
        assertEquals("weather" to jsonOf("home" to "Gent", "date" to "2026-12-28", "language" to "nl"), seen[1])
        clock = WeatherSearch.KEEP_MS
        answer = 200 to (PlannerJson.parseToJsonElement("""{"weather":null}""") as JsonObject)
        assertNull(w.get(q))
        assertNull(w.get(q))
        assertEquals(3, seen.size)
    }
}
