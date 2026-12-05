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
        )
        val f = PanelFilter.tasks(device::get)
        assertEquals(setOf("p2"), f.hidden)
        assertEquals(mapOf("status" to listOf("Bezig")), f.facets)
        assertEquals(dates, f.dates)
        assertEquals(PanelTaskFilter(), PanelFilter.tasks { null })
    }
}
