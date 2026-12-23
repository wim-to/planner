package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import to.wim.planner.data.repo.PlannerData
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchFilter
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchNotice
import to.wim.planner.watch.WatchResult
import to.wim.planner.watch.WatchStart

class WatchDataTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-07")
    private fun at(hm: String, d: LocalDate = day) = Dates.parse("${d}T$hm:00", zone)!!
    private val time = TimeConfig("t", "Naam", "Datum", "Status", "Bezig", "Klaar")
    private val settings = PlannerSettings(
        projects = listOf(Project("p", "Klant", "#039BE5", time = time), Project("q", "Privé", "#00897B")),
    )

    private fun task(id: String, project: String = "p", deadline: String? = null, status: String = "to_do") = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = project, sourceKey = "notion:db", title = "Taak $id",
        statusGroup = status, deadline = deadline,
    )

    private fun build(data: PlannerData, now: Long = at("10:00"), canComplete: (Task) -> Boolean = { true }) =
        WatchData.build(PlannerState(data = data), settings, PanelTaskFilter(), now, zone, signedIn = true, canComplete = canComplete)

    @Test
    fun `the watch's Filter leaves out its calendars and projects, but never the running timer`() {
        val werk = CalendarInfo("werk", "Werk", color = "#7986CB")
        val feest = CalendarInfo("feest", "Feestdagen", color = "#8E24AA")
        val data = PlannerData(
            calendars = listOf(werk, feest),
            events = listOf(
                CalEvent("werk", "e1", "Overleg", start = at("11:00"), end = at("12:00")),
                CalEvent("feest", "e2", "Feest", start = at("13:00"), end = at("14:00")),
            ),
            tasks = listOf(task("klant", deadline = "2026-12-07"), task("prive", project = "q", deadline = "2026-12-07")),
            entries = listOf(
                TimeEntry("run", "q", "Lezen", at("09:30"), running = true),
                TimeEntry("done", "q", "Mails", at("08:00"), at("09:00")),
            ),
        )
        val filter = WatchFilter().withCal("feest", false).withProject("q", false)
        val snap = WatchData.build(PlannerState(data = data), settings, PanelTaskFilter(), at("10:00"), zone, signedIn = true, canComplete = { true }, scope = WidgetScope.of(filter))
        assertEquals(listOf("Overleg"), snap.days.flatMap { d -> d.items.map { it.title } })
        assertEquals(listOf("klant"), snap.groups.flatMap { it.ids })
        assertEquals(0L, snap.workedMinutes)
        assertEquals("run", snap.running?.entryId)
        // Everything stays in Filter's lists, so it can be switched on again.
        assertEquals(setOf("werk", "feest"), snap.filterCalendars.map { it.id }.toSet())
        assertEquals(listOf("p", "q"), snap.filterProjects.map { it.id })
        assertEquals(2 to 4, filter.count(snap))
        val all = build(data)
        assertEquals(2, all.days.sumOf { it.items.size })
        assertEquals(60L, all.workedMinutes)
    }

    @Test
    fun `the watch's Filter goes to the phone and back unchanged`() {
        val f = WatchFilter().withCal("b", false).withCal("a", false).withProject("p", false).withProject("p", false)
        assertEquals(listOf("a", "b"), f.hiddenCals)
        assertEquals(listOf("p"), f.hiddenProjects)
        assertEquals(f, WatchCodec.filter(WatchCodec.encode(f)))
        assertEquals(WatchFilter(), f.withCal("a", true).withCal("b", true).withProject("p", true))
        assertNull(WatchCodec.filter("nee".toByteArray()))
        assertEquals(WidgetScope(setOf("a", "b"), setOf("p")), WidgetScope.of(f))
        assertEquals(WidgetScope(), WidgetScope.of(null))
    }

    @Test
    fun `an event starts a timer from the watch only for a project with a Notion time database`() {
        fun ev(project: String?) = CalEvent("c", "e", "Overleg", start = at("11:00"), end = at("12:00"), projectId = project)
        assertEquals("p", WatchData.eventTimeProject(ev("p"), false, emptyList(), settings)?.id)
        assertNull(WatchData.eventTimeProject(ev("q"), false, emptyList(), settings))
        assertNull(WatchData.eventTimeProject(ev(null), false, emptyList(), settings))
        assertEquals("p", WatchData.eventTimeProject(ev(null), false, listOf(task("1")), settings)?.id)
        val toggl = settings.copy(projects = listOf(Project("g", "G", "#000000", toggl = TogglConfig(1, "W", TogglConfig.WORKSPACE))))
        assertNull(WatchData.eventTimeProject(ev("g"), false, emptyList(), toggl))
    }

    @Test
    fun `Taken holds late and today's tasks in the phone's groups, with what the watch may do with them`() {
        val snap = build(
            PlannerData(
                tasks = listOf(
                    task("laat", deadline = "2026-12-05"),
                    task("vandaag", deadline = "2026-12-07"),
                    task("prive", project = "q", deadline = "2026-12-07"),
                    task("later", deadline = "2027-03-01"),
                ),
            ),
            canComplete = { it.id != "vandaag" },
        )
        val groups = snap.groups.associate { it.group to it.ids }
        assertEquals(listOf("laat"), groups["Late"])
        assertEquals(setOf("vandaag", "prive"), groups["Today"]!!.toSet())
        val byId = snap.tasks.associateBy { it.id }
        assertTrue(byId.getValue("laat").late)
        assertTrue(byId.getValue("laat").canTime)
        assertFalse(byId.getValue("prive").canTime)
        assertFalse(byId.getValue("vandaag").canComplete)
        assertTrue(byId.getValue("laat").canComplete)
        assertEquals("Klant", byId.getValue("laat").project)
    }

    @Test
    fun `Timer starten offers late and today's tasks of projects that keep time, then recent entries`() {
        val snap = build(
            PlannerData(
                tasks = listOf(task("laat", deadline = "2026-12-05"), task("prive", project = "q", deadline = "2026-12-07")),
                entries = listOf(TimeEntry("e1", "p", "Mails", at("08:00"), at("09:00"))),
            ),
        )
        assertEquals(listOf(WatchStart.TASK to "laat", WatchStart.ENTRY to "e1"), snap.starts.map { it.kind to it.id })
        assertEquals(60L, snap.workedMinutes)
        assertEquals("Mails", snap.entries.single().title)
    }

    @Test
    fun `the running timer comes with its start and is left out of Timer starten`() {
        val snap = build(
            PlannerData(
                tasks = listOf(task("laat", deadline = "2026-12-05")),
                entries = listOf(TimeEntry("run", "p", "", at("09:30"), running = true, taskIds = listOf("laat"))),
            ),
        )
        val running = snap.running!!
        assertEquals("run", running.entryId)
        assertEquals("Taak laat", running.title)
        assertEquals(at("09:30"), running.start)
        assertNull(running.plannedMs)
        assertTrue(snap.starts.none { it.id == "laat" })
        assertTrue(snap.entries.isEmpty())
    }

    @Test
    fun `a task that keeps only a start shows no end, as on the phone, and brings its status circle`() {
        val planned = task("start", status = "in_progress").copy(ps = "2026-12-07T14:00:00+01:00")
        val snap = build(PlannerData(tasks = listOf(planned)))
        val t = snap.tasks.single { it.id == "start" }
        assertTrue(t.planNoEnd)
        assertEquals("in_progress", t.statusGroup)
        assertTrue(snap.days.flatMap { it.items }.single { it.taskId == "start" }.noEnd)
        val timed = build(PlannerData(tasks = listOf(task("vol").copy(ps = "2026-12-07T14:00:00+01:00", pe = "2026-12-07T15:00:00+01:00"))))
        assertFalse(timed.tasks.single().planNoEnd)
    }

    @Test
    fun `the watch gets the phone's language and clock format`() {
        val snap = WatchData.build(
            PlannerState(data = PlannerData()), settings.copy(timeFormat = "12h"), PanelTaskFilter(), at("10:00"), zone,
            signedIn = true, canComplete = { true }, lang = "nl-BE",
        )
        assertEquals("nl-BE", snap.lang)
        assertEquals("12h", snap.timeFormat)
    }

    @Test
    fun `a done task can't be ticked off again`() {
        val snap = build(PlannerData(tasks = listOf(task("klaar", deadline = "2026-12-07", status = "complete"))))
        assertTrue(snap.tasks.none { it.canComplete })
    }

    @Test
    fun `a snapshot built again later with the same content is not sent again`() {
        val data = PlannerData(tasks = listOf(task("laat", deadline = "2026-12-05")))
        val a = build(data, now = at("10:00"))
        val b = build(data, now = at("10:00").plus(30_000))
        assertTrue(WatchData.same(a, b))
        assertFalse(WatchData.same(null, b))
        assertFalse(WatchData.same(a, b.copy(signedIn = false)))
    }

    @Test
    fun `what phone and watch send each other survives the trip, and other bytes are ignored`() {
        val snap = build(PlannerData(tasks = listOf(task("laat", deadline = "2026-12-05"))))
        assertEquals(snap, WatchCodec.snapshot(WatchCodec.encode(snap)))
        val action = WatchAction("1", WatchAction.START, target = "laat", kind = WatchStart.TASK, switch = true)
        assertEquals(action, WatchCodec.action(WatchCodec.encode(action)))
        val result = WatchResult("1", false, WatchResult.ON_PHONE)
        assertEquals(result, WatchCodec.result(WatchCodec.encode(result)))
        assertNull(WatchCodec.snapshot("nonsense".toByteArray()))
        // A newer phone may add fields: the watch keeps reading what it knows.
        assertEquals("x", WatchCodec.result("""{"id":"x","ok":true,"extra":1}""".toByteArray())?.id)
    }

    @Test
    fun `a reminder goes to the watch with the phone's words, its kind and what a tap opens`() {
        fun r(kind: ReminderKind, target: String) = Reminder("r1", at("09:50"), kind, "Overleg", at("10:00"), false, target)
        val event = WatchData.notice(r(ReminderKind.EVENT, "event:cal|e1"), "10:00")
        assertEquals(WatchNotice("r1", WatchNotice.EVENT, "Overleg", "10:00", at("10:00"), true, "event:cal|e1", at = at("09:50")), event)
        assertEquals(WatchNotice.TASK, WatchData.notice(r(ReminderKind.DEADLINE, "task:t"), "x").kind)
        assertEquals(WatchNotice.TASK, WatchData.notice(r(ReminderKind.PLANNING, "task:t"), "x").kind)
        // Routines have their own channel and icon on the watch too (Wim, 2026-12-14).
        assertEquals(WatchNotice.ROUTINE, WatchData.notice(r(ReminderKind.ROUTINE, "routine:r1"), "x").kind)
        val birthday = WatchData.notice(r(ReminderKind.BIRTHDAY, "event:b|1"), "Vandaag")
        assertEquals(WatchNotice.BIRTHDAY, birthday.kind)
        assertFalse(birthday.showWhen)
        val timer = WatchData.notice(r(ReminderKind.LONG_RUNNING, "time:e"), "3 uur")
        assertEquals(WatchNotice.TIMER, timer.kind)
        assertFalse(timer.showWhen)
        assertEquals(event, WatchCodec.notice(WatchCodec.encode(event)))
        assertNull(WatchCodec.notice("nonsense".toByteArray()))
        // Phone and watch name the same dismissal id, so swiping one away clears the other.
        assertEquals("planner.reminder.r1", WatchCodec.dismissalId("r1"))
        // One per showing: the phone's notice carries the reminder's moment, both sides use it.
        assertEquals("planner.reminder.r1@5", WatchCodec.dismissalId("r1", 5))
        val shown = WatchData.notice(r(ReminderKind.EVENT, "event:c|1"), "10:00")
        assertTrue(shown.at > 0)
        assertEquals(shown.at, WatchCodec.notice(WatchCodec.encode(shown))?.at)
    }

    @Test
    fun `a new appointment from the watch can go in your own calendars, the main primary first`() {
        val s = settings.copy(
            projects = listOf(Project("p", "Klant", "#039BE5", slotCal = "slots")),
            cal = mapOf("hidden" to CalendarPref(on = false), "work" to CalendarPref(color = "#ff0000")),
        )
        val cals = listOf(
            CalendarInfo("work", "Werk", "#00ff00", accessRole = "owner", primary = true, acct = "work"),
            CalendarInfo("read", "Feestdagen", accessRole = "reader"),
            CalendarInfo("main", "Wim", accessRole = "owner", primary = true, acct = "main"),
            CalendarInfo("slots", "Tijdsloten", accessRole = "owner"),
            CalendarInfo("hidden", "Oud", accessRole = "writer"),
            CalendarInfo("bday", "Verjaardagen", accessRole = "owner", birthdays = true),
        )
        val out = WatchData.calendars(cals, s)
        assertEquals(listOf("main", "work"), out.map { it.id })
        assertEquals("#ff0000", out[1].color)
    }

    @Test
    fun `a new task from the watch can go in every list of every project`() {
        val s = settings.copy(
            projects = listOf(
                Project("p", "Klant", "#039BE5", sources = listOf(NotionSource("db", "Taken"), ClickUpSource("space", "s", "Ruimte"))),
                Project("q", "Privé", "#00897B", sources = listOf(GoogleTasksSource("l", "Privé"))),
            ),
        )
        val snap = WatchData.build(PlannerState(data = PlannerData()), s, PanelTaskFilter(), at("10:00"), zone, signedIn = true, canComplete = { true })
        assertEquals(Dates.startOfDay(Dates.weekStartOf(day, s.weekStart), zone), snap.weekFrom)
        assertEquals(listOf("p/notion:db", "q/" + GoogleTasksSource("l", "Privé").key), snap.targets.map { it.key })
        assertEquals("Taken", snap.targets[0].list)
        // The list's name only where it says more than the project's.
        assertNull(snap.targets[1].list)
    }

    @Test
    fun `a task's day from the watch is its deadline, else its planning for that whole day`() {
        assertEquals(day to null, WatchData.newTaskDates(day, hasDeadline = true, zone = zone))
        val (deadline, plan) = WatchData.newTaskDates(day, hasDeadline = false, zone = zone)
        assertNull(deadline)
        assertEquals(Plan(at("00:00"), at("00:00", day.plusDays(1)), true), plan)
        assertEquals(null to null, WatchData.newTaskDates(null, hasDeadline = true, zone = zone))
        assertEquals(at("00:00") to at("00:00", day.plusDays(1)), WatchData.allDay(day, zone))
    }

    @Test
    fun `a task on the watch has its deadline time, notes and people`() {
        val t = task("a", deadline = "2026-12-07").copy(
            deadlineFull = "2026-12-07T14:30:00.000+01:00",
            notes = "Eerst bellen\n\n  dan mailen  ",
            people = listOf(Person("1", "An"), Person("2", "")),
        )
        val w = build(PlannerData(tasks = listOf(t))).tasks.single()
        assertEquals(14 * 60 + 30, w.deadlineMinute)
        assertEquals("Eerst bellen\ndan mailen", w.notes)
        assertEquals(listOf("An"), w.people)
        assertNull(WatchData.shortNotes("   "))
        assertEquals(300, WatchData.shortNotes("x".repeat(500))!!.length)
    }

    @Test
    fun `a new appointment or task from the watch reads back as sent`() {
        val a = WatchAction("1", WatchAction.NEW_TASK, title = "Bellen", project = "p", source = "notion:db", date = "2026-12-09")
        assertEquals(a, WatchCodec.action(WatchCodec.encode(a)))
        val r = WatchAction("2", WatchAction.RESPOND, target = "werk/e1", response = WatchItem.TENTATIVE)
        assertEquals(r, WatchCodec.action(WatchCodec.encode(r)))
        // Only Google's three answers go out; "needsAction" is not one you can send.
        assertEquals(setOf("accepted", "declined", "tentative"), WatchData.ANSWERS)
    }

    @Test
    fun `this week's logged time only when the phone loaded the whole week`() {
        val wed = day.plusDays(2)
        val entries = listOf(
            TimeEntry("mon", "p", "", at("08:00"), at("09:00")),
            TimeEntry("wed", "p", "", at("10:00", wed), at("10:30", wed)),
            TimeEntry("last", "p", "", at("10:00", day.minusDays(1)), at("12:00", day.minusDays(1))),
            TimeEntry("run", "p", "", at("11:00", wed), running = true),
        )
        val now = at("12:00", wed)
        assertEquals(90L, WatchData.weekMinutes(entries, at("00:00"), at("00:00", day.plusDays(7)), wed, 1, now, zone))
        // The app loaded only from Tuesday: no total rather than one too low.
        assertNull(WatchData.weekMinutes(entries, at("00:00", day.plusDays(1)), at("00:00", day.plusDays(7)), wed, 1, now, zone))
        // A week that starts on Sunday also counts Sunday's two hours.
        assertEquals(210L, WatchData.weekMinutes(entries, at("00:00", day.minusDays(1)), at("00:00", day.plusDays(7)), wed, 7, now, zone))
    }

    @Test
    fun `an event goes to the watch with its calendar, project, description, answer and guests`() {
        val cal = CalendarInfo("werk", "Werk", color = "#7986CB")
        val event = CalEvent(
            calendarId = "werk", id = "e1", title = "Overleg", start = at("11:00"), end = at("12:00"),
            description = "Agenda:<br>1. Budget &amp; planning<br><br><b>2.</b>   Varia",
            location = "Kantoor", free = true, projectId = "p", joinUrl = "https://meet.google.com/x",
            attendees = listOf(
                Attendee("ik@example.com", self = true, response = "tentative"),
                Attendee("an@example.com", name = "An"),
                Attendee("bert@example.com"),
                Attendee("zaal@resource.calendar.google.com", resource = true),
            ),
        )
        val item = build(PlannerData(calendars = listOf(cal), events = listOf(event))).days.single().items.single()
        assertEquals("Werk", item.calendar)
        assertEquals("#7986CB", item.calendarColor)
        assertEquals("Klant", item.project)
        assertEquals("#039BE5", item.projectColor)
        assertEquals("Agenda:\n1. Budget & planning\n2. Varia", item.notes)
        assertTrue(item.free)
        assertTrue(item.call)
        assertEquals("Kantoor", item.place)
        assertEquals(WatchItem.TENTATIVE, item.response)
        assertEquals(listOf("An", "bert@example.com"), item.guests)
        assertEquals(2, item.guestCount)
    }

    @Test
    fun `the colour set for a calendar in Planner wins, and an organizer's own event has no answer`() {
        val cal = CalendarInfo("werk", "Werk", color = "#7986CB")
        val guests = (1..10).map { Attendee("g$it@example.com") }
        val event = CalEvent("werk", "e1", "Overleg", start = at("11:00"), end = at("12:00"), attendees = guests + Attendee("ik@example.com", self = true, organizer = true))
        val s = settings.copy(cal = mapOf("werk" to CalendarPref(color = "#E67C73")))
        val item = WatchData.build(PlannerState(data = PlannerData(calendars = listOf(cal), events = listOf(event))), s, PanelTaskFilter(), at("10:00"), zone, signedIn = true, canComplete = { true })
            .days.single().items.single()
        assertEquals("#E67C73", item.calendarColor)
        assertNull(item.response)
        assertNull(item.project)
        assertNull(item.notes)
        assertFalse(item.free)
        assertEquals(WatchItem.GUESTS_MAX, item.guests.size)
        assertEquals(10, item.guestCount)
    }

    @Test
    fun `an invitation not answered yet says so`() {
        val event = CalEvent("werk", "e1", "Overleg", start = at("11:00"), end = at("12:00"), attendees = listOf(Attendee("ik@example.com", self = true)))
        assertEquals(WatchItem.NEEDS_ACTION, build(PlannerData(events = listOf(event))).days.single().items.single().response)
    }

    @Test
    fun `a long description is cut short for the watch`() {
        val notes = WatchData.notes("x".repeat(1000))!!
        assertEquals(WatchItem.NOTES_MAX, notes.length)
        assertTrue(notes.endsWith("…"))
        assertNull(WatchData.notes("  <br> &nbsp; "))
        assertEquals("Zeg \"hoi\" en 'dag'", WatchData.notes("Zeg &quot;hoi&quot; en &#39;dag&#39;"))
    }

    @Test
    fun `a planned routine shows on Kalender as the routine, in its colour, never as its event`() {
        val werk = CalendarInfo("werk", "Werk", color = "#7986CB")
        val sport = Routines.normalize(Routine(id = "r-3", name = "Sporten", icon = "run", repeat = "count", count = 3, period = "week", category = "Gezond"))
        val plan = listOf(RoutineLog("p1", "r3", "2026-12-07", "18:00", "planned", 1))
        val data = PlannerData(calendars = listOf(werk), events = listOf(CalEvent("werk", "e1", "Overleg", start = at("11:00"), end = at("12:00"))))
        val withCat = settings.copy(routines = RoutinesConf(cats = mapOf("Gezond" to RoutineCat(color = "#33b679"))))
        val snap = WatchData.build(PlannerState(data = data), withCat, PanelTaskFilter(), at("10:00"), zone, signedIn = true, canComplete = { true }, routineList = listOf(sport), routineLogs = plan)
        val items = snap.days.single().items
        assertEquals(listOf("Overleg", "Sporten"), items.map { it.title })
        val r = items[1]
        assertEquals("r3", r.routine)
        assertEquals("run", r.routineIcon)
        assertEquals("planned", r.routineState)
        assertEquals("#33b679", r.color)
        assertEquals(at("18:00"), r.start)
        // Without routines nothing changes.
        assertNull(build(data).days.single().items.single().routine)
    }

    @Test
    fun `the watch's Filter keeps a hidden category, also when fewer than two are left`() {
        fun r(id: String, cat: String, paused: Boolean = false) = Routine(id = id, name = id, category = cat, paused = paused)
        val order = RoutineOrder()
        assertEquals(listOf("Medicatie", "Sport", ""), WatchData.filterCategories(listOf(r("a", "Sport"), r("b", "Medicatie"), r("c", "")), order, emptyList()))
        // One category (a paused routine doesn't count): no group.
        assertEquals(emptyList<String>(), WatchData.filterCategories(listOf(r("a", "Sport"), r("b", "Medicatie", paused = true)), order, emptyList()))
        // But one the watch hides stays, so it can be switched on again.
        assertEquals(listOf("Sport", "Medicatie"), WatchData.filterCategories(listOf(r("a", "Sport")), order, listOf("Medicatie")))
        assertEquals(listOf("Sport"), WatchData.filterCategories(listOf(r("a", "Sport")), order, listOf("Sport")))
    }

    @Test
    fun `a planned routine's event stays out when the watch's Filter hides every routine`() {
        val werk = CalendarInfo("werk", "Werk", color = "#7986CB")
        val events = listOf(
            CalEvent("werk", "e1", "Overleg", start = at("11:00"), end = at("12:00")),
            CalEvent("werk", "e2", "Sporten", start = at("18:00"), end = at("18:30"), routineId = "r3"),
        )
        val data = PlannerData(calendars = listOf(werk), events = events)
        fun titles(routines: List<Routine>?) = WatchData.build(PlannerState(data = data), settings, PanelTaskFilter(), at("10:00"), zone, signedIn = true, canComplete = { true }, routineList = routines)
            .days.single().items.map { it.title }
        // Every category hidden on the watch: no routine, and not its event as a plain one either.
        assertEquals(listOf("Overleg"), titles(emptyList()))
        // Routines not set up or not loaded yet: the events show as they are.
        assertEquals(listOf("Overleg", "Sporten"), titles(null))
    }

    @Test
    fun `reminders too big for the Data Layer lose the furthest buttons first, then the furthest reminders`() {
        val big = "x".repeat(3000)
        val list = (0 until 64).map { i ->
            to.wim.planner.watch.WatchReminder(1_000L + i, WatchNotice(id = "r$i", kind = WatchNotice.TASK, title = "T$i", text = "", whenMs = 0, target = "task:$i", actions = listOf(WatchNotice.SNOOZE), reminder = big))
        }
        val all = to.wim.planner.watch.WatchReminders(at = 1, list = list)
        val size = { r: to.wim.planner.watch.WatchReminders -> WatchCodec.encode(r).size }
        assertTrue(size(all) > WatchData.MAX_REMINDER_BYTES)
        val fit = WatchData.fit(all, size)
        assertTrue(size(fit) <= WatchData.MAX_REMINDER_BYTES)
        assertEquals(64, fit.list.size)
        assertEquals(big, fit.list.first().notice.reminder)
        assertNull(fit.list.last().notice.reminder)
        assertTrue(fit.list.last().notice.actions.isEmpty())
        // Small enough already: as it was.
        val small = all.copy(list = list.take(3))
        assertTrue(WatchData.fit(small, size) === small)
        // Too big even without: the furthest go.
        val huge = all.copy(list = list.map { it.copy(notice = it.notice.copy(title = big)) })
        val cut = WatchData.fit(huge, size)
        assertTrue(cut.list.size < 64 && size(cut) <= WatchData.MAX_REMINDER_BYTES)
        assertEquals("r0", cut.list.first().notice.id)
    }

    @Test
    fun `a snapshot too big for the Data Layer loses the furthest days first, never today or the timer`() {
        fun day(n: Int, notes: String) = to.wim.planner.watch.WatchDay("2026-12-2$n", (0 until 40).map { i ->
            to.wim.planner.watch.WatchItem("e$n-$i", "Title $i", 0, 1, notes = notes, guests = listOf("a@x.com"), guestCount = 1, taskId = "t$n")
        })
        val tasks = (0 until 7).map { to.wim.planner.watch.WatchTask("t$it", "Task $it", notes = "n") }
        val timer = to.wim.planner.watch.WatchTimer("e", "Timer", start = 1)
        val size = { s: to.wim.planner.watch.WatchSnapshot -> WatchCodec.encode(s).size }
        val all = to.wim.planner.watch.WatchSnapshot(days = (0 until 7).map { day(it, "x".repeat(400)) }, tasks = tasks, running = timer)
        assertTrue(size(all) > WatchData.MAX_REMINDER_BYTES)
        val fit = WatchData.fit(all, size = size)
        assertTrue(size(fit) <= WatchData.MAX_REMINDER_BYTES)
        assertEquals(7, fit.days.size)
        assertEquals(all.days.first(), fit.days.first())
        assertNull(fit.days.last().items.first().notes)
        // Too big even without: the furthest days go, with the tasks only they had.
        val cut = WatchData.fit(all, max = 12_000, size = size)
        assertTrue(cut.days.size in 1..6)
        assertEquals("2026-12-20", cut.days.first().date)
        assertEquals(cut.days.size, cut.tasks.size)
        assertEquals(timer, cut.running)
        val small = all.copy(days = all.days.take(1))
        assertTrue(WatchData.fit(small, size = size) === small)
    }
}
