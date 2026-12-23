package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * A routine's link to Health Connect (docs/planner-spec.md, "Routines", "Automatisch afvinken"):
 * what ticks it off. [kind] is "exercise" (trainings of [types], none: any, of at least [min]
 * minutes), "steps" (at least [goal] on a day), "water" (each [ml] counts as one), "mindfulness" or
 * "sleep" (a session of at least [min] minutes).
 */
@kotlinx.serialization.Serializable
data class HcLink(
    val kind: String,
    val types: List<String> = emptyList(),
    val min: Int = 0,
    val ml: Int = 0,
    val goal: Int = 0,
)

/** Something Health Connect logged: a session ([id] is its record id), with its training [type] key when it is one. */
data class HcSession(val id: String, val start: LocalDateTime, val end: LocalDateTime, val type: String? = null) {
    val minutes: Int get() = Duration.between(start, end).toMinutes().toInt()
}

/** What Health Connect logged in the days read: sessions per kind, steps and water (ml) per day. */
data class HcData(
    val exercise: List<HcSession> = emptyList(),
    val mindfulness: List<HcSession> = emptyList(),
    val sleep: List<HcSession> = emptyList(),
    val steps: Map<LocalDate, Long> = emptyMap(),
    val water: Map<LocalDate, Double> = emptyMap(),
)

/**
 * One thing that counts once for a routine: [key] is the session's id (or "steps:day",
 * "water:day:n"), [day] the day it counts for, [type]/[minutes]/[amount] what the log page is named after.
 * [also]: the ids under which another app logged the same session.
 */
data class HcUnit(val key: String, val day: LocalDate, val kind: String, val type: String? = null, val minutes: Int = 0, val amount: Long = 0, val also: List<String> = emptyList()) {
    val keys: List<String> get() = listOf(key) + also
}

/**
 * The rules of Health Connect links, the same as the web app's lib/health.js (every case there has
 * a twin test in HealthLinksTest), plus what only the phone does: which logged things count.
 */
object HealthLinks {
    val KINDS = listOf("exercise", "steps", "water", "mindfulness", "sleep")

    /**
     * The permissions still to ask for, out of every one Planner reads ([wanted]: each kind it can
     * link, the background and the history): one request for all of them instead of one per kind
     * (Wim, 2026-12-16). Empty: nothing to ask.
     */
    fun toAsk(wanted: Set<String>, granted: Set<String>): Set<String> = wanted - granted

    /** The training types in groups (Health Connect's own exercise types, lower case). */
    val EXERCISE_GROUPS: Map<String, List<String>> = linkedMapOf(
        "cardio" to listOf("running", "running_treadmill", "walking", "hiking", "biking", "biking_stationary", "swimming_pool", "swimming_open_water", "rowing", "rowing_machine", "elliptical", "stair_climbing", "stair_climbing_machine", "skating", "ice_skating", "paddling", "wheelchair"),
        "strength" to listOf("strength_training", "weightlifting", "calisthenics", "high_intensity_interval_training", "boot_camp", "exercise_class", "gymnastics"),
        "mind" to listOf("yoga", "pilates", "stretching", "guided_breathing", "dancing", "martial_arts", "boxing", "fencing"),
        "ball" to listOf("soccer", "tennis", "badminton", "squash", "racquetball", "table_tennis", "basketball", "volleyball", "handball", "baseball", "softball", "cricket", "rugby", "football_american", "football_australian", "ice_hockey", "roller_hockey", "water_polo", "golf", "frisbee_disc"),
        "outdoor" to listOf("rock_climbing", "skiing", "snowboarding", "snowshoeing", "surfing", "sailing", "scuba_diving", "paragliding"),
        "other" to listOf("other_workout"),
    )
    val EXERCISE_TYPES: List<String> = EXERCISE_GROUPS.values.flatten()

    val EXERCISE_MINUTES = listOf(0, 10, 15, 20, 30, 45, 60, 90)
    val MINDFUL_MINUTES = listOf(5, 10, 15, 20, 30)
    val SLEEP_MINUTES = listOf(360, 390, 420, 450, 480, 540)
    val WATER_ML = listOf(150, 200, 250, 300, 330, 500)
    val STEP_GOALS = listOf(3000, 5000, 6000, 7000, 8000, 10000, 12000, 15000, 20000)

    private fun nearest(list: List<Int>, v: Int?, dflt: Int): Int = if (v == null) dflt else list.minBy { kotlin.math.abs(it - v) }

    /** A new link of [kind] with its usual values. */
    fun default(kind: String = "exercise"): HcLink = normalize(HcLink(kind, min = -1, ml = -1, goal = -1))!!

    /** [l] with every field valid for its kind; null when it is no link. Negative values mean "the usual". */
    fun normalize(l: HcLink?): HcLink? {
        if (l == null || l.kind !in KINDS) return null
        fun v(x: Int) = x.takeIf { it >= 0 }
        return when (l.kind) {
            "exercise" -> HcLink("exercise", types = l.types.filter { it in EXERCISE_TYPES }.distinct(), min = nearest(EXERCISE_MINUTES, v(l.min), 20))
            "steps" -> HcLink("steps", goal = nearest(STEP_GOALS, v(l.goal), 10000))
            "water" -> HcLink("water", ml = nearest(WATER_ML, v(l.ml), 250))
            "mindfulness" -> HcLink("mindfulness", min = nearest(MINDFUL_MINUTES, v(l.min), 10))
            else -> HcLink("sleep", min = nearest(SLEEP_MINUTES, v(l.min), 420))
        }
    }

    /** The link from the Notion column's text; null when it is empty or not understood. */
    fun parse(text: String?): HcLink? {
        val words = text.orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words[0] !in KINDS) return null
        var l = HcLink(words[0], min = -1, ml = -1, goal = -1)
        for (w in words.drop(1)) {
            val k = w.substringBefore("=")
            val v = w.substringAfter("=", "")
            l = when (k) {
                "types" -> l.copy(types = v.split(",").filter { it.isNotEmpty() })
                "min" -> l.copy(min = v.toIntOrNull() ?: -1)
                "ml" -> l.copy(ml = v.toIntOrNull() ?: -1)
                "goal" -> l.copy(goal = v.toIntOrNull() ?: -1)
                else -> l
            }
        }
        return normalize(l)
    }

    /** The Notion column's text of [link] ("" for none). */
    fun format(link: HcLink?): String {
        val l = normalize(link) ?: return ""
        return when (l.kind) {
            "exercise" -> "exercise" + (if (l.types.isNotEmpty()) " types=${l.types.joinToString(",")}" else "") + " min=${l.min}"
            "steps" -> "steps goal=${l.goal}"
            "water" -> "water ml=${l.ml}"
            else -> "${l.kind} min=${l.min}"
        }
    }

    /** The Health Connect ids of a log page (column "Health Connect", comma separated). */
    fun parseIds(text: String?): List<String> = text.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /** The ids as the log page's text, the newest kept when Notion's 2000 characters would not hold them all. */
    fun formatIds(ids: List<String>): String {
        val out = ArrayDeque<String>()
        var len = 0
        for (id in ids.asReversed()) {
            if (len + id.length + 1 > 1900) break
            out.addFirst(id)
            len += id.length + 1
        }
        return out.joinToString(",")
    }

    /**
     * What counts for [link] on [days] in [data], oldest first: each training or session long
     * enough, the steps of a day that reached the goal, and every [HcLink.ml] of water drunk on a day.
     * A session counts for the day it started; sleep for the day you woke up.
     */
    fun units(link: HcLink, data: HcData, days: Set<LocalDate>): List<HcUnit> {
        val out = when (link.kind) {
            "exercise" -> data.exercise
                .filter { (link.types.isEmpty() || it.type in link.types) && it.minutes >= link.min }
                .let(::once).map { (it, also) -> HcUnit(it.id, it.start.toLocalDate(), "exercise", it.type, it.minutes, also = also) }
            "mindfulness" -> data.mindfulness.filter { it.minutes >= link.min }.let(::once).map { (it, also) -> HcUnit(it.id, it.start.toLocalDate(), "mindfulness", minutes = it.minutes, also = also) }
            "sleep" -> data.sleep.filter { it.minutes >= link.min }.let(::once).map { (it, also) -> HcUnit(it.id, it.end.toLocalDate(), "sleep", minutes = it.minutes, also = also) }
            "steps" -> data.steps.filter { it.value >= link.goal }.map { (d, n) -> HcUnit("steps:$d", d, "steps", amount = n) }
            "water" -> data.water.flatMap { (d, total) ->
                val n = if (link.ml > 0) (total / link.ml).toInt() else 0
                (1..n).map { i -> HcUnit("water:$d:$i", d, "water", amount = link.ml.toLong()) }
            }
            else -> emptyList()
        }
        return out.filter { it.day in days }.sortedWith(compareBy({ it.day }, { it.key }))
    }

    /**
     * [sessions] with each one that two apps logged (a watch and Strava) once, and the ids of its other
     * records: they share at least three quarters of the longer one's time. A short training within a
     * long one stays its own.
     */
    private fun once(sessions: List<HcSession>): List<Pair<HcSession, List<String>>> {
        val out = mutableListOf<Pair<HcSession, List<String>>>()
        for (s in sessions.sortedWith(compareBy({ it.start }, { it.id }))) {
            val i = out.indexOfFirst { (o) ->
                val shared = Duration.between(maxOf(o.start, s.start), minOf(o.end, s.end)).seconds
                val longer = maxOf(Duration.between(o.start, o.end), Duration.between(s.start, s.end)).seconds
                shared > 0 && shared * 4 >= longer * 3
            }
            if (i < 0) out += s to emptyList() else out[i] = out[i].let { (o, also) -> o to also + s.id }
        }
        return out
    }

    /** The days to look at for a routine first linked on [since]: yesterday and today, never before [since]. */
    fun window(today: LocalDate, since: LocalDate?): Set<LocalDate> =
        listOf(today.minusDays(1), today).filter { since == null || !it.isBefore(since) }.toSet()

    /**
     * The first day Geschiedenis ophalen reads: as far back as the log Planner loads
     * ([Routines.LOG_DAYS]) with Health Connect's history permission, else 30 days (what Health
     * Connect gives without it).
     */
    fun backfillFrom(today: LocalDate, history: Boolean): LocalDate = today.minusDays(if (history) Routines.LOG_DAYS - 1 else 29)

    /** The days Geschiedenis ophalen ticks off: [from] up to yesterday (today is the regular run's, and uses the supply). */
    fun backfillDays(from: LocalDate, today: LocalDate): Set<LocalDate> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { it.isBefore(today) }.toSet()

    /** The moment a unit of [day] ticks off for a fixed-moment routine: the first one not done or skipped yet; null when there is none. */
    fun openMoment(r: Routine, day: LocalDate, logs: List<RoutineLog>, now: LocalDateTime): MomentState? =
        Routines.momentStates(r, day, logs, now).firstOrNull { it.state != "done" && it.state != "skipped" }

    /**
     * [units] that Geschiedenis ophalen may count: a day a count routine was ticked by hand has its
     * trainings in that number already (audit 2026-12-22, round 14).
     */
    fun uncounted(r: Routine, units: List<HcUnit>, logs: List<RoutineLog>): List<HcUnit> {
        val counted = counted(r, logs)
        val byHand = if (r.isCount) logs.filter { it.routine == r.key && it.state == "done" && it.count > 0 && it.hc.isEmpty() }.map { it.day }.toSet() else emptySet()
        return units.filter { u -> u.keys.none { it in counted } }.filter { it.day.toString() !in byHand }
    }

    /** Every id a routine's log already holds (counted before, also on another phone). */
    fun counted(r: Routine, logs: List<RoutineLog>): Set<String> = logs.filter { it.routine == r.key }.flatMap { it.hc }.toSet()
}

/**
 * What Health Connect already ticked off on this phone, per routine ([HcLedger.since]: the day the
 * phone first saw its link; [HcLedger.keys]: each counted unit with its day). A unit counts once,
 * also when the tick is undone in Planner or the session is deleted in Health Connect. Kept in the
 * phone's own storage (never backed up), entries older than [KEEP_DAYS] days go.
 */
data class HcLedger(val routines: Map<String, HcLedgerEntry> = emptyMap()) {
    fun since(routine: String): LocalDate? = routines[routine]?.since

    fun has(routine: String, key: String): Boolean = routines[routine]?.keys?.containsKey(key) == true

    /** The ledger with [routine] seen from [today] on (when it was not yet). */
    fun seen(routine: String, today: LocalDate): HcLedger =
        if (routines.containsKey(routine)) this else HcLedger(routines + (routine to HcLedgerEntry(today, emptyMap())))

    /** The ledger with [keys] of [routine] counted on [today]. */
    fun add(routine: String, keys: Collection<String>, today: LocalDate): HcLedger {
        val e = routines[routine] ?: HcLedgerEntry(today, emptyMap())
        return HcLedger(routines + (routine to e.copy(keys = e.keys + keys.associateWith { today })))
    }

    /** Without entries older than [KEEP_DAYS] and without routines no longer linked ([linked] keys). */
    fun prune(today: LocalDate, linked: Set<String>): HcLedger = HcLedger(
        routines.filterKeys { it in linked }.mapValues { (_, e) -> e.copy(keys = e.keys.filterValues { !it.isBefore(today.minusDays(KEEP_DAYS)) }) },
    )

    fun encode(): String = JsonObject(
        routines.mapValues { (_, e) ->
            jsonOf("since" to e.since.toString(), "keys" to e.keys.mapValues { it.value.toString() })
        },
    ).toString()

    companion object {
        const val KEEP_DAYS = 7L

        fun decode(text: String?): HcLedger {
            val o = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text.orEmpty()) as? JsonObject }.getOrNull() ?: return HcLedger()
            return HcLedger(
                o.mapNotNull { (k, v) ->
                    val e = v as? JsonObject ?: return@mapNotNull null
                    val since = runCatching { LocalDate.parse(e.s("since")) }.getOrNull() ?: return@mapNotNull null
                    val keys = e.o("keys").orEmpty().mapNotNull { (key, d) -> runCatching { key to LocalDate.parse((d as? kotlinx.serialization.json.JsonPrimitive)?.content) }.getOrNull() }.toMap()
                    k to HcLedgerEntry(since, keys)
                }.toMap(),
            )
        }
    }
}

data class HcLedgerEntry(val since: LocalDate, val keys: Map<String, LocalDate>)
