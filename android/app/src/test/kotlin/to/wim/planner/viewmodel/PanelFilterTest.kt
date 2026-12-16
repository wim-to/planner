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
    fun `the calendar filter has no projects, only calendars`() {
        assertEquals(false, PanelFilter.calendarChanged(cs, listOf("off", "b"), emptySet()))
        assertEquals(true, PanelFilter.calendarChanged(cs, listOf("off", "b"), setOf("b")))
    }

    @Test
    fun `a calendar off in Settings is no filter row and lights no filter mark`() {
        val noProjects = cs.copy(projects = emptyList())
        assertEquals(listOf("b", "new"), PanelFilter.filterCalendars(listOf("off", "b", "new"), noProjects) { it })
        assertEquals(false, PanelFilter.calendarChanged(noProjects, listOf("off", "b"), emptySet()))
        // Left out by the filter of an earlier time it was on: still no mark.
        assertEquals(false, PanelFilter.calendarChanged(noProjects, listOf("off", "b"), setOf("off")))
        assertEquals(true, PanelFilter.calendarChanged(noProjects, listOf("off", "b"), setOf("b")))
        // A project's time slot calendar is a filter row, also when it is off in Settings.
        val slotOff = cs.copy(projects = listOf(to.wim.planner.data.model.Project("p", "P", "#000", slotCal = "off")))
        assertEquals(listOf("off", "b"), PanelFilter.filterCalendars(listOf("off", "b"), slotOff) { it })
        assertEquals(true, PanelFilter.calendarChanged(slotOff, listOf("off", "b"), setOf("off")))
    }

    @Test
    fun `the filter hides a calendar on this device without touching Settings`() {
        assertEquals(true, PanelFilter.calendarShown(cs, emptySet(), ev("b")))
        assertEquals(false, PanelFilter.calendarShown(cs, setOf("b"), ev("b")))
        assertEquals(false, PanelFilter.calendarShown(cs, emptySet(), ev("off")))
        // The slots of a project's slot calendar show unless the filter leaves that calendar out.
        val slot = ev("slot", to.wim.planner.data.model.Slots.HEADER)
        assertEquals(true, PanelFilter.calendarShown(cs.copy(cal = cs.cal + ("slot" to to.wim.planner.data.model.CalendarPref(on = false))), emptySet(), slot))
        assertEquals(false, PanelFilter.calendarShown(cs, setOf("slot"), slot))
        val view = PanelFilter.calendarView(cs, setOf("b", "slot"))
        assertEquals(false, view.cal["b"]?.on)
        assertEquals(false, view.cal["slot"]?.on)
        assertEquals(null, view.projects.single().slotCal)
        assertEquals(cs, PanelFilter.calendarView(cs, emptySet()))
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
    fun `a routine category left out of the calendar`() {
        val hidden = PanelFilter.toggle(emptySet(), PanelFilter.routineCategoryKey(" Medicatie "), false)
        assertEquals(setOf("rc:Medicatie"), hidden)
        assertEquals(false, PanelFilter.routineShown(hidden, "Medicatie"))
        assertEquals(true, PanelFilter.routineShown(hidden, "Sport"))
        assertEquals(true, PanelFilter.routineShown(hidden, ""))
        assertEquals(false, PanelFilter.routineShown(setOf("rc:"), ""))
        // It marks the calendar's filter as changed, without any calendar left out.
        assertEquals(true, PanelFilter.calendarChanged(PlannerSettings(), emptyList(), hidden))
    }

    @Test
    fun `the drawer holds Taken and Routines, Tijd is its own page`() {
        assertEquals(listOf(MainTab.TASKS, MainTab.ROUTINES), MainTab.LISTS)
        assertEquals(MainTab.TASKS, MainTab.list("time"))
        assertEquals(MainTab.ROUTINES, MainTab.list("routines"))
    }

    @Test
    fun savingTheCalendarFilterSwitchesHiddenCalendarsOffForEveryDevice() {
        val s = PlannerSettings(cal = mapOf("a" to CalendarPref(color = "#123456"), "off" to CalendarPref(on = false)))
        val saved = PanelFilter.saveCalendarDefault(s, listOf("a", "b", "off"), setOf("a", "rc:Medicatie"))
        assertEquals(false, saved.cal["a"]?.on)
        assertEquals("#123456", saved.cal["a"]?.color)
        assertEquals(null, saved.cal["b"])
        assertEquals(false, saved.cal["off"]?.on)
        // Nothing hidden: nothing changes.
        assertEquals(s, PanelFilter.saveCalendarDefault(s, listOf("a", "b"), emptySet()))
    }
}
