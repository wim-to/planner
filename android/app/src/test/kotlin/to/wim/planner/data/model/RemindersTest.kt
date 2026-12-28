package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RemindersTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-11-28")
    private val now = Dates.at(day, 8 * 60, zone)
    private val calendars = listOf(CalendarInfo("work", "Werk", defaultReminders = listOf(10)), CalendarInfo("slots", "Tijdsloten"))
    private val settings = PlannerSettings(projects = listOf(Project("p1", "Algemeen", "#3949AB", slotCal = "slots")))

    private fun at(hm: String, d: LocalDate = day) = Dates.parse("${d}T$hm:00", zone)!!

    private fun event(id: String, start: String, reminders: List<Int>? = null, cal: String = "work", declined: Boolean = false) = CalEvent(
        cal, id, "Afspraak $id", start = at(start), end = at(start) + Dates.HOUR, reminders = reminders,
        attendees = if (declined) listOf(Attendee("me@x", self = true, response = "declined")) else emptyList(),
    )

    private fun task(id: String, ps: String? = null, deadline: String? = null, deadlineFull: String? = null, status: String = "to_do") = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = "p1", sourceKey = "notion:db",
        title = "Taak $id", statusGroup = status, planProp = "Plan", ps = ps, deadline = deadline, deadlineFull = deadlineFull,
    )

    private fun build(
        events: List<CalEvent> = emptyList(),
        tasks: List<Task> = emptyList(),
        entries: List<TimeEntry> = emptyList(),
        s: PlannerSettings = settings,
    ) = Reminders.build(ScheduleInput(calendars, events, tasks, entries), s, now, zone)

    @Test
    fun `an event follows its calendar's default reminders unless it has its own`() {
        val r = build(events = listOf(event("a", "10:00"), event("b", "12:00", reminders = listOf(30, 5))))
        assertEquals(listOf("ev:work|a:10", "ev:work|b:30", "ev:work|b:5"), r.map { it.id })
        assertEquals(at("09:50"), r[0].at)
        assertEquals("event:work|a", r[0].target)
        assertEquals(ReminderKind.EVENT, r[0].kind)
    }

    @Test
    fun `an event with an empty reminder list, hidden calendars and declined events give nothing`() {
        val hidden = settings.copy(cal = mapOf("work" to CalendarPref(on = false)))
        assertTrue(build(events = listOf(event("a", "10:00", reminders = emptyList()))).isEmpty())
        assertTrue(build(events = listOf(event("a", "10:00")), s = hidden).isEmpty())
        assertTrue(build(events = listOf(event("a", "10:00", declined = true))).isEmpty())
    }

    @Test
    fun `slots on a hidden slot calendar still remind`() {
        val s = settings.copy(cal = mapOf("slots" to CalendarPref(on = false)))
        val r = build(events = listOf(event("s", "11:00", reminders = listOf(0), cal = "slots").copy(description = Slots.HEADER)), s = s)
        assertEquals(listOf(at("11:00")), r.map { it.at })
        // An ordinary event in that calendar stays hidden with it.
        assertTrue(build(events = listOf(event("e", "11:00", reminders = listOf(0), cal = "slots")), s = s).isEmpty())
    }

    @Test
    fun `the global switch turns event reminders off`() {
        val s = settings.copy(notify = NotifySettings(events = false))
        assertTrue(build(events = listOf(event("a", "10:00")), s = s).isEmpty())
    }

    @Test
    fun `reminders in the past or beyond the horizon are left out`() {
        val r = build(events = listOf(event("past", "08:05"), event("later", "09:00", d = day.plusDays(3))))
        assertTrue(r.isEmpty())
    }

    private fun event(id: String, start: String, d: LocalDate) = CalEvent("work", id, id, start = at(start, d), end = at(start, d) + Dates.HOUR)

    @Test
    fun `a planned task reminds the lead time before its start`() {
        // Tomorrow it is overdue if still open: that one is tested below.
        val r = build(tasks = listOf(task("t1", ps = "2026-11-28T14:00:00+01:00"))).filter { it.kind != ReminderKind.OVERDUE }
        assertEquals(1, r.size)
        assertEquals(ReminderKind.PLANNING, r[0].kind)
        assertEquals(at("13:45"), r[0].at)
        assertEquals(at("14:00"), r[0].whenMs)
        assertEquals("task:t1", r[0].target)
    }

    @Test
    fun `an all-day planning reminds at the all-day time, a day lead the evening before`() {
        val tomorrow = "2026-11-29"
        val r = build(tasks = listOf(task("t1", ps = tomorrow)), s = settings.copy(notify = NotifySettings(allDayTime = "08:30")))
        assertEquals(listOf(at("08:30", day.plusDays(1))), r.map { it.at })
        assertTrue(r[0].allDay)
        val dayBefore = build(tasks = listOf(task("t1", ps = tomorrow)), s = settings.copy(notify = NotifySettings(lead = 1440, allDayTime = "18:00")))
        assertEquals(listOf(at("18:00")), dayBefore.map { it.at })
    }

    @Test
    fun `a deadline reminds once, with or without a time`() {
        val r = build(tasks = listOf(task("t1", deadline = "2026-11-28"), task("t2", deadline = "2026-11-28", deadlineFull = "2026-11-28T17:00:00+01:00")))
        assertEquals(listOf("due:t1:2026-11-28", "due:t2:2026-11-28T17:00:00+01:00"), r.map { it.id })
        assertEquals(at("09:00"), r[0].at)
        assertEquals(at("16:45"), r[1].at)
        assertEquals(ReminderKind.DEADLINE, r[1].kind)
    }

    @Test
    fun `done tasks and switched-off kinds give nothing`() {
        assertTrue(build(tasks = listOf(task("t1", ps = "2026-11-28T14:00:00+01:00", deadline = "2026-11-28", status = "complete"))).isEmpty())
        val off = settings.copy(notify = NotifySettings(taskPlanning = false, taskDeadline = false))
        assertTrue(build(tasks = listOf(task("t1", ps = "2026-11-28T14:00:00+01:00", deadline = "2026-11-28")), s = off).isEmpty())
    }

    @Test
    fun `a running timer reminds after the long-running hours`() {
        val entry = TimeEntry("e1", "p1", "Werk", start = at("07:00"), running = true)
        val r = build(entries = listOf(entry, entry.copy(id = "e2", running = false, end = at("07:30"))))
        assertEquals(listOf("long:e1"), r.map { it.id })
        assertEquals(at("15:00"), r[0].at)
        assertEquals(8, r[0].hours)
        assertEquals("time:e1", r[0].target)
        assertTrue(build(entries = listOf(entry), s = settings.copy(notify = NotifySettings(longRunningHours = 0))).isEmpty())
    }

    @Test
    fun `reminders come sorted by time`() {
        val r = build(events = listOf(event("b", "15:00"), event("a", "10:00")), tasks = listOf(task("t1", ps = "2026-11-28T12:00:00+01:00")))
        assertEquals(r.sortedBy { it.at }, r)
        assertEquals(3, r.count { it.kind != ReminderKind.OVERDUE })
    }

    private fun late(events: List<CalEvent>, fired: Set<String>?) =
        Reminders.build(ScheduleInput(calendars, events, emptyList(), emptyList()), settings, now, zone, fired = fired)

    @Test
    fun `a reminder whose moment passed before the phone knew of the item comes right away, once`() {
        val ev = listOf(event("a", "08:05"))
        val r = late(ev, fired = emptySet())
        assertEquals(listOf("ev:work|a:10"), r.map { it.id })
        assertEquals(now + Reminders.LATE_DELAY_MS, r[0].at)
        assertTrue(late(ev, fired = setOf("ev:work|a:10")).isEmpty())
        // Without the fired list (first run after an update) nothing old is repeated.
        assertTrue(late(ev, fired = null).isEmpty())
    }

    @Test
    fun `a phone that starts keeping shown reminders never shows what passed before again`() {
        val kept = Reminders.startFired(null, now - Dates.MINUTE)
        assertTrue(Reminders.startFired(kept, now) === kept)
        assertTrue(Reminders.firedIds(kept).isEmpty())
        // Passed before the phone kept track (the version before may have shown it): not again.
        val ev = listOf(event("a", "08:05"))
        assertTrue(Reminders.build(ScheduleInput(calendars, ev, emptyList(), emptyList()), settings, now, zone, fired = Reminders.firedIds(kept), since = Reminders.firedSince(kept)).isEmpty())
        // Passed after: comes late.
        val since = now - 20 * Dates.MINUTE
        assertEquals(listOf("ev:work|a:10"), Reminders.build(ScheduleInput(calendars, ev, emptyList(), emptyList()), settings, now, zone, fired = emptySet(), since = since).map { it.id })
        assertEquals(Long.MIN_VALUE, Reminders.firedSince(setOf("x\t1")))
        assertEquals(setOf("x"), Reminders.firedIds(kept + "x\t1"))
        val pill = Reminder("rt:p:2026-11-28:07:55:0", now - 5 * Dates.MINUTE, ReminderKind.ROUTINE, "", 0, false, "")
        assertTrue(NotifyRestore.lateRoutines(listOf(pill), emptyList(), emptySet(), now, Reminders.firedSince(kept)) { true }.isEmpty())
        assertEquals(1, NotifyRestore.lateRoutines(listOf(pill), emptyList(), emptySet(), now, since) { true }.size)
    }

    @Test
    fun `no late reminder once the item has started or while one for it is still to come`() {
        assertTrue(late(listOf(event("gone", "07:59")), fired = emptySet()).isEmpty())
        val r = late(listOf(event("b", "08:20", reminders = listOf(30, 5))), fired = emptySet())
        assertEquals(listOf("ev:work|b:5"), r.map { it.id })
    }

    @Test
    fun `only the latest missed reminder of an item comes late`() {
        val r = late(listOf(event("c", "08:30", reminders = listOf(60, 40))), fired = emptySet())
        assertEquals(listOf("ev:work|c:40"), r.map { it.id })
    }

    @Test
    fun `the reminders are planned again within hours, and at the last alarm when not all fit`() {
        val r = (0 until 3).map { Reminder("r$it", now + (it + 1) * Dates.HOUR, ReminderKind.EVENT, "", 0, false, "") }
        assertEquals(now + Reminders.RENEW_MS, Reminders.renewAt(r, 3, now))
        assertEquals(now + Reminders.RENEW_MS, Reminders.renewAt(emptyList(), 0, now))
        // A minute after the last alarm set, so that one has shown before the renewal looks for missed ones.
        assertEquals(now + 3 * Dates.HOUR + Dates.MINUTE, Reminders.renewAt(r, 10, now))
        val far = r.map { it.copy(at = it.at + Dates.DAY) }
        assertEquals(now + Reminders.RENEW_MS, Reminders.renewAt(far, 10, now))
        // Just after midnight in any case: the widgets go to the new day, without a network too.
        val brussels = java.time.ZoneId.of("Europe/Brussels")
        val evening = Dates.parse("2026-11-28T22:30:00", brussels)!!
        assertEquals(Dates.parse("2026-11-29T00:01:00", brussels), Reminders.renewAt(emptyList(), 0, evening, brussels))
    }

    @Test
    fun `only reminders missed in the last day come late`() {
        fun far(vararg minutes: Int) = listOf(event("far", "10:00", reminders = minutes.toList()).copy(start = at("10:00", day.plusDays(1)), end = at("11:00", day.plusDays(1))))
        assertEquals(listOf("ev:work|far:1800"), late(far(30 * 60), fired = emptySet()).map { it.id })
        // Missed more than a day ago: its shown id may be forgotten by now, so it never comes late.
        assertTrue(late(far(60 * 60), fired = emptySet()).isEmpty())
    }

    @Test
    fun `an earlier reminder that never showed doesn't come late after the later one did`() {
        val ev = listOf(event("c", "08:30", reminders = listOf(60, 40)))
        assertTrue(late(ev, fired = setOf("ev:work|c:40")).isEmpty())
    }

    private fun birthday(id: String, cal: String = "me#birthdays", reminders: List<Int>? = emptyList()) = CalEvent(
        cal, id, "Verjaardag van $id", start = Dates.startOfDay(day.plusDays(1), zone), end = Dates.startOfDay(day.plusDays(2), zone),
        allDay = true, eventType = "birthday", reminders = reminders,
    )

    @Test
    fun `birthdays notify at Planner's own time unless Google has reminders on them`() {
        val s = settings.copy(notify = NotifySettings(birthdayAlerts = listOf(BirthdayAlert(1, "20:00"), BirthdayAlert(0, "08:30"))))
        val r = Reminders.build(ScheduleInput(calendars, listOf(birthday("a"), birthday("b", reminders = listOf(900))), emptyList(), emptyList()), s, now, zone, horizon = 3 * Dates.DAY)
        assertEquals(listOf("ev:me#birthdays|b:900", "ev:me#birthdays|a:b1@20:00", "ev:me#birthdays|a:b0@08:30"), r.map { it.id })
        assertEquals(listOf(at("09:00"), at("20:00"), at("08:30", day.plusDays(1))), r.map { it.at })
        assertEquals(ReminderKind.BIRTHDAY, r[0].kind)
        // Off, or the calendar hidden: nothing. The events switch leaves birthdays alone.
        val off = Reminders.build(ScheduleInput(calendars, listOf(birthday("a")), emptyList(), emptyList()), settings.copy(notify = NotifySettings(birthdays = false)), now, zone)
        assertTrue(off.isEmpty())
        val hidden = settings.copy(cal = mapOf("me#birthdays" to CalendarPref(on = false)))
        assertTrue(Reminders.build(ScheduleInput(calendars, listOf(birthday("a")), emptyList(), emptyList()), hidden, now, zone).isEmpty())
        val noEvents = settings.copy(notify = NotifySettings(events = false))
        assertEquals(1, Reminders.build(ScheduleInput(calendars, listOf(birthday("a")), emptyList(), emptyList()), noEvents, now, zone).size)
    }

    @Test
    fun `birthday notifications are cleaned, and a new one takes the first lead not used yet`() {
        assertEquals(listOf(BirthdayAlert()), NotifySettings.cleanAlerts(listOf(BirthdayAlert(3, "09:00"))))
        assertEquals(
            listOf(BirthdayAlert(0, "09:00"), BirthdayAlert(7, "18:00")),
            NotifySettings.cleanAlerts(listOf(BirthdayAlert(0, "09:00"), BirthdayAlert(7, "18:00"), BirthdayAlert(0, "09:00"), BirthdayAlert(1, "25:00"))),
        )
        assertEquals(BirthdayAlert(1, "09:00"), NotifySettings.nextAlert(listOf(BirthdayAlert())))
        assertEquals(BirthdayAlert(0, "20:00"), NotifySettings.nextAlert(listOf(BirthdayAlert(0, "09:00"), BirthdayAlert(1, "20:00"))))
    }

    @Test
    fun `a calendar or project switched off gives no events or tasks, birthdays and the timer follow their own switch`() {
        val s = settings.copy(
            cal = mapOf("work" to CalendarPref(notify = false), "me#birthdays" to CalendarPref(notify = false)),
            projects = listOf(Project("p1", "Algemeen", "#3949AB", notify = false), Project("p2", "Ander", "#000000")),
        )
        val other = task("t2", ps = "2026-11-28T14:00:00+01:00").copy(projectId = "p2")
        val entry = TimeEntry("e1", "p1", "Werk", start = at("07:00"), running = true)
        val r = Reminders.build(
            ScheduleInput(
                calendars,
                listOf(event("a", "10:00"), event("s", "11:00", reminders = listOf(0), cal = "slots"), birthday("b")),
                listOf(task("t1", ps = "2026-11-28T14:00:00+01:00", deadline = "2026-11-28"), other),
                listOf(entry),
            ),
            s, now, zone,
        )
        assertEquals(listOf("ev:slots|s:0", "plan:t2:2026-11-28T14:00:00+01:00", "long:e1", "ev:me#birthdays|b:b0@09:00", "late:t2:2026-11-28T14:00:00+01:00:2026-11-29"), r.map { it.id })
    }

    @Test
    fun `an open task planned before a day is notified again that day at the all-day time`() {
        val old = task("old", ps = "2026-11-26T11:00:00+01:00").copy(pe = "2026-11-26T12:00:00+01:00")
        val today = task("today", ps = "2026-11-28T10:00:00+01:00").copy(pe = "2026-11-28T11:00:00+01:00")
        val done = task("done", ps = "2026-11-26", status = "complete")
        // With a deadline it leaves the calendar after its day and has its deadline notice (Wim, 2026-12-12).
        val due = task("due", ps = "2026-11-26", deadline = "2026-12-20")
        val late = build(tasks = listOf(old, today, done, due)).filter { it.kind == ReminderKind.OVERDUE }
        assertEquals(
            listOf("late:old:2026-11-26T11:00:00+01:00:2026-11-28", "late:old:2026-11-26T11:00:00+01:00:2026-11-29", "late:today:2026-11-28T10:00:00+01:00:2026-11-29"),
            late.map { it.id },
        )
        assertEquals(listOf(at("09:00"), at("09:00", day.plusDays(1)), at("09:00", day.plusDays(1))), late.map { it.at })
        assertEquals(Dates.parse("2026-11-26T11:00:00+01:00", zone), late[0].whenMs)
        assertEquals("task:old", late[0].target)
        val off = settings.copy(notify = NotifySettings(taskPlanning = false))
        assertTrue(build(tasks = listOf(old), s = off).isEmpty())
    }

    @Test
    fun `a whole day's reminder comes after the phone was off at its time, never for what was planned later that day`() {
        val ten = at("10:00")
        val off = Reminders.Gap(at("22:00", day.minusDays(1)), ten - Dates.MINUTE)
        val tasks = listOf(
            task("a", ps = "2026-11-28"),
            task("b", ps = "2026-11-26"),
            task("c", deadline = "2026-11-28"),
            task("d", deadline = "2026-11-27"),
        )
        val s = settings.copy(notify = settings.notify.copy(allDayTime = "09:00", lead = 0))
        fun run(now: Long = ten, gap: Reminders.Gap? = off, fired: Set<String>? = emptySet()) =
            Reminders.build(ScheduleInput(calendars, emptyList(), tasks, emptyList()), s, now, zone, fired = fired, gap = gap).filter { it.at < now + Dates.MINUTE }.map { it.title }.sorted()
        assertEquals(listOf("Taak a", "Taak b", "Taak c"), run())
        assertEquals("on all morning", emptyList<String>(), run(gap = null))
        assertEquals("long after the start", emptyList<String>(), run(now = ten + Dates.HOUR))
        assertEquals("off after nine", emptyList<String>(), run(gap = Reminders.Gap(at("09:30"), ten)))
        assertEquals(emptyList<String>(), run(fired = setOf("plan:a:2026-11-28", "late:b:2026-11-26:2026-11-28", "due:c:2026-11-28")))
        assertEquals(emptyList<String>(), run(fired = null))
    }

    @Test
    fun `the time the phone was off is known by its start`() {
        val h = Dates.HOUR
        fun run(kept: String?, now: Long, boot: Long, loaded: Boolean = true) = Reminders.markRun(kept, now, boot, loaded)
        val on = run(null, 10 * h, h)
        assertEquals(null, Reminders.gapOf(on))
        // Closed for hours but on: the alarms stood.
        assertEquals(null, Reminders.gapOf(run(on, 16 * h, h)))
        // Not before something was loaded, however long that takes; from then on that moment stays.
        val back = run(on, 20 * h, 19 * h, loaded = false)
        assertEquals(null, Reminders.gapOf(back))
        val seen = run(back, 21 * h, 19 * h)
        assertEquals(Reminders.Gap(10 * h, 19 * h, 21 * h), Reminders.gapOf(seen))
        assertEquals(Reminders.Gap(10 * h, 19 * h, 21 * h), Reminders.gapOf(run(seen, 23 * h, 19 * h, loaded = false)))
        assertEquals(Reminders.Gap(23 * h, 24 * h, 25 * h), Reminders.gapOf(run(run(seen, 23 * h, 19 * h), 25 * h, 24 * h)))
        assertEquals(null, Reminders.gapOf(run("x", h, 0)))
    }
}
