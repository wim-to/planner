package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TimeTrackingTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val cfg = TimeConfig("tdb", "Naam", "Datum", "Status", "Bezig", "Klaar", taskRelation = "Taak", opdracht = "Opdracht", roundingMinutes = 15)

    private fun at(hm: String) = Dates.parse("2026-11-28T$hm:00", zone)!!

    @Test fun `an open form follows its entry where nothing was changed`() {
        assertEquals(660, TimeTracking.follow(shown = 570, seen = 570, now = 660))
        assertEquals(600, TimeTracking.follow(shown = 600, seen = 570, now = 660))
    }

    @Test
    fun `stop rounds start and end to the nearest step, at least one step (as Time Tracker and the web app)`() {
        assertEquals(at("09:00") to at("10:45"), TimeTracking.stopTimes(at("09:07"), at("10:38"), 15))
        assertEquals(at("09:00") to at("09:15"), TimeTracking.stopTimes(at("09:07"), at("09:10"), 15))
        assertEquals(at("09:00") to at("09:15"), TimeTracking.stopTimes(at("09:00"), at("09:03"), 15))
        assertEquals(at("09:15") to at("09:30"), TimeTracking.stopTimes(at("09:08"), at("09:23"), 15))
        assertEquals(at("09:07") to at("09:41"), TimeTracking.stopTimes(at("09:07") + 20_000, at("09:41") + 50_000, 0))
        // Half a step rounds up; the entry is at least one step long.
        assertEquals(at("09:10") to at("09:15"), TimeTracking.stopTimes(at("09:07") + 30_000, at("09:07") + 40_000, 5))
    }

    @Test
    fun `an edited entry over midnight keeps the day it ended on`() {
        val d = LocalDate.of(2026, 11, 28)
        val ms = { day: Int, hm: String -> Dates.parse("2026-11-${day}T$hm:00", zone)!! }
        val edit = { day: LocalDate, start: Int, end: Int -> TimeTracking.editedEnd(ms(28, "22:00"), ms(29, "01:30"), day, start, end, zone) }
        assertEquals(ms(29, "01:30"), edit(d, 22 * 60, 90))
        assertEquals(ms(29, "01:30"), edit(d, 30, 90))
        assertEquals(ms(29, "02:00"), edit(d, 22 * 60, 120))
        assertEquals(ms(28, "23:30"), edit(d, 22 * 60, 23 * 60 + 30))
        assertEquals(ms(30, "01:30"), edit(d.plusDays(1), 22 * 60, 90))
        assertNull(edit(d, 60, 60))
        // A forgotten timer of several days.
        assertEquals(ms(30, "09:00"), TimeTracking.editedEnd(ms(28, "08:00"), ms(30, "09:00"), d, 8 * 60, 9 * 60, zone))
    }

    @Test
    fun `a time that was not changed keeps its seconds`() {
        val d = LocalDate.of(2026, 11, 28)
        val ms = { hms: String -> Dates.parse("2026-11-28T$hms", zone)!! }
        val start = ms("09:00:20")
        val end = ms("09:41:50")
        assertEquals(start, TimeTracking.editedStart(start, d, 9 * 60, zone))
        assertEquals(ms("09:01:00"), TimeTracking.editedStart(start, d, 9 * 60 + 1, zone))
        assertEquals(end, TimeTracking.editedEnd(start, end, d, 9 * 60, 9 * 60 + 41, zone))
        assertEquals(end, TimeTracking.editedEnd(start, end, d, 8 * 60, 9 * 60 + 41, zone))
        assertEquals(ms("09:42:00"), TimeTracking.editedEnd(start, end, d, 9 * 60, 9 * 60 + 42, zone))
        // Within one minute, and an end equal to the start: as they are.
        assertEquals(ms("09:00:50"), TimeTracking.editedEnd(start, ms("09:00:50"), d, 9 * 60, 9 * 60, zone))
        assertEquals(start, TimeTracking.editedEnd(start, start, d, 9 * 60, 9 * 60, zone))
        // No end in Notion and none picked.
        assertNull(TimeTracking.editedEnd(start, null, d, 9 * 60, 9 * 60, zone))
    }

    @Test
    fun `start properties hold title, start, running status and the task relation`() {
        val props = TimeTracking.startProperties(cfg, "select", "Offerte", at("09:07") + 12_000, "a".repeat(32), null, zone)
        assertEquals("""{"select":{"name":"Bezig"}}""", props["Status"].toString())
        // The exact start, seconds included, as Time Tracker writes it.
        assertEquals("""{"date":{"start":"2026-11-28T09:07:12+01:00"}}""", props["Datum"].toString())
        assertEquals("""{"relation":[{"id":"${"a".repeat(32)}"}]}""", props["Taak"].toString())
        assertTrue("Opdracht" !in props)
    }

    @Test
    fun `an entry for a picked range holds title, the exact range and the done status, no task or opdracht`() {
        val props = TimeTracking.entryProperties(cfg, "status", "Overleg", at("14:07"), at("15:02"), zone)
        assertEquals("""{"title":[{"text":{"content":"Overleg"}}]}""", props["Naam"].toString())
        assertEquals("""{"date":{"start":"2026-11-28T14:07:00+01:00","end":"2026-11-28T15:02:00+01:00"}}""", props["Datum"].toString())
        assertEquals("""{"status":{"name":"Klaar"}}""", props["Status"].toString())
        assertTrue("Taak" !in props)
        assertTrue("Opdracht" !in props)
    }

    @Test
    fun `stop properties hold start and end and the done status`() {
        val props = TimeTracking.stopProperties(cfg, "status", at("09:00"), at("09:15"), null, "o".repeat(32), zone)
        assertEquals("""{"status":{"name":"Klaar"}}""", props["Status"].toString())
        assertEquals("""{"date":{"start":"2026-11-28T09:00:00+01:00","end":"2026-11-28T09:15:00+01:00"}}""", props["Datum"].toString())
        assertTrue("Opdracht" in props)
    }

    @Test
    fun `undoing a stop writes the old start, no end and the running status`() {
        val props = TimeTracking.resumeProperties(cfg, "status", at("09:03"), zone)
        assertEquals("""{"date":{"start":"2026-11-28T09:03:00+01:00"}}""", props["Datum"].toString())
        assertEquals("""{"status":{"name":"Bezig"}}""", props["Status"].toString())
        assertEquals(2, props.size)
    }

    @Test
    fun `a stopped entry is invoiced at once only when the project says so`() {
        val inv = cfg.copy(invoiced = "Gefactureerd")
        assertEquals("Klaar", inv.stoppedStatus)
        assertEquals("Klaar", cfg.copy(invoiceOnStop = true).stoppedStatus)
        val props = TimeTracking.stopProperties(inv.copy(invoiceOnStop = true), "status", at("09:00"), at("09:15"), null, null, zone)
        assertEquals("""{"status":{"name":"Gefactureerd"}}""", props["Status"].toString())
        assertEquals(
            """{"or":[{"property":"Status","status":{"equals":"Klaar"}},{"property":"Status","status":{"equals":"Gefactureerd"}}]}""",
            TimeTracking.recentFilter(inv, "status").toString(),
        )
    }

    @Test
    fun `an entry knows it is invoiced and Tijd can leave those out`() {
        fun page(status: String) = PlannerJson.parseToJsonElement(
            """{"id":"12345678-1234-1234-1234-12345678900${status.length % 10}","properties":{
              "Naam":{"type":"title","title":[]},
              "Datum":{"type":"date","date":{"start":"2026-11-28T09:00:00+01:00","end":"2026-11-28T10:00:00+01:00"}},
              "Status":{"type":"status","status":{"name":"$status"}}}}""",
        ).jsonObject
        val inv = cfg.copy(invoiced = "Gefactureerd")
        val a = TimeTracking.parseEntry(page("Gefactureerd"), inv, "p", zone)!!
        val b = TimeTracking.parseEntry(page("Klaar"), inv, "p", zone)!!
        assertEquals(true to false, a.invoiced to b.invoiced)
        assertEquals(false, TimeTracking.parseEntry(page("Gefactureerd"), cfg, "p", zone)!!.invoiced)
        assertEquals(listOf(b), TimeTracking.withoutInvoiced(listOf(a, b), show = false))
        assertEquals(listOf(a, b), TimeTracking.withoutInvoiced(listOf(a, b), show = true))
        assertEquals(true, TimeTracking.invoicingUsed(listOf(Project("p", "P", "#000", time = inv))))
        assertEquals(false, TimeTracking.invoicingUsed(listOf(Project("p", "P", "#000", time = cfg))))
    }

    @Test
    fun `invoiced is guessed from the status options, never a billable or not-invoiced value`() {
        var v = TimeFields.guessValues(listOf("Lopende tijdsregistratie", "Voltooide tijdsregistratie", "Gefactureerde tijdsregistratie"))
        assertEquals(TimeFields.Values("Lopende tijdsregistratie", "Voltooide tijdsregistratie", "Gefactureerde tijdsregistratie"), v)
        v = TimeFields.guessValues(listOf("Running", "Invoiced", "Stopped"))
        assertEquals("Stopped" to "Invoiced", v.done to v.invoiced)
        v = TimeFields.guessValues(listOf("Running", "Logged", "Invoiced"))
        assertEquals("Logged" to "Invoiced", v.done to v.invoiced)
        for (name in listOf("Abgerechnet", "Facturé", "Facturado", "Fatturato", "Billed")) assertEquals(name, TimeFields.guessValues(listOf("Running", "Done", name)).invoiced)
        for (name in listOf("Factureerbaar", "Niet gefactureerd", "Not invoiced", "Unbilled")) assertEquals("", TimeFields.guessValues(listOf("Running", "Done", name)).invoiced)
        val withInvoiced = props + TimeFields.Prop("Fase", "select", listOf("Bezig", "Klaar", "Gefactureerd"))
        val c = TimeFields.withStatus(cfg.copy(invoiced = "Oud", invoiceOnStop = true), withInvoiced, "Fase")
        assertEquals(Triple("Klaar", "Gefactureerd", true), Triple(c.done, c.invoiced, c.invoiceOnStop))
        assertEquals(false, TimeFields.withStatus(cfg.copy(invoiceOnStop = true), props, "Status").invoiceOnStop)
    }

    @Test
    fun `a running page made by another app is adopted`() {
        val page = PlannerJson.parseToJsonElement(
            """{"id":"12345678-1234-1234-1234-123456789abc","url":"u","properties":{
              "Naam":{"type":"title","title":[{"plain_text":"Mail"}]},
              "Datum":{"type":"date","date":{"start":"2026-11-28T09:00:00.000+01:00","end":null}},
              "Status":{"type":"status","status":{"name":"Bezig"}},
              "Taak":{"type":"relation","relation":[{"id":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"}]}}}""",
        ).jsonObject
        val e = TimeTracking.parseEntry(page, cfg, "p1", zone)!!
        assertTrue(e.running)
        assertNull(e.end)
        assertEquals("Mail", e.description)
        assertEquals(listOf("a".repeat(32)), e.taskIds)
        val older = e.copy(id = "x", start = e.start - Dates.HOUR)
        assertEquals(e, TimeTracking.current(listOf(older, e, e.copy(id = "y", running = false, end = e.start + 1))))
    }

    @Test
    fun `a time entry carries its page properties as filter values, not the timer's own status`() {
        val page = PlannerJson.parseToJsonElement(
            """{"id":"12345678-1234-1234-1234-123456789abc","url":"u","properties":{
              "Naam":{"type":"title","title":[]},
              "Datum":{"type":"date","date":{"start":"2026-11-28T09:00:00.000+01:00","end":"2026-11-28T10:00:00.000+01:00"}},
              "Status":{"type":"status","status":{"name":"Klaar"}},
              "Soort":{"type":"select","select":{"name":"Overleg"}},
              "Tags":{"type":"multi_select","multi_select":[{"name":"A"},{"name":"B"}]}}}""",
        ).jsonObject
        val e = TimeTracking.parseEntry(page, cfg, "p1", zone)!!
        assertEquals(listOf(Facet("prop:Soort", "Overleg"), Facet("prop:Tags", "A"), Facet("prop:Tags", "B")), e.facets)
        // Its own status is kept apart: Tijd's "Status" filter.
        assertEquals("Klaar", e.status)
    }

    @Test
    fun `day totals count only the part on that day`() {
        val entries = listOf(
            TimeEntry("1", "p", "", Dates.parse("2026-11-27T23:30:00", zone)!!, at("00:30")),
            TimeEntry("2", "p", "", at("10:00"), at("10:45")),
        )
        assertEquals(75, TimeTracking.dayTotal(entries, LocalDate.parse("2026-11-28"), at("12:00"), zone))
        assertEquals("1:02:03", TimeTracking.clock(3_723_000))
    }

    @Test
    fun `opdracht is auto-filled only when clear`() {
        assertEquals("a", TimeTracking.pickOpdracht(listOf("a"), null))
        assertEquals("b", TimeTracking.pickOpdracht(listOf("a", "b"), "b"))
        assertNull(TimeTracking.pickOpdracht(listOf("a", "b"), "c"))
    }

    @Test
    fun `editing a running entry writes title and start only, no status`() {
        val props = TimeTracking.editProperties(cfg, "Mail", at("09:05"), null, null, zone)
        assertEquals(setOf("Naam", "Datum"), props.keys)
        assertEquals("""{"date":{"start":"2026-11-28T09:05:00+01:00"}}""", props["Datum"].toString())
        assertEquals("""{"title":[{"text":{"content":"Mail"}}]}""", props["Naam"].toString())
    }

    @Test
    fun `editing a stopped entry writes the range and the opdracht, an empty description an empty title`() {
        val props = TimeTracking.editProperties(cfg, "", at("09:00"), at("09:40"), "o".repeat(32), zone)
        assertEquals("""{"date":{"start":"2026-11-28T09:00:00+01:00","end":"2026-11-28T09:40:00+01:00"}}""", props["Datum"].toString())
        assertEquals("""{"relation":[{"id":"${"o".repeat(32)}"}]}""", props["Opdracht"].toString())
        assertEquals("""{"title":[]}""", props["Naam"].toString())
        assertTrue("Status" !in props)
        assertEquals("""{"relation":[]}""", TimeTracking.editProperties(cfg, "x", at("09:00"), null, "", zone)["Opdracht"].toString())
        assertTrue("Opdracht" !in TimeTracking.editProperties(cfg.copy(opdracht = null), "x", at("09:00"), null, "", zone))
    }

    private val props = listOf(
        TimeFields.Prop("Naam", "title"),
        TimeFields.Prop("Aangemaakt", "date"),
        TimeFields.Prop("Datum", "date"),
        TimeFields.Prop("Soort", "select", listOf("Intern", "Extern")),
        TimeFields.Prop("Status", "status", listOf("Nieuw", "Bezig", "Klaar")),
        TimeFields.Prop("Taken", "relation"),
        TimeFields.Prop("Klant", "relation"),
    )

    @Test
    fun `the time fields are guessed in every app language`() {
        // title, date, status, running, done, task, opdracht
        val cases = listOf(
            listOf("Name", "Zeit", "Zustand", "Läuft", "Erledigt", "Aufgabe", "Kunde"),
            listOf("Nom", "Date", "État", "En cours", "Terminé", "Tâche", "Client"),
            listOf("Nombre", "Fecha", "Estado", "En curso", "Terminado", "Tarea", "Encargo"),
            listOf("Nome", "Data", "Stato", "In corso", "Completato", "Attività", "Incarico"),
        )
        for ((title, date, status, running, done, task, job) in cases.map { Seven(it) }) {
            val props = listOf(
                TimeFields.Prop(title, "title"),
                TimeFields.Prop("Created", "date"),
                TimeFields.Prop(date, "date"),
                TimeFields.Prop(status, "status", listOf("x", running, done)),
                TimeFields.Prop("Link", "relation"),
                TimeFields.Prop(task, "relation"),
                TimeFields.Prop(job, "relation"),
            )
            val c = TimeFields.detect("tdb", null, title, props)!!
            assertEquals(listOf(date, status, running, done, task, job), listOf(c.date, c.status, c.running, c.done, c.taskRelation, c.opdracht))
        }
    }

    private class Seven(val l: List<String>) {
        operator fun component1() = l[0]
        operator fun component2() = l[1]
        operator fun component3() = l[2]
        operator fun component4() = l[3]
        operator fun component5() = l[4]
        operator fun component6() = l[5]
        operator fun component7() = l[6]
    }

    @Test
    fun `the time fields are guessed from the database`() {
        val c = TimeFields.detect("tdb", "Uren", "Naam", props)!!
        assertEquals("Datum", c.date)
        assertEquals("Status", c.status)
        assertEquals("Bezig", c.running)
        assertEquals("Klaar", c.done)
        assertEquals("Taken", c.taskRelation)
        assertEquals("Klant", c.opdracht)
        assertEquals("Naam", c.title)
        assertEquals("Uren", c.dbTitle)
        assertTrue(c.ready)
        assertNull(TimeFields.detect("tdb", null, "Naam", props.filter { it.type != "date" }))
    }

    @Test
    fun `field options and another status property guess the values again`() {
        val o = TimeFields.options(props)
        assertEquals(listOf("Naam"), o.title)
        assertEquals(listOf("Aangemaakt", "Datum"), o.date)
        assertEquals(listOf("Soort", "Status"), o.status)
        assertEquals(listOf("Intern", "Extern"), o.statusOptions["Soort"])
        assertEquals(listOf("Taken", "Klant"), o.relation)
        val c = TimeFields.withStatus(cfg, props, "Soort")
        assertEquals("Soort", c.status)
        assertEquals("Intern", c.running)
        assertEquals("Extern", c.done)
        assertEquals("" to "", TimeFields.withStatus(cfg, props, "Gone").let { it.running to it.done })
    }

    @Test
    fun `a drop-down keeps the saved value and offers none for optional fields`() {
        assertEquals(listOf("Oud", "Datum"), TimeFields.choices(listOf("Datum"), "Oud"))
        assertEquals(listOf("Datum"), TimeFields.choices(listOf("Datum"), "Datum"))
        assertEquals(listOf("", "Taken"), TimeFields.choices(listOf("Taken"), null, optional = true))
    }

    @Test
    fun `a required linked task blocks a start without one`() {
        val req = cfg.copy(taskRelation = "Taak", taskRequired = true)
        assertTrue(TimeTracking.taskMissing(req, null))
        assertTrue(TimeTracking.taskMissing(req, " "))
        assertTrue(!TimeTracking.taskMissing(req, "page1"))
        // Off, or no relation to write it to: nothing is required.
        assertTrue(!TimeTracking.taskMissing(req.copy(taskRequired = false), null))
        assertTrue(!TimeTracking.taskMissing(req.copy(taskRelation = null), null))
        assertTrue(!TimeTracking.taskMissing(null, null))
    }

    @Test
    fun `stop asks for a required description first, then a missing opdracht`() {
        val req = cfg.copy(descriptionRequired = true)
        assertEquals(TimeTracking.StopBlocker.DESCRIPTION, TimeTracking.stopBlocker(req, " ", "o", true))
        assertEquals(TimeTracking.StopBlocker.OPDRACHT, TimeTracking.stopBlocker(req, "Mail", null, true))
        assertNull(TimeTracking.stopBlocker(req, "Mail", "o", true))
        // Nothing to choose from: the stop goes ahead without one.
        assertNull(TimeTracking.stopBlocker(cfg, "", null, false))
        assertNull(TimeTracking.stopBlocker(null, "", null, true))
        val e = TimeEntry("1", "p", "", at("09:00"), null, running = true)
        assertTrue(TimeTracking.stopNeedsApp(req, e))
        assertTrue(!TimeTracking.stopNeedsApp(cfg, e))
    }

    @Test
    fun `a required extra field blocks the stop after description and opdracht, and sends a notification stop to the app`() {
        assertEquals(TimeTracking.StopBlocker.EXTRA, TimeTracking.stopBlocker(cfg, "Mail", "o", true, listOf("Klant")))
        assertEquals(TimeTracking.StopBlocker.OPDRACHT, TimeTracking.stopBlocker(cfg, "Mail", null, true, listOf("Klant")))
        val withFields = cfg.copy(extraProps = listOf(ExtraProp("Klant", "select", required = true), ExtraProp("Klaar", "checkbox", required = true)))
        val e = TimeEntry("1", "p", "Mail", at("09:00"), null, running = true)
        assertTrue(TimeTracking.stopNeedsApp(withFields, e))
        assertTrue(!TimeTracking.stopNeedsApp(withFields, e.copy(extraValues = mapOf("Klant" to "Intern"))))
    }

    @Test
    fun `an empty description is an empty title and a Time Tracker date title reads back as empty`() {
        val start = at("09:05")
        assertEquals("28/11/2026", TimeTracking.fallbackTitle(start, zone))
        assertEquals("""{"title":[]}""", TimeTracking.startProperties(cfg, "status", " ", start, null, null, zone)["Naam"].toString())
        assertEquals("""{"title":[]}""", TimeTracking.stopProperties(cfg, "status", start, at("10:00"), "", null, zone)["Naam"].toString())
        assertTrue(TimeTracking.isFallbackTitle("2026-11-28", start, zone))
        assertTrue(TimeTracking.isFallbackTitle("11/28/2026", start, zone))
        assertTrue(!TimeTracking.isFallbackTitle("29/11/2026", start, zone))
        val c = cfg.copy(extraProps = listOf(ExtraProp("Notitie")))
        val page = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"id":"${"b".repeat(32)}","properties":{"Naam":{"title":[{"plain_text":"28/11/2026"}]},"Datum":{"date":{"start":"2026-11-28T09:05:00+01:00"}},"Status":{"status":{"name":"Bezig"}},"Notitie":{"type":"rich_text","rich_text":[{"plain_text":"x"}]}}}""",
        ).jsonObject
        val e = TimeTracking.parseEntry(page, c, "p", zone)!!
        assertEquals("", e.description)
        assertEquals(mapOf("Notitie" to "x"), e.extraValues)
    }

    @Test
    fun `an edit can write only the description and extra fields (the auto-save of a running timer)`() {
        val extra = mapOf("Notitie" to ExtraFields.emptyProperty("rich_text")!!)
        val props = TimeTracking.editProperties(cfg, "", at("09:00"), null, null, zone, extra, writeDate = false)
        assertEquals(setOf("Notitie", "Naam"), props.keys)
        assertEquals(setOf("Notitie"), TimeTracking.editProperties(cfg, null, at("09:00"), null, null, zone, extra, writeDate = false).keys)
    }

    @Test
    fun `the newest running entry is the timer, and Notion lag after a start or stop is covered for a minute`() {
        val a = TimeEntry("a", "p", "", at("08:00"), null, running = true)
        val b = TimeEntry("b", "p", "", at("09:00"), null, running = true)
        assertEquals("b", TimeTracking.current(listOf(a, b))?.id)
        val now = at("12:00")
        val stoppedB = b.copy(running = false, end = at("11:00"))
        var r = TimeTracking.reconcile(listOf(a, b), listOf(a, stoppedB), emptySet(), emptyMap(), mapOf("b" to ((now - 5000) to stoppedB)), now)
        assertEquals(false, r.entries.first { it.id == "b" }.running)
        assertNull(r.stoppedElsewhere)
        r = TimeTracking.reconcile(emptyList(), listOf(b), emptySet(), mapOf("b" to now - 5000), emptyMap(), now)
        assertEquals(listOf("b"), r.entries.map { it.id })
        assertNull(r.stoppedElsewhere)
        r = TimeTracking.reconcile(listOf(b.copy(running = false)), listOf(b), emptySet(), mapOf("b" to now - 61_000), emptyMap(), now)
        assertEquals("b", r.stoppedElsewhere?.id)
        r = TimeTracking.reconcile(emptyList(), listOf(b), setOf("p"), emptyMap(), emptyMap(), now)
        assertEquals(listOf("b"), r.entries.map { it.id })
        assertNull(r.stoppedElsewhere)
    }

    @Test
    fun `an end before the start time asks whether the next day is meant, and the description auto-saves only real changes`() {
        assertTrue(TimeTracking.stopAtNextDay(at("09:00"), 8 * 60 + 30, zone))
        assertTrue(!TimeTracking.stopAtNextDay(at("09:00"), 10 * 60, zone))
        assertTrue(!TimeTracking.stopAtNextDay(at("09:00"), null, zone))
        assertTrue(!TimeTracking.shouldAutoSaveDescription("Mail ", "Mail"))
        assertTrue(!TimeTracking.shouldAutoSaveDescription("", "Mail"))
        assertTrue(TimeTracking.shouldAutoSaveDescription("Mails", "Mail"))
    }

    @Test
    fun `a running timer is discarded, a logged entry deleted`() {
        val e = TimeEntry("1", "p", "", at("09:00"), null, running = true)
        assertEquals(TimeTracking.DeleteConfirm.DISCARD_TIMER, TimeTracking.deleteConfirm(e))
        assertEquals(TimeTracking.DeleteConfirm.DELETE_ENTRY, TimeTracking.deleteConfirm(e.copy(running = false, end = at("10:00"))))
    }

    private fun on(day: String, hhmm: String): Long =
        Dates.at(LocalDate.parse(day), hhmm.substringBefore(':').toInt() * 60 + hhmm.substringAfter(':').toInt(), zone)

    @Test
    fun `a typed start time is the latest such moment not after now`() {
        val now = on("2026-11-28", "10:30")
        assertEquals(now, TimeTracking.startAt(null, now, zone))
        assertEquals(on("2026-11-28", "09:15"), TimeTracking.startAt(9 * 60 + 15, now, zone))
        assertEquals(on("2026-11-27", "23:00"), TimeTracking.startAt(23 * 60, now, zone))
    }

    @Test
    fun `a picked start day is that day at the time, never later than now`() {
        val now = on("2026-11-28", "10:30")
        // With an end it is a time on that day, not a timer that started before midnight.
        assertEquals(on("2026-11-28", "23:00"), TimeTracking.rangeStart(LocalDate.parse("2026-11-28"), 23 * 60, now, zone))
        assertEquals(on("2026-11-26", "14:00"), TimeTracking.startAt(14 * 60, now, zone, LocalDate.parse("2026-11-26")))
        assertEquals(on("2026-11-26", "10:30"), TimeTracking.startAt(null, now, zone, LocalDate.parse("2026-11-26")))
        assertEquals(now, TimeTracking.startAt(null, now, zone, LocalDate.parse("2026-11-30")))
        assertEquals(on("2026-11-27", "23:00"), TimeTracking.startAt(23 * 60, now, zone, LocalDate.parse("2026-11-28")))
    }

    @Test
    fun `a start later than now that is corrected is on the day that was picked`() {
        val now = on("2026-11-28", "10:30")
        val today = LocalDate.parse("2026-11-28")
        val yesterday = today.minusDays(1)
        // 23:00 picked by mistake shows yesterday; then 8:30: this morning again.
        assertEquals(today, TimeTracking.pickedDay(yesterday, yesterday, today, 23 * 60, now, zone))
        // A day picked by hand stays, and so does a start that isn't the one picked here.
        assertEquals(yesterday.minusDays(1), TimeTracking.pickedDay(yesterday.minusDays(1), yesterday, today, 23 * 60, now, zone))
        assertEquals(yesterday, TimeTracking.pickedDay(yesterday, yesterday, today, 8 * 60, now, zone))
        assertEquals(yesterday, TimeTracking.pickedDay(yesterday, yesterday, null, 8 * 60, now, zone))
        // Opened from tomorrow in the calendar: shown as now, so a time typed is today's.
        assertEquals(today, TimeTracking.pickedDay(today, today, today.plusDays(1), 18 * 60, now, zone))
    }

    @Test
    fun `a chosen stop time is the first such moment after the start`() {
        val start = on("2026-11-28", "22:00")
        val now = on("2026-11-29", "09:00")
        assertEquals(now, TimeTracking.stopAt(start, null, now, zone))
        assertEquals(on("2026-11-28", "23:30"), TimeTracking.stopAt(start, 23 * 60 + 30, now, zone))
        assertEquals(on("2026-11-29", "01:00"), TimeTracking.stopAt(start, 60, now, zone))
    }
    @Test
    fun `a new entry without description takes the title of the linked task, else stays empty`() {
        assertEquals("Overleg", TimeTracking.newEntryTitle(" Overleg ", "Taak A"))
        assertEquals("Taak A", TimeTracking.newEntryTitle("", " Taak A "))
        assertEquals("", TimeTracking.newEntryTitle("  ", null))
    }

    @Test
    fun `recent mixes notion and stopped toggl entries without hidden projects`() {
        val notion = listOf(TimeEntry("n1", "p", "", at("08:00"), at("09:00")), TimeEntry("n2", "q", "", at("11:00"), at("12:00")))
        val toggl = listOf(
            TimeEntry("t1", "p", "", at("10:00"), at("10:30")),
            TimeEntry("t2", "p", "", at("13:00"), null),
        )
        assertEquals(listOf("n2", "t1", "n1"), TimeTracking.recentWithToggl(notion, toggl, emptySet()).map { it.id })
        assertEquals(listOf("t1", "n1"), TimeTracking.recentWithToggl(notion, toggl, setOf("q")).map { it.id })
        assertEquals(listOf("n2"), TimeTracking.recentWithToggl(notion, toggl, emptySet(), limit = 1).map { it.id })
    }

    @Test
    fun `the timer chosen with continue here wins while it runs, else the newest`() {
        val a = TimeEntry("a", "p", "", at("08:00"), null, running = true)
        val b = TimeEntry("b", "p", "", at("09:00"), null, running = true)
        assertEquals("a", TimeTracking.current(listOf(a, b), "a")?.id)
        assertEquals("b", TimeTracking.current(listOf(a.copy(running = false, end = at("08:30")), b), "a")?.id)
        assertEquals("b", TimeTracking.current(listOf(a, b), "gone")?.id)
        assertEquals(listOf("b", "a"), TimeTracking.runningTimers(listOf(a, b, b.copy(id = "c", running = false, end = at("10:00")))).map { it.id })
    }

    @Test
    fun `recent holds the stopped entries of every project, newest first, at most 15`() {
        assertEquals("""{"property":"Status","status":{"equals":"Klaar"}}""", TimeTracking.recentFilter(cfg, "status").toString())
        assertEquals("""{"property":"Status","select":{"equals":"Klaar"}}""", TimeTracking.recentFilter(cfg, "select").toString())
        assertEquals("""[{"property":"Datum","direction":"descending"}]""", TimeTracking.recentSorts(cfg).toString())
        val p1 = (0 until 10).map { TimeEntry("a$it", "p1", "", at("08:00") + it * Dates.HOUR, at("08:00") + it * Dates.HOUR + 1) }
        val p2 = (0 until 10).map { TimeEntry("b$it", "p2", "", at("08:30") + it * Dates.HOUR, at("08:30") + it * Dates.HOUR + 1) }
        val running = TimeEntry("r", "p2", "", at("23:00"), null, running = true)
        val merged = TimeTracking.mergeRecent(listOf(p1, p2 + running + p2[0]))
        assertEquals(15, merged.size)
        assertEquals("b9", merged.first().id)
        assertTrue(merged.none { it.running })
        assertEquals(merged.map { it.id }.distinct(), merged.map { it.id })
        assertEquals(merged.sortedByDescending { it.start }, merged)
    }

    @Test
    fun `start again keeps project, description, task, opdracht and extra values`() {
        val e = TimeEntry("1", "p", "Mail", at("09:00"), at("10:00"), taskIds = listOf("t"), opdrachtIds = listOf("o"), extraValues = mapOf("Klant" to "Intern"))
        assertEquals(TimeTracking.Restart("p", "Mail", "t", "o", mapOf("Klant" to "Intern")), TimeTracking.restartDetails(e))
        assertEquals(TimeTracking.Restart("p", "", null, null, emptyMap()), TimeTracking.restartDetails(TimeEntry("2", "p", "", at("09:00"), at("10:00"))))
    }

    @Test
    fun `the day list holds Notion and Toggl entries starting that day, earliest first`() {
        val day = LocalDate.of(2026, 11, 28)
        val late = TimeEntry("n", "p", "", at("14:00"), at("15:00"))
        val toggl = TimeEntry("t", "q", "", at("09:00"), at("10:00"), readOnly = true)
        val yesterday = TimeEntry("y", "p", "", Dates.parse("2026-11-27T23:30:00", zone)!!, at("00:30"))
        val tomorrow = TimeEntry("z", "p", "", Dates.parse("2026-11-29T08:00:00", zone)!!, null, running = true)
        assertEquals(listOf("t", "n"), TimeTracking.dayList(listOf(late, yesterday, toggl, tomorrow), day, zone).map { it.id })
    }

    @Test
    fun `a page runs only while its status is the running one`() {
        fun page(status: String, end: String = "null") = PlannerJson.parseToJsonElement(
            """{"id":"12345678-1234-1234-1234-123456789abc","properties":{
              "Naam":{"type":"title","title":[{"plain_text":"Mail"}]},
              "Datum":{"type":"date","date":{"start":"2026-11-28T09:00:00.000+01:00","end":$end}},
              "Status":{"type":"status","status":$status}}}""",
        ).jsonObject
        // No status and no end: a stopped entry that takes no time, as on Windows.
        val none = TimeTracking.parseEntry(page("null"), cfg, "p1", zone)!!
        assertEquals(false, none.running)
        assertEquals(none.start, none.end)
        val other = TimeTracking.parseEntry(page("""{"name":"Gepland"}"""), cfg, "p1", zone)!!
        assertEquals(false, other.running)
        // Running status with an end already written: it still runs, the end is not shown.
        val running = TimeTracking.parseEntry(page("""{"name":"Bezig"}""", "\"2026-11-28T10:00:00.000+01:00\""), cfg, "p1", zone)!!
        assertTrue(running.running)
        assertNull(running.end)
        val done = TimeTracking.parseEntry(page("""{"name":"Klaar"}""", "\"2026-11-28T10:00:00.000+01:00\""), cfg, "p1", zone)!!
        assertEquals(false, done.running)
        assertEquals(at("10:00"), done.end)
    }

    @Test
    fun `a time entry shows the tasks it is linked to, loaded or by the title read`() {
        val a = "1234abcd".repeat(4)
        val b = "9999abcd".repeat(4)
        val c = "ffffabcd".repeat(4)
        val loaded = Task(a, SourceKind.NOTION, "", "p", "k", "Offerte")
        val dashed = b.substring(0, 8) + "-" + b.substring(8, 12) + "-" + b.substring(12, 16) + "-" + b.substring(16, 20) + "-" + b.substring(20)
        val entry = TimeEntry("e", "p", "", 0L, taskIds = listOf(a, dashed, c, a))
        val out = TimeTracking.linkedTasks(entry, listOf(loaded), mapOf(b to "Factuur"))
        assertEquals(listOf(a, b, c), out.map { it.id })
        assertEquals(listOf("Offerte", "Factuur", null), out.map { it.title })
        assertEquals(loaded, out[0].task)
        assertNull(out[1].task)
        assertTrue(TimeTracking.linkedTasks(TimeEntry("e", "p", "", 0L), listOf(loaded)).isEmpty())
    }

    @Test
    fun aTimerOfTheSameTaskIsNotSwitchedForItself() {
        val run = TimeEntry("1", "p", "Offerte", 0L, null, running = true, taskIds = listOf("t1"))
        assertTrue(TimeTracking.sameTimer(run, "p", "t1", null))
        assertFalse(TimeTracking.sameTimer(run, "p", "t2", null))
        assertFalse(TimeTracking.sameTimer(run, "q", "t1", null))
        // Without a task, or from another start time, it is a new timer.
        assertFalse(TimeTracking.sameTimer(run, "p", null, null))
        assertFalse(TimeTracking.sameTimer(run, "p", "t1", 5L))
    }

    @Test
    fun `a timer another one takes over from ends at that one's earlier start, only between its own start and now`() {
        assertEquals(at("09:30"), TimeTracking.handoverEnd(at("09:00"), at("09:30"), at("10:00")))
        for (start in listOf(null, at("08:00"), at("09:00"), at("10:00"), at("11:00"))) assertEquals(null, TimeTracking.handoverEnd(at("09:00"), start, at("10:00")))
    }

    @Test
    fun `a started timer opens its own screen, a saved past time does not`() {
        val running = TimeEntry("1", "p", "Mail", at("09:00"), null)
        assertEquals(running, TimeTracking.openAfterStart(running))
        assertEquals(null, TimeTracking.openAfterStart(TimeEntry("2", "p", "", at("09:00"), at("10:00"))))
        assertEquals(null, TimeTracking.openAfterStart(null))
    }

    @Test
    fun `a timer from the new-timer form does not open its screen`() {
        val running = TimeEntry("1", "p", "Mail", at("09:00"), null)
        assertEquals(null, TimeTracking.openAfterStart(running, open = false))
    }

    @Test
    fun invoicingSwitchPicksTheInvoicedValueAndClearsOnOff() {
        val base = cfg.copy(running = "Loopt", done = "Klaar")
        assertEquals("Gefactureerd", TimeFields.withInvoicing(base, listOf("Loopt", "Klaar", "Gefactureerd"), true).invoiced)
        assertEquals("Verstuurd", TimeFields.withInvoicing(base, listOf("Loopt", "Klaar", "Verstuurd"), true).invoiced)
        assertTrue(TimeFields.invoicingChoices(base, listOf("Loopt", "Klaar")).isEmpty())
        assertEquals("", TimeFields.withInvoicing(base, listOf("Loopt", "Klaar"), true).invoiced)
        val off = TimeFields.withInvoicing(base.copy(invoiced = "Gefactureerd", invoiceOnStop = true), listOf("Gefactureerd"), false)
        assertEquals("", off.invoiced)
        assertFalse(off.invoiceOnStop)
    }

    @Test
    fun taskLinkSwitchPicksTheTaskRelationAndClearsOnOff() {
        val none = cfg.copy(taskRelation = null)
        assertEquals("Taak", TimeFields.withTaskLink(none, listOf("Klant", "Taak"), true).taskRelation)
        assertEquals("Klant", TimeFields.withTaskLink(none, listOf("Klant"), true).taskRelation)
        val off = TimeFields.withTaskLink(cfg.copy(taskRequired = true), listOf("Taak"), false)
        assertNull(off.taskRelation)
        assertFalse(off.taskRequired)
    }

    @Test
    fun `atStop - what another device changed since the refresh is kept, a start typed here too`() {
        val known = TimeEntry(id = "p", projectId = "P", description = "old", start = at("09:00"), end = null, running = true)
        val fresh = known.copy(description = "new", start = at("08:30"))
        assertEquals(fresh, TimeTracking.atStop(known, known, fresh))
        assertEquals(at("08:45"), TimeTracking.atStop(known, known.copy(start = at("08:45")), fresh).start)
        assertEquals(known, TimeTracking.atStop(known, known, null))
    }

    @Test
    fun `stoppedMeanwhile - an edit of a timer another device stopped keeps its end`() {
        val entry = TimeEntry(id = "p", projectId = "P", description = "old", start = at("09:00"), end = null, running = true)
        val stopped = entry.copy(id = "p-x", end = at("10:00"), running = false)
        assertEquals(stopped.copy(id = "p") to at("08:45"), TimeTracking.stoppedMeanwhile(entry, at("08:45"), stopped))
        // Not changed here, or after the end: the start Notion has.
        assertEquals(at("09:00"), TimeTracking.stoppedMeanwhile(entry, at("09:00"), stopped)!!.second)
        assertEquals(at("09:00"), TimeTracking.stoppedMeanwhile(entry, at("10:30"), stopped)!!.second)
        assertNull(TimeTracking.stoppedMeanwhile(entry, at("08:45"), entry))
        assertNull(TimeTracking.stoppedMeanwhile(entry, at("08:45"), null))
    }

    @Test
    fun `a start from a widget or the watch asks for the form only when something is missing`() {
        val req = cfg.copy(descriptionRequired = true, taskRelation = "Taak", taskRequired = true)
        assertTrue(TimeTracking.needsForm(req, "", "page1"))
        assertTrue(TimeTracking.needsForm(req, "Mail", null))
        assertTrue(!TimeTracking.needsForm(req, "Mail", "page1"))
        assertTrue(!TimeTracking.needsForm(cfg.copy(descriptionRequired = false, taskRequired = false), "", null))
    }

    @Test
    fun `the timer shown here counts as the one stopped elsewhere, not a newer one of someone else`() {
        val shown = TimeEntry("a", "p", "", at("08:00"), null, running = true)
        val other = TimeEntry("b", "p", "", at("09:00"), null, running = true)
        val ended = shown.copy(running = false, end = at("10:00"))
        val now = at("12:00")
        assertEquals("a", TimeTracking.reconcile(listOf(ended, other), listOf(shown, other), emptySet(), emptyMap(), emptyMap(), now, "a").stoppedElsewhere?.id)
        assertNull(TimeTracking.reconcile(listOf(ended, other), listOf(shown, other), emptySet(), emptyMap(), emptyMap(), now, "b").stoppedElsewhere)
    }

    private fun page(status: String, people: String = "", end: String? = null) = PlannerJson.parseToJsonElement(
        """{"id":"p","properties":{"Naam":{"title":[]},"Datum":{"date":{"start":"2026-12-23T09:00:00Z"${end?.let { ",\"end\":\"$it\"" }.orEmpty()}}},"Status":{"status":{"name":"$status"}},"Wie":{"people":[$people]}}}""",
    ) as JsonObject

    @Test
    fun `another person's running timer in a shared database is not an entry here (audit 2026-12-23)`() {
        val shared = cfg.copy(extraProps = listOf(ExtraProp("Wie", "people", defaultValue = "aaaa-1")))
        val shown = { pg: JsonObject, c: TimeConfig -> TimeTracking.parseEntries(listOf(pg), c, "P", java.time.ZoneOffset.UTC).size }
        assertEquals(0, shown(page("Bezig", """{"id":"bbbb2"}"""), shared))
        assertEquals(1, shown(page("Bezig", """{"id":"aaaa1"}"""), shared))
        assertEquals(1, shown(page("Bezig", """{"id":"bbbb2"},{"id":"aaaa1"}"""), shared))
        assertEquals("nobody filled in", 1, shown(page("Bezig"), shared))
        assertEquals("stopped", 1, shown(page("Klaar", """{"id":"bbbb2"}"""), shared))
        assertEquals("the timer of this device", 1, TimeTracking.parseEntries(listOf(page("Bezig", """{"id":"bbbb2"}""")), shared, "P", java.time.ZoneOffset.UTC, "p").size)
        assertEquals("no default", 1, shown(page("Bezig", """{"id":"bbbb2"}"""), cfg))
    }

    @Test
    fun `running and stopped with one status - an entry with an end has stopped (audit 2026-12-23)`() {
        val same = cfg.copy(done = "Bezig")
        val runs = { end: String?, c: TimeConfig -> TimeTracking.parseEntry(page("Bezig", end = end), c, "P", java.time.ZoneOffset.UTC)!!.running }
        assertEquals(true, runs(null, same))
        assertEquals(false, runs("2026-12-23T10:00:00Z", same))
        assertEquals(true, runs("2026-12-23T10:00:00Z", cfg))
    }

    @Test
    fun `a project with a running timer keeps the place it is tracked in (audit 2026-12-23)`() {
        val p = Project("P", "Werk", "#123456", time = cfg)
        val other = Project("Q", "Thuis", "#123456")
        val on = listOf(TimeEntry(id = "e", projectId = "P", description = "", start = 1, end = null, running = true))
        assertEquals(true, TimeTracking.losesTimer(listOf(p, other), listOf(other), on))
        assertEquals(true, TimeTracking.losesTimer(listOf(p), listOf(p.copy(time = null)), on))
        assertEquals(true, TimeTracking.losesTimer(listOf(p), listOf(p.copy(time = cfg.copy(db = "x"))), on))
        assertEquals(false, TimeTracking.losesTimer(listOf(p), listOf(p.copy(name = "x")), on))
        val toggl = other.copy(toggl = TogglConfig(1, "W", "workspace"))
        val runs = on.map { it.copy(projectId = "Q", readOnly = true) }
        assertEquals(false, TimeTracking.losesTimer(listOf(toggl), listOf(toggl.copy(name = "x")), runs))
        assertEquals("another workspace", true, TimeTracking.losesTimer(listOf(toggl), listOf(toggl.copy(toggl = toggl.toggl!!.copy(workspaceId = 2))), runs))
        assertEquals("another account", true, TimeTracking.losesTimer(listOf(toggl), listOf(toggl.copy(toggl = toggl.toggl!!.copy(acct = "abc123"))), runs))
        assertEquals(false, TimeTracking.losesTimer(listOf(p), emptyList(), on.map { it.copy(running = false) }))
    }

    @Test
    fun `a timer resumed here and stopped elsewhere since is stopped (audit 2026-12-23)`() {
        val stopped = TimeEntry(id = "e", projectId = "P", description = "x", start = at("09:00"), end = at("10:00"), running = false, status = "Klaar")
        val resumed = stopped.copy(end = null, running = true, status = "Bezig")
        assertEquals("Notion lags", resumed, TimeTracking.overOld(stopped, stopped, resumed))
        val elsewhere = stopped.copy(end = at("10:30"))
        assertEquals(elsewhere, TimeTracking.overOld(elsewhere, stopped, resumed))
        assertEquals("a", TimeTracking.overOld(elsewhere, stopped, resumed.copy(description = "a")).description)
    }

    @Test
    fun `the badge shows hours and minutes`() {
        assertEquals("0:00", TimeTracking.badge(-5))
        assertEquals("0:50", TimeTracking.badge(50 * 60_000L + 59_000))
        assertEquals("12:05", TimeTracking.badge((12 * 60 + 5) * 60_000L))
    }
}
