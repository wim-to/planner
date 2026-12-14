package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.HcLink
import to.wim.planner.data.model.HcUnit
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutinesConf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Planning routines in the calendar: pages Ingepland in the log (Windows: store/routinesSlice.js). */
class RoutineStoreTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val nowAt = LocalDateTime.of(2026, 12, 14, 9, 0)
    private fun store(backend: MemoryRoutines = MemoryRoutines()): RoutineStore {
        var settings = PlannerSettings(routines = RoutinesConf("0", "db", "log"))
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

    private fun moments(s: RoutineStore, day: LocalDate) = Routines.calendarMoments(s.state.value.list, s.state.value.logs, day, nowAt)

    @Test fun `plan puts a moment in the calendar and undo takes it away`() = runBlocking {
        val s = store()
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        val day = LocalDate.of(2026, 12, 15)
        val undo = s.plan(r, day, "07:00")
        assertEquals(listOf("07:00" to "planned"), moments(s, day).map { it.time to it.state })
        undo()
        assertTrue(moments(s, day).isEmpty())
    }

    @Test fun `move, tick and unplan a planned moment`() = runBlocking {
        val s = store()
        val r = withRoutine(s, Routine(name = "Sporten", repeat = "count", count = 3, period = "week"))
        val day = LocalDate.of(2026, 12, 15)
        s.plan(r, day, "07:00")
        val m = moments(s, day).single()
        assertNull(s.move(m, day, "07:00"))
        s.move(m, day.plusDays(1), null)
        assertTrue(moments(s, day).isEmpty())
        val moved = moments(s, day.plusDays(1)).single()
        assertNull(moved.time)
        val undo = s.unplan(moved)!!
        assertTrue(moments(s, day.plusDays(1)).isEmpty())
        undo()
        val back = moments(s, day.plusDays(1)).single()
        s.tickMoment(back, "done")
        // Done on a day without a time: it leaves the calendar (only planned or timed pages show).
        assertEquals("done", s.state.value.logs.single().state)
    }

    @Test fun `ticking an Altijd moment writes its page and a per-day count adds one`() = runBlocking {
        val s = store()
        val pills = withRoutine(s, Routine(name = "Pillen", times = listOf("20:00"), always = true))
        val today = nowAt.toLocalDate()
        val m = moments(s, today).single()
        s.tickMoment(m, "done")
        assertEquals(listOf("20:00" to "done"), moments(s, today).map { it.time to it.state })
        val water = s.save(Routine(name = "Water", repeat = "count", count = 8, period = "day"))
        s.plan(water, today, "10:00")
        val planned = moments(s, today).first { it.routine.id == water.id }
        s.tickMoment(planned, "done")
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
