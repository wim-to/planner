package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Reminders of the same moment combined per project or routine category (Wim, 2026-12-14). */
class ReminderCombineTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-11-28")
    private val now = Dates.at(day, 8 * 60, zone)
    private val settings = PlannerSettings(projects = listOf(Project("p1", "Werk", "#3949AB"), Project("p2", "Thuis", "#00897B")))
    private fun at(hm: String) = Dates.parse("${day}T$hm:00", zone)!!

    private fun task(id: String, ps: String, project: String = "p1") = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = project, sourceKey = "notion:db",
        title = "Taak $id", statusGroup = "to_do", planProp = "Plan", ps = ps,
    )

    private fun combine(list: List<Reminder>) = Reminders.combine(list) { id -> settings.project(id)?.name }

    @Test
    fun `tasks of one project at the same moment become one reminder`() {
        val tasks = listOf(task("a", "${day}T10:00:00+01:00"), task("b", "${day}T10:00:00+01:00"), task("c", "${day}T10:00:00+01:00", "p2"), task("d", "${day}T11:00:00+01:00"))
        val built = Reminders.build(ScheduleInput(emptyList(), emptyList(), tasks, emptyList()), settings, now, zone)
        // Tomorrow's overdue reminders of all four, at the all-day time: one per project as well.
        val late = combine(built.filter { it.kind == ReminderKind.OVERDUE })
        assertEquals(listOf(listOf("task:a", "task:b", "task:d"), listOf("task:c")), late.map { g -> if (g.combined) g.parts.map { it.target } else listOf(g.target) })
        val r = combine(built.filter { it.kind != ReminderKind.OVERDUE })
        assertEquals(3, r.size)
        val grp = r.first()
        assertTrue(grp.combined)
        assertFalse(grp.routinesGroup)
        assertEquals("Werk", grp.title)
        assertEquals("overview:tasks", grp.target)
        assertEquals(listOf("task:a", "task:b"), grp.parts.map { it.target })
        assertEquals(at("09:45"), grp.at)
        assertEquals("grp:t:${at("09:45")}:p1", grp.id)
        // Another project, and the same project at another moment, stay on their own.
        assertEquals(listOf("task:c", "task:d"), r.drop(1).map { it.target })
        assertTrue(r.drop(1).none { it.combined })
        // A shown combined reminder stands for its parts too (so none comes late on its own).
        assertEquals(listOf(grp.id, "plan:a:${day}T10:00:00+01:00", "plan:b:${day}T10:00:00+01:00"), Reminders.shownIds(grp))
    }

    @Test
    fun `one reminder alone is not combined, and events never are`() {
        val one = Reminder("plan:a", 1000, ReminderKind.PLANNING, "A", 1000, false, "task:a", group = "p1")
        val ev1 = Reminder("ev:1", 1000, ReminderKind.EVENT, "E1", 1000, false, "event:1")
        val ev2 = Reminder("ev:2", 1000, ReminderKind.EVENT, "E2", 1000, false, "event:2")
        assertEquals(listOf(one, ev1, ev2), combine(listOf(one, ev1, ev2)))
    }

    private fun routine(id: String, project: String = "") = Routines.normalize(Routine(id = id, name = "R $id", project = project, times = listOf("08:00")))
    private fun due(r: Routine, suffix: String = "0", time: String = "08:00", supply: Boolean = false, count: Boolean = false) =
        Routines.Due("rt:${r.id}:$day:$time:${if (supply) "s" else if (count) "c" else suffix}", at(time), r, day.toString(), time, count = count, supply = supply)

    @Test
    fun `routines of one project at the same moment become one, count and supply reminders stay apart`() {
        val pills = listOf(routine("a", "Werk"), routine("b", "werk"), routine("c", "Werk"))
        val list = Reminders.routines(
            pills.map { due(it) } + due(routine("d", "Thuis")) + due(routine("e")) + due(routine("f")) + due(pills[0], supply = true) + due(pills[1], count = true),
            zone,
            projects = settings.projects,
        )
        val r = combine(list)
        // Grouped by the project (its name matched without case), titled with its name.
        val work = r.first { it.title == "Werk" }
        assertTrue(work.routinesGroup)
        assertEquals("place:today", work.target)
        assertEquals(3, work.parts.size)
        // Routines without a known project are one group too.
        val none = r.first { it.combined && it.title == "" }
        assertEquals(listOf("R e", "R f"), none.parts.map { it.title })
        // Thuis alone, the supply and count reminders apart.
        assertEquals(listOf("R d", "R a", "R b"), r.filter { !it.combined }.map { it.title })
        assertEquals(5, r.size)
    }

    @Test
    fun `routine notification settings leave out routines, the low supply and projects without notifications`() {
        val list = listOf(due(routine("a", "Werk")), due(routine("b", "Thuis")), due(routine("c", "Werk"), supply = true))
        assertEquals(3, Reminders.routines(list, zone, projects = settings.projects).size)
        assertTrue(Reminders.routines(list, zone, NotifySettings(routines = false)).isEmpty())
        assertEquals(listOf("R a", "R b"), Reminders.routines(list, zone, NotifySettings(routineSupply = false)).map { it.title })
        // A project's Meldingen switch covers its routines (step 3).
        val muted = settings.projects.map { if (it.id == "p1") it.copy(notify = false) else it }
        assertEquals(listOf("R b"), Reminders.routines(list, zone, projects = muted).map { it.title })
    }

    @Test
    fun `combined tasks get Alles voltooien and Morgen`() {
        assertEquals(listOf(QuickAction.COMPLETE, QuickAction.TOMORROW), QuickActions.combined(canComplete = true))
        assertEquals(listOf(QuickAction.TOMORROW), QuickActions.combined(canComplete = false))
    }
}
