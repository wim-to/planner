package to.wim.planner.ui.dialogs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.model.Plan

class PlanEditTest {
    private val nine = Plan(9 * 3_600_000L, 10 * 3_600_000L, false)
    private val ten = Plan(10 * 3_600_000L, 11 * 3_600_000L, false)

    @Test
    fun `untouched fields never plan a task`() {
        assertNull(PlanEdit.pending(null, nine, touched = false))
        assertNull(PlanEdit.pending(nine, ten, touched = false))
    }

    @Test
    fun `a changed planning is saved`() {
        assertEquals(ten, PlanEdit.pending(nine, ten, touched = true))
        assertEquals(nine, PlanEdit.pending(null, nine, touched = true))
        assertEquals(nine.copy(allDay = true), PlanEdit.pending(nine, nine.copy(allDay = true), touched = true))
    }

    @Test
    fun `fields set back to the task's planning change nothing`() {
        assertNull(PlanEdit.pending(nine, nine.copy(), touched = true))
    }

    @Test
    fun `an end before the start is not saved`() {
        assertNull(PlanEdit.pending(nine, Plan(nine.end, nine.start, false), touched = true))
        assertNull(PlanEdit.pending(null, Plan(nine.start, nine.start, false), touched = true))
    }
}
