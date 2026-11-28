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

    /** What keeps a timer from stopping until the user supplies it. */
    enum class StopBlocker { DESCRIPTION, OPDRACHT }

    /**
     * What blocks a stop (web `stopBlocker`): a required description that is empty, else an
     * opdracht the project needs, has [hasOptions] to choose from and that is not set.
     */
    fun stopBlocker(cfg: TimeConfig?, description: String, opdrachtId: String?, hasOptions: Boolean): StopBlocker? = when {
        cfg == null -> null
        cfg.descriptionRequired && description.isBlank() -> StopBlocker.DESCRIPTION
        cfg.opdracht != null && opdrachtId.isNullOrEmpty() && hasOptions -> StopBlocker.OPDRACHT
        else -> null
    }

    /** A stop from outside the app (notification) can't ask for a description: it has to open the app. */
    fun stopNeedsApp(cfg: TimeConfig?, description: String): Boolean = stopBlocker(cfg, description, "-", false) == StopBlocker.DESCRIPTION

    /** How deleting an entry is confirmed (web `deleteConfirmKeys`): a running timer is discarded, a logged one deleted. */
    enum class DeleteConfirm { DISCARD_TIMER, DELETE_ENTRY }

    fun deleteConfirm(entry: TimeEntry): DeleteConfirm = if (entry.running) DeleteConfirm.DISCARD_TIMER else DeleteConfirm.DELETE_ENTRY

    /**
     * "Begonnen om" of a new timer: the latest moment at [minuteOfDay] not after [now]. Null (left
     * empty) means now; a time later than now is yesterday (the timer started before midnight).
     */
    fun startAt(minuteOfDay: Int?, now: Long, zone: ZoneId): Long {
        if (minuteOfDay == null) return now
        val today = Dates.at(Dates.dayOf(now, zone), minuteOfDay, zone)
        return if (today > now) Dates.at(Dates.dayOf(now, zone).minusDays(1), minuteOfDay, zone) else today
    }

    /**
     * "Stoppen om" of a running timer: the first moment at [minuteOfDay] after [start]. Null (left
     * empty) means now; a time before the start is the next day.
     */
    fun stopAt(start: Long, minuteOfDay: Int?, now: Long, zone: ZoneId): Long {
        if (minuteOfDay == null) return now
        val same = Dates.at(Dates.dayOf(start, zone), minuteOfDay, zone)
        return if (same <= start) Dates.at(Dates.dayOf(start, zone).plusDays(1), minuteOfDay, zone) else same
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

    /**
     * Properties for editing an entry, running or not (web `editProperties`): description, start
     * (and end when stopped) and the opdracht. A running entry keeps its open range and its
     * running status, so no status is written. [opdrachtId] null leaves the relation as it is; an
     * empty string clears it. Edited times are kept as typed, without rounding.
     */
    fun editProperties(cfg: TimeConfig, description: String, start: Long, end: Long?, opdrachtId: String?, zone: ZoneId): JsonObject {
        val props = LinkedHashMap<String, JsonElement>()
        props[cfg.title] = titleValue(description)
        val range = if (end != null) mapOf("start" to Dates.offsetIso(start, zone), "end" to Dates.offsetIso(end, zone)) else mapOf("start" to Dates.offsetIso(start, zone))
        props[cfg.date] = jsonOf("date" to range)
        if (cfg.opdracht != null && opdrachtId != null) props[cfg.opdracht] = relation(if (opdrachtId.isEmpty()) emptyList() else listOf(opdrachtId))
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

/**
 * The time database's fields in Settings (web `detectTimeConfig`, `timeFieldOptions` and
 * `withStatus`): guessed from the database's properties when it is chosen, and changeable at any
 * time with a drop-down per field.
 */
object TimeFields {
    /** A property of the time database: its name, its Notion type and (status/select) its options. */
    data class Prop(val name: String, val type: String, val options: List<String> = emptyList())

    /** What each field can be set to. */
    data class Options(
        val title: List<String>,
        val date: List<String>,
        val status: List<String>,
        val statusOptions: Map<String, List<String>>,
        val relation: List<String>,
    )

    private val RUNNING = Regex("lopend|loopt|running|bezig|actief|active|in progress|gestart|started", RegexOption.IGNORE_CASE)
    private val DONE = Regex("klaar|done|gestopt|afgerond|stopped|complete|voltooid|finished|beëindigd", RegexOption.IGNORE_CASE)
    private val DATE = Regex("^(datum|date|tijd|time|wanneer|when|periode|period)$", RegexOption.IGNORE_CASE)
    private val STATUS = Regex("status|staat|state", RegexOption.IGNORE_CASE)
    private val TASK = Regex("taak|taken|task", RegexOption.IGNORE_CASE)
    private val OPDRACHT = Regex("opdracht|assignment|job|klant|client", RegexOption.IGNORE_CASE)

    private fun isStatus(p: Prop) = p.type == "status" || p.type == "select"

    /**
     * Guesses the fields of database [db] from its properties; null when it has no date or no
     * status (or select) property. Rounding 15 minutes, description not required.
     */
    fun detect(db: String, dbTitle: String?, titleProp: String, props: List<Prop>): TimeConfig? {
        val dates = props.filter { it.type == "date" }
        val statuses = props.filter { it.type == "status" } + props.filter { it.type == "select" }
        val date = dates.firstOrNull { DATE.matches(it.name.trim()) } ?: dates.firstOrNull() ?: return null
        val status = statuses.firstOrNull { STATUS.containsMatchIn(it.name) } ?: statuses.firstOrNull() ?: return null
        val (running, done) = guessValues(status.options)
        val relations = props.filter { it.type == "relation" }
        val task = relations.firstOrNull { TASK.containsMatchIn(it.name) }
        val opdracht = relations.firstOrNull { it != task && OPDRACHT.containsMatchIn(it.name) }
        return TimeConfig(
            db = db,
            title = titleProp.ifEmpty { props.firstOrNull { it.type == "title" }?.name.orEmpty() },
            date = date.name,
            status = status.name,
            running = running,
            done = done,
            taskRelation = task?.name,
            opdracht = opdracht?.name,
            dbTitle = dbTitle,
        )
    }

    /** The running and done values guessed from a status property's options. */
    fun guessValues(options: List<String>): Pair<String, String> {
        val running = options.firstOrNull { RUNNING.containsMatchIn(it) } ?: options.firstOrNull().orEmpty()
        val done = options.firstOrNull { it != running && DONE.containsMatchIn(it) } ?: options.lastOrNull { it != running }.orEmpty()
        return running to done
    }

    /** What each field can be set to, from the database's properties (the drop-downs). */
    fun options(props: List<Prop>): Options {
        fun names(vararg types: String) = props.filter { it.type in types }.map { it.name }
        val statusOptions = props.filter(::isStatus).associate { it.name to it.options }
        return Options(names("title"), names("date"), statusOptions.keys.toList(), statusOptions, names("relation"))
    }

    /** The config after choosing another status property: its running and done values are guessed again. */
    fun withStatus(cfg: TimeConfig, props: List<Prop>, status: String): TimeConfig {
        val (running, done) = props.firstOrNull { it.name == status && isStatus(it) }?.let { guessValues(it.options) } ?: ("" to "")
        return cfg.copy(status = status, running = running, done = done)
    }

    /**
     * The choices of a drop-down: the saved [value] first when the database no longer has it, so
     * it stays visible, then the database's [list]; with [optional] an empty choice ("Geen") first.
     */
    fun choices(list: List<String>, value: String?, optional: Boolean = false): List<String> =
        (if (optional) listOf("") else emptyList()) + (listOfNotNull(value?.takeIf { it.isNotEmpty() }) + list).distinct()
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
