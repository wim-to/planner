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
    fun `clear forgets every change`() {
        val edits = TaskEdits()
        edits.record(100, "a")
        edits.clear()
        assertEquals(listOf("a"), edits.apply(listOf(task("a")), startedAt = 50, now = 150).map { it.id })
    }
}
