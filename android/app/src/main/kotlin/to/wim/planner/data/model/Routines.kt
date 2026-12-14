package to.wim.planner.data.model

import to.wim.planner.watch.IconSearch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * One routine (docs/planner-spec.md, "Routines"): something to do again and again. [repeat] is
 * "daily", "days" ([days], ISO 1 = Monday), "every" ([every] days from [from]) or "count" ([count]
 * times per [period]: "day", "week" or "month", without fixed [times]).
 */
data class Routine(
    val id: String? = null,
    val url: String = "",
    val name: String = "",
    val icon: String = "",
    val times: List<String> = emptyList(),
    val repeat: String = "daily",
    val days: List<Int> = emptyList(),
    val every: Int = 2,
    val from: String? = null,
    val count: Int = 1,
    val period: String = "day",
    val always: Boolean = false,
    val remind: Boolean = true,
    val keep: Boolean = false,
    val paused: Boolean = false,
    /** What ticks it off from Health Connect; null when nothing does. */
    val hc: HcLink? = null,
) {
    val isCount: Boolean get() = repeat == "count"

    /** The id the log's relation uses (without dashes). */
    val key: String get() = id.orEmpty().replace("-", "")
}

/**
 * One log page: [state] "done", "planned" or "skipped"; [time] "HH:MM" or null; [routine] without
 * dashes. A tick from Health Connect has the ids of what counted ([hc]) and is named after it ([label]).
 */
data class RoutineLog(
    val id: String,
    val routine: String,
    val day: String,
    val time: String? = null,
    val state: String = "done",
    val count: Int = 1,
    val hc: List<String> = emptyList(),
    val label: String = "",
)

/** A moment of a day with its state: done, skipped, planned, missed or open. */
data class MomentState(val time: String?, val state: String, val log: RoutineLog? = null)

/**
 * A routine moment in the calendar ([Routines.calendarMoments]): [id] stays the same while it is
 * shown, [day] "YYYY-MM-DD", [time] "HH:MM" or null (the whole day), [state] as [MomentState].
 */
data class CalMoment(val id: String, val day: String, val routine: Routine, val time: String?, val state: String, val log: RoutineLog?)

/** A count routine's progress in a period from [from] up to (not including) [to]. */
data class CountProgress(val done: Int, val target: Int, val from: String, val to: String)

/** A fixed-moment routine of today with its moments. */
data class TodayRoutine(val routine: Routine, val states: List<MomentState>)

/** A count routine with its progress in the period of today. */
data class CountRoutine(val routine: Routine, val progress: CountProgress)

/**
 * A row of the Routines widget: a routine of today with its moments, or a counted one with its
 * [count]; [finished] when nothing is left to do for it now.
 */
data class WidgetRoutine(val routine: Routine, val states: List<MomentState> = emptyList(), val count: CountProgress? = null, val finished: Boolean = false)

/** What the Routines tab shows. */
data class RoutineOverview(
    val today: List<TodayRoutine> = emptyList(),
    val day: List<CountRoutine> = emptyList(),
    val week: List<CountRoutine> = emptyList(),
    val month: List<CountRoutine> = emptyList(),
    val paused: List<Routine> = emptyList(),
) {
    val isEmpty: Boolean get() = today.isEmpty() && day.isEmpty() && week.isEmpty() && month.isEmpty() && paused.isEmpty()
}

/** One square of the 4-week grid: its day and how it went (none, future, done, partial, skipped, missed, open). */
data class GridDay(val day: String, val state: String)

/** The routines and log databases of Settings › Routines (synced settings key `routines`, spec section 3). */
data class RoutinesConf(
    val acct: String = "0",
    val db: String? = null,
    val log: String? = null,
    val dbTitle: String = "",
    val logTitle: String = "",
) {
    val ready: Boolean get() = !db.isNullOrBlank() && !log.isNullOrBlank()
}

/**
 * The rules of routines, the same as the web app's lib/routines.js (every case there has a twin
 * test in RoutinesTest). Stored in the person's own Notion, in two databases: the routines and their
 * log (one page per moment done, planned or skipped; a count routine keeps one log page per day with
 * its count). Missed moments are never stored: they follow from the rules.
 */
object Routines {
    /** The property names of the routines database (fixed, whatever the app's language). */
    object Props {
        const val NAME = "Naam"
        const val ICON = "Icoon"
        const val TIMES = "Tijden"
        const val REPEAT = "Herhalen"
        const val DAYS = "Dagen"
        const val EVERY = "Om de"
        const val FROM = "Vanaf"
        const val COUNT = "Aantal"
        const val PERIOD = "Periode"
        const val ALWAYS = "Altijd inplannen"
        const val REMIND = "Herinneren"
        const val KEEP = "Blijven herinneren"
        const val PAUSED = "Gepauzeerd"

        /** Optional: the Health Connect link ([HealthLinks]). Added to the database when a routine first gets one. */
        const val HC = "Health Connect"
    }

    /** The property names of the log database. */
    object LogProps {
        const val NAME = "Naam"
        const val ROUTINE = "Routine"
        const val MOMENT = "Moment"
        const val STATUS = "Status"
        const val COUNT = "Aantal"
        const val HC = "Health Connect"
    }

    /** The properties a database may lack: added when first needed, never asked for when picking one. */
    private val OPTIONAL = setOf(Props.HC)

    val REPEATS = listOf("daily", "days", "every", "count")
    val PERIODS = listOf("day", "week", "month")
    val REPEAT_NAMES = mapOf("daily" to "Elke dag", "days" to "Bepaalde dagen", "every" to "Om de X dagen", "count" to "X keer per periode")
    val PERIOD_NAMES = mapOf("day" to "Dag", "week" to "Week", "month" to "Maand")
    val STATE_NAMES = mapOf("done" to "Gedaan", "planned" to "Ingepland", "skipped" to "Overgeslagen")
    val DAY_NAMES = listOf("Ma", "Di", "Wo", "Do", "Vr", "Za", "Zo")

    /** A moment counts as missed this long after its time (when no later moment came first). */
    const val MISSED_AFTER_MIN = 60

    /** How far back the log is read. */
    const val LOG_DAYS = 120L

    private val TIME = Regex("(\\d{1,2})[:.h](\\d{2})")
    private val YMD = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    private fun keyOf(names: Map<String, String>, name: String?, fallback: String) = names.entries.firstOrNull { it.value == name }?.key ?: fallback

    /** "8:00, 20:00 07:30" → ["07:30", "08:00", "20:00"]: valid times only, sorted, no doubles. */
    fun parseTimes(text: String?): List<String> = TIME.findAll(text.orEmpty()).mapNotNull { m ->
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h < 24 && min < 60) "%02d:%02d".format(h, min) else null
    }.toSortedSet().toList()

    /** [r] with every field valid (what the form and the rules work with). */
    fun normalize(r: Routine): Routine {
        val repeat = r.repeat.takeIf { it in REPEATS } ?: "daily"
        val days = r.days.filter { it in 1..7 }.distinct().sorted()
        return r.copy(
            name = r.name.trim(),
            icon = r.icon.takeIf(IconSearch::isIcon).orEmpty(),
            times = parseTimes(r.times.joinToString(" ")),
            repeat = repeat,
            days = if (repeat == "days" && days.isEmpty()) (1..7).toList() else days,
            every = r.every.coerceIn(2, 365),
            from = r.from?.takeIf { YMD.matches(it) },
            count = r.count.coerceIn(1, 99),
            period = r.period.takeIf { it in PERIODS } ?: "day",
            always = r.always && repeat != "count",
            hc = HealthLinks.normalize(r.hc),
        )
    }

    private fun plain(rich: List<JsonElement>) = rich.joinToString("") { (it as? JsonObject).s("plain_text") ?: (it as? JsonObject).o("text").s("content").orEmpty() }

    /** A routine from its Notion page. */
    fun fromPage(page: JsonObject): Routine {
        val p = page.o("properties")
        fun text(name: String) = plain(p.o(name).a("rich_text"))
        val days = p.o(Props.DAYS).a("multi_select").mapNotNull { DAY_NAMES.indexOf((it as? JsonObject).s("name")).takeIf { i -> i >= 0 }?.plus(1) }
        return normalize(
            Routine(
                id = page.s("id"),
                url = page.s("url").orEmpty(),
                name = plain(p.o(Props.NAME).a("title")),
                icon = text(Props.ICON),
                times = parseTimes(text(Props.TIMES)),
                repeat = keyOf(REPEAT_NAMES, p.o(Props.REPEAT).o("select").s("name"), "daily"),
                days = days,
                every = p.o(Props.EVERY).i("number") ?: 2,
                from = p.o(Props.FROM).o("date").s("start")?.take(10),
                count = p.o(Props.COUNT).i("number") ?: 1,
                period = keyOf(PERIOD_NAMES, p.o(Props.PERIOD).o("select").s("name"), "day"),
                always = p.o(Props.ALWAYS).b("checkbox") ?: false,
                remind = if (p.o(Props.REMIND) != null) p.o(Props.REMIND).b("checkbox") ?: false else true,
                keep = p.o(Props.KEEP).b("checkbox") ?: false,
                paused = p.o(Props.PAUSED).b("checkbox") ?: false,
                hc = HealthLinks.parse(text(Props.HC)),
            ),
        )
    }

    /** Whether a Notion page's database has the column "Health Connect" (every page lists all columns). */
    fun hasHcColumn(page: JsonObject): Boolean = page.o("properties")?.containsKey(Props.HC) == true

    private fun rt(s: String): JsonObject = jsonOf("rich_text" to if (s.isEmpty()) emptyList<Any>() else listOf(mapOf("type" to "text", "text" to mapOf("content" to s))))

    private fun title(s: String): JsonObject = jsonOf("title" to listOf(mapOf("type" to "text", "text" to mapOf("content" to s))))

    private fun select(name: String?): JsonObject = jsonOf("select" to name?.let { mapOf("name" to it) })

    /**
     * A routine's Notion properties (for a new page or an update). [hcColumn]: the database has the
     * column "Health Connect" (without it the link is left out, so a database without one still works).
     */
    fun props(routine: Routine, hcColumn: Boolean = false): JsonObject {
        val r = normalize(routine)
        return JsonObject(
            (if (hcColumn) mapOf(Props.HC to rt(HealthLinks.format(r.hc))) else emptyMap()) + mapOf(
                Props.NAME to title(r.name),
                Props.ICON to rt(r.icon),
                Props.TIMES to rt(if (r.isCount) r.times.take(1).joinToString("") else r.times.joinToString(", ")),
                Props.REPEAT to select(REPEAT_NAMES[r.repeat]),
                Props.DAYS to jsonOf("multi_select" to (if (r.repeat == "days") r.days.map { mapOf("name" to DAY_NAMES[it - 1]) } else emptyList())),
                Props.EVERY to jsonOf("number" to if (r.repeat == "every") r.every else null),
                Props.FROM to jsonOf("date" to if (r.repeat == "every" && r.from != null) mapOf("start" to r.from) else null),
                Props.COUNT to jsonOf("number" to if (r.isCount) r.count else null),
                Props.PERIOD to select(if (r.isCount) PERIOD_NAMES[r.period] else null),
                Props.ALWAYS to jsonOf("checkbox" to r.always),
                Props.REMIND to jsonOf("checkbox" to r.remind),
                Props.KEEP to jsonOf("checkbox" to r.keep),
                Props.PAUSED to jsonOf("checkbox" to r.paused),
            ),
        )
    }

    private fun options(names: Collection<String>) = jsonOf("options" to names.map { mapOf("name" to it) })

    /** The properties of a new routines database ("Databases aanmaken in Notion"). */
    fun routinesDbProps(): JsonObject = JsonObject(
        linkedMapOf(
            Props.NAME to jsonOf("title" to emptyMap<String, Any>()),
            Props.ICON to jsonOf("rich_text" to emptyMap<String, Any>()),
            Props.TIMES to jsonOf("rich_text" to emptyMap<String, Any>()),
            Props.REPEAT to jsonOf("select" to options(REPEAT_NAMES.values)),
            Props.DAYS to jsonOf("multi_select" to options(DAY_NAMES)),
            Props.EVERY to jsonOf("number" to emptyMap<String, Any>()),
            Props.FROM to jsonOf("date" to emptyMap<String, Any>()),
            Props.COUNT to jsonOf("number" to emptyMap<String, Any>()),
            Props.PERIOD to jsonOf("select" to options(PERIOD_NAMES.values)),
            Props.ALWAYS to jsonOf("checkbox" to emptyMap<String, Any>()),
            Props.REMIND to jsonOf("checkbox" to emptyMap<String, Any>()),
            Props.KEEP to jsonOf("checkbox" to emptyMap<String, Any>()),
            Props.PAUSED to jsonOf("checkbox" to emptyMap<String, Any>()),
            Props.HC to jsonOf("rich_text" to emptyMap<String, Any>()),
        ),
    )

    /** The properties of a new log database, related to the routines database. */
    fun logDbProps(routinesDbId: String): JsonObject = JsonObject(
        linkedMapOf(
            LogProps.NAME to jsonOf("title" to emptyMap<String, Any>()),
            LogProps.ROUTINE to jsonOf("relation" to mapOf("database_id" to routinesDbId, "single_property" to emptyMap<String, Any>())),
            LogProps.MOMENT to jsonOf("date" to emptyMap<String, Any>()),
            LogProps.STATUS to jsonOf("select" to options(STATE_NAMES.values)),
            LogProps.COUNT to jsonOf("number" to emptyMap<String, Any>()),
            LogProps.HC to jsonOf("rich_text" to emptyMap<String, Any>()),
        ),
    )

    /** What a picked database lacks to work as the routines ([log] false) or log database: missing property names. */
    fun missingProps(log: Boolean, props: List<Pair<String, String>>): List<String> {
        val want = if (log) logDbProps("x") else routinesDbProps()
        val have = props.toMap()
        return want.entries.filter { it.key !in OPTIONAL }.filter { (name, conf) ->
            val type = (conf as JsonObject).keys.first()
            if (type == "title") props.none { it.second == "title" } else have[name] != type
        }.map { it.key }
    }

    /** A log entry from its Notion page; null when it names no routine or day. */
    fun logFromPage(page: JsonObject): RoutineLog? {
        val p = page.o("properties")
        val routine = (p.o(LogProps.ROUTINE).a("relation").firstOrNull() as? JsonObject).s("id") ?: return null
        val start = p.o(LogProps.MOMENT).o("date").s("start").orEmpty()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(start)) return null
        val time = Regex("T(\\d{2}:\\d{2})").find(start)?.groupValues?.get(1)
        return RoutineLog(
            id = page.s("id") ?: return null,
            routine = routine.replace("-", ""),
            day = start.take(10),
            time = time,
            state = keyOf(STATE_NAMES, p.o(LogProps.STATUS).o("select").s("name"), "done"),
            count = (p.o(LogProps.COUNT).i("number") ?: 1).coerceIn(0, 999),
        ).let { log ->
            // A tick from Health Connect: its ids and what counted (the page's name).
            val hc = HealthLinks.parseIds(plain(p.o(LogProps.HC).a("rich_text")))
            if (hc.isEmpty()) log else log.copy(hc = hc, label = plain(p.o(LogProps.NAME).a("title")))
        }
    }

    /** A log page's properties; [offset] is the moment's zone offset ("+01:00"), so Notion shows the person's own time. */
    fun logProps(routine: Routine, entry: RoutineLog, offset: String = "+00:00"): JsonObject {
        val start = if (entry.time != null) "${entry.day}T${entry.time}:00$offset" else entry.day
        return JsonObject(
            // A tick from Health Connect is named after what counted ("Hardlopen, 32 min").
            (if (entry.hc.isNotEmpty()) mapOf(LogProps.HC to rt(HealthLinks.formatIds(entry.hc))) else emptyMap()) + mapOf(
                LogProps.NAME to title(entry.label.takeIf { entry.hc.isNotEmpty() && it.isNotEmpty() } ?: routine.name),
                LogProps.ROUTINE to jsonOf("relation" to listOf(mapOf("id" to routine.id))),
                LogProps.MOMENT to jsonOf("date" to mapOf("start" to start)),
                LogProps.STATUS to select(STATE_NAMES[entry.state] ?: STATE_NAMES["done"]),
                LogProps.COUNT to jsonOf("number" to entry.count),
            ),
        )
    }

    /** The log query's filter from [fromDay] on. */
    fun logFilter(fromDay: String): JsonElement = jsonOf("property" to LogProps.MOMENT, "date" to mapOf("on_or_after" to fromDay))

    /** The log query's order: newest first. */
    val logSorts: JsonElement = JsonArray(listOf(jsonOf("property" to LogProps.MOMENT, "direction" to "descending")))

    /** The filter for every log page of one routine (to delete its history). */
    fun routineLogFilter(routineId: String): JsonElement = jsonOf("property" to LogProps.ROUTINE, "relation" to mapOf("contains" to routineId))

    private fun sameId(a: String?, b: String?) = a.orEmpty().replace("-", "") == b.orEmpty().replace("-", "")

    /** Whether a fixed-moment routine is due on [day]. Count routines and paused ones never are. */
    fun isDue(r: Routine, day: LocalDate): Boolean {
        if (r.paused || r.isCount) return false
        return when (r.repeat) {
            "days" -> day.dayOfWeek.value in r.days
            "every" -> {
                val from = r.from?.let(LocalDate::parse) ?: day
                val diff = ChronoUnit.DAYS.between(from, day)
                diff >= 0 && diff % r.every == 0L
            }
            else -> true
        }
    }

    /** The moments of [day]: its times, or one moment without a time; none when not due. */
    fun momentsOn(r: Routine, day: LocalDate): List<String?> = if (isDue(r, day)) r.times.ifEmpty { listOf(null) } else emptyList()

    /** The first and the day after the last day of the [period] that holds [day]; [weekStart] ISO 1 = Monday ... 7 = Sunday. */
    fun periodRange(period: String, day: LocalDate, weekStart: Int = 1): Pair<String, String> = when (period) {
        "week" -> {
            val back = Math.floorMod(day.dayOfWeek.value - weekStart, 7)
            val first = day.minusDays(back.toLong())
            first.toString() to first.plusDays(7).toString()
        }
        "month" -> day.withDayOfMonth(1).toString() to day.withDayOfMonth(1).plusMonths(1).toString()
        else -> day.toString() to day.plusDays(1).toString()
    }

    fun minutes(hhmm: String) = hhmm.take(2).toInt() * 60 + hhmm.substring(3, 5).toInt()

    /**
     * Each moment of [r] on [day] with its state. A log entry goes to the moment with its own time,
     * else to the first moment left. [logs] are any routines' entries of any day.
     */
    fun momentStates(r: Routine, day: LocalDate, logs: List<RoutineLog>, now: LocalDateTime): List<MomentState> {
        val key = day.toString()
        val moments = momentsOn(r, day)
        val left = logs.filter { sameId(it.routine, r.id) && it.day == key }.toMutableList()
        fun take(time: String?): RoutineLog? {
            val i = left.indexOfFirst { it.time == time }
            return if (i >= 0) left.removeAt(i) else null
        }
        val picked = moments.map { take(it) }.toMutableList()
        moments.indices.forEach { i -> if (picked[i] == null && left.isNotEmpty()) picked[i] = left.removeAt(0) }
        val today = now.toLocalDate().toString()
        val nowMin = now.hour * 60 + now.minute
        return moments.mapIndexed { i, time ->
            val log = picked[i]
            if (log != null && (log.state == "done" || log.state == "skipped")) return@mapIndexed MomentState(time, log.state, log)
            var late = key < today
            if (key == today && time != null) {
                val next = moments.getOrNull(i + 1)
                late = nowMin >= minutes(time) + MISSED_AFTER_MIN || (next != null && nowMin >= minutes(next))
            }
            when {
                late -> MomentState(time, "missed", log)
                log != null -> MomentState(time, "planned", log)
                else -> MomentState(time, "open", null)
            }
        }
    }

    /** A count routine's progress in the period that holds [day]. */
    fun countProgress(r: Routine, day: LocalDate, logs: List<RoutineLog>, weekStart: Int = 1): CountProgress {
        val (from, to) = periodRange(r.period, day, weekStart)
        val done = logs.filter { sameId(it.routine, r.id) && it.state == "done" && it.day >= from && it.day < to }.sumOf { it.count }
        return CountProgress(done, r.count, from, to)
    }

    /** The log entry a +1 adds to (the day's own page of a count routine), or null when there is none yet. */
    fun dayEntry(r: Routine, day: LocalDate, logs: List<RoutineLog>): RoutineLog? =
        logs.firstOrNull { sameId(it.routine, r.id) && it.day == day.toString() && it.state == "done" }

    /** How a day went for a fixed-moment routine: none (not due), future, done, partial, skipped, missed or open. */
    fun dayState(r: Routine, day: LocalDate, logs: List<RoutineLog>, now: LocalDateTime): String {
        if (day > now.toLocalDate()) return "future"
        val states = momentStates(r, day, logs, now)
        return when {
            states.isEmpty() -> "none"
            states.all { it.state == "done" } -> "done"
            states.all { it.state == "skipped" } -> "skipped"
            states.any { it.state == "done" } -> if (states.any { it.state == "missed" }) "partial" else "open"
            states.any { it.state == "missed" } -> "missed"
            else -> "open"
        }
    }

    /**
     * Due days (count routines: periods) in a row that were fully done, back from today. Today counts
     * once done and never breaks it while still going; a skipped day neither breaks nor adds.
     */
    fun streak(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): Int {
        val today = now.toLocalDate()
        if (r.isCount) {
            var n = 0
            var day = today
            val first = countProgress(r, day, logs, weekStart)
            if (first.done >= first.target) n += 1
            val stop = today.minusDays(LOG_DAYS)
            repeat(200) {
                day = LocalDate.parse(periodRange(r.period, day, weekStart).first).minusDays(1)
                if (day < stop) return n
                val p = countProgress(r, day, logs, weekStart)
                if (p.done < p.target) return n
                n += 1
            }
            return n
        }
        var n = 0
        for (i in 0..LOG_DAYS) {
            when (dayState(r, today.minusDays(i), logs, now)) {
                "done" -> n += 1
                "none", "skipped" -> Unit
                "open" -> if (i != 0L) return n
                else -> return n
            }
        }
        return n
    }

    /** The share of moments done over the last [days] days before today (count routines: whole periods): done to total. */
    fun rate(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, days: Int = 30, weekStart: Int = 1): Pair<Int, Int> {
        val today = now.toLocalDate()
        var done = 0
        var total = 0
        if (r.isCount) {
            var day = LocalDate.parse(periodRange(r.period, today, weekStart).first).minusDays(1)
            val stop = today.minusDays(days.toLong()).toString()
            while (day.toString() >= stop && total < 400) {
                val p = countProgress(r, day, logs, weekStart)
                if (p.from < stop) break
                total += 1
                if (p.done >= p.target) done += 1
                day = LocalDate.parse(p.from).minusDays(1)
            }
            return done to total
        }
        for (i in 1..days) {
            for (s in momentStates(r, today.minusDays(i.toLong()), logs, now)) {
                if (s.state == "skipped") continue
                total += 1
                if (s.state == "done") done += 1
            }
        }
        return done to total
    }

    /** The last 28 days ending today, oldest first, for the 4-week grid. */
    fun grid(r: Routine, logs: List<RoutineLog>, now: LocalDateTime): List<GridDay> {
        val today = now.toLocalDate()
        return (27 downTo 0).map { i ->
            val day = today.minusDays(i.toLong())
            if (r.isCount) {
                val n = logs.filter { sameId(it.routine, r.id) && it.state == "done" && it.day == day.toString() }.sumOf { it.count }
                GridDay(day.toString(), if (n > 0) "done" else "none")
            } else {
                GridDay(day.toString(), dayState(r, day, logs, now))
            }
        }
    }

    /** The Routines tab: today's routines in time order, the count routines per period, the paused ones. */
    fun overview(routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): RoutineOverview {
        val today = mutableListOf<TodayRoutine>()
        val counts = mutableMapOf("day" to mutableListOf<CountRoutine>(), "week" to mutableListOf(), "month" to mutableListOf())
        val paused = mutableListOf<Routine>()
        for (r in routines) {
            when {
                r.paused -> paused += r
                r.isCount -> counts.getValue(r.period) += CountRoutine(r, countProgress(r, now.toLocalDate(), logs, weekStart))
                else -> momentStates(r, now.toLocalDate(), logs, now).takeIf { it.isNotEmpty() }?.let { today += TodayRoutine(r, it) }
            }
        }
        val byName = compareBy<CountRoutine> { it.routine.name }
        return RoutineOverview(
            today = today.sortedWith(compareBy<TodayRoutine> { it.states.first().time ?: "99" }.thenBy { it.routine.name }),
            day = counts.getValue("day").sortedWith(byName),
            week = counts.getValue("week").sortedWith(byName),
            month = counts.getValue("month").sortedWith(byName),
            paused = paused.sortedBy { it.name },
        )
    }

    /**
     * The routine moments the calendar shows on [day], by time (no time first): only planned ones
     * (a log page Ingepland, or at a time that is not one of the routine's own) and every moment
     * of an "Altijd inplannen" routine; a moment ticked off from the Routines tab stays out. A page
     * planned on a past day is missed. Paused routines never show. Windows: lib/routines.js
     * calendarMoments.
     */
    fun calendarMoments(routines: List<Routine>, logs: List<RoutineLog>, day: LocalDate, now: LocalDateTime): List<CalMoment> {
        val key = day.toString()
        val today = now.toLocalDate().toString()
        val out = mutableListOf<CalMoment>()
        for (r in routines) {
            if (r.paused) continue
            val used = mutableSetOf<String>()
            if (!r.isCount) {
                momentStates(r, day, logs, now).forEachIndexed { i, m ->
                    m.log?.let { used += it.id }
                    val own = m.log?.time != null && m.log.time !in r.times
                    if (!(r.always || m.log?.state == "planned" || own)) return@forEachIndexed
                    out += CalMoment("rt:${r.key}:$key:$i", key, r, m.log?.time ?: m.time, m.state, m.log)
                }
            }
            // Planned on a day the routine is not due, or a counted routine planned at a time.
            for (l in logs) {
                if (!sameId(l.routine, r.id) || l.day != key || l.id in used) continue
                if (l.state != "planned" && l.time == null) continue
                if (r.isCount && r.period == "day" && l.state != "planned") continue
                val state = if (l.state == "planned" && key < today) "missed" else l.state
                out += CalMoment("rt:${l.id}", key, r, l.time, state, l)
            }
        }
        return out.sortedWith(compareBy<CalMoment> { it.time.orEmpty() }.thenBy { it.routine.name })
    }

    /**
     * The moments of [r] planned from [today] on (log pages Ingepland), soonest first, at most [max]:
     * the list in a routine's planning card, each with Uit de kalender. Windows: plannedAhead.
     */
    fun plannedAhead(r: Routine, logs: List<RoutineLog>, today: LocalDate, max: Int = 5): List<CalMoment> {
        val from = today.toString()
        return logs.filter { sameId(it.routine, r.id) && it.state == "planned" && it.day >= from }
            .sortedWith(compareBy<RoutineLog> { it.day }.thenBy { it.time.orEmpty() })
            .take(max)
            .map { CalMoment("rt:${it.id}", it.day, r, it.time, "planned", it) }
    }

    /**
     * What a widget row opens: routine [r] ("routine:<id>"), with [m] at that moment in the
     * calendar ("routine:<id>/<day>/<time>", no time: the whole day), as a task row opens its task.
     */
    fun openTarget(r: Routine, m: CalMoment? = null): String =
        "routine:" + r.id.orEmpty() + (m?.let { "/" + it.day + "/" + it.time.orEmpty() } ?: "")

    /** The routine id and moment of an [openTarget] (what follows "routine:"): the moment as it is in the calendar now, if it still is. */
    fun fromTarget(rest: String, routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime): Pair<Routine, CalMoment?>? {
        val parts = rest.split('/')
        val r = routines.firstOrNull { it.id == parts[0] } ?: return null
        val day = parts.getOrNull(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return r to null
        val time = parts.getOrNull(2)?.ifEmpty { null }
        return r to calendarMoments(listOf(r), logs, day, now).firstOrNull { it.time == time }
    }

    /** "Blijven herinneren": again every [KEEP_EVERY_MIN] minutes, up to [KEEP_FOR_MIN] after the moment. */
    const val KEEP_EVERY_MIN = 10
    const val KEEP_FOR_MIN = 60

    /** A routine reminder: at [at] (ms) for the moment at [time] on [day]; [count]: a count routine that is behind, [left] still to go. */
    data class Due(val id: String, val at: Long, val routine: Routine, val day: String, val time: String, val count: Boolean = false, val left: Int = 0)

    /** When a count routine reminds without a time of its own. */
    const val COUNT_REMIND_AT = "20:00"

    /** The time a count routine with a reminder reminds on [day] (the last day of its period) when it is still behind; else null. Windows: countBehind. */
    fun countBehind(r: Routine, day: LocalDate, logs: List<RoutineLog>, weekStart: Int = 1): String? {
        if (!r.isCount || !r.remind || r.paused) return null
        val p = countProgress(r, day, logs, weekStart)
        if (LocalDate.parse(p.to).minusDays(1) != day || p.done >= p.target) return null
        return r.times.firstOrNull() ?: COUNT_REMIND_AT
    }

    /** How many a count routine still needs in the period that holds [day]. Windows: countLeft. */
    fun countLeft(r: Routine, day: LocalDate, logs: List<RoutineLog>, weekStart: Int = 1): Int {
        val p = countProgress(r, day, logs, weekStart)
        return (p.target - p.done).coerceAtLeast(0)
    }

    /**
     * The routine reminders due in [now, now + [horizonMs]), sorted by time: each moment with a
     * time that is still open or planned (its own times on due days, and a moment planned at
     * another time or day); with "Blijven herinneren" again every [KEEP_EVERY_MIN] minutes up to
     * [KEEP_FOR_MIN] after it. Paused routines and routines without "Herinneren" never remind. A
     * count routine reminds once (id ending ":c") on the last day of its period when it is behind
     * ([countBehind]). Windows: lib/routines.js routineReminders.
     */
    fun reminders(routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, zone: ZoneId, horizonMs: Long = 24 * 3600_000L, weekStart: Int = 1): List<Due> {
        val start = now.atZone(zone).toInstant().toEpochMilli()
        val end = start + horizonMs
        val out = mutableListOf<Due>()
        var day = now.toLocalDate()
        while (day.atStartOfDay(zone).toInstant().toEpochMilli() < end) {
            val key = day.toString()
            for (r in routines) {
                if (r.paused || !r.remind) continue
                val times = LinkedHashMap<String, String>()
                if (!r.isCount) {
                    for (m in momentStates(r, day, logs, now)) {
                        val time = m.log?.time ?: m.time
                        if (time != null) times[time] = m.state
                    }
                }
                for (c in calendarMoments(listOf(r), logs, day, now)) if (c.time != null && c.time !in times) times[c.time] = c.state
                countBehind(r, day, logs, weekStart)?.let { behind ->
                    val at = day.atTime(minutes(behind) / 60, minutes(behind) % 60).atZone(zone).toInstant().toEpochMilli()
                    if (at in start until end) out += Due("rt:${r.key}:$key:$behind:c", at, r, key, behind, count = true, left = countLeft(r, day, logs, weekStart))
                }
                for ((time, state) in times) {
                    if (state != "open" && state != "planned") continue
                    val base = day.atTime(minutes(time) / 60, minutes(time) % 60).atZone(zone).toInstant().toEpochMilli()
                    val repeats = if (r.keep) KEEP_FOR_MIN / KEEP_EVERY_MIN else 0
                    for (k in 0..repeats) {
                        val at = base + k * KEEP_EVERY_MIN * 60_000L
                        if (at in start until end) out += Due("rt:${r.key}:$key:$time:$k", at, r, key, time)
                    }
                }
            }
            day = day.plusDays(1)
        }
        return out.sortedWith(compareBy<Due> { it.at }.thenBy { it.routine.name })
    }

    /** The moment a tick-off now goes to: the first open or planned moment of today, else a missed one; null when all are done. */
    /**
     * The rows of the Routines widget from [o]: today's routines, then the counted ones of the day,
     * week and month, each in the tab's order; the ones with something left to do first.
     */
    fun widgetRows(o: RoutineOverview): List<WidgetRoutine> {
        val rows = o.today.map { t -> WidgetRoutine(t.routine, t.states, finished = t.states.all { it.state == "done" || it.state == "skipped" }) } +
            (o.day + o.week + o.month).map { c -> WidgetRoutine(c.routine, count = c.progress, finished = c.progress.done >= c.progress.target) }
        return rows.filter { !it.finished } + rows.filter { it.finished }
    }

    /**
     * A widget or watch row's second line: today's moments as "✓ 08:00  20:00" (✕ skipped, !
     * missed; [today] for a moment without a time), a counted one as [progress] ("1 van 3").
     */
    fun rowDetail(row: WidgetRoutine, today: String, progress: (Int, Int) -> String): String =
        row.count?.let { progress(it.done, it.target) } ?: row.states.joinToString("  ") { m ->
            val mark = when (m.state) { "done" -> "✓ "; "skipped" -> "✕ "; "missed" -> "! "; else -> "" }
            mark + (m.time ?: today)
        }

    fun nextMoment(states: List<MomentState>): MomentState? =
        states.firstOrNull { it.state == "open" || it.state == "planned" } ?: states.firstOrNull { it.state == "missed" }

    /** "+01:00" for noon of [day] in [zone]. */
    fun zoneOffset(day: LocalDate, zone: ZoneId): String {
        val id = zone.rules.getOffset(day.atTime(12, 0)).id
        return if (id == "Z") "+00:00" else id
    }

    /** The settings' `routines` object, or null when there is none. */
    fun decodeConf(o: JsonObject?): RoutinesConf? {
        if (o == null) return null
        val c = RoutinesConf(
            acct = o.s("acct")?.takeIf { it.isNotBlank() } ?: "0",
            db = o.s("db")?.takeIf { it.isNotBlank() },
            log = o.s("log")?.takeIf { it.isNotBlank() },
            dbTitle = o.s("dbTitle").orEmpty(),
            logTitle = o.s("logTitle").orEmpty(),
        )
        return if (c.db == null && c.log == null) null else c
    }

    /** The settings' `routines` object (null removes it). */
    fun encodeConf(c: RoutinesConf?): JsonElement = if (c == null || (c.db == null && c.log == null)) JsonNull else JsonObject(
        mapOf(
            "acct" to JsonPrimitive(c.acct),
            "db" to (c.db?.let(::JsonPrimitive) ?: JsonNull),
            "log" to (c.log?.let(::JsonPrimitive) ?: JsonNull),
            "dbTitle" to JsonPrimitive(c.dbTitle),
            "logTitle" to JsonPrimitive(c.logTitle),
        ),
    )
}
