package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NotionBlocksTest {
    private fun block(type: String, text: String, extra: String = ""): JsonObject =
        Json.parseToJsonElement("""{"type":"$type","$type":{"rich_text":[{"plain_text":"$text"}]$extra}}""").jsonObject

    private fun other(type: String): JsonObject = Json.parseToJsonElement("""{"type":"$type","$type":{}}""").jsonObject

    @Test fun `text blocks become plain lines of their kind`() {
        val b = NotionBlocks.body(
            listOf(
                block("heading_2", "Doel"),
                block("paragraph", "Offerte maken"),
                block("bulleted_list_item", "Prijzen"),
                block("numbered_list_item", "Eerst"),
                block("numbered_list_item", "Dan"),
                block("to_do", "Bellen", ""","checked":true"""),
            ),
        )
        assertEquals(
            listOf(
                NotionBlocks.Line(NotionBlocks.Kind.Heading, "Doel"),
                NotionBlocks.Line(NotionBlocks.Kind.Text, "Offerte maken"),
                NotionBlocks.Line(NotionBlocks.Kind.Item, "Prijzen"),
                NotionBlocks.Line(NotionBlocks.Kind.Number, "Eerst", n = 1),
                NotionBlocks.Line(NotionBlocks.Kind.Number, "Dan", n = 2),
                NotionBlocks.Line(NotionBlocks.Kind.Todo, "Bellen", checked = true),
            ),
            b.lines,
        )
        assertEquals(false, b.more)
    }

    @Test fun `empty paragraphs are skipped, an image or a next page means there is more`() {
        assertEquals(NotionBlocks.Body(emptyList(), true), NotionBlocks.body(listOf(block("paragraph", ""), other("image"))))
        assertEquals(true, NotionBlocks.body(listOf(block("paragraph", "a")), hasMore = true).more)
    }

    @Test fun `stops after the maximum and says there is more`() {
        val blocks = (0 until 5).map { block("paragraph", "r$it") }
        val b = NotionBlocks.body(blocks, max = 3)
        assertEquals(3, b.lines.size)
        assertEquals(true, b.more)
        assertEquals(false, NotionBlocks.body(blocks.take(3), max = 3).more)
    }

    @Test fun `dividers only between lines`() {
        val b = NotionBlocks.body(listOf(other("divider"), block("paragraph", "a"), other("divider")))
        assertEquals(listOf(NotionBlocks.Line(NotionBlocks.Kind.Text, "a")), b.lines)
    }
}
