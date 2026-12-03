package to.wim.planner

import to.wim.planner.data.api.CuUser
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.PropDef
import to.wim.planner.data.api.SelectOption
import to.wim.planner.data.model.*
import to.wim.planner.data.repo.PlannerData
import java.time.LocalDate
import java.time.ZoneId

/** LOCAL SCREENSHOT HARNESS, never commit. */
object DemoMode {
    @Volatile var on = false
    @Volatile var filled = false
    @Volatile var loadMs = 800L
    val onboard get() = System.getProperty("planner.demo")?.startsWith("onboard") == true
    val onboardGoogle get() = System.getProperty("planner.demo") == "onboard2"
    private val zone get() = ZoneId.systemDefault()
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun iso(d: LocalDate, h: Int, m: Int = 0) = Dates.offsetIso(at(d, h, m), zone)

    val variant get() = System.getProperty("planner.variant") ?: ""
    fun errors(): Map<String, to.wim.planner.data.repo.LoadError>? = if (variant == "error") mapOf("src:p1:notion:db1" to to.wim.planner.data.repo.LoadError(to.wim.planner.data.auth.Service.NOTION, "Klant Delta: Taken Delta", true, null)) else null

    fun settings(): PlannerSettings = baseSettings().let { st -> if (variant == "noproj") st.copy(projects = st.projects.map { it.copy(sources = emptyList()) }) else st }.let { st ->
        when (variant) {
            "actionsoff" -> st.copy(showNotionLink = false, showArchiveAction = false)
            "fmt12" -> st.copy(dateFormat = "MM/DD/YYYY", timeFormat = "12h")
            "toggl" -> st.copy(projects = st.projects + togglProject)
            "togglgroup" -> st.copy(projects = st.projects + togglProject, groupByProject = true)
            else -> st
        }
    }
    private fun baseSettings(): PlannerSettings = if (onboard) PlannerSettings(theme = System.getProperty("planner.theme") ?: "light") else PlannerSettings(
        view = "week", theme = System.getProperty("planner.theme") ?: "light", lang = System.getProperty("planner.lang") ?: "nl",
        cal = mapOf("me@x.be" to CalendarPref(true, "#2D7FF9"), "team" to CalendarPref(true, "#00796B"), "feest" to CalendarPref(false, "#C2185B")),
        slotCal = "slots",
        projects = listOf(
            Project("p1", "Klant Delta", "#2D7FF9", sources = listOf(NotionSource("db1", "Taken Delta", "Planning", "Deadline")),
                time = TimeConfig("tdb", "Omschrijving", "Datum", "Status", "Loopt", "Klaar", dbTitle = "Tijd Delta", extraProps = listOf(ExtraProp("Fase", "select", true), ExtraProp("Factureerbaar", "checkbox"), ExtraProp("Notitie", "rich_text")))),
            Project("p2", "Website herwerken", "#B5531C", sources = listOf(ClickUpSource("list", "l1", "Sprint", team = "t1"))),
            Project("p3", "Administratie met een heel lange projectnaam", "#7B1FA2", sources = listOf(NotionSource("db3", "Admin", "Planning", "Deadline"))),
        ),
    )

    private val togglProject get() = Project("p4", "Studio Noord", "#E67C73", sources = emptyList(), toggl = TogglConfig(1L, "Wim’s workspace", TogglConfig.CLIENT, 11L, "Studio Noord"))
    private fun withToggl(d: PlannerData): PlannerData {
        if (!variant.startsWith("toggl")) return d
        val t = LocalDate.now()
        fun r(id: Long, pid: Long, desc: String, day: LocalDate, h: Int, m: Int, h2: Int, m2: Int) = TogglRawEntry(id, 1L, pid, desc, at(day, h, m), at(day, h2, m2), false)
        val raw = listOf(r(901, 101, "Logo varianten", t, 7, 30, 8, 0), r(902, 102, "Productfoto’s webshop", t, 13, 0, 14, 15), r(903, 101, "Huisstijlgids", t.minusDays(1), 15, 30, 17, 0))
        val projs = listOf(TogglProject(101, "Huisstijl", 11), TogglProject(102, "Webshop", 11), TogglProject(103, "Flyer", 12))
        return d.copy(togglRaw = raw, togglProjects = mapOf(1L to TogglProjectsCache(System.currentTimeMillis(), projs)))
    }

    fun schema(db: String): NotionSchema? = if (!on) null else if (db == "tdb") NotionSchema("tdb", "Tijd Delta", "Omschrijving", "Status", "status", listOf(
        PropDef("Omschrijving", "title"), PropDef("Datum", "date"),
        PropDef("Status", "status", listOf(SelectOption("Loopt", "blue", "in_progress"), SelectOption("Klaar", "green", "complete"))),
        PropDef("Taak", "relation", relationDb = "db1"), PropDef("Opdracht", "relation", relationDb = "odb"),
        PropDef("Fase", "select", listOf(SelectOption("Ontwerp", "purple"), SelectOption("Bouw", "blue"), SelectOption("Oplevering", "green"))),
        PropDef("Factureerbaar", "checkbox"), PropDef("Notitie", "rich_text"))) else data().schemas[db]

    fun data(): PlannerData = withToggl(data0())
    private fun allDay(cal: String, id: String, title: String, a: LocalDate, b: LocalDate) =
        CalEvent(cal, id, title, start = at(a, 0), end = at(b, 0), allDay = true, startDate = a.toString(), endDate = b.toString())
    private fun holidays(): List<CalEvent> {
        val y = LocalDate.of(2026, 12, 1)
        val out = mutableListOf(
            allDay("me@x.be", "h1", "Kerstvakantie", y.withDayOfMonth(19), y.withDayOfMonth(19).plusDays(16)),
            allDay("team", "h2", "Eindejaarsverlof", y.withDayOfMonth(22), y.withDayOfMonth(22).plusDays(12)),
            allDay("me@x.be", "h3", "Kerstmis", y.withDayOfMonth(25), y.withDayOfMonth(26)),
            allDay("me@x.be", "h4", "Tweede kerstdag", y.withDayOfMonth(26), y.withDayOfMonth(27)),
            allDay("me@x.be", "h5", "Nieuwjaar", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2)),
        )
        // Plenty of timed events every day too, as a real calendar.
        var d = y.minusDays(30)
        var i = 0
        while (d.isBefore(y.plusDays(120))) {
            out += CalEvent("me@x.be", "x${i++}", "Overleg ${d.dayOfMonth}", start = at(d, 9), end = at(d, 10))
            out += CalEvent("team", "x${i++}", "Werkblok", start = at(d, 13), end = at(d, 15))
            d = d.plusDays(1)
        }
        return out
    }
    private fun data0(): PlannerData {
        val t = LocalDate.now()
        val cals = listOf(
            CalendarInfo("me@x.be", "Wim", "#2D7FF9", "owner", true, listOf(10)),
            CalendarInfo("team", "Team kalender", "#00796B", "writer"),
            CalendarInfo("feest", "Feestdagen in België", "#C2185B", "reader"),
            CalendarInfo("slots", "Planner tijdsloten", "#455A64", "owner"),
        )
        fun ev(id: String, title: String, d: LocalDate, h: Int, m: Int, h2: Int, m2: Int, cal: String = "me@x.be", desc: String = "", guests: Boolean = false, loc: String = "") =
            CalEvent(cal, id, title, desc, loc, at(d, h, m), at(d, h2, m2),
                attendees = if (guests) listOf(Attendee("me@x.be", "Wim", self = true, organizer = true), Attendee("an@x.be", "An Peeters"), Attendee("bert@x.be", "Bert", response = "accepted")) else emptyList(),
                joinUrl = if (guests) "https://meet.google.com/abc-defg-hij" else null)
        val slotDesc = Slots.format("Klant Delta", listOf("Offerte uitwerken" to "https://www.notion.so/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1", "Mail beantwoorden" to "https://www.notion.so/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa2"))
        val events = listOf(
            ev("e1", "Stand-up", t, 9, 0, 9, 15, "team", guests = true),
            ev("e2", "Klant Delta", t, 10, 0, 12, 0, "slots", desc = slotDesc),
            ev("e3", "Lunch met Sarah en de rest van het team", t, 12, 30, 13, 30, loc = "Brasserie De Markt"),
            ev("e4", "Overleg roadmap Q1", t.plusDays(1), 14, 0, 15, 30, guests = true),
            ev("e5", "Tandarts", t.plusDays(1), 8, 30, 9, 0),
            ev("e6", "Overlap A", t.plusDays(2), 11, 0, 12, 0).copy(free = true),
            ev("e7", "Overlap B", t.plusDays(2), 11, 30, 12, 30, "team"),
            ev("e8", "Overlap C", t.plusDays(2), 11, 45, 13, 0),
            CalEvent("me@x.be", "e9", "Verjaardag Lies", start = at(t, 0), end = at(t.plusDays(1), 0), allDay = true, startDate = t.toString(), endDate = t.plusDays(1).toString()),
            CalEvent("team", "e10", "Teamdag in Gent", start = at(t.plusDays(1), 0), end = at(t.plusDays(3), 0), allDay = true, startDate = t.plusDays(1).toString(), endDate = t.plusDays(3).toString()),
            ev("e11", "Kort", t, 15, 0, 15, 10),
            ev("e12", "Avondoverleg", t.plusDays(3), 18, 0, 19, 0),
            ev("e13", "Workshop", t.minusDays(2), 13, 0, 16, 0),
        ) + holidays()
        fun task(n: Int, title: String, p: String, src: String, ps: String? = null, pe: String? = null, dl: String? = null, status: String = "Te doen", group: String = "to_do", cu: Boolean = false) =
            Task(if (cu) "cu:abc$n" else "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa$n", if (cu) SourceKind.CLICKUP else SourceKind.NOTION, "https://www.notion.so/x", p, src, title, status, group, "#888888", "Planning", "Deadline", ps, pe, dl,
                people = if (n % 2 == 0) listOf(Person("u1", "Wim Van Donck")) else emptyList())
        val tasks = listOf(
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
        val nu = "https://www.notion.so/tijd"
        fun x(fase: String, fact: Boolean, note: String? = null) = listOfNotNull("Fase" to fase, "Factureerbaar" to fact.toString(), note?.let { "Notitie" to it }).toMap()
        val entries = listOfNotNull(
            TimeEntry("te1", "p1", "Offerte uitwerken", at(t, 8, 0), at(t, 9, 0), taskIds = listOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1"), url = nu, extraValues = x("Ontwerp", true)),
            TimeEntry("te2", "p1", "Mails", at(t.minusDays(1), 9, 0), at(t.minusDays(1), 11, 30), url = nu, extraValues = x("Bouw", false)),
            TimeEntry("te3", "p1", "Offerte uitwerken", System.currentTimeMillis() - 42 * 60_000, null, running = true, taskIds = listOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1"), url = nu, extraValues = mapOf("Factureerbaar" to "true")),
            if (variant == "two") TimeEntry("te4", "p1", "Wireframes homepage nalopen", at(t.minusDays(1), 16, 30), null, running = true, url = nu, extraValues = x("Ontwerp", true)) else null,
        ).filter { variant != "norun" || !it.running }
        val recent = listOf(
            TimeEntry("r1", "p1", "Offerte uitwerken", at(t, 8, 0), at(t, 9, 0), taskIds = listOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa1"), url = nu, extraValues = x("Ontwerp", true)),
            TimeEntry("r2", "p1", "Klantgesprek Vandenberghe", at(t.minusDays(1), 14, 0), at(t.minusDays(1), 15, 30), url = nu, extraValues = x("Oplevering", true, "Onderhoudscontract besproken")),
            TimeEntry("r3", "p1", "Mails", at(t.minusDays(1), 9, 0), at(t.minusDays(1), 11, 30), url = nu, extraValues = x("Bouw", false)),
            TimeEntry("r4", "p1", "Teamoverleg sprint 14", at(t.minusDays(2), 9, 0), at(t.minusDays(2), 10, 0), url = nu, extraValues = x("Bouw", false)),
            TimeEntry("r5", "p1", "Facturen controleren", at(t.minusDays(5), 10, 0), at(t.minusDays(5), 11, 15), url = nu, extraValues = x("Oplevering", false)),
        ).let { if (variant == "recentnone" || variant == "recenterr") emptyList() else it }
        val schema = NotionSchema("db1", "Taken Delta", "Naam", "Status", "status", listOf(
            PropDef("Status", "status", listOf(SelectOption("Te doen", "gray", "to_do"), SelectOption("Bezig", "blue", "in_progress"), SelectOption("Klaar", "green", "complete"))),
            PropDef("Planning", "date"), PropDef("Deadline", "date"), PropDef("Toegewezen", "people")))
        return PlannerData(cals, events, at(t.minusDays(7), 0), at(t.plusDays(30), 0), tasks, entries,
            mapOf("db1" to schema, "db3" to schema.copy(id = "db3", name = "Admin"), "tdb" to schema("tdb")!!), "me@x.be", mapOf("0" to CuUser("u1", "Wim")), System.currentTimeMillis(), recent = recent)
    }
}
