package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.TaskDateFilter
import to.wim.planner.data.model.TaskDateRange
import to.wim.planner.data.model.TaskRange
import to.wim.planner.data.repo.DeviceKeys
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.model.TimePeriod

class PanelFilterTest {
    @Test
    fun `the hidden projects survive a round trip`() {
        val ids = setOf("b", "a")
        assertEquals(ids, PanelFilter.decode(PanelFilter.encode(ids)))
        assertNull(PanelFilter.encode(emptySet()))
        assertEquals(emptySet<String>(), PanelFilter.decode(null))
    }

    @Test
    fun `ticking a project shows it, unticking hides it`() {
        assertEquals(setOf("b"), PanelFilter.toggle(setOf("a", "b"), "a", true))
        assertEquals(setOf("a", "b"), PanelFilter.toggle(setOf("a"), "b", false))
    }

    @Test
    fun `the Taken widget reads every filter of Taken from the device`() {
        val dates = TaskDateFilter(range = TaskDateRange.entries.last())
        val device = mapOf(
            DeviceKeys.TASKS_HIDDEN to PanelFilter.encode(setOf("p2"))!!,
            DeviceKeys.TASKS_FILTER to Facets.encode(mapOf("status" to listOf("Bezig")))!!,
            DeviceKeys.TASKS_DATES to TaskRange.encode(dates),
            DeviceKeys.TASKS_SCOPE to PanelFilter.encodeScope(true),
        )
        val f = PanelFilter.tasks(device::get)
        assertEquals(true, f.unplanned)
        // Niet ingepland is a view choice: no filter mark.
        assertEquals(false, PanelTaskFilter(unplanned = true).active(listOf("p1")))
        assertEquals("all", PanelFilter.encodeScope(false))
        assertEquals(false, PanelFilter.scopeUnplanned("x"))
        assertEquals(setOf("p2"), f.hidden)
        assertEquals(mapOf("status" to listOf("Bezig")), f.facets)
        assertEquals(dates, f.dates)
        assertEquals(PanelTaskFilter(), PanelFilter.tasks { null })
    }

    @Test
    fun `Wissen works only while a filter is on`() {
        assertEquals(false, PanelFilter.tasksChanged(emptySet(), emptyMap(), TaskDateFilter()))
        assertEquals(true, PanelFilter.tasksChanged(setOf("p"), emptyMap(), TaskDateFilter()))
        assertEquals(true, PanelFilter.tasksChanged(emptySet(), emptyMap(), TaskDateFilter(range = TaskDateRange.TODAY)))
        assertEquals(true, PanelFilter.timeChanged(emptySet(), mapOf("status" to listOf("Bezig"))))
        assertEquals(false, PanelFilter.timeChanged(emptySet(), emptyMap()))
        assertEquals(false, PanelFilter.timeChanged(emptySet(), emptyMap(), TimePeriod(TimePeriod.Kind.ALL)))
        val custom = TimePeriod(TimePeriod.Kind.CUSTOM, java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 3))
        assertEquals(true, PanelFilter.timeChanged(emptySet(), emptyMap(), custom))
    }

    @Test
    fun `the calendar filter's Wissen shows every calendar and project again`() {
        val s = to.wim.planner.data.model.PlannerSettings(
            cal = mapOf("a" to to.wim.planner.data.model.CalendarPref(on = false, color = "#fff"), "b" to to.wim.planner.data.model.CalendarPref()),
            projects = listOf(to.wim.planner.data.model.Project("p", "P", "#000", hidden = true)),
        )
        assertEquals(true, PanelFilter.calendarChanged(s, listOf("a", "b")))
        val r = PanelFilter.calendarReset(s, listOf("a", "b"))
        assertEquals(false, PanelFilter.calendarChanged(r, listOf("a", "b")))
        assertEquals("#fff", r.cal["a"]?.color)
        assertEquals(false, r.projects.single().hidden)
    }
}
