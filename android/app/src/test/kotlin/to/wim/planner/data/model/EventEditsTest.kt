package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventEditsTest {
    private fun ev(id: String, start: Long = 0, series: String? = null, title: String = id) =
        CalEvent(calendarId = "c", id = id, title = title, start = start, end = start + 1, recurringEventId = series)

    @Test
    fun `a delete made while a load ran keeps the event away`() {
        val edits = EventEdits()
        val atStart = edits.seq
        edits.record(1, removeKey = "c|a")
        val loaded = listOf(ev("a"), ev("b"))
        assertEquals(listOf("b"), EventEdits.apply(loaded, edits.since(atStart)).map { it.id })
    }

    @Test
    fun `an edit or a new event made while a load ran is kept, a change from before is not applied again`() {
        val edits = EventEdits()
        edits.record(1, removeKey = "c|a", put = ev("a", title = "old edit"))
        val atStart = edits.seq
        edits.record(2, removeKey = "c|a", put = ev("a", title = "new title"))
        edits.record(3, put = ev("n"))
        val out = EventEdits.apply(listOf(ev("a", title = "loaded"), ev("b")), edits.since(atStart))
        assertEquals(listOf("b", "a", "n"), out.map { it.id })
        assertEquals("new title", out.first { it.id == "a" }.title)
    }

    @Test
    fun `deleting a series from one occurrence on removes the later ones only`() {
        val edits = EventEdits()
        edits.record(1, removeKey = "c|s_2", series = "c" to "s", seriesFrom = 20)
        val loaded = listOf(ev("s_1", 10, "s"), ev("s_2", 20, "s"), ev("s_3", 30, "s"), ev("x", 40))
        assertEquals(listOf("s_1", "x"), EventEdits.apply(loaded, edits.since(0)).map { it.id })
    }

    @Test
    fun `old changes are forgotten and clear empties the list`() {
        val edits = EventEdits(keepMs = 100)
        edits.record(0, removeKey = "c|a")
        edits.record(500, removeKey = "c|b")
        assertEquals(listOf("c|b"), edits.since(0).map { it.removeKey })
        edits.clear()
        assertTrue(edits.since(0).isEmpty())
    }
}
