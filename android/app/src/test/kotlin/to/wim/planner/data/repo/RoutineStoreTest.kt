package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.model.HcLink
import to.wim.planner.data.model.HcUnit
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutinesConf
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Routines on the phone (Windows: store/routinesSlice.js). A planned moment is a log page Ingepland
 * (docs/redesign/step3.md): nothing goes to Google Calendar or the planning document.
 */
class RoutineStoreTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val nowAt = LocalDateTime.of(2026, 12, 14, 9, 0)
    private val PROJECT = to.wim.planner.data.model.RoutineNames.NL.props.project

    private fun store(
        backend: RoutineBackend = MemoryRoutines(),
        projects: List<Project> = listOf(Project("p1", "Gezondheid", "#e67c73", routineMinutes = 20)),
    ): RoutineStore {
        var settings = PlannerSettings(routines = RoutinesConf("0", "db", "log"), projects = projects)
        return RoutineStore(
            backend,
            { settings },
            { f -> settings = f(settings) },
            { true },
            { zone },
            { nowAt.atZone(zone).toInstant().toEpochMilli() },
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

    private fun moments(s: RoutineStore, day: LocalDate) = Routines.calendarMoments(s.state.value.list, s.state.value.all, day, nowAt)

    /** The pages of the log database, as Notion holds them. */
    private fun logPages(backend: MemoryRoutines) = backend.pages.values.filter { it.first == "log" }.mapNotNull { Routines.logFromPage(it.second) }

    @Test fun `plan makes a page Ingepland, as long as the project says, and undo archives it`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week", project = "gezondheid"))
        val day = LocalDate.of(2026, 12, 15)
        val undo = s.plan(r, day, "07:00")!!
        assertEquals(listOf("07:00" to "planned"), moments(s, day).map { it.time to it.state })
        // In Notion: Ingepland from 07:00 to 07:20 (its project's length; without one 15).
        val page = logPages(backend).single()
        assertEquals(listOf("planned", "2026-12-15", "07:00"), listOf(page.state, page.day, page.time))
        assertEquals(20, page.minutes)
        undo()
        assertTrue(moments(s, day).isEmpty())
        assertTrue(logPages(backend).isEmpty())
        val other = withRoutine(s, Routine(name = "Lezen", repeat = "count", count = 3, period = "week", project = "Weg"))
        s.plan(other, day, "08:00")
        assertEquals(Routines.DEFAULT_MIN, logPages(backend).single().minutes)
    }

    @Test fun `move changes the page's date, unplan archives it, a tick uses it up`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Wandelen", times = emptyList()))
        val day = LocalDate.of(2026, 12, 15)
        s.plan(r, day, "07:00")
        val m = moments(s, day).single()
        assertNull(s.move(m, day, "07:00"))
        s.move(m, day.plusDays(1), null)
        assertTrue(moments(s, day).isEmpty())
        val moved = moments(s, day.plusDays(1)).single()
        assertNull(moved.time)
        assertEquals(listOf("2026-12-16" to null), logPages(backend).map { it.day to it.time })
        val undo = s.unplan(moved)!!
        assertTrue(moments(s, day.plusDays(1)).isEmpty())
        assertTrue(logPages(backend).isEmpty())
        undo()
        val back = moments(s, day.plusDays(1)).single()
        s.tickMoment(back, "skipped")
        // Overslaan turns that page into Overgeslagen, on its own day.
        assertEquals(listOf("skipped" to "2026-12-16"), logPages(backend).map { it.state to it.day })
    }

    @Test fun `use up - Gedaan turns today's earliest page Ingepland into Gedaan at the tick's time, undo puts it back`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        val today = nowAt.toLocalDate()
        s.plan(r, today.plusDays(2), "18:00")
        s.plan(r, today, "17:00")
        val undo = s.tick(r)!!
        val pages = logPages(backend).sortedBy { it.day }
        // Today's plan is used up: Gedaan at 09:00 (now), no end; Wednesday's stays Ingepland.
        assertEquals(listOf(Triple("done", "2026-12-14", "09:00"), Triple("planned", "2026-12-16", "18:00")), pages.map { Triple(it.state, it.day, it.time) })
        assertNull(pages[0].minutes)
        assertEquals(2, pages.size)
        undo()
        val back = logPages(backend).sortedBy { it.day }
        assertEquals(listOf(Triple("planned", "2026-12-14", "17:00"), Triple("planned", "2026-12-16", "18:00")), back.map { Triple(it.state, it.day, it.time) })
        assertEquals(Routines.DEFAULT_MIN, back[0].minutes)
    }

    @Test fun `use up - without a plan today the period's earliest is used, without any a new page Gedaan`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        val today = nowAt.toLocalDate()
        s.plan(r, today.plusDays(3), "18:00")
        s.plan(r, today.plusDays(1), null)
        s.tick(r)
        assertEquals(setOf(Triple("done", "2026-12-14", "09:00"), Triple("planned", "2026-12-17", "18:00")), logPages(backend).map { Triple(it.state, it.day, it.time) }.toSet())
        // Next week's plan is not this period's: a +1 makes a new page.
        s.plan(r, today.plusDays(7), "18:00")
        s.tick(r)
        s.tick(r)
        assertEquals(listOf("planned"), logPages(backend).filter { it.day == "2026-12-21" }.map { it.state })
        assertEquals(3, logPages(backend).filter { it.state == "done" }.sumOf { it.count })
    }

    @Test fun `use up - a fixed-moment routine's Gedaan uses today's plan, not another day's`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Wandelen", times = listOf("08:30")))
        val today = nowAt.toLocalDate()
        s.plan(r, today.plusDays(1), "10:00")
        s.tick(r)
        assertEquals(setOf("planned" to "2026-12-15", "done" to "2026-12-14"), logPages(backend).map { it.state to it.day }.toSet())
        // A plan today at another time is used up by the next Gedaan.
        val other = withRoutine(s, Routine(name = "Lezen", times = listOf("20:00")))
        s.plan(other, today, "12:00")
        s.tick(other)
        assertEquals(listOf("done" to "09:00"), logPages(backend).filter { Routines.pageKey(it.routine) == Routines.pageKey(other.id) }.map { it.state to it.time })
    }

    @Test fun `use up - Health Connect uses up the period's plan like a manual Gedaan`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week", hc = HcLink("exercise", min = 20)))
        val today = nowAt.toLocalDate()
        s.plan(r, today.plusDays(2), "18:00")
        val ticks = s.autoTick(r, listOf(run(today, "a", 30), run(today, "b", 30))) { "Hardlopen" }
        // The first run uses up Wednesday's plan (Gedaan now), the second adds one today.
        val pages = logPages(backend).sortedBy { it.hc.firstOrNull() }
        assertEquals(listOf(Triple("done", "2026-12-14", "09:00"), Triple("done", "2026-12-14", null)), pages.map { Triple(it.state, it.day, it.time) })
        assertEquals(listOf(listOf("a"), listOf("b")), pages.map { it.hc })
        // Undo puts the plan back.
        ticks.first().undo()
        assertEquals(listOf("2026-12-16" to "18:00"), logPages(backend).filter { it.state == "planned" }.map { it.day to it.time })
    }

    @Test fun `Altijd inplannen is computed, never stored`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        withRoutine(s, Routine(name = "Pillen", times = listOf("08:00", "20:00"), always = true))
        assertEquals(listOf("08:00", "20:00"), moments(s, nowAt.toLocalDate()).map { it.time })
        assertTrue(logPages(backend).isEmpty())
    }

    @Test fun `status back to open puts a used-up plan back, the moment stays planned`() = runBlocking {
        val s = store()
        val r = withRoutine(s, Routine(name = "Wandelen", times = emptyList()))
        val today = nowAt.toLocalDate()
        s.plan(r, today, "10:00")
        val undo = s.setState(r, moments(s, today).single(), "done")!!
        assertEquals("done", s.state.value.logs.single().state)
        undo()
        assertEquals("planned", moments(s, today).single().state)
    }

    @Test fun `a block's routine moments follow it`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val r = withRoutine(s, Routine(name = "Wandelen", times = emptyList()))
        val today = nowAt.toLocalDate()
        s.plan(r, today, "10:00", 30)
        fun at(h: Int) = to.wim.planner.data.model.Dates.at(today, h * 60, zone)
        s.followBlock(listOf(r.id!!), at(10), at(14), at(15))
        val page = logPages(backend).single()
        assertEquals(listOf("2026-12-14", "14:00"), listOf(page.day, page.time))
        assertEquals(60, page.minutes)
        // A moment at another time stays.
        s.followBlock(listOf(r.id!!), at(10), at(16), at(17))
        assertEquals("14:00", logPages(backend).single().time)
    }

    @Test fun `a project renamed or deleted writes its routines' Project value`() = runBlocking {
        val backend = MemoryRoutines()
        val s = store(backend)
        val a = withRoutine(s, Routine(name = "Pil", times = listOf("08:00"), project = "Gezondheid"))
        val b = s.save(Routine(name = "Water", repeat = "count", count = 8, period = "day", project = "gezondheid "))
        val c = s.save(Routine(name = "Planten", times = listOf("18:00"), project = "Huis"))
        s.renameProject("Gezondheid", "Zorg")
        assertEquals(listOf("Zorg", "Zorg", "Huis"), s.state.value.list.map { it.project })
        assertEquals("Zorg", backend.pages[a.id]!!.second.o("properties").o(PROJECT).o("select").s("name"))
        assertEquals("Zorg", backend.pages[b.id]!!.second.o("properties").o(PROJECT).o("select").s("name"))
        // Deleting Zorg moves its routines to the project chosen.
        assertEquals(2, s.setProject(s.state.value.list.filter { it.project == "Zorg" }, "Huis"))
        assertEquals(listOf("Huis", "Huis", "Huis"), s.state.value.list.map { it.project })
        assertEquals("Huis", backend.pages[c.id]!!.second.o("properties").o(PROJECT).o("select").s("name"))
    }

    @Test fun `the old Categorie column is renamed to Project in the database's language`() = runBlocking {
        val backend = MemoryRoutines()
        backend.databases["db"] = "Routines" to JsonObject(Routines.routinesDbProps().filterKeys { it != PROJECT } + ("Categorie" to jsonOf("select" to emptyMap<String, Any>())))
        val page = backend.add("db", JsonObject(mapOf(Routines.Props.NAME to jsonOf("title" to emptyList<Any>()), "Categorie" to jsonOf("select" to mapOf("name" to "Medicatie")))))
        val s = store(backend)
        s.renameCategoryColumn()
        val cols = backend.databases["db"]!!.second.keys
        assertTrue(PROJECT in cols)
        assertTrue("Categorie" !in cols)
        assertEquals("Medicatie", backend.pages[page.s("id")]!!.second.o("properties").o(PROJECT).o("select").s("name"))
        // Once renamed: nothing more to do.
        s.renameCategoryColumn()
        assertEquals(cols, backend.databases["db"]!!.second.keys)
    }

    @Test fun `ticking an Altijd moment writes its page and a per-day count adds one`() = runBlocking {
        val s = store()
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
}
