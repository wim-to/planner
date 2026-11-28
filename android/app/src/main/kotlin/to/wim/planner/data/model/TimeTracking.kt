package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneId

/**
 * Time tracking (spec section 5): the same pages as Time Tracker for Notion, so its apps and
 * Planner adopt each other's timers. A timer is a page in the project's time-entries database:
 * title = description, date {start} and status = running while it runs; on stop date
 * {start, end} and status = done.
 */
object TimeTracking {
    /**
     * Start and end written at Stop. With rounding on, the end is rounded up to whole steps of
     * [roundingMinutes] counted from the start, at least one step; the start stays as it is.
     * Seconds are dropped from both, as Time Tracker does.
     */
    fun stopTimes(start: Long, end: Long, roundingMinutes: Int): Pair<Long, Long> {
        val s = start - start % Dates.MINUTE
        val e = maxOf(end - end % Dates.MINUTE, s)
        if (roundingMinutes <= 0) return s to e
        val step = roundingMinutes * Dates.MINUTE
        val steps = maxOf(1L, (e - s + step - 1) / step)
        return s to s + steps * step
    }

    /** Running time of a timer as h:mm:ss for the timer bar. */
    fun clock(ms: Long): String {
        val total = maxOf(0L, ms / 1000)
        return "%d:%02d:%02d".format(total / 3600, total / 60 % 60, total % 60)
    }

    /** Duration in minutes for day totals and the task's Tijd section. */
    fun minutes(entries: List<TimeEntry>, now: Long): Long = entries.sumOf { ((it.end ?: now) - it.start).coerceAtLeast(0) } / Dates.MINUTE

    /** Total per day of what is logged, in minutes (an entry over midnight counts on each day). */
    fun dayTotal(entries: List<TimeEntry>, day: java.time.LocalDate, now: Long, zone: ZoneId): Long {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        return entries.sumOf { e ->
            val s = maxOf(e.start, from)
            val en = minOf(e.end ?: now, to)
            (en - s).coerceAtLeast(0)
        } / Dates.MINUTE
    }

    /** The timer Planner shows as running: the newest running entry (a timer any app started is adopted). */
    fun current(entries: List<TimeEntry>): TimeEntry? = entries.filter { it.running }.maxByOrNull { it.start }

    /** `opdracht` auto-fill: the only active option, else the one remembered for this task, else ask. */
    fun pickOpdracht(options: List<String>, remembered: String?): String? = when {
        options.size == 1 -> options[0]
        remembered != null && remembered in options -> remembered
        else -> null
    }

    private fun statusValue(type: String, name: String): JsonElement =
        JsonObject(mapOf(type to JsonObject(mapOf("name" to JsonPrimitive(name)))))

    private fun relation(ids: List<String>): JsonElement =
        JsonObject(mapOf("relation" to JsonArray(ids.map { JsonObject(mapOf("id" to JsonPrimitive(it))) })))

    fun titleValue(text: String): JsonElement =
        JsonObject(mapOf("title" to JsonArray(if (text.isEmpty()) emptyList() else listOf(jsonOf("text" to mapOf("content" to text))))))

    /** Properties of a new running timer. [statusType] is "status" or "select" (from the database schema). */
    fun startProperties(
        cfg: TimeConfig,
        statusType: String,
        description: String,
        start: Long,
        taskId: String?,
        opdrachtId: String?,
        zone: ZoneId,
    ): JsonObject {
        val props = LinkedHashMap<String, JsonElement>()
        props[cfg.title] = titleValue(description)
        props[cfg.date] = jsonOf("date" to mapOf("start" to Dates.offsetIso(start - start % Dates.MINUTE, zone)))
        props[cfg.status] = statusValue(statusType, cfg.running)
        if (cfg.taskRelation != null && taskId != null) props[cfg.taskRelation] = relation(listOf(taskId))
        if (cfg.opdracht != null && opdrachtId != null) props[cfg.opdracht] = relation(listOf(opdrachtId))
        return JsonObject(props)
    }

    /** Properties written at Stop (or when a logged entry is edited). */
    fun stopProperties(
        cfg: TimeConfig,
        statusType: String,
        start: Long,
        end: Long,
        description: String?,
        opdrachtId: String?,
        zone: ZoneId,
    ): JsonObject {
        val props = LinkedHashMap<String, JsonElement>()
        props[cfg.date] = jsonOf("date" to mapOf("start" to Dates.offsetIso(start, zone), "end" to Dates.offsetIso(end, zone)))
        props[cfg.status] = statusValue(statusType, cfg.done)
        if (description != null) props[cfg.title] = titleValue(description)
        if (cfg.opdracht != null && opdrachtId != null) props[cfg.opdracht] = relation(listOf(opdrachtId))
        return JsonObject(props)
    }

    /** Reads a page of the time-entries database (Notion API page object). */
    fun parseEntry(page: JsonObject, cfg: TimeConfig, projectId: String, zone: ZoneId): TimeEntry? {
        val id = page.s("id") ?: return null
        val props = page.o("properties") ?: return null
        val date = props.o(cfg.date)?.o("date") ?: return null
        val start = Dates.parse(date.s("start"), zone) ?: return null
        val end = Dates.parse(date.s("end"), zone)
        val statusProp = props.o(cfg.status)
        val status = statusProp?.o("status")?.s("name") ?: statusProp?.o("select")?.s("name")
        val running = status == cfg.running || (end == null && status != cfg.done && status == null)
        return TimeEntry(
            id = Slots.notionId(id) ?: id,
            projectId = projectId,
            description = NotionProps.plainText(props.o(cfg.title)),
            start = start,
            end = if (running) null else end,
            running = running,
            taskIds = cfg.taskRelation?.let { NotionProps.relationIds(props.o(it)) }.orEmpty(),
            opdrachtIds = cfg.opdracht?.let { NotionProps.relationIds(props.o(it)) }.orEmpty(),
            url = page.s("url"),
        )
    }
}

/** Readers for Notion property values (Notion API 2022-06-28). */
object NotionProps {
    fun plainText(prop: JsonObject?): String {
        if (prop == null) return ""
        val type = prop.s("type")
        val parts = when (type) {
            "title", "rich_text" -> prop.a(type)
            else -> prop.a("title").ifEmpty { prop.a("rich_text") }
        }
        return parts.joinToString("") { (it as? JsonObject).s("plain_text") ?: (it as? JsonObject).o("text").s("content").orEmpty() }
    }

    fun relationIds(prop: JsonObject?): List<String> =
        prop.a("relation").mapNotNull { (it as? JsonObject).s("id")?.let { id -> Slots.notionId(id) ?: id } }
}
