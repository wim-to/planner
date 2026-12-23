package to.wim.planner.data.model

/** An event's description as text to read and edit. Windows/web: lib/readableText.js. */
object ReadableText {
    private val LINK = Regex("(?i)<a\\s[^<>]*href=(?:\"([^\"<>]*)\"|'([^'<>]*)')[^<>]*>([^<]*(?:<(?!/?a\\b)[^<]*){0,20})</a>")
    private val ITEM = Regex("(?i)<li\\b[^<>\n]*>")
    private val ITEM_END = Regex("(?i)</li>")
    private val BREAK = Regex("(?i)<br\\s*/?>")
    private val WHITE = Regex("\\s+")
    private val SPACES = Regex("[ \\t]+\n")
    private val EMPTY_LINES = Regex("\n{3,}")
    private val SCHEME = Regex("(?i)^(https?://|mailto:)")

    private fun entities(s: String) = s
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")

    private fun bare(url: String) = url.trim().replace(SCHEME, "").removeSuffix("/")

    /**
     * Google Calendar keeps what is typed there as HTML. A link becomes "text (address)", or the
     * address when the text says the same. Text without markup stays as it is. Only shown: an event
     * keeps its own description until someone changes this text.
     */
    fun of(description: String): String {
        if (listOf(BREAK, Slots.LINE_TAG, Slots.TEXT_TAG).none { it.containsMatchIn(description) }) return entities(description)
        val text = description
            .replace(LINK) { m ->
                val (double, single, inner) = m.destructured
                val url = double.ifEmpty { single }
                val words = inner.replace(Slots.TEXT_TAG, "").replace(WHITE, " ").trim()
                if (words.isEmpty() || bare(entities(words)) == bare(entities(url))) url else "$words ($url)"
            }
            .replace(BREAK, "\n")
            .replace(ITEM, "\n• ")
            .replace(ITEM_END, "")
            .replace(Slots.LINE_TAG, "\n")
            .replace(Slots.TEXT_TAG, "")
            .replace(SPACES, "\n")
            .replace(EMPTY_LINES, "\n\n")
        return entities(text).trim()
    }

    /**
     * [text] changed in the form, as the event keeps it. A description that had markup ([before])
     * stays markup: "<name@x.com>" written as it is would be taken for a tag and disappear.
     */
    fun stored(text: String, before: String): String =
        if (of(before) == before) text else text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
}
