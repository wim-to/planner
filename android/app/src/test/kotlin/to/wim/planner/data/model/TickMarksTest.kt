package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.viewmodel.MainTab

class TickMarksTest {
    private val pills = Routine(id = "r1", name = "Pillen", times = listOf("08:00", "20:00"), category = "Medicatie")
    private val water = Routine(id = "r2", name = "Water", repeat = "count", count = 8, period = "day")

    @Test fun `a task's ring is half full while in progress and checked when done`() {
        assertEquals(0f, TickMarks.task("to_do", false).progress)
        assertEquals(0.5f, TickMarks.task("in_progress", false).progress)
        assertEquals(0.5f, TickMarks.task("custom", false).progress)
        val done = TickMarks.task("complete", true)
        assertTrue(done.done)
        assertEquals(0f, done.progress)
        // Only a picture on a widget: ticking a task off still asks first in the app.
        assertFalse(TickMarks.task("to_do", false).canTick)
    }

    @Test fun `a routine of today fills per moment and is checked when none is left`() {
        val half = TickMarks.routine(WidgetRoutine(pills, listOf(MomentState("08:00", "done"), MomentState("20:00", "open"))))
        assertEquals(0.5f, half.progress)
        assertFalse(half.done)
        assertTrue(half.canTick)
        val all = TickMarks.routine(WidgetRoutine(pills, listOf(MomentState("08:00", "done"), MomentState("20:00", "skipped")), finished = true))
        assertTrue(all.done && !all.skipped)
        assertTrue(TickMarks.routine(WidgetRoutine(pills, listOf(MomentState("08:00", "skipped")), finished = true)).skipped)
        assertFalse(all.canTick)
        val paused = TickMarks.routine(WidgetRoutine(pills.copy(paused = true), listOf(MomentState("08:00", "done"), MomentState("20:00", "open"))))
        assertFalse(paused.canTick)
        // As the phone's Routines.tickState: a paused routine is an empty ring.
        assertEquals(0f, paused.progress)
    }

    @Test fun `a counted routine fills per +1, shows the check at its target and can still go up`() {
        val t = TickMarks.routine(WidgetRoutine(water, count = CountProgress(2, 8, "2026-12-16", "2026-12-17")))
        assertEquals(0.25f, t.progress)
        assertTrue(t.count)
        val full = TickMarks.routine(WidgetRoutine(water, count = CountProgress(9, 8, "2026-12-16", "2026-12-17"), finished = true))
        assertEquals(1f, full.progress)
        assertTrue(full.done)
        assertTrue(full.canTick)
    }

    @Test fun `a planned moment is checked once done`() {
        assertTrue(TickMarks.moment("done").done)
        assertFalse(TickMarks.moment("planned").done)
        assertFalse(TickMarks.moment(null).done)
        assertFalse(TickMarks.moment("done").skipped)
        assertTrue(TickMarks.moment("skipped").skipped)
    }

    @Test fun `a routine takes its category's own colour, else its project's`() {
        val settings = PlannerSettings(
            projects = listOf(Project("p1", "Werk", "#112233"), Project("p2", "Thuis", "#445566")),
            routines = RoutinesConf(cats = mapOf("Medicatie" to RoutineCat(color = "#e67c73"))),
        )
        // The category's own colour wins over the project's (Wim, 2026-12-16).
        assertEquals("#e67c73", TickMarks.routineColor(pills.copy(projectId = "p2"), settings))
        assertEquals("#445566", TickMarks.routineColor(pills.copy(projectId = "p2", category = "Planten"), settings))
        assertEquals("#e67c73", TickMarks.routineColor(pills, settings))
        assertNull(TickMarks.routineColor(water, settings))
    }

    @Test fun `a task takes its database's own colour, else its project's`() {
        val own = SourceColors.withColor(NotionSource("db1", "Taken"), "#abcdef")
        val settings = PlannerSettings(projects = listOf(Project("p1", "Werk", "#112233", sources = listOf(own, NotionSource("db2", "Ander")))))
        fun task(source: String) = Task("t", SourceKind.NOTION, "https://x", "p1", source, "Bellen")
        assertEquals("#abcdef", TickMarks.taskColor(task("notion:db1"), settings))
        assertEquals("#112233", TickMarks.taskColor(task("notion:db2"), settings))
    }

    @Test fun `steps of a tenth`() {
        assertEquals(0, TickMarks.step(-1f))
        assertEquals(3, TickMarks.step(0.333f))
        assertEquals(10, TickMarks.step(2f))
    }

    @Test fun `every place a widget opens is one of the app's four, in the bottom bar's order`() {
        assertEquals(listOf("tab:calendar", "tab:tasks", "tab:routines", "tab:time"), PlaceTargets.ALL)
        val ids = MainTab.entries.map { it.id }.toSet()
        PlaceTargets.ALL.forEach { assertTrue(it, it.removePrefix("tab:") in ids) }
    }
}
