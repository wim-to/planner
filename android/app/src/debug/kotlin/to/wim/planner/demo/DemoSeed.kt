package to.wim.planner.demo

import to.wim.planner.data.api.CuUser
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.PropDef
import to.wim.planner.data.api.SelectOption
import to.wim.planner.data.model.Attendee
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.ExtraProp
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.repo.MemoryRoutines
import to.wim.planner.data.repo.PlannerData
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutinesConf
import to.wim.planner.data.model.Supply
import to.wim.planner.data.model.s
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * The made-up calendar, tasks and time entries of demo mode (debug builds only, docs/testing.md):
 * three projects (Notion, ClickUp and a time database), a busy working week around [today], a
 * running timer, a holiday period full of all-day items around [yearEnd] (28 December, the week
 * that once made the week swipe stick) and another busy all-day week two weeks after [today], so
 * every swipe test crosses one. Plain Kotlin, tested on the JVM.
 */
class DemoSeed(
    private val today: LocalDate,
    private val zone: ZoneId,
    private val now: Long,
    private val yearEnd: LocalDate = defaultYearEnd(today),
    /** No events, tasks or time entries: the empty states. */
    private val empty: Boolean = false,
    /** This many more appointments on each of the coming two weeks' days. */
    private val busy: Int = 0,
) {
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun iso(d: LocalDate, h: Int, m: Int = 0) = Dates.offsetIso(at(d, h, m), zone)

    /** The first day with events and the day after the last. */
    val from: LocalDate get() = minOf(today.minusDays(60), yearEnd.minusDays(40))
    val to: LocalDate get() = maxOf(today.plusDays(120), yearEnd.plusDays(40))

    fun settings(theme: String = "system", lang: String = "nl", view: String = "week") = PlannerSettings(
        theme = theme,
        lang = lang,
        view = view,
        cal = mapOf(ME to CalendarPref(true, "#2D7FF9"), TEAM to CalendarPref(true, "#00796B"), HOLIDAYS to CalendarPref(true, "#C2185B")),
        projects = listOf(
            Project(
                "p1", "Klant Delta", "#2D7FF9",
                slotCal = SLOTS,
                sources = listOf(NotionSource("db1", "Taken Delta", "Planning", "Deadline")),
                time = TimeConfig(
                    "tdb", "Omschrijving", "Datum", "Status", "Loopt", "Klaar", dbTitle = "Tijd Delta",
                    extraProps = listOf(ExtraProp("Fase", "select", true), ExtraProp("Factureerbaar", "checkbox"), ExtraProp("Notitie", "rich_text")),
                ),
                // A weekly goal, so Tijd shows what is left to do and to plan.
                weekGoal = 20.0,
            ),
            Project("p2", "Website herwerken", "#B5531C", slotCal = SLOTS, sources = listOf(ClickUpSource("list", "l1", "Sprint", team = "t1"))),
            Project("p3", "Administratie met een heel lange projectnaam", "#7B1FA2", sources = listOf(NotionSource("db3", "Admin", "Planning", "Deadline"))),
        ),
        routines = RoutinesConf("0", ROUTINES_DB, ROUTINES_LOG, "Routines", "Routines log"),
    )

    /**
     * The demo's routines (Settings › Routines points at their two databases): medication twice a
     * day, vitamin D, plants on Wednesday and Saturday, water 8 times a day, sport 3 times a week and
     * a paused one, with three weeks of log (a missed evening and a skipped day among them).
     */
    fun routines(): MemoryRoutines {
        val m = MemoryRoutines()
        m.databases[ROUTINES_DB] = "Routines" to Routines.routinesDbProps()
        m.databases[ROUTINES_LOG] = "Routines log" to Routines.logDbProps(ROUTINES_DB)
        if (empty) return m
        val list = listOf(
            Routine(name = "Medicatie", icon = "pill", times = listOf("08:00", "20:00"), keep = true, supply = Supply(10.0, "pil(len)", pack = 28.0, warnDays = 7)),
            Routine(name = "Vitamine D", icon = "health", times = listOf("08:00")),
            Routine(name = "Planten water geven", icon = "plant", times = listOf("18:00"), repeat = "days", days = listOf(3, 6), always = true),
            Routine(name = "Glas water", icon = "drop", repeat = "count", count = 8, period = "day"),
            Routine(name = "Sporten", icon = "fitness", repeat = "count", count = 3, period = "week"),
            Routine(name = "Back-up controleren", icon = "save", times = listOf("09:00"), repeat = "every", every = 7, from = today.toString(), paused = true),
        ).map { r -> Routines.normalize(r).let { it.copy(id = m.add(ROUTINES_DB, Routines.props(it, supplyColumns = true)).s("id")) } }
        val (meds, vitD, plants, water, sport) = list
        var n = 0
        fun log(r: Routine, d: LocalDate, time: String?, state: String = "done", count: Int = 1) {
            // Ticked off a little before or after the moment, as a person does (the history's "Gedaan om …").
            val ticked = time?.takeIf { state != "planned" }?.let {
                d.atTime(java.time.LocalTime.parse(it)).plusMinutes(((n++ * 17) % 50 - 30).toLong()).atZone(zone).toInstant().toString()
            }
            m.add(ROUTINES_LOG, Routines.logProps(r, RoutineLog("", r.key, d.toString(), time, state, count), Routines.zoneOffset(d, zone)), ticked)
        }
        for (i in 1..20L) {
            val d = today.minusDays(i)
            when (i) {
                9L -> { log(meds, d, "08:00", "skipped"); log(meds, d, "20:00", "skipped") }
                5L -> log(meds, d, "08:00")
                else -> { log(meds, d, "08:00"); log(meds, d, "20:00") }
            }
            if (i != 3L && i != 11L) log(vitD, d, "08:00")
            if (Routines.isDue(plants, d) && i != 4L) log(plants, d, "18:00")
            log(water, d, null, count = 5 + (i % 4).toInt())
            if (d.dayOfWeek.value in setOf(1, 3, 5)) log(sport, d, null)
        }
        log(meds, today, "08:00")
        log(water, today, null, count = 3)
        // Planned in the calendar (as testers/desktop/demo-api.js): sport tonight and tomorrow morning, plants without a time.
        log(sport, today, "18:30", "planned")
        log(sport, today.plusDays(1), "07:00", "planned")
        log(plants, today.plusDays(2), null, "planned")
        return m
    }

    fun data(): PlannerData {
        val calendars = listOf(
            CalendarInfo(ME, "Wim", "#2D7FF9", "owner", true, listOf(10)),
            CalendarInfo(TEAM, "Team kalender", "#00796B", "writer"),
            CalendarInfo(HOLIDAYS, "Feestdagen in België", "#C2185B", "reader"),
            CalendarInfo(SLOTS, "Planner tijdsloten", "#455A64", "owner"),
        )
        val base = PlannerData(
            calendars = calendars,
            rangeFrom = at(from, 0),
            rangeTo = at(to, 0),
            schemas = schemas(),
            email = ME,
            // Where the all-day events were placed: the demo server places them again after a zone change.
            zone = zone.id,
            clickupUsers = mapOf("0" to CuUser("u1", "Wim")),
            updatedAt = now,
        )
        if (empty) return base
        return base.copy(events = todayEvents() + workdays() + yearEndWeek() + busyWeek() + fullDays(), tasks = tasks(), entries = entries(), recent = recent())
    }

    private fun ev(id: String, title: String, d: LocalDate, h: Int, m: Int, h2: Int, m2: Int, cal: String = ME, desc: String = "", guests: Boolean = false, loc: String = "") =
        CalEvent(
            cal, id, title, desc, loc, at(d, h, m), at(d, h2, m2),
            attendees = if (guests) listOf(Attendee(ME, "Wim", self = true, organizer = true), Attendee("an@example.com", "An Peeters"), Attendee("bert@example.com", "Bert", response = "accepted")) else emptyList(),
            joinUrl = if (guests) "https://meet.google.com/abc-defg-hij" else null,
        )

    private fun allDay(cal: String, id: String, title: String, first: LocalDate, days: Long = 1) =
        CalEvent(cal, id, title, start = at(first, 0), end = at(first.plusDays(days), 0), allDay = true, startDate = first.toString(), endDate = first.plusDays(days).toString())

    private fun todayEvents(): List<CalEvent> {
        val t = today
        val slotDesc = Slots.format("Klant Delta", listOf("Offerte uitwerken" to "https://www.notion.so/${taskId(1)}", "Mail beantwoorden" to "https://www.notion.so/${taskId(2)}"))
        return listOf(
            ev("e1", "Stand-up", t, 9, 0, 9, 15, TEAM, guests = true),
            ev("e2", "Klant Delta", t, 10, 0, 12, 0, SLOTS, desc = slotDesc),
            ev("e3", "Lunch met Sarah en de rest van het team", t, 12, 30, 13, 30, loc = "Brasserie De Markt"),
            ev("e4", "Overleg roadmap Q1", t.plusDays(1), 14, 0, 15, 30, guests = true),
            ev("e5", "Tandarts", t.plusDays(1), 8, 30, 9, 0),
            ev("e6", "Overlap A", t.plusDays(2), 11, 0, 12, 0).copy(free = true),
            ev("e7", "Overlap B", t.plusDays(2), 11, 30, 12, 30, TEAM),
            ev("e8", "Overlap C", t.plusDays(2), 11, 45, 13, 0),
            allDay(ME, "e9", "Verjaardag Lies", t),
            allDay(TEAM, "e10", "Teamdag in Gent", t.plusDays(1), 2),
            ev("e11", "Kort", t, 15, 0, 15, 10),
            ev("e12", "Avondoverleg", t.plusDays(3), 18, 0, 19, 0),
            ev("e13", "Workshop", t.minusDays(2), 13, 0, 16, 0),
        )
    }

    /** A few meetings on every working day, as a real calendar has, outside today's own events. */
    private fun workdays(): List<CalEvent> {
        val out = mutableListOf<CalEvent>()
        var d = from
        while (d.isBefore(to)) {
            val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
            if (!weekend && d != today) {
                out += ev("w-$d-1", "Overleg ${d.dayOfMonth}/${d.monthValue}", d, 9, 30, 10, 30)
                out += ev("w-$d-2", "Werkblok", d, 13, 0, 15, 0, TEAM)
                if (d.dayOfMonth % 3 == 0) out += ev("w-$d-3", "Klantgesprek", d, 16, 0, 17, 0, guests = true)
            }
            d = d.plusDays(1)
        }
        return out
    }

    /** [busy] appointments a day for two weeks, from the evening back, so today's are still to come. */
    private fun fullDays(): List<CalEvent> = (0L until 14L).flatMap { d ->
        (0 until busy).map { i ->
            val start = 23 * 60 + 40 - i * 15
            val day = today.plusDays(d)
            ev("full-$d-$i", "Druk $d.$i", day, start / 60, start % 60, (start + 15) / 60, (start + 15) % 60, loc = "Stationsstraat 12, Gent")
        }
    }

    /** The holidays around 28 December: several all-day items on every day of that week. */
    private fun yearEndWeek(): List<CalEvent> {
        val y = yearEnd.year
        val dec = LocalDate.of(y, 12, 1)
        val out = mutableListOf(
            allDay(ME, "h1", "Kerstvakantie", dec.withDayOfMonth(19), 16),
            allDay(TEAM, "h2", "Eindejaarsverlof", dec.withDayOfMonth(22), 12),
            allDay(HOLIDAYS, "h3", "Kerstmis", dec.withDayOfMonth(25)),
            allDay(HOLIDAYS, "h4", "Tweede kerstdag", dec.withDayOfMonth(26)),
            allDay(ME, "h5", "Oudejaarsavond", dec.withDayOfMonth(31)),
            allDay(HOLIDAYS, "h6", "Nieuwjaar", LocalDate.of(y + 1, 1, 1)),
        )
        val monday = yearEnd.with(DayOfWeek.MONDAY)
        for (i in 0L until 7L) {
            val d = monday.plusDays(i)
            out += allDay(ME, "h-$d-a", if (i % 2 == 0L) "Thuis" else "Op bezoek bij familie", d)
            out += allDay(TEAM, "h-$d-b", if (i < 5) "Permanentie" else "Wachtdienst", d)
        }
        return out
    }

    /** Another week full of all-day items, two weeks from today, so a swipe test always crosses one. */
    private fun busyWeek(): List<CalEvent> {
        val monday = today.plusWeeks(2).with(DayOfWeek.MONDAY)
        val out = mutableListOf(
            allDay(TEAM, "b1", "Opleiding", monday, 4),
            allDay(ME, "b2", "Beurs Kortrijk", monday.plusDays(1), 2),
            allDay(HOLIDAYS, "b3", "Vrije dag", monday.plusDays(4)),
        )
        for (i in 0L until 5L) out += allDay(ME, "b-$i", "Deadline sprint ${i + 1}", monday.plusDays(i))
        return out
    }

    private fun task(n: Int, title: String, p: String, src: String, ps: String? = null, pe: String? = null, dl: String? = null, status: String = "Te doen", group: String = "to_do", cu: Boolean = false) =
        Task(
            if (cu) "cu:abc$n" else taskId(n), if (cu) SourceKind.CLICKUP else SourceKind.NOTION, "https://www.notion.so/x", p, src, title, status, group, "#888888",
            "Planning", "Deadline", ps, pe, dl,
            people = if (n % 2 == 0) listOf(Person("u1", "Wim")) else emptyList(),
        )

    private fun tasks(): List<Task> {
        val t = today
        return listOf(
            task(1, "Offerte uitwerken", "p1", "notion:db1", iso(t, 10), iso(t, 11), t.plusDays(2).toString()),
            task(2, "Mail beantwoorden", "p1", "notion:db1", iso(t, 11), iso(t, 12)),
            task(3, "Presentatie voorbereiden voor de stuurgroep van volgende week", "p1", "notion:db1", dl = t.minusDays(1).toString()),
            task(4, "Facturen nakijken", "p3", "notion:db3", dl = t.toString()),
            task(5, "Belastingaangifte", "p3", "notion:db3", dl = t.plusDays(5).toString(), status = "Bezig", group = "in_progress"),
            task(6, "Homepage ontwerp", "p2", "clickup:list:l1", cu = true, dl = t.plusDays(1).toString()),
            task(7, "Contactformulier testen", "p2", "clickup:list:l1", cu = true),
            task(8, "SEO-check", "p2", "clickup:list:l1", ps = t.plusDays(1).toString(), cu = true),
            task(9, "Archief opruimen", "p3", "notion:db3"),
            task(10, "Backup controleren", "p3", "notion:db3", iso(t.plusDays(2), 15), iso(t.plusDays(2), 16)),
        )
    }

    private fun extra(fase: String, billable: Boolean, note: String? = null) =
        listOfNotNull("Fase" to fase, "Factureerbaar" to billable.toString(), note?.let { "Notitie" to it }).toMap()

    private fun entries(): List<TimeEntry> {
        val t = today
        return listOf(
            TimeEntry("te1", "p1", "Offerte uitwerken", at(t, 8, 0), at(t, 9, 0), taskIds = listOf(taskId(1)), url = TIME_URL, extraValues = extra("Ontwerp", true)),
            TimeEntry("te2", "p1", "Mails", at(t.minusDays(1), 9, 0), at(t.minusDays(1), 11, 30), url = TIME_URL, extraValues = extra("Bouw", false)),
            TimeEntry("te3", "p1", "Offerte uitwerken", now - 42 * 60_000, null, running = true, taskIds = listOf(taskId(1)), url = TIME_URL, extraValues = mapOf("Factureerbaar" to "true")),
        )
    }

    private fun recent(): List<TimeEntry> {
        val t = today
        return listOf(
            TimeEntry("r1", "p1", "Offerte uitwerken", at(t, 8, 0), at(t, 9, 0), taskIds = listOf(taskId(1)), url = TIME_URL, extraValues = extra("Ontwerp", true)),
            TimeEntry("r2", "p1", "Klantgesprek Vandenberghe", at(t.minusDays(1), 14, 0), at(t.minusDays(1), 15, 30), url = TIME_URL, extraValues = extra("Oplevering", true, "Onderhoudscontract besproken")),
            TimeEntry("r3", "p1", "Mails", at(t.minusDays(1), 9, 0), at(t.minusDays(1), 11, 30), url = TIME_URL, extraValues = extra("Bouw", false)),
            TimeEntry("r4", "p1", "Teamoverleg sprint 14", at(t.minusDays(2), 9, 0), at(t.minusDays(2), 10, 0), url = TIME_URL, extraValues = extra("Bouw", false)),
            TimeEntry("r5", "p1", "Facturen controleren", at(t.minusDays(5), 10, 0), at(t.minusDays(5), 11, 15), url = TIME_URL, extraValues = extra("Oplevering", false)),
        )
    }

    private fun schemas(): Map<String, NotionSchema> {
        val tasks = NotionSchema(
            "db1", "Taken Delta", "Naam", "Status", "status",
            listOf(
                PropDef("Status", "status", listOf(SelectOption("Te doen", "gray", "to_do"), SelectOption("Bezig", "blue", "in_progress"), SelectOption("Klaar", "green", "complete"))),
                PropDef("Planning", "date"), PropDef("Deadline", "date"), PropDef("Toegewezen", "people"),
            ),
        )
        val time = NotionSchema(
            "tdb", "Tijd Delta", "Omschrijving", "Status", "status",
            listOf(
                PropDef("Omschrijving", "title"), PropDef("Datum", "date"),
                PropDef("Status", "status", listOf(SelectOption("Loopt", "blue", "in_progress"), SelectOption("Klaar", "green", "complete"), SelectOption("Gefactureerd", "purple", "complete"))),
                PropDef("Taak", "relation", relationDb = "db1"),
                PropDef("Fase", "select", listOf(SelectOption("Ontwerp", "purple"), SelectOption("Bouw", "blue"), SelectOption("Oplevering", "green"))),
                PropDef("Factureerbaar", "checkbox"), PropDef("Notitie", "rich_text"),
            ),
        )
        return mapOf("db1" to tasks, "db3" to tasks.copy(id = "db3", name = "Admin"), "tdb" to time)
    }

    companion object {
        const val ME = "wim@example.com"
        const val TEAM = "team"
        const val HOLIDAYS = "feestdagen"
        const val SLOTS = "slots"
        const val ROUTINES_DB = "r0000000000000000000000000000001"
        const val ROUTINES_LOG = "r0000000000000000000000000000002"
        private const val TIME_URL = "https://www.notion.so/tijd"

        /** A Notion page id as Planner keeps it: 32 lowercase hex characters. */
        fun taskId(n: Int) = "a".repeat(32 - n.toString().length) + n

        /** 28 December of this year, or of last year in the first half of the year. */
        fun defaultYearEnd(today: LocalDate): LocalDate = LocalDate.of(if (today.monthValue >= 7) today.year else today.year - 1, 12, 28)
    }
}
