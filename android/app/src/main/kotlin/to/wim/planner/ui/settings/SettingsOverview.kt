package to.wim.planner.ui.settings

import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.NotifySettings
import to.wim.planner.data.model.Project

/** The pages of Settings; none is the list of them. */
/** [CALENDAR] is a calendar's own page inside Calendars: its colour, "Compact tonen" and its icon (Wim, 2026-12-10). */
/** [PROJECT] is a project's own page; [PROJECT_SLOTS], [PROJECT_SOURCES], [PROJECT_TIME] and [PROJECT_NOTES] its parts, each one page (Wim, 2026-12-14; notes 2026-12-15). */
enum class SettingsPage { GENERAL, ACCOUNTS, CALENDARS, CALENDAR_VIEW, SLOTS, NOTES, PROJECTS, SOURCES, TIME, ROUTINES, HEALTH, NOTIFICATIONS, DISPLAY, CLAUDE, CALENDAR, ORDER, PROJECT, PROJECT_SLOTS, PROJECT_SOURCES, PROJECT_ROUTINES, PROJECT_TIME, PROJECT_NOTES, PROJECT_ORDER, ROUTINE_ORDER }

/** What the list of settings pages says under each page's name. */
object SettingsOverview {
    /** What Planner notifies about. */
    enum class NotifyPart { EVENTS, PLANNING, DEADLINE, ROUTINES }

    private val ORDER = listOf(Service.GOOGLE, Service.NOTION, Service.CLICKUP, Service.TOGGL)

    /** The services with a connected account, in the order of the Accounts page. */
    fun connected(states: Map<Service, AccountState>, lists: Map<Service, List<AccountInfo>>): List<Service> = ORDER.filter { s ->
        states[s]?.status == AccountStatus.CONNECTED || lists[s].orEmpty().any { it.status == AccountStatus.CONNECTED }
    }

    /** How many of the calendars are shown, and how many there are. A calendar without a choice yet is shown. */
    fun calendarsShown(calendars: List<CalendarInfo>, prefs: Map<String, CalendarPref>): Pair<Int, Int> =
        calendars.count { prefs[it.id]?.on ?: true } to calendars.size

    /** The first [max] project names, and how many more there are. */
    fun projectNames(projects: List<Project>, max: Int = 3): Pair<List<String>, Int> {
        val names = projects.map { it.name.trim() }.filter { it.isNotEmpty() }
        return names.take(max) to (names.size - max).coerceAtLeast(0)
    }

    /** The calendars the projects' time slots are saved in, by name, each once, in project order (Tijdsloten on the list; PC: slotCalendarNames). */
    fun slotCalendarNames(projects: List<Project>, calendars: List<CalendarInfo>): List<String> =
        projects.mapNotNull { p -> p.slotCal?.let { id -> calendars.firstOrNull { it.id == id }?.name ?: id } }.distinct()

    /** The meeting notes databases of the projects, by name, each once, in project order (Vergaderverslagen on the list; PC: notesNames). */
    fun notesNames(projects: List<Project>): List<String> =
        projects.mapNotNull { p -> p.notes?.let { n -> n.dbTitle.ifBlank { null } ?: n.db } }.distinct()

    /** How many task sources the projects read (Takenbronnen on the list). */
    fun sourceCount(projects: List<Project>): Int = projects.sumOf { it.sources.size }

    /** Where the projects' time goes (Tijdregistratie on the list), in the order of the Accounts page. */
    fun timeServices(projects: List<Project>): List<Service> = listOf(Service.NOTION, Service.TOGGL).filter { s ->
        projects.any { if (s == Service.NOTION) it.time != null else it.toggl != null }
    }

    /** The notifications that are on, in the order of the Notifications page. */
    fun notifyParts(n: NotifySettings, routines: Boolean = false): List<NotifyPart> = buildList {
        if (n.events) add(NotifyPart.EVENTS)
        if (n.taskPlanning) add(NotifyPart.PLANNING)
        if (n.taskDeadline) add(NotifyPart.DEADLINE)
        if (routines && n.routines) add(NotifyPart.ROUTINES)
    }

    /** The routines' categories for their notification switches: in the user's [order], "" (Geen categorie) last. */
    fun routineCategories(list: List<to.wim.planner.data.model.Routine>, order: to.wim.planner.data.model.RoutineOrder = to.wim.planner.data.model.RoutineOrder()): List<String> =
        list.map { it.category }.distinct().sortedWith(to.wim.planner.data.model.Routines.categoryRank(order))

    /** What a page's second key ([sub]) opens inside it: a calendar's own page, a Google account's own page, or nothing (the page itself). */
    enum class Sub { NONE, CALENDAR, GOOGLE_ACCOUNT }

    /** A project's id is also a second key, of the project's pages: those draw themselves. */
    fun sub(page: SettingsPage?, sub: String?): Sub = when {
        sub == null -> Sub.NONE
        page == SettingsPage.CALENDAR -> Sub.CALENDAR
        page == SettingsPage.ACCOUNTS -> Sub.GOOGLE_ACCOUNT
        else -> Sub.NONE
    }
}
