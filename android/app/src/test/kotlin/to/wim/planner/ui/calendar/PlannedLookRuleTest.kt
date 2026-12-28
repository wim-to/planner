package to.wim.planner.ui.calendar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A planned task or routine moment looks the same in every calendar view (Wim, 2026-12-18: the
 * month filled them while Dag and Week drew them outlined): every view draws it with [plannedLook].
 * The list has no blocks: there the bar before the row is outlined instead of filled.
 */
class PlannedLookRuleTest {
    // Unit tests run in the app module's folder.
    private fun read(name: String) = File("src/main/kotlin/to/wim/planner/ui/calendar/$name").readText()

    @Test
    fun `month, day grid and routine chips use the planned look`() {
        for (file in listOf("MonthView.kt", "TimeGrid.kt", "RoutineCalendar.kt")) {
            assertTrue("$file draws a planned task or routine without plannedLook", read(file).contains(".plannedLook("))
        }
    }

    @Test
    fun `the list outlines the bar of a task and of a routine`() {
        assertTrue(read("ScheduleView.kt").contains("outlined = a.task != null"))
        assertTrue(read("RoutineCalendar.kt").contains("outlined = true"))
    }

    @Test
    fun `the month no longer fills a routine moment`() {
        assertFalse(read("MonthView.kt").contains("filled = true"))
        assertFalse(read("RoutineCalendar.kt").contains("filled: Boolean"))
    }

    @Test
    fun `a planning row of a routine is not filled`() {
        val code = read("RoutineCalendar.kt")
        val row = code.substring(code.indexOf("fun RoutineScheduleRow"), code.indexOf("fun RoutinePlanList"))
        assertFalse(row.contains("blockFill("))
    }
}
