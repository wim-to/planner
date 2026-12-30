package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

/** A planned range: [start, end) in epoch ms. For all day, start is 00:00 and end the next day's 00:00. */
/** [noEnd]: a moment with only a start; [end] is then only where it is drawn, and nothing is stored for it. */
data class Plan(val start: Long, val end: Long, val allDay: Boolean, val noEnd: Boolean = false)

/** Planning values as stored on a task (`ps`/`pe`, spec section 4). */
data class PlanValues(val ps: String?, val pe: String?)

object Planning {
    /**
     * Whether an open task's deadline has passed: a day once that day is over, a deadline with a
     * time once that moment is (Windows: isLate in lib/planning.js).
     */
    fun isLate(task: Task, now: Long, zone: ZoneId): Boolean {
        if (task.done) return false
        val value = task.deadlineFull ?: task.deadline ?: return false
        if (Dates.isDateOnly(value)) return Dates.parseDay(value)?.isBefore(Dates.dayOf(now, zone)) == true
        return (Dates.parse(value, zone) ?: return false) < now
    }

    /** How long the planning of a task that is no longer loaded stays in the planning document. */
    const val PLAN_KEEP_DAYS = 90L

    private fun planKey(id: String) = id.replace("-", "").lowercase()

    /**
     * The `plans` of the synced planning document without the plannings of tasks that are no
     * longer loaded (completed or deleted in their service) and that ended more than [days] before
     * [today], so the document does not keep growing (structure analysis 3, 2026-12-15). Only call
     * it after every source loaded. Returns the same map when nothing goes (Windows: prunePlans).
     */
    fun prunePlans(plans: Map<String, PlanValues>, loadedIds: Collection<String>, today: LocalDate, days: Long = PLAN_KEEP_DAYS): Map<String, PlanValues> {
        val loaded = loadedIds.mapTo(HashSet()) { planKey(it) }
        val limit = today.minusDays(days)
        val gone = plans.filter { (id, plan) ->
            if (planKey(id) in loaded) return@filter false
            val last = Dates.parseDay(plan.pe?.takeIf { it.isNotBlank() } ?: plan.ps)
            last == null || last.isBefore(limit)
        }.keys
        return if (gone.isEmpty()) plans else plans - gone
    }

    /** The same for the document's `deadlines` (task id to value): gone once that long past. */
    fun pruneDeadlines(deadlines: Map<String, String>, loadedIds: Collection<String>, today: LocalDate, days: Long = PLAN_KEEP_DAYS): Map<String, String> {
        val asPlans = deadlines.mapValues { PlanValues(it.value, null) }
        val kept = prunePlans(asPlans, loadedIds, today, days)
        return if (kept === asPlans) deadlines else deadlines.filterKeys { it in kept }
    }

    const val SNAP_MINUTES = 15

    /**
     * The room a task with a start and no end takes in the day grid (Wim, 2026-12-04): its block is
     * one row high, like a task in a time slot (a true quarter hour is too low for a line of text),
     * and the next item from half an hour on stands under it instead of beside it. The same as the
     * PC's `NO_END_MINUTES`.
     */
    const val NO_END_MINUTES = 30

    /**
     * A task planned at a moment with no end: its service keeps only a start (ClickUp's or Google's
     * due date as the planning, [TaskDates.SERVICE]), or its planning has no end (a Notion date with
     * a start time only). The same as the PC's `noEnd`.
     */
    fun noEnd(task: Task?): Boolean {
        val ps = task?.ps
        return !ps.isNullOrBlank() && !Dates.isDateOnly(ps) && (task.planIn == TaskDates.SERVICE || task.pe.isNullOrBlank())
    }

    /** The end a task takes in the day grid and lists: [NO_END_MINUTES] after its start when it has [noEnd]. */
    fun shownEnd(task: Task, plan: Plan): Long = if (!plan.allDay && noEnd(task)) plan.start + NO_END_MINUTES * Dates.MINUTE else plan.end

    /** The task's planning as a range, or null when it is not planned. */
    fun planOf(ps: String?, pe: String?, zone: ZoneId): Plan? {
        if (ps.isNullOrBlank()) return null
        val start = Dates.parse(ps, zone) ?: return null
        return if (Dates.isDateOnly(ps)) {
            val last = pe?.takeIf { Dates.isDateOnly(it) }?.let { Dates.parse(it, zone) } ?: start
            Plan(start, Dates.startOfDay(Dates.dayOf(maxOf(last, start), zone).plusDays(1), zone), true)
        } else {
            val end = Dates.parse(pe, zone)?.takeIf { it > start }
            Plan(start, end ?: (start + Dates.HOUR), false, noEnd = end == null)
        }
    }

    fun planOf(task: Task, zone: ZoneId): Plan? = planOf(task.ps, task.pe, zone)

    /**
     * Where a task dropped on a whole day in Planning starts (Wim, 2026-12-14): Planning has no hours,
     * so a task planned at a time keeps that time of day on [day]; null when it has no time (not
     * planned, or for whole days), and it gets the whole day. Windows: keepTimeOnDay in lib/planning.js.
     */
    fun keepTimeOnDay(task: Task, day: LocalDate, zone: ZoneId): Long? {
        val plan = planOf(task, zone)?.takeIf { !it.allDay } ?: return null
        val at = java.time.Instant.ofEpochMilli(plan.start).atZone(zone)
        return day.atTime(at.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
    }

    /** Whether [task] has times and takes a day or longer: it stands above the hours and can't be dropped on them. Windows: isLongTask. */
    fun isLong(task: Task, zone: ZoneId): Boolean = planOf(task, zone)?.let { !it.allDay && WholeDay.long(it.start, it.end) } == true

    /** [task], one of a day or longer ([isLong]), moved to start on [day]: both its times stay, also when the clock changes in between. */
    fun moveLong(task: Task, day: LocalDate, zone: ZoneId): Plan? {
        val plan = planOf(task, zone)?.takeIf { isLong(task, zone) } ?: return null
        val days = java.time.temporal.ChronoUnit.DAYS.between(Dates.dayOf(plan.start, zone), day)
        return plan.copy(
            start = Dates.moveToDay(plan.start, day, zone),
            end = Dates.moveToDay(plan.end, Dates.dayOf(plan.end, zone).plusDays(days), zone),
        )
    }

    /**
     * Whether [task], for whole days or a day or longer, already starts on [day]: dropping it there changes nothing.
     * [keepsTime]: Planning, where one with hours keeps its time too.
     */
    fun startsOn(task: Task, day: LocalDate, zone: ZoneId, keepsTime: Boolean): Boolean =
        planOf(task, zone)?.let { (it.allDay || keepsTime || isLong(task, zone)) && Dates.dayOf(it.start, zone) == day } == true

    /**
     * Niet ingepland on Taken (Wim, 2026-12-06): no planning, or one that ended before [today] (it has
     * to be planned again). The same rule as [inTaken] and Windows' lib/taskRange.js stillToPlan.
     */
    fun stillToPlan(task: Task, today: LocalDate, zone: ZoneId): Boolean {
        val plan = planOf(task, zone) ?: return true
        return plan.end <= Dates.startOfDay(today, zone)
    }

    /**
     * An open planned task whose planning ended before [today] (Wim, 2026-12-08): it stays in sight
     * on today, loose, in a time slot or with a meeting, until it is ticked off or planned again.
     * The same rule as [stillToPlan]; Windows: lib/planning.js plannedPast.
     */
    fun plannedPast(task: Task, today: LocalDate, zone: ZoneId): Boolean {
        if (task.done) return false
        val plan = planOf(task, zone) ?: return false
        return plan.end <= Dates.startOfDay(today, zone)
    }

    /**
     * Whether a [plannedPast] task also comes to [today] (Wim, 2026-12-12): only a task with a planning
     * and no deadline. One with a deadline stays on its own day only (it is in Taken). Windows:
     * lib/planning.js carriesOver.
     */
    fun carriesOver(task: Task, today: LocalDate, zone: ZoneId): Boolean =
        plannedPast(task, today, zone) && task.deadline.isNullOrBlank()

    /** A task belongs in Taken when it is not planned, or its planning is over before today. */
    fun inTaken(task: Task, now: Long, zone: ZoneId): Boolean {
        val plan = planOf(task, zone) ?: return true
        return plan.end <= Dates.startOfDay(Dates.dayOf(now, zone), zone)
    }

    /** What to store for [plan] (null = unplan). All day: first and last day; timed: offset ISO. */
    fun values(plan: Plan?, zone: ZoneId): PlanValues {
        if (plan == null) return PlanValues(null, null)
        if (plan.allDay) {
            val first = Dates.dayOf(plan.start, zone)
            val last = Dates.dayOf(plan.end - 1, zone).let { if (it < first) first else it }
            return PlanValues(first.toString(), if (last != first) last.toString() else null)
        }
        return PlanValues(Dates.offsetIso(plan.start, zone), if (plan.noEnd) null else Dates.offsetIso(plan.end, zone))
    }

    /** Rounds [ms] to the nearest [minutes] step of the local clock (15-min grid when dragging). */
    fun snap(ms: Long, zone: ZoneId, minutes: Int = SNAP_MINUTES): Long {
        val day = Dates.dayOf(ms, zone)
        val dayStart = Dates.startOfDay(day, zone)
        val step = minutes * Dates.MINUTE
        val snapped = dayStart + ((ms - dayStart).toDouble() / step).roundToLong() * step
        return snapped
    }

    /**
     * The start (minute of the day) of a block dropped with the finger at [fingerMinute], held
     * [grabMinute] below the block's own start (0 for a task from Taken). Rounded once to the
     * [step] grid, so it lands where the preview shows it, and kept inside the day: a block of
     * [duration] minutes starts at most that long before midnight (2 hours dropped at 23:30 start
     * at 22:00), never before 00:00. A block that already runs [overMidnight] (22:00 to 06:00) may
     * stay so: some of it stays on the day, and a negative minute is the day before.
     */
    fun dropMinute(fingerMinute: Double, grabMinute: Double, step: Int = SNAP_MINUTES, duration: Int = step, overMidnight: Boolean = false): Int {
        val minute = (Math.round((fingerMinute - grabMinute) / step) * step).toInt()
        return if (overMidnight) minute.coerceIn(step - duration, 24 * 60 - step) else minute.coerceIn(0, latestStart(duration))
    }

    private fun latestStart(duration: Int): Int = (24 * 60 - duration).coerceAtLeast(0)

    /**
     * The end (minute of the day) of a block whose bottom edge is dragged to [fingerMinute]: on the
     * [step] grid, at least one step after its start ([startMinute]) and not past midnight.
     */
    fun resizeMinute(startMinute: Int, fingerMinute: Double, step: Int = SNAP_MINUTES): Int =
        maxOf(startMinute + step, (Math.round(fingerMinute / step) * step).toInt()).coerceAtMost(24 * 60)

    /** Whether a block that ends at [end] can be resized in the day that ends at [dayEnd] (the PC's `resizable`). */
    fun resizesIn(end: Long, dayEnd: Long): Boolean = end <= dayEnd

    /** Snaps a minute-of-day to the grid and keeps a block of [duration] minutes inside the day. */
    fun snapMinute(minute: Int, step: Int = SNAP_MINUTES, duration: Int = step): Int =
        (Math.round(minute / step.toDouble()) * step).toInt().coerceIn(0, latestStart(duration))
}

/**
 * Deadline groups of the Taken list, in time order (spec section 6). Every group is a period
 * relative to today; [Done] holds complete tasks, shown only when Taken's filter asks for them.
 */
enum class DeadlineGroup { Late, Today, Tomorrow, RestOfWeek, NextWeek, WeekAfter, RestOfMonth, NextMonth, Later, NoDeadline, Done }

data class TaskGroup(
    val group: DeadlineGroup,
    /** Tasks still to plan. */
    val open: List<Task>,
    /** Tasks with this deadline that are already planned. */
    val planned: List<Task>,
)

/** Every filter of Taken (this device only): left-out projects, property filter (its status filter also shows complete tasks) and date filter. */
data class PanelTaskFilter(
    val hidden: Set<String> = emptySet(),
    val facets: Map<String, List<String>> = emptyMap(),
    val dates: TaskDateFilter = TaskDateFilter(),
    /**
     * Niet ingepland (true) or Alle: Taken's toggle, on its bar and in its filter. A view choice like
     * Tijd's period toggles, so it lights no filter mark and Wissen keeps it.
     */
    val unplanned: Boolean = false,
) {
    /** True when Taken's filter leaves anything out, for the dot on its button. */
    fun active(projectIds: Collection<String>): Boolean =
        hidden.any { it in projectIds } || Facets.on(facets) || TaskRange.on(dates)
}

object TaskGrouping {
    /** Why the Taken list is empty; each case gets one action. */
    enum class Empty { NO_SOURCE, ERROR, FILTERED, ALL_PLANNED, EMPTY }

    /**
     * Why there is nothing in Taken: no project has a task source (set one up), a source failed
     * to load ([errorKeys] of the load errors, "src:…" for a task source; retry), or there is
     * truly nothing open (add a task). With Niet ingepland on ([unplanned]) and nothing left: every
     * task is planned (the toggle is a view choice, not a filter to clear). [filtered]: Taken's filter
     * leaves something out, so nothing here doesn't mean nothing open (as Windows' tasksState).
     */
    fun emptyCase(projects: List<Project>, errorKeys: Collection<String>, unplanned: Boolean = false, filtered: Boolean = false): Empty = when {
        projects.none { it.sources.isNotEmpty() } -> Empty.NO_SOURCE
        errorKeys.any { it.startsWith("src:") } -> Empty.ERROR
        filtered -> Empty.FILTERED
        unplanned -> Empty.ALL_PLANNED
        else -> Empty.EMPTY
    }

    /** The exclusive end of each period (Te laat … Volgende maand), never before the end of the one before. */
    private fun ends(today: LocalDate, weekStart: Int): List<LocalDate> {
        val weekEnd = Dates.weekStartOf(today, weekStart).plusDays(7)
        val monthEnd = today.withDayOfMonth(1).plusMonths(1)
        val ends = mutableListOf(today, today.plusDays(1), today.plusDays(2), weekEnd, weekEnd.plusDays(7), weekEnd.plusDays(14), monthEnd, monthEnd.plusMonths(1))
        for (i in 1 until ends.size) if (ends[i] < ends[i - 1]) ends[i] = ends[i - 1]
        return ends
    }

    private fun groupIn(ends: List<LocalDate>, day: LocalDate): DeadlineGroup {
        val i = ends.indexOfFirst { day < it }
        return DeadlineGroup.entries[if (i < 0) ends.size else i]
    }

    /** The group [day] falls in, as a deadline on that day would. Windows: dayBucket. */
    fun groupOf(day: LocalDate, today: LocalDate, weekStart: Int): DeadlineGroup = groupIn(ends(today, weekStart), day)

    /**
     * Groups [tasks] by deadline, the same rule as Windows and the website: Te laat, Vandaag, Morgen,
     * Rest van deze week, Volgende week, Over twee weken, Rest van deze maand, Volgende maand, Later,
     * Zonder deadline. Each period starts where the one before ends, so a deadline lands in exactly
     * one. Complete tasks go in a last group of their own, Voltooid. Empty groups are left out.
     * Within a group: deadline, project order, title; Zonder deadline by planning first. A deadline with a time counts on its day in
     * [zone]; a date-only deadline is that date.
     */
    fun group(
        tasks: List<Task>,
        today: LocalDate,
        weekStart: Int,
        projectOrder: List<String>,
        zone: ZoneId = ZoneId.systemDefault(),
        isPlanned: (Task) -> Boolean,
    ): List<TaskGroup> {
        val ends = ends(today, weekStart)
        val order = { t: Task -> projectOrder.indexOf(t.projectId).let { if (it < 0) 999 else it } }
        // Deadline, then planning (Wim, 2026-12-11; Zonder deadline thus goes by planning, 2026-12-06),
        // then the project's place in the settings, then title (Windows: deadlineBuckets).
        val sorted = tasks.sortedWith(TaskOrder.comparator(zone, compareBy(order)))
        val keyed = sorted.groupBy { t ->
            val d = Dates.localDay(t.deadlineFull ?: t.deadline, zone)
            if (t.done) {
                DeadlineGroup.Done
            } else if (d == null) {
                DeadlineGroup.NoDeadline
            } else {
                groupIn(ends, d)
            }
        }
        return DeadlineGroup.entries.mapNotNull { g ->
            keyed[g]?.let { found ->
                TaskGroup(g, found.filterNot(isPlanned), found.filter(isPlanned))
            }
        }
    }

    /**
     * Whether Taken lists [t]: open (or complete when the status filter picks its status,
     * [Facets.doneChosen]), not calendar-only ([TaskDates]), its project not left out by Taken's own filter
     * ([hidden]) and passing its property filter ([filter], [Facets]).
     */
    fun inPanel(t: Task, hidden: Set<String>, filter: Map<String, List<String>> = emptyMap()): Boolean =
        (!t.done || Facets.doneChosen(t, filter)) && !t.calendarOnly && t.projectId !in hidden && Facets.passes(t, filter, Facets::taskFacets)

    /** [inPanel] and Taken's date filter ([TaskRange]): every filter of Taken, as on Windows. */
    fun inPanel(t: Task, f: PanelTaskFilter, today: LocalDate, weekStart: Int, zone: ZoneId): Boolean =
        inPanel(t, f.hidden, f.facets) && TaskRange.passes(t, f.dates, today, weekStart, zone) &&
            (!f.unplanned || Planning.stillToPlan(t, today, zone))

    /**
     * The Taken widget: only the groups with tasks still to plan (a group of planned tasks only
     * would be a heading with nothing under it).
     */
    fun forWidget(groups: List<TaskGroup>): List<TaskGroup> = groups.filter { it.open.isNotEmpty() }

    /** The "Agenda en taken" widget: every open task that is late or due today, planned or not. */
    fun dueToday(tasks: List<Task>, today: LocalDate, weekStart: Int, projectOrder: List<String>, zone: ZoneId = ZoneId.systemDefault()): List<TaskGroup> =
        group(tasks, today, weekStart, projectOrder, zone) { false }.filter { it.group == DeadlineGroup.Late || it.group == DeadlineGroup.Today }
}
