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
     * Two filters kept in one set of keys left out on this device ([DeviceKeys.CAL_HIDDEN]; null =
     * the defaults), until each one's Clear. The calendar's filter (Wim, 2026-12-16): the calendars
     * of every account (all of them load); its default is `cal.<id>.on`, which the rest of the app
     * follows (forms, widgets, reminders). The drawer's filter under the calendar (Wim, 2026-12-16,
     * second round): the projects ("p:<id>"), the task databases ("s:<key>") and the routine
     * categories ("rc:<category>"), only in the drawer; its default is `listDefaults.drawer.hidden`.
     */
    const val PROJECT = "p:"
    const val SOURCE = "s:"
    const val DRAWER_DEFAULT = "drawer"

    fun projectKey(id: String): String = PROJECT + id

    fun sourceKey(key: String): String = SOURCE + key

    /** Whether [key] belongs to the drawer's filter (a project, task database or routine category), not a calendar. */
    fun drawerKey(key: String): Boolean = key.startsWith(PROJECT) || key.startsWith(SOURCE) || key.startsWith(ROUTINE_CATEGORY)

    fun calendarPart(hidden: Set<String>): Set<String> = hidden.filterNot(::drawerKey).toSet()

    fun drawerPart(hidden: Set<String>): Set<String> = hidden.filter(::drawerKey).toSet()

    /** Both defaults together: the calendars switched off and the drawer's saved keys. */
    fun calendarDefault(settings: PlannerSettings, calendarIds: Collection<String>): Set<String> =
        calendarIds.filter { settings.cal[it]?.on == false }.toSet() + decode(settings.listDefaults[DRAWER_DEFAULT]?.get("hidden")).filter(::drawerKey)

    /** What the filters leave out now: this device's own choice ([device]), else the defaults. */
    fun calendarHidden(device: Set<String>?, settings: PlannerSettings, calendarIds: Collection<String>): Set<String> =
        device ?: calendarDefault(settings, calendarIds)

    /** Whether the calendar's filter differs from its default (the dot on its button, Clear and Save as default). */
    fun calendarChanged(settings: PlannerSettings, calendarIds: Collection<String>, hidden: Set<String>): Boolean =
        calendarPart(hidden) != calendarPart(calendarDefault(settings, calendarIds))

    /** Whether the drawer's filter differs from its default. */
    fun drawerChanged(settings: PlannerSettings, calendarIds: Collection<String>, hidden: Set<String>): Boolean =
        drawerPart(hidden) != drawerPart(calendarDefault(settings, calendarIds))

    /** Clear on one filter: its part back to the default, the other's kept; null when both are the default again. */
    fun clear(settings: PlannerSettings, calendarIds: Collection<String>, hidden: Set<String>, drawer: Boolean): Set<String>? {
        val def = calendarDefault(settings, calendarIds)
        val next = if (drawer) calendarPart(hidden) + drawerPart(def) else calendarPart(def) + drawerPart(hidden)
        return if (next == def) null else next
    }

    /** The calendar's "Save as default": its calendars become every device's (`cal.<id>.on`). */
    fun saveCalendarDefault(settings: PlannerSettings, calendarIds: Collection<String>, hidden: Set<String>): PlannerSettings {
        val changed = calendarIds.filter { (settings.cal[it]?.on != false) == (it in hidden) }
        val cal = settings.cal + changed.associateWith { id -> (settings.cal[id] ?: to.wim.planner.data.model.CalendarPref()).copy(on = id !in hidden) }
        return settings.copy(cal = cal)
    }

    /** The drawer's "Save as default": its keys become every device's (`listDefaults.drawer.hidden`). */
    fun saveDrawerDefault(settings: PlannerSettings, hidden: Set<String>): PlannerSettings {
        val rest = encode(drawerPart(hidden))
        val defaults = if (rest == null) settings.listDefaults - DRAWER_DEFAULT else settings.listDefaults + (DRAWER_DEFAULT to mapOf("hidden" to rest))
        return settings.copy(listDefaults = defaults)
    }

    /** A device value of the filter: marked, so an empty choice differs from "follow the default". */
    fun encodeChoice(hidden: Set<String>?): String? = hidden?.let { (listOf(CHOICE) + it.sorted()).joinToString("\n") }

    fun decodeChoice(text: String?): Set<String>? = text?.takeIf { it.startsWith(CHOICE) }?.let { decode(it).minus(CHOICE) }

    private const val CHOICE = "*"

    /** Whether the drawer lists something of project [projectId] or task database [source]. */
    fun itemShown(hidden: Set<String>, projectId: String?, source: String? = null): Boolean =
        (projectId == null || projectKey(projectId) !in hidden) && (source == null || sourceKey(source) !in hidden)

    /** Whether something of [projectId] shows while the drawer is narrowed to the project [only] with its chip (null: not narrowed). */
    fun projectChosen(only: String?, projectId: String?): Boolean = only == null || projectId == only

    /** A routine category left out of the drawer: "rc:<category>" ("rc:" for routines without a category). */
    const val ROUTINE_CATEGORY = "rc:"

    fun routineCategoryKey(category: String): String = ROUTINE_CATEGORY + category.trim()

    /**
     * The routine categories the drawer's filter offers: those of the routines that aren't paused, in
     * the user's [order], then "" (Geen categorie) when some have none; nothing without a named one.
     * Windows: DrawerFilterPanel in CalendarFilter.jsx.
     */
    fun drawerCategories(routines: List<to.wim.planner.data.model.Routine>, order: to.wim.planner.data.model.RoutineOrder): List<String> {
        val live = routines.filter { !it.paused }
        val named = to.wim.planner.data.model.Routines.categories(live, order)
        return if (named.isNotEmpty() && live.any { it.category.isBlank() }) named + "" else named
    }

    /** Whether the drawer lists the routines in [category]. */
    fun routineShown(hidden: Set<String>, category: String): Boolean = routineCategoryKey(category) !in hidden

    /** Whether the calendar shows [e]: only its calendar counts (the drawer's keys stay in the drawer). */
    fun calendarShown(hidden: Set<String>, e: CalEvent): Boolean = e.calendarId !in hidden

    /**
     * [settings] as the calendar views see them: a calendar is on exactly when the filter shows it,
     * and the time slots of a calendar left out are left out too.
     */
    fun calendarView(settings: PlannerSettings, hidden: Set<String>): PlannerSettings {
        val on = settings.cal.mapValues { (id, c) -> c.copy(on = id !in hidden) }
        val off = hidden.filter { it !in settings.cal && !drawerKey(it) }
        return settings.copy(
            cal = on + off.map { id -> id to to.wim.planner.data.model.CalendarPref(on = false) },
            projects = settings.projects.map { if (it.slotCal != null && it.slotCal in hidden) it.copy(slotCal = null) else it },
        )
    }
}
