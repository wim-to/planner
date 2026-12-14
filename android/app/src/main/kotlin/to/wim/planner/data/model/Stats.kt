package to.wim.planner.data.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The period of a summary: today, this week, this month, two chosen days or always. */
enum class StatsKind { DAY, WEEK, MONTH, CUSTOM, ALL }

data class StatsPeriod(val kind: StatsKind = StatsKind.WEEK, val from: LocalDate? = null, val to: LocalDate? = null)

/**
 * The summary's window: the period [from, to) and the stretch of the period before it is compared
 * with, [prevFrom, prevTo); both null for "always".
 */
data class StatsWindow(val from: LocalDateTime, val to: LocalDateTime, val prevFrom: LocalDateTime?, val prevTo: LocalDateTime?)

/** One part of a breakdown: a project id or category ("" = none, [Stats.OTHER] = the rest), its value and (routines) its moments. */
data class StatsPart(val key: String, val value: Long, val total: Int = 0, val keys: List<String> = emptyList())

data class TimeStats(val value: Long, val prev: Long?, val invoiced: Long, val parts: List<StatsPart>)

data class TaskStats(val value: Int, val prev: Int?, val onTime: Int, val late: Int, val parts: List<StatsPart>)

data class RoutineStats(val value: Int?, val prev: Int?, val parts: List<StatsPart>)

/**
 * The summary on top of Routines, Taken and Tijd (Wim, 2026-12-14; spec section 6, "Overzicht
 * bovenaan"): one number for the period of the tab's filter, compared with the same stretch of the
 * period before, and a breakdown per category (Routines) or project (Taken, Tijd).
 * Windows: lib/stats.js, the same rules.
 */
object Stats {
    /** At most this many parts in a breakdown; more fold the smallest into "Overig". */
    const val MAX = 5
    const val OTHER = "other"

    /** Tijd's period as a summary period. */
    fun of(p: TimePeriod): StatsPeriod {
        val n = TimePeriods.normalize(p)
        return when (n.kind) {
            TimePeriod.Kind.MONTH -> StatsPeriod(StatsKind.MONTH)
            TimePeriod.Kind.ALL -> StatsPeriod(StatsKind.ALL)
            TimePeriod.Kind.CUSTOM -> StatsPeriod(StatsKind.CUSTOM, n.from, n.to)
            TimePeriod.Kind.WEEK -> StatsPeriod(StatsKind.WEEK)
        }
    }

    /** Taken's date filter range to the summary's period (Taken has no period of its own). */
    fun taskPeriod(d: TaskDateFilter): StatsPeriod = when {
        d.range == TaskDateRange.TODAY -> StatsPeriod(StatsKind.DAY)
        d.range == TaskDateRange.THIS_MONTH -> StatsPeriod(StatsKind.MONTH)
        d.range == TaskDateRange.CUSTOM && d.from != null && d.to != null -> StatsPeriod(StatsKind.CUSTOM, minOf(d.from, d.to), maxOf(d.from, d.to))
        else -> StatsPeriod(StatsKind.WEEK)
    }

    /** The Routines period as kept on this device: this week (default), this month or two days; never "always". */
    fun routinesPeriod(p: TimePeriod): TimePeriod = TimePeriods.normalize(p).let { if (it.kind == TimePeriod.Kind.ALL) TimePeriod() else it }

    /**
     * The window around [now]. While the period is still going, the comparison stops at the same
     * point (Monday 10:00 against last Monday 10:00), so a week that just began is not "less" than a
     * whole one.
     */
    fun window(p: StatsPeriod, now: LocalDateTime, weekStart: Int): StatsWindow {
        val today = now.toLocalDate()
        val (a, b) = when (p.kind) {
            StatsKind.DAY -> today to today.plusDays(1)
            StatsKind.WEEK -> TimePeriods.range(TimePeriod(TimePeriod.Kind.WEEK), today, weekStart)
            StatsKind.MONTH -> TimePeriods.range(TimePeriod(TimePeriod.Kind.MONTH), today, weekStart)
            StatsKind.ALL -> TimePeriods.range(TimePeriod(TimePeriod.Kind.ALL), today, weekStart)
            StatsKind.CUSTOM -> TimePeriods.range(TimePeriod(TimePeriod.Kind.CUSTOM, p.from, p.to), today, weekStart)
        }
        val from = a.atStartOfDay()
        val to = b.atStartOfDay()
        if (p.kind == StatsKind.ALL) return StatsWindow(from, to, null, null)
        val prevFrom = when (p.kind) {
            StatsKind.DAY -> from.minusDays(1)
            StatsKind.MONTH -> from.minusMonths(1)
            StatsKind.CUSTOM -> from.minusDays(Duration.between(from, to).toDays())
            else -> from.minusDays(7)
        }
        val going = !now.isBefore(from) && now.isBefore(to)
        val prevTo = if (going) minOf(prevFrom.plus(Duration.between(from, now)), from) else from
        return StatsWindow(from, to, prevFrom, prevTo)
    }

    /** Hours as the summary shows them (mockups 7 and 8): 14:30, 0:45. */
    fun hm(minutes: Long): String {
        val m = minutes.coerceAtLeast(0)
        return "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
    }

    /** The summary's big number of hours: 35 for whole hours, else 34:30. */
    fun hoursBig(minutes: Long): String = if (minutes >= 0 && minutes % 60 == 0L) (minutes / 60).toString() else hm(minutes)

    /** Where the done-task queries start: the stretch before, else the period. */
    fun since(w: StatsWindow): LocalDateTime = w.prevFrom ?: w.from

    /** Parts by value, biggest first, without empty ones; more than [max] fold the smallest into [OTHER]. */
    fun fold(parts: List<StatsPart>, max: Int = MAX): List<StatsPart> {
        val list = parts.filter { it.value > 0 }.sortedByDescending { it.value }
        if (list.size <= max) return list
        val rest = list.drop(max - 1)
        return list.take(max - 1) + StatsPart(OTHER, rest.sumOf { it.value }, keys = rest.map { it.key })
    }

    private fun inWin(d: LocalDateTime?, a: LocalDateTime?, b: LocalDateTime?): Boolean =
        d != null && a != null && b != null && !d.isBefore(a) && d.isBefore(b)

    private fun local(ms: Long, zone: ZoneId): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)

    private fun endOf(w: StatsWindow, now: LocalDateTime): LocalDateTime = minOf(w.to, now.plusNanos(1_000_000))

    /** Tijd: minutes in the period (up to now), in the stretch before, invoiced, and per project. An entry counts at its start. */
    fun time(entries: List<TimeEntry>, projects: List<Project>, w: StatsWindow, now: Long, zone: ZoneId): TimeStats {
        val nowAt = local(now, zone)
        val end = endOf(w, nowAt)
        val known = projects.map { it.id }.toSet()
        var minutes = 0L
        var prev = 0L
        var invoiced = 0L
        val per = LinkedHashMap<String, Long>()
        for (e in entries) {
            val m = ((e.end ?: now) - e.start).coerceAtLeast(0) / Dates.MINUTE
            val at = local(e.start, zone)
            if (inWin(at, w.from, end)) {
                minutes += m
                if (e.invoiced) invoiced += m
                val key = if (e.projectId in known) e.projectId else ""
                per[key] = (per[key] ?: 0) + m
            } else if (inWin(at, w.prevFrom, w.prevTo)) {
                prev += m
            }
        }
        return TimeStats(minutes, if (w.prevFrom != null) prev else null, invoiced, fold(per.map { (k, v) -> StatsPart(k, v) }))
    }

    private fun parse(raw: String, zone: ZoneId): LocalDateTime? = runCatching {
        if (raw.length == 10) LocalDate.parse(raw).atStartOfDay() else LocalDateTime.ofInstant(java.time.OffsetDateTime.parse(raw).toInstant(), zone)
    }.getOrElse { runCatching { LocalDateTime.ofInstant(Instant.parse(raw), zone) }.getOrNull() }

    /** The moment a done task counts in: ClickUp's and Google's own done time, else (Notion) its deadline, else its last change. */
    fun doneAt(t: Task, zone: ZoneId): LocalDateTime? =
        t.doneAt?.let { local(it, zone) } ?: t.deadline?.let { parse(it, zone) } ?: t.edited?.let { parse(it, zone) }

    /**
     * Whether a done task was finished on time: null when unknown (no deadline, or no time at all),
     * else done on or before the deadline's day. Notion keeps no done time: its last edit stands in.
     */
    fun onTime(t: Task, zone: ZoneId): Boolean? {
        val dl = t.deadline?.let { parse(it, zone) } ?: return null
        val done = t.doneAt?.let { local(it, zone) } ?: t.edited?.let { parse(it, zone) } ?: return null
        return !done.toLocalDate().isAfter(dl.toLocalDate())
    }

    /** Taken: tasks done in the period, in the stretch before, on time and late, and per project. */
    fun tasks(done: List<Task>, projects: List<Project>, w: StatsWindow, now: Long, zone: ZoneId): TaskStats {
        val nowAt = local(now, zone)
        val end = endOf(w, nowAt)
        val known = projects.map { it.id }.toSet()
        var value = 0
        var prev = 0
        var early = 0
        var late = 0
        val per = LinkedHashMap<String, Long>()
        val seen = HashSet<String>()
        for (t in done) {
            if (!t.done || !seen.add(t.id)) continue
            val at = doneAt(t, zone)
            // A Notion deadline is a day: it counts once that day has begun, even later in the period.
            val estimate = t.kind == SourceKind.NOTION && t.doneAt == null
            val day = if (estimate) at?.toLocalDate()?.atStartOfDay() else at
            val inside = if (estimate) inWin(day, w.from, w.to) && !day!!.isAfter(nowAt) else inWin(at, w.from, end)
            if (inside) {
                value++
                when (onTime(t, zone)) {
                    true -> early++
                    false -> late++
                    null -> {}
                }
                val key = if (t.projectId in known) t.projectId else ""
                per[key] = (per[key] ?: 0) + 1
            } else if (inWin(day, w.prevFrom, w.prevTo)) {
                prev++
            }
        }
        return TaskStats(value, if (w.prevFrom != null) prev else null, early, late, fold(per.map { (k, v) -> StatsPart(k, v) }))
    }

    /** Done and counted moments of one routine on the days [fromDay, toDay), up to now. */
    private fun share(r: Routine, logs: List<RoutineLog>, fromDay: LocalDate, toDay: LocalDate, now: LocalDateTime, weekStart: Int): Pair<Int, Int> {
        var done = 0
        var total = 0
        val today = now.toLocalDate()
        val last = minOf(toDay, today.plusDays(1))
        var d = fromDay
        if (r.isCount) {
            val seen = HashSet<String>()
            while (d.isBefore(last)) {
                val p = Routines.countProgress(r, d, logs, weekStart)
                d = d.plusDays(1)
                if (!seen.add(p.from)) continue
                val over = !LocalDate.parse(p.to).isAfter(today)
                if (!over && p.done < p.target) continue
                total++
                if (p.done >= p.target) done++
            }
            return done to total
        }
        while (d.isBefore(last)) {
            if (Routines.isDue(r, d)) {
                for (s in Routines.momentStates(r, d, logs, now)) {
                    // Skipped moments and the ones still ahead today don't count.
                    if (s.state == "skipped" || s.state == "open" || s.state == "planned") continue
                    total++
                    if (s.state == "done") done++
                }
            }
            d = d.plusDays(1)
        }
        return done to total
    }

    private fun pct(done: Int, total: Int): Int? = if (total == 0) null else Math.round(done * 100.0 / total).toInt()

    /**
     * Routines: the share done in the period (percent, null when nothing was due yet), the same for
     * the stretch before (whole days up to today's weekday or day of the month), and per category
     * its share, the biggest group first, at most four. Paused routines don't count.
     */
    fun routines(routines: List<Routine>, logs: List<RoutineLog>, w: StatsWindow, now: LocalDateTime, weekStart: Int): RoutineStats {
        val active = routines.filter { !it.paused }
        fun sum(a: LocalDate, b: LocalDate, list: List<Routine> = active): Pair<Int, Int> =
            list.fold(0 to 0) { acc, r -> share(r, logs, a, b, now, weekStart).let { (d, t) -> acc.first + d to acc.second + t } }
        val cur = sum(w.from.toLocalDate(), w.to.toLocalDate())
        val before = w.prevFrom?.let { pf ->
            val pt = w.prevTo!!
            val end = pt.toLocalDate().let { if (pt.isAfter(it.atStartOfDay())) it.plusDays(1) else it }
            sum(pf.toLocalDate(), end)
        }
        val parts = active.groupBy { it.category }.map { (cat, list) ->
            val (d, t) = sum(w.from.toLocalDate(), w.to.toLocalDate(), list)
            Triple(cat, d, t)
        }.filter { it.third > 0 }.sortedWith(compareByDescending<Triple<String, Int, Int>> { it.third }.thenBy { it.first })
        // At most four rings: more categories fold the smallest into Overig (mockup 7).
        val rest = if (parts.size > 4) parts.drop(3) else emptyList()
        val shown = (if (rest.isEmpty()) parts else parts.take(3)).map { (k, d, t) -> StatsPart(k, (pct(d, t) ?: 0).toLong(), t) }
        val other = if (rest.isEmpty()) emptyList() else {
            val d = rest.sumOf { it.second }
            val t = rest.sumOf { it.third }
            listOf(StatsPart(OTHER, (pct(d, t) ?: 0).toLong(), t, rest.map { it.first }))
        }
        return RoutineStats(pct(cur.first, cur.second), before?.let { pct(it.first, it.second) }, shown + other)
    }

    /**
     * What a tap on part [key] leaves out of [ids]: everything else, or nothing when [key] was
     * already the only one shown (a second tap shows them all again).
     */
    fun pickOne(ids: List<String>, hidden: Collection<String>, key: String): List<String> {
        val others = ids.filter { it != key }
        val only = others.isNotEmpty() && others.all { it in hidden } && key !in hidden
        return if (only) emptyList() else others
    }
}
