package to.wim.planner.viewmodel

import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.TaskDateField
import to.wim.planner.data.model.TaskDateFilter
import to.wim.planner.data.model.TaskDateRange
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

    /**
     * Whether Taken's date filter is set beyond the bar's buttons (Wim, 2026-12-14: the period and
     * Niet ingepland / Alle are buttons on every tab, so they light no filter mark): by planning, or
     * a period other than Deze week, Deze maand or Alle.
     */
    fun datesChanged(dates: TaskDateFilter): Boolean =
        dates.field != TaskDateField.DEADLINE || dates.range !in TaskDateRange.QUICK

    /** Whether Taken's filters differ from their start (projects, dates, properties): its Wissen button works then. */
    fun tasksChanged(hidden: Set<String>, filter: Map<String, List<String>>, dates: TaskDateFilter): Boolean =
        hidden.isNotEmpty() || Facets.on(filter) || datesChanged(dates)

    /** What Wissen leaves of Taken's date filter: the bar's period (Deze week, Deze maand, Alle), else Alle. */
    fun resetDates(dates: TaskDateFilter): TaskDateFilter =
        TaskDateFilter(range = if (dates.range in TaskDateRange.QUICK) dates.range else TaskDateRange.ANY)

    /**
     * Whether Tijd's filters differ from their start (projects, properties, a period beyond the bar's
     * buttons). Niet gefactureerd / Alle is a button on the bar like Taken's scope: no mark.
     */
    fun timeChanged(hidden: Set<String>, filter: Map<String, List<String>>, period: TimePeriod = TimePeriod()): Boolean =
        hidden.isNotEmpty() || Facets.on(filter) || TimePeriods.changed(period)

    /** Niet gefactureerd narrows Tijd's list: only where a project keeps an invoiced status at all. */
    fun invoiceScopeOn(invoicedShown: Boolean, projects: List<to.wim.planner.data.model.Project>): Boolean =
        !invoicedShown && to.wim.planner.data.model.TimeTracking.invoicingUsed(projects)

    /**
     * Whether Tijd shows "Geen registraties met deze filters." with Filter wissen (as the PC's
     * timeBoardState 'filtered'): no entry in any block, nothing loading, and a filter that hides some:
     * a hidden project that still exists ([projects]), a property filter, or Niet gefactureerd.
     */
    fun timeFilteredAway(anyEntries: Boolean, loading: Boolean, hidden: Set<String>, filter: Map<String, List<String>>, invoicedShown: Boolean, projects: List<String>): Boolean =
        !anyEntries && !loading && (hidden.any { it in projects } || Facets.on(filter) || !invoicedShown)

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
        calendarIds.any { it in hidden && inPlanner(settings, it) } || hidden.any { it.startsWith(ROUTINE_CATEGORY) }

    /**
     * "Save as default" in the calendar filter (Wim, 2026-12-16): the calendars this device hides now
     * become switched off in the synced settings, so every device and the rest of the app (event
     * forms, widgets) follow; the ones shown stay on. Routine categories are no longer filtered here.
     */
    fun saveCalendarDefault(settings: PlannerSettings, calendarIds: List<String>, hidden: Set<String>): PlannerSettings {
        val off = calendarIds.filter { it in hidden && inPlanner(settings, it) }
        if (off.isEmpty()) return settings
        return settings.copy(cal = settings.cal + off.associateWith { id -> (settings.cal[id] ?: to.wim.planner.data.model.CalendarPref()).copy(on = false) })
    }

    /**
     * A routine category left out of the calendar is kept in the same set as the calendars, as
     * "rc:<category>" ("rc:" for routines without a category). Its routines stay in the drawer and
     * in reminders (Wim, 2026-12-15: e.g. Medicatie out of the calendar).
     */
    const val ROUTINE_CATEGORY = "rc:"

    fun routineCategoryKey(category: String): String = ROUTINE_CATEGORY + category.trim()

    /** Whether the calendar shows the moments of a routine in [category]. */
    fun routineShown(hidden: Set<String>, category: String): Boolean = routineCategoryKey(category) !in hidden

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
