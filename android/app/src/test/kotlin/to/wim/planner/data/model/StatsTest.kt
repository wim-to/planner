package to.wim.planner.data.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Twin of windows/src/lib/stats.test.js: the summary on top of Routines, Taken and Tijd. */
class StatsTest {
    private val zone = ZoneId.of("Europe/Brussels")

    // Wednesday 16 December 2026, 10:00.
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0)
    private val nowMs = ms(now)
    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private fun at(d: Int, h: Int = 9, m: Int = 0) = ms(LocalDateTime.of(2026, 12, d, h, m))
    private val projects = listOf(Project("a", "A", "#039BE5"), Project("b", "B", "#F4511E"))
    private val week = Stats.window(StatsPeriod(StatsKind.WEEK), now, 1)

    private fun task(id: String, kind: SourceKind, project: String, done: Boolean = true, doneAt: Long? = null, deadline: String? = null, edited: String? = null) =
        Task(id, kind, "", project, "s", id, statusGroup = if (done) "complete" else "to_do", deadline = deadline, doneAt = doneAt, edited = edited)

    @Test
    fun takenDateFilterPicksThePeriod() {
        assertEquals(StatsPeriod(StatsKind.DAY), Stats.taskPeriod(TaskDateFilter(range = TaskDateRange.TODAY)))
        assertEquals(StatsPeriod(StatsKind.MONTH), Stats.taskPeriod(TaskDateFilter(range = TaskDateRange.THIS_MONTH)))
        val a = LocalDate.of(2026, 12, 1)
        val b = LocalDate.of(2026, 12, 10)
        assertEquals(StatsPeriod(StatsKind.CUSTOM, a, b), Stats.taskPeriod(TaskDateFilter(range = TaskDateRange.CUSTOM, from = b, to = a)))
        assertEquals(StatsPeriod(StatsKind.WEEK), Stats.taskPeriod(TaskDateFilter(range = TaskDateRange.OVERDUE)))
        assertEquals(StatsPeriod(StatsKind.WEEK), Stats.taskPeriod(TaskDateFilter()))
    }

    @Test
    fun routinesPeriodIsNeverAlways() {
        assertEquals(TimePeriod.Kind.WEEK, Stats.routinesPeriod(TimePeriod(TimePeriod.Kind.ALL)).kind)
        assertEquals(TimePeriod.Kind.MONTH, Stats.routinesPeriod(TimePeriod(TimePeriod.Kind.MONTH)).kind)
    }

    @Test
    fun thisWeekAgainstLastWeekUpToTheSameMoment() {
        assertEquals(LocalDate.of(2026, 12, 14).atStartOfDay(), week.from)
        assertEquals(LocalDate.of(2026, 12, 21).atStartOfDay(), week.to)
        assertEquals(LocalDate.of(2026, 12, 7).atStartOfDay(), week.prevFrom)
        assertEquals(LocalDateTime.of(2026, 12, 9, 10, 0), week.prevTo)
        assertEquals(week.prevFrom, Stats.since(week))
    }

    @Test
    fun monthDayAndAlways() {
        val m = Stats.window(StatsPeriod(StatsKind.MONTH), now, 1)
        assertEquals(LocalDate.of(2026, 11, 1).atStartOfDay(), m.prevFrom)
        assertEquals(LocalDateTime.of(2026, 11, 16, 10, 0), m.prevTo)
        val d = Stats.window(StatsPeriod(StatsKind.DAY), now, 1)
        assertEquals(LocalDate.of(2026, 12, 16).atStartOfDay(), d.from)
        assertEquals(LocalDate.of(2026, 12, 15).atStartOfDay(), d.prevFrom)
        val all = Stats.window(StatsPeriod(StatsKind.ALL), now, 1)
        assertNull(all.prevFrom)
        assertEquals(all.from, Stats.since(all))
    }

    @Test
    fun pastCustomPeriodAgainstAsManyDaysBefore() {
        val c = Stats.window(StatsPeriod(StatsKind.CUSTOM, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10)), now, 1)
        assertEquals(LocalDate.of(2026, 11, 21).atStartOfDay(), c.prevFrom)
        assertEquals(LocalDate.of(2026, 12, 1).atStartOfDay(), c.prevTo)
    }

    @Test
    fun moreThanFivePartsFoldIntoOther() {
        val out = Stats.fold(listOf(1L, 7, 3, 9, 2, 5).mapIndexed { i, v -> StatsPart("p$i", v) })
        assertEquals(Stats.MAX, out.size)
        assertEquals(listOf(9L, 7, 5, 3), out.take(4).map { it.value })
        assertEquals(StatsPart(Stats.OTHER, 3, keys = listOf("p4", "p0")), out[4])
        assertEquals(listOf(StatsPart("y", 2)), Stats.fold(listOf(StatsPart("x", 0), StatsPart("y", 2))))
    }

    @Test
    fun pickOneShowsOnlyThatPartThenAllAgain() {
        val ids = listOf("a", "b", "c")
        assertEquals(listOf("b", "c"), Stats.pickOne(ids, emptySet(), "a"))
        assertEquals(emptyList<String>(), Stats.pickOne(ids, setOf("b", "c"), "a"))
        assertEquals(listOf("a", "c"), Stats.pickOne(ids, setOf("b", "c"), "b"))
    }

    @Test
    fun timeThisWeekInvoicedPerProject() {
        val entries = listOf(
            TimeEntry("1", "a", "", at(14, 9), at(14, 11), invoiced = true),
            TimeEntry("2", "b", "", at(15, 9), at(15, 10)),
            TimeEntry("3", "zz", "", at(16, 8), at(16, 8, 30)),
            TimeEntry("4", "a", "", at(8, 9), at(8, 12)), // last week, before Wednesday 10:00
            TimeEntry("5", "a", "", at(11, 9), at(11, 12)), // last Friday: after that moment
            TimeEntry("6", "a", "", at(16, 9, 30), null, running = true),
        )
        val s = Stats.time(entries, projects, week, nowMs, zone)
        assertEquals(120L + 60 + 30 + 30, s.value)
        assertEquals(180L, s.prev)
        assertEquals(120L, s.invoiced)
        assertEquals(listOf(StatsPart("a", 150), StatsPart("b", 60), StatsPart("", 30)), s.parts)
        assertNull(Stats.time(entries, projects, Stats.window(StatsPeriod(StatsKind.ALL), now, 1), nowMs, zone).prev)
    }

    @Test
    fun doneAtAndOnTime() {
        assertEquals(LocalDate.of(2026, 12, 15), Stats.doneAt(task("x", SourceKind.CLICKUP, "a", doneAt = at(15), deadline = "2026-12-20"), zone)?.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 14), Stats.doneAt(task("x", SourceKind.NOTION, "a", deadline = "2026-12-14"), zone)?.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 13), Stats.doneAt(task("x", SourceKind.NOTION, "a", edited = "2026-12-13T08:00:00.000Z"), zone)?.toLocalDate())
        assertNull(Stats.doneAt(task("x", SourceKind.NOTION, "a"), zone))
        assertEquals(true, Stats.onTime(task("x", SourceKind.CLICKUP, "a", doneAt = at(15, 22), deadline = "2026-12-15"), zone))
        assertEquals(false, Stats.onTime(task("x", SourceKind.CLICKUP, "a", doneAt = at(15), deadline = "2026-12-14"), zone))
        assertNull(Stats.onTime(task("x", SourceKind.NOTION, "a", deadline = "2026-12-14"), zone))
        assertNull(Stats.onTime(task("x", SourceKind.CLICKUP, "a", doneAt = at(15)), zone))
        assertEquals(true, Stats.onTime(task("x", SourceKind.NOTION, "a", deadline = "2026-12-14", edited = "2026-12-14T15:00:00.000Z"), zone))
        assertEquals(false, Stats.onTime(task("x", SourceKind.NOTION, "a", deadline = "2026-12-14", edited = "2026-12-16T09:00:00.000Z"), zone))
    }

    @Test
    fun takenDoneThisWeekPerProject() {
        val done = listOf(
            task("c1", SourceKind.CLICKUP, "a", doneAt = at(14), deadline = "2026-12-15"),
            task("c2", SourceKind.CLICKUP, "a", doneAt = at(15), deadline = "2026-12-14"),
            task("n1", SourceKind.NOTION, "b", deadline = "2026-12-16", edited = "2026-12-16T08:00:00.000Z"),
            task("n2", SourceKind.NOTION, "b", deadline = "2026-12-18"), // later this week: not yet
            task("n3", SourceKind.NOTION, "b", deadline = "2026-12-08"), // last week, before Wednesday 10:00
            task("n4", SourceKind.NOTION, "b", deadline = "2026-12-10"), // last Thursday: after
            task("g1", SourceKind.GTASKS, "a", doneAt = at(9, 9)),
            task("o1", SourceKind.NOTION, "a", done = false, deadline = "2026-12-15"),
            task("c1", SourceKind.CLICKUP, "a", doneAt = at(14)), // twice: once
        )
        val s = Stats.tasks(done, projects, week, nowMs, zone)
        assertEquals(3, s.value)
        assertEquals(2, s.prev)
        assertEquals(2, s.onTime)
        assertEquals(1, s.late)
        assertEquals(listOf(StatsPart("a", 2), StatsPart("b", 1)), s.parts)
    }

    @Test
    fun routinesShareDonePerCategory() {
        val pills = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00", "20:00"), category = "Medicatie"))
        val plants = Routines.normalize(Routine(id = "r2", name = "Planten", times = listOf("18:00")))
        val off = Routines.normalize(Routine(id = "r3", name = "Oud", times = listOf("07:00"), paused = true))
        fun log(r: String, day: String, time: String, state: String = "done") = RoutineLog("$r$day$time", r, day, time, state)
        val logs = listOf(
            log("r1", "2026-12-14", "08:00"), log("r1", "2026-12-14", "20:00"),
            log("r1", "2026-12-15", "08:00"),
            log("r1", "2026-12-16", "08:00"),
            log("r2", "2026-12-14", "18:00"), log("r2", "2026-12-15", "18:00", "skipped"),
            log("r1", "2026-12-07", "08:00"), log("r1", "2026-12-08", "08:00"), log("r1", "2026-12-09", "08:00"), log("r1", "2026-12-09", "20:00"),
        )
        val s = Stats.routines(listOf(pills, plants, off), logs, week, now, 1)
        // This week: pills 4 of 5 past moments (Wednesday 20:00 is still ahead), plants 1 of 1 (skipped left out).
        assertEquals(83, s.value)
        // Last week Monday-Wednesday: pills 4 of 6, plants 0 of 3.
        assertEquals(44, s.prev)
        assertEquals(listOf(StatsPart("Medicatie", 80, 5), StatsPart("", 100, 1)), s.parts)
    }

    @Test
    fun moreThanFourCategoriesFoldIntoOther() {
        fun r(id: String, cat: String) = Routines.normalize(Routine(id = id, name = id, times = listOf("08:00"), category = cat))
        val routines = listOf(r("a", "A"), r("a2", "A"), r("b", "B"), r("c", "C"), r("d", "D"), r("e", "E"))
        val logs = listOf(RoutineLog("x", "d", "2026-12-14", "08:00"))
        val s = Stats.routines(routines, logs, week, now, 1)
        assertEquals(listOf("A", "B", "C", Stats.OTHER), s.parts.map { it.key })
        // D and E: 3 days each, one done of six.
        assertEquals(StatsPart(Stats.OTHER, 17, 6, listOf("D", "E")), s.parts[3])
    }

    @Test
    fun hoursAsInTheMockups() {
        assertEquals("14:30", Stats.hm(870))
        assertEquals("0:45", Stats.hm(45))
        assertEquals("35", Stats.hoursBig(2100))
        assertEquals("1:42", Stats.hoursBig(102))
    }
}
