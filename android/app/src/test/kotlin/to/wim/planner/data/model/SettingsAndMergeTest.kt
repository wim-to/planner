package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsAndMergeTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private val doc = json(
        """
        {"v":1,"theme":"dark","lang":"en","weekStart":1,"hours":{"from":8,"to":19},"view":"3day",
         "cal":{"me@x":{"on":true,"color":"#123456"},"other":{"on":false,"color":null}},
         "slotCal":"slots","groupByProject":true,
         "calsync":{"sources":[{"url":"https://example.org/cal.ics"}],"freq":30},
         "projects":[{"id":"p1","name":"Algemeen","color":"#3949AB","hidden":false,"extraKey":7,
            "sources":[{"type":"notion","db":"db1","title":"Taken","planning":"Gepland","deadline":null},
                       {"type":"clickup","level":"list","id":"901","title":"Lijst","mine":true,"team":"t1"}],
            "time":{"db":"tdb","title":"Naam","date":"Datum","status":"Status","running":"Bezig","done":"Klaar",
                    "taskRelation":"Taak","opdracht":null,"roundingMinutes":10,"descriptionRequired":true}}]}
        """,
    )

    @Test
    fun `decodes the shared settings document`() {
        val s = SettingsCodec.decode(doc)
        assertEquals("dark", s.theme)
        assertEquals("en", s.lang)
        assertEquals(8, s.hoursFrom)
        assertEquals("3day", s.view)
        assertEquals(false, s.cal["other"]!!.on)
        val p = s.projects.single()
        // A project from before the choice per project keeps its slots in the one calendar of then.
        assertEquals("slots", p.slotCal)
        assertEquals(false, p.slotFree)
        assertEquals(NotionSource("db1", "Taken", "Gepland", null, p.sources[0].raw), p.sources[0])
        assertEquals("t1", (p.sources[1] as ClickUpSource).team)
        assertEquals(10, p.time!!.roundingMinutes)
        assertNull(p.time.opdracht)
        // The one calendar of then is folded into the projects and no longer written at the top.
        val out = SettingsCodec.encode(s)
        assertNull(out["slotCal"])
        assertEquals("slots", (out["projects"] as kotlinx.serialization.json.JsonArray).let { (it[0] as kotlinx.serialization.json.JsonObject)["slotCal"].toString().trim('"') })
    }

    @Test
    fun `taskRequired is read, and only written once it was on`() {
        val t = SettingsCodec.decode(doc).projects.single().time!!
        assertEquals(false, t.taskRequired)
        val plain = SettingsCodec.encode(SettingsCodec.decode(doc)).toString()
        assertEquals(false, "taskRequired" in plain)
        val on = SettingsCodec.decode(doc).let { s -> s.copy(projects = s.projects.map { p -> p.copy(time = p.time!!.copy(taskRequired = true)) }) }
        val back = SettingsCodec.decode(SettingsCodec.encode(on)).projects.single().time!!
        assertEquals(true, back.taskRequired)
    }

    @Test
    fun `the invoiced status is read, and only written once set`() {
        val plain = SettingsCodec.encode(SettingsCodec.decode(doc)).toString()
        assertEquals(false, "invoiced" in plain)
        assertEquals(false, "invoiceOnStop" in plain)
        val on = SettingsCodec.decode(doc).let { s -> s.copy(projects = s.projects.map { p -> p.copy(time = p.time!!.copy(invoiced = "Gefactureerd", invoiceOnStop = true)) }) }
        val back = SettingsCodec.decode(SettingsCodec.encode(on)).projects.single().time!!
        assertEquals("Gefactureerd", back.invoiced)
        assertEquals(true, back.invoiceOnStop)
        assertEquals("Gefactureerd", back.stoppedStatus)
    }

    @Test
    fun `the old opdracht becomes a required relation field placed first`() {
        val s = SettingsCodec.decode(
            json(
                """{"projects":[{"id":"p","name":"P","color":"#3949AB","time":{"db":"t","title":"Naam","date":"Datum","status":"Status","running":"Bezig","done":"Klaar",
                  "opdracht":"Opdracht","extraProps":[{"propName":"Soort","type":"select","required":false,"defaultValue":"Overleg"}]}}]}""",
            ),
        )
        val t = s.projects.single().time!!
        assertNull(t.opdracht)
        assertEquals(listOf(ExtraProp("Opdracht", "relation", required = true), ExtraProp("Soort", "select", defaultValue = "Overleg")), t.extraProps.map { it.copy(raw = JsonObject(emptyMap())) })
        // Written back without the opdracht, so it migrates once.
        val again = SettingsCodec.decode(SettingsCodec.encode(s)).projects.single().time!!
        assertEquals(listOf("Opdracht", "Soort"), again.extraProps.map { it.propName })
        assertEquals("Overleg", again.extraProps[1].defaultValue)
    }

    @Test
    fun `the date choices of sources, assigned to me and the done status are read and written back`() {
        val s = SettingsCodec.decode(
            json(
                """{"projects":[{"id":"p","name":"P","color":"#3949AB","sources":[
                  {"type":"notion","db":"d","title":"T","planning":null,"deadline":"Deadline","manual":true,"mine":true,"assignee":"Wie","doneStatus":"Gereed"},
                  {"type":"clickup","level":"list","id":"1","title":"L","dateIs":"planning"},
                  {"type":"gtasks","id":"g","title":"G"},
                  {"type":"gtasks","id":"h","title":"H","dateIs":"odd"}]}]}""",
            ),
        )
        val src = s.projects.single().sources
        val n = src[0] as NotionSource
        assertEquals(true, n.manual)
        assertEquals(true, n.mine)
        assertEquals("Wie", n.assignee)
        assertEquals("Gereed", n.doneStatus)
        assertNull(n.planning)
        assertEquals(TaskSource.PLANNING, (src[1] as ClickUpSource).dateIs)
        // Google's date is always the planning (Wim, 2026-12-05).
        assertEquals(TaskSource.PLANNING, (src[2] as GoogleTasksSource).dateIs)
        assertEquals(TaskSource.PLANNING, (src[3] as GoogleTasksSource).dateIs)
        val out = SettingsCodec.encode(s)
        val outSources = (out.a("projects")[0] as JsonObject).a("sources")
        assertEquals(JsonPrimitive(true), (outSources[0] as JsonObject)["manual"])
        assertEquals(JsonPrimitive("Wie"), (outSources[0] as JsonObject)["assignee"])
        assertEquals(JsonPrimitive("Gereed"), (outSources[0] as JsonObject)["doneStatus"])
        assertEquals(JsonPrimitive("planning"), (outSources[1] as JsonObject)["dateIs"])
    }

    @Test
    fun `task sources load only open tasks unless Alleen onvoltooide taken is switched off`() {
        val s = SettingsCodec.decode(
            json(
                """{"projects":[{"id":"p","name":"P","color":"#3949AB","sources":[
                  {"type":"notion","db":"d"},
                  {"type":"clickup","level":"list","id":"1","openOnly":false},
                  {"type":"gtasks","id":"g","openOnly":true}]}]}""",
            ),
        )
        val src = s.projects.single().sources
        assertEquals(listOf(true, false, true), src.map { it.openOnly })
        // Written for every source type, under the key Windows uses.
        val out = (SettingsCodec.encode(s).a("projects")[0] as JsonObject).a("sources").map { (it as JsonObject)["openOnly"] }
        assertEquals(listOf(JsonPrimitive(true), JsonPrimitive(false), JsonPrimitive(true)), out)
    }

    @Test
    fun `encoding keeps keys this app does not know, such as calsync`() {
        val s = SettingsCodec.decode(doc)
        val out = SettingsCodec.encode(s.copy(theme = "light"))
        assertEquals(doc["calsync"], out["calsync"])
        assertEquals(JsonPrimitive(7), (out.a("projects")[0] as JsonObject)["extraKey"])
        assertEquals(JsonPrimitive("light"), out["theme"])
        val back = SettingsCodec.decode(out)
        // The sources gain the keys every app now writes (manual, mine, assignee, dateIs), so the
        // projects are compared without their raw JSON; a second round trip changes nothing.
        assertEquals(bare(s.copy(theme = "light", raw = out)), bare(back.copy(raw = out, notify = back.notify.copy(raw = s.notify.raw))))
        assertEquals(out, SettingsCodec.encode(back))
    }

    @Test
    fun `birthday notifications are read and written under the keys Windows uses`() {
        val s = SettingsCodec.decode(PlannerJson.parseToJsonElement("""{"notify":{"birthdays":false,"birthdayAlerts":[{"days":7,"time":"20:30"},{"days":0,"time":"09:00"}]}}""").jsonObject)
        assertEquals(false, s.notify.birthdays)
        assertEquals(listOf(BirthdayAlert(7, "20:30"), BirthdayAlert(0, "09:00")), s.notify.birthdayAlerts)
        val bad = SettingsCodec.decode(PlannerJson.parseToJsonElement("""{"notify":{"birthdayAlerts":[{"days":3,"time":"25:00"}]}}""").jsonObject)
        assertEquals(listOf(BirthdayAlert()), bad.notify.birthdayAlerts)
        val out = SettingsCodec.encode(s)["notify"] as JsonObject
        assertEquals(JsonPrimitive(false), out["birthdays"])
        assertEquals(
            PlannerJson.parseToJsonElement("""[{"days":7,"time":"20:30"},{"days":0,"time":"09:00"}]"""),
            out["birthdayAlerts"],
        )
    }

    private val none = JsonObject(emptyMap())

    private fun bare(s: PlannerSettings) = s.copy(
        projects = s.projects.map { p ->
            p.copy(
                raw = none,
                sources = p.sources.map {
                    when (it) {
                        is NotionSource -> it.copy(raw = none)
                        is ClickUpSource -> it.copy(raw = none)
                        is GoogleTasksSource -> it.copy(raw = none)
                    }
                },
            )
        },
    )

    @Test
    fun `date and time formats and the display switches are read, checked and written back`() {
        val d = SettingsCodec.decode(json("""{}"""))
        assertEquals("DD/MM/YYYY", d.dateFormat)
        assertEquals("24h", d.timeFormat)
        assertEquals(true, d.showNotionLink)
        assertEquals(true, d.showArchiveAction)
        assertEquals(true, d.showStats)
        assertEquals(false, SettingsCodec.decode(json("""{"showStats":false}""")).showStats)
        assertEquals(JsonPrimitive(false), SettingsCodec.encode(d.copy(showStats = false))["showStats"])
        val s = SettingsCodec.decode(json("""{"dateFormat":"YYYY-MM-DD","timeFormat":"12h","showNotionLink":false,"showArchiveAction":false}"""))
        assertEquals("YYYY-MM-DD", s.dateFormat)
        assertEquals("12h", s.timeFormat)
        assertEquals(false, s.showNotionLink)
        assertEquals(false, s.showArchiveAction)
        val odd = SettingsCodec.decode(json("""{"dateFormat":"D.M.Y","timeFormat":"am/pm"}"""))
        assertEquals("DD/MM/YYYY", odd.dateFormat)
        assertEquals("24h", odd.timeFormat)
        val out = SettingsCodec.encode(s)
        assertEquals(JsonPrimitive("YYYY-MM-DD"), out["dateFormat"])
        assertEquals(JsonPrimitive("12h"), out["timeFormat"])
        assertEquals(JsonPrimitive(false), out["showNotionLink"])
        assertEquals(JsonPrimitive(false), out["showArchiveAction"])
    }

    @Test
    fun `defaults for a missing or odd document`() {
        val s = SettingsCodec.decode(json("""{"lang":"nl-BE","weekStart":0,"hours":{"from":22,"to":3}}"""))
        assertEquals("nl", s.lang)
        assertEquals(7, s.weekStart)
        assertEquals(22, s.hoursFrom)
        assertEquals(23, s.hoursTo)
    }

    @Test
    fun `every language and System are kept, other tags map by language`() {
        for (lang in listOf("system", "nl", "en", "fr", "de", "es", "it")) {
            assertEquals(lang, SettingsCodec.decode(json("""{"lang":"$lang"}""")).lang)
        }
        assertEquals("de", SettingsCodec.decode(json("""{"lang":"de-AT"}""")).lang)
        assertEquals("nl", SettingsCodec.decode(json("""{"lang":"pl"}""")).lang)
    }

    @Test
    fun `settings merge re-applies only local top-level changes and keeps calsync`() {
        val base = json("""{"theme":"system","lang":"nl","calsync":{"a":1}}""")
        val local = json("""{"theme":"dark","lang":"nl","calsync":{"a":1}}""")
        val remote = json("""{"theme":"system","lang":"en","calsync":{"a":2},"slotCal":"x"}""")
        val merged = SyncMerge.mergeSettings(remote, local, base)
        assertEquals(json("""{"theme":"dark","lang":"en","calsync":{"a":2},"slotCal":"x"}"""), merged)
    }

    @Test
    fun `settings merge per project and per calendar, changes on two devices both stay`() {
        val base = json("""{"projects":[{"id":"a","name":"A","color":"#111"},{"id":"b","name":"B","color":"#222"}],"cal":{"c1":{"on":true},"c2":{"on":true}}}""")
        val local = json("""{"projects":[{"id":"a","name":"A2","color":"#111"},{"id":"b","name":"B","color":"#222"}],"cal":{"c1":{"on":false},"c2":{"on":true}}}""")
        val remote = json("""{"projects":[{"id":"a","name":"A","color":"#111"},{"id":"b","name":"B","color":"#999"},{"id":"c","name":"C","color":"#333"}],"cal":{"c1":{"on":true,"color":"#f00"},"c2":{"on":true}}}""")
        val merged = SyncMerge.mergeSettings(remote, local, base)
        assertEquals(
            json("""{"projects":[{"id":"a","name":"A2","color":"#111"},{"id":"b","name":"B","color":"#999"},{"id":"c","name":"C","color":"#333"}],"cal":{"c1":{"on":false,"color":"#f00"},"c2":{"on":true}}}"""),
            merged,
        )
    }

    @Test
    fun `three-way merge with removed, reordered and values changed on both sides`() {
        // A project removed here stays removed; one added elsewhere is kept.
        val base = json("""{"p":[{"id":"a"},{"id":"b"}]}""")
        assertEquals(json("""{"p":[{"id":"b"},{"id":"r"}]}"""), SyncMerge.merge3(json("""{"p":[{"id":"a"},{"id":"b"},{"id":"r"}]}"""), json("""{"p":[{"id":"b"}]}"""), base))
        // Reordered here: this device's order, items added elsewhere after it.
        assertEquals(json("""{"p":[{"id":"b"},{"id":"a"},{"id":"r"}]}"""), SyncMerge.merge3(json("""{"p":[{"id":"a"},{"id":"b"},{"id":"r"}]}"""), json("""{"p":[{"id":"b"},{"id":"a"}]}"""), base))
        // The same value changed on both sides: this device wins; a list without ids is one value.
        assertEquals(json("""{"x":"l","s":[1]}"""), SyncMerge.merge3(json("""{"x":"r","s":[1,2,3]}"""), json("""{"x":"l","s":[1]}"""), json("""{"x":"b","s":[1,2]}""")))
    }

    @Test
    fun `planning merge works per task key, removals included`() {
        val base = json("""{"plans":{"1":{"ps":"2026-11-28"},"2":{"ps":"2026-11-29"}},"meetings":{}}""")
        val local = json("""{"plans":{"1":{"ps":"2026-11-30"}},"meetings":{"notion:a":{"cal":"c","ev":"e"}}}""")
        val remote = json("""{"plans":{"1":{"ps":"2026-11-28"},"2":{"ps":"2026-11-29"},"3":{"ps":"2026-12-01"}},"meetings":{"clickup:9":{"cal":"c","ev":"f"}},"other":true}""")
        val merged = SyncMerge.mergePlanning(remote, local, base)
        val doc = PlanningDoc.decode(merged)
        assertEquals(setOf("1", "3"), doc.plans.keys)
        assertEquals("2026-11-30", doc.plans["1"]!!.ps)
        assertEquals(setOf("notion:a", "clickup:9"), doc.meetings.keys)
        assertEquals(JsonPrimitive(true), merged["other"])
    }

    @Test
    fun `a plan or a meeting link changed on both sides is never half of each`() {
        val base = json("""{"plans":{"a":{"ps":"09:00","pe":"10:00"}},"meetings":{"t":{"cal":"c","ev":"1"}}}""")
        val remote = json("""{"plans":{"a":{"ps":"14:00","pe":"15:00"},"n":{"ps":"08:00","pe":"08:30"}},"meetings":{"t":{"cal":"d","ev":"2"}}}""")
        val local = json("""{"plans":{"a":{"ps":"09:00","pe":"11:00"},"n":{"ps":"16:00"}},"meetings":{"t":{"cal":"c","ev":"3"}}}""")
        assertEquals(local, SyncMerge.mergePlanning(remote, local, base))
        // Changed only over there: theirs, whole.
        assertEquals(remote["plans"], SyncMerge.mergePlanning(remote, base, base)["plans"])
        // The settings' list of calendars has the same name and still merges per calendar.
        assertEquals(json("""{"cal":{"x":3,"y":2}}"""), SyncMerge.mergeSettings(json("""{"cal":{"x":1,"y":2}}"""), json("""{"cal":{"x":3,"y":1}}"""), json("""{"cal":{"x":1,"y":1}}""")))
    }

    @Test
    fun `planning document round trip`() {
        val p = PlanningDoc(mapOf("86x" to PlanValues("2026-11-28T10:00:00+01:00", null)), mapOf("clickup:86x" to MeetingLink("c", "e")))
        val back = PlanningDoc.decode(PlanningDoc.encode(p))
        assertEquals(p.plans, back.plans)
        assertEquals(p.meetings, back.meetings)
    }

    @Test
    fun `meeting order numbers are read and written, and absent when not set`() {
        // Planner's own deadlines come along; a document without them gets no empty key.
        val own = PlanningDoc.decode(json("""{"plans":{},"deadlines":{"x":"2026-12-09","y":null}}"""))
        assertEquals(mapOf("x" to "2026-12-09"), own.deadlines)
        assertEquals(json("""{"x":"2026-12-09"}"""), PlanningDoc.encode(own)["deadlines"])
        assertEquals(json("{}"), PlanningDoc.encode(own.copy(deadlines = emptyMap()))["deadlines"])
        assertNull(PlanningDoc.encode(PlanningDoc())["deadlines"])
        val doc = PlanningDoc.decode(json("""{"meetings":{"notion:a":{"cal":"c","ev":"e","o":2},"notion:b":{"cal":"c","ev":"e"},"notion:c":{"cal":"c","ev":"e","o":"x"}}}"""))
        assertEquals(MeetingLink("c", "e", 2), doc.meetings["notion:a"])
        assertEquals(MeetingLink("c", "e"), doc.meetings["notion:b"])
        assertEquals(MeetingLink("c", "e"), doc.meetings["notion:c"])
        val meetings = PlanningDoc.encode(doc)["meetings"]!!.jsonObject
        assertEquals(JsonPrimitive(2), meetings["notion:a"]!!.jsonObject["o"])
        assertNull(meetings["notion:b"]!!.jsonObject["o"])
    }

    @Test
    fun `project colours follow Google Calendar's colours`() {
        assertEquals(11, SettingsCodec.GOOGLE_COLORS.size)
        assertEquals("tomato" to "#D50000", SettingsCodec.GOOGLE_COLORS.first())
        assertEquals("#039BE5", SettingsCodec.nextProjectColor(emptyList()))
        assertEquals("#0B8043", SettingsCodec.nextProjectColor(listOf("#039be5")))
        // A colour no project has yet, not the next in turn.
        assertEquals("#039BE5", SettingsCodec.nextProjectColor(listOf("#8E24AA")))
        assertEquals("#039BE5", SettingsCodec.nextProjectColor(SettingsCodec.PROJECT_COLORS))
        assertEquals(SettingsCodec.GOOGLE_COLORS.map { it.second }.toSet(), SettingsCodec.PROJECT_COLORS.toSet())
        val s = SettingsCodec.decode(PlannerJson.parseToJsonElement("""{"projects":[{"id":"p","name":"x","color":"blue"}]}""").jsonObject)
        assertEquals("#039BE5", s.projects[0].color)
    }

    @Test
    fun `the week start is stored as 0 for Sunday and read back from 0 or 7`() {
        assertEquals(JsonPrimitive(0), SettingsCodec.encode(PlannerSettings(weekStart = 7))["weekStart"])
        assertEquals(JsonPrimitive(1), SettingsCodec.encode(PlannerSettings(weekStart = 1))["weekStart"])
        assertEquals(JsonPrimitive(6), SettingsCodec.encode(PlannerSettings(weekStart = 6))["weekStart"])
        assertEquals(7, SettingsCodec.decode(json("""{"weekStart":0}""")).weekStart)
        assertEquals(7, SettingsCodec.decode(json("""{"weekStart":7}""")).weekStart)
        assertEquals(7, SettingsCodec.decode(SettingsCodec.encode(PlannerSettings(weekStart = 7))).weekStart)
    }

    @Test
    fun `notify per calendar and project is only written when off`() {
        val doc = SettingsCodec.encode(
            PlannerSettings(
                cal = mapOf("a" to CalendarPref(), "b" to CalendarPref(notify = false)),
                projects = listOf(Project("p1", "Een", "#000000"), Project("p2", "Twee", "#000000", notify = false)),
            ),
        )
        val cal = doc["cal"]!!.jsonObject
        assertNull(cal["a"]!!.jsonObject["notify"])
        assertEquals(JsonPrimitive(false), cal["b"]!!.jsonObject["notify"])
        val back = SettingsCodec.decode(doc)
        assertEquals(listOf(true, false), listOf(back.cal["a"]!!.notify, back.cal["b"]!!.notify))
        assertEquals(listOf(true, false), back.projects.map { it.notify })
        // Switched back on, the key goes away again.
        val on = SettingsCodec.encode(back.copy(cal = back.cal.mapValues { it.value.copy(notify = true) }))
        assertNull(on["cal"]!!.jsonObject["b"]!!.jsonObject["notify"])
    }

    @Test
    fun `each project keeps its own time slot calendar and busy or free`() {
        val d = json(
            """{"slotCal":"old","projects":[{"id":"a","name":"A","color":"#000000","slotCal":"werk","slotFree":true},
               {"id":"b","name":"B","color":"#000000","slotCal":null},{"id":"c","name":"C","color":"#000000"}]}""",
        )
        val s = SettingsCodec.decode(d)
        assertEquals(listOf("werk" to true, null to false, "old" to false), s.projects.map { it.slotCal to it.slotFree })
        assertEquals(setOf("werk", "old"), s.slotCalendars)
        val out = SettingsCodec.encode(s)
        // Written per project; the top-level value of before is folded in and no longer written (2026-12-15).
        assertNull(out["slotCal"])
        assertEquals(listOf("werk", null, "old"), out.a("projects").map { (it as JsonObject).s("slotCal") })
        assertEquals(true, (out.a("projects")[0] as JsonObject).b("slotFree"))
        assertNull(SettingsCodec.decode(json("""{"projects":[{"id":"a","name":"A","color":"#000000"}]}""")).projects.single().slotCal)
    }

    // Planner 3.1.0 is 1.53.3 again (Wim, 2026-12-15). It must read a document that 3.0.0 wrote:
    // version 2, routines, a start place, weekly goals and projects made from routine categories,
    // and keep what it doesn't know so nothing is lost.
    @Test
    fun `a settings document from 3_0_0 is read and its newer keys stay`() {
        val newer = json(
            """
            {"v":2,"theme":"dark","view":"week","home":"today",
             "cal":{"me":{"on":true,"color":"#039BE5","icon":"pill"}},
             "routines":{"acct":"1","db":"r1","log":"l1"},"routineOrder":["x"],
             "projects":[{"id":"p1","name":"Werk","color":"#039BE5","slotCal":"slots","weekGoal":10,"routineMinutes":15,
                          "sources":[{"type":"notion","db":"d1"}]},
                         {"id":"r-medicatie","name":"Medicatie","color":"#0B8043","routineMinutes":5}]}
            """,
        )
        val s = SettingsCodec.decode(newer)
        assertEquals("week", s.view)
        assertEquals(listOf("p1", "r-medicatie"), s.projects.map { it.id })
        assertEquals("slots", s.projects[0].slotCal)
        val back = SettingsCodec.encode(s)
        assertEquals(newer["home"], back["home"])
        // Routines and weekly goals are this version's own again: read, not only kept.
        assertEquals("r1", s.routines?.db)
        assertEquals("l1", s.routines?.log)
        assertEquals(10.0, s.projects[0].weekGoal)
        assertEquals(newer["routineOrder"], back["routineOrder"])
        val p1 = back["projects"].toString()
        org.junit.Assert.assertTrue("\"routineMinutes\":15" in p1)
    }

    @Test
    fun `a project's routine categories are read and written, and stay away until set`() {
        val s = SettingsCodec.decode(json("""{"projects":[{"id":"p1","name":"Gezondheid","color":"#039BE5","routineCats":[" Medicatie","","Medicatie",3]},{"id":"p2","name":"Werk","color":"#039BE5"}]}"""))
        assertEquals(listOf("Medicatie", ""), s.projects[0].routineCats)
        assertEquals(null, s.projects[1].routineCats)
        val back = SettingsCodec.encode(s)["projects"].toString()
        org.junit.Assert.assertTrue("\"routineCats\":[\"Medicatie\",\"\"]" in back)
        assertEquals(1, Regex("routineCats").findAll(back).count())
    }
}
