package to.wim.planner.data.model

import to.wim.planner.watch.IconSearch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * One routine (docs/planner-spec.md, "Routines"): something to do again and again. [repeat] is
 * "daily", "days" ([days], ISO 1 = Monday), "every" ([every] days from [from]) or "count" ([count]
 * times per [period]: "day", "week" or "month", without fixed [times]).
 */
@Serializable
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
    /** The routine's category ("" for none); the Routines filter and grouping use it. */
    val category: String = "",
    /** Its supply (Voorraad); null when it keeps none. */
    val supply: Supply? = null,
    /** How long a planned moment lasts in the calendar (minutes); null: its category's ([RoutineEvents.place]). */
    val minutes: Int? = null,
    /** The databases it lives in ([RoutineSource.key]); "" until loaded. */
    val source: String = "",
    /** The project whose routine source holds it ([RoutineSources.projectOf]). */
    val projectId: String? = null,
    /** When its page was last changed in Notion (ISO), as loaded; "" when that isn't known. */
    val edited: String = "",
    /** The day its page was made ("YYYY-MM-DD"): nothing was missed before it; null when that isn't known. */
    val created: String? = null,
    /** The schedules it had before ([Routines.historyAfter]), oldest first: what its past days are judged by. */
    val history: List<PastSchedule> = emptyList(),
) {
    val isCount: Boolean get() = repeat == "count"

    /** The id the log's relation uses (without dashes). */
    val key: String get() = id.orEmpty().replace("-", "")
}

/**
 * A schedule a routine had on every day before [until] ("YYYY-MM-DD", back to the one before it): what
 * decides which moments were due, and whether it was paused. Kept as a line of text in the column
 * Eerdere schema's ([Routines.formatHistory]). Windows: lib/routines.js parseHistory.
 */
@Serializable
data class PastSchedule(
    val until: String,
    val repeat: String = "daily",
    val times: List<String> = emptyList(),
    val days: List<Int> = emptyList(),
    val every: Int = 2,
    val from: String? = null,
    val count: Int = 1,
    val period: String = "day",
    val paused: Boolean = false,
)

/** How a count routine's period went ([Routines.pastPeriod]): [state] done, missed, or none when it was paused in it. */
data class PastPeriod(val progress: CountProgress, val state: String)

/**
 * A routine's supply (Voorraad): how much is left ([stock], may go below 0), its [unit]
 * ("pil(len)"), what one tick-off uses ([per], decimals allowed), a pack ([pack], what Aangevuld
 * adds) and when to warn: at [warnLeft] left, or [warnDays] days before it runs out (one of the two,
 * or neither). Windows: lib/routines.js normalizeSupply.
 */
@Serializable
data class Supply(
    val stock: Double,
    val unit: String = "",
    val per: Double = 1.0,
    val pack: Double? = null,
    val warnLeft: Double? = null,
    val warnDays: Int? = null,
)

/**
 * One log page: [state] "done", "planned" or "skipped"; [time] "HH:MM" or null; [routine] without
 * dashes. A tick from Health Connect has the ids of what counted ([hc]) and is named after it ([label]).
 */
@Serializable
data class RoutineLog(
    val id: String,
    val routine: String,
    val day: String,
    val time: String? = null,
    val state: String = "done",
    val count: Int = 1,
    val hc: List<String> = emptyList(),
    val label: String = "",
    /** The Google Calendar event that holds this moment ([RoutineEvents.eventLogs]); null for a plain Notion page. */
    val event: RoutineEvent? = null,
    /** The page's created_time (an ISO time): when the moment was ticked off ([Routines.doneTime]). */
    val created: String? = null,
)

/**
 * The routines in the offline copy (spec section 6, "Offline"): the last loaded [list] and [logs] of
 * the databases [key] ("<db>|<log>"), the languages their column names are in ([RoutineNames.VOCABS]
 * keys) and which optional columns they have, so Planner opens with them and a tick-off works
 * without a read first. Windows: lib/routines.js packRoutinesCache.
 */
@Serializable
data class RoutinesCache(
    val key: String,
    val list: List<Routine> = emptyList(),
    val logs: List<RoutineLog> = emptyList(),
    val dbLang: String? = null,
    val logLang: String? = null,
    val hc: Boolean = false,
    val hcLog: Boolean = false,
    val category: Boolean = false,
    val supply: Boolean = false,
    val minutes: Boolean = false,
    val history: Boolean = false,
    /** Per pair of databases ("<db>|<log>", several since 2026-12-16) the same as the fields above. */
    val dbs: Map<String, RoutinesCacheDb> = emptyMap(),
    /** When the log in this copy was last read whole and last brought up to date (ms): the next load reads only what changed since. */
    val logFullAt: Long = 0,
    val logReadAt: Long = 0,
    /** The first day of the log in this copy. */
    val logFrom: String? = null,
)

/** One pair of databases in [RoutinesCache]: its column languages and optional columns. */
@Serializable
data class RoutinesCacheDb(
    val dbLang: String? = null,
    val logLang: String? = null,
    val hc: Boolean = false,
    val hcLog: Boolean = false,
    val category: Boolean = false,
    val supply: Boolean = false,
    val minutes: Boolean = false,
    val history: Boolean = false,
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

/**
 * How a routine's tick circle looks and acts today (Wim, 2026-12-16: one way to tick off tasks and
 * routines): [progress] 0..1 fills the ring, [done] fills it with a check, [canTick] whether a tap ticks
 * (a moment or +1), [skipped] whether all of today was skipped (a cross instead of the check), [canSkip] whether the next moment can be skipped, [count] for a count routine (+1).
 */
data class TickState(val progress: Float, val done: Boolean, val canTick: Boolean, val canSkip: Boolean, val count: Boolean, val skipped: Boolean = false)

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
/**
 * The Routines filter (docs/planner-spec.md, "Routines", "Filter"), kept on this device: the
 * categories left out ("" = without one) and whether paused routines show. Windows: normalizeRoutinesFilter.
 */
data class RoutinesFilter(val hidden: Set<String> = emptySet(), val paused: Boolean = true) {
    /** Whether it leaves anything out (the filter button's mark; Wissen is enabled). */
    val on: Boolean get() = hidden.isNotEmpty() || !paused

    /** How this device stores it. */
    fun encode(): String? = if (!on) null else (if (paused) "1" else "0") + hidden.joinToString("") { "\n$it" }

    companion object {
        fun decode(s: String?): RoutinesFilter {
            if (s.isNullOrEmpty()) return RoutinesFilter()
            val parts = s.split("\n")
            return RoutinesFilter(parts.drop(1).toSet(), parts[0] != "0")
        }
    }
}

/** A section of the Routines tab grouped by category: [category] null is Gepauzeerd; each item a [TodayRoutine], [CountRoutine] or paused [Routine]. */
data class CategorySection(val category: String?, val items: List<Any>)

/** A section of the routines beside the calendar: [kind] "category" (with [category]), "today", "day", "week", "month" or "other". */
data class PlanSection(val kind: String, val category: String?, val routines: List<Routine>)

/** A group of the Volgorde page: the routines of one category, or all of them (category null). */
data class OrderGroup(val category: String?, val routines: List<Routine>)

/**
 * The user's order of the routines and their categories (synced settings `routineOrder`: routine ids
 * without dashes, `routineCatOrder`: category names; Instellingen › Routines › Volgorde).
 */
data class RoutineOrder(val routines: List<String> = emptyList(), val categories: List<String> = emptyList()) {
    companion object {
        fun of(s: PlannerSettings) = RoutineOrder(s.routineOrder, s.routineCatOrder)
    }
}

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
/** A row of a routine's Planning card: the planned moment it shows ([m] null for a row added with Moment toevoegen), its planning and busy or free. */
data class RoutinePlanRow(val key: String, val m: CalMoment?, val plan: PlanFields, val free: Boolean)

/** What Opslaan does for one row ([Routines.planChanges]): [op] "unplan", "move" or "plan". */
data class RoutinePlanChange(val op: String, val m: CalMoment?, val plan: PlanFields? = null, val free: Boolean = false)

data class RoutinesConf(
    val acct: String = "0",
    val db: String? = null,
    val log: String? = null,
    val dbTitle: String = "",
    val logTitle: String = "",
    /** Per category ("" = Geen categorie) its calendar, busy or free, colour and length ([RoutineEvents]). */
    val cats: Map<String, RoutineCat> = emptyMap(),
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
    /**
     * Pages [loaded] from Notion with the ones this phone wrote while they were read ([written], ids)
     * as they are [shown]: changed, new or gone. The answer may be from before that write.
     */
    fun <T> keepWritten(loaded: List<T>, shown: List<T>, written: Set<String>, id: (T) -> String): List<T> {
        if (written.isEmpty()) return loaded
        val mine = shown.filter { id(it) in written }.associateBy(id)
        val have = loaded.map(id).toSet()
        return mine.values.filter { id(it) !in have } + loaded.mapNotNull { if (id(it) in written) mine[id(it)] else it }
    }

    /**
     * The ids of the pages with a change in the offline queue ([queued]: id to "create", "update" or
     * "delete") that a load leaves as shown ([here]: the ids shown): changed here, or deleted here.
     */
    fun heldPages(queued: List<Pair<String, String>>, here: Set<String>): Set<String> =
        queued.flatMap { (id, what) -> listOf(id, dashed(id)).filter { what == "delete" || it in here } }.toSet()

    /** A Notion id as Notion's answers write it; the queue has it without dashes. */
    fun dashed(id: String): String = if (HEX32.matches(id)) id.replaceFirst(HEX32, "$1-$2-$3-$4-$5") else id

    private val HEX32 = Regex("([0-9a-f]{8})([0-9a-f]{4})([0-9a-f]{4})([0-9a-f]{4})([0-9a-f]{12})")

    /**
     * The log after a load: Notion's [loaded] pages, plus the entries of [shown] that wait in the
     * offline queue ([waiting]: a `local-` id), so a load never undoes a tick-off made offline.
     */
    fun keepWaitingLogs(loaded: List<RoutineLog>, shown: List<RoutineLog>, waiting: (String) -> Boolean): List<RoutineLog> {
        val have = loaded.map { it.id }.toSet()
        return shown.filter { waiting(it.id) && it.id !in have } + loaded
    }

    /** The names in Dutch (the language of the first databases); every function takes the names a database uses ([RoutineNames]). */
    private val NL = RoutineNames.NL

    /** The Dutch column names, for the demo and tests. */
    object Props {
        val NAME = RoutineNames.NL.props.name
        val TIMES = RoutineNames.NL.props.times
        val PERIOD = RoutineNames.NL.props.period
        val KEEP = RoutineNames.NL.props.keep
        val HC = RoutineNames.NL.props.hc
    }

    object LogProps {
        val NAME = RoutineNames.NL.log.name
        val ROUTINE = RoutineNames.NL.log.routine
        val MOMENT = RoutineNames.NL.log.moment
        val STATUS = RoutineNames.NL.log.status
        val COUNT = RoutineNames.NL.log.count
        val HC = RoutineNames.NL.log.hc
    }

    val REPEATS = listOf("daily", "days", "every", "count")
    val PERIODS = listOf("day", "week", "month")

    /** A moment counts as missed this long after its time (when no later moment came first). */
    const val MISSED_AFTER_MIN = 60

    /** How far back the log is read. */
    const val LOG_DAYS = 120L

    /**
     * The first day of the log the app loads at first: the previous month and a week before it,
     * enough for the calendar around today, the drawer's ticks and the tabs' periods up to Vorige
     * maand. The [LOG_DAYS] only for a routine's stats (streak, 30 days, 4 weeks) or days far back.
     */
    fun recentFrom(today: LocalDate): LocalDate = today.withDayOfMonth(1).minusMonths(1).minusDays(7)

    private val TIME = Regex("(\\d{1,2})[:.h](\\d{2})")
    private val YMD = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    /** "8:00, 20:00 07:30" → ["07:30", "08:00", "20:00"]: valid times only, sorted, no doubles. */
    fun parseTimes(text: String?): List<String> = TIME.findAll(text.orEmpty()).mapNotNull { m ->
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h < 24 && min < 60) "%02d:%02d".format(java.util.Locale.ROOT, h, min) else null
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
            // "Every X days" counts from a day: without one it would be due every day. The form shows today then.
            from = r.from?.takeIf { YMD.matches(it) } ?: LocalDate.now().toString().takeIf { repeat == "every" },
            count = r.count.coerceIn(1, 99),
            period = r.period.takeIf { it in PERIODS } ?: "day",
            always = r.always && repeat != "count",
            hc = HealthLinks.normalize(r.hc),
            category = r.category.replace(',', ' ').trim().take(100),
            supply = normalizeSupply(r.supply),
            minutes = r.minutes?.takeIf { it > 0 }?.coerceAtMost(1440),
        )
    }

    private fun round2(x: Double) = Math.round(x * 100) / 100.0

    /** [s] with every field valid (see [Supply]); null without a stock. Windows: normalizeSupply. */
    fun normalizeSupply(s: Supply?): Supply? {
        if (s == null || !s.stock.isFinite()) return null
        val per = s.per.takeIf { it.isFinite() }?.let(::round2)
        val warnLeft = s.warnLeft?.takeIf { it.isFinite() && it >= 0 }?.let(::round2)
        return Supply(
            stock = round2(s.stock),
            unit = s.unit.trim().take(40),
            per = if (per != null && per > 0) per else 1.0,
            pack = s.pack?.takeIf { it.isFinite() }?.let(::round2)?.takeIf { it > 0 },
            warnLeft = warnLeft,
            warnDays = if (warnLeft == null) s.warnDays?.takeIf { it >= 0 } else null,
        )
    }

    /** What a log entry used of the supply, in tick-offs: its count when done, else nothing. */
    private fun used(e: RoutineLog?): Int = if (e != null && e.state == "done") e.count.coerceAtLeast(1) else 0

    /**
     * How a log change ([before] -> [after], null for none) changes [routine]'s stock: a tick-off uses
     * [Supply.per] for each count, undoing or skipping it gives that back. 0 without a supply, and 0
     * for an entry of a day before [today]: past log entries never change the stock. Windows: stockDelta.
     */
    fun stockDelta(routine: Routine, before: RoutineLog?, after: RoutineLog?, today: String? = null): Double {
        val s = routine.supply ?: return 0.0
        val day = (after ?: before)?.day
        if (today != null && day != null && day < today) return 0.0
        return round2((used(before) - used(after)) * s.per)
    }

    /** How many tick-offs [r] expects a day on average (for "days left"). */
    fun usesPerDay(r: Routine): Double {
        val perDay = r.times.size.coerceAtLeast(1).toDouble()
        return when (r.repeat) {
            "count" -> r.count / when (r.period) { "week" -> 7.0; "month" -> 30.0; else -> 1.0 }
            "days" -> perDay * r.days.size / 7
            "every" -> perDay / r.every
            else -> perDay
        }
    }

    /** Whole days the supply of [r] lasts at its schedule; null without a supply. */
    fun daysLeft(r: Routine): Int? {
        val s = r.supply ?: return null
        val daily = usesPerDay(r) * s.per
        return if (daily > 0) kotlin.math.floor(s.stock / daily).toInt().coerceAtLeast(0) else null
    }

    /** Whether [r]'s supply is low: at or under its warning (count left or days left), or gone. */
    fun supplyLow(r: Routine): Boolean {
        val s = r.supply ?: return false
        if (s.stock <= 0) return true
        if (s.warnLeft != null) return s.stock <= s.warnLeft
        if (s.warnDays != null) return (daysLeft(r) ?: return false) <= s.warnDays
        return false
    }

    /** The stock after Aangevuld: one pack more; null without a pack size. */
    fun restocked(r: Routine, amount: Double? = r.supply?.pack): Double? {
        val s = r.supply ?: return null
        return amount?.takeIf { it > 0 }?.let { round2(s.stock + it) }
    }

    /** A stock as people write it: "6", "1,5" (no trailing zeros), in [locale]. */
    fun formatStock(n: Double, locale: java.util.Locale = java.util.Locale.getDefault()): String =
        java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(n)

    /** "6 pil(len)": what is left with its unit. */
    fun stockText(s: Supply, locale: java.util.Locale = java.util.Locale.getDefault()): String = "${formatStock(s.stock, locale)} ${s.unit}".trim()

    /** When a low supply reminds without a time of its own. */
    const val SUPPLY_REMIND_AT = "10:00"

    private fun plain(rich: List<JsonElement>) = rich.joinToString("") { (it as? JsonObject).s("plain_text") ?: (it as? JsonObject).o("text").s("content").orEmpty() }

    /** The names a routine ([log] false) or log page uses, by its columns. */
    fun vocabOf(log: Boolean, page: JsonObject): RoutineVocab = RoutineNames.detect(log, page.o("properties")?.keys.orEmpty())

    /** A routine from its Notion page; [v] the names its database uses (found from the page when left out). */
    /**
     * Whether a routine page has the columns that say which "Altijd inplannen" series it wants. One
     * that was renamed, deleted or given another type in Notion reads as empty, which says nothing about the routine.
     */
    fun hasSeriesColumns(page: JsonObject, v: RoutineVocab): Boolean =
        page.o("properties").let { p ->
            p.o(v.props.times)?.get("rich_text") is JsonArray && p.o(v.props.repeat)?.containsKey("select") == true && p.o(v.props.always).b("checkbox") != null
        }

    fun fromPage(page: JsonObject, v: RoutineVocab = vocabOf(false, page), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Routine {
        val p = page.o("properties")
        val c = v.props
        fun text(name: String) = plain(p.o(name).a("rich_text"))
        val repeat = RoutineNames.optionKey({ it.repeat }, p.o(c.repeat).o("select").s("name"), "daily")
        val days = p.o(c.days).a("multi_select").map { RoutineNames.dayNumber((it as? JsonObject).s("name")) }.filter { it > 0 }
        val created = page.s("created_time")?.let { t -> runCatching { java.time.Instant.parse(t).atZone(zone).toLocalDate().toString() }.getOrNull() }
        return normalize(
            Routine(
                created = created,
                id = page.s("id"),
                url = page.s("url").orEmpty(),
                edited = page.s("last_edited_time").orEmpty(),
                name = plain(p.o(c.name).a("title")),
                icon = text(c.icon),
                times = parseTimes(text(c.times)),
                repeat = repeat,
                days = days,
                every = p.o(c.every).i("number") ?: 2,
                // An "every X days" page without a start day (made before Planner filled it in): from the day it was made.
                from = p.o(c.from).o("date").s("start")?.take(10) ?: created.takeIf { repeat == "every" },
                count = p.o(c.count).i("number") ?: 1,
                period = RoutineNames.optionKey({ it.period }, p.o(c.period).o("select").s("name"), "day"),
                always = p.o(c.always).b("checkbox") ?: false,
                remind = if (p.o(c.remind) != null) p.o(c.remind).b("checkbox") ?: false else true,
                keep = p.o(c.keep).b("checkbox") ?: false,
                paused = p.o(c.paused).b("checkbox") ?: false,
                hc = HealthLinks.parse(text(c.hc)),
                category = p.o(c.category).o("select").s("name").orEmpty(),
                supply = if (p?.containsKey(c.stock) == true) {
                    p.o(c.stock).d("number")?.let { stock ->
                        Supply(stock, text(c.unit), p.o(c.per).d("number") ?: 1.0, p.o(c.pack).d("number"), p.o(c.warnLeft).d("number"), p.o(c.warnDays).d("number")?.toInt())
                    }
                } else {
                    null
                },
                minutes = p.o(c.minutes).d("number")?.let { Math.round(it).toInt() },
                history = parseHistory(text(c.history)),
            ),
        )
    }

    private fun JsonObject?.d(key: String): Double? = (this?.get(key) as? JsonPrimitive)?.doubleOrNull

    /** Whether a routine page's database has the supply columns (Voorraad). */
    fun hasSupplyColumns(page: JsonObject, v: RoutineVocab = NL): Boolean = page.o("properties")?.containsKey(v.props.stock) == true

    /** The supply columns of a routine (all empty without a supply); also Aangevuld and a tick-off's new stock. Windows: supplyProps. */
    fun supplyProps(supply: Supply?, v: RoutineVocab = NL): Map<String, JsonObject> {
        val c = v.props
        val s = normalizeSupply(supply)
        return mapOf(
            c.stock to jsonOf("number" to s?.stock),
            c.unit to rt(s?.unit.orEmpty()),
            c.per to jsonOf("number" to s?.per),
            c.pack to jsonOf("number" to s?.pack),
            c.warnLeft to jsonOf("number" to s?.warnLeft),
            c.warnDays to jsonOf("number" to s?.warnDays),
        )
    }

    /** The supply columns of a routines database, added when a routine first gets a supply. */
    fun supplyDbProps(v: RoutineVocab = NL): JsonObject {
        val c = v.props
        val num = jsonOf("number" to emptyMap<String, Any>())
        return JsonObject(linkedMapOf(c.stock to num, c.unit to jsonOf("rich_text" to emptyMap<String, Any>()), c.per to num, c.pack to num, c.warnLeft to num, c.warnDays to num))
    }

    /** Whether a Notion page's database has the column "Health Connect" (every page lists all columns; the name is the same in every language). */
    fun hasHcColumn(page: JsonObject): Boolean = page.o("properties")?.containsKey(NL.props.hc) == true

    /** Whether a routine page's database has the column Duur. */
    fun hasMinutesColumn(page: JsonObject, v: RoutineVocab = NL): Boolean = page.o("properties")?.containsKey(v.props.minutes) == true

    /** Whether a routine page's database has the column Categorie. */
    fun hasCategoryColumn(page: JsonObject, v: RoutineVocab = NL): Boolean = page.o("properties")?.containsKey(v.props.category) == true

    private fun rt(s: String): JsonObject = jsonOf("rich_text" to if (s.isEmpty()) emptyList<Any>() else listOf(mapOf("type" to "text", "text" to mapOf("content" to s))))

    private fun title(s: String): JsonObject = jsonOf("title" to listOf(mapOf("type" to "text", "text" to mapOf("content" to s))))

    private fun select(name: String?): JsonObject = jsonOf("select" to name?.let { mapOf("name" to it) })

    /**
     * The routine [now] with what [input] changed since [base], the routine the form started from:
     * what another device or a tick-off changed meanwhile (the stock, say) stays. Windows: mergeRoutine.
     */
    fun merge(base: Routine, input: Routine, now: Routine): Routine {
        val b = normalize(base)
        val i = normalize(input)
        val n = normalize(now)
        fun <T> pick(of: (Routine) -> T): T = if (of(i) == of(b)) of(n) else of(i)
        val (bs, si, ns) = Triple(b.supply, i.supply, n.supply)
        // The supply is several columns: each on its own.
        val supply = if (bs != null && si != null && ns != null) {
            fun <T> each(of: (Supply) -> T): T = if (of(si) == of(bs)) of(ns) else of(si)
            Supply(each { it.stock }, each { it.unit }, each { it.per }, each { it.pack }, each { it.warnLeft }, each { it.warnDays })
        } else {
            pick { it.supply }
        }
        return n.copy(
            name = pick { it.name },
            icon = pick { it.icon },
            times = pick { it.times },
            repeat = pick { it.repeat },
            days = pick { it.days },
            every = pick { it.every },
            from = pick { it.from },
            count = pick { it.count },
            period = pick { it.period },
            always = pick { it.always },
            remind = pick { it.remind },
            keep = pick { it.keep },
            paused = pick { it.paused },
            hc = pick { it.hc },
            category = pick { it.category },
            supply = supply,
            minutes = pick { it.minutes },
        )
    }

    /** What of a schedule decides which moments are due, as text: "daily 08:00 20:00", "days 1,3 08:00", "every 3 2026-12-01", "count 3 week", with " paused" behind it. */
    private fun scheduleText(x: PastSchedule): String = buildList {
        add(
            when (x.repeat) {
                "count" -> "count ${x.count} ${x.period}"
                "days" -> "days ${x.days.joinToString(",")}"
                "every" -> "every ${x.every} ${x.from}"
                else -> "daily"
            },
        )
        if (x.repeat != "count") addAll(x.times)
        if (x.paused) add("paused")
    }.joinToString(" ")

    /** The schedule of [r] until [until], only with the fields its kind uses. */
    private fun scheduleOf(r: Routine, until: String): PastSchedule = when (r.repeat) {
        "count" -> PastSchedule(until, "count", count = r.count, period = r.period, paused = r.paused)
        "days" -> PastSchedule(until, "days", r.times, days = r.days, paused = r.paused)
        "every" -> PastSchedule(until, "every", r.times, every = r.every, from = r.from, paused = r.paused)
        else -> PastSchedule(until, "daily", r.times, paused = r.paused)
    }

    private val HISTORY_LINE = Regex("^< (\\d{4}-\\d{2}-\\d{2}): (?:daily|days ([1-7](?:,[1-7])*)|every (\\d+) (\\d{4}-\\d{2}-\\d{2})|count (\\d+) (day|week|month))((?: \\d{2}:\\d{2})*)( paused)?$")

    /** Older schedules than this many days are forgotten: no figure looks back further (Alle: a year). */
    private const val HISTORY_DAYS = 400L

    /** The most one Notion text holds. */
    private const val HISTORY_CHARS = 2000

    /** The column Eerdere schema's ([text], one line per schedule), oldest first; a line that isn't one is left out. Windows: parseHistory. */
    fun parseHistory(text: String?): List<PastSchedule> = text.orEmpty().split('\n').mapNotNull { line ->
        val m = HISTORY_LINE.find(line.trim())?.groupValues ?: return@mapNotNull null
        val paused = m[8].isNotEmpty()
        val times = parseTimes(m[7])
        val date = { x: String -> runCatching { LocalDate.parse(x) }.getOrNull()?.toString() }
        val until = date(m[1]) ?: return@mapNotNull null
        when {
            m[5].isNotEmpty() -> PastSchedule(until, "count", count = (m[5].toIntOrNull() ?: 1).coerceIn(1, 99), period = m[6], paused = paused)
            m[2].isNotEmpty() -> PastSchedule(until, "days", times, days = m[2].split(',').map { it.toInt() }, paused = paused)
            m[3].isNotEmpty() -> PastSchedule(until, "every", times, every = (m[3].toIntOrNull() ?: 2).coerceIn(2, 365), from = date(m[4]) ?: return@mapNotNull null, paused = paused)
            else -> PastSchedule(until, "daily", times, paused = paused)
        }
    }.sortedBy { it.until }

    /** [history] as the text of its column: "< 2026-12-29: daily 08:00" is the schedule of every day before that one (back to the line above). */
    fun formatHistory(history: List<PastSchedule>): String = history.joinToString("\n") { "< ${it.until}: ${scheduleText(it)}" }

    /**
     * The past schedules of [after], a routine that was [before]: when its schedule changed or it was
     * paused or resumed on [today], the one from before is kept for the days up to today (the first one
     * of a day counts: what it was for an hour doesn't matter). [logs] tell until when it ran when it was
     * paused by an app that didn't keep this yet. Windows: historyAfter.
     */
    fun historyAfter(before: Routine, after: Routine, logs: List<RoutineLog>, today: LocalDate): List<PastSchedule> {
        val was = normalize(before)
        val now = today.toString()
        val old = scheduleOf(was, now)
        val new = scheduleText(scheduleOf(normalize(after), now))
        if (scheduleText(old) == new || was.created == now) return was.history
        val out = was.history.toMutableList()
        val since = out.lastOrNull()?.until.orEmpty()
        if (since < now) {
            val last = if (was.paused) lastLogged(was, logs, today)?.toString() else null
            if (last != null && last > since && last < now) out += scheduleOf(was.copy(paused = false), LocalDate.parse(last).plusDays(1).toString())
            if (out.isEmpty() || out.last().until < now) out += old
        }
        // Paused and resumed on one day: nothing changed.
        if (out.last().until == now && scheduleText(out.last()) == new) out.removeAt(out.lastIndex)
        val oldest = today.minusDays(HISTORY_DAYS).toString()
        out.removeAll { it.until <= oldest }
        while (formatHistory(out).length > HISTORY_CHARS) out.removeAt(0)
        return out
    }

    /**
     * A routine's Notion properties (for a new page or an update). [hcColumn]: the database has the
     * column "Health Connect" (without it the link is left out, so a database without one still works).
     */
    fun props(routine: Routine, hcColumn: Boolean = false, v: RoutineVocab = NL, catColumn: Boolean = false, supplyColumns: Boolean = false, minutesColumn: Boolean = false, historyColumn: Boolean = false): JsonObject {
        val r = normalize(routine)
        val c = v.props
        return JsonObject(
            (if (supplyColumns) supplyProps(r.supply, v) else emptyMap()) +
                (if (minutesColumn) mapOf(c.minutes to jsonOf("number" to r.minutes)) else emptyMap()) +
                (if (historyColumn) mapOf(c.history to rt(formatHistory(r.history))) else emptyMap()) +
                (if (hcColumn) mapOf(c.hc to rt(HealthLinks.format(r.hc))) else emptyMap()) +
                (if (catColumn) mapOf(c.category to select(r.category.ifEmpty { null })) else emptyMap()) + mapOf(
                c.name to title(r.name),
                c.icon to rt(r.icon),
                c.times to rt(if (r.isCount) r.times.take(1).joinToString("") else r.times.joinToString(", ")),
                c.repeat to select(v.repeat[r.repeat]),
                c.days to jsonOf("multi_select" to (if (r.repeat == "days") r.days.map { mapOf("name" to v.days[it - 1]) } else emptyList())),
                c.every to jsonOf("number" to if (r.repeat == "every") r.every else null),
                c.from to jsonOf("date" to if (r.repeat == "every" && r.from != null) mapOf("start" to r.from) else null),
                c.count to jsonOf("number" to if (r.isCount) r.count else null),
                c.period to select(if (r.isCount) v.period[r.period] else null),
                c.always to jsonOf("checkbox" to r.always),
                c.remind to jsonOf("checkbox" to r.remind),
                c.keep to jsonOf("checkbox" to r.keep),
                c.paused to jsonOf("checkbox" to r.paused),
            ),
        )
    }

    private fun options(names: Collection<String>) = jsonOf("options" to names.map { mapOf("name" to it) })

    /** The properties of a new routines database ("Databases aanmaken in Notion"), named by [v]. */
    fun routinesDbProps(v: RoutineVocab = NL): JsonObject {
        val c = v.props
        return JsonObject(
            linkedMapOf(
                c.name to jsonOf("title" to emptyMap<String, Any>()),
                c.icon to jsonOf("rich_text" to emptyMap<String, Any>()),
                c.times to jsonOf("rich_text" to emptyMap<String, Any>()),
                c.repeat to jsonOf("select" to options(v.repeat.values)),
                c.days to jsonOf("multi_select" to options(v.days)),
                c.every to jsonOf("number" to emptyMap<String, Any>()),
                c.from to jsonOf("date" to emptyMap<String, Any>()),
                c.count to jsonOf("number" to emptyMap<String, Any>()),
                c.period to jsonOf("select" to options(v.period.values)),
                c.always to jsonOf("checkbox" to emptyMap<String, Any>()),
                c.remind to jsonOf("checkbox" to emptyMap<String, Any>()),
                c.keep to jsonOf("checkbox" to emptyMap<String, Any>()),
                c.paused to jsonOf("checkbox" to emptyMap<String, Any>()),
                c.hc to jsonOf("rich_text" to emptyMap<String, Any>()),
                c.category to jsonOf("select" to options(emptyList())),
                c.minutes to jsonOf("number" to emptyMap<String, Any>()),
                c.history to jsonOf("rich_text" to emptyMap<String, Any>()),
            ) + supplyDbProps(v),
        )
    }

    /** The properties of a new log database, related to the routines database. */
    fun logDbProps(routinesDbId: String, v: RoutineVocab = NL): JsonObject {
        val c = v.log
        return JsonObject(
            linkedMapOf(
                c.name to jsonOf("title" to emptyMap<String, Any>()),
                c.routine to jsonOf("relation" to mapOf("database_id" to routinesDbId, "single_property" to emptyMap<String, Any>())),
                c.moment to jsonOf("date" to emptyMap<String, Any>()),
                c.status to jsonOf("select" to options(v.state.values)),
                c.count to jsonOf("number" to emptyMap<String, Any>()),
                c.hc to jsonOf("rich_text" to emptyMap<String, Any>()),
            ),
        )
    }

    /**
     * What a picked database lacks to work as the routines ([log] false) or log database: the missing
     * property names, in the language its columns are in ([fallback] when none match).
     */
    fun missingProps(log: Boolean, props: List<Pair<String, String>>, fallback: RoutineVocab = NL): List<String> {
        val v = RoutineNames.detect(log, props.map { it.first }, fallback)
        val want = if (log) logDbProps("x", v) else routinesDbProps(v)
        val optional = if (log) setOf(v.log.hc) else setOf(v.props.hc, v.props.category, v.props.minutes, v.props.history) + v.props.supply
        val have = props.toMap()
        return want.entries.filter { it.key !in optional }.filter { (name, conf) ->
            val type = (conf as JsonObject).keys.first()
            if (type == "title") props.none { it.second == "title" } else have[name] != type
        }.map { it.key }
    }

    /** A log entry from its Notion page; null when it names no routine or day. */
    fun logFromPage(page: JsonObject, v: RoutineVocab = vocabOf(true, page)): RoutineLog? {
        val p = page.o("properties")
        val c = v.log
        val routine = (p.o(c.routine).a("relation").firstOrNull() as? JsonObject).s("id") ?: return null
        val start = p.o(c.moment).o("date").s("start").orEmpty()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}").containsMatchIn(start)) return null
        val time = Regex("T(\\d{2}:\\d{2})").find(start)?.groupValues?.get(1)
        return RoutineLog(
            id = page.s("id") ?: return null,
            routine = routine.replace("-", ""),
            day = start.take(10),
            time = time,
            state = RoutineNames.optionKey({ it.state }, p.o(c.status).o("select").s("name"), "done"),
            count = (p.o(c.count).i("number") ?: 1).coerceIn(0, 999),
            created = page.s("created_time"),
        ).let { log ->
            // A tick from Health Connect: its ids and what counted (the page's name).
            val hc = HealthLinks.parseIds(plain(p.o(c.hc).a("rich_text")))
            if (hc.isEmpty()) log else log.copy(hc = hc, label = plain(p.o(c.name).a("title")))
        }
    }

    /** A log page's properties; [offset] is the moment's zone offset ("+01:00"), so Notion shows the person's own time; [v] the log database's names. */
    fun logProps(routine: Routine, entry: RoutineLog, offset: String = "+00:00", v: RoutineVocab = NL): JsonObject {
        val c = v.log
        val start = if (entry.time != null) "${entry.day}T${entry.time}:00$offset" else entry.day
        return JsonObject(
            // A tick from Health Connect is named after what counted ("Hardlopen, 32 min").
            (if (entry.hc.isNotEmpty()) mapOf(c.hc to rt(HealthLinks.formatIds(entry.hc))) else emptyMap()) + mapOf(
                c.name to title(entry.label.takeIf { entry.hc.isNotEmpty() && it.isNotEmpty() } ?: routine.name),
                c.routine to jsonOf("relation" to listOf(mapOf("id" to routine.id))),
                c.moment to jsonOf("date" to mapOf("start" to start)),
                c.status to select(v.state[entry.state] ?: v.state["done"]),
                c.count to jsonOf("number" to entry.count),
            ),
        )
    }

    /**
     * When a done or skipped moment was ticked off ("HH:MM" in [zone]): its log page's created_time,
     * when that was on the moment's own day (the history shows "Gedaan om 07:32"). Null for a tick from
     * Health Connect (made when the phone read it) or without one. Windows: lib/routines.js doneTime.
     */
    fun doneTime(log: RoutineLog, zone: ZoneId): String? {
        if (log.created == null || log.hc.isNotEmpty() || (log.state != "done" && log.state != "skipped")) return null
        val at = runCatching { java.time.Instant.parse(log.created).atZone(zone).toLocalDateTime() }.getOrNull() ?: return null
        if (at.toLocalDate().toString() != log.day) return null
        return "${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
    }

    /** The log query's filter from [fromDay] on. */
    fun logFilter(fromDay: String, v: RoutineVocab = NL): JsonElement = jsonOf("property" to v.log.moment, "date" to mapOf("on_or_after" to fromDay))

    /**
     * [logFilter] narrowed to the log pages changed since [sinceIso] (an ISO time): the next loads
     * read only what changed instead of the whole log ([RoutineStore.load]). The last days before
     * [today] come whole: Notion never gives a removed page, so only what is missing there tells
     * that a tick was taken back on another device ([takenBack]).
     */
    fun logChangedFilter(fromDay: String, sinceIso: String, v: RoutineVocab = NL, today: LocalDate): JsonElement = jsonOf(
        "and" to listOf(
            logFilter(fromDay, v),
            jsonOf(
                "or" to listOf(
                    jsonOf("timestamp" to "last_edited_time", "last_edited_time" to mapOf("on_or_after" to sinceIso)),
                    logFilter(today.minusDays(WHOLE_DAYS + 1).toString(), v),
                ),
            ),
        ),
    )

    /** How many days back every partial load reads the log whole. */
    private const val WHOLE_DAYS = 7L

    /**
     * The ids in [shown] that a load with [logChangedFilter] didn't bring ([read]) though it asked for
     * their day: those pages are gone. The first day asked for is left out, its edge depends on the zone,
     * and a page made after [sinceIso] too: Notion may need a moment to give it.
     */
    fun takenBack(shown: List<RoutineLog>, read: List<RoutineLog>, today: LocalDate, sinceIso: String): Set<String> {
        val from = today.minusDays(WHOLE_DAYS).toString()
        val there = read.mapTo(HashSet()) { it.id }
        return shown.filter { it.day >= from && it.id !in there && (it.created ?: "") < sinceIso }.mapTo(HashSet()) { it.id }
    }

    /**
     * The log after loading only its changed pages: [changed] replaces the rows with the same id in
     * [old] and is added otherwise; rows before [fromDay] fall off. Archived pages ([gone]) leave.
     */
    fun mergeLog(old: List<RoutineLog>, changed: List<RoutineLog>, gone: Set<String>, fromDay: String): List<RoutineLog> {
        if (changed.isEmpty() && gone.isEmpty()) return old.filter { it.day >= fromDay }.let { if (it.size == old.size) old else it }
        val byId = changed.associateBy { it.id }
        val kept = old.filter { it.id !in byId && it.id !in gone && it.day >= fromDay }
        return (changed.filter { it.day >= fromDay } + kept).sortedWith(compareByDescending<RoutineLog> { it.day }.thenByDescending { it.time.orEmpty() })
    }

    /** The log query's order: newest first. */
    fun logSorts(v: RoutineVocab = NL): JsonElement = JsonArray(listOf(jsonOf("property" to v.log.moment, "direction" to "descending")))

    /** The filter for every log page of one routine (to delete its history). */
    fun routineLogFilter(routineId: String, v: RoutineVocab = NL): JsonElement = jsonOf("property" to v.log.routine, "relation" to mapOf("contains" to routineId))

    /** Whether two Notion ids are the same page, with or without dashes (no new strings: it runs for every log row). */
    internal fun sameId(a: String?, b: String?): Boolean {
        val x = a.orEmpty()
        val y = b.orEmpty()
        var i = 0
        var j = 0
        while (true) {
            while (i < x.length && x[i] == '-') i++
            while (j < y.length && y[j] == '-') j++
            if (i == x.length || j == y.length) return i == x.length && j == y.length
            if (x[i] != y[j]) return false
            i++
            j++
        }
    }

    /** [r]'s rows of [logs]: from the index when [logs] is a [RoutineLogList], else by looking through them all. */
    fun logsOf(r: Routine, logs: List<RoutineLog>): List<RoutineLog> =
        (logs as? RoutineLogList)?.of(r.id) ?: logs.filter { sameId(it.routine, r.id) }

    /** The last [max] entries of a counted routine's history, newest first (planned ones are not history yet); of any other [pastOccurrences]. Windows: routineHistory. */
    fun history(r: Routine, logs: List<RoutineLog>, max: Int = 8): List<RoutineLog> =
        logsOf(r, logs).filter { it.state != "planned" }.sortedByDescending { "${it.day} ${it.time.orEmpty()}" }.take(max)

    /** Whether a history entry can be deleted: not one Health Connect counted (Wim, 2026-12-27). Windows: canDeleteLog. */
    fun canDelete(log: RoutineLog): Boolean = log.hc.isEmpty()

    /** Whether [state] is one a person gave it: done or skipped. */
    private fun ticked(state: String) = state == "done" || state == "skipped"

    /** The moment of [s] on [day] as the calendar has it. */
    private fun calMoment(r: Routine, day: LocalDate, s: MomentState): CalMoment {
        // Planned for the whole day: it has no time, also not the routine's own.
        val planned = s.log?.state == "planned" || s.log?.event != null
        return CalMoment("rt:" + (s.log?.id ?: "${r.key}|$day|${s.time.orEmpty()}"), day.toString(), r, if (planned) s.log?.time else s.log?.time ?: s.time, s.state, s.log)
    }

    /**
     * Every moment of [r] with its state on [day], also one planned or ticked off outside its schedule.
     * [states]: the schedule's own on that day.
     */
    private fun momentsOf(r: Routine, day: LocalDate, states: List<MomentState>, logs: List<RoutineLog>, today: LocalDate): List<CalMoment> {
        val used = states.mapNotNullTo(HashSet()) { it.log?.id }
        val extra = logsOf(r, logs).filter { it.day == day.toString() && it.id !in used }
            .map { l -> CalMoment("rt:${l.id}", l.day, r, l.time, if (l.state == "planned" && day < today) "missed" else l.state, l) }
        return (states.map { calMoment(r, day, it) } + extra).sortedBy { it.time.orEmpty() }
    }

    /**
     * The next occurrence of [r] (Wim, 2026-12-29: a routine has no status, each occurrence has): the first
     * moment still to do, today or later, planned at its own time or not. One of today that is missed is in
     * the history. Null for a counted or paused routine. Windows: nextOccurrence.
     */
    fun nextOccurrence(r: Routine, logs: List<RoutineLog>, now: LocalDateTime): CalMoment? {
        if (r.isCount || r.paused) return null
        val today = now.toLocalDate()
        for (i in 0L..MAX_AHEAD) {
            val day = today.plusDays(i)
            momentsOf(r, day, momentStates(r, day, logs, now), logs, today).firstOrNull { it.state == "open" || it.state == "planned" }?.let { return it }
        }
        return null
    }

    private const val MAX_AHEAD = 400L

    /**
     * The past occurrences of [r], the last first, at most [max]: done, skipped and missed, each with its own
     * status ([pastStates]: by the schedule of that day). Not further back than [from], the first day whose log
     * is loaded, or what isn't there yet would look missed. Windows: pastOccurrences.
     */
    fun pastOccurrences(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, from: LocalDate, max: Int = 8): List<CalMoment> {
        val today = now.toLocalDate()
        val states = pastStates(r, logs, now)
        val out = mutableListOf<CalMoment>()
        var day = today
        while (day >= from && out.size < max) {
            out += momentsOf(r, day, states(day), logs, today).filter { ticked(it.state) || it.state == "missed" }.reversed()
            day = day.minusDays(1)
        }
        return out.take(max)
    }

    /** Moment [m] as it stands in [logs] now: ticked off, taken back or moved since it was opened. Windows: momentNow. */
    fun momentNow(m: CalMoment, logs: List<RoutineLog>, now: LocalDateTime): CalMoment {
        val r = m.routine
        val mine = logsOf(r, logs)
        val log = mine.firstOrNull { it.id == m.log?.id }
            ?: mine.filter { it.day == m.day && it.time == m.time }.let { l -> l.firstOrNull { ticked(it.state) } ?: l.firstOrNull() }
        val day = log?.day ?: m.day
        val time = if (log != null) log.time else m.time
        val on = LocalDate.parse(day)
        val today = now.toLocalDate()
        val here = momentsOf(r, on, momentStates(r, on, logs, now), logs, today).firstOrNull { if (log != null) it.log?.id == log.id else it.time == time }
        val state = here?.state ?: log?.state?.takeIf(::ticked) ?: if (on < today) "missed" else "open"
        return m.copy(day = day, time = time, state = state, log = log)
    }

    /** What [m] is without its done or skipped: missed once its time is over, else still to do ("open"). Windows: untickedState. */
    fun untickedState(m: CalMoment, logs: List<RoutineLog>, now: LocalDateTime): String {
        val left = logsOf(m.routine, logs).filter { it.id != m.log?.id }
        return if (momentNow(m.copy(log = null), left, now).state == "missed") "missed" else "open"
    }

    /** [r]'s name in a message, with the moment's [time] when it has several a day: which one was ticked. Windows: momentName. */
    fun momentName(r: Routine, time: String?): String = if (!r.isCount && r.times.size > 1 && time != null) "${r.name} $time" else r.name

    /** The rows of [logs] on [day] ("yyyy-MM-dd"). */
    fun logsOn(day: String, logs: List<RoutineLog>): List<RoutineLog> =
        (logs as? RoutineLogList)?.on(day) ?: logs.filter { it.day == day }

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

    /**
     * The first day after [today] a fixed-moment routine is due again; null for a paused or count
     * routine and one without days. Windows: nextDue.
     */
    fun nextDue(r: Routine, today: LocalDate): LocalDate? {
        if (r.paused || r.isCount) return null
        val tomorrow = today.plusDays(1)
        val from = r.from?.takeIf { r.repeat == "every" }?.let(LocalDate::parse)
        if (from != null) {
            val past = ChronoUnit.DAYS.between(from, tomorrow)
            return if (past <= 0) from else from.plusDays((past + r.every - 1) / r.every * r.every)
        }
        return (0L..6L).map(tomorrow::plusDays).firstOrNull { isDue(r, it) }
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

    /** "HH:MM" [length] minutes after [hhmm], past midnight from 00:00 again: where a planned moment ends. */
    fun endTime(hhmm: String, length: Int): String {
        val m = Math.floorMod(minutes(hhmm) + length, 1440)
        return "%02d:%02d".format(java.util.Locale.ROOT, m / 60, m % 60)
    }

    /**
     * Each moment of [r] on [day] with its state. A log entry goes to the moment with its own time,
     * else to the nearest moment left (the pill of 20:00 planned at 21:00 is not the one of 08:00),
     * one without a time to the first. [logs] are any routines' entries of any day.
     */
    fun momentStates(r: Routine, day: LocalDate, logs: List<RoutineLog>, now: LocalDateTime): List<MomentState> {
        val key = day.toString()
        val left = logsOf(r, logs).filter { it.day == key }.toMutableList()
        // A new routine doesn't start with weeks of missed moments (audit 2026-12-23, round 2).
        val today = now.toLocalDate().toString()
        val moments = if (r.created != null && key < r.created && key < today && left.isEmpty()) emptyList() else momentsOn(r, day)
        fun take(time: String?): RoutineLog? {
            val i = left.indexOfFirst { it.time == time }
            return if (i >= 0) left.removeAt(i) else null
        }
        val picked = moments.map { take(it) }.toMutableList()
        // A second page of a moment ticked on two devices is not another moment's (audit 2026-12-22, round 14).
        fun ticked(l: RoutineLog) = l.state == "done" || l.state == "skipped"
        left.removeAll { l -> ticked(l) && picked.any { it != null && ticked(it) && it.time == l.time } }
        while (left.isNotEmpty()) {
            var best: Triple<Int, RoutineLog, Int>? = null
            moments.forEachIndexed { i, time ->
                if (picked[i] == null) for (l in left) {
                    val at = l.time
                    val far = if (at != null && time != null) kotlin.math.abs(minutes(at) - minutes(time)) else 1440
                    if (best.let { it == null || far < it.third }) best = Triple(i, l, far)
                }
            }
            val (i, l) = best ?: break
            picked[i] = l
            left.remove(l)
        }
        val nowMin = now.hour * 60 + now.minute
        return moments.mapIndexed { i, time ->
            val log = picked[i]
            if (log != null && (log.state == "done" || log.state == "skipped")) return@mapIndexed MomentState(time, log.state, log)
            var late = key < today
            if (key == today && log?.state == "planned") {
                // Planned at its own time (later than the moment, say): late an hour after that time; for the whole day: only after it.
                late = log.time != null && nowMin >= minutes(log.time) + MISSED_AFTER_MIN
            } else if (key == today && time != null) {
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

    /** [r]'s tick circle today ([TickState]): a count routine fills per +1, a fixed one per moment done or skipped. */
    fun tickState(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): TickState {
        if (r.paused) return TickState(0f, false, canTick = false, canSkip = false, count = r.isCount)
        if (r.isCount) {
            val p = countProgress(r, now.toLocalDate(), logs, weekStart)
            return TickState((p.done.toFloat() / p.target.coerceAtLeast(1)).coerceIn(0f, 1f), p.done >= p.target, canTick = true, canSkip = false, count = true)
        }
        val states = momentStates(r, now.toLocalDate(), logs, now)
        if (states.isEmpty()) return TickState(0f, false, canTick = false, canSkip = false, count = false)
        val closed = states.count { it.state == "done" || it.state == "skipped" }
        val left = closed < states.size
        return TickState(closed.toFloat() / states.size, !left, canTick = left, canSkip = left, count = false, skipped = states.all { it.state == "skipped" })
    }

    /** A count routine's progress in the period that holds [day]. */
    fun countProgress(r: Routine, day: LocalDate, logs: List<RoutineLog>, weekStart: Int = 1): CountProgress {
        val (from, to) = periodRange(r.period, day, weekStart)
        val done = logsOf(r, logs).filter { it.state == "done" && it.day >= from && it.day < to }.sumOf { it.count }
        return CountProgress(done, r.count, from, to)
    }

    /** Whether a count routine's period [p] began before the routine was made, its target not reached: nothing was missed. */
    fun beforeCreated(r: Routine, p: CountProgress): Boolean = r.created != null && p.from < r.created && p.done < p.target

    /**
     * The day a count routine's next time is due in the period that holds [now], spread evenly over
     * the period from its start (Wim, 2026-12-17: "2x per week fitness" is not both on Sunday): time
     * k of n (0-based) is due on day floor(k × days / n). Times done and times planned from today on
     * count as covered; null when the period's target is covered. Windows: lib/routines.js countDue.
     */
    fun countDue(r: Routine, logs: List<RoutineLog>, now: LocalDate, weekStart: Int = 1): LocalDate? {
        if (!r.isCount || r.count <= 0) return null
        val p = countProgress(r, now, logs, weekStart)
        val today = now.toString()
        val planned = logsOf(r, logs).count { it.state == "planned" && it.day >= today && it.day >= p.from && it.day < p.to }
        val covered = p.done + planned
        if (covered >= r.count) return null
        val start = LocalDate.parse(p.from)
        val days = ChronoUnit.DAYS.between(start, LocalDate.parse(p.to))
        return start.plusDays(covered * days / r.count)
    }

    /** Whether a count routine's next time is due today or earlier ([countDue]): it then shows under Vandaag. */
    fun countDueNow(r: Routine, logs: List<RoutineLog>, now: LocalDate, weekStart: Int = 1): Boolean =
        countDue(r, logs, now, weekStart)?.let { it <= now } == true

    /**
     * The log entry a +1 adds to (the day's own page of a count routine), or null when there is none yet.
     * Per week or month the page of a planned moment (it has a time) stays one: dragging that moment
     * would take the day's other ones along (audit 2026-12-23, round 9). Windows: dayEntry.
     */
    fun dayEntry(r: Routine, day: LocalDate, logs: List<RoutineLog>): RoutineLog? =
        logsOf(r, logs).firstOrNull { it.day == day.toString() && it.state == "done" && (r.period == "day" || it.time == null) }

    /** How a day went for a fixed-moment routine: none (not due), future, done, partial, skipped, missed or open. */
    fun dayState(r: Routine, day: LocalDate, logs: List<RoutineLog>, now: LocalDateTime): String {
        if (day > now.toLocalDate()) return "future"
        return dayStateOf(momentStates(r, day, logs, now))
    }

    private fun dayStateOf(states: List<MomentState>): String {
        // What was skipped doesn't count: the rest of the day tells how it went.
        val counted = states.filter { it.state != "skipped" }
        return when {
            states.isEmpty() -> "none"
            counted.isEmpty() -> "skipped"
            counted.all { it.state == "done" } -> "done"
            counted.any { it.state == "done" } -> if (counted.any { it.state == "missed" }) "partial" else "open"
            counted.any { it.state == "missed" } -> "missed"
            else -> "open"
        }
    }

    /** The last day something was logged for [r], up to [today]; null without one. */
    private fun lastLogged(r: Routine, logs: List<RoutineLog>, today: LocalDate): LocalDate? =
        logsOf(r, logs).filter { it.state != "planned" && it.day <= today.toString() }.maxOfOrNull { it.day }?.let(LocalDate::parse)

    /** What a routine is counted in: moments of a day, or times per day, week or month. */
    private fun kindOf(repeat: String, period: String) = if (repeat == "count") period else "moments"

    /**
     * [r] as it was on a day, by its past schedules ([Routine.history]). One that was counted another way
     * then (moments, now times per week) is judged by today's schedule, else the streak would mix days
     * and weeks. Paused by an app that didn't keep when: up to its last logged day as if it ran, else
     * pausing would wipe what was done. Windows: lib/routines.js asItWas.
     */
    private fun asItWas(r: Routine, logs: List<RoutineLog>, today: LocalDate): (LocalDate) -> Routine {
        val kind = kindOf(r.repeat, r.period)
        val past = r.history.map { h ->
            h.until to if (kindOf(h.repeat, h.period) == kind) {
                r.copy(repeat = h.repeat, times = h.times, days = h.days, every = h.every, from = h.from, count = h.count, period = h.period, paused = h.paused)
            } else {
                r.copy(paused = h.paused)
            }
        }
        val since = past.lastOrNull()?.first.orEmpty()
        val last = (if (r.paused) lastLogged(r, logs, today) else null)?.toString().orEmpty()
        val ran = r.copy(paused = false)
        return { d ->
            val day = d.toString()
            past.firstOrNull { day < it.first }?.second ?: if (day <= last && day > since) ran else r
        }
    }

    /**
     * The moments of a fixed-moment routine on a day with their states, by the schedule of that day. On a
     * day it changed, the day counts by the old schedule when that was finished (a moment added in the
     * evening isn't missed); on the day it was paused or resumed, or that wasn't a due day yet, nothing
     * counts as missed. Windows: pastStates.
     */
    fun pastStates(r: Routine, logs: List<RoutineLog>, now: LocalDateTime): (LocalDate) -> List<MomentState> {
        val on = asItWas(r, logs, now.toLocalDate())
        val changes = r.history.mapTo(HashSet()) { it.until }
        fun shut(s: MomentState) = s.state == "done" || s.state == "skipped"
        return fun(day: LocalDate): List<MomentState> {
            val then = on(day)
            if (day.toString() !in changes) return if (isDue(then, day)) momentStates(then, day, logs, now) else emptyList()
            val states = momentStates(then, day, logs, now)
            val before = on(day.minusDays(1))
            val old = momentStates(before, day, logs, now)
            if (before.paused || old.isEmpty()) return states.filter { it.state != "missed" }
            if (old.all(::shut)) return old
            // Nothing that day any more: what was ticked off before the change stays.
            return if (then.paused || states.isEmpty()) old.filter(::shut) else states
        }
    }

    /**
     * How the period of a count routine that holds a day went, by its schedules then: [countProgress] with
     * the lowest target it had in a period that is over; none when it was paused in it (nothing was
     * missed). A day on which the schedule changed has the one from before too. Windows: pastPeriod.
     */
    fun pastPeriod(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): (LocalDate) -> PastPeriod {
        val today = now.toLocalDate()
        val on = asItWas(r, logs, today)
        return { day ->
            val p = countProgress(r, day, logs, weekStart)
            val end = minOf(LocalDate.parse(p.to), today.plusDays(1))
            val changed = r.period == "day" && r.history.any { it.until == p.from }
            val then = generateSequence(LocalDate.parse(p.from).minusDays(if (changed) 1 else 0)) { it.plusDays(1) }.takeWhile { it < end }.map(on).toList()
            val target = then.filter { !it.paused }.minOfOrNull { it.count }.takeIf { p.to <= today.toString() } ?: p.target
            PastPeriod(p.copy(target = target), if (p.done >= target) "done" else if (then.any { it.paused }) "none" else "missed")
        }
    }

    /**
     * Due days (count routines: periods) in a row that were fully done, back from today, each by the
     * schedule it had then. Today counts once done and never breaks it, also not with a moment that is
     * late; a skipped or paused day neither breaks nor adds.
     */
    fun streak(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): Int {
        val today = now.toLocalDate()
        var n = 0
        if (r.isCount) {
            val period = pastPeriod(r, logs, now, weekStart)
            val stop = today.minusDays(LOG_DAYS)
            var day = today
            var first = true
            while (first || day >= stop) {
                val p = period(day)
                if (p.state == "done") n += 1 else if (p.state == "missed" && !first) return n
                first = false
                day = LocalDate.parse(p.progress.from).minusDays(1)
            }
            return n
        }
        val states = pastStates(r, logs, now)
        for (i in 0..LOG_DAYS) {
            when (dayStateOf(states(today.minusDays(i)))) {
                "done" -> n += 1
                "none", "skipped" -> Unit
                else -> if (i != 0L) return n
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
            val period = pastPeriod(r, logs, now, weekStart)
            var day = LocalDate.parse(periodRange(r.period, today, weekStart).first).minusDays(1)
            val stop = today.minusDays(days.toLong()).toString()
            while (day.toString() >= stop) {
                val p = period(day)
                if (p.progress.from < stop || beforeCreated(r, p.progress)) break
                if (p.state != "none") total += 1
                if (p.state == "done") done += 1
                day = LocalDate.parse(p.progress.from).minusDays(1)
            }
            return done to total
        }
        val states = pastStates(r, logs, now)
        for (i in 1..days) {
            for (s in states(today.minusDays(i.toLong()))) {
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
        val on = asItWas(r, logs, today)
        val states = pastStates(r, logs, now)
        return (27 downTo 0).map { i ->
            val day = today.minusDays(i.toLong())
            if (r.isCount) {
                val n = logsOf(r, logs).filter { it.state == "done" && it.day == day.toString() }.sumOf { it.count }
                GridDay(day.toString(), if (n <= 0) "none" else if (r.period == "day" && n < on(day).count) "partial" else "done")
            } else {
                GridDay(day.toString(), dayStateOf(states(day)))
            }
        }
    }

    /** A routine's key in the user's order (`routineOrder`): its Notion page id without dashes. */
    private fun orderKey(r: Routine) = r.id.orEmpty().replace("-", "")

    /**
     * The user's own order (Instellingen › Routines › Volgorde, Wim 2026-12-14): the ordered
     * routines first in that order, then the rest by name. Windows: lib/routines.js routineRank.
     */
    fun rank(order: RoutineOrder): Comparator<Routine> {
        val at = HashMap<String, Int>()
        order.routines.forEachIndexed { i, id -> at.putIfAbsent(id.replace("-", ""), i) }
        return compareBy<Routine> { at[orderKey(it)] ?: Int.MAX_VALUE }.thenBy(nameOrder()) { it.name }
    }

    /**
     * Names as the PC sorts them (JavaScript's localeCompare): "apple" before "Zeta", "École" with
     * the E's (audit B5), not by character code.
     */
    private fun nameOrder(): Comparator<Any?> = java.text.Collator.getInstance(java.util.Locale.ROOT)

    /** Category names in the user's order (`routineCatOrder`): ordered ones first, then the rest by name, "" (Geen categorie) always last. */
    fun categoryRank(order: RoutineOrder): Comparator<String> {
        val at = HashMap<String, Int>()
        order.categories.forEachIndexed { i, c -> at.putIfAbsent(c, i) }
        return compareBy<String> { it.isEmpty() }.thenBy { at[it] ?: Int.MAX_VALUE }.thenBy(nameOrder()) { it.lowercase() }.thenBy(nameOrder()) { it }
    }

    /** [routines] in the user's order ([rank]). */
    fun sorted(routines: List<Routine>, order: RoutineOrder): List<Routine> = routines.sortedWith(rank(order))

    /** The ids of [routines] as stored in `routineOrder`. */
    fun orderIds(routines: List<Routine>): List<String> = routines.map(::orderKey)

    /**
     * The routines of the Volgorde page as groups, following the Routines grouping ([byCategory]):
     * per category (in category order, "" last) or one group (category null) with every routine.
     * Paused ones are in it too. Windows: lib/routines.js orderGroups.
     */
    fun orderGroups(routines: List<Routine>, order: RoutineOrder, byCategory: Boolean): List<OrderGroup> {
        val all = sorted(routines, order)
        if (!byCategory) return if (all.isEmpty()) emptyList() else listOf(OrderGroup(null, all))
        val by = all.groupBy { it.category }
        return by.keys.sortedWith(categoryRank(order)).map { OrderGroup(it, by.getValue(it)) }
    }

    /** [groups] with the routine at [from] of group [g] moved to [to] in that group: every routine in the new order, group after group. */
    fun moveInGroups(groups: List<OrderGroup>, g: Int, from: Int, to: Int): List<Routine> =
        groups.flatMapIndexed { i, x -> if (i == g) ListReorder.move(x.routines, from, to) else x.routines }

    /**
     * The Routines tab: today's routines in time order, the count routines per period, the paused
     * ones. Routines at the same time and the other lists follow the user's [order].
     */
    fun overview(routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1, order: RoutineOrder = RoutineOrder()): RoutineOverview {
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
        val rank = rank(order)
        val byRank = compareBy(rank) { it: CountRoutine -> it.routine }
        return RoutineOverview(
            today = today.sortedWith(compareBy<TodayRoutine> { it.states.first().time ?: "99" }.then(compareBy(rank) { it.routine })),
            day = counts.getValue("day").sortedWith(byRank),
            week = counts.getValue("week").sortedWith(byRank),
            month = counts.getValue("month").sortedWith(byRank),
            paused = paused.sortedWith(rank),
        )
    }

    /** The categories of [routines] in the user's [order] (routines without one left out). */
    fun categories(routines: List<Routine>, order: RoutineOrder = RoutineOrder()): List<String> = routines.map { it.category }.filter { it.isNotEmpty() }.distinct().sortedWith(categoryRank(order))

    /** [routines] that the filter [f] shows. */
    fun filter(routines: List<Routine>, f: RoutinesFilter): List<Routine> = routines.filter { it.category !in f.hidden && (f.paused || !it.paused) }

    /**
     * The Routines tab grouped by category ([ov] from [overview]): one section per category in the
     * user's [order], then routines without one, then Gepauzeerd (category null).
     */
    fun categorySections(ov: RoutineOverview, order: RoutineOrder = RoutineOrder()): List<CategorySection> {
        val by = linkedMapOf<String, MutableList<Any>>()
        for (x in ov.today) by.getOrPut(x.routine.category) { mutableListOf() } += x
        for (x in ov.day + ov.week + ov.month) by.getOrPut(x.routine.category) { mutableListOf() } += x
        val cats = by.keys.sortedWith(categoryRank(order))
        val out = cats.map { CategorySection(it, by.getValue(it)) }
        return if (ov.paused.isEmpty()) out else out + CategorySection(null, ov.paused)
    }

    /**
     * Whether nothing is left of [r] in its current period, so the calendar's list leaves it out until
     * the next one (Wim, 2026-12-26), as a finished task: a count routine that met its target, a
     * fixed-moment routine with every moment of today done or skipped. One not due today stays, to
     * plan, under its next date ([nextDue]). Windows: lib/routines.js finishedNow.
     */
    fun finishedNow(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): Boolean {
        if (r.isCount) return countProgress(r, now.toLocalDate(), logs, weekStart).let { it.done >= it.target }
        val states = momentStates(r, now.toLocalDate(), logs, now)
        return states.isNotEmpty() && states.all { it.state == "done" || it.state == "skipped" }
    }

    /**
     * Whether [r] is already planned in its current period (Niet ingepland / Alle beside the
     * calendar): a fixed-moment routine when the calendar shows one of its moments today
     * ([calendarMoments], so "Altijd inplannen" counts), a count routine when a log page Ingepland
     * lies in the period that holds today. Windows: lib/routines.js plannedNow.
     */
    fun plannedNow(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): Boolean {
        if (r.isCount) {
            val (from, to) = periodRange(r.period, now.toLocalDate(), weekStart)
            return logsOf(r, logs).any { it.state == "planned" && it.day >= from && it.day < to }
        }
        return calendarMoments(listOf(r), logs, now.toLocalDate(), now).isNotEmpty()
    }

    /**
     * The routines beside the calendar (bottom sheet / side panel) as sections, following the
     * Routines grouping: per category ([byCategory], in the user's order, "" last) or per period:
     * "today" (due today, by first time, then the weekly and monthly count routines whose next time
     * is due, [countDue]), "day", "week", "month", then "other" (Niet vandaag).
     * Paused routines and empty sections are left out; each section follows the user's [order].
     * Windows: lib/routines.js planSections.
     */
    fun planSections(routines: List<Routine>, logs: List<RoutineLog>, byCategory: Boolean, now: LocalDateTime, weekStart: Int = 1, order: RoutineOrder = RoutineOrder()): List<PlanSection> {
        val active = routines.filter { !it.paused }
        val rank = rank(order)
        if (byCategory) {
            val by = active.groupBy { it.category }
            return by.keys.sortedWith(categoryRank(order)).map { PlanSection("category", it, by.getValue(it).sortedWith(rank)) }
        }
        val ov = overview(active, logs, now, weekStart, order)
        val today = ov.today.map { it.routine.id }.toSet()
        // A weekly or monthly count routine joins "today" on the days its next time is due ([countDue]).
        val dueNow = { c: CountRoutine -> countDueNow(c.routine, logs, now.toLocalDate(), weekStart) }
        return listOf(
            PlanSection("today", null, ov.today.map { it.routine } + (ov.week + ov.month).filter(dueNow).map { it.routine }),
            PlanSection("day", null, ov.day.map { it.routine }),
            PlanSection("week", null, ov.week.filterNot(dueNow).map { it.routine }),
            PlanSection("month", null, ov.month.filterNot(dueNow).map { it.routine }),
            PlanSection("other", null, active.filter { !it.isCount && it.id !in today }.sortedWith(rank)),
        ).filter { it.routines.isNotEmpty() }
    }

    /**
     * The routine moments the calendar shows on [day], by time (no time first): only planned ones
     * (with a Google event, a log page Ingepland, or a counted routine's page with a time) and every
     * moment of an "Altijd inplannen" routine; a moment ticked off from the Routines tab stays out. A page
     * planned on a past day is missed. Paused routines never show. Windows: lib/routines.js
     * calendarMoments.
     */
    fun calendarMoments(routines: List<Routine>, logs: List<RoutineLog>, day: LocalDate, now: LocalDateTime, series: Set<String> = emptySet()): List<CalMoment> {
        val key = day.toString()
        val today = now.toLocalDate().toString()
        val out = mutableListOf<CalMoment>()
        // Only the day's rows matter here: the same answer, without going through the whole log per routine.
        val dayLogs = RoutineLogList.of(logsOn(key, logs))
        for (r in routines) {
            if (r.paused) continue
            val used = mutableSetOf<String>()
            // "Altijd inplannen" in Google ([RoutineEvents]): its repeating events are the moments.
            val always = r.always && r.key !in series
            if (!r.isCount) {
                momentStates(r, day, dayLogs, now).forEachIndexed { i, m ->
                    m.log?.let { used += it.id }
                    if (!(always || m.log?.state == "planned" || m.log?.event != null)) return@forEachIndexed
                    // Planned for the whole day: it stands there, not at the routine's own time.
                    val planned = m.log?.state == "planned" || m.log?.event != null
                    out += CalMoment(if (m.log?.event != null) "rt:${m.log.id}" else "rt:${r.key}:$key:$i", key, r, if (planned) m.log?.time else m.log?.time ?: m.time, m.state, m.log)
                }
            }
            // Planned on a day the routine is not due, or a counted routine planned at a time.
            for (l in logsOf(r, dayLogs)) {
                if (l.day != key || l.id in used) continue
                if (l.state != "planned" && l.event == null && !(r.isCount && l.time != null)) continue
                if (r.isCount && r.period == "day" && l.state != "planned" && l.event == null) continue
                val state = if (l.state == "planned" && key < today) "missed" else l.state
                out += CalMoment("rt:${l.id}", key, r, l.time, state, l)
            }
        }
        return out.sortedWith(compareBy<CalMoment> { it.time.orEmpty() }.thenBy { it.routine.name })
    }

    /**
     * What Opslaan does with a routine's Planning card, which holds every moment planned from today
     * (Wim, 2026-12-14: an "X keer per …" routine is planned more than once). [start]: the rows the
     * card showed; [rows]: its rows now. A moment whose row is gone or has no day leaves the
     * calendar, a changed one moves, an added row with a day is planned; busy or free only counts for
     * a moment with a time. Windows: planChanges.
     */
    fun planChanges(start: List<RoutinePlanRow>, rows: List<RoutinePlanRow>): List<RoutinePlanChange> {
        fun same(a: RoutinePlanRow, b: RoutinePlanRow) = a.plan == b.plan && (b.plan.start == null || a.free == b.free)
        val out = mutableListOf<RoutinePlanChange>()
        for (s in start) {
            val m = s.m ?: continue
            val e = rows.firstOrNull { it.m?.id == m.id }
            when {
                e == null || e.plan.day == null -> out += RoutinePlanChange("unplan", m)
                !same(s, e) -> out += RoutinePlanChange("move", m, e.plan, e.free)
            }
        }
        rows.filter { it.m == null && it.plan.day != null }.forEach { out += RoutinePlanChange("plan", null, it.plan, it.free) }
        return out
    }

    /**
     * Wissen on row [i] of a routine's Planning card (Wim, 2026-12-16: fields are cleared in their
     * picker, no cross or bin beside them): with several rows the row goes, the only row is
     * emptied (Niet ingepland). Either way Opslaan takes its moment out of the calendar. Windows: clearPlanRow.
     */
    fun clearPlanRow(rows: List<RoutinePlanRow>, i: Int): List<RoutinePlanRow> =
        if (rows.size > 1) rows.filterIndexed { j, _ -> j != i }
        else rows.mapIndexed { j, r -> if (j == i) r.copy(plan = PlanFields(null, null, null)) else r }


    /**
     * The moments of [r] planned from [today] on (log pages Ingepland), soonest first, at most [max]:
     * the list in a routine's planning card, each with Uit de kalender. Windows: plannedAhead.
     */
    fun plannedAhead(r: Routine, logs: List<RoutineLog>, today: LocalDate, max: Int = 5): List<CalMoment> {
        val from = today.toString()
        return logsOf(r, logs).filter { it.state == "planned" && it.day >= from }
            .sortedWith(compareBy<RoutineLog> { it.day }.thenBy { it.time.orEmpty() })
            .take(max)
            .map { CalMoment("rt:${it.id}", it.day, r, it.time, "planned", it) }
    }

    /**
     * The planned moment +1 on a counted routine is about: the one its screen was opened from
     * ([moment], not of a later day), else today's first; of a routine counted per day only one whose
     * time has come, as the others are still to do. Null: none, it is one more today. Windows: countedMoment.
     */
    fun countedMoment(r: Routine, moment: CalMoment?, logs: List<RoutineLog>, now: LocalDateTime): CalMoment? {
        val today = now.toLocalDate().toString()
        val time = "%02d:%02d".format(java.util.Locale.ROOT, now.hour, now.minute)
        val planned = logsOf(r, logs).filter { it.state == "planned" && it.day <= today }
        val l = planned.firstOrNull { it.id == moment?.log?.id }
            ?: planned.filter { it.day == today && (r.period != "day" || it.time == null || it.time <= time) }.minByOrNull { it.time.orEmpty() }
            ?: return null
        return CalMoment("rt:${l.id}", l.day, r, l.time, "planned", l)
    }

    /**
     * What a widget row opens: routine [r] ("routine:<id>"), with [m] at that moment in the
     * calendar ("routine:<id>/<day>/<time>", no time: the whole day), as a task row opens its task.
     */
    fun openTarget(r: Routine, m: CalMoment? = null): String =
        "routine:" + r.id.orEmpty() + (m?.let { "/" + it.day + "/" + it.time.orEmpty() } ?: "")

    /** The routine id and moment of an [openTarget] (what follows "routine:"): the moment as it is in the calendar now, if it still is. */
    fun fromTarget(rest: String, routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, series: Set<String> = emptySet()): Pair<Routine, CalMoment?>? {
        val parts = rest.split('/')
        val r = routines.firstOrNull { it.id == parts[0] } ?: return null
        val day = parts.getOrNull(1)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return r to null
        val time = parts.getOrNull(2)?.ifEmpty { null }
        return r to calendarMoments(listOf(r), logs, day, now, series).firstOrNull { it.time == time }
    }

    /**
     * "Blijven herinneren": again every [KEEP_EVERY_MIN] minutes for the rest of the day, until the
     * routine's next open or planned moment that day takes over (Wim, 2026-12-14).
     */
    const val KEEP_EVERY_MIN = 30

    /** A routine reminder: at [at] (ms) for the moment at [time] on [day]; [count]: a count routine that is behind, [left] still to go. */
    data class Due(val id: String, val at: Long, val routine: Routine, val day: String, val time: String, val count: Boolean = false, val left: Int = 0, val supply: Boolean = false)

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
     * another time or day); with "Blijven herinneren" again every [KEEP_EVERY_MIN] minutes for the
     * rest of the day, until its next open or planned moment. Paused routines and routines without "Herinneren" never remind. A
     * count routine reminds once (id ending ":c") on the last day of its period when it is behind
     * ([countBehind]). A low supply ([supplyLow]) reminds once a day (id ending ":s"), also without
     * "Herinneren". Windows: lib/routines.js routineReminders.
     */
    fun reminders(routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, zone: ZoneId, horizonMs: Long = 24 * 3600_000L, weekStart: Int = 1): List<Due> {
        val start = now.atZone(zone).toInstant().toEpochMilli()
        val end = start + horizonMs
        val out = mutableListOf<Due>()
        var day = now.toLocalDate()
        while (day.atStartOfDay(zone).toInstant().toEpochMilli() < end) {
            val key = day.toString()
            for (r in routines) {
                if (r.paused) continue
                // A low supply: once a day, at the routine's first time (else SUPPLY_REMIND_AT), id ending ":s".
                if (supplyLow(r)) {
                    val time = r.times.firstOrNull()?.takeIf { !r.isCount } ?: SUPPLY_REMIND_AT
                    val at = day.atTime(minutes(time) / 60, minutes(time) % 60).atZone(zone).toInstant().toEpochMilli()
                    if (at in start until end) out += Due("rt:${r.key}:$key:$time:s", at, r, key, time, supply = true)
                }
                if (!r.remind) continue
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
                // With Blijven herinneren a moment keeps reminding for the rest of the day until it is done
                // or skipped (Wim, 2026-12-14), also once it counts as missed (an hour after its time): else
                // the repeats stopped after an hour, as soon as the reminders were planned again. Windows: the same.
                val today = day == now.toLocalDate()
                val open = times.filter { it.value == "open" || it.value == "planned" || (r.keep && today && it.value == "missed") }.keys.sorted()
                val midnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                open.forEachIndexed { i, time ->
                    val base = day.atTime(minutes(time) / 60, minutes(time) % 60).atZone(zone).toInstant().toEpochMilli()
                    val stop = open.getOrNull(i + 1)?.let { day.atTime(minutes(it) / 60, minutes(it) % 60).atZone(zone).toInstant().toEpochMilli() } ?: midnight
                    var k = 0
                    var at = base
                    while (k == 0 || (r.keep && at < stop)) {
                        if (at in start until end) out += Due("rt:${r.key}:$key:$time:$k", at, r, key, time)
                        k++
                        at = base + k * KEEP_EVERY_MIN * 60_000L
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
     * The Routines widget's and the watch's rows in the Routines tab's sections (Wim, 2026-12-17:
     * headings as Taken's): "today" (in time order), then the counted ones of "day", "week" and
     * "month"; in each the ones with something left first. Empty sections are left out.
     */
    fun widgetSections(o: RoutineOverview): List<Pair<String, List<WidgetRoutine>>> {
        fun open(rows: List<WidgetRoutine>) = rows.filter { !it.finished } + rows.filter { it.finished }
        fun counts(list: List<CountRoutine>) = open(list.map { c -> WidgetRoutine(c.routine, count = c.progress, finished = c.progress.done >= c.progress.target) })
        return listOf(
            "today" to open(o.today.map { t -> WidgetRoutine(t.routine, t.states, finished = t.states.all { it.state == "done" || it.state == "skipped" }) }),
            "day" to counts(o.day),
            "week" to counts(o.week),
            "month" to counts(o.month),
        ).filter { it.second.isNotEmpty() }
    }

    /**
     * A row's second line where room is short (the watch): as [rowDetail] with one moment or a
     * counted one; with several moments the time of the one a tick is about ([nextMoment]) and how many are done or skipped
     * ("20:00 · 1 van 3"), only the count once none is left.
     */
    fun rowLine(row: WidgetRoutine, today: String, now: LocalDateTime, progress: (Int, Int) -> String): String {
        if (row.count != null || row.states.size <= 1) return rowDetail(row, today, progress)
        val settled = row.states.count { it.state == "done" || it.state == "skipped" }
        val count = progress(settled, row.states.size)
        val next = nextMoment(row.states, now) ?: return count
        return (next.time ?: today) + " · " + count
    }

    /**
     * A widget or watch row's second line: today's moments as "✓ 08:00  20:00" (✕ skipped; [today]
     * for a moment without a time), a counted one as [progress] ("1 van 3"). A missed moment has no
     * mark: the line is drawn in the error colour ([rowLate]), as an overdue task's date (Wim, 2026-12-14).
     */
    fun rowDetail(row: WidgetRoutine, today: String, progress: (Int, Int) -> String): String =
        row.count?.let { progress(it.done, it.target) } ?: row.states.joinToString("  ") { m ->
            val mark = when (m.state) { "done" -> "✓ "; "skipped" -> "✕ "; else -> "" }
            mark + (m.time ?: today)
        }

    /** Whether a widget or watch row has a missed moment today: its second line is in the error colour. */
    fun rowLate(row: WidgetRoutine): Boolean = row.count == null && !row.finished && row.states.any { it.state == "missed" }

    /**
     * Whether a planned moment in the calendar is drawn lighter: done or skipped. A missed one looks as one
     * to come: it is no overdue item, never in red (Wim, 2026-12-20), and nothing fades for being past
     * (Wim, 2026-12-29). Windows: calendarSettled in lib/routines.js.
     */
    fun calendarSettled(state: String): Boolean = state == "done" || state == "skipped"

    /** The moment a tick of [r] at [now] is about ([nextMoment] of today); null for a counted one or when all are done. */
    fun nextToday(r: Routine, logs: List<RoutineLog>, now: LocalDateTime): MomentState? =
        if (r.isCount) null else nextMoment(momentStates(r, now.toLocalDate(), logs, now), now)

    /**
     * The moment of today a tick-off [now] is about, or null when all are done: the one whose time
     * has come (or without a time), else one that comes within [MISSED_AFTER_MIN], else the last one
     * missed (the pill of 08:00 ticked at 09:10 is not the one of 20:00), else one planned for the whole
     * day, else the first still to come. A planned moment counts at its time in the calendar. Windows: nextMoment.
     */
    fun nextMoment(states: List<MomentState>, now: LocalDateTime): MomentState? {
        fun at(s: MomentState): Int = (s.log?.time?.takeIf { s.state == "planned" } ?: s.time)?.let { minutes(it) } ?: 0
        val (whole, timed) = states.filter { it.state == "open" || it.state == "planned" }.partition { it.time != null && it.state == "planned" && it.log?.time == null }
        val first = timed.minByOrNull { at(it) }
        if (first != null && at(first) <= now.hour * 60 + now.minute + MISSED_AFTER_MIN) return first
        return states.lastOrNull { it.state == "missed" } ?: whole.firstOrNull() ?: first
    }

    /** Whether the moment at [time] among [states] is done or skipped already. */
    fun closed(states: List<MomentState>, time: String?): Boolean = states.any { it.time == time && (it.state == "done" || it.state == "skipped") }

    /**
     * How a reminder's moment ([time] on [day]) of [r] stands now, by the time it reminds at: a moment
     * planned at another time or day reminds at that one. Null: no such moment (any more).
     * Windows: reminderState.
     */
    fun reminderState(r: Routine, day: LocalDate, time: String?, logs: List<RoutineLog>, now: LocalDateTime): String? =
        momentStates(r, day, logs, now).firstOrNull { (it.log?.time ?: it.time) == time }?.state
            ?: calendarMoments(listOf(r), logs, day, now).firstOrNull { it.time == time }?.state

    /** The time a new routine's form starts with. */
    const val FIRST_TIME = "08:00"

    /** [r] with another "Herhalen": the form's first time ([FIRST_TIME]) is no reminder time of a counted routine. Windows: withRepeat. */
    fun withRepeat(r: Routine, repeat: String): Routine = r.copy(
        repeat = repeat,
        days = if (repeat == "days" && r.days.isEmpty()) listOf(1, 2, 3, 4, 5) else r.days,
        times = when {
            repeat == "count" && !r.isCount && r.times == listOf(FIRST_TIME) -> emptyList()
            repeat != "count" && r.isCount && r.times.isEmpty() -> listOf(FIRST_TIME)
            else -> r.times
        },
    )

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
            cats = RoutineEvents.decodeCats(o.o("cats")),
        )
        // Without databases the category settings stay (the last routine source went).
        return if (c.db == null && c.log == null && c.cats.isEmpty()) null else c
    }

    /** The settings' `routines` object (null removes it). */
    fun encodeConf(c: RoutinesConf?): JsonElement = if (c == null || (c.db == null && c.log == null && c.cats.isEmpty())) JsonNull else JsonObject(
        mapOf(
            "acct" to JsonPrimitive(c.acct),
            "db" to (c.db?.let(::JsonPrimitive) ?: JsonNull),
            "log" to (c.log?.let(::JsonPrimitive) ?: JsonNull),
            "dbTitle" to JsonPrimitive(c.dbTitle),
            "logTitle" to JsonPrimitive(c.logTitle),
            "cats" to RoutineEvents.encodeCats(c.cats),
        ),
    )
}

/**
 * A routine log with an index per routine and per day, built once: the rules ([Routines.logsOf],
 * [Routines.logsOn]) look up a routine's or a day's rows instead of going through the whole log
 * (thousands of rows) for every routine, row and day. Equal to any list with the same rows.
 */
class RoutineLogList private constructor(private val items: List<RoutineLog>) : List<RoutineLog> by items {
    private val byRoutine: Map<String, List<RoutineLog>> by lazy { items.groupBy { key(it.routine) } }
    private val byDay: Map<String, List<RoutineLog>> by lazy { items.groupBy { it.day } }

    /** The rows of the routine with id [routineId]. */
    fun of(routineId: String?): List<RoutineLog> = byRoutine[key(routineId)].orEmpty()

    /** The rows on [day]. */
    fun on(day: String): List<RoutineLog> = byDay[day].orEmpty()

    override fun equals(other: Any?): Boolean = other === this || items == other
    override fun hashCode(): Int = items.hashCode()
    override fun toString(): String = items.toString()

    companion object {
        fun of(items: List<RoutineLog>): RoutineLogList = items as? RoutineLogList ?: RoutineLogList(items)

        private fun key(id: String?): String = id.orEmpty().replace("-", "")
    }
}
