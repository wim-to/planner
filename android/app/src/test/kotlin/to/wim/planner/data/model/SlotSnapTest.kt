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
