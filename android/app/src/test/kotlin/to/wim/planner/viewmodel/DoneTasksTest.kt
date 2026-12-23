package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task

/** The tasks the summary on top of Taken counts as done (audit 2026-12-23, round 1). */
class DoneTasksTest {
    private fun task(id: String) = Task(id, SourceKind.CLICKUP, "", "p", "s", id, statusGroup = "complete")

    private fun ids(d: DoneTasks) = d.list.map { it.id }

    @Test
    fun `a task ticked off here counts until its service says so, at most ten minutes`() {
        val d = DoneTasks().with(task("a"), 1_000)
        assertEquals(listOf("b", "a"), ids(d.read(listOf(task("b")), 60_000)))
        assertEquals(listOf("a"), ids(d.read(listOf(task("a")), 60_000)))
        assertEquals(emptyList<String>(), ids(d.read(emptyList(), 1_000 + DoneTasks.JUST_DONE_MS)))
    }

    @Test
    fun `a task that is open again no longer counts, also after the next load`() {
        val d = DoneTasks().with(task("a"), 1_000).with(task("b"), 1_000).without(setOf("a", "x"))
        assertEquals(listOf("b"), ids(d))
        assertEquals(listOf("b"), ids(d.read(emptyList(), 2_000)))
    }

    @Test
    fun `another period starts with what was ticked off here`() {
        val d = DoneTasks(since = 5, list = listOf(task("old"))).with(task("a"), 1_000)
        assertEquals(listOf("a"), ids(d.startingAt(9)))
        assertEquals(listOf("old", "a"), ids(d.startingAt(5)))
    }
}
