package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.TaskDateField
import to.wim.planner.data.model.TaskDateFilter
import to.wim.planner.data.model.TaskDateRange
import to.wim.planner.data.model.TaskRange
import to.wim.planner.data.repo.DeviceKeys
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        val dates = TaskDateFilter(range = TaskDateRange.CUSTOM)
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
        // The bar's buttons (Deze week, Deze maand, Alle) light no filter mark and Wissen keeps them.
        val week = TaskDateFilter(range = TaskDateRange.THIS_WEEK)
        assertEquals(false, PanelFilter.tasksChanged(emptySet(), emptyMap(), week))
        assertEquals(week, PanelFilter.resetDates(week))
        assertEquals(TaskDateFilter(), PanelFilter.resetDates(TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.NEXT_WEEK)))
        assertEquals(true, PanelFilter.tasksChanged(emptySet(), emptyMap(), TaskDateFilter(TaskDateField.PLANNING)))
    }

    private val cs = to.wim.planner.data.model.PlannerSettings(
        cal = mapOf("off" to to.wim.planner.data.model.CalendarPref(on = false, color = "#fff"), "b" to to.wim.planner.data.model.CalendarPref()),
        projects = listOf(to.wim.planner.data.model.Project("p", "P", "#000", slotCal = "slot")),
    )

    private fun ev(cal: String, description: String = "") = to.wim.planner.data.model.CalEvent(cal, "e", "Iets", description = description, start = 0, end = 3_600_000)

    @Test
    fun `the calendar filter starts from the synced default and differs only when changed`() {
        val ids = listOf("off", "b")
        // A calendar switched off is left out by default; the other keys come from listDefaults.
        assertEquals(setOf("off"), PanelFilter.calendarDefault(cs, ids))
        val withRest = cs.copy(listDefaults = mapOf("drawer" to mapOf("hidden" to "p:p\nrc:Medicatie")))
        assertEquals(setOf("off", "p:p", "rc:Medicatie"), PanelFilter.calendarDefault(withRest, ids))
        // The drawer's keys don't change the calendar's filter, and the other way round.
        assertEquals(false, PanelFilter.calendarChanged(withRest, ids, setOf("off")))
        assertEquals(true, PanelFilter.drawerChanged(withRest, ids, setOf("off")))
        assertEquals(false, PanelFilter.drawerChanged(withRest, ids, setOf("p:p", "rc:Medicatie")))
        // No choice on this device: the default; a choice of its own (even an empty one) wins.
        assertEquals(setOf("off"), PanelFilter.calendarHidden(null, cs, ids))
        assertEquals(emptySet<String>(), PanelFilter.calendarHidden(emptySet(), cs, ids))
        assertEquals(false, PanelFilter.calendarChanged(cs, ids, setOf("off")))
        assertEquals(true, PanelFilter.calendarChanged(cs, ids, emptySet()))
        assertEquals(true, PanelFilter.calendarChanged(cs, ids, setOf("off", "b")))
    }

    @Test
    fun `Clear and Save as default touch only their own filter`() {
        val ids = listOf("off", "b")
        val withRest = cs.copy(listDefaults = mapOf("drawer" to mapOf("hidden" to "p:p")))
        // Clear on the calendar keeps the drawer's choice; Clear on the drawer keeps the calendars.
        assertEquals(setOf("off", "s:x"), PanelFilter.clear(withRest, ids, setOf("b", "s:x"), drawer = false))
        assertEquals(setOf("b", "p:p"), PanelFilter.clear(withRest, ids, setOf("b", "s:x"), drawer = true))
        // Both back on their default: follow the default again.
        assertEquals(null, PanelFilter.clear(withRest, ids, setOf("off", "s:x"), drawer = true))
        // Saving the calendars leaves the drawer's default; saving the drawer leaves the calendars.
        val cal = PanelFilter.saveCalendarDefault(withRest, ids, setOf("b", "s:x"))
        assertEquals(true, cal.cal["off"]?.on)
        assertEquals(false, cal.cal["b"]?.on)
        assertEquals("p:p", cal.listDefaults["drawer"]?.get("hidden"))
        val drawer = PanelFilter.saveDrawerDefault(withRest, setOf("b", "s:x"))
        assertEquals("s:x", drawer.listDefaults["drawer"]?.get("hidden"))
        assertEquals(withRest.cal, drawer.cal)
        assertEquals(null, PanelFilter.saveDrawerDefault(withRest, setOf("b")).listDefaults["drawer"])
    }

    @Test
    fun `this device's choice is stored apart from following the default`() {
        assertEquals(null, PanelFilter.decodeChoice(PanelFilter.encodeChoice(null)))
        assertEquals(emptySet<String>(), PanelFilter.decodeChoice(PanelFilter.encodeChoice(emptySet())))
        assertEquals(setOf("b", "p:x"), PanelFilter.decodeChoice(PanelFilter.encodeChoice(setOf("b", "p:x"))))
        // An old value without the mark: follow the default.
        assertEquals(null, PanelFilter.decodeChoice("b"))
    }

    @Test
    fun `the calendar's filter hides calendars, the drawer's projects and task databases`() {
        assertEquals(true, PanelFilter.calendarShown(emptySet(), ev("b")))
        assertEquals(false, PanelFilter.calendarShown(setOf("b"), ev("b")))
        // Every calendar loads: one off by default shows once the filter shows it.
        assertEquals(true, PanelFilter.calendarShown(emptySet(), ev("off")))
        val slot = ev("slot", to.wim.planner.data.model.Slots.HEADER)
        assertEquals(false, PanelFilter.calendarShown(setOf("slot"), slot))
        // A project left out of the drawer stays in the calendar.
        assertEquals(true, PanelFilter.calendarShown(setOf("p:p"), ev("b").copy(projectId = "p")))
        assertEquals(true, PanelFilter.itemShown(setOf("p:p"), "q", "src"))
        assertEquals(false, PanelFilter.itemShown(setOf("s:src"), "q", "src"))
        assertEquals(false, PanelFilter.itemShown(setOf("p:q"), "q", null))
        val view = PanelFilter.calendarView(cs, setOf("b", "slot", "p:p"))
        assertEquals(false, view.cal["b"]?.on)
        assertEquals(false, view.cal["slot"]?.on)
        assertEquals(true, view.cal["off"]?.on)
        assertEquals(null, view.cal["p:p"])
        assertEquals(null, view.projects.single().slotCal)
    }

    @Test
    fun `the calendar filter is tied to the account`() {
        assertEquals(true, DeviceKeys.accountBound(DeviceKeys.CAL_HIDDEN))
    }

    @Test
    fun `Tijd says its filters hide everything only when a filter hides something`() {
        val projects = listOf("a", "b")
        // A hidden project, a property filter or Niet gefactureerd, and no entry left: the filter state.
        assertEquals(true, PanelFilter.timeFilteredAway(false, false, setOf("a"), emptyMap(), true, projects))
        assertEquals(true, PanelFilter.timeFilteredAway(false, false, emptySet(), mapOf("Status" to listOf("Klaar")), true, projects))
        assertEquals(true, PanelFilter.timeFilteredAway(false, false, emptySet(), emptyMap(), false, projects))
        // No filter, entries left, still loading, or only a project that no longer exists hidden: not.
        assertEquals(false, PanelFilter.timeFilteredAway(false, false, emptySet(), emptyMap(), true, projects))
        assertEquals(false, PanelFilter.timeFilteredAway(true, false, setOf("a"), emptyMap(), true, projects))
        assertEquals(false, PanelFilter.timeFilteredAway(false, true, setOf("a"), emptyMap(), true, projects))
        assertEquals(false, PanelFilter.timeFilteredAway(false, false, setOf("gone"), mapOf("Status" to emptyList()), true, projects))
    }

    @Test
    fun `a routine category left out of the drawer`() {
        val hidden = PanelFilter.toggle(emptySet(), PanelFilter.routineCategoryKey(" Medicatie "), false)
        assertEquals(setOf("rc:Medicatie"), hidden)
        assertEquals(false, PanelFilter.routineShown(hidden, "Medicatie"))
        assertEquals(true, PanelFilter.routineShown(hidden, "Sport"))
        assertEquals(true, PanelFilter.routineShown(hidden, ""))
        assertEquals(false, PanelFilter.routineShown(setOf("rc:"), ""))
        // It marks the drawer's filter as changed, not the calendar's.
        assertEquals(true, PanelFilter.drawerChanged(PlannerSettings(), emptyList(), hidden))
        assertEquals(false, PanelFilter.calendarChanged(PlannerSettings(), emptyList(), hidden))
    }

    @Test
    fun `the drawer holds Taken and Routines, Tijd is its own page`() {
        assertEquals(listOf(MainTab.TASKS, MainTab.ROUTINES), MainTab.LISTS)
        assertEquals(MainTab.TASKS, MainTab.list("time"))
        assertEquals(MainTab.ROUTINES, MainTab.list("routines"))
    }

    @Test
    fun savingTheCalendarFilterMakesItEveryDevicesDefault() {
        val s = PlannerSettings(cal = mapOf("a" to CalendarPref(color = "#123456"), "off" to CalendarPref(on = false)))
        val saved = PanelFilter.saveCalendarDefault(s, listOf("a", "b", "off"), setOf("a", "rc:Medicatie"))
        assertEquals(false, saved.cal["a"]?.on)
        assertEquals("#123456", saved.cal["a"]?.color)
        assertEquals(null, saved.cal["b"])
        // Shown now, so on by default.
        assertEquals(true, saved.cal["off"]?.on)
        // The drawer's items have their own Save as default: this one leaves them alone.
        assertEquals(null, saved.listDefaults["drawer"])
        assertEquals(setOf("a"), PanelFilter.calendarDefault(saved, listOf("a", "b", "off")))
        // The default as it is: nothing changes.
        assertEquals(s, PanelFilter.saveCalendarDefault(s, listOf("a", "b", "off"), setOf("off")))
    }

    @Test
    fun `the drawer's filter offers Geen categorie when some routines have none, as on the PC`() {
        fun r(id: String, cat: String, paused: Boolean = false) = to.wim.planner.data.model.Routine(id = id, name = id, category = cat, paused = paused)
        val order = to.wim.planner.data.model.RoutineOrder()
        assertEquals(listOf("Medicatie", ""), PanelFilter.drawerCategories(listOf(r("a", "Medicatie"), r("b", "")), order))
        // Only routines without a category: no categories to pick.
        assertEquals(emptyList<String>(), PanelFilter.drawerCategories(listOf(r("b", "")), order))
        // Paused routines don't count.
        assertEquals(listOf("Medicatie"), PanelFilter.drawerCategories(listOf(r("a", "Medicatie"), r("b", "", paused = true), r("c", "Sport", paused = true)), order))
    }

    @Test
    fun `a project's chip narrows the drawer to that project`() {
        assertTrue(PanelFilter.projectChosen(null, null))
        assertTrue(PanelFilter.projectChosen(null, "a"))
        assertTrue(PanelFilter.projectChosen("a", "a"))
        assertFalse(PanelFilter.projectChosen("a", "b"))
        assertFalse(PanelFilter.projectChosen("a", null))
    }
}
