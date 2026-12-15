package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * The three places (docs/redesign/step4-6.md section 1): the same cases as Windows/web
 * lib/placeViews.test.js, named after the section numbers ("1_1" for "1.1": a dot can't be in a
 * test's name here). 2026-12-14 is a Monday.
 */
class PlaceViewsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun at(d: Int, h: Int, m: Int = 0) = Dates.at(LocalDate.of(2026, 12, d), h * 60 + m, zone)
    private fun iso(d: Int, h: Int) = "2026-12-%02dT%02d:00:00+01:00".format(d, h)
    private val now = at(14, 10)
    private val today = LocalDate.of(2026, 12, 14)

    private val projects = listOf(
        Project("p1", "Werk", "#3F51B5", sources = listOf(NotionSource("db", "Taken")), toggl = TogglConfig(1, "W", TogglConfig.WORKSPACE), weekGoal = 10.0),
        Project("p2", "Gezondheid", "#33B679"),
        Project("p3", "Thuis", "#E67C73", notes = NotesConfig("n")),
    )
    private val settings = PlannerSettings(projects = projects)

    private fun ev(id: String, from: Long, to: Long, project: String? = null, guests: Boolean = false, declined: Boolean = false, cal: String = "cal") = CalEvent(
        cal, id, id, start = from, end = to, projectId = project,
        attendees = if (guests || declined) listOf(Attendee("me@x", self = true, response = if (declined) "declined" else "accepted"), Attendee("you@x")) else emptyList(),
    )

    private fun task(id: String, project: String = "p1", ps: String? = null, pe: String? = null, deadline: String? = null, deadlineFull: String? = null, done: Boolean = false) = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = project, sourceKey = "notion:db",
        title = id, planProp = "Plan", ps = ps, pe = pe, deadline = deadline, deadlineFull = deadlineFull, statusGroup = if (done) "complete" else "to_do",
    )

    private val pill = Routines.normalize(Routine(id = "r1", name = "Pil", times = listOf("08:00", "20:00"), project = "Gezondheid"))
    private val sport = Routines.normalize(Routine(id = "r3", name = "Sporten", repeat = "count", count = 3, period = "week", project = "Gezondheid"))
    private fun log(routine: String, d: Int, time: String?, state: String, count: Int = 1, minutes: Int? = null) =
        RoutineLog("$routine-$d-$time-$state", routine, "2026-12-%02d".format(d), time, state, count, minutes = minutes)

    private fun running(id: String, project: String, from: Long, taskIds: List<String> = emptyList()) = TimeEntry(id, project, "", from, null, running = true, taskIds = taskIds)

    private fun today(
        events: List<CalEvent> = emptyList(),
        tasks: List<Task> = emptyList(),
        entries: List<TimeEntry> = emptyList(),
        routines: List<Routine> = emptyList(),
        logs: List<RoutineLog> = emptyList(),
        meetings: Map<String, MeetingLink> = emptyMap(),
        hidden: Set<String> = emptySet(),
        at: Long = now,
    ): PlaceViews.Today {
        val m = MembershipRules.compute(events, tasks, settings, meetings, zone, routines.map { Routines.pageKey(it.id) }.toSet())
        return PlaceViews.today(at, ScheduleInput(emptyList(), events, tasks, entries), m, routines, logs, settings, zone, hidden)
    }

    private fun label(i: PlaceViews.Item) = "${i.kind.name.lowercase()}:${i.item.key}"

    // ------------------------------------------------------------------ 1.1

    @Test fun `1_1 now - the block going on, before an ordinary event, with its tasks and its own timer`() {
        val block = ev("blk", at(14, 9), at(14, 12), project = "p1")
        val plain = ev("plain", at(14, 9, 30), at(14, 10, 30))
        val t1 = task("a", ps = iso(14, 9), pe = iso(14, 10))
        val timer = running("e1", "p1", at(14, 9, 5))
        val v = today(listOf(plain, block), listOf(t1), listOf(timer), meetings = mapOf(t1.meetingKey to MeetingLink("cal", "blk")))
        assertEquals(PlaceViews.Kind.BLOCK, v.now!!.kind)
        assertEquals("blk", v.now!!.item!!.item.event!!.id)
        assertEquals(listOf("a"), v.now!!.tasks.map { it.id })
        assertEquals(timer, v.now!!.timer)
        assertEquals(1, v.runningCount)
        assertNull(v.idle)
        // The other appointment going on is in Straks, the task in the block is not in Nog te doen.
        assertEquals(listOf("cal|plain"), v.later.map { it.item.key })
        assertEquals(emptyList<PlaceViews.Todo>(), v.todo)
    }

    @Test fun `1_1 now - two ordinary events - the one that started last, a timer of another project is not inside it`() {
        val a = ev("a", at(14, 9), at(14, 11))
        val b = ev("b", at(14, 9, 45), at(14, 10, 15), guests = true)
        val timer = running("e1", "p2", at(14, 9))
        val other = running("e2", "p1", at(14, 9, 30))
        val v = today(listOf(a, b), entries = listOf(timer, other))
        assertEquals(PlaceViews.Kind.MEETING, v.now!!.kind)
        assertEquals("b", v.now!!.item!!.item.event!!.id)
        assertNull(v.now!!.timer)
        // The newest running timer.
        assertEquals(other, v.timer)
        assertEquals(2, v.runningCount)
    }

    @Test fun `1_1 now - a timer belongs to a block through one of its tasks`() {
        val block = ev("blk", at(14, 9), at(14, 12), project = "p2")
        val t1 = task("abc", ps = iso(14, 9), pe = iso(14, 10))
        val timer = running("e1", "p1", at(14, 9, 5), taskIds = listOf("a-b-c"))
        val v = today(listOf(block), listOf(t1), listOf(timer), meetings = mapOf(t1.meetingKey to MeetingLink("cal", "blk")))
        assertEquals(timer, v.now!!.timer)
    }

    @Test fun `1_1 now - no block, a running timer alone, nothing at all - null with Hierna and two Recent chips`() {
        val timer = running("e1", "p1", at(14, 9))
        assertEquals(PlaceViews.Now(PlaceViews.Kind.TIMER, timer = timer), today(entries = listOf(timer)).now)
        val done = listOf(
            TimeEntry("d1", "p1", "Mail", at(13, 8), at(13, 9)),
            TimeEntry("d2", "p1", "mail ", at(13, 10), at(13, 11)),
            TimeEntry("d3", "p2", "", at(12, 10), at(12, 11)),
            TimeEntry("d4", "p1", "Oud", at(11, 10), at(11, 11)),
        )
        val v = today(listOf(ev("next", at(14, 13), at(14, 14))), entries = done)
        assertNull(v.now)
        assertEquals("cal|next", v.idle!!.next!!.item.key)
        // The same timer twice is one chip.
        assertEquals(listOf("d2", "d3"), v.idle!!.recent.map { it.id })
    }

    @Test fun `1_1 later - routine moments, meetings, blocks, appointments and timed tasks from now in time order, all-day events apart`() {
        val tTimed = task("t1", ps = iso(14, 15), pe = iso(14, 16))
        val tPast = task("t2", ps = iso(14, 8), pe = iso(14, 9))
        val events = listOf(
            ev("meet", at(14, 11), at(14, 12), guests = true),
            ev("blk", at(14, 13), at(14, 14), project = "p1"),
            ev("over", at(14, 8), at(14, 9)),
            CalEvent("cal", "day", "Verlof", start = at(14, 0), end = at(15, 0), allDay = true),
            ev("declined", at(14, 16), at(14, 17), declined = true),
            ev("hidden", at(14, 16), at(14, 17), cal = "off"),
        )
        val v = today(events, listOf(tTimed, tPast), routines = listOf(pill), hidden = setOf("off"))
        assertEquals(listOf("meeting:cal|meet", "block:cal|blk", "task:task:t1", "routine:routine:rt:r1:2026-12-14:1"), v.later.map(::label))
        assertEquals(listOf("day"), v.allDay.map { it.id })
        // The 08:00 pill is missed (not late, not later); the task planned at 08:00 and not done is still to do.
        assertEquals(listOf("t2"), v.todo.map { it.task?.id })
        assertEquals(emptyList<PlaceViews.LateTask>(), v.late)
    }

    @Test fun `1_1 later - a planned routine page and an Altijd moment show once, done and skipped ones not`() {
        val always = Routines.normalize(Routine(id = "r5", name = "Rekken", times = listOf("17:00"), always = true))
        val logs = listOf(log("r1", 14, "20:00", "planned", minutes = 15), log("r1", 14, "08:00", "done"))
        val v = today(routines = listOf(pill, always), logs = logs)
        assertEquals(listOf("r5 17:00 open", "r1 20:00 planned"), v.later.map { it.item.routine!!.let { m -> "${m.routine.id} ${m.time} ${m.state}" } })
    }

    @Test fun `1_1 todo - an ended block's open tasks move to Nog te doen`() {
        val block = ev("blk", at(14, 9), at(14, 12), project = "p1")
        val t1 = task("a", ps = iso(14, 9), pe = iso(14, 10))
        val v = today(listOf(block), listOf(t1), meetings = mapOf(t1.meetingKey to MeetingLink("cal", "blk")), at = at(14, 13))
        assertEquals(listOf("a"), v.todo.mapNotNull { it.task?.id })
    }

    @Test fun `1_1 todo - tasks due today or planned today without a time, count routines still behind with their count`() {
        val due = task("due", deadline = "2026-12-14")
        val wholeDay = task("whole", ps = "2026-12-14", project = "p2")
        val tomorrow = task("tom", deadline = "2026-12-15")
        val finished = task("fin", deadline = "2026-12-14", done = true)
        val water = Routines.normalize(Routine(id = "r2", name = "Water", repeat = "count", count = 2, period = "day"))
        val logs = listOf(log("r3", 14, null, "done"), log("r2", 14, null, "done", count = 2))
        val v = today(tasks = listOf(wholeDay, due, tomorrow, finished), routines = listOf(sport, water, pill.copy(paused = true)), logs = logs)
        assertEquals(listOf("due", "whole", "r3 1/3"), v.todo.map { x -> x.task?.id ?: "${x.routine!!.id} ${x.progress!!.done}/${x.progress.target}" })
        // A paused routine shows nowhere.
        assertEquals(emptyList<PlaceViews.Item>(), v.later)
    }

    @Test fun `1_1 late - deadline passed, or planned on a past day without a deadline, each with its red day, oldest first`() {
        val overdue = task("over", deadline = "2026-12-10")
        val carried = task("carry", ps = "2026-12-12")
        val timedDeadline = task("soon", deadline = "2026-12-14", deadlineFull = "2026-12-14T09:00:00+01:00")
        val plannedPastWithDeadline = task("stay", ps = "2026-12-11", deadline = "2026-12-20")
        val v = today(tasks = listOf(carried, overdue, timedDeadline, plannedPastWithDeadline))
        assertEquals(listOf("over 2026-12-10", "carry 2026-12-12", "soon 2026-12-14"), v.late.map { "${it.task.id} ${it.day}" })
        assertFalse(PlaceViews.lateTask(plannedPastWithDeadline, now, zone))
        assertEquals(emptyList<PlaceViews.Todo>(), v.todo)
    }

    // ------------------------------------------------------------------ 1.2

    @Test fun `1_2 Te plannen - one group per project in project order, then Zonder project, empty ones left out`() {
        val tasks = listOf(
            task("b", deadline = "2026-12-20"),
            task("a", deadline = "2026-12-16"),
            task("planned", ps = iso(15, 9), pe = iso(15, 10)),
            task("loose", project = "gone"),
            task("done", done = true),
        )
        val from = LocalDate.of(2026, 12, 14)
        val to = LocalDate.of(2026, 12, 21)
        val groups = PlaceViews.toPlan(now, tasks, listOf(pill, sport), emptyList(), settings, zone, from, to, minutes = mapOf("p1" to 120L))
        assertEquals(listOf("p1", "p2", null), groups.map { it.project?.id })
        // Deadline first, planned ones left out.
        assertEquals(listOf("a", "b"), groups[0].tasks.map { it.id })
        assertEquals(600L, groups[0].goal!!.goal)
        assertEquals(120L, groups[0].goal!!.tracked)
        assertEquals(listOf("r1", "r3"), groups[1].routines.map { it.routine.id })
        assertEquals(listOf("loose"), groups[2].tasks.map { it.id })
        // Also planned ones; the filter leaves a project out.
        val all = PlaceViews.toPlan(now, tasks, emptyList(), emptyList(), settings, zone, from, to, showPlanned = true, filter = PlaceViews.PlanFilter(setOf("")))
        assertEquals(listOf("p1"), all.map { it.project?.id })
        // Deadline first, then planning.
        assertEquals(listOf("a", "b", "planned"), all[0].tasks.map { it.id })
    }

    @Test fun `1_2 routines to plan - count routines short of Ingepland and Gedaan pages, fixed ones with due days without a page`() {
        val from = LocalDate.of(2026, 12, 14)
        val to = LocalDate.of(2026, 12, 21)
        val logs = listOf(log("r3", 15, "09:00", "planned"), log("r3", 14, null, "done"))
        assertEquals(PlaceViews.PlanRoutine(sport, left = 1, from = "2026-12-14"), PlaceViews.routineToPlan(sport, logs, from, to, today))
        assertNull(PlaceViews.routineToPlan(sport, logs + log("r3", 18, "07:00", "planned"), from, to, today))
        // Fixed: every due day from today on without any page (a skipped day counts as dealt with).
        val fixed = (14..19).map { d -> log("r1", d, "08:00", if (d == 16) "skipped" else "planned") }
        assertEquals(PlaceViews.PlanRoutine(pill, days = listOf("2026-12-20")), PlaceViews.routineToPlan(pill, fixed, from, to, today))
        // Altijd inplannen and paused ones: never.
        assertNull(PlaceViews.routineToPlan(pill.copy(always = true), emptyList(), from, to, today))
        assertNull(PlaceViews.routineToPlan(sport.copy(paused = true), emptyList(), from, to, today))
        // Days before today don't count.
        assertEquals(PlaceViews.PlanRoutine(pill, days = listOf("2026-12-14")), PlaceViews.routineToPlan(pill, emptyList(), LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 15), today))
        // The filter is stored on this device, Zonder project too.
        val f = PlaceViews.PlanFilter(setOf("p1", ""))
        assertEquals(f, PlaceViews.PlanFilter.decode(f.encode()))
        assertNull(PlaceViews.PlanFilter().encode())
        assertEquals(PlaceViews.PlanFilter(), PlaceViews.PlanFilter.decode(null))
    }

    // ------------------------------------------------------------------ 1.3

    @Test fun `1_3 Overzicht - totals in the app's order, one card per project with only its parts, the three rows`() {
        val tasks = listOf(task("late", deadline = "2026-12-10"), task("open"), task("home", project = "p3"), task("done", done = true))
        val entries = listOf(TimeEntry("e1", "p1", "", at(14, 8), at(14, 9)), TimeEntry("e0", "p1", "", at(7, 8), at(7, 8, 30)))
        val logs = listOf(log("r1", 14, "08:00", "done"))
        val paused = Routines.normalize(Routine(id = "r9", name = "Oud", paused = true, project = "Gezondheid"))
        val o = PlaceViews.overview(null, now, tasks, listOf(pill, paused), logs, entries, settings, zone)
        assertEquals(TimePeriod.Kind.WEEK, o.period.kind)
        assertEquals(PlaceViews.TaskPart(3, 1), o.totals.tasks)
        assertEquals(PlaceViews.TimePart(60, 30, 30), o.totals.time)
        assertEquals(1, o.totals.routines!!.done)
        assertEquals(listOf("p1", "p2", "p3"), o.cards.map { it.project.id })
        assertEquals(PlaceViews.TaskPart(2, 1), o.cards[0].tasks)
        assertNull(o.cards[0].routines)
        assertEquals(60L, o.cards[0].tracked)
        assertEquals(600L, o.cards[0].goal!!.goal)
        assertNull(o.cards[1].tasks)
        assertEquals(listOf(1, 0), listOf(o.cards[1].routines!!.done, o.cards[1].routines!!.low))
        assertNull(o.cards[1].tracked)
        assertEquals(PlaceViews.TaskPart(1, 0), o.cards[2].tasks)
        assertEquals(PlaceViews.Rows(PlaceViews.TaskPart(3, 1), 1, 1, 60), o.rows)
    }

    @Test fun `1_3 Overzicht - Maand and Aangepast, a month has no goal, without time tracking no time`() {
        val entries = listOf(TimeEntry("e1", "p1", "", at(2, 8), at(2, 10)))
        val m = PlaceViews.overview(TimePeriod(TimePeriod.Kind.MONTH), now, emptyList(), emptyList(), emptyList(), entries, settings, zone)
        assertEquals(TimePeriod.Kind.MONTH, m.period.kind)
        assertEquals(120L, m.cards[0].tracked)
        assertNull(m.cards[0].goal)
        val custom = TimePeriod(TimePeriod.Kind.CUSTOM, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5))
        assertEquals(TimePeriod.Kind.CUSTOM, PlaceViews.overview(custom, now, emptyList(), emptyList(), emptyList(), emptyList(), settings, zone).period.kind)
        // Only Week, Maand and Aangepast.
        assertEquals(TimePeriod.Kind.WEEK, PlaceViews.overview(TimePeriod(TimePeriod.Kind.ALL), now, emptyList(), emptyList(), emptyList(), emptyList(), settings, zone).period.kind)
        val none = PlaceViews.overview(null, now, emptyList(), emptyList(), emptyList(), emptyList(), PlannerSettings(projects = listOf(Project("x", "X", "#000000"))), zone)
        assertNull(none.totals.time)
        assertNull(none.rows.minutes)
        // A project with nothing has no card.
        assertTrue(none.cards.isEmpty())
    }

    // ------------------------------------------------------------------ 1.4

    @Test fun `1_4 project page - Taken, Routines, Tijd, Verslagen as it has them, the first opens first`() {
        val t = PlaceViews.Tab.entries
        assertEquals(PlaceViews.ProjectPage(listOf(t[0], t[2]), t[0]), PlaceViews.projectPage(projects[0], listOf(pill), projects))
        assertEquals(PlaceViews.ProjectPage(listOf(PlaceViews.Tab.ROUTINES), PlaceViews.Tab.ROUTINES), PlaceViews.projectPage(projects[1], listOf(pill), projects))
        assertEquals(PlaceViews.ProjectPage(listOf(PlaceViews.Tab.NOTES), PlaceViews.Tab.NOTES), PlaceViews.projectPage(projects[2], listOf(pill), projects))
        assertEquals(PlaceViews.ProjectPage(listOf(PlaceViews.Tab.TIME), PlaceViews.Tab.TIME), PlaceViews.projectPage(Project("x", "Leeg", "#000000", toggl = TogglConfig(1, "W", TogglConfig.WORKSPACE)), emptyList()))
        assertEquals(PlaceViews.ProjectPage(emptyList(), null), PlaceViews.projectPage(Project("y", "Niets", "#000000"), emptyList()))
    }
}
