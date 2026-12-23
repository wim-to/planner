package to.wim.planner.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneId

/**
 * What a time slot's description says: its project, its tasks in order (spec section 4) and each
 * task's own length in minutes where its line has one ("1. Offerte (45 min)"; older slots have none).
 */
data class SlotInfo(
    val projectId: String?,
    val taskIds: List<String>,
    val minutes: Map<String, Int> = emptyMap(),
    /** Each task's title and link as written ("1. Offerte" and the URL under it): what a completed task shows. */
    val titles: Map<String, String> = emptyMap(),
    val urls: Map<String, String> = emptyMap(),
)

/** One task in a slot's list: its title, link and own length as its line has them; [open]: Planner has it and it isn't done. */
data class SlotLine(val id: String, val title: String, val url: String, val minutes: Int? = null, val open: Boolean = true)

object Slots {
    const val HEADER = "Tijdslot van de Planner"

    /**
     * A slot is a timed event without guests (never a status event) that Planner wrote as a slot for
     * a project that exists ([HEADER] and the project id on the event), in any calendar; or one in a
     * calendar that is some project's time slot calendar, which Planner wrote as a slot (its description has [HEADER]) or
     * that is named after a project using that calendar. Ordinary events in a shared calendar stay
     * events (Windows/web: planning.js isSlot).
     */
    fun isSlot(e: CalEvent?, settings: PlannerSettings): Boolean {
        if (e == null || e.allDay || e.withOthers || StatusEvents.isStatus(e)) return false
        // Saved in a calendar of its own choice (Wim, 2026-12-17): Planner's slot header and the
        // project id it wrote on the event make it a slot in any calendar. Windows: lib/planning.js isSlot.
        if (e.projectId != null && HEADER in e.description && settings.projects.any { it.id == e.projectId }) return true
        val users = settings.projects.filter { it.slotCal != null && it.slotCal == e.calendarId }
        if (users.isEmpty()) return false
        if (HEADER in e.description) return true
        val title = e.title.trim().lowercase()
        return title.isNotEmpty() && users.any { it.name.trim().lowercase() == title }
    }

    // Group 1: the rest of a Notion URL (its page id is read with [notionUrlId]); 2: a ClickUp
    // task id, also a custom one such as DEV-123; 3: a Google Tasks id.
    private val TASK_URL = Regex(
        """notion\.(?:so|site|com)/([^\s)<>"]+)|app\.clickup\.com/t/(?:\d+/)?([0-9a-zA-Z_-]+)|tasks\.google\.com/task/([0-9a-zA-Z_-]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val HEX32 = Regex("([0-9a-fA-F]{32})(?![0-9a-fA-F])")

    /** A slot's description as plain lines; edited in Google Calendar it is HTML. Windows/web: slotText. */
    fun plainText(description: String): String = description
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(LINE_TAG, "\n")
        .replace(LINK_TAG, "$1")
        .replace(TEXT_TAG, "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

    // Only markup Google writes, and never across a line: "<3" in one title and "Menu > Instellingen"
    // in a later one are text, not a tag with every task between them (audit 2026-12-23, round 3).
    internal val LINE_TAG = Regex("(?i)</?(?:p|div|li|ol|ul|h[1-6]|blockquote|pre|html-blob)\\b[^<>\n]*>")
    private val LINK_TAG = Regex("(?i)<a [^<>\n]*href=\"([^\"<>\n]*)\"[^<>\n]*>[^<\n]*(?:<(?!/?a\\b)[^<\n]*){0,20}</a>")
    internal val TEXT_TAG = Regex("(?i)</?(?:a|b|i|u|s|em|strong|strike|del|ins|span|font|code|sub|sup|small)(?:\\s[^<>\n]*)?>")

    /** Notion page id from a URL or a dashed/undashed id, as 32 lowercase hex (a page made offline: its temporary id). */
    fun notionId(value: String): String? {
        // A page made offline keeps its temporary id until it is sent (Outbox).
        if (Outbox.isTempId(value)) return value
        return HEX32.findAll(value.replace("-", "")).lastOrNull()?.groupValues?.get(1)?.lowercase()
    }

    /**
     * The page id in what follows the host of a Notion URL: dashes are taken out first (an id may
     * be written with them), then the 32 hex of the page's own part count, not those of a query
     * such as `?v=<view>`.
     */
    private fun notionUrlId(rest: String): String? {
        val path = rest.substringBefore('?').substringBefore('#')
        // A page made offline: its temporary id, until the page has its real one.
        path.substringAfterLast('/').takeIf { Outbox.isTempId(it) }?.let { return it }
        return (HEX32.findAll(path.replace("-", "")).lastOrNull() ?: HEX32.find(rest.replace("-", "")))?.groupValues?.get(1)?.lowercase()
    }

    /**
     * [parse] for slot [e], with its project as on Windows and the web (planning.js slotProject): the
     * project id Planner writes on the event itself ([CalEvent.projectId], `plannerProject`, since
     * 2026-12-15) first, so a renamed project keeps its slots; then as [parse] reads it.
     */
    fun parse(e: CalEvent, settings: PlannerSettings): SlotInfo {
        val info = parse(e.description, e.title, settings, e.calendarId)
        val byId = e.projectId?.let { id -> settings.projects.firstOrNull { it.id == id } } ?: return info
        return info.copy(projectId = byId.id)
    }

    /**
     * The hidden property that ties a slot to its project ([EventStyle.PROJECT]): written with every
     * slot Planner makes or changes (Windows/web: slotProjectProp).
     */
    fun projectProp(projectId: String): Map<String, JsonElement> =
        mapOf("extendedProperties" to JsonObject(mapOf("private" to JsonObject(mapOf(EventStyle.PROJECT to JsonPrimitive(projectId))))))

    /**
     * Project by its `Project:` line (a name no project has: none), else the event title as project
     * name, else the one project that keeps its slots in [calendarId]; task ids from Notion
     * URLs (notion.so, notion.site or notion.com; 32 hex, dashed or not), `app.clickup.com/t/<id>`
     * URLs (as "cu:<id>") and `tasks.google.com/task/<id>` URLs (as "gtasks:<API id>", [GoogleTasks.apiId]), in order,
     * without repeats.
     */
    fun parse(description: String, title: String, settings: PlannerSettings, calendarId: String? = null): SlotInfo {
        val text = plainText(description)
        val projectLine = Regex("(?im)^\\s*Project:\\s*(.+?)\\s*$").find(text)?.groupValues?.get(1)
        val project = when {
            !projectLine.isNullOrBlank() -> settings.projectByName(projectLine)
            else -> settings.projectByName(title)
                ?: settings.projects.filter { calendarId != null && it.slotCal == calendarId }.singleOrNull()
        }
        val ids = ArrayList<String>()
        val minutes = HashMap<String, Int>()
        val titles = HashMap<String, String>()
        val urls = HashMap<String, String>()
        var pending: Int? = null
        var pendingTitle: String? = null
        val lines = text.lines()
        for ((i, line) in lines.withIndex()) {
            LENGTH.find(line)?.let { pending = it.groupValues[1].toIntOrNull()?.takeIf { m -> m > 0 } }
                ?: run { if (NUMBERED.containsMatchIn(line)) pending = null }
            if (NUMBERED.containsMatchIn(line)) pendingTitle = line.replace(NUMBERED, "").replace(LENGTH_TAIL, "").trim()
            // A link in a task's title is part of the title: the task's own link has the next line.
            val after = lines.getOrNull(i + 1)
            if (NUMBERED.containsMatchIn(line) && after != null && !NUMBERED.containsMatchIn(after) && hasTaskLink(after)) continue
            TASK_URL.findAll(line).forEach { m ->
                val id = when {
                    m.groupValues[1].isNotEmpty() -> notionUrlId(m.groupValues[1]) ?: return@forEach
                    m.groupValues[2].isNotEmpty() -> "cu:" + m.groupValues[2]
                    else -> GoogleTasks.key(GoogleTasks.apiId(m.groupValues[3]))
                }
                if (id !in ids) {
                    ids.add(id)
                    pending?.let { minutes[id] = it }
                    pendingTitle?.let { titles[id] = it }
                    // The whole link as written (its scheme and "www." are not part of the match).
                    urls[id] = line.split(Regex("\\s+")).firstOrNull { m.value in it } ?: "https://${m.value}"
                }
                pending = null
                pendingTitle = null
            }
        }
        return SlotInfo(project?.id, ids, minutes, titles, urls)
    }

    /** Whether a line of a slot holds a task's link. */
    private fun hasTaskLink(line: String?): Boolean =
        line != null && TASK_URL.findAll(line).any { m -> m.groupValues[1].isEmpty() || notionUrlId(m.groupValues[1]) != null }

    private val NUMBERED = Regex("^\\s*(\\d+)\\.\\s+")
    private val LENGTH_TAIL = Regex("\\s*\\(\\d{1,4}\\s*min\\)\\s*$")
    private val LENGTH = Regex("^\\s*\\d+\\.\\s+.*?\\((\\d{1,4})\\s*min\\)\\s*$")

    /**
     * A slot after the task [id] leaves it: [start]..[end] in ms, [ids] its tasks in order and
     * [minutes] their own lengths. The slot keeps its length: only you change it (Wim, 2026-12-08).
     * One task left: [Leave.dissolve] is that task with its own length (unknown: the slot's), as the
     * slot turns back into that planned task. Same rule as slotAfterLeave on Windows and the web.
     */
    data class Leave(val ids: List<String>, val end: Long, val dissolve: Pair<String, Int>?)

    /**
     * Whether a task's own planning [plan] lies inside a slot's window [start]..[end] (Wim,
     * 2026-12-19: a task keeps its own time in its slot, e.g. 15:00 in a slot of 10:00-17:00): timed,
     * starting at or after the slot's start and ending by its end. A task that keeps only a start
     * ([noEnd]) counts by its start, which has to fall before the slot's end. Windows/web: inSlotWindow.
     */
    fun inWindow(plan: Plan?, noEnd: Boolean, start: Long, end: Long): Boolean {
        if (plan == null || plan.allDay) return false
        if (plan.start < start || plan.start >= end) return false
        return noEnd || plan.end <= end
    }

    fun inWindow(task: Task, start: Long, end: Long, zone: ZoneId): Boolean = inWindow(Planning.planOf(task, zone), Planning.noEnd(task), start, end)

    /**
     * The time [task] has of its own in a slot [start]..[end], to show on its row (its end ignored
     * when it has none), or null when it simply has the slot's times. Windows/web: slotOwnTime.
     */
    fun ownTime(task: Task, start: Long, end: Long, zone: ZoneId): Plan? {
        val p = Planning.planOf(task, zone) ?: return null
        if (p.allDay) return null
        val noEnd = Planning.noEnd(task)
        val same = p.start == start && (noEnd || p.end == end)
        return if (same) null else p.copy(noEnd = noEnd)
    }

    /**
     * The planning a task gets as it joins a slot [start]..[end] (Wim, 2026-12-19): its own when
     * that lies inside the slot's window (a task at 15:00 dropped on a slot of 10:00-17:00 stays at
     * 15:00), else the slot's times. Windows/web: slotJoinPlan.
     */
    fun joinPlan(task: Task, start: Long, end: Long, zone: ZoneId): Plan {
        val p = Planning.planOf(task, zone)
        return if (p != null && inWindow(p, Planning.noEnd(task), start, end)) p.copy(noEnd = Planning.noEnd(task)) else Plan(start, end, false)
    }

    /**
     * Where a slot's task goes when its slot moves or changes length from [fromStart]..[fromEnd] to
     * [toStart]..[toEnd]: it moves along by as much as the start moved and stays inside the new
     * window, pushed in at the edge; a task as long as the slot or longer (or one that had the slot's
     * times) gets the slot's times. A task without an end keeps having none. Null for a task without
     * a timed planning. Windows/web: followSlot.
     */
    fun follow(task: Task, fromStart: Long, fromEnd: Long, toStart: Long, toEnd: Long, zone: ZoneId): Plan? {
        val p = Planning.planOf(task, zone) ?: return null
        if (p.allDay) return null
        val noEnd = Planning.noEnd(task)
        val len = if (noEnd) 0L else p.end - p.start
        val whole = p.start == fromStart && (noEnd || p.end == fromEnd)
        if (whole || len >= toEnd - toStart) return Plan(toStart, toEnd, false, noEnd = noEnd)
        // A task without an end keeps at least a quarter of an hour of its slot after its start.
        val last = if (noEnd) maxOf(toStart, toEnd - 15 * Dates.MINUTE) else toEnd - len
        val s0 = (p.start + (toStart - fromStart)).coerceAtLeast(toStart).coerceAtMost(last)
        return Plan(s0, if (noEnd) s0 + Dates.HOUR else s0 + len, false, noEnd = noEnd)
    }

    /** What a change of its slot did to a task's planning, for the undo. */
    data class Went(val was: Plan, val now: Plan)

    private fun samePlan(a: Plan, b: Plan) = !a.allDay && !b.allDay && a.noEnd == b.noEnd && a.start == b.start && (a.noEnd || a.end == b.end)

    /**
     * [follow], or for "Ongedaan maken" the time the task had: [went] is what the change that is taken
     * back did to it. A shorter slot squeezes its tasks together, which moving back alone can't undo.
     * A task planned otherwise since follows as always. Windows/web: followBack.
     */
    fun followBack(task: Task, fromStart: Long, fromEnd: Long, toStart: Long, toEnd: Long, zone: ZoneId, went: Went?): Plan? {
        val p = Planning.planOf(task, zone)?.copy(noEnd = Planning.noEnd(task))
        return if (went != null && p != null && (samePlan(p, went.now) || samePlan(p, went.was))) went.was else follow(task, fromStart, fromEnd, toStart, toEnd, zone)
    }

    /** A slot after the task [id] left it: with one open task left it turns back into that one; one that is completed ([done]) keeps its slot. */
    fun afterLeave(start: Long, end: Long, ids: List<String>, minutes: Map<String, Int>, id: String, done: Set<String> = emptySet()): Leave {
        if (id !in ids) return Leave(ids, end, null)
        val rest = ids - id
        val total = ((end - start) / Dates.MINUTE).toInt()
        val dissolve = if (rest.size == 1 && rest[0] !in done) rest[0] to (minutes[rest[0]] ?: total) else null
        return Leave(rest, end, dissolve)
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

    /**
     * A slot's tasks as they have to become, on the slot as Google has it [now]: [wanted] was made
     * from a copy that held the tasks [known]. What another device added since joins at the end, what
     * it took out stays out. Windows/web: rebaseSlotItems.
     */
    fun rebase(known: Collection<String>, wanted: List<SlotLine>, now: List<SlotLine>): List<SlotLine> {
        val has = now.map { it.id }.toSet()
        val want = wanted.map { it.id }.toSet()
        return wanted.filter { it.id in has || it.id !in known } + now.filter { it.id !in known && it.id !in want }
    }

    /** [format] for [lines], the open ones first. */
    fun formatLines(projectName: String?, lines: List<SlotLine>): String {
        val all = lines.filter { it.open } + lines.filterNot { it.open }
        return format(projectName, all.map { it.title to it.url }, all.map { it.minutes })
    }

    /**
     * Planner's own lines of a slot ([block], from [format]) in the [description] the event has now:
     * what somebody else wrote there stays, above or under them. Windows/web: withSlotNotes.
     */
    fun withNotes(description: String, block: String): String {
        val lines = plainText(description).lines()
        val header = lines.indexOfFirst { HEADER in it }
        // A task of Planner's is a numbered line with its link on the next one (Google can put a blank line
        // between them); any other numbered line is somebody's own (audit 2026-12-23, round 8).
        val next = arrayOfNulls<String>(lines.size)
        var last: String? = null
        for (i in lines.indices.reversed()) {
            next[i] = last
            if (lines[i].isNotBlank()) last = lines[i]
        }
        fun own(i: Int): Boolean {
            val x = lines[i]
            val under = header != -1 && i > header
            return i == header || hasTaskLink(x) || (NUMBERED.containsMatchIn(x) && hasTaskLink(next[i])) ||
                (under && (x.trimStart().startsWith("Project:", ignoreCase = true) || x.trim() == "Taken:"))
        }
        fun part(from: Int, to: Int) = (from until to).filterNot(::own).joinToString("\n") { lines[it] }.replace(Regex("\n{3,}"), "\n\n").trim()
        val before = part(0, if (header == -1) lines.size else header)
        val after = if (header == -1) "" else part(header, lines.size)
        return listOf(before, block, after).filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    /**
     * The description Planner writes: readable in Google Calendar and the only place the order
     * lives. [minutes]: each task's own length, by position (null or missing: none written).
     */
    fun format(projectName: String?, tasks: List<Pair<String, String>>, minutes: List<Int?> = emptyList()): String {
        val sb = StringBuilder(HEADER)
        if (!projectName.isNullOrBlank()) sb.append("\nProject: ").append(projectName)
        sb.append("\n")
        if (tasks.isNotEmpty()) {
            sb.append("\nTaken:\n")
            sb.append(
                tasks.mapIndexed { i, (title, url) ->
                    val len = minutes.getOrNull(i)?.let { " ($it min)" } ?: ""
                    // One line: a title with a line break would leave its second line behind as a note of somebody's own.
                    "${i + 1}. ${title.replace(Regex("\\s+"), " ")}$len\n$url"
                }.joinToString("\n"),
            )
        }
        return sb.toString()
    }
}
