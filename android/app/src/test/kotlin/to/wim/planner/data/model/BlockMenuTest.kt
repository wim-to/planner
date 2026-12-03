package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.model.BlockMenu.Action.CLONE
import to.wim.planner.data.model.BlockMenu.Action.CONVERT
import to.wim.planner.data.model.BlockMenu.Action.FIT
import to.wim.planner.data.model.BlockMenu.Action.SPLIT
import to.wim.planner.data.model.BlockMenu.Kind

class BlockMenuTest {
    @Test
    fun onlyActionsFoundNowhereElse() {
        assertEquals(listOf(CONVERT, CLONE), BlockMenu.actions(Kind.EVENT, allDay = false, recurring = false, writable = true, tasks = 0))
        assertEquals(listOf(CLONE), BlockMenu.actions(Kind.EVENT, allDay = false, recurring = false, writable = false, tasks = 0))
        assertEquals(listOf(CLONE), BlockMenu.actions(Kind.EVENT, allDay = false, recurring = true, writable = true, tasks = 0))
        assertEquals(listOf(CLONE), BlockMenu.actions(Kind.MEETING, allDay = false, recurring = false, writable = true, tasks = 2))
        assertEquals(listOf(SPLIT, FIT), BlockMenu.actions(Kind.SLOT, allDay = false, recurring = false, writable = true, tasks = 2))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.SLOT, allDay = false, recurring = false, writable = true, tasks = 0))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.SLOT, allDay = false, recurring = false, writable = false, tasks = 2))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.EVENT, allDay = true, recurring = false, writable = true, tasks = 0))
    }

    @Test
    fun sequencePlansTasksOneAfterAnother() {
        val m = Dates.MINUTE
        val out = BlockMenu.sequence(540 * m, listOf("a", "b", "c"), mapOf("a" to 30, "c" to 45), 120)
        assertEquals(listOf(Triple("a", 540 * m, 570 * m), Triple("b", 570 * m, 610 * m), Triple("c", 610 * m, 655 * m)), out)
    }

    @Test
    fun defaultProjectIsTheOneNamedLikeTheEvent() {
        val ps = listOf(Project("1", "Alpha", "#000000"), Project("2", "Beta", "#000000"))
        assertEquals("2", BlockMenu.defaultProject(ps, " beta ")?.id)
        assertEquals("1", BlockMenu.defaultProject(ps, "Lunch")?.id)
        assertNull(BlockMenu.defaultProject(emptyList(), "x"))
    }
}
