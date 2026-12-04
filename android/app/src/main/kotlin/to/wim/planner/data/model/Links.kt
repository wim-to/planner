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
}
