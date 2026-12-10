package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventTimerTest {
    private val time = TimeConfig("t", "Naam", "Datum", "Status", "Bezig", "Klaar")
    private val projects = listOf(
        Project("a", "Alpha", "#000000", time = time),
        Project("b", "Beta", "#000000"),
        Project("t", "Toggl", "#000000", toggl = TogglConfig(1, "W", TogglConfig.WORKSPACE)),
    )

    private fun ev(projectId: String? = null, type: String = "default", title: String = "Overleg") =
        CalEvent("c", "e", title, start = 0, end = 1, projectId = projectId, eventType = type)

    private fun task(id: String, projectId: String, title: String = id, done: Boolean = false, kind: SourceKind = SourceKind.NOTION) =
        Task(id, kind, "https://notion.so/$id", projectId, "notion:db", title, statusGroup = if (done) "complete" else "to_do")

    @Test
    fun `an event with a project that tracks time starts a timer with its title`() {
        assertEquals(EventTimer.Start("a", "Overleg", null), EventTimer.of(ev("a"), false, null, emptyList(), projects))
        assertEquals("t", EventTimer.of(ev("t"), false, null, emptyList(), projects)?.projectId)
    }

    @Test
    fun `no timer without a project, or for a project without time tracking`() {
        assertNull(EventTimer.of(ev(), false, null, emptyList(), projects))
        assertNull(EventTimer.of(ev("b"), false, null, emptyList(), projects))
        assertNull(EventTimer.of(ev("gone"), false, null, emptyList(), projects))
    }

    @Test
    fun `the first open Notion task of the project among the linked tasks is linked`() {
        val tasks = listOf(task("1", "b"), task("2", "a", done = true), task("3", "a", "Mine"))
        val r = EventTimer.of(ev("a"), false, null, tasks, projects)
        assertEquals("3", r?.task?.id)
        assertEquals("Overleg", r?.description)
    }

    @Test
    fun `an event without its own project takes the project of its first linked task that tracks time`() {
        val tasks = listOf(task("1", "b"), task("2", "a"))
        val r = EventTimer.of(ev(), false, null, tasks, projects)
        assertEquals("a", r?.projectId)
        assertEquals("2", r?.task?.id)
        assertNull(EventTimer.of(ev(), false, null, listOf(task("9", "a", done = true)), projects))
    }

    @Test
    fun `a slot uses its project and its first open task as the description`() {
        val tasks = listOf(task("1", "a", "First", done = true), task("2", "a", "Second"))
        assertEquals(EventTimer.Start("a", "Second", tasks[1]), EventTimer.of(ev(title = "Alpha"), true, "a", tasks, projects))
        assertEquals(EventTimer.Start("a", "", null), EventTimer.of(ev(title = "Alpha"), true, "a", emptyList(), projects))
        assertNull(EventTimer.of(ev(title = "Beta"), true, "b", emptyList(), projects))
    }

    @Test
    fun `a Toggl project links no task`() {
        assertNull(EventTimer.of(ev("t"), false, null, listOf(task("1", "t")), projects)?.task)
    }

    @Test
    fun `out of office and a working location never start a timer, focus time does`() {
        assertNull(EventTimer.of(ev("a", StatusEvents.AWAY), false, null, emptyList(), projects))
        assertNull(EventTimer.of(ev("a", StatusEvents.WORK_LOCATION), false, null, emptyList(), projects))
        assertEquals("a", EventTimer.of(ev("a", StatusEvents.FOCUS), false, null, emptyList(), projects)?.projectId)
    }
}
