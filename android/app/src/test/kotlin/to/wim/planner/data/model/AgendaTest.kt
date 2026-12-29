package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.watch.DayPart
import java.time.LocalDate
import java.time.ZoneId

class AgendaTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-11-28")
    private val settings = PlannerSettings(
        projects = listOf(Project("p1", "Algemeen", "#3949AB", slotCal = "slots"), Project("p2", "Privé", "#00897B")),
    )
    private val calendars = listOf(CalendarInfo("work", "Werk", color = "#039BE5"), CalendarInfo("slots", "Tijdsloten"))

    private fun at(hm: String, d: LocalDate = day) = Dates.parse("${d}T$hm:00", zone)!!

    private fun iso(hm: String) = "2026-11-28T$hm:00+01:00"

    private fun event(id: String, from: String, to: String, title: String = id, free: Boolean = false, location: String = "") =
        CalEvent("work", id, title, location = location, start = at(from), end = at(to), free = free)

    private fun task(id: String, ps: String?, pe: String? = null, project: String = "p1", title: String = id, status: String = "to_do") = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = project, sourceKey = "notion:db",
        title = title, statusGroup = status, planProp = "Plan", ps = ps, pe = pe,
    )

    private fun input(events: List<CalEvent>, tasks: List<Task>) = ScheduleInput(calendars, events, tasks, emptyList())

    private fun membership(i: ScheduleInput) = MembershipRules.compute(i.events, i.tasks, settings, emptyMap(), zone)

    @Test
    fun `a day lists all-day items first, then by start, with loose tasks and their project colour`() {
        val i = input(
            listOf(event("b", "13:00", "14:00"), CalEvent("work", "a", "Feestdag", start = at("00:00"), end = at("00:00", day.plusDays(1)), allDay = true)),
            listOf(task("t1", iso("10:00"), iso("11:00")), task("other", iso("09:00"), project = "p2"), task("done", iso("09:00"), status = "complete")),
        )
        val items = Agenda.day(day, i, membership(i), settings, zone)
        // Every project's tasks show: the calendar has no project filter since 2026-12-08.
        assertEquals(listOf("work|a", "task:other", "task:t1", "work|b"), items.map { it.key })
        assertEquals("#00897B", items[1].color)
        assertEquals("#3949AB", items[2].color)
        assertEquals("#039BE5", items[3].color)
    }

    @Test
    fun `an event over several days tells on each day only what counts there (Wim, 2026-12-29)`() {
        val last = day.plusDays(3)
        val trip = CalEvent("work", "trip", "Reis", start = at("19:30"), end = at("19:00", last))
        val i = input(listOf(trip, CalEvent("work", "meet", "Overleg", start = at("10:00", day.plusDays(1)), end = at("11:00", day.plusDays(1)))), emptyList())
        fun line(d: LocalDate) = Agenda.day(d, i, membership(i), settings, zone).first { it.key == "work|trip" }
        assertEquals(DayPart.FIRST, line(day).part(day, zone))
        assertEquals(DayPart.MIDDLE, line(day.plusDays(1)).part(day.plusDays(1), zone))
        assertEquals(DayPart.LAST, line(last).part(last, zone))
        assertEquals(WidgetLine.Kind.ALL_DAY, WidgetLine.of(line(day), day, zone))
        assertEquals(last, DayPart.lastDay(trip.start, trip.end, zone))
        // It is next until it starts; then what comes during it is.
        assertEquals("work|trip", Agenda.next(at("12:00"), i, membership(i), settings, zone)?.key)
        assertEquals("work|meet", Agenda.next(at("20:00"), i, membership(i), settings, zone)?.key)
    }

    @Test
    fun `a night shows both times on its first day and its end on the next`() {
        val next = day.plusDays(1)
        assertNull(DayPart.of(at("22:00"), at("02:00", next), day, zone))
        assertEquals(DayPart.LAST, DayPart.of(at("22:00"), at("02:00", next), next, zone))
        // An end at midnight belongs to the day before.
        assertNull(DayPart.of(at("22:00"), at("00:00", next), day, zone))
        assertEquals(DayPart.LAST, DayPart.of(at("19:30"), at("00:00", day.plusDays(3)), day.plusDays(2), zone))
    }

    @Test
    fun `upcoming skips empty days, ended items and repeats of an item that runs past midnight`() {
        val tomorrow = day.plusDays(1)
        val night = CalEvent("work", "night", "Nacht", start = at("23:00"), end = at("01:00", tomorrow))
        val i = input(
            listOf(event("gone", "08:00", "09:00"), night, CalEvent("work", "later", "Later", start = at("10:00", day.plusDays(3)), end = at("11:00", day.plusDays(3)))),
            emptyList(),
        )
        val up = Agenda.upcoming(at("12:00"), 7, i, membership(i), settings, zone)
        assertEquals(listOf(day, day.plusDays(3)), up.map { it.first })
        assertEquals(listOf("work|night"), up[0].second.map { it.key })
        assertTrue(Agenda.upcoming(at("12:00"), 2, i, membership(i), settings, zone).none { it.first == day.plusDays(3) })
    }

    @Test
    fun `next is the first timed item that has not ended`() {
        val i = input(listOf(event("a", "09:00", "10:00"), event("b", "13:00", "14:00")), emptyList())
        assertEquals("work|a", Agenda.next(at("09:30"), i, membership(i), settings, zone)?.key)
        assertEquals("work|b", Agenda.next(at("10:00"), i, membership(i), settings, zone)?.key)
        assertNull(Agenda.next(at("15:00"), i, membership(i), settings, zone))
    }

    @Test
    fun `the load counts busy minutes, not free events or all-day items`() {
        val i = input(
            listOf(event("a", "09:00", "10:30"), event("free", "11:00", "12:00", free = true)),
            listOf(task("t1", iso("14:00"), iso("14:30")), task("allday", "2026-11-28")),
        )
        assertEquals(120L, Agenda.load(day, i, membership(i), settings, zone))
    }

    @Test
    fun `search needs every word, in a task title, its project or an event`() {
        val i = input(
            listOf(event("a", "09:00", "10:00", title = "Overleg team", location = "Gent")),
            listOf(task("t1", null, title = "Offerte schrijven"), task("t2", null, title = "Offerte nakijken", status = "complete")),
        )
        val (tasks, events) = Agenda.search("offerte algemeen", i, settings)
        assertEquals(listOf("t1"), tasks.map { it.id })
        assertTrue(events.isEmpty())
        assertEquals(listOf("a"), Agenda.search("  overleg GENT ", i, settings).second.map { it.id })
        assertEquals(emptyList<Task>() to emptyList<CalEvent>(), Agenda.search("   ", i, settings))
    }

    @Test
    fun `search passes over accents, reads the description and puts titles that begin with it first`() {
        val i = input(
            listOf(
                event("cafe", "09:00", "10:00", title = "Café bezoek"),
                event("note", "11:00", "12:00", title = "Lunch").copy(description = "In het café op de hoek"),
                event("mid", "10:00", "11:00", title = "Naar het cafe"),
                event("begin", "15:00", "16:00", title = "Cafe openen"),
            ),
            listOf(task("late", "2026-11-30", title = "Offerte B"), task("soon", "2026-11-28", title = "Offerte A"), task("past", "2026-11-20", title = "Offerte C"), task("none", null, title = "Offerte D"), task("in", "2026-11-28", title = "Nieuwe offerte")),
        )
        val now = at("08:00")
        assertEquals(listOf("cafe", "begin", "mid", "note"), Agenda.search("cafe", i, settings, now = now, zone = zone).second.map { it.id })
        assertEquals(listOf("cafe", "begin", "mid", "note"), Agenda.search("CAFÉ", i, settings, now = now, zone = zone).second.map { it.id })
        assertEquals(listOf("soon", "late", "past", "none", "in"), Agenda.search("offerte", i, settings, now = now, zone = zone).first.map { it.id })
    }

    @Test
    fun `search shows the nearest events first, upcoming before past`() {
        val i = input(
            listOf(
                event("early", "08:00", "09:00", title = "Klantgesprek"),
                event("before", "10:00", "11:00", title = "Klantgesprek"),
                event("now", "11:30", "12:30", title = "Klantgesprek"),
                event("later", "15:00", "16:00", title = "Klantgesprek"),
                event("soon", "13:00", "14:00", title = "Klantgesprek"),
            ),
            emptyList(),
        )
        val now = at("12:00")
        assertEquals(listOf("now", "soon", "later", "before", "early"), Agenda.search("klant", i, settings, now = now).second.map { it.id })
    }

    @Test
    fun eventsLoadedOnlyInsideTheLoadedRange() {
        assertTrue(Agenda.eventsLoaded(100, 400, 100, 200))
        assertTrue(Agenda.eventsLoaded(100, 400, 300, 400))
        assertFalse(Agenda.eventsLoaded(100, 400, 400, 500))
        assertFalse(Agenda.eventsLoaded(100, 400, 0, 100))
        assertFalse(Agenda.eventsLoaded(0, 0, 0, 100))
    }

    @Test
    fun `the planning view lists days with something on them, today always`() {
        val days = (0L until 5L).map { day.plusDays(it) }
        val later = CalEvent("work", "later", "Later", start = at("10:00", day.plusDays(2)), end = at("11:00", day.plusDays(2)))
        val far = CalEvent("work", "far", "Ver", start = at("10:00", day.plusDays(4)), end = at("11:00", day.plusDays(4)))
        val i = input(listOf(later, far), emptyList())
        val today = day.plusDays(1)
        val list = Agenda.schedule(days.dropLast(1), today, i, membership(i), settings, zone)
        assertEquals(listOf(today, day.plusDays(2)), list.map { it.first })
        assertTrue(list[0].second.isEmpty())
        assertEquals(listOf("work|later"), list[1].second.map { it.key })
    }

    @Test
    fun `days gives each day what day alone gives, leaving out what lies outside the days`() {
        val next = day.plusDays(1)
        val i = input(
            listOf(
                event("a", "09:00", "10:00"),
                CalEvent("work", "b", "b", start = at("11:00", next), end = at("12:00", next)),
                CalEvent("work", "far", "far", start = at("09:00", day.plusDays(30)), end = at("10:00", day.plusDays(30))),
                CalEvent("work", "long", "long", start = at("00:00", day.minusDays(3)), end = at("00:00", next.plusDays(1)), allDay = true),
            ),
            listOf(task("t1", iso("10:00"), iso("11:00")), task("later", "2027-01-05")),
        )
        val m = membership(i)
        val both = Agenda.days(listOf(day, next), i, m, settings, zone)
        assertEquals(Agenda.day(day, i, m, settings, zone), both[day])
        assertEquals(Agenda.day(next, i, m, settings, zone), both[next])
        assertEquals(listOf("work|long", "work|a", "task:t1"), both[day]!!.map { it.key })
        assertEquals(listOf("work|long", "work|b"), both[next]!!.map { it.key })
        assertTrue(Agenda.days(emptyList(), i, m, settings, zone).isEmpty())
    }

    @Test
    fun planningItemsGrowWithTheirLengthUpToACapAndAllDayItemsAreOneSlimLine() {
        assertEquals(44, ScheduleItemSize.height(0))
        assertEquals(61, ScheduleItemSize.height(60))
        assertEquals(78, ScheduleItemSize.height(120))
        assertEquals(112, ScheduleItemSize.height(600))
        assertEquals(36, ScheduleItemSize.height(null))
        assertTrue(ScheduleItemSize.height(30) < ScheduleItemSize.height(90))
    }

    @Test
    fun `a task with a start and no end takes half an hour and shows only its start`() {
        val noEnd = task("n", iso("11:30"))
        val service = task("s", iso("12:00"), iso("13:00")).copy(planWhere = TaskDates.SERVICE)
        val timed = task("t", iso("14:00"), iso("15:00"))
        val i = input(emptyList(), listOf(noEnd, service, timed))
        val items = Agenda.day(day, i, membership(i), settings, zone).associateBy { it.key }
        assertTrue(Planning.noEnd(noEnd))
        assertTrue(Planning.noEnd(service))
        assertFalse(Planning.noEnd(timed))
        assertFalse(Planning.noEnd(task("d", "2026-11-28")))
        assertEquals(at("12:00"), items.getValue("task:n").end)
        assertEquals(at("12:30"), items.getValue("task:s").end)
        assertEquals(at("15:00"), items.getValue("task:t").end)
    }

    @Test
    fun `widget lines - a task one small line, an all-day event its title only`() {
        val i = input(
            listOf(event("e", "09:00", "10:00"), CalEvent("work", "a", "Feestdag", start = at("00:00"), end = at("00:00", day.plusDays(1)), allDay = true)),
            listOf(task("t", iso("11:30")), task("d", "2026-11-28")),
        )
        val kinds = Agenda.day(day, i, membership(i), settings, zone).associate { it.key to WidgetLine.of(it, day, zone) }
        assertEquals(WidgetLine.Kind.EVENT, kinds["work|e"])
        assertEquals(WidgetLine.Kind.ALL_DAY, kinds["work|a"])
        assertEquals(WidgetLine.Kind.TASK, kinds["task:t"])
        assertEquals(WidgetLine.Kind.TASK, kinds["task:d"])
    }

    @Test
    fun `a slot is as light as an appointment in the widgets`() {
        val plain = AgendaItem("e", "Afspraak", at("09:00"), at("10:00"), false, "#336699", event = event("e", "09:00", "10:00"))
        assertEquals(0.3f, WidgetLine.alpha(plain, 0.3f), 0.001f)
        assertEquals(0.3f, WidgetLine.alpha(plain.copy(slot = true), 0.3f), 0.001f)
    }

    @Test
    fun `open tasks planned before today come to today, first, and leave their old day (Wim, 2026-12-08)`() {
        val today = day.plusDays(1)
        val inSlot = "c".repeat(32)
        val slot = CalEvent("slots", "s1", "Algemeen", start = at("14:00"), end = at("16:00"), description = Slots.format("Algemeen", listOf("Logo" to "https://www.notion.so/$inSlot")))
        val i = input(
            listOf(slot),
            listOf(
                task("loose", iso("10:00"), iso("11:00"), title = "Offerte"),
                task("older", "2026-11-27", title = "Factuur"),
                task(inSlot, iso("14:00"), iso("16:00"), title = "Logo"),
                task("done", iso("10:00"), status = "complete"),
                task("now", "${today}T09:00:00+01:00", "${today}T10:00:00+01:00", title = "Vanochtend"),
            ),
        )
        val m = membership(i)
        assertTrue(Planning.plannedPast(i.tasks[0], today, zone))
        assertFalse(Planning.plannedPast(i.tasks[4], today, zone))
        assertFalse(Planning.plannedPast(i.tasks[3], today, zone))

        val items = Agenda.day(today, i, m, settings, zone, today)
        assertEquals(listOf("task:older", "task:loose", "task:$inSlot", "task:now"), items.map { it.key })
        assertEquals(listOf(true, true, true, false), items.map { it.overdue })
        assertTrue(items.take(3).all { it.allDay && it.start == Dates.startOfDay(today, zone) })

        // On their old day they stay too, loose and in the slot (Wim, 2026-12-12), not as overdue.
        val old = Agenda.day(day, i, m, settings, zone, today)
        assertEquals(listOf("task:loose", "slots|s1"), old.map { it.key })
        assertEquals(listOf(inSlot), old[1].tasks.map { it.id })
        assertTrue(old.none { it.overdue })
        // After their day they fade there; on today they don't.
        val later = Dates.startOfDay(today, zone) + 9 * Dates.HOUR
        assertTrue(Agenda.past(old[0], later, zone))
        assertTrue(Agenda.past(old[1], later, zone))
        assertFalse(Agenda.past(items[0], later, zone))
        assertFalse(Agenda.past(old[0], Dates.startOfDay(today, zone) - 1, zone))
        // The month view and the widgets bring them along too.
        assertEquals(3, Agenda.days(listOf(today), i, m, settings, zone, today).getValue(today).count { it.overdue })
        assertEquals(3, Agenda.upcoming(Dates.startOfDay(today, zone) + 12 * Dates.HOUR, 1, i, m, settings, zone)[0].second.count { it.overdue })
    }

    @Test
    fun `an open task from an earlier day is a separate item on today, never one bar over the days (Wim, 2026-12-22)`() {
        val today = day.plusDays(2)
        val now = Dates.startOfDay(today, zone) + 14 * Dates.HOUR
        val week = (-1L..3L).map { day.plusDays(it) }
        fun row(t: Task): List<List<Any>> {
            val i = input(emptyList(), listOf(t))
            val days = Agenda.days(week, i, membership(i), settings, zone, today)
            return to.wim.planner.ui.calendar.MonthLayout.week(week.map { days.getValue(it) }, 9, { it.barKey }, compareBy { it.place }).bars
                .sortedBy { it.first }.map { listOf(it.first, it.last, it.item.overdue, Agenda.past(it.item, now, zone)) }
        }
        // Faded on its own day, active on today, nothing on the days between.
        val onToday = listOf(3, 3, true, false)
        assertEquals(listOf(listOf(2, 2, false, true), onToday), row(task("yesterday", day.plusDays(1).toString())))
        assertEquals(listOf(listOf(1, 1, false, true), onToday), row(task("before", day.toString())))
        assertEquals(listOf(listOf(1, 1, false, true), onToday), row(task("ten", iso("10:00"), iso("11:00"))))
        // Planned over two days: those stay one bar.
        assertEquals(listOf(listOf(0, 1, false, true), onToday), row(task("two", day.minusDays(1).toString(), day.toString())))
    }

    @Test
    fun `a past planned task with a deadline stays on its own day and does not come to today (Wim, 2026-12-12)`() {
        val today = day.plusDays(1)
        val inSlot = "c".repeat(32)
        val slot = CalEvent("slots", "s1", "Algemeen", start = at("14:00"), end = at("16:00"), description = Slots.format("Algemeen", listOf("Logo" to "https://www.notion.so/$inSlot")))
        val planOnly = task("plan", iso("10:00"), iso("11:00"), title = "Offerte")
        val withDeadline = task("due", iso("10:00"), iso("11:00"), title = "Factuur").copy(deadline = today.plusDays(5).toString())
        val lateDeadline = task("late", iso("10:00"), iso("11:00"), title = "Aangifte").copy(deadline = day.minusDays(3).toString())
        val slotDeadline = task(inSlot, iso("14:00"), iso("16:00"), title = "Logo").copy(deadline = today.toString())
        val i = input(listOf(slot), listOf(planOnly, withDeadline, lateDeadline, slotDeadline))
        val m = membership(i)
        assertTrue(Planning.carriesOver(planOnly, today, zone))
        assertFalse(Planning.carriesOver(withDeadline, today, zone))
        assertFalse(Planning.carriesOver(lateDeadline, today, zone))
        assertEquals(listOf("task:plan"), Agenda.day(today, i, m, settings, zone, today).map { it.key })
        // On its own day it stays, loose or in its slot.
        val old = Agenda.day(day, i, m, settings, zone, today)
        assertEquals(listOf("task:late", "task:due", "task:plan", "slots|s1"), old.map { it.key })
        assertEquals(listOf(inSlot), old[3].tasks.map { it.id })
    }

    @Test
    fun `a time slot holding open tasks fades only after its day, an event at its end (Wim, 2026-12-12)`() {
        val slotTask = "d".repeat(32)
        val slot = CalEvent("slots", "s2", "Algemeen", start = at("08:00"), end = at("09:00"), description = Slots.format("Algemeen", listOf("Mail" to "https://www.notion.so/$slotTask")))
        val i = input(listOf(event("gone", "08:00", "09:00"), slot), listOf(task(slotTask, iso("08:00"), iso("09:00"), title = "Mail")))
        val m = membership(i)
        val items = Agenda.day(day, i, m, settings, zone, day)
        val ev = items.first { it.key == "slots|s2" }
        val plain = items.first { it.event?.id == "gone" }
        assertFalse(Agenda.past(ev, at("13:00"), zone))
        assertFalse(Agenda.past(ev, Dates.startOfDay(day.plusDays(1), zone) - 1, zone))
        assertTrue(Agenda.past(ev, Dates.startOfDay(day.plusDays(1), zone), zone))
        assertTrue(Agenda.past(plain, at("13:00"), zone))
        assertTrue("an empty slot fades at its end", Agenda.past(ev.copy(tasks = emptyList()), at("13:00"), zone))
        // A slot ending at midnight belongs to the day before.
        assertEquals(Dates.startOfDay(day.plusDays(1), zone), Planning.fadeAt(Dates.startOfDay(day.plusDays(1), zone), true, zone))
        // A meeting holding open tasks too (Wim, 2026-12-12).
        assertFalse(Agenda.past(plain.copy(tasks = i.tasks), at("13:00"), zone))
        // A task fades only after its day.
        assertFalse(Agenda.past(AgendaItem("task:x", "x", at("08:00"), at("09:00"), false, null, task = i.tasks[0]), at("13:00"), zone))
        assertTrue(Agenda.past(AgendaItem("task:x", "x", at("08:00"), at("09:00"), false, null, task = i.tasks[0]), Dates.startOfDay(day.plusDays(1), zone), zone))
    }

    @Test
    fun `an open task whose time passed today stays in the widgets' list, a done one or an ended event does not (Wim, 2026-12-08)`() {
        val slotTask = "d".repeat(32)
        val slot = CalEvent("slots", "s2", "Algemeen", start = at("08:00"), end = at("09:00"), description = Slots.format("Algemeen", listOf("Mail" to "https://www.notion.so/$slotTask")))
        val i = input(
            listOf(event("gone", "08:00", "09:00"), slot),
            listOf(task("noon", iso("12:00"), title = "Google-taak"), task("done", iso("10:00"), iso("11:00"), status = "complete"), task(slotTask, iso("08:00"), iso("09:00"), title = "Mail")),
        )
        val up = Agenda.upcoming(at("13:00"), 1, i, membership(i), settings, zone)
        assertEquals(listOf("slots|s2", "task:noon"), up[0].second.map { it.key })
        assertFalse(up[0].second[1].overdue)
    }

    @Test
    fun `events you or the calendar's owner declined are left out`() {
        val no = listOf(Attendee("me@a.be", self = true, response = "declined"))
        val ownerNo = listOf(Attendee("Work@b.be", response = "declined"), Attendee("me@a.be", self = true, response = "accepted"))
        val i = input(
            listOf(
                event("keep", "09:00", "10:00"),
                event("mine", "10:00", "11:00").copy(attendees = no),
                CalEvent("work@b.be", "owner", "Owner", start = at("11:00"), end = at("12:00"), attendees = ownerNo),
                CalEvent("work@b.be", "other", "Other", start = at("12:00"), end = at("13:00"), attendees = listOf(Attendee("x@b.be", response = "declined"))),
            ),
            emptyList(),
        )
        assertEquals(listOf("work|keep", "work@b.be|other"), Agenda.day(day, i, membership(i), settings, zone).map { it.key })
    }

    @Test
    fun `the all-day events of a day share one line in the widgets, the first with how many more (Wim, 2026-12-29)`() {
        fun whole(id: String) = CalEvent("work", id, id, start = at("00:00"), end = at("00:00") + 24 * Dates.HOUR, allDay = true)
        val i = input(listOf(whole("a"), whole("b"), whole("c"), event("meeting", "09:00", "10:00")), listOf(task("t", "2026-12-04")))
        val items = Agenda.day(day, i, membership(i), settings, zone)
        val folded = Agenda.foldAllDay(items)
        assertEquals(1, folded.count { it.event?.allDay == true })
        assertEquals("a" to 2, folded.first { it.event?.allDay == true }.let { it.title to it.more })
        // What has a time and what is still to do keep their own line, and one all-day event stays as it is.
        assertEquals(items.filter { it.event?.allDay != true }, folded.filter { it.event?.allDay != true })
        assertEquals(listOf("a" to 0, "b" to 1), Agenda.foldAllDay(items, 2).filter { it.allDayEvent }.map { it.title to it.more })
        assertEquals(items, Agenda.foldAllDay(items, 3))
        val one = items.filter { it.title != "b" && it.title != "c" }
        assertEquals(one, Agenda.foldAllDay(one))
    }
}
