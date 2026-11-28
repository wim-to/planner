package to.wim.planner.data.model

/** What a time slot's description says: its project and its tasks in order (spec section 4). */
data class SlotInfo(val projectId: String?, val taskIds: List<String>)

object Slots {
    const val HEADER = "Tijdslot van de Planner"

    private val TASK_URL = Regex(
        """notion\.(?:so|site|com)/[^\s)<>"]*?([0-9a-fA-F]{32})|app\.clickup\.com/t/(?:\d+/)?([0-9a-zA-Z]+)""",
    )

    /** Google may store the description as HTML; read it as plain text. */
    fun plainText(description: String): String = description
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|li)>"), "\n")
        .replace(Regex("<a [^>]*href=\"([^\"]*)\"[^>]*>"), " $1 ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    /** Notion page id from a URL or a dashed/undashed id, as 32 lowercase hex. */
    fun notionId(value: String): String? {
        val compact = value.replace("-", "")
        return Regex("([0-9a-fA-F]{32})(?![0-9a-fA-F])").findAll(compact).lastOrNull()?.groupValues?.get(1)?.lowercase()
    }

    /**
     * Project by its `Project:` line, else the event title as project name; task ids from Notion
     * URLs (32 hex) and `app.clickup.com/t/<id>` URLs (as "cu:<id>"), in order, without repeats.
     */
    fun parse(description: String, title: String, settings: PlannerSettings): SlotInfo {
        val text = plainText(description)
        val projectLine = Regex("(?im)^\\s*Project:\\s*(.+?)\\s*$").find(text)?.groupValues?.get(1)
        val project = settings.projectByName(projectLine) ?: settings.projectByName(title)
        val ids = TASK_URL.findAll(text).map { m ->
            val notion = m.groupValues[1]
            if (notion.isNotEmpty()) notion.lowercase() else "cu:" + m.groupValues[2]
        }.distinct().toList()
        return SlotInfo(project?.id, ids)
    }

    /** The description Planner writes: readable in Google Calendar and the only place the order lives. */
    fun format(projectName: String?, tasks: List<Pair<String, String>>): String {
        val sb = StringBuilder(HEADER)
        if (!projectName.isNullOrBlank()) sb.append("\nProject: ").append(projectName)
        sb.append("\n")
        if (tasks.isNotEmpty()) {
            sb.append("\nTaken:\n")
            sb.append(tasks.mapIndexed { i, (title, url) -> "${i + 1}. $title\n$url" }.joinToString("\n"))
        }
        return sb.toString()
    }
}
