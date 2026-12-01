package to.wim.planner.data.model

/** What a time slot's description says: its project and its tasks in order (spec section 4). */
data class SlotInfo(val projectId: String?, val taskIds: List<String>)

object Slots {
    const val HEADER = "Tijdslot van de Planner"

    private val TASK_URL = Regex(
        """notion\.(?:so|site|com)/[^\s)<>"]*?([0-9a-fA-F]{32})|app\.clickup\.com/t/(?:\d+/)?([0-9a-zA-Z]+)|tasks\.google\.com/task/([0-9a-zA-Z_-]+)""",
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

    /** Notion page id from a URL or a dashed/undashed id, as 32 lowercase hex (a page made offline: its temporary id). */
    fun notionId(value: String): String? {
        // A page made offline keeps its temporary id until it is sent (Outbox).
        if (Outbox.isTempId(value)) return value
        val compact = value.replace("-", "")
        return Regex("([0-9a-fA-F]{32})(?![0-9a-fA-F])").findAll(compact).lastOrNull()?.groupValues?.get(1)?.lowercase()
    }

    /**
     * Project by its `Project:` line, else the event title as project name; task ids from Notion
     * URLs (32 hex), `app.clickup.com/t/<id>` URLs (as "cu:<id>") and `tasks.google.com/task/<id>` URLs (as "gtasks:<id>"), in order, without repeats.
     */
    fun parse(description: String, title: String, settings: PlannerSettings): SlotInfo {
        val text = plainText(description)
        val projectLine = Regex("(?im)^\\s*Project:\\s*(.+?)\\s*$").find(text)?.groupValues?.get(1)
        val project = settings.projectByName(projectLine) ?: settings.projectByName(title)
        val ids = TASK_URL.findAll(text).map { m ->
            val notion = m.groupValues[1]
            when {
                notion.isNotEmpty() -> notion.lowercase()
                m.groupValues[2].isNotEmpty() -> "cu:" + m.groupValues[2]
                else -> GoogleTasks.key(m.groupValues[3])
            }
        }.distinct().toList()
        return SlotInfo(project?.id, ids)
    }

    /**
     * The insertion index for [dropInto] that moves the row at [from] one place up or down (the
     * TalkBack actions "Omhoog" / "Omlaag"): down skips the row itself, which counts as drawn.
     */
    fun stepIndex(from: Int, up: Boolean): Int = if (up) from - 1 else from + 2

    /**
     * The insertion index for [dropInto] that puts the row at [from] at place [to] (a dragged row
     * let go): further down skips the row itself, which counts as drawn.
     */
    fun moveIndex(from: Int, to: Int): Int = if (to > from) to + 1 else to

    /**
     * A slot's list after [moved] is dropped at insertion [index], counted among the rows as drawn
     * (the moved row included when it already is in [current]; null = at the end). Already in the
     * list: it moves there (reorder) and its entry is replaced by [moved]. Otherwise it is inserted.
     * Same rule as `dropIntoList` on Windows and the web.
     */
    fun <T> dropInto(current: List<T>, moved: T, index: Int?, id: (T) -> Any): List<T> {
        val at = (index ?: current.size).coerceIn(0, current.size)
        val from = current.indexOfFirst { id(it) == id(moved) }
        val out = current.toMutableList()
        if (from < 0) {
            out.add(at, moved)
            return out
        }
        out.removeAt(from)
        out.add(if (at > from) at - 1 else at, moved)
        return out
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
