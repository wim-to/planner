package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskPropsTest {
    /** Found by the audit of 2026-12-22 (round 12): the form shows the start only, and saving dropped the end. */
    @Test
    fun `a date over several days keeps its length, and the undo its end`() {
        fun date(start: String, end: String?) = json(if (end == null) """{"start":"$start","end":null}""" else """{"start":"$start","end":"$end"}""")
        val was = date("2026-12-14", "2026-12-18")
        val (fwd, back) = TaskProps.diff(mapOf("P" to "date"), mapOf("P" to "2026-12-14"), mapOf("P" to "2026-12-15"), mapOf("P" to was))
        assertEquals(json("""{"P":{"date":{"start":"2026-12-15","end":"2026-12-19"}}}"""), fwd)
        assertEquals(json("""{"P":{"date":{"start":"2026-12-14","end":"2026-12-18"}}}"""), back)
        assertEquals(json("""{"date":null}"""), TaskProps.keepEnd(was, null))
        assertEquals(json("""{"date":{"start":"2026-12-15"}}"""), TaskProps.keepEnd(date("2026-12-14", null), "2026-12-15"))
        // A time added or taken away: both ends have one, or neither.
        assertEquals(json("""{"date":{"start":"2026-12-15T09:00:00+01:00","end":"2026-12-19T09:00:00+01:00"}}"""), TaskProps.keepEnd(was, "2026-12-15T09:00:00+01:00"))
        val hours = date("2026-12-14T10:00:00.000+01:00", "2026-12-14T12:30:00.000+01:00")
        assertEquals(json("""{"date":{"start":"2026-12-16T09:00:00+01:00","end":"2026-12-16T11:30:00+01:00"}}"""), TaskProps.keepEnd(hours, "2026-12-16T09:00:00+01:00"))
        assertEquals(json("""{"date":{"start":"2026-12-16"}}"""), TaskProps.keepEnd(hours, "2026-12-16"))
    }

    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    @Test
    fun `reads the simple Notion property types`() {
        assertEquals("Bezig", TaskProps.read("status", json("""{"status":{"name":"Bezig"}}""")))
        assertNull(TaskProps.read("select", json("""{"select":null}""")))
        assertEquals(listOf("a", "b"), TaskProps.read("multi_select", json("""{"multi_select":[{"name":"a"},{"name":"b"}]}""")))
        assertEquals(listOf("u1"), TaskProps.read("people", json("""{"people":[{"object":"user","id":"u1"}]}""")))
        assertEquals(true, TaskProps.read("checkbox", json("""{"checkbox":true}""")))
        assertEquals("3", TaskProps.read("number", json("""{"number":3}""")))
        assertEquals("2.5", TaskProps.read("number", json("""{"number":2.5}""")))
        assertEquals("https://x", TaskProps.read("url", json("""{"url":"https://x"}""")))
        assertEquals("2026-11-28", TaskProps.read("date", json("""{"date":{"start":"2026-11-28"}}""")))
        assertNull(TaskProps.read("formula", json("""{"formula":{}}""")))
    }

    @Test
    fun `encodes values back, empty ones as null`() {
        assertEquals("""{"select":{"name":"Hoog"}}""", TaskProps.encode("select", "Hoog").toString())
        assertEquals("""{"status":null}""", TaskProps.encode("status", " ").toString())
        assertEquals("""{"number":1.5}""", TaskProps.encode("number", "1,5").toString())
        assertEquals("""{"people":[{"object":"user","id":"u1"}]}""", TaskProps.encode("people", listOf("u1")).toString())
        assertEquals("""{"date":{"start":"2026-11-28"}}""", TaskProps.encode("date", "2026-11-28").toString())
        assertEquals("""{"date":null}""", TaskProps.encode("date", "").toString())
        assertEquals("""{"checkbox":false}""", TaskProps.encode("checkbox", null).toString())
    }

    @Test
    fun `diff writes only what changed, with the old values as the undo`() {
        val types = mapOf("Status" to "status", "Klaar" to "checkbox", "Tags" to "multi_select")
        val (fwd, back) = TaskProps.diff(
            types,
            mapOf("Status" to "Te doen", "Klaar" to false, "Tags" to listOf("a")),
            mapOf("Status" to "Bezig", "Klaar" to false, "Tags" to listOf("a")),
        )
        assertEquals(setOf("Status"), fwd.keys)
        assertEquals("""{"status":{"name":"Bezig"}}""", fwd["Status"].toString())
        assertEquals("""{"status":{"name":"Te doen"}}""", back["Status"].toString())
        assertEquals(JsonObject(emptyMap()) to JsonObject(emptyMap()), TaskProps.diff(types, mapOf("Klaar" to true), mapOf("Klaar" to true)))
    }
}
