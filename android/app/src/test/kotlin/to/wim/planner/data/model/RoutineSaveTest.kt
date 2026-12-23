package to.wim.planner.data.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RoutineSaveTest {
    private val r = Routine(id = "r1", name = "Vitamines")
    private val m = CalMoment("rt:l1", "2026-12-15", r, "08:00", "planned", null)
    private val day = LocalDate.of(2026, 12, 16)

    @Test
    fun `the steps run as on the PC - name, state, then the moments`() {
        val changes = listOf(
            RoutinePlanChange("move", m, PlanFields(day, 9 * 60, 9 * 60 + 30), free = true),
            RoutinePlanChange("plan", null, PlanFields(day, null, null)),
            RoutinePlanChange("unplan", m),
        )
        val named = r.copy(name = "Vitamine D")
        val moved = m.copy(routine = named)
        val steps = RoutineSave.steps(r, " Vitamine D ", m, "open", "done", changes)
        assertEquals(
            listOf(
                RoutineSave.Step.Rename(r.copy(name = "Vitamine D"), r),
                RoutineSave.Step.State(named, moved, "done"),
                RoutineSave.Step.Move(named, moved, day, "09:00", 30, true),
                RoutineSave.Step.Plan(named, day, null, null, false),
                RoutineSave.Step.Unplan(m),
            ),
            steps,
        )
        // A tick taken back keeps the name it had, for its undo.
        assertEquals(RoutineSave.Step.State(r, m, "open"), RoutineSave.steps(r, "Vitamine D", m, "done", "open", emptyList()).last())
    }

    @Test
    fun `nothing changed, nothing to run`() {
        assertEquals(emptyList<RoutineSave.Step>(), RoutineSave.steps(r, "Vitamines", null, "open", "open", emptyList()))
        // An empty title keeps the name.
        assertEquals(emptyList<RoutineSave.Step>(), RoutineSave.steps(r, "  ", null, "open", "open", emptyList()))
    }

    @Test
    fun `the steps stop at the first that fails`() = runBlocking {
        val ran = mutableListOf<Int>()
        val done = RoutineSave.inOrder(listOf(1, 2, 3, 4)) { ran += it; it != 2 }
        assertEquals(1, done)
        assertEquals(listOf(1, 2), ran)
        assertEquals(3, RoutineSave.inOrder(listOf(1, 2, 3)) { true })
    }

    @Test
    fun `a moment ending at or before its start can't be saved`() {
        val ok = RoutinePlanRow("a", null, PlanFields(day, 8 * 60, 9 * 60), false)
        val noEnd = RoutinePlanRow("b", null, PlanFields(day, 8 * 60, null), false)
        val bad = RoutinePlanRow("c", null, PlanFields(day, 9 * 60, 9 * 60), false)
        assertTrue(RoutineSave.plansValid(listOf(ok, noEnd)))
        assertFalse(RoutineSave.plansValid(listOf(ok, bad)))
    }
}
