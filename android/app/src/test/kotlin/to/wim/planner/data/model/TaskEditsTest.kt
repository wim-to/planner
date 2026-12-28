package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskEditsTest {
    private fun task(id: String, status: String = "Todo") =
        Task(id = id, kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "notion:db", title = id, status = status)

    private val min = 60_000L

    @Test
    fun `a delete made while a load ran keeps the task away`() {
        val edits = TaskEdits()
        edits.record(100, "a")
        val loaded = listOf(task("a"), task("b"))
        assertEquals(listOf("b"), edits.apply(loaded, startedAt = 50, now = 30 * min).map { it.id })
    }

    @Test
    fun `a load that starts just after a delete can't bring it back, a later one can`() {
        // Notion's query can still give a page that was just moved to the trash.
        val edits = TaskEdits()
        edits.record(0, "a")
        val loaded = listOf(task("a"), task("b"))
        assertEquals(listOf("b"), edits.apply(loaded, startedAt = 10_000, now = 30_000).map { it.id })
        // After that it is the service's answer: a page restored from Notion's trash comes back.
        assertEquals(listOf("a", "b"), edits.apply(loaded, startedAt = 3 * min, now = 3 * min + 5_000).map { it.id })
    }

    @Test
    fun `a change saved before the source's dates moved elsewhere doesn't lie over its load`() {
        val edits = TaskEdits()
        val was = task("a").copy(planWhere = TaskDates.PLANNER, dueWhere = TaskDates.SERVICE, dueField = "due_date", ps = "2026-12-29")
        edits.record(100, "a", was)
        val loaded = was.copy(planWhere = TaskDates.SERVICE, planField = "start_date", ps = "2026-12-30")
        assertEquals(listOf(loaded), edits.apply(listOf(loaded), startedAt = 50, now = 200))
        assertEquals(listOf(was), edits.apply(listOf(was.copy(ps = null)), startedAt = 50, now = 200))
    }

    @Test
    fun `a status ticked off here is kept over an older answer`() {
        val edits = TaskEdits()
        edits.record(100, "a", task("a", "Done"))
        val out = edits.apply(listOf(task("a"), task("b")), startedAt = 50, now = 200)
        assertEquals(listOf("Done", "Todo"), out.map { it.status })
        // A changed task the load doesn't give isn't added.
        assertEquals(listOf("b"), edits.apply(listOf(task("b")), startedAt = 50, now = 200).map { it.id })
    }

    @Test
    fun `an undo or a failed delete puts the task back`() {
        val edits = TaskEdits()
        edits.record(100, "a")
        edits.record(200, "a", task("a"))
        assertEquals(listOf("a", "b"), edits.apply(listOf(task("a"), task("b")), startedAt = 50, now = 300).map { it.id })
    }

    @Test
    fun `a task made here stays through a load that can't know it yet`() {
        val edits = TaskEdits()
        edits.record(100, "new", task("new"), made = true)
        // A load that was under way when it was made.
        assertEquals(listOf("b", "new"), edits.apply(listOf(task("b")), startedAt = 50, now = 30 * min).map { it.id })
        // One that starts just after: the service's list doesn't have it yet.
        assertEquals(listOf("b", "new"), edits.apply(listOf(task("b")), startedAt = 10_000, now = 30_000).map { it.id })
        // The list has it, renamed on the PC meanwhile: that counts.
        assertEquals(listOf("Elsewhere"), edits.apply(listOf(task("new", "Elsewhere")), startedAt = 10_000, now = 30_000).map { it.status })
        // Changed here since: once, as changed.
        edits.record(200, "new", task("new", "Doing"))
        assertEquals(listOf("Doing", "Todo"), edits.apply(listOf(task("new"), task("b")), startedAt = 10_000, now = 30_000).map { it.status })
        assertEquals(listOf("b", "new"), edits.apply(listOf(task("b")), startedAt = 10_000, now = 30_000).map { it.id })
    }

    @Test
    fun `a task made here that is gone elsewhere later is not brought back`() {
        val edits = TaskEdits()
        edits.record(0, "new", task("new"), made = true)
        // After the wait the service's answer counts: deleted or ticked off somewhere else.
        assertEquals(listOf("b"), edits.apply(listOf(task("b")), startedAt = 3 * min, now = 3 * min + 5_000).map { it.id })
        // Deleted here right after making it: gone for the loads that still list it, and never added.
        edits.record(1_000, "new")
        assertEquals(listOf("b"), edits.apply(listOf(task("new"), task("b")), startedAt = 500, now = 2_000).map { it.id })
        assertEquals(listOf("b"), edits.apply(listOf(task("b")), startedAt = 500, now = 2_000).map { it.id })
    }

    @Test
    fun `a task made offline is forgotten under its temporary id once it has a real one`() {
        val edits = TaskEdits()
        edits.record(100, "local-1", task("local-1"), made = true)
        edits.forget(setOf("local-1"))
        edits.record(200, "real", task("real"), made = true)
        assertEquals(listOf("b", "real"), edits.apply(listOf(task("b")), startedAt = 150, now = 300).map { it.id })
    }

    @Test
    fun `clear forgets every change`() {
        val edits = TaskEdits()
        edits.record(100, "a")
        edits.clear()
        assertEquals(listOf("a"), edits.apply(listOf(task("a")), startedAt = 50, now = 150).map { it.id })
    }
}
