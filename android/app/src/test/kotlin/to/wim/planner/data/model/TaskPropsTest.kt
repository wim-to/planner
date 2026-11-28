package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskPropsTest {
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
