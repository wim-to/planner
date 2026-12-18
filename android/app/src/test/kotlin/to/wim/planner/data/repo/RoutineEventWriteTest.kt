package to.wim.planner.data.repo

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.jsonOf

/**
 * A planned routine deleted or moved on the phone stays deleted or moved (Wim, 2026-12-18: it came
 * back, or a move between a time and the whole day was refused by Google).
 */
class RoutineEventWriteTest {
    private val hour = 3_600_000L
    private fun ev(id: String, start: Long) = CalEvent("cal", id, "Vitamines", start = start, end = start + hour, routineId = "r1")

    // The app loaded day 0 to 1; the coming days (widgets, routines) are kept apart in ahead.
    private val day = 24 * hour
    private val inRange = ev("a", 2 * hour)
    private val later = ev("b", 5 * day)
    private val data = PlannerData(events = listOf(inRange), rangeFrom = 0, rangeTo = day, ahead = listOf(inRange, later))

    @Test fun `a deleted moment outside the loaded days is gone from what the routines read`() {
        assertTrue(data.eventsAhead.any { it.id == "b" })
        val d = data.withEvent(later.key, null)
        assertFalse(d.eventsAhead.any { it.id == "b" })
        assertFalse(d.withEvent(inRange.key, null).eventsAhead.any { it.id == "a" })
    }

    @Test fun `a moved moment is only at its new place, also once the loaded days change`() {
        val moved = later.copy(start = 6 * day, end = 6 * day + hour)
        val d = data.withEvent(later.key, moved)
        assertEquals(listOf(6 * day), d.eventsAhead.filter { it.id == "b" }.map { it.start })
        // A new range is loaded without it: the coming days still have it at its new place.
        val reloaded = d.copy(events = listOf(inRange))
        assertEquals(listOf(6 * day), reloaded.eventsAhead.filter { it.id == "b" }.map { it.start })
    }

    @Test fun `a new moment is there`() {
        val made = ev("c", 3 * day)
        assertEquals(1, data.withEvent(made.key, made).eventsAhead.count { it.id == "c" })
    }

    @Test fun `a move to the whole day clears the time and the other way round`() {
        val toDay = GoogleCalendarClient.patchTimes(jsonOf("start" to jsonOf("date" to "2026-12-19"), "end" to jsonOf("date" to "2026-12-20"), "transparency" to "opaque"))
        assertEquals(JsonNull, (toDay["start"] as JsonObject)["dateTime"])
        assertEquals(JsonNull, (toDay["end"] as JsonObject)["dateTime"])
        assertEquals(JsonPrimitive("2026-12-19"), (toDay["start"] as JsonObject)["date"])
        assertEquals(JsonPrimitive("opaque"), toDay["transparency"])
        val toTime = GoogleCalendarClient.patchTimes(
            jsonOf("start" to jsonOf("dateTime" to "2026-12-19T08:00:00+01:00", "timeZone" to "Europe/Brussels"), "end" to jsonOf("dateTime" to "2026-12-19T08:15:00+01:00", "timeZone" to "Europe/Brussels")),
        )
        assertEquals(JsonNull, (toTime["start"] as JsonObject)["date"])
        assertEquals(JsonNull, (toTime["end"] as JsonObject)["date"])
        assertEquals(JsonPrimitive("Europe/Brussels"), (toTime["start"] as JsonObject)["timeZone"])
        // Fields without times go as they are.
        val title = jsonOf("summary" to "Nieuw")
        assertSame(title, GoogleCalendarClient.patchTimes(title))
    }
}
