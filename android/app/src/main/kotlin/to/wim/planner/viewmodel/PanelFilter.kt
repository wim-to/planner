package to.wim.planner.viewmodel

import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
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

    /**
     * The calendar's filter (Wim, 2026-12-16): one set of keys left out, over every calendar of
     * every account (all of them load), the projects ("p:<id>"), the task databases ("s:<key>") and
     * the routine categories ("rc:<category>"). This device keeps its current choice until Clear
     * ([DeviceKeys.CAL_HIDDEN]; null = the default). The default is synced: a calendar switched off
     * (`cal.<id>.on`, which the rest of the app follows: forms, widgets, reminders) and the other
     * keys under `listDefaults.calendar.hidden`.
     */
    const val PROJECT = "p:"
    const val SOURCE = "s:"
    const val CALENDAR_DEFAULT = "calendar"

    fun projectKey(id: String): String = PROJECT + id

    fun sourceKey(key: String): String = SOURCE + key

    /** The default the filter starts from and Clear returns to. */
    fun calendarDefault(settings: PlannerSettings, calendarIds: Collection<String>): Set<String> =
        calendarIds.filter { settings.cal[it]?.on == false }.toSet() + decode(settings.listDefaults[CALENDAR_DEFAULT]?.get("hidden"))

    /** What the filter leaves out now: this device's own choice ([device]), else the default. */
    fun calendarHidden(device: Set<String>?, settings: PlannerSettings, calendarIds: Collection<String>): Set<String> =
        device ?: calendarDefault(settings, calendarIds)

    /** Whether the filter differs from its default (the dot on its button, Clear and Save as default). */
    fun calendarChanged(settings: PlannerSettings, calendarIds: Collection<String>, hidden: Set<String>): Boolean =
        hidden != calendarDefault(settings, calendarIds)

    /** "Save as default": [hidden] becomes every device's default ([calendarDefault]). */
    fun saveCalendarDefault(settings: PlannerSettings, calendarIds: Collection<String>, hidden: Set<String>): PlannerSettings {
        val changed = calendarIds.filter { (settings.cal[it]?.on != false) == (it in hidden) }
        val cal = settings.cal + changed.associateWith { id -> (settings.cal[id] ?: to.wim.planner.data.model.CalendarPref()).copy(on = id !in hidden) }
        val rest = encode(hidden - calendarIds.toSet())
        val defaults = if (rest == null) settings.listDefaults - CALENDAR_DEFAULT else settings.listDefaults + (CALENDAR_DEFAULT to mapOf("hidden" to rest))
        return settings.copy(cal = cal, listDefaults = defaults)
    }

    /** A device value of the filter: marked, so an empty choice differs from "follow the default". */
    fun encodeChoice(hidden: Set<String>?): String? = hidden?.let { (listOf(CHOICE) + it.sorted()).joinToString("\n") }

    fun decodeChoice(text: String?): Set<String>? = text?.takeIf { it.startsWith(CHOICE) }?.let { decode(it).minus(CHOICE) }

    private const val CHOICE = "*"

    /** Whether the calendar draws something of project [projectId] or task database [source]. */
    fun itemShown(hidden: Set<String>, projectId: String?, source: String? = null): Boolean =
        (projectId == null || projectKey(projectId) !in hidden) && (source == null || sourceKey(source) !in hidden)

    /**
     * A routine category left out of the calendar is kept in the same set as the calendars, as
     * "rc:<category>" ("rc:" for routines without a category). Its routines stay in the drawer and
     * in reminders (Wim, 2026-12-15: e.g. Medicatie out of the calendar).
     */
    const val ROUTINE_CATEGORY = "rc:"

    fun routineCategoryKey(category: String): String = ROUTINE_CATEGORY + category.trim()

    /** Whether the calendar shows the moments of a routine in [category]. */
    fun routineShown(hidden: Set<String>, category: String): Boolean = routineCategoryKey(category) !in hidden

    /** Whether the calendar shows [e]: its calendar and its project (a time slot's by [WeekGoal.slotProjectId]) not left out. */
    fun calendarShown(settings: PlannerSettings, hidden: Set<String>, e: CalEvent): Boolean =
        e.calendarId !in hidden && itemShown(hidden, to.wim.planner.data.model.WeekGoal.slotProjectId(e, settings) ?: e.projectId)

    /**
     * [settings] as the calendar views see them: a calendar is on exactly when the filter shows it,
     * and the time slots of a calendar left out are left out too.
     */
    fun calendarView(settings: PlannerSettings, hidden: Set<String>): PlannerSettings {
        val on = settings.cal.mapValues { (id, c) -> c.copy(on = id !in hidden) }
        val off = hidden.filter { it !in settings.cal && !it.startsWith(PROJECT) && !it.startsWith(SOURCE) && !it.startsWith(ROUTINE_CATEGORY) }
        return settings.copy(
            cal = on + off.map { id -> id to to.wim.planner.data.model.CalendarPref(on = false) },
            projects = settings.projects.map { if (it.slotCal != null && it.slotCal in hidden) it.copy(slotCal = null) else it },
        )
    }
}
