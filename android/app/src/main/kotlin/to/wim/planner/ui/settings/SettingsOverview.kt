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
/** [PROJECT] is a project's settings, one page with every part of it (redesign, 2026-12-15). [ACCOUNTS] is Koppelingen. */
enum class SettingsPage { ACCOUNTS, CALENDARS, PROJECTS, ROUTINES, HEALTH, NOTIFICATIONS, DISPLAY, CLAUDE, BACKUP, CALENDAR, ORDER, PROJECT, PROJECT_ORDER, ROUTINE_ORDER }

/** What the list of settings pages says under each page's name. */
object SettingsOverview {
    /** What Planner notifies about. */
    enum class NotifyPart { EVENTS, PLANNING, DEADLINE, ROUTINES }

    private val ORDER = listOf(Service.GOOGLE, Service.NOTION, Service.CLICKUP, Service.TOGGL)

    /**
     * The rows of Instellingen, in this order and without groups (redesign, 2026-12-15): what is
     * about the app, the accounts and the calendars; a project's parts are on its own page. Routines
     * stays until its databases move to Koppelingen and its categories become projects.
     */
    val HUB = listOf(
        SettingsPage.ACCOUNTS, SettingsPage.CALENDARS, SettingsPage.PROJECTS, SettingsPage.ROUTINES,
        SettingsPage.NOTIFICATIONS, SettingsPage.DISPLAY, SettingsPage.CLAUDE, SettingsPage.BACKUP,
    )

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
