package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Health Connect links of routines (Windows twin: src/lib/health.test.js). */
class HealthLinksTest {
    private val today = LocalDate.of(2026, 12, 14)
    private fun at(h: Int, m: Int = 0, day: LocalDate = today) = day.atTime(h, m)

    @Test fun `defaults per kind`() {
        assertEquals(HcLink("exercise", min = 20), HealthLinks.default())
        assertEquals(HcLink("steps", goal = 10000), HealthLinks.default("steps"))
        assertEquals(HcLink("water", ml = 250), HealthLinks.default("water"))
        assertEquals(HcLink("mindfulness", min = 10), HealthLinks.default("mindfulness"))
        assertEquals(HcLink("sleep", min = 420), HealthLinks.default("sleep"))
    }

    @Test fun `normalize rounds to the nearest choice and drops unknown types`() {
        assertEquals(HcLink("exercise", types = listOf("running"), min = 30), HealthLinks.normalize(HcLink("exercise", types = listOf("running", "nope", "running"), min = 28)))
        assertEquals(10000, HealthLinks.normalize(HcLink("steps", goal = 9800))!!.goal)
        assertNull(HealthLinks.normalize(HcLink("heart")))
        assertNull(HealthLinks.normalize(null))
    }

    @Test fun `the column text goes back and forth`() {
        val links = listOf(
            HcLink("exercise", types = listOf("running", "biking"), min = 20),
            HcLink("exercise", min = 0),
            HcLink("steps", goal = 8000),
            HcLink("water", ml = 330),
            HcLink("mindfulness", min = 15),
            HcLink("sleep", min = 450),
        )
        links.forEach { assertEquals(it, HealthLinks.parse(HealthLinks.format(it))) }
        assertEquals("exercise types=running,biking min=20", HealthLinks.format(links[0]))
        assertEquals("", HealthLinks.format(null))
        assertNull(HealthLinks.parse(""))
        assertNull(HealthLinks.parse("dance min=3"))
        // Words it does not know are left out, missing values get the usual one.
        assertEquals(HcLink("water", ml = 250), HealthLinks.parse("water colour=blue"))
    }

    @Test fun `ids keep the newest within Notion's limit`() {
        assertEquals(listOf("a", "b"), HealthLinks.parseIds(" a, ,b "))
        val ids = (1..200).map { "session-%04d".format(it) }
        val text = HealthLinks.formatIds(ids)
        assertTrue(text.length <= 1900)
        assertTrue(text.endsWith("session-0200"))
        assertFalse(text.contains("session-0001"))
    }

    private val data = HcData(
        exercise = listOf(
            HcSession("run1", at(7), at(7, 32), "running"),
            HcSession("walk", at(12), at(12, 10), "walking"),
            HcSession("bike", at(18, 0, today.minusDays(1)), at(19, 0, today.minusDays(1)), "biking"),
            HcSession("old", at(9, 0, today.minusDays(3)), at(10, 0, today.minusDays(3)), "running"),
        ),
        sleep = listOf(HcSession("night", at(23, 0, today.minusDays(1)), at(7, 15), null)),
        steps = mapOf(today.minusDays(1) to 12000L, today to 4000L),
        water = mapOf(today to 800.0),
    )

    @Test fun `units count what is long enough on the days asked`() {
        val days = HealthLinks.window(today, null)
        val any = HealthLinks.units(HcLink("exercise", min = 20), data, days)
        assertEquals(listOf("bike", "run1"), any.map { it.key })
        assertEquals(32, any.last().minutes)
        assertEquals(listOf("run1"), HealthLinks.units(HcLink("exercise", types = listOf("running"), min = 0), data, days).map { it.key })
        // Sleep counts on the day you woke up.
        assertEquals(listOf(today), HealthLinks.units(HcLink("sleep", min = 420), data, days).map { it.day })
        assertEquals(listOf("steps:${today.minusDays(1)}"), HealthLinks.units(HcLink("steps", goal = 10000), data, days).map { it.key })
        assertEquals(3, HealthLinks.units(HcLink("water", ml = 250), data, days).size)
    }

    @Test fun `one workout logged by two apps counts once, whichever of its ids was counted`() {
        val twice = HcData(exercise = listOf(
            HcSession("watch", at(7), at(8), "running"),
            HcSession("strava", at(7, 2), at(7, 59), "running"),
            // A short core session within a long ride stays its own.
            HcSession("ride", at(12), at(14), "biking"),
            HcSession("core", at(12, 30), at(13), "strength"),
        ))
        val units = HealthLinks.units(HcLink("exercise", min = 0), twice, HealthLinks.window(today, null))
        assertEquals(listOf(listOf("core"), listOf("ride"), listOf("watch", "strava")), units.map { it.keys })
        val r = Routine(id = "r1", name = "Sport", repeat = "count", count = 3, period = "week")
        val logs = listOf(RoutineLog("1", r.key, today.toString(), hc = listOf("strava")))
        assertEquals(listOf("core", "ride"), HealthLinks.uncounted(r, units, logs).map { it.key })
    }

    @Test fun `the window starts on the day the link was first seen`() {
        assertEquals(setOf(today.minusDays(1), today), HealthLinks.window(today, null))
        assertEquals(setOf(today), HealthLinks.window(today, today))
        assertEquals(setOf(today.minusDays(1), today), HealthLinks.window(today, today.minusDays(5)))
    }

    @Test fun `counted ids come from the routine's own log`() {
        val r = Routine(id = "r1", name = "Sporten", repeat = "count", count = 3, period = "week")
        val logs = listOf(
            RoutineLog("1", r.key, today.toString(), hc = listOf("run1")),
            RoutineLog("2", "other", today.toString(), hc = listOf("bike")),
        )
        assertEquals(setOf("run1"), HealthLinks.counted(r, logs))
    }

    @Test fun `the history leaves a day of a count routine that was ticked by hand alone`() {
        val sport = Routine(id = "s", name = "Sport", repeat = "count", count = 3, period = "week")
        val day = LocalDate.of(2026, 12, 16)
        val units = listOf(HcUnit("a", day, "exercise"), HcUnit("b", day.plusDays(1), "exercise"), HcUnit("c", day.plusDays(2), "exercise"))
        val logs = listOf(
            RoutineLog("1", sport.key, day.toString(), null, "done", 1),
            RoutineLog("2", sport.key, day.plusDays(1).toString(), null, "done", 1, hc = listOf("x")),
        )
        assertEquals(units.drop(1), HealthLinks.uncounted(sport, units, logs))
    }

    @Test fun `the open moment is the first one not done`() {
        val r = Routine(id = "r1", name = "Wandelen", times = listOf("08:00", "18:00"))
        val logs = listOf(RoutineLog("1", r.key, today.toString(), "08:00", "done"))
        assertEquals("18:00", HealthLinks.openMoment(r, today, logs, LocalDateTime.of(today, java.time.LocalTime.NOON))?.time)
        val both = logs + RoutineLog("2", r.key, today.toString(), "18:00", "skipped")
        assertNull(HealthLinks.openMoment(r, today, both, LocalDateTime.of(today, java.time.LocalTime.NOON)))
    }

    @Test fun `the ledger counts once, forgets old entries and survives a round trip`() {
        var l = HcLedger().seen("r1", today).add("r1", listOf("run1"), today)
        assertEquals(today, l.since("r1"))
        assertTrue(l.has("r1", "run1"))
        assertEquals(l, l.seen("r1", today.plusDays(1)))
        assertEquals(l, HcLedger.decode(l.encode()))
        l = l.prune(today.plusDays(HcLedger.KEEP_DAYS + 1), setOf("r1"))
        assertFalse(l.has("r1", "run1"))
        assertEquals(today, l.since("r1"))
        assertNull(l.prune(today, emptySet()).since("r1"))
        assertEquals(HcLedger(), HcLedger.decode("not json"))
    }

    @Test fun `history - as far back as the log with the permission, else 30 days, up to yesterday`() {
        val today = java.time.LocalDate.of(2026, 12, 14)
        assertEquals(java.time.LocalDate.of(2026, 11, 15), HealthLinks.backfillFrom(today, false))
        assertEquals(today.minusDays(Routines.LOG_DAYS - 1), HealthLinks.backfillFrom(today, true))
        val days = HealthLinks.backfillDays(java.time.LocalDate.of(2026, 12, 11), today)
        assertEquals(setOf(11, 12, 13), days.map { it.dayOfMonth }.toSet())
    }

    @Test
    fun `one request asks for every permission still missing`() {
        val all = setOf("read_exercise", "read_steps", "read_water", "background")
        assertEquals(setOf("read_steps", "read_water", "background"), HealthLinks.toAsk(all, setOf("read_exercise")))
        assertTrue(HealthLinks.toAsk(all, all + "other").isEmpty())
    }
}
