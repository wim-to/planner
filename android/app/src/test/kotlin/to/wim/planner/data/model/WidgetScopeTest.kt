package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetScopeTest {
    private fun event(cal: String) = CalEvent(cal, "e-$cal", "E", start = 0, end = 1)

    private fun task(project: String) = Task(
        id = "t-$project", kind = SourceKind.NOTION, url = "https://www.notion.so/x", projectId = project, sourceKey = "notion:db",
        title = "T", statusGroup = "to_do", planProp = "Plan",
    )

    @Test
    fun `a widget never set up has no scope, an empty one shows everything`() {
        assertNull(WidgetScope.decode(null))
        val all = WidgetScope.decode("\n")!!
        assertEquals(WidgetScope(), all)
        assertEquals(2, all.events(listOf(event("a"), event("b"))).size)
    }

    @Test
    fun `hidden calendars and projects are left out and survive a round trip`() {
        val s = WidgetScope().withCal("b", false).withProject("p2", false).withCal("c", false).withCal("c", true)
        assertEquals(WidgetScope(setOf("b"), setOf("p2")), WidgetScope.decode(s.encode()))
        assertEquals(listOf("a"), s.events(listOf(event("a"), event("b"))).map { it.calendarId })
        assertEquals(listOf("p1"), s.tasks(listOf(task("p1"), task("p2"))).map { it.projectId })
        assertEquals(listOf("p1"), s.entries(listOf(TimeEntry("e1", "p1", "x", start = 0), TimeEntry("e2", "p2", "y", start = 0))).map { it.projectId })
    }

    @Test
    fun `the key is per widget`() {
        assertEquals("widget_42", WidgetScope.key(42))
    }

    @Test
    fun `the Routines widget follows the project choice, a stored category line of before is left out`() {
        val projects = listOf(Project("p1", "Gezondheid", "#e67c73"), Project("p2", "Huis", "#33b679"))
        val s = WidgetScope().withProject("p1", false)
        val list = listOf(Routine(id = "a", project = "gezondheid"), Routine(id = "b"), Routine(id = "c", project = "Huis"))
        assertEquals(listOf("b", "c"), s.routines(list, projects).map { it.id })
        assertEquals(WidgetScope(hiddenProjects = setOf("p1")), WidgetScope.decode("\np1\nMedicatie"))
        assertEquals("\n", WidgetScope().encode())
    }

    @Test
    fun `the Project widget keeps its one project on a fourth line`() {
        val s = WidgetScope(project = "p2")
        assertEquals(s, WidgetScope.decode(s.encode()))
        // The other widgets' choices are as before, and an old third line is no project.
        assertEquals(null, WidgetScope.decode("\np1\nMedicatie")!!.project)
        assertEquals(WidgetScope(setOf("a"), setOf("p1"), "p3"), WidgetScope.decode(WidgetScope(setOf("a"), setOf("p1"), "p3").encode()))
    }
}
