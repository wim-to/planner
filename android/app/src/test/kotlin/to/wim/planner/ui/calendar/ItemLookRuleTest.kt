package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An appointment, a time slot, a planned task and a routine moment look alike in every calendar view: filled,
 * without a line (Wim, 2026-12-30: the outline of tasks and routines was too harsh). Every view draws them with [itemLook].
 */
class ItemLookRuleTest {
    // Unit tests run in the app module's folder.
    private fun read(name: String) = File("src/main/kotlin/to/wim/planner/ui/calendar/$name").readText()

    @Test
    fun `month, planning, day grid and routine chips fill every item`() {
        for ((file, uses) in mapOf("MonthView.kt" to 1, "ScheduleView.kt" to 1, "TimeGrid.kt" to 4, "RoutineCalendar.kt" to 2)) {
            assertEquals("$file draws an item without itemLook", uses, Regex("""\.itemLook\((blockFill|fill)""").findAll(read(file)).count())
        }
    }

    @Test
    fun `the look has no line`() {
        assertFalse(read("ItemLook.kt").contains("border("))
        assertFalse(read("RoutineCalendar.kt").contains(".border("))
    }

    @Test
    fun `a task in a narrow column keeps its icon`() {
        assertTrue(read("TimeGrid.kt").contains("NarrowTitle(Icons.Outlined.TaskAlt"))
    }
}
