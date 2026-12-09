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
        assertEquals(WatchNotice("r1", WatchNotice.EVENT, "Overleg", "10:00", at("10:00"), true, "event:cal|e1"), event)
        assertEquals(WatchNotice.TASK, WatchData.notice(r(ReminderKind.DEADLINE, "task:t"), "x").kind)
        assertEquals(WatchNotice.TASK, WatchData.notice(r(ReminderKind.PLANNING, "task:t"), "x").kind)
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
}
