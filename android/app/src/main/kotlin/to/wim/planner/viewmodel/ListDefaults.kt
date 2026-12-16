package to.wim.planner.viewmodel

import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.RoutinesFilter
import to.wim.planner.data.model.TaskRange
import to.wim.planner.data.model.TimeGrouping
import to.wim.planner.data.model.TimePeriods

/**
 * "Save as default" on Tasks, Routines and Time (Wim, 2026-12-16). What a tab shows now (grouping
 * and filter, the list's period in it; not the summary's period) stays on this device, also after a restart, until Reset. Save as default
 * keeps it in the synced settings (`listDefaults`), so every device opens with it and Reset returns
 * to it. A default is written as the same texts the device keeps, per tab.
 */
object ListDefaults {
    val TABS = listOf(MainTab.TASKS, MainTab.ROUTINES, MainTab.TIME)

    /** What [tab] shows in [v], as texts (a missing key: the factory choice). */
    fun snapshot(tab: MainTab, v: ViewState): Map<String, String> = buildMap {
        fun add(k: String, s: String?) { if (!s.isNullOrEmpty()) put(k, s) }
        when (tab) {
            MainTab.TASKS -> {
                add("hidden", PanelFilter.encode(v.tasksHidden))
                add("filter", Facets.encode(v.tasksFilter))
                add("dates", TaskRange.encode(v.tasksDates))
                add("group", v.tasksGroup.id)
                if (v.tasksUnplanned) add("unplanned", "1")
            }
            MainTab.ROUTINES -> {
                // Routines' period is only the summary's (Wim, 2026-12-16): not part of the list's default.
                add("filter", v.routinesFilter.encode())
                if (v.routinesByCategory) add("group", "category")
                if (v.routinesUnplanned) add("unplanned", "1")
            }
            MainTab.TIME -> {
                add("hidden", PanelFilter.encode(v.timeHidden))
                add("filter", Facets.encode(v.timeFilter))
                add("period", TimePeriods.encode(v.timePeriod))
                add("group", v.timeGroup.id)
                if (!v.timeInvoiced) add("invoiced", "0")
            }
            MainTab.CALENDAR -> Unit
        }
    }

    /** [v] with [tab] set to [m] (a snapshot, or empty for the factory choice). */
    fun apply(tab: MainTab, v: ViewState, m: Map<String, String>): ViewState = when (tab) {
        MainTab.TASKS -> v.copy(
            tasksHidden = PanelFilter.decode(m["hidden"]),
            tasksFilter = Facets.decode(m["filter"]),
            tasksDates = TaskRange.decode(m["dates"]),
            tasksGroup = TasksGroup.of(m["group"]),
            tasksUnplanned = m["unplanned"] == "1",
        )
        MainTab.ROUTINES -> v.copy(
            routinesFilter = RoutinesFilter.decode(m["filter"]),
            routinesByCategory = m["group"] == "category",
            routinesUnplanned = m["unplanned"] == "1",
        )
        MainTab.TIME -> v.copy(
            timeHidden = PanelFilter.decode(m["hidden"]),
            timeFilter = Facets.decode(m["filter"]),
            timePeriod = TimePeriods.decodeList(m["period"]),
            timeGroup = TimeGrouping.of(m["group"]),
            timeInvoiced = m["invoiced"] != "0",
        )
        MainTab.CALENDAR -> v
    }

    /** The default of [tab]: the saved one, else the factory choice (as the texts a fresh device would keep). */
    fun default(tab: MainTab, settings: PlannerSettings): Map<String, String> =
        settings.listDefaults[tab.id] ?: snapshot(tab, apply(tab, ViewState(), emptyMap()))

    /** Whether [tab] shows something else than its default (the dot on its filter button; Reset is enabled). */
    fun differs(tab: MainTab, v: ViewState, settings: PlannerSettings): Boolean =
        snapshot(tab, v) != snapshot(tab, apply(tab, v, default(tab, settings)))
}
