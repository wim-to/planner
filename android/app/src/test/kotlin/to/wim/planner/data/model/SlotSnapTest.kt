package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlotSnapTest {
    private val m = Dates.MINUTE
    private fun task(id: String, p: String, s: Int, e: Int) = SlotSnap.Item("task:$id", s * m, e * m, p, slot = false, taskId = id)
    private val items = listOf(
        task("a", "p1", 780, 840),
        task("b", "p2", 780, 840),
        task("c", "p1", 1020, 1080),
        SlotSnap.Item("slot", 600 * m, 660 * m, "p1", slot = true),
    )

    private fun at(s: Int, e: Int, self: String? = null) = SlotSnap.target(items, "p1", s * m, e * m, self)?.key

    @Test
    fun onlyTheSameProjectWhereItIsDropped() {
        assertEquals("task:a", at(800, 860))
        assertEquals("task:a", at(840, 900)) // touches its end
        assertEquals("task:a", at(720, 780)) // touches its start
        assertNull(at(900, 960)) // another project's task doesn't count, nothing else there
        assertEquals("task:c", at(1000, 1060))
        assertEquals("slot", at(630, 690))
        assertNull(at(800, 860, self = "a"))
        assertNull(SlotSnap.target(items, "p3", 780 * m, 840 * m, null))
        assertNull(SlotSnap.target(items, null, 780 * m, 840 * m, null))
    }

    @Test
    fun mostOverlapWins() {
        val two = listOf(task("x", "p1", 600, 660), task("y", "p1", 650, 760))
        assertEquals("task:y", SlotSnap.target(two, "p1", 655 * m, 715 * m, null)?.key)
    }

    @Test
    fun mergedStartsAtTheEarlierAndLastsBoth() {
        assertEquals(540 * m to 690 * m, SlotSnap.merged(630 * m to 60 * m, 540 * m to 90 * m))
    }
}

class SlotLengthsTest {
    private val m = Dates.MINUTE
    private val settings = PlannerSettings()

    @Test
    fun descriptionKeepsEachTasksOwnLength() {
        val a = "https://www.notion.so/a-" + "1".repeat(32)
        val d = Slots.format("Klantwerk", listOf("Offerte" to a, "Mail" to "https://app.clickup.com/t/abc"), listOf(45, null))
        org.junit.Assert.assertTrue(d.contains("1. Offerte (45 min)\n"))
        org.junit.Assert.assertTrue(d.contains("2. Mail\n"))
        val info = Slots.parse(d, "", settings)
        assertEquals(listOf("1".repeat(32), "cu:abc"), info.taskIds)
        assertEquals(mapOf("1".repeat(32) to 45), info.minutes)
    }

    @Test
    fun leavingKeepsTheLengthAndOneLeftDissolves() {
        val start = 540 * m
        val r = Slots.afterLeave(start, 690 * m, listOf("a", "b", "c"), mapOf("a" to 60, "b" to 45, "c" to 45), "b")
        assertEquals(690 * m, r.end)
        assertNull(r.dissolve)
        val two = Slots.afterLeave(start, r.end, r.ids, mapOf("a" to 60, "c" to 45), "a")
        assertEquals(690 * m, two.end)
        assertEquals("c" to 45, two.dissolve)
        // Unknown length: the remaining task takes the slot's length.
        assertEquals("b" to 150, Slots.afterLeave(start, 690 * m, listOf("a", "b"), emptyMap(), "a").dissolve)
    }

    @Test
    fun nearestGoogleColour() {
        assertEquals("11", to.wim.planner.data.api.GoogleCalendarClient.nearestColor("#D50000"))
        assertEquals("7", to.wim.planner.data.api.GoogleCalendarClient.nearestColor("#2D7FF9"))
        assertNull(to.wim.planner.data.api.GoogleCalendarClient.nearestColor("nope"))
    }

    @Test
    fun aSlotIsMatchedByItsProjectIdNotByAName() {
        // Two projects may share a name: only the slot of the task's own project takes it.
        val slots = listOf(
            SlotSnap.Item("other", 600 * m, 660 * m, "p2", slot = true),
            SlotSnap.Item("mine", 600 * m, 660 * m, "p1", slot = true),
            SlotSnap.Item("unknown", 600 * m, 660 * m, null, slot = true),
        )
        assertEquals("mine", SlotSnap.target(slots, "p1", 610 * m, 670 * m, null)?.key)
        assertNull(SlotSnap.target(slots.filter { it.key != "mine" }, "p1", 610 * m, 670 * m, null))
    }

    @Test
    fun `a slot with only a completed task left stays (audit 2026-12-23, round 9)`() {
        assertEquals("b" to 30, Slots.afterLeave(0, 60 * m, listOf("a", "b"), mapOf("b" to 30), "a").dissolve)
        assertEquals(null, Slots.afterLeave(0, 60 * m, listOf("a", "b"), mapOf("b" to 30), "a", done = setOf("b")).dissolve)
    }
}
