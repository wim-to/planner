package to.wim.planner.wear.demo

import android.app.Activity
import android.os.Bundle
import java.time.LocalDate
import java.time.ZoneId
import to.wim.planner.watch.WatchCalendar
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchDay
import to.wim.planner.watch.WatchEntry
import to.wim.planner.watch.WatchGroup
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchOption
import to.wim.planner.watch.WatchRoutine
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTarget
import to.wim.planner.watch.WatchTask
import to.wim.planner.watch.WatchTimer
import to.wim.planner.wear.WatchStore

/**
 * Debug builds only: gives the watch app made-up data as if the phone had sent it, so the
 * emulator tests can take pictures of every watch screen without a phone
 * (`adb shell am start -n <package>/to.wim.planner.wear.demo.WatchDemoActivity [--es data empty|idle] [--es lang de]`).
 * The same people and projects as the phone's demo (DemoSeed.kt).
 */
class WatchDemoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val snapshot = when (intent.getStringExtra("data")) {
            "empty" -> WatchSnapshot(at = System.currentTimeMillis(), lang = "nl-BE")
            "signedout" -> WatchSnapshot(at = System.currentTimeMillis(), signedIn = false, lang = "nl-BE")
            "idle" -> demo().copy(running = null)
            else -> demo()
        }
        WatchStore.receive(this, WatchCodec.encode(snapshot.copy(lang = intent.getStringExtra("lang") ?: snapshot.lang)))
        finish()
    }

    private fun demo(): WatchSnapshot {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = System.currentTimeMillis()
        fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        val tomorrow = today.plusDays(1)
        val blue = "#2D7FF9"
        val purple = "#7B1FA2"
        val orange = "#B5531C"
        val tasks = listOf(
            WatchTask("t1", "Presentatie voorbereiden voor de stuurgroep van volgende week", "Klant Delta", blue, deadline = today.minusDays(1).toString(), late = true, status = "Te doen", statusGroup = "to_do", canTime = true, canComplete = true),
            WatchTask("t2", "Facturen nakijken", "Administratie met een heel lange projectnaam", purple, deadline = today.toString(), status = "Te doen", statusGroup = "to_do", canComplete = true),
            WatchTask("t3", "Homepage ontwerp", "Website herwerken", orange, deadline = tomorrow.toString(), status = "Bezig", statusGroup = "in_progress", canComplete = true),
            WatchTask("t4", "Offerte uitwerken", "Klant Delta", blue, planStart = at(today, 10), planEnd = at(today, 11), status = "Te doen", statusGroup = "to_do", canTime = true, canComplete = true),
            WatchTask("t5", "Mail beantwoorden", "Klant Delta", blue, planStart = at(today, 11), planEnd = at(today, 12), status = "Te doen", statusGroup = "to_do", canTime = true, canComplete = true),
            WatchTask("t6", "Btw-aangifte indienen", "Administratie met een heel lange projectnaam", purple, planStart = at(tomorrow, 0), planEnd = at(tomorrow.plusDays(1), 0), planAllDay = true, status = "Te doen", statusGroup = "to_do", canComplete = true),
        )
        val days = listOf(
            WatchDay(today.toString(), listOf(
                WatchItem("ev:lies", "Verjaardag Lies", at(today, 0), at(tomorrow, 0), allDay = true, color = "#C2185B"),
                WatchItem("ev:standup", "Stand-up", at(today, 9), at(today, 9, 15), color = "#00796B", call = true, calendar = "Team", calendarColor = "#00796B", guests = listOf("An Peeters", "Bert"), guestCount = 4, response = WatchItem.ACCEPTED),
                WatchItem("ev:slot", "Klant Delta", at(today, 10), at(today, 12), color = blue, slot = true, taskIds = listOf("t4", "t5"), canTime = true),
                WatchItem("ev:lunch", "Lunch met Sarah en de rest van het team", at(today, 12, 30), at(today, 13, 30), color = blue, place = "Brasserie De Markt, Gent", calendar = "Wim", calendarColor = blue, notes = "Tafel gereserveerd op naam van Wim."),
                WatchItem("ev:roadmap", "Overleg roadmap Q1", at(today, 14), at(today, 15, 30), color = blue, call = true, calendar = "Wim", calendarColor = blue, response = WatchItem.NEEDS_ACTION, guests = listOf("Klant Delta"), guestCount = 3, project = "Klant Delta", projectColor = blue, canTime = true),
            )),
            WatchDay(tomorrow.toString(), listOf(
                WatchItem("ev:team", "Teamdag in Gent", at(tomorrow, 0), at(tomorrow.plusDays(1), 0), allDay = true, color = "#00796B", calendar = "Team"),
                WatchItem("ev:vakantie", "Vakantie An met een lange titel erbij", at(tomorrow, 0), at(tomorrow.plusDays(4), 0), allDay = true, color = "#8E24AA", calendar = "Team", calendarColor = "#00796B"),
                WatchItem("task:t6", "Btw-aangifte indienen", at(tomorrow, 0), at(tomorrow.plusDays(1), 0), allDay = true, color = purple, taskId = "t6"),
                WatchItem("routine:r3", "Planten water geven", at(tomorrow, 0), at(tomorrow.plusDays(1), 0), allDay = true, color = "#2E7D32", routine = "r3", routineIcon = "plant", routineState = "planned"),
                WatchItem("ev:tandarts", "Tandarts", at(tomorrow, 8, 30), at(tomorrow, 9), color = blue, calendar = "Wim"),
                WatchItem("ev:festival", "Lichtfestival", at(tomorrow, 19, 30), at(tomorrow.plusDays(2), 19), color = orange, place = "Gent"),
            )),
        )
        return WatchSnapshot(
            at = now,
            days = days,
            tasks = tasks,
            groups = listOf(WatchGroup("Late", listOf("t1")), WatchGroup("Today", listOf("t2")), WatchGroup("Tomorrow", listOf("t3"))),
            running = WatchTimer("e1", "Offerte uitwerken", "Klant Delta", blue, now - 42 * 60_000L, plannedMs = 60 * 60_000L),
            workedMinutes = 150,
            weekMinutes = 402,
            entries = listOf(WatchEntry("Mails", "Klant Delta", blue, at(today, 8), at(today, 9, 30))),
            starts = listOf(WatchStart(WatchStart.TASK, "t4", "Offerte uitwerken", "Klant Delta", blue), WatchStart(WatchStart.ENTRY, "e0", "Mails", "Klant Delta", blue)),
            routines = listOf(
                WatchRoutine("r1", "Medicatie", "pill", "08:00, 20:00", color = blue, progress = 0.5f, group = WatchRoutine.TODAY, line = "20:00 · 1 van 2"),
                WatchRoutine("r2", "Vitamine D", "health", "08:00", late = true, color = orange, progress = 0f, group = WatchRoutine.TODAY),
                WatchRoutine("r4", "Glas water", "drop", "3 van 8", count = true, color = "#0288D1", progress = 0.375f, group = WatchRoutine.DAY),
                WatchRoutine("r5", "Sporten", "fitness", "3 van 3", finished = true, count = true, color = purple, progress = 1f, group = WatchRoutine.WEEK, due = false),
            ),
            lang = "nl-BE",
            calendars = listOf(WatchCalendar("wim", "Wim", blue), WatchCalendar("team", "Team", "#00796B")),
            targets = listOf(WatchTarget("p1", "s1", "Klant Delta", "Taken Delta", blue), WatchTarget("p3", "s1", "Administratie met een heel lange projectnaam", "Admin", purple)),
            filterCalendars = listOf(WatchOption("wim", "Wim", blue), WatchOption("team", "Team", "#00796B"), WatchOption("feest", "Feestdagen in België", "#8E24AA")),
            filterProjects = listOf(WatchOption("p1", "Klant Delta", blue), WatchOption("p3", "Administratie met een heel lange projectnaam", purple)),
        )
    }
}
