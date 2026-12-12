package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject

/**
 * A Notion task's page text (its blocks), shown read-only in the task form (docs/planner-spec.md,
 * "Task description"; Wim, 2026-12-12). The same as windows/src/lib/notionBlocks.js: only the first
 * lines (headings, paragraphs, lists, to-dos, quotes, callouts, code, dividers); anything else
 * counts towards "Verder lezen in Notion".
 */
object NotionBlocks {
    const val BODY_LINES = 12

    enum class Kind { Heading, Text, Item, Number, Todo, Quote, Code, Divider }

    data class Line(val kind: Kind, val text: String, val n: Int = 0, val checked: Boolean = false)

    data class Body(val lines: List<Line>, val more: Boolean)

    private val TEXT = setOf(
        "paragraph", "heading_1", "heading_2", "heading_3", "bulleted_list_item", "numbered_list_item",
        "to_do", "quote", "callout", "code", "toggle",
    )

    private fun plain(block: JsonObject?, type: String): String =
        block.o(type).a("rich_text").joinToString("") { (it as? JsonObject).s("plain_text").orEmpty() }

    fun body(blocks: List<JsonObject>, hasMore: Boolean = false, max: Int = BODY_LINES): Body {
        val lines = mutableListOf<Line>()
        var more = hasMore
        var n = 0
        for ((i, b) in blocks.withIndex()) {
            if (b.b("archived") == true || b.b("in_trash") == true) continue
            val type = b.s("type").orEmpty()
            if (type != "numbered_list_item") n = 0
            when {
                type == "divider" -> if (lines.isNotEmpty()) lines += Line(Kind.Divider, "")
                type in TEXT -> {
                    val text = plain(b, type)
                    if (text.isBlank() && type == "paragraph") continue
                    val kind = when {
                        type.startsWith("heading") -> Kind.Heading
                        type == "bulleted_list_item" || type == "toggle" -> Kind.Item
                        type == "numbered_list_item" -> Kind.Number
                        type == "to_do" -> Kind.Todo
                        type == "quote" || type == "callout" -> Kind.Quote
                        type == "code" -> Kind.Code
                        else -> Kind.Text
                    }
                    lines += Line(
                        kind,
                        text,
                        n = if (kind == Kind.Number) ++n else 0,
                        checked = kind == Kind.Todo && b.o("to_do").b("checked") == true,
                    )
                    if (b.b("has_children") == true) more = true
                }
                else -> more = true
            }
            if (lines.size >= max) {
                more = more || i < blocks.size - 1
                break
            }
        }
        while (lines.lastOrNull()?.kind == Kind.Divider) lines.removeAt(lines.size - 1)
        return Body(lines, more)
    }
}
