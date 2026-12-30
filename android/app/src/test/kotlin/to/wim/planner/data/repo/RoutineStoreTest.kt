package to.wim.planner.data.repo

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.model.RoutineNames
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.HcLink
import to.wim.planner.data.model.HcUnit
import to.wim.planner.data.model.HealthLinks
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.SeriesHistory
import to.wim.planner.data.model.Supply
import to.wim.planner.data.model.a
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import to.wim.planner.data.model.RoutineCat
import to.wim.planner.data.model.RoutineEvents
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.model.RoutinesConf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Planning routines in the calendar: Google events in the category's calendar (Windows: store/routinesSlice.js). */
class RoutineStoreTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val nowAt = LocalDateTime.of(2026, 12, 14, 9, 0)

    /** Google Calendar in memory: events by calendar and id, the way the app reads them. */
    private class FakeCalendar(val zone: ZoneId) : RoutineCalendar {
        val events = linkedMapOf<String, JsonObject>()
        /** When each deleted event was deleted. */
        val deleted = mutableMapOf<String, String>()
        var now = "2026-12-14T08:00:00Z"
        var reloads = 0
        private var next = 0
        private fun parse(cal: String, o: JsonObject) = GoogleCalendarClient.parseEvent(cal, o, zone)
        override suspend fun insert(cal: String, body: JsonObject, series: Boolean, keep: Boolean, edited: String): CalEvent? {
            val id = (body["id"] as? JsonPrimitive)?.content ?: "e${++next}"
            if (keep) events["$cal|$id"]?.let { return parse(cal, it) }
            if (keep && deleted["$cal|$id"]?.let { RoutineEvents.staysDeleted(it, edited) } == true) return null
            val o = JsonObject(body + ("id" to JsonPrimitive(id)) + ("status" to JsonPrimitive("confirmed")))
            events["$cal|$id"] = o
            return parse(cal, o)
        }
        override suspend fun patch(cal: String, id: String, body: JsonObject): CalEvent? {
            val o = JsonObject((events["$cal|$id"] ?: JsonObject(mapOf("id" to JsonPrimitive(id)))) + body)
            events["$cal|$id"] = o
            return parse(cal, o)
        }
        override suspend fun delete(cal: String, id: String) {
            if (events.remove("$cal|$id") != null) deleted["$cal|$id"] = now
        }
        /** The occurrences of each series, for its past; null when Google refuses to say. */
        var days: Map<String, List<JsonObject>>? = emptyMap()
        override suspend fun history(cal: String, id: String, until: Long, strict: Boolean): SeriesHistory? {
            val series = events["$cal|$id"] ?: return null
            val items = (days ?: throw IllegalStateException("refused"))[id] ?: return null
            return SeriesHistory(series, items)
        }
        override suspend fun reload() { reloads++ }

        var online = true
        /** When each event was last changed; long ago when not set. */
        val changed = mutableMapOf<String, Long>()
        override fun emails() = setOf("me@x.be")
        override suspend fun pull() = online
        override suspend fun changedAt(cal: String, id: String): Long? = if ("$cal|$id" in events) changed["$cal|$id"] ?: 0 else null

        /** Tomorrow's occurrence of each series, as the app loads it. */
        fun loaded(by: String = "me@x.be") = events.mapNotNull { (k, o) ->
            if (o.a("recurrence").isEmpty()) return@mapNotNull null
            val (cal, id) = k.split('|')
            parse(cal, JsonObject(o + mapOf("id" to JsonPrimitive("${id}_1"), "recurringEventId" to JsonPrimitive(id), "creator" to jsonOf("email" to by))))
        }
    }

    private fun store(backend: RoutineBackend = MemoryRoutines(), calendar: RoutineCalendar? = FakeCalendar(zone), cats: Map<String, RoutineCat> = mapOf("" to RoutineCat(cal = "def@x", minutes = 20)), waits: (String) -> Boolean = { it.startsWith("local-") }): RoutineStore {
        var settings = PlannerSettings(routines = RoutinesConf("0", "db", "log", cats = cats))
        return RoutineStore(
            backend,
            { settings },
            { f -> settings = f(settings) },
            { true },
            { zone },
            { nowAt.atZone(zone).toInstant().toEpochMilli() },
            calendar,
            waits,
        )
    }

    private suspend fun withRoutine(s: RoutineStore, r: Routine): Routine {
        s.load()
        return s.save(r)
    }

    /** Notion without a connection: reads fail, writes are answered by the offline queue (a `local-` id). */
    private class OfflineRoutines(val inner: MemoryRoutines) : RoutineBackend by inner {
        var writes = 0
        override suspend fun query(acct: String, db: String, filter: kotlinx.serialization.json.JsonElement?, sorts: kotlinx.serialization.json.JsonElement?): List<JsonObject> = throw to.wim.planner.data.api.ApiException(null, 0, "offline")
        override suspend fun props(acct: String, db: String): List<Pair<String, String>> = throw to.wim.planner.data.api.ApiException(null, 0, "offline")
        override suspend fun create(acct: String, db: String, props: JsonObject): JsonObject {
            writes++
            return JsonObject(mapOf("id" to JsonPrimitive("local-${writes}")))
        }
    }

    @Test fun `opens offline with the routines loaded last and ticks off without a read`() = runBlocking {
        val notion = MemoryRoutines()
        val first = store(notion)
        val r = withRoutine(first, Routine(name = "Pillen", times = listOf("08:00", "20:00")))
        first.tick(r, time = "20:00", pick = true)
        val text = first.snapshot()!!
        val offline = OfflineRoutines(notion)
        val next = store(offline)
        next.restore(text)
        assertEquals(listOf("Pillen"), next.state.value.list.map { it.name })
        assertEquals(listOf("20:00" to "done"), next.state.value.logs.map { it.time to it.state })
        assertTrue(next.state.value.loaded)
        assertTrue(next.state.value.cached)
        // A load without a connection keeps what is shown.
        next.load()
        assertEquals(listOf("Pillen"), next.state.value.list.map { it.name })
        assertTrue(next.state.value.error!!.offline)
        // The column names came with the copy: the tick-off needs no read of Notion.
        next.tick(next.state.value.list.single(), time = "08:00", pick = true)
        assertEquals(1, offline.writes)
        assertEquals(setOf("08:00" to "done", "20:00" to "done"), next.state.value.logs.map { it.time to it.state }.toSet())
        // The waiting tick-off stays when Notion answers again before it is sent.
        val back = store(notion)
        back.restore(next.snapshot())
        back.load()
        assertTrue(back.state.value.logs.any { it.id == "local-1" })
        assertEquals(false, back.state.value.cached)
    }

    @Test fun `a tick made offline is counted once after it was sent, and the next change goes to its page`() = runBlocking {
        val notion = MemoryRoutines()
        val first = store(notion)
        val r = withRoutine(first, Routine(name = "Pillen", times = listOf("08:00")))
        val waiting = mutableSetOf("local-1")
        val phone = store(OfflineRoutines(notion), waits = { it in waiting })
        phone.restore(first.snapshot()!!)
        phone.tick(r, time = "08:00", pick = true)
        val copy = phone.snapshot()
        assertEquals(listOf("local-1"), phone.state.value.logs.map { it.id })
        // Sent: the page has its real id from now on.
        phone.remap("local-1", "page-1")
        assertEquals(listOf("page-1" to r.key), phone.state.value.logs.map { it.id to it.routine })
        // Sent while the routines weren't told (the app was stopped): a load leaves the temporary one out.
        waiting.clear()
        val back = store(notion, waits = { it in waiting })
        back.restore(copy)
        back.load()
        assertEquals(emptyList<String>(), back.state.value.logs.map { it.id })
    }

    @Test fun `a queued change is held under the id Notion's answers use`() {
        val id = "0123456789abcdef0123456789abcdef"
        val dashed = "01234567-89ab-cdef-0123-456789abcdef"
        assertEquals(setOf(dashed), Routines.heldPages(listOf(id to "update"), setOf(dashed)))
        assertEquals(emptySet<String>(), Routines.heldPages(listOf(id to "update"), emptySet()))
        assertTrue(dashed in Routines.heldPages(listOf(id to "delete"), emptySet()))
        assertEquals(setOf("local-1"), Routines.heldPages(listOf("local-1" to "create"), setOf("local-1")))
    }

    @Test fun `a routine made offline keeps its ticks when it gets its real id`() = runBlocking {
        val notion = MemoryRoutines()
        val s = store(OfflineRoutines(notion))
        val first = store(notion).also { it.load() }
        s.restore(first.snapshot())
        val r = s.save(Routine(name = "Lopen", times = listOf("08:00")))
        s.tick(r, time = "08:00", pick = true)
        s.remap(r.id!!, "aa-bb")
        assertEquals(listOf("aa-bb"), s.state.value.list.map { it.id })
        assertEquals(listOf("aabb"), s.state.value.logs.map { it.routine })
    }

    @Test fun `the offline copy never writes an Altijd inplannen series`() = runBlocking {
        val notion = MemoryRoutines()
        val first = store(notion)
        withRoutine(first, Routine(name = "Pillen", times = listOf("08:00"), always = true))
        val text = first.snapshot()!!
        // Another phone starts from its offline copy, with nothing of the series in its calendar yet.
        val cal = FakeCalendar(zone)
        val next = store(notion, cal)
        next.restore(text)
        assertTrue(next.state.value.cached)
        next.ensureSeries()
        assertTrue(cal.events.isEmpty())
        // Loaded from Notion, the series that is still on is written.
        next.load()
        next.ensureSeries()
        assertTrue(cal.events.isNotEmpty())
    }

    @Test fun `a series Google still has is left as it is when only its events are not loaded`() = runBlocking {
        val notion = MemoryRoutines()
        val cal = FakeCalendar(zone)
        val first = store(notion, cal)
        val r = withRoutine(first, Routine(name = "Pillen", times = listOf("08:00"), always = true))
        val key = cal.events.keys.single()
        // Changed in Google since: written again, it would start today and lose this.
        cal.events[key] = JsonObject(cal.events.getValue(key) + ("summary" to JsonPrimitive("Pillen, eigen tekst")))
        val before = cal.events.toMap()
        val next = store(notion, cal)
        next.load()
        next.ensureSeries()
        assertEquals(before, cal.events.toMap())
        // A change made here is still written.
        next.save(r.copy(times = listOf("09:00")))
        assertTrue(before != cal.events.toMap())
    }

    @Test fun `a routine's change is written on what another device made of it`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val opened = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00"), always = true, supply = Supply(stock = 30.0, unit = "st")))
        // Ticked off meanwhile, and the series was changed in Google Calendar.
        s.save(opened.copy(supply = opened.supply!!.copy(stock = 28.0)), opened)
        val key = cal.events.keys.single()
        cal.events[key] = JsonObject(cal.events.getValue(key) + ("summary" to JsonPrimitive("Eigen tekst")))
        val before = cal.events.toMap()
        val saved = s.save(opened.copy(remind = !opened.remind), opened)
        assertEquals(28.0, saved.supply!!.stock, 0.0)
        assertEquals(!opened.remind, saved.remind)
        assertEquals(before, cal.events.toMap())
        s.save(opened.copy(times = listOf("09:00")), opened)
        assertTrue(before != cal.events.toMap())
    }

    @Test fun `the offline copy of other databases is not shown`() = runBlocking {
        val first = store()
        withRoutine(first, Routine(name = "Pillen", times = listOf("08:00")))
        val text = first.snapshot()!!.replace("\"db|log\"", "\"other|log\"")
        val next = store()
        next.restore(text)
        assertTrue(next.state.value.list.isEmpty())
        assertEquals(false, next.state.value.loaded)
        next.restore("not json")
        assertEquals(false, next.state.value.loaded)
        // Nothing loaded yet: nothing to save (the copy on disk stays).
        assertNull(store().snapshot())
    }

    private fun moments(s: RoutineStore, day: LocalDate) = Routines.calendarMoments(s.state.value.list, s.state.value.all, day, nowAt, s.state.value.series)

    @Test fun `plan makes an event in the category calendar and undo takes it away`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        val day = LocalDate.of(2026, 12, 15)
        val undo = s.plan(r, day, "07:00")!!
        assertEquals(listOf("07:00" to "planned"), moments(s, day).map { it.time to it.state })
        val ev = cal.events.values.single()
        val start = GoogleCalendarClient.parseEvent("def@x", ev, zone)!!
        assertEquals(20L, (start.end - start.start) / 60000)
        assertEquals(r.key, start.routineId)
        // Planning never writes a Notion page.
        assertTrue(s.state.value.logs.isEmpty())
        undo()
        assertTrue(moments(s, day).isEmpty())
        assertTrue(cal.events.isEmpty())
    }

    @Test fun `without a calendar nothing is planned`() = runBlocking {
        val s = store(calendar = FakeCalendar(zone), cats = emptyMap())
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        assertNull(s.plan(r, LocalDate.of(2026, 12, 15), "07:00"))
    }

    @Test fun `move, tick and unplan a planned moment`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        val day = LocalDate.of(2026, 12, 15)
        s.plan(r, day, "07:00")
        val m = moments(s, day).single()
        assertNull(s.move(m, day, "07:00"))
        s.move(m, day.plusDays(1), null)
        assertTrue(moments(s, day).isEmpty())
        val moved = moments(s, day.plusDays(1)).single()
        assertNull(moved.time)
        assertEquals(1, cal.events.size)
        val undo = s.unplan(moved)!!
        assertTrue(moments(s, day.plusDays(1)).isEmpty())
        assertTrue(cal.events.isEmpty())
        undo()
        val back = moments(s, day.plusDays(1)).single()
        s.tickMoment(back, "done")
        assertEquals("done", s.state.value.logs.single().state)
    }

    @Test fun `Altijd inplannen writes one series per time and pausing removes it`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val pills = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
        assertEquals(setOf("def@x|rt${pills.key}0800", "def@x|rt${pills.key}2000"), cal.events.keys)
        s.save(pills.copy(paused = true))
        assertTrue(cal.events.isEmpty())
    }

    /** The routine's 08:00 series as it has run since 1 December: one day done later, one deleted. */
    private suspend fun withPast(cal: FakeCalendar, s: RoutineStore): Routine {
        val r = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
        val id = "rt${r.key}0800"
        fun at(day: String, time: String = "08:00") = jsonOf("dateTime" to "2026-12-${day}T$time:00Z", "timeZone" to "UTC")
        val series = JsonObject(cal.events.getValue("def@x|$id") + ("start" to at("01")) + ("end" to at("01", "08:15")))
        cal.events["def@x|$id"] = series
        fun day(day: String, time: String = "08:00", end: String = "08:15") =
            JsonObject(series - "recurrence" + ("originalStartTime" to at(day)) + ("start" to at(day, time)) + ("end" to at(day, end)))
        val gone = JsonObject(mapOf("status" to JsonPrimitive("cancelled"), "originalStartTime" to at("03")))
        cal.days = mapOf(id to listOf(day("01"), day("02", "11:00", "11:15"), gone, day("04")))
        return r
    }

    private fun past(cal: FakeCalendar) = cal.events.values.filter { it.o("start").s("dateTime")!! < "2026-12-14" }

    /** Issue 441: changing the routine started its series again today, so its past blocks went. */
    @Test fun `a changed Altijd inplannen routine keeps its past in the calendar`() = runBlocking {
        val changes = listOf<(Routine) -> Routine>({ it.copy(name = "Vitamine") }, { it.copy(times = listOf("09:00", "20:00")) }, { it.copy(paused = true) }, { it.copy(always = false) })
        for (change in changes) {
            val cal = FakeCalendar(zone)
            val s = store(calendar = cal)
            val r = withPast(cal, s)
            s.save(change(r), r)
            val kept = past(cal)
            assertEquals(listOf("2026-12-01T08:00:00Z", "2026-12-02T11:00:00Z"), kept.map { it.o("start").s("dateTime") })
            assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20261204T080000Z", "EXDATE:20261202T080000Z,20261203T080000Z"), kept[0].a("recurrence").map { (it as JsonPrimitive).content })
            assertTrue(kept.all { it.o("extendedProperties").o("private")!!.keys == setOf(RoutineEvents.ROUTINE_PROP) })
        }
    }

    @Test fun `the past of a routine that cannot be read leaves its series alone, deleting the routine takes it along`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withPast(cal, s)
        val days = cal.days
        val before = cal.events.toMap()
        cal.days = null
        runCatching { s.save(r.copy(paused = true), r) }
        assertEquals(before, cal.events.toMap())
        cal.days = days
        s.delete(r)
        assertEquals(emptyList<JsonObject>(), past(cal))
    }

    @Test fun `deleting a routine takes the moments planned later along, not the past ones`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withRoutine(s, Routine(name = "Wandelen", times = emptyList()))
        val today = nowAt.toLocalDate()
        s.plan(r, today.minusDays(1), "10:00")
        s.plan(r, today, "10:00")
        s.plan(r, today.plusDays(9), "10:00")
        s.delete(r)
        assertEquals(1, cal.events.size)
        assertEquals(listOf(today.minusDays(1).toString()), s.state.value.events.map { it.day })
    }

    @Test fun `status back to open removes the page, the event stays`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withRoutine(s, Routine(name = "Wandelen", times = emptyList()))
        val today = nowAt.toLocalDate()
        s.plan(r, today, "10:00")
        s.setState(r, moments(s, today).single(), "done")
        assertEquals("done", moments(s, today).single().state)
        s.setState(r, moments(s, today).single(), "open")
        assertEquals("planned", moments(s, today).single().state)
        assertEquals(1, cal.events.size)
    }

    /** Wim, 2026-12-27: an entry of the history can be deleted, except one Health Connect made. */
    @Test fun `a history entry is deleted and undo brings the same page back`() = runBlocking {
        val s = store()
        val r = withRoutine(s, Routine(name = "Pil", times = listOf("08:00"), supply = Supply(stock = 5.0, per = 1.0)))
        fun stock() = s.state.value.list.single().supply!!.stock
        s.tick(r)
        val log = s.state.value.logs.single()
        assertEquals(4.0, stock(), 0.0)
        val undo = s.deleteEntry(r, log)!!
        assertEquals(emptyList<RoutineLog>(), s.state.value.logs)
        assertEquals(5.0, stock(), 0.0)
        undo()
        assertEquals(listOf(log), s.state.value.logs)
        assertEquals(4.0, stock(), 0.0)
        s.load()
        assertEquals(log.id, s.state.value.logs.single().id)
    }

    @Test fun `undo of back to open brings the same page back, with when it was ticked off (audit 2026-12-29, round 7)`() = runBlocking {
        val s = store()
        val r = withRoutine(s, Routine(name = "Pil", times = listOf("08:00")))
        s.tick(r)
        val log = s.state.value.logs.single()
        val undo = s.setState(r, CalMoment("x", log.day, r, log.time, "done", log), "open")!!
        assertEquals(emptyList<RoutineLog>(), s.state.value.logs)
        undo()
        assertEquals(listOf(log), s.state.value.logs)
    }

    /** Found by the audit of 2026-12-22 (round 12): "Done" on a reminder of 23:00, tapped after midnight, wrote nothing. */
    @Test fun `a reminder is ticked off on its own day, also after midnight`() = runBlocking {
        var at = LocalDateTime.of(2026, 12, 14, 22, 0)
        var settings = PlannerSettings(routines = RoutinesConf("0", "db", "log", cats = mapOf("" to RoutineCat())))
        val s = RoutineStore(MemoryRoutines(), { settings }, { f -> settings = f(settings) }, { true }, { zone }, { at.atZone(zone).toInstant().toEpochMilli() }, null, { false })
        s.load()
        val pills = s.save(Routine(name = "Pillen", times = listOf("23:00"), remind = true, supply = Supply(stock = 10.0, per = 1.0)))
        val water = s.save(Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        val day = at.toLocalDate()
        at = LocalDateTime.of(2026, 12, 15, 0, 10)
        assertTrue(s.tickReminder(pills, day, "23:00", "done"))
        assertTrue(s.tickReminder(water, day, null, "done"))
        assertEquals(setOf("$day 23:00 done", "$day null done"), s.state.value.logs.map { "${it.day} ${it.time} ${it.state}" }.toSet())
        // Already done: nothing to write. A time the routine no longer has: said, so the reminder comes back.
        assertTrue(s.tickReminder(pills, day, "23:00", "done"))
        assertEquals(false, s.tickReminder(pills, day, "21:00", "done"))
        assertEquals(2, s.state.value.logs.size)
        assertEquals(9.0, s.state.value.list.first { it.id == pills.id }.supply!!.stock, 0.0)
    }

    @Test fun `ticking an Altijd moment writes its page and a per-day count adds one`() = runBlocking {
        val s = store(calendar = null, cats = emptyMap())
        val pills = withRoutine(s, Routine(name = "Pillen", times = listOf("20:00"), always = true))
        val today = nowAt.toLocalDate()
        val m = moments(s, today).single()
        s.tickMoment(m, "done")
        assertEquals(listOf("20:00" to "done"), moments(s, today).map { it.time to it.state })
        val water = s.save(Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        val wm = Routines.calendarMoments(listOf(water), emptyList(), today, nowAt)
        assertTrue(wm.isEmpty())
        s.tick(water)
        val waterLogs = s.state.value.logs.filter { it.routine == water.key }
        assertEquals(listOf(1), waterLogs.map { it.count })
        assertEquals(listOf("done"), waterLogs.map { it.state })
        assertEquals(pills.id, s.state.value.list.first().id)
    }

    @Test fun `a planned moment of a per-day count counts for its own day`() = runBlocking {
        val s = store(calendar = null, cats = emptyMap())
        val water = withRoutine(s, Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        val yesterday = nowAt.toLocalDate().minusDays(1)
        val undo = s.tickMoment(CalMoment("m", yesterday.toString(), water, "20:00", "planned", null), "done")
        assertEquals(listOf(yesterday.toString() to 1), s.state.value.logs.map { it.day to it.count })
        undo!!()
        assertEquals(emptyList<String>(), s.state.value.logs.map { it.day })
    }

    @Test fun `a count whose page was taken back on another device starts a new page`() = runBlocking {
        val notion = MemoryRoutines()
        val archived = object : RoutineBackend by notion {
            override suspend fun page(acct: String, id: String): JsonObject? = notion.pages[id]?.second?.let { JsonObject(it + ("archived" to JsonPrimitive(true))) }
        }
        val s = store(archived, calendar = null, cats = emptyMap())
        val water = withRoutine(s, Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.tick(water)
        val first = s.state.value.logs.single().id
        s.tick(water)
        assertEquals(listOf(1), s.state.value.logs.map { it.count })
        assertTrue(s.state.value.logs.none { it.id == first })
    }

    private fun run(day: LocalDate, key: String, min: Int) = HcUnit(key, day, "exercise", "running", min)

    @Test fun `Health Connect adds one per training to a count routine, with the ids and undo`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week", hc = HcLink("exercise", min = 20)))
        // The link adds the optional column to both databases first.
        assertEquals(listOf(Routines.Props.HC), backend.added["db"])
        val today = nowAt.toLocalDate()
        val ticks = s.autoTick(r, listOf(run(today, "a", 32), run(today, "b", 40))) { "Hardlopen, ${it.minutes} min" }
        assertEquals(1, ticks.size)
        assertEquals("Hardlopen, 40 min", ticks.single().label)
        val log = s.state.value.logs.single()
        assertEquals(2, log.count)
        assertEquals(listOf("a", "b"), log.hc)
        assertEquals(listOf(Routines.LogProps.HC), backend.added["log"])
        ticks.single().undo()
        assertTrue(s.state.value.logs.isEmpty())
    }

    @Test fun `Health Connect ticks the first open moment of a fixed routine, and nothing when all are done`() = runBlocking {
        val s = store()
        val r = withRoutine(s, Routine(name = "Wandelen", times = listOf("07:00", "18:00"), hc = HcLink("exercise", min = 0)))
        val today = nowAt.toLocalDate()
        s.autoTick(r, listOf(run(today, "a", 30))) { "Wandelen" }
        assertEquals(listOf("07:00" to "done"), s.state.value.logs.map { it.time to it.state })
        s.autoTick(r, listOf(run(today, "b", 30), run(today, "c", 30))) { "Wandelen" }
        assertEquals(setOf("07:00", "18:00"), s.state.value.logs.map { it.time }.toSet())
        assertEquals(setOf("a", "b"), s.state.value.logs.flatMap { it.hc }.toSet())
    }

    /** A calendar without a connection: reads fail, writes wait in the queue and are done at once here. */
    private class OfflineCalendar(val inner: FakeCalendar) : RoutineCalendar by inner {
        var offline = false
        val kept = mutableListOf<String>()

        override suspend fun insert(cal: String, body: JsonObject, series: Boolean, keep: Boolean, edited: String): CalEvent? {
            if (keep) kept += (body["id"] as JsonPrimitive).content
            if (keep && offline) throw java.io.IOException("offline")
            return inner.insert(cal, body, series, keep, edited)
        }
    }

    @Test fun `offline, each time of an always planned routine is written by itself`() = runBlocking {
        val calendar = OfflineCalendar(FakeCalendar(zone))
        val s = store(calendar = calendar)
        val r = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
        fun times() = calendar.inner.events.keys.map { it.takeLast(4) }.sorted()
        assertEquals(listOf("0800", "2000"), times())
        calendar.offline = true
        val changed = s.save(r.copy(times = listOf("08:00", "21:00")), r)
        assertEquals(listOf("0800", "2100"), times())
        // Paused and resumed: the times are written again without asking.
        val paused = s.save(changed.copy(paused = true), changed)
        assertEquals(emptyList<String>(), times())
        s.save(paused.copy(paused = false), paused)
        assertEquals(listOf("0800", "2100"), times())
    }

    @Test fun `a missing time of an always planned routine is looked for by itself`() = runBlocking {
        val calendar = OfflineCalendar(FakeCalendar(zone))
        val backend = MemoryRoutines()
        val s = store(backend, calendar)
        withRoutine(s, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
        val gone = calendar.inner.events.keys.single { it.endsWith("2000") }
        calendar.inner.events.remove(gone)
        s.load()
        calendar.offline = true
        s.ensureSeries()
        assertFalse(gone in calendar.inner.events)
        calendar.offline = false
        s.ensureSeries()
        assertTrue(gone in calendar.inner.events)
    }

    @Test fun `a count routine counts on from what another device counted`() = runBlocking {
        val inner = MemoryRoutines()
        val backend = object : RoutineBackend by inner {
            override suspend fun page(acct: String, id: String) = inner.query(acct, "log", null, null).firstOrNull { (it["id"] as? JsonPrimitive)?.content == id }
        }
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.tick(r)
        val log = s.state.value.logs.single()
        inner.update("0", log.id, Routines.logProps(r, log.copy(count = 4), "+01:00"))
        val undo = s.tick(r)!!
        assertEquals(5, s.state.value.logs.single().count)
        undo()
        assertEquals(4, s.state.value.logs.single().count)
    }

    /** Notion as two devices share it, with single pages to read and the time of each page's last change. */
    private class SharedNotion(val inner: MemoryRoutines = MemoryRoutines()) : RoutineBackend by inner {
        var now = "2026-12-14T07:00:00.000Z"
        var reading: (suspend () -> Unit)? = null
        private val edited = mutableMapOf<String, String>()
        private fun JsonObject.id() = (this["id"] as JsonPrimitive).content
        private fun stamped(p: JsonObject) = JsonObject(p + ("last_edited_time" to JsonPrimitive(edited[p.id()] ?: "2026-12-14T07:00:00.000Z")))

        override suspend fun query(acct: String, db: String, filter: kotlinx.serialization.json.JsonElement?, sorts: kotlinx.serialization.json.JsonElement?): List<JsonObject> {
            val out = inner.query(acct, db, filter, sorts).map(::stamped)
            if (db == "log") reading?.also { reading = null }?.invoke()
            return out
        }
        override suspend fun update(acct: String, id: String, props: JsonObject) {
            inner.update(acct, id, props)
            edited[id] = now
        }
        override suspend fun page(acct: String, id: String): JsonObject? {
            val p = inner.pages[id]?.second
            kotlinx.coroutines.yield()
            return p?.let(::stamped)
        }
    }

    @Test fun `a series another device took out is not brought back from an older routine`() = runBlocking {
        for (change in listOf<(Routine) -> Routine>({ it.copy(times = listOf("08:00", "21:00")) }, { it.copy(paused = true) }, { it.copy(always = false) })) {
            val notion = SharedNotion()
            val cal = FakeCalendar(zone)
            val pc = store(notion, cal)
            val r = withRoutine(pc, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
            val phone = store(notion, cal)
            phone.load()
            notion.now = "2026-12-14T08:00:00.000Z"
            pc.save(change(r), r)
            val left = cal.events.keys.toSet()
            // Google's push reloads the events only: the phone still has the routine as it was.
            phone.ensureSeries()
            assertEquals(left, cal.events.keys.toSet())
            phone.load()
            phone.ensureSeries()
            assertEquals(left, cal.events.keys.toSet())
        }
    }

    @Test fun `a change on a phone that still has the routine of before leaves its other times alone`() = runBlocking {
        val rename: (Routine) -> Routine = { it.copy(name = "Pillen 500 mg") }
        val nine: (Routine) -> Routine = { it.copy(times = listOf("09:00")) }
        val pause: (Routine) -> Routine = { it.copy(paused = true) }
        for ((there, here, left) in listOf(
            Triple(nine, rename, listOf("0900")),
            Triple(pause, rename, emptyList()),
            Triple(nine, { r: Routine -> r.copy(times = listOf("10:00")) }, listOf("1000")),
            Triple(pause, null, emptyList()),
        )) {
            val notion = SharedNotion()
            val cal = FakeCalendar(zone)
            val pc = store(notion, cal)
            val r = withRoutine(pc, Routine(name = "Pillen", times = listOf("08:00"), always = true))
            val phone = store(notion, cal)
            phone.load()
            notion.now = "2026-12-14T08:00:00.000Z"
            pc.save(there(r), r)
            val old = phone.state.value.list.single()
            if (here != null) phone.save(here(old), old) else phone.setCat("", RoutineCat(cal = "def@x", minutes = 45))
            assertEquals(left, cal.events.keys.map { it.takeLast(4) })
        }
    }

    @Test fun `a stock typed in the form and a tick at the same moment both count`() = runBlocking {
        for (tickFirst in listOf(true, false)) {
            val notion = SharedNotion()
            val slow = object : RoutineBackend by notion {
                override suspend fun page(acct: String, id: String): JsonObject? = notion.page(acct, id).also { kotlinx.coroutines.delay(20) }
                override suspend fun update(acct: String, id: String, props: JsonObject) {
                    kotlinx.coroutines.delay(20)
                    notion.update(acct, id, props)
                }
            }
            val s = store(slow)
            val r = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00"), supply = Supply(stock = 5.0)))
            val both = listOf<suspend () -> Unit>({ s.tick(s.state.value.list.single()) }, { s.save(r.copy(supply = Supply(stock = 30.0)), r) }).let { if (tickFirst) it else it.reversed() }
            val first = launch { both[0]() }
            kotlinx.coroutines.delay(5)
            both[1]()
            first.join()
            val shown = s.state.value.list.single().supply!!.stock
            assertEquals(30.0, shown, 1.0)
            s.load()
            assertEquals(shown, s.state.value.list.single().supply!!.stock, 0.0)
        }
    }

    @Test fun `a series that should be there after a later change comes back`() = runBlocking {
        val notion = SharedNotion()
        val cal = FakeCalendar(zone)
        val pc = store(notion, cal)
        val r = withRoutine(pc, Routine(name = "Pillen", times = listOf("08:00"), always = true))
        val key = cal.events.keys.single()
        cal.delete("def@x", key.substringAfter("|"))
        val phone = store(notion, cal)
        phone.load()
        phone.ensureSeries()
        assertTrue(cal.events.isEmpty())
        // Resumed later, and only Notion got it: looked at again after the next load.
        notion.now = "2026-12-14T09:00:00.000Z"
        notion.update("0", r.id!!, JsonObject(emptyMap()))
        phone.load()
        phone.ensureSeries()
        assertEquals(setOf(key), cal.events.keys.toSet())
    }

    private fun stockIn(notion: SharedNotion, r: Routine): Double = Routines.fromPage(notion.inner.pages.getValue(r.id!!).second).supply!!.stock

    @Test fun `a supply another device used or filled up is counted on from there`() = runBlocking {
        val notion = SharedNotion()
        val pc = store(notion)
        val r = withRoutine(pc, Routine(name = "Pillen", times = listOf("08:00", "20:00"), supply = Supply(5.0, pack = 30.0)))
        val phone = store(notion)
        phone.load()
        pc.restock(r)
        val undo = phone.tick(r, time = "08:00", pick = true)!!
        assertEquals(34.0, stockIn(notion, r), 0.0)
        assertEquals(34.0, phone.state.value.list.single().supply!!.stock, 0.0)
        val back = pc.restock(r)!!
        assertEquals(64.0, stockIn(notion, r), 0.0)
        undo()
        back()
        assertEquals(35.0, stockIn(notion, r), 0.0)
    }

    @Test fun `a tick made while the routines load stays shown`() = runBlocking {
        val notion = SharedNotion()
        val s = store(notion)
        val r = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00"), supply = Supply(5.0)))
        notion.reading = { s.tick(r, time = "08:00", pick = true) }
        s.load(full = true)
        assertEquals(listOf("08:00" to "done"), s.state.value.logs.map { it.time to it.state })
        assertEquals(4.0, s.state.value.list.single().supply!!.stock, 0.0)
        assertNull(s.tick(r, time = "08:00", pick = true))
        assertEquals(1, notion.inner.pages.values.count { it.first == "log" })
    }

    @Test fun `two taps at the same moment on a count routine count twice`() = runBlocking {
        val notion = SharedNotion()
        val s = store(notion)
        val r = withRoutine(s, Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.tick(r)
        val taps = List(2) { async { s.tick(r) } }
        taps.awaitAll()
        assertEquals(3, s.state.value.logs.single().count)
    }

    @Test fun `a phone that saw no category column does not empty the one the PC made`() = runBlocking {
        val inner = MemoryRoutines()
        val category = to.wim.planner.data.model.RoutineNames.VOCABS.values.map { it.props.category }.toSet()
        val added = mutableListOf<JsonObject>()
        var made = false
        val backend = object : RoutineBackend by inner {
            override suspend fun props(acct: String, db: String) = inner.props(acct, db).filter { it.first !in category } + if (made) category.map { it to "select" } else emptyList()
            override suspend fun addProps(acct: String, db: String, props: JsonObject) {
                added += props
                inner.addProps(acct, db, props)
            }
        }
        val s = store(backend)
        val walk = withRoutine(s, Routine(name = "Lopen", times = listOf("08:00")))
        made = true
        s.save(walk.copy(category = "Sport"), walk)
        assertTrue(added.none { p -> p.keys.any { it in category } })
        assertEquals("Sport", s.state.value.list.single().category)
        // Not there yet: made without a list of options, which would empty one made meanwhile.
        made = false
        val other = store(backend)
        withRoutine(other, Routine(name = "Pil", category = "Medicatie"))
        assertTrue(added.last { p -> p.keys.any { it in category } }.values.none { "options" in it.toString() })
    }

    /** Notion that answers the log only once [gate] opens. */
    private class SlowLog(val inner: MemoryRoutines) : RoutineBackend by inner {
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        override suspend fun query(acct: String, db: String, filter: kotlinx.serialization.json.JsonElement?, sorts: kotlinx.serialization.json.JsonElement?): List<JsonObject> {
            if (db == "log") gate?.await()
            return inner.query(acct, db, filter, sorts)
        }
    }

    @Test
    fun `history asked for while it is being loaded is waited for, so nothing counts twice`() = runBlocking {
        val notion = MemoryRoutines()
        val unit = HcUnit("a", nowAt.toLocalDate().minusDays(80), "exercise", minutes = 40)
        val first = store(notion)
        first.load()
        val r = first.save(Routine(name = "Sporten", repeat = "count", count = 3, period = "week", hc = HcLink("exercise", min = 20)))
        first.needHistory()
        first.autoTick(r, listOf(unit)) { "x" }
        val slow = SlowLog(notion)
        val s = store(slow)
        s.load()
        assertFalse(s.historyLoaded())
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        slow.gate = gate
        val screen = launch { s.needHistory() }
        kotlinx.coroutines.delay(50)
        val opens = launch { kotlinx.coroutines.delay(100); gate.complete(Unit) }
        s.needHistory()
        assertTrue(s.historyLoaded())
        val routine = s.state.value.list.single()
        s.autoTick(routine, HealthLinks.uncounted(routine, listOf(unit), s.state.value.logs)) { "x" }
        screen.join()
        opens.join()
        assertEquals(1, notion.pages.values.count { it.first == "log" })
    }

    @Test
    fun `a short load that ends after the whole history does not take it away`() = runBlocking {
        val notion = MemoryRoutines()
        val slow = SlowLog(notion)
        val s = store(slow)
        s.load()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        slow.gate = gate
        val short = launch { s.load(full = true) }
        kotlinx.coroutines.delay(50)
        slow.gate = null
        s.needHistory()
        assertTrue(s.historyLoaded())
        gate.complete(Unit)
        short.join()
        assertTrue(s.historyLoaded())
        assertFalse(s.state.value.loading)
    }

    @Test
    fun `undoing a rename keeps what the PC changed meanwhile`() = runBlocking {
        val notion = SharedNotion()
        val phone = store(notion); phone.load()
        val r = phone.save(Routine(name = "Pillen", times = listOf("08:00")))
        val pc = store(notion); pc.load()
        val p = pc.state.value.list.single { it.id == r.id }
        pc.save(p.copy(times = listOf("08:00", "20:00")), p)
        // The phone has not reloaded: a rename and Ongedaan maken, as PlannerViewModel.saveRoutineNow does.
        val before = phone.state.value.list.single { it.id == r.id }
        val saved = phone.save(before.copy(name = "Vitamines"), before)
        assertEquals(listOf("08:00", "20:00"), saved.times)
        phone.save(before, before.copy(name = "Vitamines"))
        val end = store(notion); end.load()
        assertEquals(listOf("Pillen" to listOf("08:00", "20:00")), end.state.value.list.map { it.name to it.times })
    }

    /** Found by the audit of 2026-12-23 (round 3): taken back while the tick was still on its way, it came back done. */
    @Test fun `a tick taken back before it was saved ends open`() = runBlocking {
        val notion = MemoryRoutines()
        val slow = object : RoutineBackend by notion {
            override suspend fun create(acct: String, db: String, props: JsonObject): JsonObject {
                if (db == "log") kotlinx.coroutines.delay(80)
                return notion.create(acct, db, props)
            }
        }
        val s = store(slow)
        val r = withRoutine(s, Routine(name = "Wandelen", times = emptyList()))
        val today = nowAt.toLocalDate()
        s.plan(r, today, "10:00")
        val m = moments(s, today).single()
        val done = launch { s.setState(r, m, "done") }
        kotlinx.coroutines.delay(20)
        s.setState(r, moments(s, today).single(), "open")
        done.join()
        assertEquals("planned", moments(s, today).single().state)
        s.load()
        assertEquals("planned", moments(s, today).single().state)
    }

    /** A routine always planned at 08:00 and 20:00, changed in Notion while its series stayed behind. */
    private suspend fun leftBehind(cal: FakeCalendar, change: (Routine) -> Routine): RoutineStore {
        val notion = MemoryRoutinesWithPage()
        val s = store(notion, cal)
        val r = withRoutine(s, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
        store(notion, null).also { it.load() }.save(change(r), r)
        s.load()
        s.setEvents(cal.loaded())
        return s
    }

    private class MemoryRoutinesWithPage(val inner: MemoryRoutines = MemoryRoutines()) : RoutineBackend by inner {
        override suspend fun page(acct: String, id: String): JsonObject? = inner.pages[id]?.second
    }

    @Test fun `a series that stayed behind after a change goes, the others stay`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = leftBehind(cal) { it.copy(times = listOf("08:00")) }
        assertEquals(2, cal.events.size)
        s.ensureSeries()
        assertEquals(listOf("08:00"), cal.events.values.map { it.o("extendedProperties").o("private").s("plannerRoutineAt") })
    }

    @Test fun `a paused routine loses its series, one just changed or of someone else stays`() = runBlocking {
        val pause: (Routine) -> Routine = { it.copy(paused = true) }
        FakeCalendar(zone).let { cal ->
            leftBehind(cal, pause).ensureSeries()
            assertTrue(cal.events.isEmpty())
        }
        FakeCalendar(zone).let { cal ->
            val s = leftBehind(cal, pause)
            val now = nowAt.atZone(zone).toInstant().toEpochMilli()
            cal.events.keys.forEach { cal.changed[it] = now - 60_000 }
            s.ensureSeries()
            assertEquals("another device may be busy with it", 2, cal.events.size)
        }
        FakeCalendar(zone).let { cal ->
            val s = leftBehind(cal, pause)
            s.setEvents(cal.loaded(by = "other@x.be"))
            s.ensureSeries()
            assertEquals("someone else's", 2, cal.events.size)
        }
        FakeCalendar(zone).let { cal ->
            val s = leftBehind(cal, pause)
            cal.online = false
            s.ensureSeries()
            assertEquals("the settings can't be checked", 2, cal.events.size)
        }
        FakeCalendar(zone).let { cal ->
            val s = leftBehind(cal, pause)
            cal.days = null
            s.ensureSeries()
            assertEquals("its past can't be kept", 2, cal.events.size)
        }
    }

    @Test fun `a series the user moved to another calendar stays, also with a column renamed in Notion`() = runBlocking {
        FakeCalendar(zone).let { cal ->
            val s = leftBehind(cal) { it.copy(icon = "x") }
            val moved = cal.events.entries.map { it.key.replace("def@x", "other@x") to it.value }
            cal.events.clear()
            cal.events.putAll(moved)
            s.setEvents(cal.loaded())
            s.ensureSeries()
            assertEquals(2, cal.events.keys.count { it.startsWith("other@x") })
        }
        FakeCalendar(zone).let { cal ->
            val notion = MemoryRoutinesWithPage()
            val s = store(notion, cal)
            withRoutine(s, Routine(name = "Pillen", times = listOf("08:00"), always = true))
            val times = RoutineNames.NL.props.times
            notion.inner.pages.replaceAll { _, (db, page) -> db to JsonObject(page.mapValues { (k, v) -> if (k == "properties") JsonObject((v as JsonObject).mapKeys { if (it.key == times) "Anders" else it.key }) else v }) }
            s.load()
            s.setEvents(cal.loaded())
            s.ensureSeries()
            assertEquals(1, cal.events.size)
            // The column is there again, as another type.
            notion.inner.pages.replaceAll { _, (db, page) -> db to JsonObject(page.mapValues { (k, v) -> if (k == "properties") JsonObject((v as JsonObject) + (times to jsonOf("multi_select" to JsonArray(emptyList())))) else v }) }
            store(notion, cal).also { it.load(); it.setEvents(cal.loaded()); it.ensureSeries() }
            assertEquals(1, cal.events.size)
        }
    }

    @Test fun `a done moment moved in the calendar stays done, undo puts both back`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withRoutine(s, Routine(name = "Yoga", times = emptyList()))
        val day = LocalDate.of(2026, 12, 15)
        s.plan(r, day, "18:00")
        fun moment() = s.state.value.all.single().let { CalMoment("${it.day}|${it.time}", it.day, r, it.time, it.state, it) }
        s.tickMoment(moment(), "done")
        assertEquals("done", s.state.value.all.single().state)
        val undo = s.move(moment(), day.plusDays(1), "19:00")!!
        assertEquals(listOf(Triple("2026-12-16", "19:00", "done")), s.state.value.all.map { Triple(it.day, it.time, it.state) })
        undo()
        assertEquals(listOf(Triple("2026-12-15", "18:00", "done")), s.state.value.all.map { Triple(it.day, it.time, it.state) })
    }

    @Test fun `a per-day count's planned moment leaves the calendar when it is ticked, undo brings it back`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val r = withRoutine(s, Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.plan(r, LocalDate.of(2026, 12, 14), "10:00")
        val m = s.state.value.all.single().let { CalMoment("${it.day}|${it.time}", it.day, r, it.time, it.state, it) }
        val undo = s.tickMoment(m, "done")!!
        assertTrue(cal.events.isEmpty())
        assertEquals(1, s.state.value.logs.sumOf { it.count })
        undo()
        assertEquals(1, cal.events.size)
        assertEquals(0, s.state.value.logs.sumOf { it.count })
    }

    @Test fun `another time slot calendar takes the project's series along`() = runBlocking {
        val cal = FakeCalendar(zone)
        var settings = PlannerSettings(
            projects = listOf(to.wim.planner.data.model.Project("p1", "Zorg", "#3949AB", slotCal = "a@x", routineCats = listOf(""))),
            routines = RoutinesConf("0", "db", "log", cats = mapOf("" to RoutineCat(cal = "def@x"))),
        )
        val s = RoutineStore(MemoryRoutines(), { settings }, { f -> settings = f(settings) }, { true }, { zone }, { nowAt.atZone(zone).toInstant().toEpochMilli() }, cal)
        withRoutine(s, Routine(name = "Pillen", times = listOf("08:00"), always = true))
        assertEquals(listOf("a@x"), cal.events.keys.map { it.substringBefore('|') })
        s.setProjectSlot("p1", cal = "b@x")
        assertEquals("b@x", settings.projects.single().slotCal)
        assertEquals(listOf("b@x"), cal.events.keys.map { it.substringBefore('|') })
    }

    @Test fun `plus one on a counted routine ticks its planned moment, undo plans it again (audit 2026-12-23, round 9)`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val sport = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        s.plan(sport, LocalDate.of(2026, 12, 14), "18:00")
        val undo = s.tick(sport)!!
        assertEquals(listOf("18:00" to "done"), s.state.value.all.map { it.time to it.state })
        undo()
        assertEquals(listOf("18:00" to "planned"), s.state.value.all.map { it.time to it.state })
        s.tick(sport)
        // The next one is simply one more today.
        s.tick(sport)
        assertEquals(2, s.state.value.logs.sumOf { it.count })
        val water = s.save(Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.plan(water, LocalDate.of(2026, 12, 14), "08:30")
        s.plan(water, LocalDate.of(2026, 12, 14), "20:00")
        s.tick(water)
        val left = s.state.value.all.filter { it.routine == water.key }
        assertEquals(listOf("20:00"), left.filter { it.state == "planned" }.map { it.time })
        assertEquals(1, left.filter { it.state == "done" }.sumOf { it.count })
    }

    @Test fun `another time for a routine brings no old ticks into the calendar (audit 2026-12-23, round 9)`() {
        val r = Routine(id = "r1", name = "Pillen", times = listOf("09:00"))
        val log = to.wim.planner.data.model.RoutineLog("l", r.key, "2026-12-14", "08:00", "done", 1)
        assertTrue(Routines.calendarMoments(listOf(r), listOf(log), LocalDate.of(2026, 12, 14), nowAt).isEmpty())
    }

    @Test fun `plus one on a counted routine's reminder ticks its planned moment and always counts (audit 2026-12-23, round 9)`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val day = nowAt.toLocalDate()
        val sport = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        s.plan(sport, day, "18:00")
        s.plan(sport, day, "19:00")
        // The reminder of one planned moment is for that one, also when it is tapped twice.
        repeat(2) { assertTrue(s.tickReminder(sport, day, "19:00", "done")) }
        assertEquals(setOf("18:00" to "planned", "19:00" to "done"), s.state.value.all.map { it.time to it.state }.toSet())
        s.setState(sport, moments(s, day).first { it.time == "19:00" }, "open")
        s.unplan(moments(s, day).first { it.time == "19:00" })
        assertTrue(s.tickReminder(sport, day, "20:00", "done", count = true))
        assertEquals(listOf("18:00" to "done"), s.state.value.all.map { it.time to it.state })
        // The moment at the reminder's own time was ticked off earlier: this is one more, on a page of its own.
        assertTrue(s.tickReminder(sport, day, "18:00", "done", count = true))
        s.tick(sport)
        assertEquals(setOf("18:00" to 1, null to 2), s.state.value.logs.map { it.time to it.count }.toSet())
    }

    @Test fun `undo of plus one per day brings the planned moment back (audit 2026-12-23, round 9)`() = runBlocking {
        val cal = FakeCalendar(zone)
        val s = store(calendar = cal)
        val water = withRoutine(s, Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.plan(water, nowAt.toLocalDate(), "08:30")
        val undo = s.tick(water)!!
        assertEquals(listOf("done"), s.state.value.all.map { it.state })
        undo()
        assertEquals(listOf("08:30" to "planned"), s.state.value.all.map { it.time to it.state })
    }

    @Test fun `pausing keeps the schedule before it - without the right to add its column it still pauses`() = runBlocking {
        val names = RoutineNames.NL.props
        val pills = Routine(name = "Pillen", times = listOf("08:00"))
        suspend fun pauseIn(notion: MemoryRoutines, backend: RoutineBackend = notion): Routine {
            notion.add("db", to.wim.planner.data.model.Routines.props(pills), created = "2026-12-01T10:00:00.000Z")
            val s = store(backend)
            s.load()
            val r = s.state.value.list.single()
            return s.save(r.copy(paused = true), r)
        }
        val notion = MemoryRoutines()
        assertEquals(listOf("2026-12-14"), pauseIn(notion).history.map { it.until })
        assertTrue(notion.pages.values.single().second.o("properties").o(names.history).toString().contains("< 2026-12-14: daily 08:00"))

        val bare = MemoryRoutines()
        val saved = pauseIn(
            bare,
            object : RoutineBackend by bare {
                override suspend fun props(acct: String, db: String) = bare.props(acct, db).filter { it.first != names.history }
                override suspend fun addProps(acct: String, db: String, props: JsonObject) = throw IllegalStateException("no")
            },
        )
        assertTrue(saved.paused)
        assertTrue(saved.history.isEmpty())
    }
}
