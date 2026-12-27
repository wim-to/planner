package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** One list of tasks and routines; Windows: todoList.test.js. */
class TodoListTest {
    private fun t(id: String, project: String = "p1") = Task(id = id, kind = SourceKind.NOTION, url = "", projectId = project, sourceKey = "k", title = id)
    private fun r(id: String, cat: String = "", days: List<Int> = emptyList()) = Routine(id = id, name = id, category = cat, repeat = "days", days = days)
    private val p1 = Project(id = "p1", name = "Werk", color = "#039BE5", routineCats = listOf("Werk"))
    private val p2 = Project(id = "p2", name = "Huis", color = "#039BE5", routineCats = listOf("Huis"))

    @Test
    fun `by when puts routines in the group of their period`() {
        val groups = TodoList.byWhen(
            listOf(TaskGroup(DeadlineGroup.Late, listOf(t("a")), emptyList()), TaskGroup(DeadlineGroup.Today, listOf(t("b")), emptyList())),
            listOf(PlanSection("today", null, listOf(r("x"))), PlanSection("week", null, listOf(r("y"))), PlanSection("other", null, listOf(r("x"), r("z")))),
            LocalDate.of(2026, 12, 23),
        )
        assertEquals(listOf(DeadlineGroup.Late, DeadlineGroup.Today, DeadlineGroup.RestOfWeek, DeadlineGroup.Later), groups.map { it.group })
        assertEquals(listOf("x"), groups[1].routines.map { it.id })
        assertEquals(listOf("b"), groups[1].tasks.map { it.id })
        // A routine shows once, in its first section.
        assertEquals(listOf("z"), groups[3].routines.map { it.id })
    }

    @Test
    fun `a routine not due today goes under its next date, as a task with that deadline`() {
        val monthly = Routine(id = "monthly", name = "monthly", repeat = "every", every = 30, from = "2026-12-22")
        val other = listOf(r("noDays"), monthly, r("sat", days = listOf(6)), r("monThu", days = listOf(1, 4)), r("mon", days = listOf(1)))
        // The 23rd is a Wednesday.
        fun show(weekStart: Int) = TodoList.byWhen(emptyList(), listOf(PlanSection("week", null, listOf(r("sport"))), PlanSection("other", null, other)), LocalDate.of(2026, 12, 23), weekStart)
            .map { g -> "${g.group}: " + g.routines.joinToString(", ") { it.id.orEmpty() } }
        assertEquals(listOf("Tomorrow: monThu", "RestOfWeek: sport, sat", "NextWeek: mon", "NextMonth: monthly", "Later: noDays"), show(1))
        // The week starts on Saturday: that day is next week.
        assertEquals(listOf("Tomorrow: monThu", "RestOfWeek: sport", "NextWeek: sat, mon", "NextMonth: monthly", "Later: noDays"), show(6))
    }

    @Test
    fun `per project the routines go under the project of their category`() {
        val groups = TodoList.byProject(
            listOf(ProjectTasks("p1", p1, listOf(t("a"))), ProjectTasks(null, null, listOf(t("c", "gone")))),
            listOf(r("x", "Huis"), r("y", "Werk"), r("z", "Sport")),
            listOf(p1, p2),
        )
        assertEquals(listOf("p1", "p2", null), groups.map { it.projectId })
        assertEquals(listOf("y"), groups[0].routines.map { it.id })
        assertEquals(listOf("x"), groups[1].routines.map { it.id })
        assertEquals(listOf("c"), groups[2].tasks.map { it.id })
        assertEquals(listOf("z"), groups[2].routines.map { it.id })
    }
}
