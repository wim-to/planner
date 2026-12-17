package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.BlockMenu.Action.FIT
import to.wim.planner.data.model.BlockMenu.Action.SPLIT
import to.wim.planner.data.model.BlockMenu.Kind

class BlockMenuTest {
    @Test
    fun onlyASlotsSplitAndFit() {
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.EVENT, allDay = false, writable = true, tasks = 0))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.MEETING, allDay = false, writable = true, tasks = 2))
        assertEquals(listOf(SPLIT, FIT), BlockMenu.actions(Kind.SLOT, allDay = false, writable = true, tasks = 2))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.SLOT, allDay = false, writable = true, tasks = 0))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.SLOT, allDay = false, writable = false, tasks = 2))
        assertEquals(emptyList<BlockMenu.Action>(), BlockMenu.actions(Kind.EVENT, allDay = true, writable = true, tasks = 0))
    }

    @Test
    fun sequencePlansTasksOneAfterAnother() {
        val m = Dates.MINUTE
        val out = BlockMenu.sequence(540 * m, listOf("a", "b", "c"), mapOf("a" to 30, "c" to 45), 120)
        assertEquals(listOf(Triple("a", 540 * m, 570 * m), Triple("b", 570 * m, 610 * m), Triple("c", 610 * m, 655 * m)), out)
    }
}
