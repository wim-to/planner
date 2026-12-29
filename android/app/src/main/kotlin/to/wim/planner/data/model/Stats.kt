package to.wim.planner.data.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The summary's window: the period [from, to) and the stretch of the period before it is compared
 * with, [prevFrom, prevTo); both null for "always".
 */
data class StatsWindow(val from: LocalDateTime, val to: LocalDateTime, val prevFrom: LocalDateTime?, val prevTo: LocalDateTime?)

/** The summaries' periods and the lists' periods of a device ([Stats.periodsOf]). */
data class StatsPeriods(val tasksDates: TaskDateFilter, val tasksStats: TimePeriod, val timeStats: TimePeriod, val time: TimePeriod)

/** One part of a breakdown: a project id or category ("" = none, [Stats.OTHER] = the rest), its value and (routines) its moments. */
data class StatsPart(val key: String, val value: Long, val total: Int = 0, val keys: List<String> = emptyList())

data class TimeStats(val value: Long, val prev: Long?, val invoiced: Long, val parts: List<StatsPart>)

/** Taken: open tasks of the list, done of the period (null without bounds), late, planned and per project. */
data class TaskOverview(val value: Int, val done: Int?, val total: Int?, val late: Int, val planned: Int, val unplanned: Int, val parts: List<StatsPart>)

/** Routines: percent done, before, moments done of [total], [missed] (what is still to do now isn't), and per category (value = done, total = moments). */
data class RoutineStats(val value: Int?, val prev: Int?, val done: Int = 0, val total: Int = 0, val parts: List<StatsPart>, val missed: Int = 0)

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

    /**
     * The window of period [p] around [now]. While the period is still going, the comparison stops
     * at the same point (Monday 10:00 against last Monday 10:00), so a week that just began is not
     * "less" than a whole one. Alle and Volgende week have nothing before them to compare with.
     */
    fun window(p: TimePeriod, now: LocalDateTime, weekStart: Int): StatsWindow {
        val n = TimePeriods.normalize(p)
        val (a, b) = TimePeriods.range(n, now.toLocalDate(), weekStart)
        val from = a.atStartOfDay()
        val to = b.atStartOfDay()
        if (n.kind == TimePeriod.Kind.ALL || n.kind == TimePeriod.Kind.NEXT_WEEK) return StatsWindow(from, to, null, null)
        val prevFrom = when (n.kind) {
            TimePeriod.Kind.DAY -> from.minusDays(1)
            TimePeriod.Kind.MONTH, TimePeriod.Kind.LAST_MONTH -> from.minusMonths(1)
            TimePeriod.Kind.CUSTOM -> from.minusDays(Duration.between(from, to).toDays())
            else -> from.minusDays(7)
        }
        val going = !now.isBefore(from) && now.isBefore(to)
        val prevTo = if (going) minOf(prevFrom.plus(Duration.between(from, now)), from) else from
        return StatsWindow(from, to, prevFrom, prevTo)
    }

    /*
     * What the summary counts (Wim, 2026-12-17): its own period and its own filter ([StatsFilter]),
     * never the list's filter or scope, which only narrow the list under it.
     */

    /** Taken: the summary's filter as a task filter, counted on [dates] (its period on its date field). */
    fun taskStatsFilter(f: StatsFilter, dates: TaskDateFilter): PanelTaskFilter = PanelTaskFilter(f.hidden, f.facets, dates)

    /** Routines: the routines of the categories the summary's filter counts. */
    fun routineStatsList(routines: List<Routine>, f: StatsFilter): List<Routine> = routines.filter { it.category !in f.hidden }

    /** Tijd: the entries of the projects and properties the summary's filter counts, invoiced or not. */
    fun timeStatsEntries(entries: List<TimeEntry>, f: StatsFilter, facetsOf: (TimeEntry) -> List<Facet>): List<TimeEntry> =
        entries.filter { it.projectId !in f.hidden && Facets.passes(it, f.facets, facetsOf) }

    /** Whether a summary's filter differs from its start (Deze week, everything): the dot on its button, Wissen enabled. */
    fun statsFilterOn(f: StatsFilter, period: TimePeriod): Boolean = f.on || TimePeriods.decodeStats(period.kind.id).kind != TimePeriod.Kind.WEEK

    /**
     * The summaries' periods and the lists' periods from what this device stored (Wim, 2026-12-16:
     * the summary has its own period, the list shows everything). A device from before (no
     * [timeStats] stored) keeps the period it had as the summary's, and its lists show everything
     * again: Tijd's always, Taken's when the period came from its bar (a shared period; Achterstallig,
     * Zonder datum and Aangepast were filter choices and stay). Windows: statsPeriodsOf.
     */
    fun periodsOf(time: String?, timeStats: String?, tasksDates: String?, tasksStats: String?): StatsPeriods {
        val dates = TaskRange.decode(tasksDates)
        if (timeStats != null) {
            return StatsPeriods(dates, TimePeriods.decodeStats(tasksStats), TimePeriods.decodeStats(timeStats), TimePeriods.decodeList(time))
        }
        val kind = dates.range.kind
        val fromBar = dates.range != TaskDateRange.ANY && kind != null && kind in TimePeriods.STATS
        return StatsPeriods(
            tasksDates = if (fromBar) dates.copy(range = TaskDateRange.ANY, from = null, to = null) else dates,
            tasksStats = TimePeriods.decodeStats(if (fromBar) kind?.id else null),
            timeStats = TimePeriods.decodeStats(time),
            time = TimePeriod(TimePeriod.Kind.ALL),
        )
    }

    /** Taken's summary period as a date filter: on the list's date field (deadline or planning). Windows: statsDates. */
    fun taskDates(period: TimePeriod, list: TaskDateFilter): TaskDateFilter =
        TaskDateFilter(field = list.field, range = TaskDateRange.of(TimePeriods.decodeStats(period.kind.id).kind))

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

    /**
     * Tijd: minutes in the period, in the stretch before, invoiced, and per project. An entry counts at
     * its start, also a little after now: a timer started after one whose end was rounded up (as the list).
     */
    fun time(entries: List<TimeEntry>, projects: List<Project>, w: StatsWindow, now: Long, zone: ZoneId): TimeStats {
        val end = w.to
        val known = projects.map { it.id }.toSet()
        // Added up in ms and made minutes once: an entry's seconds count too, as on Windows and the web.
        var minutes = 0L
        var prev = 0L
        var invoiced = 0L
        val per = LinkedHashMap<String, Long>()
        for (e in entries) {
            val m = ((e.end ?: now) - e.start).coerceAtLeast(0)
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
        return TimeStats(minutes / Dates.MINUTE, if (w.prevFrom != null) prev / Dates.MINUTE else null, invoiced / Dates.MINUTE, fold(per.map { (k, v) -> StatsPart(k, v / Dates.MINUTE) }))
    }

    /**
     * Taken (Wim, 2026-12-14): a summary of exactly the list Taken shows ([open]: its open tasks,
     * every filter applied), in the period of its date filter. Done tasks ([done]) count only for a
     * period with bounds (not Alle, Achterstallig or Zonder datum): those counted on a day in it
     * ([doneDay]). Late = open with a deadline before today; planned = open and not still to plan.
     */
    fun taskOverview(open: List<Task>, done: List<Task>, projects: List<Project>, dates: TaskDateFilter, today: LocalDate, weekStart: Int, zone: ZoneId): TaskOverview {
        val late = open.count { t -> Dates.localDay(t.deadlineFull ?: t.deadline, zone)?.isBefore(today) == true }
        val planned = open.count { !Planning.stillToPlan(it, today, zone) }
        val bounded = TaskRange.on(dates) && dates.range != TaskDateRange.OVERDUE && dates.range != TaskDateRange.NONE
        val finished = if (!bounded) null else {
            val seen = open.map { it.id }.toHashSet()
            done.count { it.done && seen.add(it.id) && TaskRange.passes(it.copy(deadline = doneDay(it, dates.field, zone)?.toString(), deadlineFull = null), dates.copy(field = TaskDateField.DEADLINE), today, weekStart, zone) }
        }
        val known = projects.map { it.id }.toSet()
        val per = LinkedHashMap<String, Long>()
        for (t in open) {
            val key = if (t.projectId in known) t.projectId else ""
            per[key] = (per[key] ?: 0) + 1
        }
        return TaskOverview(open.size, finished, finished?.let { open.size + it }, late, planned, open.size - planned, fold(per.map { (k, v) -> StatsPart(k, v) }))
    }

    /**
     * The day a done task counts on: when it was completed (ClickUp and Google Tasks), a Notion task
     * the filter's own date, without one its last edit. Windows/web: doneOn.
     */
    private fun doneDay(t: Task, field: TaskDateField, zone: ZoneId): LocalDate? {
        if (t.kind != SourceKind.NOTION && t.doneAt != null) return Dates.dayOf(t.doneAt, zone)
        val at = (if (field == TaskDateField.PLANNING) t.ps else t.deadlineFull ?: t.deadline) ?: t.edited ?: return null
        return Dates.parse(at, zone)?.let { Dates.dayOf(it, zone) }
    }

    /** The first day Taken's done tasks are asked from: the date filter's first day, or two weeks back when earlier. */
    fun taskDoneSince(dates: TaskDateFilter, today: LocalDate, weekStart: Int): LocalDate {
        val back = today.minusDays(14)
        val first = if (dates.range == TaskDateRange.CUSTOM) dates.from else TaskRange.rangeDays(dates.range, today, weekStart)?.first?.takeIf { it != LocalDate.MIN }
        return if (first != null && first.isBefore(back)) first else back
    }

    /** Moments done, counted and missed. */
    private data class Share(val done: Int, val total: Int, val missed: Int) {
        operator fun plus(o: Share) = Share(done + o.done, total + o.total, missed + o.missed)
    }

    /**
     * The moments of one routine on the days [fromDay, toDay), up to now. Of a count routine's period
     * that is still going nothing is missed yet.
     */
    private fun share(r: Routine, logs: List<RoutineLog>, fromDay: LocalDate, toDay: LocalDate, now: LocalDateTime, weekStart: Int): Share {
        var done = 0
        var missed = 0
        var total = 0
        val today = now.toLocalDate()
        val last = minOf(toDay, today.plusDays(1))
        var d = fromDay
        if (r.isCount) {
            // Counted in times, as the list shows it ("1 of 2"), the period still running too
            // (Wim, 2026-12-16: Sport read "0 of 0" while its routines said "0 of 2").
            val seen = HashSet<String>()
            val period = Routines.pastPeriod(r, logs, now, weekStart)
            while (d.isBefore(last)) {
                val (p, state) = period(d)
                d = d.plusDays(1)
                if (!seen.add(p.from)) continue
                val over = p.to <= today.toString()
                if (over && Routines.beforeCreated(r, p)) continue
                val did = minOf(p.done, p.target)
                done += did
                // Paused in it: what was done counts, the rest wasn't missed.
                if (over && state == "none") {
                    total += did
                    continue
                }
                total += p.target
                if (over) missed += p.target - did
            }
            return Share(done, total, missed)
        }
        val states = Routines.pastStates(r, logs, now)
        while (d.isBefore(last)) {
            for (s in states(d)) {
                // Skipped moments and the ones still ahead today don't count.
                if (s.state == "skipped" || s.state == "open" || s.state == "planned") continue
                total++
                if (s.state == "done") done++
            }
            d = d.plusDays(1)
        }
        return Share(done, total, total - done)
    }

    private fun pct(done: Int, total: Int): Int? = if (total == 0) null else Math.round(done * 100.0 / total).toInt()

    /**
     * Routines: the share done in the period (percent, null when nothing was due yet), the same for
     * the stretch before (whole days up to today's weekday or day of the month), and per category
     * its share, the biggest group first, at most four. Paused routines don't count.
     */
    fun routines(routines: List<Routine>, logs: List<RoutineLog>, w: StatsWindow, now: LocalDateTime, weekStart: Int): RoutineStats {
        val active = routines.filter { !it.paused }
        // Alle: from the first logged day on (at most a year back), not from the year 2000.
        val first = logs.mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }.minOrNull() ?: now.toLocalDate()
        val floor = maxOf(first, now.toLocalDate().minusDays(366))
        fun sum(a: LocalDate, b: LocalDate, list: List<Routine> = active): Share =
            list.fold(Share(0, 0, 0)) { acc, r -> acc + share(r, logs, a, b, now, weekStart) }
        val start = w.from.toLocalDate().let { if (w.prevFrom == null && it.isBefore(floor)) floor else it }
        val cur = sum(start, w.to.toLocalDate())
        val before = w.prevFrom?.let { pf ->
            val pt = w.prevTo!!
            val end = pt.toLocalDate().let { if (pt.isAfter(it.atStartOfDay())) it.plusDays(1) else it }
            sum(pf.toLocalDate(), end)
        }
        // A bar per category like Taken's and Tijd's (Wim, 2026-12-14): its size = moments done; the
        // legend shows "done of total". More than five fold the smallest into Overig. A category with
        // nothing due in the period still shows, at 0, so it can be picked (Wim, 2026-12-16: Sport).
        val parts = active.groupBy { it.category }.map { (cat, list) ->
            val (d, t) = sum(start, w.to.toLocalDate(), list)
            Triple(cat, d, t)
        }.sortedWith(compareByDescending<Triple<String, Int, Int>> { it.second }.thenByDescending { it.third }.thenBy { it.first })
        val rest = if (parts.size > MAX) parts.drop(MAX - 1) else emptyList()
        val shown = (if (rest.isEmpty()) parts else parts.take(MAX - 1)).map { (k, d, t) -> StatsPart(k, d.toLong(), t) }
        val other = if (rest.isEmpty()) emptyList() else listOf(StatsPart(OTHER, rest.sumOf { it.second }.toLong(), rest.sumOf { it.third }, rest.map { it.first }))
        return RoutineStats(pct(cur.done, cur.total), before?.let { pct(it.done, it.total) }, cur.done, cur.total, shown + other, cur.missed)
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
