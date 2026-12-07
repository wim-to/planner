package to.wim.planner.viewmodel

import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.TaskDateFilter
import to.wim.planner.data.model.TaskRange
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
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
        unplanned = scopeUnplanned(get(DeviceKeys.TASKS_SCOPE)),
    )

    /** Taken's toggle as stored ("unplanned" or "all", as Windows' device.tasksScope): true for Niet ingepland. */
    fun scopeUnplanned(text: String?): Boolean = text == SCOPE_UNPLANNED

    fun encodeScope(unplanned: Boolean): String = if (unplanned) SCOPE_UNPLANNED else "all"

    private const val SCOPE_UNPLANNED = "unplanned"

    /** [ids] with [id] shown ([on]) or left out. */
    fun toggle(hidden: Set<String>, id: String, on: Boolean): Set<String> = if (on) hidden - id else hidden + id

    /** Whether Taken's filters differ from their start (projects, dates, properties): its Wissen button works then. */
    fun tasksChanged(hidden: Set<String>, filter: Map<String, List<String>>, dates: TaskDateFilter): Boolean =
        hidden.isNotEmpty() || Facets.on(filter) || dates != TaskDateFilter()

    /** Whether Tijd's filters differ from their start (projects, properties). */
    fun timeChanged(hidden: Set<String>, filter: Map<String, List<String>>, period: TimePeriod = TimePeriod()): Boolean =
        hidden.isNotEmpty() || Facets.on(filter) || TimePeriods.changed(period)

    /**
     * The calendars the calendar's filter offers (Wim, 2026-12-07, #171): only the ones switched
     * on in Settings › Agenda's. What is off there is not part of Planner and has no filter row.
     */
    fun <T> filterCalendars(calendars: List<T>, settings: PlannerSettings, id: (T) -> String): List<T> =
        calendars.filter { settings.cal[id(it)]?.on != false }

    /**
     * Whether the calendar filter leaves out a calendar of [calendarIds] ([hidden]: this device's
     * own filter, see [DeviceKeys.CAL_HIDDEN]) or a project.
     */
    fun calendarChanged(settings: PlannerSettings, calendarIds: List<String>, hidden: Set<String>): Boolean =
        calendarIds.any { it in hidden && settings.cal[it]?.on != false } || settings.projects.any { it.hidden }

    /** The calendar filter back at its start: every project shown (the calendars: an empty [DeviceKeys.CAL_HIDDEN]). */
    fun calendarReset(settings: PlannerSettings): PlannerSettings = settings.copy(
        projects = settings.projects.map { if (it.hidden) it.copy(hidden = false) else it },
    )

    /** Whether the calendar shows an event of [calendarId]: on in Settings and not left out by the filter; the slot calendar always. */
    fun calendarShown(settings: PlannerSettings, hidden: Set<String>, calendarId: String): Boolean =
        calendarId == settings.slotCal || (settings.cal[calendarId]?.on != false && calendarId !in hidden)

    /** [settings] as the calendar views see them: the calendars left out by the filter count as off. */
    fun calendarView(settings: PlannerSettings, hidden: Set<String>): PlannerSettings =
        if (hidden.isEmpty()) settings else settings.copy(
            cal = settings.cal + hidden.filter { it != settings.slotCal }.map { id -> id to (settings.cal[id] ?: to.wim.planner.data.model.CalendarPref()).copy(on = false) },
        )
}
