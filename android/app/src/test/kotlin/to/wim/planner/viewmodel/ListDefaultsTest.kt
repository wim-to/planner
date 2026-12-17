package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.TimeGrouping
import to.wim.planner.data.model.TimePeriod

class ListDefaultsTest {
    private val fresh = ViewState()

    @Test
    fun `a fresh device shows every list's factory default`() {
        ListDefaults.TABS.forEach { tab -> assertFalse(tab.name, ListDefaults.differs(tab, fresh, PlannerSettings())) }
    }

    @Test
    fun `changing the period or grouping differs from the default, saving makes it the default`() {
        val v = fresh.copy(timePeriod = TimePeriod(TimePeriod.Kind.LAST_WEEK), timeGroup = TimeGrouping.PROJECT)
        assertTrue(ListDefaults.differs(MainTab.TIME, v, PlannerSettings()))
        val saved = PlannerSettings(listDefaults = mapOf("time" to ListDefaults.snapshot(MainTab.TIME, v)))
        assertFalse(ListDefaults.differs(MainTab.TIME, v, saved))
        // The other lists keep their own default.
        assertFalse(ListDefaults.differs(MainTab.TASKS, v, saved))
        // Reset goes back to the saved default, not the factory one.
        val back = ListDefaults.apply(MainTab.TIME, fresh, ListDefaults.default(MainTab.TIME, saved))
        assertEquals(TimeGrouping.PROJECT, back.timeGroup)
        assertEquals(TimePeriod.Kind.LAST_WEEK, back.timePeriod.kind)
    }

    @Test
    fun `a snapshot reads back the same choices`() {
        val v = fresh.copy(tasksGroup = TasksGroup.PROJECT, tasksHidden = setOf("p1"), tasksUnplanned = true, routinesByCategory = true, routinesUnplanned = true, timeInvoiced = false)
        ListDefaults.TABS.forEach { tab ->
            val back = ListDefaults.apply(tab, fresh, ListDefaults.snapshot(tab, v))
            assertEquals(tab.name, ListDefaults.snapshot(tab, v), ListDefaults.snapshot(tab, back))
        }
    }

    @Test
    fun `the defaults are kept in the synced settings`() {
        val s = PlannerSettings(listDefaults = mapOf("tasks" to mapOf("group" to "project", "unplanned" to "1")))
        assertEquals(s.listDefaults, SettingsCodec.decode(SettingsCodec.encode(s)).listDefaults)
        // Not written until a default was saved.
        assertFalse(SettingsCodec.encode(PlannerSettings()).containsKey("listDefaults"))
    }

    @Test
    fun `a new user's lists show all time, grouped by time, and Routines' period is not part of its default`() {
        // Wim, 2026-12-17: every list starts on Alle, grouped by date (Taken), moment (Routines) or day (Tijd).
        assertEquals(mapOf("period" to "all", "group" to "date"), ListDefaults.default(MainTab.TIME, PlannerSettings()))
        val tasks = ListDefaults.apply(MainTab.TASKS, fresh, ListDefaults.default(MainTab.TASKS, PlannerSettings()))
        assertEquals(TasksGroup.DEADLINE, tasks.tasksGroup)
        assertEquals(to.wim.planner.data.model.TaskDateRange.ANY, tasks.tasksDates.range)
        assertEquals(emptyMap<String, String>(), ListDefaults.default(MainTab.ROUTINES, PlannerSettings()))
        assertFalse(ListDefaults.differs(MainTab.ROUTINES, fresh.copy(routinesPeriod = TimePeriod(TimePeriod.Kind.MONTH)), PlannerSettings()))
        // The summaries' own filters are no part of a list's default either (Wim, 2026-12-17).
        assertFalse(ListDefaults.differs(MainTab.TASKS, fresh.copy(tasksStats = to.wim.planner.data.model.StatsFilter(hidden = setOf("p1"))), PlannerSettings()))
    }
}
