package to.wim.planner.data.model

/**
 * Links that come from Notion, ClickUp or Google (a task's page, a meeting link) before the app
 * hands them to the phone: only web addresses are opened, never another kind of link.
 */
object Links {
    /** [url] when it is an http(s) address with a host, else null. */
    fun web(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        val match = Regex("^(https?)://([^/?#\\s]+)", RegexOption.IGNORE_CASE).find(trimmed) ?: return null
        return if (match.groupValues[2].isNotBlank() && trimmed.none { it.isWhitespace() }) trimmed else null
    }

    /** A piece of a longer text: plain text, or a web address ([url] is what opens). */
    data class Part(val text: String, val url: String? = null)

    private val inText = Regex("(?:https://|www\\.)[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private const val TRAILING = ".,;:!?'\")]}"

    /**
     * Splits a long text (an event's description, a task's notes) into plain parts and the web
     * addresses in it, so these can be opened. Only https:// and www. addresses count; punctuation
     * right after an address ends it, as a closing bracket does unless the address opened one.
     */
    fun split(text: String): List<Part> {
        val parts = mutableListOf<Part>()
        var at = 0
        for (m in inText.findAll(text)) {
            // Counted once: counting again for every bracket at the end froze the app on thousands of them.
            var open = m.value.count { it == '(' } - m.value.count { it == ')' }
            var end = m.value.length
            while (end > 0 && m.value[end - 1] in TRAILING) {
                if (m.value[end - 1] == ')') {
                    if (open >= 0) break
                    open++
                }
                end--
            }
            val link = m.value.substring(0, end)
            if (link.length <= "www.".length || link.equals("https://", ignoreCase = true)) continue
            if (m.range.first > at) parts += Part(text.substring(at, m.range.first))
            parts += Part(link, if (link.startsWith("www.", ignoreCase = true)) "https://$link" else link)
            at = m.range.first + link.length
        }
        if (at < text.length) parts += Part(text.substring(at))
        return parts
    }

    /** Whether [text] holds a web address [split] finds. */
    fun hasAny(text: String): Boolean = split(text).any { it.url != null }
}
