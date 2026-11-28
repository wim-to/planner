package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TimeTrackingTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val cfg = TimeConfig("tdb", "Naam", "Datum", "Status", "Bezig", "Klaar", taskRelation = "Taak", opdracht = "Opdracht", roundingMinutes = 15)

    private fun at(hm: String) = Dates.parse("2026-11-28T$hm:00", zone)!!

    @Test
    fun `stop rounds the end up in steps from the start, at least one step`() {
        assertEquals(at("09:07") to at("09:22"), TimeTracking.stopTimes(at("09:07"), at("09:10"), 15))
        assertEquals(at("09:07") to at("09:37"), TimeTracking.stopTimes(at("09:07"), at("09:23"), 15))
        assertEquals(at("09:07") to at("09:22"), TimeTracking.stopTimes(at("09:07"), at("09:22"), 15))
        assertEquals(at("09:07") to at("09:07"), TimeTracking.stopTimes(at("09:07"), at("09:07") + 20_000, 0))
        assertEquals(at("09:07") to at("09:12"), TimeTracking.stopTimes(at("09:07") + 30_000, at("09:07") + 40_000, 5))
    }

    @Test
    fun `start properties hold title, start, running status and the task relation`() {
        val props = TimeTracking.startProperties(cfg, "select", "Offerte", at("09:07") + 12_000, "a".repeat(32), null, zone)
        assertEquals("""{"select":{"name":"Bezig"}}""", props["Status"].toString())
        assertEquals("""{"date":{"start":"2026-11-28T09:07:00+01:00"}}""", props["Datum"].toString())
        assertEquals("""{"relation":[{"id":"${"a".repeat(32)}"}]}""", props["Taak"].toString())
        assertTrue("Opdracht" !in props)
    }

    @Test
    fun `stop properties hold start and end and the done status`() {
        val props = TimeTracking.stopProperties(cfg, "status", at("09:00"), at("09:15"), null, "o".repeat(32), zone)
        assertEquals("""{"status":{"name":"Klaar"}}""", props["Status"].toString())
        assertEquals("""{"date":{"start":"2026-11-28T09:00:00+01:00","end":"2026-11-28T09:15:00+01:00"}}""", props["Datum"].toString())
        assertTrue("Opdracht" in props)
    }

    @Test
    fun `a running page made by another app is adopted`() {
        val page = PlannerJson.parseToJsonElement(
            """{"id":"12345678-1234-1234-1234-123456789abc","url":"u","properties":{
              "Naam":{"type":"title","title":[{"plain_text":"Mail"}]},
              "Datum":{"type":"date","date":{"start":"2026-11-28T09:00:00.000+01:00","end":null}},
              "Status":{"type":"status","status":{"name":"Bezig"}},
              "Taak":{"type":"relation","relation":[{"id":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"}]}}}""",
        ).jsonObject
        val e = TimeTracking.parseEntry(page, cfg, "p1", zone)!!
        assertTrue(e.running)
        assertNull(e.end)
        assertEquals("Mail", e.description)
        assertEquals(listOf("a".repeat(32)), e.taskIds)
        val older = e.copy(id = "x", start = e.start - Dates.HOUR)
        assertEquals(e, TimeTracking.current(listOf(older, e, e.copy(id = "y", running = false, end = e.start + 1))))
    }

    @Test
    fun `day totals count only the part on that day`() {
        val entries = listOf(
            TimeEntry("1", "p", "", Dates.parse("2026-11-27T23:30:00", zone)!!, at("00:30")),
            TimeEntry("2", "p", "", at("10:00"), at("10:45")),
        )
        assertEquals(75, TimeTracking.dayTotal(entries, LocalDate.parse("2026-11-28"), at("12:00"), zone))
        assertEquals("1:02:03", TimeTracking.clock(3_723_000))
    }

    @Test
    fun `opdracht is auto-filled only when clear`() {
        assertEquals("a", TimeTracking.pickOpdracht(listOf("a"), null))
        assertEquals("b", TimeTracking.pickOpdracht(listOf("a", "b"), "b"))
        assertNull(TimeTracking.pickOpdracht(listOf("a", "b"), "c"))
    }
}
