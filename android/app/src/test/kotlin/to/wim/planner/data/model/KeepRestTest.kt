package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as lib/keepRest.test.js on Windows. */
class KeepRestTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject
    private fun plain(s: String, bold: Boolean = false) = jsonOf("type" to "text", "text" to mapOf("content" to s), "annotations" to mapOf("bold" to bold), "plain_text" to s)
    private fun link(s: String) = jsonOf("type" to "text", "text" to mapOf("content" to s, "link" to mapOf("url" to "https://x.example")), "annotations" to mapOf("bold" to false), "plain_text" to s, "href" to "https://x.example")
    private fun text(runs: List<Any?>) = runs.joinToString("") { (it as JsonObject).s("plain_text").orEmpty() }
    private val was = listOf(plain("Call Jan.\nSee "), link("contract"), plain("URGENT", bold = true))

    @Test fun `a changed text keeps its links, looks and line breaks`() {
        val out = KeepRest.changedText(was, "Call Jan.\nSee contractURGENT!")
        assertEquals("Call Jan.\nSee contractURGENT!", text(out))
        assertEquals("https://x.example", (out[1] as JsonObject).o("text").o("link").s("url"))
        assertEquals(true, (out[2] as JsonObject).o("annotations").b("bold"))
        val other = KeepRest.changedText(was, "Call An.\nSee contractURGENT")
        assertEquals("Call An.\nSee contractURGENT", text(other))
        assertEquals("contract", other.map { it as JsonObject }.first { it.o("text").o("link") != null }.o("text").s("content"))
        assertTrue(KeepRest.changedText(was, "").isEmpty())
    }

    @Test fun `any change gives exactly the new text`() {
        val words = listOf("a", "b", "ab", "\n", "contract", "\uD83D\uDE00", "\uD83D\uDE01", "")
        val rnd = java.util.Random(1)
        repeat(3000) {
            val next = List(rnd.nextInt(6)) { words[rnd.nextInt(words.size)] }.joinToString("")
            val old = List(rnd.nextInt(4)) { if (rnd.nextBoolean()) plain(words[rnd.nextInt(6)]) else link(words[rnd.nextInt(6)]) }
            val out = KeepRest.changedText(old, next)
            assertEquals(next, text(out))
            assertTrue(out.all { r -> (r as JsonObject).s("plain_text")!!.let { s -> String(s.toByteArray(), Charsets.UTF_8) == s } })
        }
    }

    @Test fun `mentions stay mentions, and one Notion does not take back becomes text`() {
        val user = json("""{"type":"mention","mention":{"type":"user","user":{"object":"user","id":"u1","name":"An"}},"plain_text":"@An"}""")
        val preview = json("""{"type":"mention","mention":{"type":"link_preview","link_preview":{"url":"https://y.example"}},"plain_text":"https://y.example","href":"https://y.example"}""")
        val out = KeepRest.changedText(listOf(plain("Ask "), user, plain(" "), preview), "Ask @An https://y.example now")
        assertEquals(json("""{"type":"user","user":{"id":"u1"}}"""), (out[1] as JsonObject).o("mention"))
        assertEquals(json("""{"content":"https://y.example","link":{"url":"https://y.example"}}"""), (out[3] as JsonObject).o("text"))
    }

    @Test fun `the people, pages and files a form does not show stay`() {
        val page = json("""{"P":{"people":[{"id":"a"},{"id":"b"}]},"R":{"relation":[{"id":"r-1"},{"id":"r-2"}]},"F":{"files":[{"name":"x","type":"external","external":{"url":"https://x"}},{"name":"y","type":"file","file":{"url":"https://n","expiry_time":"t"}}]}}""")
        fun ids(props: JsonObject, name: String, type: String) = props.o(name).a(type).map { (it as JsonObject).s("id") }
        assertEquals(listOf("c", "b"), ids(KeepRest.keep(json("""{"P":{"people":[{"id":"c"}]}}"""), page), "P", "people"))
        assertEquals(listOf("b"), ids(KeepRest.keep(json("""{"P":{"people":[{"id":"b"}]}}"""), page), "P", "people"))
        assertEquals(listOf("r-2"), ids(KeepRest.keep(json("""{"R":{"relation":[]}}"""), page), "R", "relation"))
        val files = KeepRest.keep(json("""{"F":{"files":[{"name":"z","type":"external","external":{"url":"https://z"}}]}}"""), page).o("F").a("files")
        assertEquals("y", (files[1] as JsonObject).s("name"))
        // An undo has all of it.
        val back = KeepRest.keep(KeepRest.restored(listOf("P"), page), json("""{"P":{"people":[{"id":"c"},{"id":"b"}]}}"""))
        assertEquals(listOf("a", "b"), ids(back, "P", "people"))
    }

    @Test fun `a date keeps its end, and a page without the property is written as given`() {
        val next = json("""{"D":{"date":{"start":"2026-12-02"}}}""")
        val out = KeepRest.keep(next, json("""{"D":{"date":{"start":"2026-12-01","end":"2026-12-05"}}}""")).o("D").o("date")
        assertEquals("2026-12-02" to "2026-12-06", out.s("start") to out.s("end"))
        assertEquals(next, KeepRest.keep(next, JsonObject(emptyMap())))
        assertEquals(next, KeepRest.keep(next, null))
        assertEquals(json("""{"N":{"number":3}}"""), KeepRest.keep(json("""{"N":{"number":3}}"""), json("""{"N":{"number":1}}""")))
    }

    @Test fun `a long text goes to Notion in pieces it takes`() {
        val s = "x".repeat(1999) + "\uD83D\uDE00" + "y".repeat(2500)
        val out = NotionText.sent(jsonOf("T" to mapOf("rich_text" to listOf(plain(s))))).o("T").a("rich_text").map { it as JsonObject }
        assertTrue(out.all { it.o("text").s("content")!!.length <= NotionText.MAX && "plain_text" !in it && "href" !in it })
        assertEquals(s, out.joinToString("") { it.o("text").s("content")!! })
        assertTrue(out.none { it.o("text").s("content")!!.last().isHighSurrogate() })
    }
}
