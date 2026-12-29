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
    private val week = Stats.window(TimePeriod(TimePeriod.Kind.WEEK), now, 1)

    private fun task(id: String, kind: SourceKind, project: String, done: Boolean = true, doneAt: Long? = null, deadline: String? = null, edited: String? = null, ps: String? = null, pe: String? = null) =
        Task(id, kind, "", project, "s", id, statusGroup = if (done) "complete" else "to_do", deadline = deadline, doneAt = doneAt, edited = edited, ps = ps, pe = pe)

    @Test
    fun theSharedPeriodsTodayLastAndNextWeek() {
        val d = Stats.window(TimePeriod(TimePeriod.Kind.LAST_WEEK), now, 1)
        assertEquals(LocalDate.of(2026, 12, 7).atStartOfDay(), d.from)
        assertEquals(LocalDate.of(2026, 11, 30).atStartOfDay(), d.prevFrom)
        // Volgende week has nothing before it to compare with.
        val n = Stats.window(TimePeriod(TimePeriod.Kind.NEXT_WEEK), now, 1)
        assertEquals(LocalDate.of(2026, 12, 21).atStartOfDay(), n.from)
        assertNull(n.prevFrom)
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
        val m = Stats.window(TimePeriod(TimePeriod.Kind.MONTH), now, 1)
        assertEquals(LocalDate.of(2026, 11, 1).atStartOfDay(), m.prevFrom)
        assertEquals(LocalDateTime.of(2026, 11, 16, 10, 0), m.prevTo)
        val d = Stats.window(TimePeriod(TimePeriod.Kind.DAY), now, 1)
        assertEquals(LocalDate.of(2026, 12, 16).atStartOfDay(), d.from)
        assertEquals(LocalDate.of(2026, 12, 15).atStartOfDay(), d.prevFrom)
        val all = Stats.window(TimePeriod(TimePeriod.Kind.ALL), now, 1)
        assertNull(all.prevFrom)
        assertEquals(all.from, Stats.since(all))
    }

    @Test
    fun pastCustomPeriodAgainstAsManyDaysBefore() {
        val c = Stats.window(TimePeriod(TimePeriod.Kind.CUSTOM, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10)), now, 1)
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
    fun timeCountsAnEntryThatStartsJustAfterNow() {
        // A timer started after one whose end was rounded up to 10:15 starts after now (10:00), as in the list.
        val entries = listOf(TimeEntry("1", "a", "", at(16, 10, 15), at(16, 10, 30)))
        assertEquals(15L, Stats.time(entries, projects, week, nowMs, zone).value)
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
        assertNull(Stats.time(entries, projects, Stats.window(TimePeriod(TimePeriod.Kind.ALL), now, 1), nowMs, zone).prev)
    }

    @Test
    fun takenSumsUpTheListOfItsPeriod() {
        val today = now.toLocalDate()
        val open = listOf(
            task("o1", SourceKind.NOTION, "a", done = false, deadline = "2026-12-15"), // late
            task("o2", SourceKind.CLICKUP, "a", done = false, deadline = "2026-12-18", ps = "2026-12-17T09:00:00+01:00", pe = "2026-12-17T10:00:00+01:00"),
            task("o3", SourceKind.NOTION, "zz", done = false, deadline = "2026-12-19"),
        )
        val done = listOf(
            task("d1", SourceKind.NOTION, "b", deadline = "2026-12-14"),
            task("d2", SourceKind.NOTION, "b", deadline = "2026-12-01"), // not this week
            task("d1", SourceKind.NOTION, "b", deadline = "2026-12-14"), // twice: once
        )
        val week = TaskDateFilter(range = TaskDateRange.THIS_WEEK)
        val s = Stats.taskOverview(open, done, projects, week, today, 1, zone)
        assertEquals(3, s.value)
        assertEquals(1, s.done)
        assertEquals(4, s.total)
        assertEquals(1, s.late)
        assertEquals(1, s.planned)
        assertEquals(2, s.unplanned)
        assertEquals(listOf(StatsPart("a", 2), StatsPart("", 1)), s.parts)
        // Alle has no bounds: nothing done to count.
        assertNull(Stats.taskOverview(open, done, projects, TaskDateFilter(), today, 1, zone).done)
    }

    @Test
    fun takenDoneTasksAreAskedFromThePeriodsFirstDay() {
        val today = now.toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 2), Stats.taskDoneSince(TaskDateFilter(range = TaskDateRange.THIS_WEEK), today, 1))
        assertEquals(LocalDate.of(2026, 12, 1), Stats.taskDoneSince(TaskDateFilter(range = TaskDateRange.CUSTOM, from = LocalDate.of(2026, 12, 1)), today, 1))
        assertEquals(LocalDate.of(2026, 12, 2), Stats.taskDoneSince(TaskDateFilter(range = TaskDateRange.OVERDUE), today, 1))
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
        assertEquals(5, s.done)
        assertEquals(6, s.total)
        assertEquals(1, s.missed)
        assertEquals(listOf(StatsPart("Medicatie", 4, 5), StatsPart("", 1, 1)), s.parts)
    }

    @Test
    fun aCategoryWithNothingDueStillShowsAtZero() {
        val pills = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00"), category = "Medicatie"))
        // A weekly routine due later: nothing in this period yet, still a part to pick (Wim, 2026-12-16).
        val gym = Routines.normalize(Routine(id = "r2", name = "Gym", times = listOf("18:00"), category = "Sport", days = listOf(6)))
        val logs = listOf(RoutineLog("x", "r1", "2026-12-14", "08:00", "done"))
        val s = Stats.routines(listOf(pills, gym), logs, week, now, 1)
        assertEquals(listOf("Medicatie", "Sport"), s.parts.map { it.key })
        assertEquals(0L, s.parts[1].value)
    }

    @Test
    fun countRoutinesCountInTimesTheRunningPeriodToo() {
        // Twice a week, once done so far: the category reads "1 of 2", as the routine's own row.
        val sport = Routines.normalize(Routine(id = "r1", name = "Sport", repeat = "count", count = 2, period = "week", category = "Sport"))
        val logs = listOf(RoutineLog("x", "r1", "2026-12-15", "", "done"))
        val s = Stats.routines(listOf(sport), logs, week, now, 1)
        assertEquals(listOf(StatsPart("Sport", 1, 2)), s.parts)
        assertEquals(50, s.value)
        // Of the week still running nothing is missed yet; of an ended one what is left (audit 2026-12-23, round 2).
        assertEquals(0, s.missed)
        fun ended(r: Routine) = Stats.routines(listOf(r), emptyList(), Stats.window(TimePeriod(TimePeriod.Kind.LAST_WEEK), now, 1), now, 1).missed
        assertEquals(2, ended(sport))
        assertEquals(0, ended(sport.copy(created = "2026-12-12")))
    }

    @Test
    fun aPauseAndAnAddedTimeInThePeriodMissNothing() {
        val pills = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00", "20:00"), history = Routines.parseHistory("< 2026-12-15: daily 08:00\n< 2026-12-16: daily 08:00 paused")))
        val s = Stats.routines(listOf(pills), listOf(RoutineLog("x", "r1", "2026-12-14", "08:00", "done")), week, now, 1)
        assertEquals(listOf(1, 1, 0), listOf(s.done, s.total, s.missed))
        val sport = Routines.normalize(Routine(id = "s1", name = "Sport", repeat = "count", count = 2, period = "week", history = Routines.parseHistory("< 2026-12-09: count 2 week paused")))
        val last = Stats.routines(listOf(sport), listOf(RoutineLog("y", "s1", "2026-12-10", null, "done")), Stats.window(TimePeriod(TimePeriod.Kind.LAST_WEEK), now, 1), now, 1)
        assertEquals(listOf(1, 1, 0), listOf(last.done, last.total, last.missed))
    }

    @Test
    fun moreThanFiveCategoriesFoldIntoOther() {
        fun r(id: String, cat: String) = Routines.normalize(Routine(id = id, name = id, times = listOf("08:00"), category = cat))
        val routines = listOf(r("a", "A"), r("a2", "A"), r("b", "B"), r("c", "C"), r("d", "D"), r("e", "E"), r("f", "F"))
        val logs = listOf(RoutineLog("x", "d", "2026-12-14", "08:00"))
        val s = Stats.routines(routines, logs, week, now, 1)
        // By moments done, then by moments: D (1 of 3), A (0 of 6), then B, C; E and F fold into Overig.
        assertEquals(listOf("D", "A", "B", "C", Stats.OTHER), s.parts.map { it.key })
        assertEquals(StatsPart(Stats.OTHER, 0, 6, listOf("E", "F")), s.parts[4])
    }

    @Test
    fun theSummaryCountsWithItsOwnFilterNotTheList() {
        val today = now.toLocalDate()
        // Taken: the list's filter (project b hidden, Niet ingepland) does not reach the summary; its own filter does.
        val planned = task("p", SourceKind.NOTION, "a", done = false, deadline = "2026-12-18", ps = "2026-12-17T09:00:00+01:00", pe = "2026-12-17T10:00:00+01:00")
        val loose = task("l", SourceKind.NOTION, "a", done = false, deadline = "2026-12-18")
        val other = task("h", SourceKind.NOTION, "b", done = false, deadline = "2026-12-18")
        val list = PanelTaskFilter(hidden = setOf("b"), dates = TaskDateFilter(range = TaskDateRange.THIS_WEEK), unplanned = true)
        val tasks = listOf(planned, loose, other)
        assertEquals(listOf("l"), tasks.filter { TaskGrouping.inPanel(it, list, today, 1, zone) }.map { it.id })
        val weekDates = Stats.taskDates(TimePeriod(TimePeriod.Kind.WEEK), TaskDateFilter())
        val all = Stats.taskStatsFilter(StatsFilter(), weekDates)
        assertEquals(listOf("p", "l", "h"), tasks.filter { TaskGrouping.inPanel(it, all, today, 1, zone) }.map { it.id })
        val onlyA = Stats.taskStatsFilter(StatsFilter(hidden = setOf("a")), weekDates)
        assertEquals(listOf("h"), tasks.filter { TaskGrouping.inPanel(it, onlyA, today, 1, zone) }.map { it.id })
        // Counted by planning: only the planned task has a planning this week.
        val byPlanning = Stats.taskStatsFilter(StatsFilter(field = TaskDateField.PLANNING), Stats.taskDates(TimePeriod(TimePeriod.Kind.WEEK), TaskDateFilter(field = TaskDateField.PLANNING)))
        assertEquals(listOf("p"), tasks.filter { TaskGrouping.inPanel(it, byPlanning, today, 1, zone) }.map { it.id })

        // Routines: the summary's categories count, paused ones are left to the counting itself.
        val pills = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00"), category = "Medicatie"))
        val plants = Routines.normalize(Routine(id = "r2", name = "Planten", times = listOf("18:00")))
        assertEquals(listOf("r2"), Stats.routineStatsList(listOf(pills, plants), StatsFilter(hidden = setOf("Medicatie"))).map { it.id })
        assertEquals(listOf("r1", "r2"), Stats.routineStatsList(listOf(pills, plants), StatsFilter()).map { it.id })

        // Tijd: invoiced entries count too; projects the summary leaves out don't.
        val entries = listOf(
            TimeEntry("1", "a", "", at(14, 9), at(14, 11), invoiced = true),
            TimeEntry("2", "a", "", at(15, 9), at(15, 10)),
            TimeEntry("3", "b", "", at(15, 11), at(15, 12)),
        )
        val shown = Stats.timeStatsEntries(entries, StatsFilter(hidden = setOf("b"))) { emptyList() }
        assertEquals(listOf("1", "2"), shown.map { it.id })
        val s = Stats.time(shown, projects, week, nowMs, zone)
        assertEquals(180L, s.value)
        assertEquals(120L, s.invoiced)
    }

    @Test
    fun `the summary's filter is on when it leaves something out or counts another period`() {
        assertEquals(false, Stats.statsFilterOn(StatsFilter(), TimePeriod(TimePeriod.Kind.WEEK)))
        assertEquals(true, Stats.statsFilterOn(StatsFilter(), TimePeriod(TimePeriod.Kind.MONTH)))
        assertEquals(true, Stats.statsFilterOn(StatsFilter(hidden = setOf("a")), TimePeriod(TimePeriod.Kind.WEEK)))
        assertEquals(true, Stats.statsFilterOn(StatsFilter(field = TaskDateField.PLANNING), TimePeriod(TimePeriod.Kind.WEEK)))
    }

    @Test
    fun `the summary's filter is kept as text and read back`() {
        val f = StatsFilter(hidden = setOf("b", "a"), facets = mapOf(Facets.STATUS to listOf("Bezig")), field = TaskDateField.PLANNING)
        assertEquals(f.copy(hidden = setOf("a", "b")), StatsFilter.decode(f.encode()))
        assertEquals(null, StatsFilter().encode())
        assertEquals(StatsFilter(), StatsFilter.decode(null))
        assertEquals(StatsFilter(), StatsFilter.decode("not json"))
    }

    @Test
    fun `a device from before keeps its period for the summary and shows everything in the list`() {
        val old = Stats.periodsOf("month", null, TaskRange.encode(TaskDateFilter(range = TaskDateRange.THIS_WEEK)), null)
        assertEquals(TimePeriod(TimePeriod.Kind.MONTH), old.timeStats)
        assertEquals(TimePeriod(TimePeriod.Kind.ALL), old.time)
        assertEquals(TimePeriod(TimePeriod.Kind.WEEK), old.tasksStats)
        assertEquals(TaskDateRange.ANY, old.tasksDates.range)
        // A filter choice (Achterstallig) stays in the list; the summary starts at this week.
        val late = Stats.periodsOf(null, null, TaskRange.encode(TaskDateFilter(range = TaskDateRange.OVERDUE)), null)
        assertEquals(TaskDateRange.OVERDUE, late.tasksDates.range)
        assertEquals(TimePeriod(TimePeriod.Kind.WEEK), late.tasksStats)
        // A fresh device: Alle in the list, this week in the summary.
        assertEquals(StatsPeriods(TaskDateFilter(), TimePeriod(), TimePeriod(), TimePeriod(TimePeriod.Kind.ALL)), Stats.periodsOf(null, null, null, null))
        // Once split, each keeps its own.
        val split = Stats.periodsOf("lastWeek", "day", TaskRange.encode(TaskDateFilter(range = TaskDateRange.THIS_WEEK)), "month")
        assertEquals(StatsPeriods(TaskDateFilter(range = TaskDateRange.THIS_WEEK), TimePeriod(TimePeriod.Kind.MONTH), TimePeriod(TimePeriod.Kind.DAY), TimePeriod(TimePeriod.Kind.LAST_WEEK)), split)
    }

    @Test
    fun `the summary's period is one of the shared periods without Aangepast`() {
        assertEquals(TimePeriod(), TimePeriods.decodeStats(null))
        assertEquals(TimePeriod(), TimePeriods.decodeStats("custom:2026-12-01:2026-12-09"))
        assertEquals(TimePeriod(TimePeriod.Kind.ALL), TimePeriods.decodeStats("all"))
        assertEquals(TimePeriod(TimePeriod.Kind.ALL), TimePeriods.decodeList(null))
        assertEquals(TimePeriod(TimePeriod.Kind.LAST_WEEK), TimePeriods.decodeList("lastWeek"))
        val df = Stats.taskDates(TimePeriod(TimePeriod.Kind.WEEK), TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.OVERDUE))
        assertEquals(TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.THIS_WEEK), df)
    }

    @Test
    fun timeAddsUpSecondsBeforeItRounds() {
        val entries = List(4) { TimeEntry("$it", "a", "", at(16, 9) + it * 60_000, at(16, 9) + it * 60_000 + 45_000) }
        assertEquals(3L, Stats.time(entries, projects, week, nowMs, zone).value)
    }

    /** Audit 2026-12-23, round 9: ClickUp and Google tasks on the day they were done, a Notion one on its date, else its last edit. */
    @Test
    fun takenCountsADoneTaskOnTheDayItWasDone() {
        fun ms(at: String) = java.time.Instant.parse(at).toEpochMilli()
        val done = listOf(
            task("cu", SourceKind.CLICKUP, "a").copy(doneAt = ms("2026-12-16T07:00:00Z")),
            task("cuOld", SourceKind.CLICKUP, "a", deadline = "2026-12-18").copy(doneAt = ms("2026-12-10T07:00:00Z")),
            task("gt", SourceKind.GTASKS, "a").copy(doneAt = ms("2026-12-13T23:30:00Z")),
            task("gtOld", SourceKind.GTASKS, "a").copy(doneAt = ms("2026-12-13T22:30:00Z")),
            task("n", SourceKind.NOTION, "a").copy(edited = "2026-12-15T10:00:00.000Z"),
            task("nOld", SourceKind.NOTION, "a", deadline = "2026-12-08").copy(edited = "2026-12-15T10:00:00.000Z"),
        )
        val week = TaskDateFilter(range = TaskDateRange.THIS_WEEK)
        assertEquals(3, Stats.taskOverview(emptyList(), done, projects, week, now.toLocalDate(), 1, zone).done)
        assertEquals(4, Stats.taskOverview(emptyList(), done, projects, week.copy(field = TaskDateField.PLANNING), now.toLocalDate(), 1, zone).done)
    }
}
