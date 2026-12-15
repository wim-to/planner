package to.wim.planner.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.NotifySettings
import to.wim.planner.data.model.NotesConfig
import to.wim.planner.data.model.Project
import to.wim.planner.ui.settings.SettingsOverview.NotifyPart

class SettingsOverviewTest {
    @Test
    fun `connected services come in the order of the Accounts page`() {
        val states = mapOf(
            Service.TOGGL to AccountState(AccountStatus.CONNECTED),
            Service.GOOGLE to AccountState(AccountStatus.CONNECTED, "me@example.com"),
            Service.NOTION to AccountState(AccountStatus.EXPIRED),
        )
        assertEquals(listOf(Service.GOOGLE, Service.TOGGL), SettingsOverview.connected(states, emptyMap()))
    }

    @Test
    fun `a service counts when one of its accounts is connected`() {
        val lists = mapOf(
            Service.CLICKUP to listOf(AccountInfo("a", AccountStatus.EXPIRED, null), AccountInfo("b", AccountStatus.CONNECTED, null)),
            Service.NOTION to listOf(AccountInfo("a", AccountStatus.EXPIRED, null)),
        )
        assertEquals(listOf(Service.CLICKUP), SettingsOverview.connected(emptyMap(), lists))
    }

    @Test
    fun `a calendar without a choice counts as shown`() {
        val calendars = listOf(CalendarInfo("a", "Work"), CalendarInfo("b", "Home"), CalendarInfo("c", "Holidays"))
        val prefs = mapOf("a" to CalendarPref(on = true), "b" to CalendarPref(on = false))
        assertEquals(2 to 3, SettingsOverview.calendarsShown(calendars, prefs))
        assertEquals(0 to 0, SettingsOverview.calendarsShown(emptyList(), prefs))
    }

    @Test
    fun `project names stop at three and say how many are left`() {
        val projects = listOf("Planner", " ", "Website", "Admin", "Garden", "Books").mapIndexed { i, n -> Project("p$i", n, "#2D7FF9") }
        assertEquals(listOf("Planner", "Website", "Admin") to 2, SettingsOverview.projectNames(projects))
        assertEquals(listOf("Planner") to 0, SettingsOverview.projectNames(projects.take(2)))
        assertEquals(emptyList<String>() to 0, SettingsOverview.projectNames(emptyList()))
    }

    @Test
    fun `only the notifications that are on are named`() {
        assertEquals(listOf(NotifyPart.EVENTS, NotifyPart.PLANNING, NotifyPart.DEADLINE), SettingsOverview.notifyParts(NotifySettings()))
        assertEquals(listOf(NotifyPart.DEADLINE), SettingsOverview.notifyParts(NotifySettings(events = false, taskPlanning = false)))
        assertEquals(emptyList<NotifyPart>(), SettingsOverview.notifyParts(NotifySettings(events = false, taskPlanning = false, taskDeadline = false)))
        // Routines only once they are set up.
        assertEquals(listOf(NotifyPart.ROUTINES), SettingsOverview.notifyParts(NotifySettings(events = false, taskPlanning = false, taskDeadline = false), routines = true))
        assertEquals(emptyList<NotifyPart>(), SettingsOverview.notifyParts(NotifySettings(events = false, taskPlanning = false, taskDeadline = false, routines = false), routines = true))
    }

    @Test
    fun `routine categories for their switches come by name, without category last`() {
        val list = listOf("planten", "", "Medicatie", "planten").mapIndexed { i, c -> to.wim.planner.data.model.Routine(id = "r$i", name = "R", category = c) }
        assertEquals(listOf("Medicatie", "planten", ""), SettingsOverview.routineCategories(list))
        // In the user's order once set (Routines › Volgorde).
        assertEquals(listOf("planten", "Medicatie", ""), SettingsOverview.routineCategories(list, to.wim.planner.data.model.RoutineOrder(categories = listOf("planten"))))
    }

    @Test
    fun `Takenbronnen counts every source, Tijdregistratie names where the time goes`() {
        val time = to.wim.planner.data.model.TimeConfig(db = "t", title = "Naam", date = "Datum", status = "Status", running = "Bezig", done = "Klaar")
        val toggl = to.wim.planner.data.model.TogglConfig(1, "W", "workspace")
        val projects = listOf(
            Project(id = "a", name = "A", color = "#000000", sources = listOf(to.wim.planner.data.model.NotionSource("db1", "Taken"), to.wim.planner.data.model.NotionSource("db2", "Bugs"))),
            Project(id = "b", name = "B", color = "#000000", toggl = toggl),
        )
        assertEquals(2, SettingsOverview.sourceCount(projects))
        assertEquals(listOf(Service.TOGGL), SettingsOverview.timeServices(projects))
        assertEquals(listOf(Service.NOTION, Service.TOGGL), SettingsOverview.timeServices(projects + Project(id = "c", name = "C", color = "#000000", time = time)))
        assertEquals(emptyList<Service>(), SettingsOverview.timeServices(emptyList()))
    }

    @Test
    fun slotCalendarNamesEachOnceInProjectOrder() {
        val calendars = listOf(CalendarInfo("a", "Werk"), CalendarInfo("b", "Thuis"))
        val projects = listOf("b", null, "a", "b", "gone").mapIndexed { i, c -> Project(id = "p$i", name = "P$i", color = "#000000", slotCal = c) }
        assertEquals(listOf("Thuis", "Werk", "gone"), SettingsOverview.slotCalendarNames(projects, calendars))
        assertEquals(emptyList<String>(), SettingsOverview.slotCalendarNames(emptyList(), calendars))
    }

    @Test
    fun `a project's page and its parts are never drawn as a Google account page`() {
        // 1.58.0: the project's id rode along as the page's second key and the pages came out blank.
        for (page in listOf(SettingsPage.PROJECT, SettingsPage.PROJECT_SLOTS, SettingsPage.PROJECT_SOURCES, SettingsPage.PROJECT_TIME)) {
            assertEquals(SettingsOverview.Sub.NONE, SettingsOverview.sub(page, "p1"))
        }
        assertEquals(SettingsOverview.Sub.GOOGLE_ACCOUNT, SettingsOverview.sub(SettingsPage.ACCOUNTS, "acct2"))
        assertEquals(SettingsOverview.Sub.CALENDAR, SettingsOverview.sub(SettingsPage.CALENDAR, "cal1"))
        assertEquals(SettingsOverview.Sub.NONE, SettingsOverview.sub(SettingsPage.ACCOUNTS, null))
        assertEquals(SettingsOverview.Sub.NONE, SettingsOverview.sub(null, null))
    }

    @Test
    fun `notesNames gives each meeting notes database once, by name, in project order`() {
        val projects = listOf(
            Project("1", "A", "#000000", notes = NotesConfig("a", dbTitle = "Verslagen")),
            Project("2", "B", "#000000"),
            Project("3", "C", "#000000", notes = NotesConfig("b")),
            Project("4", "D", "#000000", notes = NotesConfig("a", dbTitle = "Verslagen")),
        )
        assertEquals(listOf("Verslagen", "b"), SettingsOverview.notesNames(projects))
    }
}
