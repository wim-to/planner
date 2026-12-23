package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class ExtraFieldsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val props = listOf(
        TimeFields.Prop("Naam", "title"),
        TimeFields.Prop("Datum", "date"),
        TimeFields.Prop("Status", "status", listOf("Bezig", "Klaar")),
        TimeFields.Prop("Taak", "relation", relationDb = "tasks"),
        TimeFields.Prop("Notitie", "rich_text"),
        TimeFields.Prop("Soort", "select", listOf("Intern", "Klant")),
        TimeFields.Prop("Labels", "multi_select", listOf("a", "b")),
        TimeFields.Prop("Klant", "relation", relationDb = "clients"),
        TimeFields.Prop("Formule", "formula"),
    )
    private val cfg = TimeConfig("db", "Naam", "Datum", "Status", "Bezig", "Klaar", taskRelation = "Taak")

    @Test
    fun `stored fields - a bare name is a field, unknown keys are kept, each once, at most five`() {
        val json = Json.parseToJsonElement(
            """{"x":["Notitie",{"propName":"Soort","required":true,"defaultValue":"Klant","extra":1},{"propName":"Notitie"},{"propName":""},"A","B","C","D"]}""",
        ).jsonObject["x"]
        val list = ExtraFields.decode(json)
        assertEquals(ExtraFields.MAX, list.size)
        assertEquals("Notitie", list[0].propName)
        assertEquals(true, list[1].required)
        assertEquals("Klant", list[1].defaultValue)
        val out = ExtraFields.encode(list).toString()
        assertTrue(out.contains(""""extra":1"""))
        assertTrue(out.contains(""""propName":"Notitie","type":null,"required":false,"defaultValue":null"""))
    }

    @Test
    fun `the settings codec keeps the extra fields of a time config`() {
        val doc = Json.parseToJsonElement(
            """{"projects":[{"id":"p","name":"P","time":{"db":"d","title":"Naam","date":"Datum","status":"Status","running":"Bezig","done":"Klaar","extraProps":[{"propName":"Soort","type":"select","required":true,"defaultValue":"Klant"}]}}]}""",
        ).jsonObject
        val s = SettingsCodec.decode(doc)
        assertEquals(listOf(ExtraProp("Soort", "select", true, "Klant")), s.projects[0].time!!.extraProps.map { it.copy(raw = kotlinx.serialization.json.JsonObject(emptyMap())) })
        val again = SettingsCodec.decode(SettingsCodec.encode(s))
        assertEquals("Soort", again.projects[0].time!!.extraProps.single().propName)
    }

    @Test
    fun `choices and definitions follow the live schema`() {
        assertEquals(listOf("Notitie", "Soort", "Labels", "Klant"), ExtraFields.choices(props, cfg).map { it.name })
        val (defs, missing) = ExtraFields.defs(listOf(ExtraProp("Soort", "rich_text", true), ExtraProp("Weg"), ExtraProp("Formule"), ExtraProp("Klant")), props)
        assertEquals(2, missing)
        assertEquals(listOf("Soort" to "select", "Klant" to "relation"), defs.map { it.name to it.type })
        assertEquals(listOf("Intern", "Klant"), defs[0].options.map { it.second })
        assertEquals("clients", defs[1].relationDb)
    }

    @Test
    fun `values are written per Notion type, empty ones left out at start and cleared on edit`() {
        assertEquals("""{"rich_text":[{"type":"text","text":{"content":"hoi"}}]}""", ExtraFields.buildValue("rich_text", " hoi ", zone).toString())
        assertEquals("""{"number":3.5}""", ExtraFields.buildValue("number", "3,5", zone).toString())
        assertEquals("""{"number":4}""", ExtraFields.buildValue("number", "4", zone).toString())
        assertNull(ExtraFields.buildValue("number", "x", zone))
        assertEquals("""{"multi_select":[{"name":"a"},{"name":"b"}]}""", ExtraFields.buildValue("multi_select", "a, b", zone).toString())
        assertEquals("""{"people":[{"id":"u1"}]}""", ExtraFields.buildValue("people", "u1", zone).toString())
        assertEquals("""{"checkbox":false}""", ExtraFields.buildValue("checkbox", "false", zone).toString())
        assertEquals("""{"date":{"start":"2026-11-29T09:30:00+01:00"}}""", ExtraFields.buildValue("date", "2026-11-29T09:30", zone).toString())
        assertEquals("""{"date":{"start":"2026-11-29"}}""", ExtraFields.buildValue("date", "2026-11-29", zone).toString())
        assertEquals("""{"files":[{"name":"https://x.be/a.pdf","type":"external","external":{"url":"https://x.be/a.pdf"}}]}""", ExtraFields.buildValue("files", "https://x.be/a.pdf", zone).toString())
        assertEquals("""{"select":null}""", ExtraFields.emptyProperty("select").toString())
        val defs = listOf(ExtraDef("A", "rich_text"), ExtraDef("B", "select"), ExtraDef("C", "checkbox"))
        assertEquals(setOf("B", "C"), ExtraFields.properties(defs, mapOf("A" to "", "B" to "Klant", "C" to "true"), zone).keys)
        assertEquals("""{"rich_text":[]}""", ExtraFields.properties(defs, mapOf("A" to ""), zone, clear = true)["A"].toString())
    }

    @Test
    fun `values are read back from a page`() {
        val page = Json.parseToJsonElement(
            """{"Notitie":{"type":"rich_text","rich_text":[{"plain_text":"he"},{"plain_text":"llo"}]},"Labels":{"type":"multi_select","multi_select":[{"name":"a"},{"name":"b"}]},"Wie":{"type":"people","people":[{"id":"u1"}]},"Ok":{"type":"checkbox","checkbox":true},"Wanneer":{"type":"date","date":{"start":"2026-11-29T08:30:00.000Z"}},"Aantal":{"type":"number","number":2},"Formule":{"type":"formula","formula":{}}}""",
        ).jsonObject
        val v = ExtraFields.valuesFromPage(page, listOf("Notitie", "Labels", "Wie", "Ok", "Wanneer", "Aantal", "Formule", "Weg").map { ExtraProp(it) }, zone)
        assertEquals(mapOf("Notitie" to "hello", "Labels" to "a,b", "Wie" to "u1", "Ok" to "true", "Wanneer" to "2026-11-29T09:30", "Aantal" to "2"), v)
    }

    @Test
    fun `a default value pre-fills a new timer and required empty fields block the stop`() {
        val defs = listOf(ExtraDef("A", "multi_select", required = true, defaultValue = "a"), ExtraDef("B", "rich_text", required = true), ExtraDef("C", "checkbox", required = true))
        assertEquals(mapOf("A" to "a", "B" to "", "C" to "false"), ExtraFields.initialValues(defs))
        assertEquals("x", ExtraFields.initialValues(defs, mapOf("B" to "x"))["B"])
        assertEquals(listOf("B"), ExtraFields.missingRequired(defs, ExtraFields.initialValues(defs)))
        assertEquals(listOf("A", "B"), ExtraFields.missingRequired(defs, mapOf("A" to " , ")))
    }

    @Test
    fun `a required empty relation with one option is filled in at stop`() {
        val defs = listOf(
            ExtraDef("Opdracht", "relation", required = true, options = listOf("o1" to "Site")),
            ExtraDef("Klant", "relation", required = true, options = listOf("k1" to "A", "k2" to "B")),
            ExtraDef("Vrij", "relation", options = listOf("v1" to "V")),
        )
        val out = ExtraFields.autoFillRelations(defs, mapOf("Opdracht" to "", "Klant" to "", "Vrij" to ""))
        assertEquals(mapOf("Opdracht" to "o1", "Klant" to "", "Vrij" to ""), out)
        // A value already chosen stays.
        assertEquals("o9", ExtraFields.autoFillRelations(defs, mapOf("Opdracht" to "o9"))["Opdracht"])
    }

    @Test
    fun `default values are stored as text, and dates and files have none`() {
        assertEquals("true", ExtraFields.defaultString("checkbox", "true"))
        assertNull(ExtraFields.defaultString("checkbox", "false"))
        assertEquals("a,b", ExtraFields.defaultString("multi_select", " a , b "))
        assertNull(ExtraFields.defaultString("multi_select", ""))
        assertEquals("x", ExtraFields.defaultString("rich_text", " x "))
        assertNull(ExtraFields.defaultString("select", ""))
        assertTrue(ExtraFields.hasDefault("relation"))
        assertEquals(false, ExtraFields.hasDefault("date"))
        assertEquals(false, ExtraFields.hasDefault("files"))
        assertEquals(mapOf("Soort" to "Overleg", "Fact" to "false"), ExtraFields.initialValues(listOf(ExtraDef("Soort", "select", defaultValue = "Overleg"), ExtraDef("Fact", "checkbox"))))
    }

    @Test
    fun `a file kept in Notion is not written back as a link that stops working`() {
        val temporary = "https://prod-files-secure.s3.us-west-2.amazonaws.com/a/b.pdf?X-Amz-Expires=3600&X-Amz-Signature=ab"
        assertTrue(ExtraFields.isNotionFile(temporary))
        assertEquals(false, ExtraFields.isNotionFile("https://x.be/a.pdf?Expires=1"))
        val defs = listOf(ExtraDef("Bijlage", "files"))
        assertTrue(ExtraFields.properties(defs, mapOf("Bijlage" to temporary), zone, clear = true).isEmpty())
        assertEquals(setOf("Bijlage"), ExtraFields.properties(defs, mapOf("Bijlage" to "https://x.be/a.pdf"), zone, clear = true).keys)
    }
}
