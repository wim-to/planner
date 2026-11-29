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
        assertEquals("slots", s.slotCal)
        val p = s.projects.single()
        assertEquals(NotionSource("db1", "Taken", "Gepland", null, p.sources[0].raw), p.sources[0])
        assertEquals("t1", (p.sources[1] as ClickUpSource).team)
        assertEquals(10, p.time!!.roundingMinutes)
        assertNull(p.time.opdracht)
    }

    @Test
    fun `encoding keeps keys this app does not know, such as calsync`() {
        val s = SettingsCodec.decode(doc)
        val out = SettingsCodec.encode(s.copy(theme = "light"))
        assertEquals(doc["calsync"], out["calsync"])
        assertEquals(JsonPrimitive(7), (out.a("projects")[0] as JsonObject)["extraKey"])
        assertEquals(JsonPrimitive("light"), out["theme"])
        val back = SettingsCodec.decode(out)
        assertEquals(s.copy(theme = "light", raw = out), back.copy(raw = out, notify = back.notify.copy(raw = s.notify.raw)))
    }

    @Test
    fun `date and time formats and the display switches are read, checked and written back`() {
        val d = SettingsCodec.decode(json("""{}"""))
        assertEquals("DD/MM/YYYY", d.dateFormat)
        assertEquals("24h", d.timeFormat)
        assertEquals(true, d.showNotionLink)
        assertEquals(true, d.showArchiveAction)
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
    fun `planning document round trip`() {
        val p = PlanningDoc(mapOf("86x" to PlanValues("2026-11-28T10:00:00+01:00", null)), mapOf("clickup:86x" to MeetingLink("c", "e")))
        val back = PlanningDoc.decode(PlanningDoc.encode(p))
        assertEquals(p.plans, back.plans)
        assertEquals(p.meetings, back.meetings)
    }

    @Test
    fun `meeting order numbers are read and written, and absent when not set`() {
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
        assertEquals("#039BE5", SettingsCodec.nextProjectColor(0))
        assertEquals("#0B8043", SettingsCodec.nextProjectColor(1))
        assertEquals("#039BE5", SettingsCodec.nextProjectColor(11))
        assertEquals(SettingsCodec.GOOGLE_COLORS.map { it.second }.toSet(), SettingsCodec.PROJECT_COLORS.toSet())
        val s = SettingsCodec.decode(PlannerJson.parseToJsonElement("""{"projects":[{"id":"p","name":"x","color":"blue"}]}""").jsonObject)
        assertEquals("#039BE5", s.projects[0].color)
    }
}
