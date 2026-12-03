package to.wim.planner.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.TimeEntry

class DemoServerTest {
    private fun ev(id: String, start: Long, end: Long) = CalEvent("c", id, id, start = start, end = end)

    private val server = DemoServer(
        PlannerData(
            events = listOf(ev("before", 0, 10), ev("across", 5, 25), ev("inside", 12, 18), ev("after", 30, 40)),
            entries = listOf(
                TimeEntry("old", "p", "", 2, 3),
                TimeEntry("now", "p", "", 15, 16),
                TimeEntry("running", "p", "", 1, null, running = true),
            ),
        ),
    )

    @Test
    fun aLoadGetsOnlyWhatLiesInItsWindowAndTheRunningTimer() {
        val (events, _, entries) = server.load(10, 20)
        assertEquals(listOf("across", "inside"), events.map { it.id })
        assertEquals(listOf("now", "running"), entries.map { it.id })
    }

    @Test
    fun theComingDaysForTheWidgets() {
        assertEquals(listOf("after"), server.ahead(30, 50).map { it.id })
    }
}
