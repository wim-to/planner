package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class ClickUpDetailsTest {
    @Test fun `markdown becomes plain lines of every kind`() {
        val md = "# Plan\n\nSome **bold** [link](https://x.y) text\n- item\n- [x] done\n- [ ] open\n1. first\n2. second\n> quote\n---\n```\ncode line\n```"
        val b = ClickUpDetails.markdownBody(md)
        assertEquals(
            listOf("Heading", "Text", "Item", "Todo", "Todo", "Number", "Number", "Quote", "Divider", "Code"),
            b.lines.map { it.kind.name },
        )
        assertEquals("Some bold link text", b.lines[1].text)
        assertTrue(b.lines[3].checked)
        assertFalse(b.lines[4].checked)
        assertEquals(2, b.lines[6].n)
        assertFalse(b.more)
    }

    @Test fun `a long description stops at the limit and says there is more`() {
        val b = ClickUpDetails.markdownBody((0 until 20).joinToString("\n") { "line $it" }, 5)
        assertEquals(5, b.lines.size)
        assertTrue(b.more)
        assertFalse(ClickUpDetails.markdownBody("a\nb\n\n", 2).more)
    }

    @Test fun `a trailing divider is dropped`() {
        assertEquals(listOf(NotionBlocks.Line(NotionBlocks.Kind.Text, "text")), ClickUpDetails.markdownBody("---\ntext\n---").lines)
    }

    @Test fun `details count checklists and read subtasks, attachments, start and estimate`() {
        val start = java.time.LocalDate.of(2026, 12, 14).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val json = Json.parseToJsonElement(
            """{"markdown_description":"Hello",
              "checklists":[{"name":"Steps","items":[{"name":"a","resolved":true},{"name":"b","resolved":false},{"name":"c","resolved":true},{"name":"d","resolved":false}]},{"name":"Empty","items":[]}],
              "subtasks":[{"id":"s1","name":"Sub one","status":{"type":"closed"}},{"id":"s2","name":"Sub two","status":{"type":"open"},"url":"https://app.clickup.com/t/s2"}],
              "attachments":[{"title":"plan.pdf","url":"https://f/plan.pdf"},{"url":"https://f/x.png","deleted":true}],
              "start_date":"$start","time_estimate":5400000}""",
        ).jsonObject
        val d = ClickUpDetails.of(json, ZoneOffset.UTC)
        assertEquals("Hello", d.body!!.lines[0].text)
        assertEquals(1, d.checklists.size)
        assertEquals(2, d.checklists[0].done)
        assertEquals(4, d.checklists[0].total)
        assertEquals(listOf(true, false), d.subtasks.map { it.done })
        assertEquals("https://app.clickup.com/t/s1", d.subtasks[0].url)
        assertEquals(listOf(ClickUpDetails.Attachment("plan.pdf", "https://f/plan.pdf")), d.attachments)
        assertEquals("2026-12-14", d.start)
        assertEquals(90L, d.estimateMin)
    }

    @Test fun `a bare task has no details`() {
        val d = ClickUpDetails.of(Json.parseToJsonElement("""{"id":"x"}""").jsonObject, ZoneOffset.UTC)
        assertNull(d.body)
        assertTrue(d.checklists.isEmpty() && d.subtasks.isEmpty() && d.attachments.isEmpty())
        assertNull(d.start)
        assertNull(d.estimateMin)
    }

    @Test fun `a line that starts with a huge number is plain text (audit 2026-12-23, round 8)`() {
        val body = ClickUpDetails.of(Json.parseToJsonElement("""{"markdown_description":"20261223101500. Log\n1. Een"}""").jsonObject, ZoneOffset.UTC).body!!
        assertEquals(listOf("20261223101500. Log", "Een"), body.lines.map { it.text })
    }
}
