package to.wim.planner.viewmodel

import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Slots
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

    /** Whether Tijd's filters differ from their start (projects, properties, an Aangepast period, invoiced entries left out). */
    fun timeChanged(hidden: Set<String>, filter: Map<String, List<String>>, period: TimePeriod = TimePeriod(), showInvoiced: Boolean = true): Boolean =
        hidden.isNotEmpty() || Facets.on(filter) || TimePeriods.changed(period) || !showInvoiced

    /** Whether a calendar is part of Planner: on in Settings › Agenda's, or a project's time slot calendar. */
    private fun inPlanner(settings: PlannerSettings, id: String) = settings.cal[id]?.on != false || id in settings.plannerCalendars

    /**
     * The calendars the calendar's filter offers (Wim, 2026-12-07, #171): the ones switched on in
     * Settings › Agenda's and the projects' time slot calendars (Wim, 2026-12-08: slots are
     * filtered by their calendar, the filter has no projects). What else is off there is not part
     * of Planner and has no filter row.
     */
    fun <T> filterCalendars(calendars: List<T>, settings: PlannerSettings, id: (T) -> String): List<T> =
        calendars.filter { inPlanner(settings, id(it)) }

    /**
     * Whether the calendar filter leaves out a calendar of [calendarIds] ([hidden]: this device's
     * own filter, see [DeviceKeys.CAL_HIDDEN]).
     */
    fun calendarChanged(settings: PlannerSettings, calendarIds: List<String>, hidden: Set<String>): Boolean =
        calendarIds.any { it in hidden && inPlanner(settings, it) }

    /**
     * Whether the calendar shows [e]: not left out by the filter, and on in Settings or a time slot
     * in a project's slot calendar (shown even when that calendar is off in Settings).
     */
    fun calendarShown(settings: PlannerSettings, hidden: Set<String>, e: CalEvent): Boolean =
        e.calendarId !in hidden && (settings.cal[e.calendarId]?.on != false || Slots.isSlot(e, settings))

    /**
     * [settings] as the calendar views see them: the calendars left out by the filter count as off,
     * and their time slots as left out too.
     */
    fun calendarView(settings: PlannerSettings, hidden: Set<String>): PlannerSettings =
        if (hidden.isEmpty()) settings else settings.copy(
            cal = settings.cal + hidden.map { id -> id to (settings.cal[id] ?: to.wim.planner.data.model.CalendarPref()).copy(on = false) },
            projects = settings.projects.map { if (it.slotCal != null && it.slotCal in hidden) it.copy(slotCal = null) else it },
        )
}
