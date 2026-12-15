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
    /**
     * The routine's project: the name in its Notion `Project` column ("" before it has one). Its
     * project is the one with that name, trimmed and case-insensitive ([Routines.projectOf]).
     */
    val project: String = "",
    /** Its supply (Voorraad); null when it keeps none. */
    val supply: Supply? = null,
    /** How long a planned moment lasts (minutes); null: its project's ([Routines.minutesOf]). */
    val minutes: Int? = null,
) {
    val isCount: Boolean get() = repeat == "count"

    /** The id the log's relation uses (without dashes). */
    val key: String get() = id.orEmpty().replace("-", "")
}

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
    /** A timed Ingepland page's length in minutes (its date's end, redesign step 3); null without an end. */
    val minutes: Int? = null,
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
    /** The routines database has the column Project. */
    val project: Boolean = false,
    val supply: Boolean = false,
    val minutes: Boolean = false,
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
/**
 * The Routines filter (docs/planner-spec.md, "Routines", "Filter"), kept on this device: the
 * projects left out (their ids; "" = a routine whose project is unknown) and whether paused routines
 * show. Windows: normalizeRoutinesFilter.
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

/**
 * A section of the Routines tab grouped by project: [project] the project's name as the routines
 * hold it ("" for an unknown one), null for Gepauzeerd; each item a [TodayRoutine], [CountRoutine] or paused [Routine].
 */
data class ProjectSection(val project: String?, val items: List<Any>)

/** A section of the routines beside the calendar: [kind] "project" (with [project], a name), "today", "day", "week", "month" or "other". */
data class PlanSection(val kind: String, val project: String?, val routines: List<Routine>)

/** A group of a Volgorde list: the routines of one project (its name), or all of them (project null). */
data class OrderGroup(val project: String?, val routines: List<Routine>)

/**
 * The user's order of the routines (synced settings `routineOrder`: routine ids without dashes) and
 * of their projects: the project names in the project order (redesign step 3: routines sort by
 * project order, then `routineOrder` within the project).
 */
data class RoutineOrder(val routines: List<String> = emptyList(), val projects: List<String> = emptyList()) {
    companion object {
        fun of(s: PlannerSettings) = RoutineOrder(s.routineOrder, s.projects.map { it.name })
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

/** A row of a routine's Planning card: the planned moment it shows ([m] null for a row added with Moment toevoegen) and its planning. */
data class RoutinePlanRow(val key: String, val m: CalMoment?, val plan: PlanFields)

/** What Opslaan does for one row ([Routines.planChanges]): [op] "unplan", "move" or "plan". */
data class RoutinePlanChange(val op: String, val m: CalMoment?, val plan: PlanFields? = null)

/**
 * The routines and log databases (synced settings key `routines`, spec section 3). [raw] keeps the
 * object as read, so keys of other apps (and `cats` until the one-time move ends) survive a save.
 */
data class RoutinesConf(
    val acct: String = "0",
    val db: String? = null,
    val log: String? = null,
    val dbTitle: String = "",
    val logTitle: String = "",
    val raw: JsonObject = JsonObject(emptyMap()),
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

    private val TIME = Regex("(\\d{1,2})[:.h](\\d{2})")
    private val YMD = Regex("^\\d{4}-\\d{2}-\\d{2}$")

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
            project = r.project.replace(',', ' ').trim().take(100),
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
    fun fromPage(page: JsonObject, v: RoutineVocab = vocabOf(false, page)): Routine {
        val p = page.o("properties")
        val c = v.props
        fun text(name: String) = plain(p.o(name).a("rich_text"))
        val days = p.o(c.days).a("multi_select").map { RoutineNames.dayNumber((it as? JsonObject).s("name")) }.filter { it > 0 }
        return normalize(
            Routine(
                id = page.s("id"),
                url = page.s("url").orEmpty(),
                name = plain(p.o(c.name).a("title")),
                icon = text(c.icon),
                times = parseTimes(text(c.times)),
                repeat = RoutineNames.optionKey({ it.repeat }, p.o(c.repeat).o("select").s("name"), "daily"),
                days = days,
                every = p.o(c.every).i("number") ?: 2,
                from = p.o(c.from).o("date").s("start")?.take(10),
                count = p.o(c.count).i("number") ?: 1,
                period = RoutineNames.optionKey({ it.period }, p.o(c.period).o("select").s("name"), "day"),
                always = p.o(c.always).b("checkbox") ?: false,
                remind = if (p.o(c.remind) != null) p.o(c.remind).b("checkbox") ?: false else true,
                keep = p.o(c.keep).b("checkbox") ?: false,
                paused = p.o(c.paused).b("checkbox") ?: false,
                hc = HealthLinks.parse(text(c.hc)),
                // Before the one-time move the column is still the old Categorie, in any language.
                project = (p.o(c.project) ?: RoutineNames.OLD_CATEGORY.firstNotNullOfOrNull { p.o(it) }).o("select").s("name").orEmpty(),
                supply = if (p?.containsKey(c.stock) == true) {
                    p.o(c.stock).d("number")?.let { stock ->
                        Supply(stock, text(c.unit), p.o(c.per).d("number") ?: 1.0, p.o(c.pack).d("number"), p.o(c.warnLeft).d("number"), p.o(c.warnDays).d("number")?.toInt())
                    }
                } else {
                    null
                },
                minutes = p.o(c.minutes).d("number")?.let { Math.round(it).toInt() },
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

    /** Whether a routine page's database has the column Project. */
    fun hasProjectColumn(page: JsonObject, v: RoutineVocab = NL): Boolean = page.o("properties")?.containsKey(v.props.project) == true

    private fun rt(s: String): JsonObject = jsonOf("rich_text" to if (s.isEmpty()) emptyList<Any>() else listOf(mapOf("type" to "text", "text" to mapOf("content" to s))))

    private fun title(s: String): JsonObject = jsonOf("title" to listOf(mapOf("type" to "text", "text" to mapOf("content" to s))))

    private fun select(name: String?): JsonObject = jsonOf("select" to name?.let { mapOf("name" to it) })

    /**
     * A routine's Notion properties (for a new page or an update). [hcColumn]: the database has the
     * column "Health Connect" (without it the link is left out, so a database without one still works).
     */
    fun props(routine: Routine, hcColumn: Boolean = false, v: RoutineVocab = NL, projectColumn: Boolean = false, supplyColumns: Boolean = false, minutesColumn: Boolean = false): JsonObject {
        val r = normalize(routine)
        val c = v.props
        return JsonObject(
            (if (supplyColumns) supplyProps(r.supply, v) else emptyMap()) +
                (if (minutesColumn) mapOf(c.minutes to jsonOf("number" to r.minutes)) else emptyMap()) +
                (if (hcColumn) mapOf(c.hc to rt(HealthLinks.format(r.hc))) else emptyMap()) +
                (if (projectColumn) mapOf(c.project to select(r.project.ifEmpty { null })) else emptyMap()) + mapOf(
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
                c.project to jsonOf("select" to options(emptyList())),
                c.minutes to jsonOf("number" to emptyMap<String, Any>()),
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
        val optional = if (log) setOf(v.log.hc) else setOf(v.props.hc, v.props.project) + v.props.supply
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
        // A timed page's end (an Ingepland page since step 3): its length.
        val end = p.o(c.moment).o("date").s("end")
        val minutes = if (time == null || end.isNullOrEmpty()) null else runCatching {
            java.time.Duration.between(java.time.OffsetDateTime.parse(start), java.time.OffsetDateTime.parse(end)).toMinutes().toInt()
        }.getOrNull()?.takeIf { it > 0 }
        return RoutineLog(
            id = page.s("id") ?: return null,
            routine = routine.replace("-", ""),
            day = start.take(10),
            time = time,
            state = RoutineNames.optionKey({ it.state }, p.o(c.status).o("select").s("name"), "done"),
            count = (p.o(c.count).i("number") ?: 1).coerceIn(0, 999),
            minutes = minutes,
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
        // A timed Ingepland page holds its end too (redesign step 3), an Overgeslagen one keeps it; Gedaan has none.
        val end = if (entry.time != null && entry.minutes != null) {
            java.time.LocalDateTime.parse("${entry.day}T${entry.time}:00").plusMinutes(entry.minutes.toLong()).let { "%sT%02d:%02d:00%s".format(it.toLocalDate(), it.hour, it.minute, offset) }
        } else {
            null
        }
        return JsonObject(
            // A tick from Health Connect is named after what counted ("Hardlopen, 32 min").
            (if (entry.hc.isNotEmpty()) mapOf(c.hc to rt(HealthLinks.formatIds(entry.hc))) else emptyMap()) + mapOf(
                c.name to title(entry.label.takeIf { entry.hc.isNotEmpty() && it.isNotEmpty() } ?: routine.name),
                c.routine to jsonOf("relation" to listOf(mapOf("id" to routine.id))),
                c.moment to jsonOf("date" to mapOf("start" to start, "end" to end)),
                c.status to select(v.state[entry.state] ?: v.state["done"]),
                c.count to jsonOf("number" to entry.count),
            ),
        )
    }

    /** The log query's filter from [fromDay] on. */
    fun logFilter(fromDay: String, v: RoutineVocab = NL): JsonElement = jsonOf("property" to v.log.moment, "date" to mapOf("on_or_after" to fromDay))

    /** The log query's order: newest first. */
    fun logSorts(v: RoutineVocab = NL): JsonElement = JsonArray(listOf(jsonOf("property" to v.log.moment, "direction" to "descending")))

    /** The filter for every log page of one routine (to delete its history). */
    fun routineLogFilter(routineId: String, v: RoutineVocab = NL): JsonElement = jsonOf("property" to v.log.routine, "relation" to mapOf("contains" to routineId))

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

    /** A routine's key in the user's order (`routineOrder`): its Notion page id without dashes. */
    private fun orderKey(r: Routine) = r.id.orEmpty().replace("-", "")

    /**
     * Whether the routine form can save [r]: a name, a project (required since step 3: every
     * routine has one), days for "Bepaalde dagen" and a valid supply.
     */
    fun valid(r: Routine): Boolean =
        r.name.isNotBlank() && r.project.isNotBlank() && (r.repeat != "days" || r.days.isNotEmpty()) && (r.supply == null || r.supply.stock.isFinite())

    /** A routine's page id as a key (without dashes, lowercase): in `routineOrder` and a block's lines. */
    fun pageKey(id: String?): String = id.orEmpty().replace("-", "").lowercase()

    /**
     * Ticking off uses up the period's plan (docs/redesign/step3.md section 1): the Ingepland page of
     * [r] that a Gedaan or +1 at [now] turns into Gedaan, or null when there is none (then a new
     * Gedaan page is made). Today's earliest one first, else the earliest of the current period: a
     * count routine's day, week or month ([weekStart]); a fixed-moment routine's period is the day.
     * A whole-day page counts as the start of its day. Windows: lib/routines.js planToUseUp.
     */
    fun planToUseUp(r: Routine, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int = 1): RoutineLog? {
        val (from, to) = periodRange(if (r.isCount) r.period else "day", now.toLocalDate(), weekStart)
        val today = now.toLocalDate().toString()
        val planned = logs.filter { sameId(it.routine, r.id) && it.state == "planned" && it.day >= from && it.day < to }
            .sortedWith(compareBy<RoutineLog> { it.day }.thenBy { it.time.orEmpty() })
        return planned.firstOrNull { it.day == today } ?: planned.firstOrNull()
    }

    /**
     * The pages Ingepland that follow a block moved from [oldStart] (redesign step 3, "Routines in a
     * block"): timed ones of the routines [ids] (the block's lines) that started at the block's old start.
     */
    fun followBlock(logs: List<RoutineLog>, ids: Collection<String>, oldStart: Long, zone: ZoneId): List<RoutineLog> {
        val keys = ids.map(::pageKey).toSet()
        return logs.filter { l ->
            l.state == "planned" && l.time != null && pageKey(l.routine) in keys &&
                Dates.at(LocalDate.parse(l.day), minutes(l.time), zone) == oldStart
        }
    }

    /** A project name as routines match it: trimmed, case-insensitive. */
    fun nameKey(name: String?): String = name.orEmpty().trim().lowercase()

    /** [r]'s project: the one named as its `Project` value (trimmed, case-insensitive); null when none is. */
    fun projectOf(r: Routine, projects: List<Project>): Project? {
        val k = nameKey(r.project)
        if (k.isEmpty()) return null
        return projects.firstOrNull { nameKey(it.name) == k }
    }

    /** The id of [r]'s project, "" when it has none (the project filter's key). */
    fun projectIdOf(r: Routine, projects: List<Project>): String = projectOf(r, projects)?.id.orEmpty()

    /** A routine's colour: its project's ("#rrggbb"), null without one. */
    fun colorOf(r: Routine, projects: List<Project>): String? = projectOf(r, projects)?.color

    /** How long a routine moment lasts when nothing else says (minutes). */
    const val DEFAULT_MIN = 15

    /** A routine moment's length: the routine's own Duur, else its project's `routineMinutes`, else [DEFAULT_MIN]. */
    fun minutesOf(r: Routine?, projects: List<Project>): Int =
        r?.minutes ?: r?.let { projectOf(it, projects)?.routineMinutes } ?: DEFAULT_MIN

    /** The routines of [project] (by name, trimmed and case-insensitive). */
    fun ofProject(routines: List<Routine>, project: Project): List<Routine> = routines.filter { nameKey(it.project) == nameKey(project.name) }

    /**
     * The user's own order (redesign step 3): by project, in the project order (routines without a
     * known project last), then the ordered routines in `routineOrder`, then the rest by name.
     * Windows: lib/routines.js routineRank.
     */
    fun rank(order: RoutineOrder): Comparator<Routine> {
        val at = HashMap<String, Int>()
        order.routines.forEachIndexed { i, id -> at.putIfAbsent(id.replace("-", ""), i) }
        // By the name as routines match it, so "Werk" and "werk " are one project here too.
        return compareBy(projectRank(order)) { it: Routine -> nameKey(it.project) }.thenBy { at[orderKey(it)] ?: Int.MAX_VALUE }.thenBy(nameOrder()) { it.name }
    }

    /**
     * Names as the PC sorts them (JavaScript's localeCompare): "apple" before "Zeta", "École" with
     * the E's (audit B5), not by character code.
     */
    private fun nameOrder(): Comparator<Any?> = java.text.Collator.getInstance(java.util.Locale.ROOT)

    /**
     * Project names as routines hold them, in the project order: the projects' names first in that
     * order (trimmed, case-insensitive), then unknown names by name, "" always last.
     */
    fun projectRank(order: RoutineOrder): Comparator<String> {
        val at = HashMap<String, Int>()
        order.projects.forEachIndexed { i, c -> at.putIfAbsent(nameKey(c), i) }
        return compareBy<String> { it.isBlank() }.thenBy { at[nameKey(it)] ?: Int.MAX_VALUE }.thenBy(nameOrder()) { it.lowercase() }.thenBy(nameOrder()) { it }
    }

    /** [routines] in the user's order ([rank]). */
    fun sorted(routines: List<Routine>, order: RoutineOrder): List<Routine> = routines.sortedWith(rank(order))

    /** The ids of [routines] as stored in `routineOrder`. */
    fun orderIds(routines: List<Routine>): List<String> = routines.map(::orderKey)

    /**
     * `routineOrder` after the routine at [from] of [ofProject] (one project's routines in their order)
     * moves to [to] (a project's settings › Routines › Volgorde): every routine in its order, the
     * project's in the new one. Windows: lib/routines.js reorderInProject.
     */
    fun reorderInProject(all: List<Routine>, ofProject: List<Routine>, from: Int, to: Int, order: RoutineOrder): List<String> {
        val moved = ListReorder.move(ofProject, from, to)
        val keys = ofProject.map(::orderKey).toSet()
        val rest = sorted(all, order).filter { orderKey(it) !in keys }
        return orderIds(rest + moved).let { ids -> sorted(all, RoutineOrder(ids, order.projects)).map(::orderKey) }
    }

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

    /** The projects that have routines, in the project order: the ones a project filter offers. */
    fun projectsWithRoutines(routines: List<Routine>, projects: List<Project>): List<Project> =
        projects.filter { p -> routines.any { nameKey(it.project) == nameKey(p.name) } }

    /** Whether some of [routines] have no known project (the project filter then offers "" too). */
    fun anyWithoutProject(routines: List<Routine>, projects: List<Project>): Boolean = routines.any { projectOf(it, projects) == null }

    /** [routines] that the filter [f] shows (its hidden projects by id, "" for an unknown one). */
    fun filter(routines: List<Routine>, f: RoutinesFilter, projects: List<Project>): List<Routine> =
        routines.filter { projectIdOf(it, projects) !in f.hidden && (f.paused || !it.paused) }

    /** One name per project as a section key: the project's own name, "" for an unknown one. */
    private fun sectionKey(r: Routine, projects: List<Project>): String = projectOf(r, projects)?.name ?: ""

    /**
     * The Routines tab grouped by project ([ov] from [overview]): one section per project in the
     * project order, then routines without a known project (""), then Gepauzeerd (null).
     */
    fun projectSections(ov: RoutineOverview, projects: List<Project>, order: RoutineOrder = RoutineOrder()): List<ProjectSection> {
        val by = linkedMapOf<String, MutableList<Any>>()
        for (x in ov.today) by.getOrPut(sectionKey(x.routine, projects)) { mutableListOf() } += x
        for (x in ov.day + ov.week + ov.month) by.getOrPut(sectionKey(x.routine, projects)) { mutableListOf() } += x
        val out = by.keys.sortedWith(projectRank(order)).map { ProjectSection(it, by.getValue(it)) }
        return if (ov.paused.isEmpty()) out else out + ProjectSection(null, ov.paused)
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
            return logs.any { sameId(it.routine, r.id) && it.state == "planned" && it.day >= from && it.day < to }
        }
        return calendarMoments(listOf(r), logs, now.toLocalDate(), now).isNotEmpty()
    }

    /**
     * The routines beside the calendar (bottom sheet / side panel) as sections, following the
     * Routines grouping: per project ([byProject], in the project order, "" last) or per period:
     * "today" (due today, by first time), "day", "week", "month", then "other" (Niet vandaag).
     * Paused routines and empty sections are left out; each section follows the user's [order].
     * Windows: lib/routines.js planSections.
     */
    fun planSections(routines: List<Routine>, logs: List<RoutineLog>, byProject: Boolean, now: LocalDateTime, weekStart: Int = 1, order: RoutineOrder = RoutineOrder(), projects: List<Project> = emptyList()): List<PlanSection> {
        val active = routines.filter { !it.paused }
        val rank = rank(order)
        if (byProject) {
            val by = active.groupBy { sectionKey(it, projects) }
            return by.keys.sortedWith(projectRank(order)).map { PlanSection("project", it, by.getValue(it).sortedWith(rank)) }
        }
        val ov = overview(active, logs, now, weekStart, order)
        val today = ov.today.map { it.routine.id }.toSet()
        return listOf(
            PlanSection("today", null, ov.today.map { it.routine }),
            PlanSection("day", null, ov.day.map { it.routine }),
            PlanSection("week", null, ov.week.map { it.routine }),
            PlanSection("month", null, ov.month.map { it.routine }),
            PlanSection("other", null, active.filter { !it.isCount && it.id !in today }.sortedWith(rank)),
        ).filter { it.routines.isNotEmpty() }
    }

    /**
     * The routine moments the calendar shows on [day], by time (no time first): only planned ones
     * (a log page Ingepland, or at a time that is not one of the routine's own) and every moment of an "Altijd inplannen" routine, computed for every due
     * day (redesign step 3: never stored); a moment ticked off from the Routines tab stays out. A
     * moment planned on a past day is missed. Paused routines never show. Windows: lib/routines.js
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
     * What Opslaan does with a routine's Planning card, which holds every moment planned from today
     * (Wim, 2026-12-14: an "X keer per …" routine is planned more than once). [start]: the rows the
     * card showed; [rows]: its rows now. A moment whose row is gone or has no day leaves the
     * calendar, a changed one moves, an added row with a day is planned. Windows: planChanges.
     */
    fun planChanges(start: List<RoutinePlanRow>, rows: List<RoutinePlanRow>): List<RoutinePlanChange> {
        val out = mutableListOf<RoutinePlanChange>()
        for (s in start) {
            val m = s.m ?: continue
            val e = rows.firstOrNull { it.m?.id == m.id }
            when {
                e == null || e.plan.day == null -> out += RoutinePlanChange("unplan", m)
                s.plan != e.plan -> out += RoutinePlanChange("move", m, e.plan)
            }
        }
        rows.filter { it.m == null && it.plan.day != null }.forEach { out += RoutinePlanChange("plan", null, it.plan) }
        return out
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
                val open = times.filter { it.value == "open" || it.value == "planned" }.keys.sorted()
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
            raw = o,
        )
        return if (c.db == null && c.log == null) null else c
    }

    /**
     * The settings' `routines` object (null removes it). The categories of before (`cats`) stay as
     * they were read until the one-time move has finished ([moved]), then they go.
     */
    fun encodeConf(c: RoutinesConf?, moved: Boolean = true): JsonElement = if (c == null || (c.db == null && c.log == null)) JsonNull else overlay(
        c.raw,
        mapOf(
            "acct" to JsonPrimitive(c.acct),
            "db" to (c.db?.let(::JsonPrimitive) ?: JsonNull),
            "log" to (c.log?.let(::JsonPrimitive) ?: JsonNull),
            "dbTitle" to JsonPrimitive(c.dbTitle),
            "logTitle" to JsonPrimitive(c.logTitle),
        ) + (if (moved) mapOf("cats" to null) else emptyMap()),
    )
}
