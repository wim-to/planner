package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/** The period a tab shows (Taken, Routines, Tijd): a stretch around today, always, or two chosen days ([from] up to and including [to]). */
data class TimePeriod(val kind: Kind = Kind.WEEK, val from: LocalDate? = null, val to: LocalDate? = null) {
    /** In the order every tab's filter offers them (Wim, 2026-12-14: the same list on Taken, Routines and Tijd). */
    enum class Kind(val id: String) { DAY("day"), LAST_MONTH("lastMonth"), LAST_WEEK("lastWeek"), WEEK("week"), NEXT_WEEK("nextWeek"), MONTH("month"), CUSTOM("custom"), ALL("all") 
        ;

        companion object {
            /**
             * As every filter lists them: from long ago to far ahead (Wim, 2026-12-17), then two chosen
             * days and everything. The same order as Windows (lib/timePeriod.js PERIOD_KINDS).
             */
            val shownOrder: List<Kind> = listOf(LAST_MONTH, LAST_WEEK, DAY, WEEK, MONTH, NEXT_WEEK, CUSTOM, ALL)
        }
    }
}

/**
 * One block of the Tijd tab: a time project (null: entries of an unknown project), or with
 * [bucket] a stretch of days (Tijd grouped by date), its entries and their total.
 */
data class TimeColumn(val project: Project?, val entries: List<TimeEntry>, val minutes: Long, val bucket: TimeBucket? = null) {
    /** What this device keeps to remember the block collapsed (Wim, 2026-12-07, #170). */
    val key: String get() = bucket?.let { "d:" + it.id } ?: ("p:" + (project?.id ?: ""))
}

/** Tijd's grouping (this device, as Taken's): per project (the default) or by date (Wim, 2026-12-07, #170). */
enum class TimeGrouping(val id: String) {
    PROJECT("project"),
    DATE("date");

    companion object {
        // By date unless per project was chosen (Wim, 2026-12-17: a new user sees all time, grouped by time).
        fun of(id: String?): TimeGrouping = if (id == PROJECT.id) PROJECT else DATE
    }
}

/** Tijd's blocks by date, in time order from today back (Wim, 2026-12-07, #170). */
enum class TimeBucket(val id: String) {
    TODAY("today"),
    YESTERDAY("yesterday"),
    EARLIER_THIS_WEEK("earlierThisWeek"),
    LAST_WEEK("lastWeek"),
    EARLIER_THIS_MONTH("earlierThisMonth"),
    LAST_MONTH("lastMonth"),
    EARLIER("earlier"),
}

data class TimeColumns(val columns: List<TimeColumn>, val total: Long)

/**
 * The Tijd tab (spec section 6, "Tijd"; the same rules as `timePeriod.js` on the PC and the
 * website): the period it shows (a device-only choice), the Notion query for that period and the
 * project blocks with their totals. The calendar's loaded entries are not enough: a month is
 * often wider than the calendar's range.
 */
object TimePeriods {
    /** Pages of 100 entries read for a period: a year or all of them (Altijd) passes ten. */
    const val PAGES = 100

    private val ALL_FROM: LocalDate = LocalDate.of(2000, 1, 1)
    private val ALL_TO: LocalDate = LocalDate.of(2100, 1, 1)

    /** The periods every tab's bar offers as buttons (Wim, 2026-12-06 for Tijd, 2026-12-14 for all); the rest is in the filter. */
    val QUICK: List<TimePeriod.Kind> = listOf(TimePeriod.Kind.WEEK, TimePeriod.Kind.MONTH, TimePeriod.Kind.ALL)

    /** The period shown as changed in a filter: one the bar's buttons don't show. */
    fun changed(p: TimePeriod): Boolean = normalize(p).kind !in QUICK

    /** Toggl Track gives time entries of at most three months back: the start it can be asked for. */
    fun togglFrom(from: Long, today: Long): Long = maxOf(from, today - 89 * Dates.DAY)

    /** A stored period choice (see [encode]) to a valid one. Custom needs two days; without them it falls back to this week. */
    fun normalize(kind: String?, from: String?, to: String?): TimePeriod {
        val day = { s: String? -> s?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
        val a = day(from)
        val b = day(to)
        if (kind == TimePeriod.Kind.CUSTOM.id && a != null && b != null) {
            return if (a <= b) TimePeriod(TimePeriod.Kind.CUSTOM, a, b) else TimePeriod(TimePeriod.Kind.CUSTOM, b, a)
        }
        return TimePeriod(TimePeriod.Kind.entries.firstOrNull { it.id == kind && it != TimePeriod.Kind.CUSTOM } ?: TimePeriod.Kind.WEEK)
    }

    /** [p] made valid: a custom period without both days is this week, its days in order. */
    fun normalize(p: TimePeriod): TimePeriod = normalize(p.kind.id, p.from?.toString(), p.to?.toString())

    /** The period as stored on this device: "week", "nextWeek", … or "custom:2026-12-01:2026-12-10". */
    fun encode(p: TimePeriod): String {
        val n = normalize(p)
        return if (n.kind == TimePeriod.Kind.CUSTOM) "custom:${n.from}:${n.to}" else n.kind.id
    }

    fun decode(s: String?): TimePeriod {
        val parts = s.orEmpty().split(':')
        return normalize(parts.getOrNull(0), parts.getOrNull(1), parts.getOrNull(2))
    }

    /** Tijd's list period (Wim, 2026-12-16): only in Tijd's filter, everything (Alle) when none is stored. Windows: decodeListPeriod. */
    fun decodeList(s: String?): TimePeriod = if (s.isNullOrEmpty()) TimePeriod(TimePeriod.Kind.ALL) else decode(s)

    /**
     * The summary's own period (Wim, 2026-12-16): a menu on the summary that sets only what the
     * summary counts; the list shows everything. The shared periods without Aangepast, from long ago to
     * far ahead (Wim, 2026-12-17). Windows: STATS_PERIODS.
     */
    val STATS: List<TimePeriod.Kind> = listOf(
        TimePeriod.Kind.LAST_MONTH, TimePeriod.Kind.LAST_WEEK, TimePeriod.Kind.DAY, TimePeriod.Kind.WEEK,
        TimePeriod.Kind.MONTH, TimePeriod.Kind.NEXT_WEEK, TimePeriod.Kind.ALL,
    )

    /** A stored summary period to a valid one; anything else (Aangepast too) is this week. Windows: normalizeStatsPeriod. */
    fun decodeStats(s: String?): TimePeriod = TimePeriod(STATS.firstOrNull { it.id == s?.substringBefore(':') && it != TimePeriod.Kind.CUSTOM } ?: TimePeriod.Kind.WEEK)

    /** Months before this one that Tijd loads for Alle at first; "Oudere laden" adds as many again. Windows: TIME_BACK_STEP. */
    const val BACK_STEP = 3

    /**
     * The stretch Tijd fetches for the list's [period]: the period itself, but for Alle only this
     * month and the [back] months before it (Wim, 2026-12-16: load only the data that is needed).
     */
    fun loadRange(period: TimePeriod, today: LocalDate, weekStart: Int, back: Int = BACK_STEP): Pair<LocalDate, LocalDate> =
        if (normalize(period).kind == TimePeriod.Kind.ALL) today.withDayOfMonth(1).minusMonths(back.toLong()) to ALL_TO
        else range(period, today, weekStart)

    /** The first day and the day after the last of [period] around [today]; [weekStart] 1 = Monday … 7 = Sunday. */
    fun range(period: TimePeriod, today: LocalDate, weekStart: Int): Pair<LocalDate, LocalDate> {
        val p = normalize(period)
        return when (p.kind) {
            TimePeriod.Kind.CUSTOM -> p.from!! to p.to!!.plusDays(1)
            TimePeriod.Kind.MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(1).plusMonths(1)
            TimePeriod.Kind.LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1) to today.withDayOfMonth(1)
            // "Altijd": every entry, from long before Planner up to far ahead.
            TimePeriod.Kind.ALL -> ALL_FROM to ALL_TO
            TimePeriod.Kind.DAY -> today to today.plusDays(1)
            TimePeriod.Kind.WEEK -> Dates.weekStartOf(today, weekStart).let { it to it.plusDays(7) }
            TimePeriod.Kind.LAST_WEEK -> Dates.weekStartOf(today, weekStart).minusDays(7).let { it to it.plusDays(7) }
            TimePeriod.Kind.NEXT_WEEK -> Dates.weekStartOf(today, weekStart).plusDays(7).let { it to it.plusDays(7) }
        }
    }

    /**
     * The Notion filter for a time database: entries whose date starts in [from, to), as days, with
     * a day more on each side. Notion compares a date-only bound in its own time zone, so an entry
     * near midnight could fall outside; [columns] keeps only the period itself.
     */
    fun filter(cfg: TimeConfig, from: LocalDate, to: LocalDate): JsonObject = jsonOf(
        "and" to listOf(
            jsonOf("property" to cfg.date, "date" to mapOf("on_or_after" to from.minusDays(1).toString())),
            jsonOf("property" to cfg.date, "date" to mapOf("before" to to.plusDays(1).toString())),
        ),
    )

    /** Their order: newest first. */
    fun sorts(cfg: TimeConfig): JsonArray = JsonArray(listOf(jsonOf("property" to cfg.date, "direction" to "descending")))

    /** A project that the Tijd tab shows: one with a Notion time database or Toggl Track. */
    fun tracks(p: Project): Boolean = p.time?.ready == true || p.toggl != null

    /**
     * The blocks of the Tijd tab: one per project that has a time database or Toggl Track
     * (settings order), without the projects Tijd's filter hides ([hidden]), each with its entries
     * of the period [from, to) (times; running first, then newest first) and its total in minutes,
     * plus the grand total. A running entry always shows in its block (even when it started before
     * the period); only its part inside the period counts. Entries of an unknown project go in a
     * last block with project null, when there are any.
     */
    fun columns(entries: List<TimeEntry>, projects: List<Project>, hidden: Set<String>, from: Long, to: Long, now: Long): TimeColumns {
        val shown = projects.filter { tracks(it) && it.id !in hidden }
        val known = projects.map { it.id }.toSet()
        val seen = HashSet<String>()
        val list = entries.filter { e -> (e.start in from until to || (e.running && e.start < to)) && seen.add(e.id) }
        val cap = minOf(now, to)
        fun minutes(es: List<TimeEntry>): Long = es.sumOf { e -> ((e.end ?: cap) - maxOf(e.start, from)).coerceAtLeast(0) } / Dates.MINUTE
        val order = compareByDescending<TimeEntry> { it.running }.thenByDescending { it.start }
        val columns = shown.map { p ->
            val mine = list.filter { it.projectId == p.id }.sortedWith(order)
            TimeColumn(p, mine, minutes(mine))
        }
        val orphans = list.filter { it.projectId !in known }.sortedWith(order)
        val all = if (orphans.isEmpty()) columns else columns + TimeColumn(null, orphans, minutes(orphans))
        return TimeColumns(all, all.sumOf { it.minutes })
    }

    /**
     * Which stretch of days [day] falls in, seen from [today] ([weekStart] 1 = Monday … 7 =
     * Sunday): Vandaag (a day ahead counts as today), Gisteren, Eerder deze week, Vorige week,
     * Eerder deze maand, Vorige maand, Eerder. The first that fits wins.
     */
    fun bucket(day: LocalDate, today: LocalDate, weekStart: Int): TimeBucket {
        val week = Dates.weekStartOf(today, weekStart)
        val month = today.withDayOfMonth(1)
        return when {
            !day.isBefore(today) -> TimeBucket.TODAY
            day == today.minusDays(1) -> TimeBucket.YESTERDAY
            !day.isBefore(week) -> TimeBucket.EARLIER_THIS_WEEK
            !day.isBefore(week.minusDays(7)) -> TimeBucket.LAST_WEEK
            !day.isBefore(month) -> TimeBucket.EARLIER_THIS_MONTH
            !day.isBefore(month.minusMonths(1)) -> TimeBucket.LAST_MONTH
            else -> TimeBucket.EARLIER
        }
    }

    /**
     * Tijd grouped by date (Wim, 2026-12-07, #170): the same entries and totals as [columns], in a
     * block per [TimeBucket] that has any (running first, then newest first). An entry counts on
     * the day it starts in [zone].
     */
    fun dateColumns(entries: List<TimeEntry>, projects: List<Project>, hidden: Set<String>, from: Long, to: Long, now: Long, zone: java.time.ZoneId, weekStart: Int): TimeColumns {
        val byProject = columns(entries, projects, hidden, from, to, now)
        val today = Dates.dayOf(now, zone)
        val cap = minOf(now, to)
        val order = compareByDescending<TimeEntry> { it.running }.thenByDescending { it.start }
        val byBucket = byProject.columns.flatMap { it.entries }.groupBy { bucket(Dates.dayOf(it.start, zone), today, weekStart) }
        val blocks = TimeBucket.entries.mapNotNull { b ->
            byBucket[b]?.sortedWith(order)?.let { es ->
                TimeColumn(null, es, es.sumOf { e -> ((e.end ?: cap) - maxOf(e.start, from)).coerceAtLeast(0) } / Dates.MINUTE, b)
            }
        }
        return TimeColumns(blocks, byProject.total)
    }
}
