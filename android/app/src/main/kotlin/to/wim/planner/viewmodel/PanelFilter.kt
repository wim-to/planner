package to.wim.planner.viewmodel

import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.TaskRange
import to.wim.planner.data.repo.DeviceKeys

/**
 * Taken's and Tijd's own project filters (Wim, 2026-12-02: the menu filters the calendar, each
 * panel has its own). Kept on this device only. Plain, so it is unit tested.
 */
object PanelFilter {
    fun encode(ids: Set<String>): String? = ids.sorted().joinToString("\n").ifEmpty { null }

    fun decode(text: String?): Set<String> = text?.split("\n")?.filter { it.isNotBlank() }?.toSet().orEmpty()

    /**
     * Every filter of Taken as this device keeps it ([get] reads a device value): the projects left
     * out, the property filters and the date filter. The Taken widget follows it (Wim, 2026-12-05).
     */
    fun tasks(get: (String) -> String?): PanelTaskFilter = PanelTaskFilter(
        decode(get(DeviceKeys.TASKS_HIDDEN)),
        Facets.decode(get(DeviceKeys.TASKS_FILTER)),
        TaskRange.decode(get(DeviceKeys.TASKS_DATES)),
    )

    /** [ids] with [id] shown ([on]) or left out. */
    fun toggle(hidden: Set<String>, id: String, on: Boolean): Set<String> = if (on) hidden - id else hidden + id
}
