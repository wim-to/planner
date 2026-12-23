package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.ZoneId

/**
 * A ClickUp task's extra details, read-only in the task form (docs/planner-spec.md, "ClickUp
 * details"; Wim, 2026-12-12): its description, checklists, subtasks, attachments, start date and
 * time estimate, from `GET task/{id}` with `include_markdown_description` and `include_subtasks`.
 * The same as windows/src/lib/clickupDetails.js. The description uses [NotionBlocks.Body] so the
 * form shows it like a Notion page's text.
 */
object ClickUpDetails {
    data class CheckItem(val name: String, val done: Boolean)
    data class Checklist(val name: String, val done: Int, val total: Int, val items: List<CheckItem>)
    data class Subtask(val id: String, val name: String, val done: Boolean, val url: String)
    data class Attachment(val title: String, val url: String)

    data class Details(
        val body: NotionBlocks.Body?,
        val checklists: List<Checklist>,
        val subtasks: List<Subtask>,
        val attachments: List<Attachment>,
        /** A date (yyyy-MM-dd) or an ISO moment, like a deadline. */
        val start: String?,
        val estimateMin: Long?,
    )

    private val LINK = Regex("""\[([^\[\]]*)]\([^)]{0,2000}\)""")
    private val IMAGE = Regex("""!\[[^\[\]]*]\([^)]{0,2000}\)""")
    private val MARKS = Regex("""(\*\*|__|~~|`)""")
    private val EMPH = Regex("""(^|\W)[*_]([^*_]+)[*_](?=\W|$)""")

    private fun strip(s: String): String =
        s.replace(IMAGE, "").replace(LINK, "$1").replace(MARKS, "").replace(EMPH, "$1$2").trim()

    private val RULE = Regex("""^(-{3,}|\*{3,}|_{3,})$""")
    private val HEADING = Regex("""^#{1,6}\s+(.*)$""")
    private val TODO = Regex("""^[-*+]\s+\[( |x|X)]\s+(.*)$""")
    private val ITEM = Regex("""^[-*+]\s+(.*)$""")
    private val NUMBER = Regex("""^(\d+)[.)]\s+(.*)$""")
    private val QUOTE = Regex("""^>\s?(.*)$""")

    /** A markdown description as plain lines, at most [max], with whether more follows. */
    fun markdownBody(md: String?, max: Int = NotionBlocks.BODY_LINES): NotionBlocks.Body {
        val lines = mutableListOf<NotionBlocks.Line>()
        var more = false
        var inCode = false
        for (raw in md.orEmpty().replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if (raw.trimStart().startsWith("```")) {
                inCode = !inCode
                continue
            }
            if (lines.size >= max) {
                if (raw.isNotBlank()) {
                    more = true
                    break
                }
                continue
            }
            if (inCode) {
                if (raw.isNotBlank()) lines += NotionBlocks.Line(NotionBlocks.Kind.Code, raw.trimEnd())
                continue
            }
            val s = raw.trim()
            if (s.isEmpty()) continue
            when {
                RULE.matches(s) -> if (lines.isNotEmpty()) lines += NotionBlocks.Line(NotionBlocks.Kind.Divider, "")
                HEADING.matches(s) -> lines += NotionBlocks.Line(NotionBlocks.Kind.Heading, strip(HEADING.find(s)!!.groupValues[1]))
                TODO.matches(s) -> TODO.find(s)!!.groupValues.let {
                    lines += NotionBlocks.Line(NotionBlocks.Kind.Todo, strip(it[2]), checked = it[1] != " ")
                }
                ITEM.matches(s) -> lines += NotionBlocks.Line(NotionBlocks.Kind.Item, strip(ITEM.find(s)!!.groupValues[1]))
                NUMBER.matches(s) && NUMBER.find(s)!!.groupValues[1].toIntOrNull() != null -> NUMBER.find(s)!!.groupValues.let {
                    lines += NotionBlocks.Line(NotionBlocks.Kind.Number, strip(it[2]), n = it[1].toInt())
                }
                QUOTE.matches(s) -> lines += NotionBlocks.Line(NotionBlocks.Kind.Quote, strip(QUOTE.find(s)!!.groupValues[1]))
                else -> strip(s).takeIf { it.isNotEmpty() }?.let { lines += NotionBlocks.Line(NotionBlocks.Kind.Text, it) }
            }
        }
        while (lines.lastOrNull()?.kind == NotionBlocks.Kind.Divider) lines.removeAt(lines.lastIndex)
        return NotionBlocks.Body(lines, more)
    }

    /** A ClickUp date (ms): date only at 00:00 or 04:00 in the account's zone, else the moment. */
    fun dateOf(ms: Long?, zone: ZoneId): String? {
        if (ms == null) return null
        val at = Instant.ofEpochMilli(ms).atZone(zone)
        return if (at.minute == 0 && (at.hour == 0 || at.hour == 4)) at.toLocalDate().toString() else Dates.offsetIso(ms, zone)
    }

    private val DONE = setOf("done", "closed")

    fun of(t: JsonObject, zone: ZoneId): Details {
        val md = t.s("markdown_description")?.takeIf { it.isNotBlank() }
            ?: t.s("text_content")?.takeIf { it.isNotBlank() }
            ?: t.s("description")
        val checklists = t.a("checklists").mapNotNull { c ->
            val o = c as? JsonObject ?: return@mapNotNull null
            val items = o.a("items").mapNotNull { x ->
                val i = x as? JsonObject ?: return@mapNotNull null
                CheckItem(i.s("name")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null, i.b("resolved") == true)
            }
            if (items.isEmpty()) null else Checklist(o.s("name").orEmpty(), items.count { it.done }, items.size, items)
        }
        val subtasks = t.a("subtasks").mapNotNull { x ->
            val o = x as? JsonObject ?: return@mapNotNull null
            val id = o.s("id") ?: return@mapNotNull null
            Subtask(id, o.s("name").orEmpty(), o.o("status").s("type") in DONE, o.s("url") ?: "https://app.clickup.com/t/$id")
        }
        val attachments = t.a("attachments").mapNotNull { x ->
            val o = x as? JsonObject ?: return@mapNotNull null
            val url = o.s("url") ?: return@mapNotNull null
            if (o.b("deleted") == true) return@mapNotNull null
            Attachment(o.s("title")?.takeIf { it.isNotEmpty() } ?: url.substringAfterLast('/').ifEmpty { url }, url)
        }
        val estimate = t.l("time_estimate")?.takeIf { it > 0 }?.let { Math.round(it / 60000.0) }
        return Details(
            body = md?.takeIf { it.isNotBlank() }?.let { markdownBody(it) },
            checklists = checklists,
            subtasks = subtasks,
            attachments = attachments,
            start = dateOf(t.l("start_date"), zone),
            estimateMin = estimate,
        )
    }
}
