package to.wim.planner.data.model

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Twins of the web app's lib/routineEvents.test.js. */
class RoutineEventsTest {
    private val zone: ZoneId = ZoneId.of("Europe/Brussels")
    private fun r(x: Routine.() -> Routine = { this }) = Routines.normalize(Routine(id = "aaaa-bbbb", name = "Pil", times = listOf("08:00")).x())
    private val cats = mapOf(
        "Medicatie" to RoutineCat(cal = "med@x", free = true, color = "#ff0000", minutes = 5),
        "" to RoutineCat(cal = "def@x", free = false, minutes = 20),
    )
    private fun ms(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private fun ev(routineId: String? = "aaaabbbb", routineAt: String? = null, series: String? = null) = CalEvent(
        calendarId = "med@x", id = "e1", title = "Pil", start = ms(14, 9), end = ms(14, 9, 30),
        routineId = routineId, routineAt = routineAt, recurringEventId = series,
    )

    @Test fun `a routine is planned in its category calendar, else the default, its own length first`() {
        assertEquals(RoutinePlace("med@x", true, "#ff0000", 5), RoutineEvents.place(r { copy(category = "Medicatie") }, cats))
        assertEquals(30, RoutineEvents.place(r { copy(category = "Medicatie", minutes = 30) }, cats).minutes)
        val planten = cats + ("Planten" to RoutineCat(color = "#00ff00"))
        assertEquals(RoutinePlace("def@x", false, "#00ff00", 20), RoutineEvents.place(r { copy(category = "Planten") }, planten))
        assertEquals(RoutinePlace(null, false, null, RoutineEvents.DEFAULT_MIN), RoutineEvents.place(r(), emptyMap()))
        assertEquals(setOf("def@x", "med@x"), RoutineEvents.calendars(cats))
    }

    @Test fun `categories are read and written as stored`() {
        val back = RoutineEvents.decodeCats(RoutineEvents.encodeCats(cats))
        assertEquals(cats, back)
        val bad = RoutineEvents.decodeCats(jsonOf("X" to mapOf("cal" to "", "color" to "red", "minutes" to 0)))
        assertEquals(RoutineCat(), bad["X"])
    }

    @Test fun `events are planned moments, a page done at that moment gets the event`() {
        val logs = RoutineEvents.eventLogs(listOf(ev()), zone)
        assertEquals(1, logs.size)
        val l = logs[0]
        assertEquals("ev:med@x|e1", l.id)
        assertEquals(listOf("aaaabbbb", "2026-12-14", "09:00", "planned"), listOf(l.routine, l.day, l.time, l.state))
        assertEquals(RoutineEvent("med@x", "e1", 30, false, false, null), l.event)
        assertTrue(RoutineEvents.eventLogs(listOf(ev(routineId = null)), zone).isEmpty())
        val done = RoutineLog("p1", "aaaabbbb", "2026-12-14", "09:00", "done", 1)
        val merged = RoutineEvents.withEventLogs(listOf(done), logs)
        assertEquals(1, merged.size)
        assertEquals("e1", merged[0].event?.id)
        assertEquals("done", merged[0].state)
    }

    @Test fun `the calendar shows event moments, ticked off too`() {
        val now = LocalDateTime.of(2026, 12, 14, 8, 0)
        val pil = r { copy(times = emptyList()) }
        val logs = RoutineEvents.withEventLogs(emptyList(), RoutineEvents.eventLogs(listOf(ev()), zone))
        assertEquals(listOf("09:00" to "planned"), Routines.calendarMoments(listOf(pil), logs, now.toLocalDate(), now).map { it.time to it.state })
        val done = RoutineEvents.withEventLogs(listOf(RoutineLog("p1", "aaaabbbb", "2026-12-14", "09:00", "done", 1)), RoutineEvents.eventLogs(listOf(ev()), zone))
        assertEquals(listOf("done"), Routines.calendarMoments(listOf(pil), done, now.toLocalDate(), now).map { it.state })
    }

    @Test fun `Altijd inplannen in Google - the series are the moments, not the computed ones`() {
        val now = LocalDateTime.of(2026, 12, 14, 7, 0)
        val pil = r { copy(always = true, category = "Medicatie") }
        val series = RoutineEvents.seriesRoutines(listOf(pil), cats)
        assertTrue("aaaabbbb" in series)
        val logs = RoutineEvents.withEventLogs(emptyList(), RoutineEvents.eventLogs(listOf(ev(routineAt = "08:00", series = "s1")), zone))
        assertEquals(listOf("09:00"), Routines.calendarMoments(listOf(pil), logs, now.toLocalDate(), now, series).map { it.time })
        assertEquals(listOf("08:00"), Routines.calendarMoments(listOf(pil), emptyList(), now.toLocalDate(), now).map { it.time })
    }

    @Test fun `series - one repeating event per time, with the rule of the routine`() {
        assertEquals("RRULE:FREQ=DAILY", RoutineEvents.seriesRule(r()))
        assertEquals("RRULE:FREQ=WEEKLY;BYDAY=MO,WE", RoutineEvents.seriesRule(r { copy(repeat = "days", days = listOf(1, 3)) }))
        assertEquals("RRULE:FREQ=DAILY;INTERVAL=3", RoutineEvents.seriesRule(r { copy(repeat = "every", every = 3) }))
        assertNull(RoutineEvents.seriesRule(r { copy(repeat = "count") }))
        val today = LocalDate.of(2026, 12, 14)
        assertEquals(LocalDate.of(2026, 12, 16), RoutineEvents.seriesStartDay(r { copy(repeat = "every", every = 3, from = "2026-12-13") }, today))
        val list = RoutineEvents.seriesEvents(r { copy(always = true, category = "Medicatie", times = listOf("08:00", "23:58")) }, cats, today, zone)
        assertEquals(listOf("rtaaaabbbb0800", "rtaaaabbbb2358"), list.map { it.id })
        val start = list[0].body["start"]!!.jsonObject
        assertEquals("2026-12-14T08:00:00", start["dateTime"]!!.jsonPrimitive.content)
        assertEquals("Europe/Brussels", start["timeZone"]!!.jsonPrimitive.content)
        assertEquals("2026-12-15T00:03:00", list[1].body["end"]!!.jsonObject["dateTime"]!!.jsonPrimitive.content)
        assertEquals("transparent", list[0].body["transparency"]!!.jsonPrimitive.content)
        val priv = list[0].body["extendedProperties"]!!.jsonObject["private"]!!.jsonObject
        assertEquals("aaaabbbb", priv["plannerRoutine"]!!.jsonPrimitive.content)
        assertEquals("08:00", priv["plannerRoutineAt"]!!.jsonPrimitive.content)
        assertTrue(list[0].body["reminders"]!!.jsonObject["overrides"]!!.jsonArray.isEmpty())
        assertEquals("rtaaaabbbb2000", RoutineEvents.seriesId(r(), "20:00"))
        assertTrue(RoutineEvents.seriesEvents(r { copy(always = true) }, emptyMap(), today, zone).isEmpty())
        assertTrue(RoutineEvents.seriesEvents(r { copy(always = true, paused = true, category = "Medicatie") }, cats, today, zone).isEmpty())
    }

    @Test fun `series changes - new time replaces, pause or delete removes, calendar change moves`() {
        val today = LocalDate.of(2026, 12, 14)
        val a = r { copy(always = true, category = "Medicatie") }
        val b = a.copy(times = listOf("09:00"))
        val ch = RoutineEvents.seriesChanges(a, b, cats, today, zone)
        assertEquals(listOf("rtaaaabbbb0900"), ch.write.map { it.id })
        assertEquals(listOf("med@x" to "rtaaaabbbb0800"), ch.remove)
        assertEquals(SeriesChanges(emptyList(), listOf("med@x" to "rtaaaabbbb0800")), RoutineEvents.seriesChanges(a, a.copy(paused = true), cats, today, zone))
        assertEquals(listOf("med@x" to "rtaaaabbbb0800"), RoutineEvents.seriesChanges(a, null, cats, today, zone).remove)
        val moved = cats + ("Medicatie" to cats.getValue("Medicatie").copy(cal = "new@x"))
        val mv = RoutineEvents.seriesChanges(a, a, moved, today, zone, cats)
        assertEquals(listOf("med@x" to "rtaaaabbbb0800"), mv.remove)
        assertEquals(listOf("new@x"), mv.write.map { it.cal })
    }

    @Test fun `a single planned moment - its length, busy or free, the whole day`() {
        val place = RoutineEvents.place(r { copy(category = "Medicatie") }, cats)
        val day = LocalDate.of(2026, 12, 14)
        val b = RoutineEvents.momentEvent(r(), place, day, "10:00", zone = zone)
        fun t(o: JsonObject, k: String) = java.time.OffsetDateTime.parse(o[k]!!.jsonObject["dateTime"]!!.jsonPrimitive.content)
        assertEquals(5L, java.time.Duration.between(t(b, "start"), t(b, "end")).toMinutes())
        assertEquals("transparent", b["transparency"]!!.jsonPrimitive.content)
        assertEquals("opaque", RoutineEvents.momentEvent(r(), place, day, "10:00", 45, false, zone)["transparency"]!!.jsonPrimitive.content)
        val whole = RoutineEvents.momentEvent(r(), place, day, null, zone = zone)
        assertEquals("2026-12-14", whole["start"]!!.jsonObject["date"]!!.jsonPrimitive.content)
        assertEquals("2026-12-15", whole["end"]!!.jsonObject["date"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a routine of a project is planned in the project time calendar, in the project colour`() {
        val cats = mapOf("Medicatie" to RoutineCat(cal = "med@x", free = true, color = "#ff0000", minutes = 5), "" to RoutineCat(cal = "def@x", minutes = 20))
        val projects = listOf(
            Project("p1", "Gezondheid", "#00aa00", slotCal = "health@x", routineCats = listOf("Medicatie")),
            Project("p2", "Thuis", "#0000aa", routineCats = listOf("Medicatie", "Planten")),
        )
        assertEquals("p1", RoutineEvents.routineProject(r { copy(category = "Medicatie") }, projects)?.id)
        // The category's own colour wins over the project's (Wim, 2026-12-16); without one, the project's.
        assertEquals(RoutinePlace("health@x", false, "#ff0000", 5), RoutineEvents.place(r { copy(category = "Medicatie") }, cats, projects))
        assertEquals("#00aa00", RoutineEvents.place(r { copy(category = "Medicatie") }, cats - "Medicatie", projects).color)
        // A project without a Projecttijd calendar keeps the category's calendar, but gives its colour.
        assertEquals(RoutinePlace("def@x", false, "#0000aa", 20), RoutineEvents.place(r { copy(category = "Planten") }, cats, projects))
        assertNull(RoutineEvents.routineProject(r { copy(category = "Huishouden") }, projects))
        assertEquals(mapOf("Medicatie" to "p1", "Planten" to "p2"), RoutineEvents.categoryProjects(projects).mapValues { it.value.id })
        assertEquals(setOf("med@x", "def@x", "health@x"), RoutineEvents.calendars(cats, projects))
    }

    @Test
    fun `a category moves to one project and out of the others`() {
        val projects = listOf(Project("p1", "A", "#000000", routineCats = listOf("Medicatie")), Project("p2", "B", "#000000"))
        val moved = RoutineEvents.withCategoryProject(projects, "Medicatie", "p2")
        assertEquals(listOf(emptyList(), listOf("Medicatie")), moved.map { it.routineCats })
        assertEquals(listOf(emptyList<String>(), emptyList()), RoutineEvents.withCategoryProject(moved, "Medicatie", null).map { it.routineCats })
    }

    /** The same case as Windows: lib/routineEvents.test.js. */
    @Test fun `the past of a series ends after its last block, changed days are events of their own`() {
        fun at(d: String, t: String = "08:00") = jsonOf("dateTime" to "2026-12-${d}T$t:00Z", "timeZone" to "UTC")
        val series = jsonOf(
            "id" to "rtaaaabbbb0800", "summary" to "Pil", "start" to at("01"), "end" to at("01", "08:15"), "recurrence" to listOf("RRULE:FREQ=DAILY"),
            "transparency" to "opaque", "extendedProperties" to mapOf("private" to mapOf("plannerRoutine" to "aaaabbbb", "plannerRoutineAt" to "08:00")),
        )
        fun day(d: String, start: JsonObject = at(d), end: JsonObject = at(d, "08:15"), extra: JsonObject = jsonOf()) =
            JsonObject(series - "recurrence" + ("originalStartTime" to at(d)) + ("start" to start) + ("end" to end) + extra)
        val cut = java.time.Instant.parse("2026-12-05T00:00:00Z").toEpochMilli()
        // The 4th went to a day still to come, the 6th was done early.
        val items = listOf(day("01"), day("02", extra = jsonOf("description" to "Later")), day("03"), day("04", at("09"), at("09", "08:15")), day("06", at("04", "20:00"), at("04", "20:15")))
        val out = RoutineEvents.pastCopies(SeriesHistory(series, items), cut)
        assertEquals(
            listOf(
                Triple("rtaaaabbbb0800p202612010800", "2026-12-01T08:00:00Z", null),
                Triple("rtaaaabbbb0800p202612010800d202612020800", "2026-12-02T08:00:00Z", "Later"),
                Triple("rtaaaabbbb0800p202612010800d202612060800", "2026-12-04T20:00:00Z", null),
            ),
            out.map { Triple(it.s("id"), it.o("start").s("dateTime"), it.s("description")) },
        )
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20261203T080000Z", "EXDATE:20261202T080000Z").map { JsonPrimitive(it) }, out[0].a("recurrence"))
        assertEquals(emptyList<JsonObject>(), RoutineEvents.pastCopies(SeriesHistory(series, listOf(day("06"))), cut))
        // The routine goes on: the 4th that was moved ahead is still to come and stays; nothing else of later does.
        val ahead = SeriesHistory(series, listOf(day("04", at("09"), at("09", "08:15")), day("06")))
        assertEquals(emptyList<JsonObject>(), RoutineEvents.pastCopies(ahead, cut))
        assertEquals(listOf("2026-12-09T08:00:00Z"), RoutineEvents.pastCopies(ahead, cut, moved = true).map { it.o("start").s("dateTime") })
    }

    /** The same case as Windows: lib/routineEvents.test.js. */
    @Test fun `a series starts at its first moment still to come, what has begun today is the past`() {
        fun at(change: Routine.() -> Routine) = RoutineEvents.seriesEvents(
            r { copy(always = true, category = "Medicatie", times = listOf("08:00", "15:00", "20:00")).change() }, cats, LocalDate.parse("2026-12-22"), zone, clock = java.time.LocalTime.parse("15:00"),
        ).map { it.body.o("start").s("dateTime")!!.take(16) }
        assertEquals(listOf("2026-12-23T08:00", "2026-12-22T15:00", "2026-12-22T20:00"), at { this })
        assertEquals(listOf("2026-12-29T08:00", "2026-12-22T15:00", "2026-12-22T20:00"), at { copy(repeat = "days", days = listOf(2)) })
    }
}
