package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineCat
import to.wim.planner.data.model.RoutinesConf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.time.LocalDateTime
import java.time.ZoneId

/** The routine log loads a few weeks first, the 120 days for the stats, and after that only what changed. */
class RoutineLogLoadTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val nowAt = LocalDateTime.of(2026, 12, 14, 9, 0)
    private var clock = nowAt.atZone(zone).toInstant().toEpochMilli()

    /** [MemoryRoutines] that notes how the log was asked: whole ("all") or changed since ("since"), and from which day. */
    private class Recording(val inner: RoutineBackend = MemoryRoutines()) : RoutineBackend by inner {
        val logReads = mutableListOf<String>()
        override suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?): List<JsonObject> {
            if (db == "log" && filter is JsonObject) {
                val and = filter["and"]
                val first = (and as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? JsonObject ?: filter
                logReads += (if (and != null) "since " else "all ") + first.o("date").s("on_or_after")
            }
            return inner.query(acct, db, filter, sorts)
        }
    }

    private var settings = PlannerSettings()

    private fun store(backend: RoutineBackend): RoutineStore {
        settings = PlannerSettings(routines = RoutinesConf("0", "db", "log", cats = mapOf("" to RoutineCat(cal = "def@x", minutes = 20))))
        return RoutineStore(backend, { settings }, { f -> settings = f(settings) }, { true }, { zone }, { clock })
    }

    @Test fun `the first load reads a few weeks, the next ones only what changed`() = runBlocking {
        val notion = Recording()
        val s = store(notion)
        s.load()
        s.save(Routine(name = "Pillen", times = listOf("08:00")))
        clock += 60_000
        s.load()
        assertEquals(listOf("all 2026-10-25", "since 2026-10-25"), notion.logReads)
    }

    @Test fun `a tick made elsewhere comes in with a load of what changed`() = runBlocking {
        val notion = Recording()
        val s = store(notion)
        s.load()
        val r = s.save(Routine(name = "Pillen", times = listOf("08:00")))
        // Another phone ticks it off: a new page in the same Notion.
        val other = store(notion)
        other.load()
        other.tick(other.state.value.list.single { it.id == r.id }, time = "08:00", pick = true)
        clock += 60_000
        s.load()
        assertEquals(listOf("08:00" to "done"), s.state.value.logs.map { it.time to it.state })
    }

    @Test fun `a tick taken back elsewhere goes with a load of what changed`() = runBlocking {
        // Notion stamps its pages with its own time: here the test's.
        val inner = MemoryRoutines()
        val notion = Recording(object : RoutineBackend by inner {
            override suspend fun create(acct: String, db: String, props: JsonObject) = inner.add(db, props, java.time.Instant.ofEpochMilli(clock).toString())
        })
        val pc = store(notion)
        pc.load()
        val r = pc.save(Routine(name = "Pillen", times = listOf("08:00")))
        val undo = pc.tick(r, time = "08:00", pick = true)!!
        clock += 10 * 60_000
        val phone = store(notion)
        phone.load()
        assertEquals(1, phone.state.value.logs.size)
        undo()
        clock += 60_000
        phone.load()
        assertEquals("since", notion.logReads.last().substringBefore(' '))
        assertEquals(emptyList<String>(), phone.state.value.logs.map { it.id })
    }

    @Test fun `pull to refresh and every few hours the log is read whole`() = runBlocking {
        val notion = Recording()
        val s = store(notion)
        s.load()
        s.load(full = true)
        clock += LOG_FULL_MS
        s.load()
        assertEquals(listOf("all", "all", "all"), notion.logReads.map { it.substringBefore(' ') })
    }

    @Test fun `the same databases unlinked and linked again are read whole`() = runBlocking {
        val notion = Recording()
        val s = store(notion)
        s.load()
        val linked = settings
        settings = PlannerSettings()
        s.load()
        assertEquals(emptyList<Routine>(), s.state.value.list)
        settings = linked
        clock += 60_000
        s.load()
        assertEquals(listOf("all", "all"), notion.logReads.map { it.substringBefore(' ') })
    }

    @Test fun `the stats load the whole 120 days once`() = runBlocking {
        val notion = Recording()
        val s = store(notion)
        s.load()
        assertTrue(s.beforeLog(java.time.LocalDate.of(2026, 10, 1)))
        assertFalse(s.beforeLog(java.time.LocalDate.of(2026, 11, 1)))
        s.needHistory()
        s.needHistory()
        clock += 60_000
        s.load()
        assertEquals(listOf("all 2026-10-25", "all 2026-08-16", "since 2026-08-16"), notion.logReads)
        assertFalse(s.beforeLog(java.time.LocalDate.of(2026, 10, 1)))
    }

    /** Two pairs of databases; one of them can stop answering. */
    private class TwoPairs(val inner: MemoryRoutines = MemoryRoutines()) : RoutineBackend by inner {
        var gone = false
        val reads = mutableListOf<String>()

        /** Runs once in the middle of a load, before the second log answers. */
        var meanwhile: (suspend () -> Unit)? = null
        override suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?): List<JsonObject> {
            if (db == "log2") meanwhile?.let { meanwhile = null; it() }
            if (gone && db == "log2") throw to.wim.planner.data.api.ApiException(null, 404, "not shared")
            if (db.startsWith("log") && filter is JsonObject) reads += db + if (filter["and"] != null) " since" else " all"
            return inner.query(acct, db, filter, sorts)
        }
    }

    @Test fun `a pair that cannot be read keeps its routines and leaves the others up to date`() = runBlocking {
        val notion = TwoPairs()
        fun project(id: String, db: String, log: String) =
            to.wim.planner.data.model.Project(id = id, name = id, color = "#123456", routineSources = listOf(to.wim.planner.data.model.RoutineSource(acct = "0", db = db, log = log)))
        var settings = PlannerSettings(routines = RoutinesConf("0", "db", "log"), projects = listOf(project("home", "db", "log"), project("work", "db2", "log2")))
        fun open() = RoutineStore(notion, { settings }, { f -> settings = f(settings) }, { true }, { zone }, { clock })
        val phone = open()
        phone.load()
        val pc = open()
        pc.load()
        val pill = pc.save(Routine(name = "Pillen", times = listOf("08:00"), projectId = "home", source = "db|log"))
        val bike = pc.save(Routine(name = "Fiets", times = listOf("09:00"), projectId = "work", source = "db2|log2"))
        pc.tick(bike, time = "09:00", pick = true)
        phone.load(full = true)
        assertEquals(listOf("Fiets", "Pillen"), phone.state.value.list.map { it.name }.sorted())
        notion.gone = true
        pc.tick(pill, time = "08:00", pick = true)
        clock += 60_000
        notion.reads.clear()
        phone.load()
        assertEquals(listOf("Fiets", "Pillen"), phone.state.value.list.map { it.name }.sorted())
        assertEquals(listOf("08:00", "09:00"), phone.state.value.logs.mapNotNull { it.time }.sorted())
        assertEquals("not shared", phone.state.value.error?.detail)
        // Readable again: read whole once, the other only what changed.
        notion.gone = false
        clock += 60_000
        notion.reads.clear()
        phone.load()
        assertEquals(listOf("log since", "log2 all"), notion.reads)
        assertEquals(2, phone.state.value.logs.size)
        assertEquals(null, phone.state.value.error)
        notion.reads.clear()
        phone.load()
        assertEquals(listOf("log since", "log2 since"), notion.reads)
        // Two loads at once after a failed one: no moment twice.
        notion.gone = true
        phone.load()
        notion.gone = false
        clock += 60_000
        notion.meanwhile = { phone.load() }
        phone.load()
        assertEquals(phone.state.value.logs.map { it.id }.distinct(), phone.state.value.logs.map { it.id })
        assertEquals(2, phone.state.value.logs.size)
        assertEquals(null, phone.state.value.error)
    }
}
