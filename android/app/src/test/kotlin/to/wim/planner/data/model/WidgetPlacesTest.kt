package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The place widgets (docs/redesign/desktop-watch-widgets.md section 3), picked out of PlaceViews. 2026-12-14 is a Monday. */
class WidgetPlacesTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun at(d: Int, h: Int, m: Int = 0) = Dates.at(LocalDate.of(2026, 12, d), h * 60 + m, zone)
    private fun iso(d: Int, h: Int) = "2026-12-%02dT%02d:00:00+01:00".format(d, h)
    private val now = at(14, 10)

    private val work = Project("p1", "Werk", "#3F51B5", sources = listOf(NotionSource("db", "Taken")), toggl = TogglConfig(1, "W", TogglConfig.WORKSPACE), weekGoal = 10.0)
    private val health = Project("p2", "Gezondheid", "#33B679")
    private val home = Project("p3", "Thuis", "#E67C73", sources = listOf(NotionSource("db3", "Thuis")))
    private val projects = listOf(work, health, home)
    private val settings = PlannerSettings(projects = projects)

    private fun task(id: String, project: String = "p1", ps: String? = null, pe: String? = null, deadline: String? = null) = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = project, sourceKey = "notion:db",
        title = id, planProp = "Plan", ps = ps, pe = pe, deadline = deadline, statusGroup = "to_do",
    )

    private val pill = Routines.normalize(Routine(id = "r1", name = "Pil", times = listOf("20:00"), project = "Gezondheid"))
    private val sport = Routines.normalize(Routine(id = "r3", name = "Sporten", repeat = "count", count = 3, period = "week", project = "Gezondheid"))
    private val dishes = Routines.normalize(Routine(id = "r4", name = "Afwas", times = listOf("19:00"), project = "Thuis"))
    private val loose = Routines.normalize(Routine(id = "r5", name = "Lezen", times = listOf("21:00")))

    private fun rows(vararg rs: Routine) = rs.map { WidgetRoutine(it) }

    @Test fun `routines group per project in the project order, without a heading for one project`() {
        val groups = WidgetPlaces.routineGroups(rows(loose, dishes, pill, sport), projects)
        assertEquals(listOf("p2", "p3", null), groups.map { it.first?.id })
        assertEquals(listOf("Pil", "Sporten"), groups[0].second.map { it.routine.name })
        // All of one project: one group, no heading.
        val one = WidgetPlaces.routineGroups(rows(pill, sport), projects)
        assertEquals(1, one.size)
        assertNull(one[0].first)
        assertTrue(WidgetPlaces.routineGroups(emptyList(), projects).isEmpty())
    }

    private fun today(tasks: List<Task>, routines: List<Routine> = emptyList(), entries: List<TimeEntry> = emptyList(), events: List<CalEvent> = emptyList()): PlaceViews.Today {
        val m = MembershipRules.compute(events, tasks, settings, emptyMap(), zone, routines.map { Routines.pageKey(it.id) }.toSet())
        return PlaceViews.today(now, ScheduleInput(emptyList(), events, tasks, entries), m, routines, emptyList(), settings, zone)
    }

    @Test fun `the project widget shows the project's tasks of today, its late ones and its routines`() {
        val timed = task("om14", ps = iso(14, 14), pe = iso(14, 15))
        val due = task("vandaag", deadline = "2026-12-14")
        val late = task("laat", deadline = "2026-12-10")
        val other = task("thuis", project = "p3", deadline = "2026-12-14")
        val t = today(listOf(timed, due, late, other))
        val goal = GoalRow(600, 120, 480, 60, 420, GoalRow.State.OPEN, 0, 0.2f, 0.1f)
        val d = WidgetPlaces.projectToday(work, t, rows(pill, dishes), projects, goal)
        assertEquals(listOf("om14", "vandaag"), d.tasks.map { it.id })
        assertEquals(listOf("laat"), d.late.map { it.task.id })
        assertTrue(d.routines.isEmpty())
        assertTrue(d.tracks)
        assertEquals(goal, d.goal)
        assertEquals(NewKind.TASK, d.plus)
        assertFalse(d.empty)
    }

    @Test fun `a project with only routines - no timer, its routines, and + makes a routine`() {
        val t = today(emptyList(), listOf(pill, sport))
        val d = WidgetPlaces.projectToday(health, t, rows(pill, sport, dishes), projects, goal = null, allRoutines = listOf(pill, sport))
        assertFalse(d.tracks)
        assertNull(d.goal)
        assertEquals(listOf("Pil", "Sporten"), d.routines.map { it.routine.name })
        assertEquals(NewKind.ROUTINE, d.plus)
        // A project without time tracking never shows a goal, even when one is handed over.
        val g = GoalRow(600, 0, 600, null, null, GoalRow.State.OPEN, 0, 0f, 0f)
        assertNull(WidgetPlaces.projectToday(home, t, emptyList(), projects, g).goal)
        assertTrue(WidgetPlaces.projectToday(home, t, emptyList(), projects).empty)
    }

    @Test fun `the small overview adds the weekly goals and counts routines and late tasks`() {
        val o = PlaceViews.Overview(
            TimePeriod(TimePeriod.Kind.WEEK),
            Stats.window(TimePeriod(TimePeriod.Kind.WEEK), java.time.LocalDateTime.of(2026, 12, 14, 10, 0), 1),
            PlaceViews.Totals(PlaceViews.TaskPart(5, 2), PlaceViews.RoutinePart(14, 16, 87, 2), PlaceViews.TimePart(390, null, null)),
            listOf(
                PlaceViews.Card(work, null, null, 390, GoalRow(1200, 390, 810, null, null, GoalRow.State.OPEN, 0, 0.3f, 0f)),
                PlaceViews.Card(home, null, null, 0, GoalRow(300, 0, 300, null, null, GoalRow.State.OPEN, 0, 0f, 0f)),
                PlaceViews.Card(health, null, PlaceViews.RoutinePart(14, 16, 87, 2), null, null),
            ),
            PlaceViews.Rows(PlaceViews.TaskPart(5, 2), 3, 0, 390),
        )
        val c = WidgetPlaces.compact(o)
        assertEquals(390L, c.tracked)
        assertEquals(1500L, c.goal)
        assertEquals(14, c.routinesDone)
        assertEquals(16, c.routinesDue)
        assertEquals(2, c.late)
        // Without goals or routines those are left out.
        val bare = WidgetPlaces.compact(o.copy(cards = emptyList(), totals = o.totals.copy(routines = null, time = null)))
        assertNull(bare.goal)
        assertNull(bare.routinesDue)
        assertNull(bare.tracked)
    }

    @Test fun `the now widget names the block its timer runs in`() {
        val block = CalEvent("cal", "blk", "Klant Delta", start = at(14, 9), end = at(14, 12), projectId = "p1")
        val timer = TimeEntry("e1", "p1", "", at(14, 9, 5), null, running = true)
        assertEquals("Klant Delta", WidgetPlaces.blockName(today(emptyList(), entries = listOf(timer), events = listOf(block))))
        // The block without a timer in it, or a timer on its own: no name.
        assertNull(WidgetPlaces.blockName(today(emptyList(), events = listOf(block))))
        assertNull(WidgetPlaces.blockName(today(emptyList(), entries = listOf(timer))))
    }
}
