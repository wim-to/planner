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
    fun `a running timer of a hidden project stays, its stopped entries don't`() {
        val s = WidgetScope().withProject("p2", false)
        val running = TimeEntry("e1", "p2", "x", start = 0, running = true)
        assertEquals(listOf("e1"), s.entries(listOf(running, TimeEntry("e2", "p2", "y", start = 0, end = 1))).map { it.id })
    }

    @Test
    fun `the key is per widget`() {
        assertEquals("widget_42", WidgetScope.key(42))
    }

    @Test
    fun `hidden routine categories, also none, survive a round trip and filter the Routines widget`() {
        val s = WidgetScope().withCategory("Medicatie", false).withCategory("", false)
        assertEquals(s, WidgetScope.decode(s.encode()))
        // Without categories the stored text stays as before.
        assertEquals("\n", WidgetScope().encode())
        val list = listOf(Routine(id = "a", category = "Medicatie"), Routine(id = "b"), Routine(id = "c", category = "Planten"))
        assertEquals(listOf("c"), s.routines(list).map { it.id })
    }

    @Test
    fun `hidden routine categories also leave the planned routines out of the calendar widgets`() {
        val list = listOf(Routine(id = "a", category = "Medicatie"), Routine(id = "b"))
        val st = to.wim.planner.data.repo.RoutinesState(list = list, loaded = true)
        assertEquals(st, WidgetScope().routines(st))
        assertEquals(listOf("b"), WidgetScope().withCategory("Medicatie", false).routines(st).list.map { it.id })
        assertEquals(true, WidgetScope().withCategory("Medicatie", false).routines(st).loaded)
    }

    @Test
    fun `a hidden project also hides its routines, a routine without a project stays`() {
        val list = listOf(Routine(id = "a", projectId = "p1"), Routine(id = "b", projectId = "p2"), Routine(id = "c"))
        assertEquals(listOf("b", "c"), WidgetScope().withProject("p1", false).routines(list).map { it.id })
        val both = WidgetScope().withProject("p1", false).withCategory("Planten", false)
        assertEquals(listOf("b", "c"), both.routines(list + Routine(id = "d", projectId = "p2", category = "Planten")).map { it.id })
    }
}
