package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTimerTest {
    private val id1 = "11111111-1111-1111-1111-111111111111"
    private val id0 = "00000000-0000-0000-0000-000000000000"
    private val compact1 = "11111111111111111111111111111111"
    private val compact0 = "00000000000000000000000000000000"
    private val now = 1_800_000_000_000L
    private val known = { id: String -> id == "p1" }

    private fun active(previous: String = "", description: String = "Meeting") = mapOf(
        "type" to "timer",
        "event" to "active",
        "entryId" to id1,
        "previousEntryId" to previous,
        "projectId" to "p1",
        "start" to "2026-11-29T08:00:00.000Z",
        "description" to description,
        "taskIds" to "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa,",
        "opdrachtIds" to "",
    )

    private fun running(id: String, start: Long, description: String = "") = TimeEntry(id, "p1", description, start, running = true)

    @Test
    fun `reads a start with the ids as the app keeps them`() {
        val e = RemoteTimer.parse(active(previous = id0)) as RemoteTimerEvent.Active
        assertEquals(compact1, e.entryId)
        assertEquals(compact0, e.previousEntryId)
        assertEquals(java.time.Instant.parse("2026-11-29T08:00:00Z").toEpochMilli(), e.start)
        assertEquals(listOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"), e.taskIds)
        assertEquals(emptyList<String>(), e.opdrachtIds)
        assertNull((RemoteTimer.parse(active()) as RemoteTimerEvent.Active).previousEntryId)
    }

    @Test
    fun `ignores other and incomplete messages`() {
        assertNull(RemoteTimer.parse(mapOf("type" to "other", "event" to "stopped", "entryId" to id1)))
        assertNull(RemoteTimer.parse(mapOf("type" to "timer", "event" to "stopped")))
        assertNull(RemoteTimer.parse(active() + ("start" to "yesterday")))
        assertNull(RemoteTimer.parse(active() + ("projectId" to "")))
        assertNull(RemoteTimer.parse(active() + ("event" to "paused")))
        assertEquals(RemoteTimerEvent.Stopped(compact1), RemoteTimer.parse(mapOf("type" to "timer", "event" to "stopped", "entryId" to id1)))
    }

    @Test
    fun `a start shows when nothing runs here`() {
        val event = RemoteTimer.parse(active())!!
        val next = RemoteTimer.apply(emptyList(), event, known, now)!!
        val run = TimeTracking.current(next)!!
        assertEquals(compact1, run.id)
        assertEquals("Meeting", run.description)
        assertNull(run.end)
    }

    @Test
    fun `an unknown project is ignored`() {
        val event = RemoteTimer.parse(active() + ("projectId" to "p9"))!!
        assertNull(RemoteTimer.apply(emptyList(), event, known, now))
    }

    @Test
    fun `a timer started here is never replaced`() {
        val own = running("cccccccccccccccccccccccccccccccc", now - 60_000)
        assertNull(RemoteTimer.apply(listOf(own), RemoteTimer.parse(active())!!, known, now))
    }

    @Test
    fun `a switch from the shown timer follows, even when the start arrives before the stop`() {
        val shown = running(compact0, now - 60_000)
        val next = RemoteTimer.apply(listOf(shown), RemoteTimer.parse(active(previous = id0))!!, known, now)!!
        assertEquals(compact1, TimeTracking.current(next)!!.id)
        val old = next.first { it.id == compact0 }
        assertEquals(false, old.running)
        assertEquals(now, old.end)
        // The late stop then changes nothing.
        assertNull(RemoteTimer.apply(next, RemoteTimerEvent.Stopped(compact0), known, now))
    }

    @Test
    fun `an edit updates the shown timer and keeps its link`() {
        val shown = running(compact1, 0, "Old").copy(url = "https://notion.so/x")
        val next = RemoteTimer.apply(listOf(shown), RemoteTimer.parse(active(description = "New"))!!, known, now)!!
        assertEquals(1, next.size)
        assertEquals("New", next.single().description)
        assertEquals("https://notion.so/x", next.single().url)
        // The same message again changes nothing.
        assertNull(RemoteTimer.apply(next, RemoteTimer.parse(active(description = "New"))!!, known, now))
    }

    @Test
    fun `a stop ends only the entry it names`() {
        val shown = running(compact1, now - 60_000)
        val next = RemoteTimer.apply(listOf(shown), RemoteTimerEvent.Stopped(compact1), known, now)!!
        assertNull(TimeTracking.current(next))
        assertTrue(next.single().end == now)
        assertNull(RemoteTimer.apply(listOf(shown), RemoteTimerEvent.Stopped(compact0), known, now))
    }

    @Test
    fun `a push about a known timer keeps its extra fields, which the push doesn't carry`() {
        val known = running(compact1, 0L, "Meeting").copy(extraValues = mapOf("Gekoppeld project" to "abc"))
        val event = RemoteTimer.parse(active(description = "Meeting, renamed"))!!
        val out = RemoteTimer.apply(listOf(known), event, this.known, now)!!
        assertEquals("Meeting, renamed", out.single().description)
        assertEquals(mapOf("Gekoppeld project" to "abc"), out.single().extraValues)
    }
}
