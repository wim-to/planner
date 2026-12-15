package to.wim.planner.data.model

import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * One project's goal read-out, all in minutes. [planned] and [toPlan] null: the week's slots are
 * not known (not loaded), so only what is left to do shows. [barDone] / [barPlanned]: the shares
 * (0–1) of the bar that are tracked and planned. [past]: the week is over, nothing is left to plan.
 */
data class GoalRow(
    val goal: Long,
    val tracked: Long,
    val left: Long,
    val planned: Long?,
    val toPlan: Long?,
    val state: State,
    val extra: Long,
    val barDone: Float,
    val barPlanned: Float,
    val past: Boolean = false,
) {
    /** DONE: goal reached ([extra] over it); PLANNED: everything left is planned; OPEN: still to plan. */
    enum class State { DONE, PLANNED, OPEN }
}

/** What is left over all projects with a goal; [toPlan] null when the week's slots are not all loaded. */
data class GoalTotal(val left: Long, val toPlan: Long?, val past: Boolean)

data class WeekGoals(val rows: Map<String, GoalRow> = emptyMap(), val total: GoalTotal? = null)

/**
 * A project's weekly goal (Wim, 2026-12-15; spec section 6, "Weekdoel"): hours per week set on the
 * project. Tijd then shows per project what is still to do ("te presteren": the goal minus the time
 * tracked that week, a running timer included) and what is still to plan ("in te plannen": that,
 * minus the project's blocks, every timed event with that project, from now to the end of the
 * week). Windows/web: weekGoal.js.
 */
object WeekGoal {
    /** The most hours a week holds. */
    const val MAX = 168.0

    /** A new slot dragged from a project's card: its usual length in minutes. */
    const val USUAL_SLOT = 120

    /** A weekly goal as stored on the project: hours (quarters), or null when there is none. */
    fun normalize(v: Double?): Double? {
        if (v == null || v.isNaN() || v.isInfinite() || v <= 0) return null
        return minOf(MAX, (v * 4).roundToLong() / 4.0)
    }

    /** What a person typed ("7,5", "20"): hours, or null when it is no number above zero. */
    fun parse(text: String?): Double? = normalize(text?.trim()?.replace(',', '.')?.toDoubleOrNull())

    /** The goal as a person types it: "20", "7.5". */
    fun text(v: Double?): String {
        val n = normalize(v) ?: return ""
        return if (n == Math.floor(n)) n.toLong().toString() else n.toString()
    }

    /** The periods a weekly goal shows in: a whole week (this, last, next). */
    val PERIODS: List<TimePeriod.Kind> = listOf(TimePeriod.Kind.WEEK, TimePeriod.Kind.LAST_WEEK, TimePeriod.Kind.NEXT_WEEK)

    fun inPeriod(p: TimePeriod): Boolean = TimePeriods.normalize(p).kind in PERIODS

    /** A project whose goal counts: it tracks time (Notion or Toggl) and has a goal. */
    fun has(p: Project): Boolean = TimePeriods.tracks(p) && normalize(p.weekGoal) != null

    /**
     * The project whose planned time a block is ([EventKinds.projectId]: a former time slot's, else
     * the one kept on the event, so also a meeting with guests that has a project). Null for a
     * whole-day event, a routine moment, a status event, an invitation you declined and an event
     * without a (known) project (redesign: Afspraak = Tijdslot, Wim, 2026-12-15).
     */
    fun blockProjectId(e: CalEvent, settings: PlannerSettings): String? {
        if (e.allDay || e.routineId != null || StatusEvents.isStatus(e)) return null
        if (e.declined) return null
        return EventKinds.projectId(e, settings)?.takeIf { settings.project(it) != null }
    }

    /**
     * Minutes of blocks per project inside [from, to): only the part of a block inside it counts,
     * so of a block that is going on now only what is still to come (what is over counts when it was
     * tracked). [skip]: the key of an event left out (the one being edited).
     */
    fun plannedBlockMinutes(events: List<CalEvent>, settings: PlannerSettings, from: Long, to: Long, skip: String? = null): Map<String, Long> {
        val out = HashMap<String, Long>()
        val seen = HashSet<String>()
        for (e in events) {
            if (skip != null && e.key == skip) continue
            val id = blockProjectId(e, settings) ?: continue
            if (!seen.add(e.calendarId + "/" + e.id)) continue
            val start = maxOf(from, e.start)
            val end = minOf(to, e.end)
            if (end > start) out[id] = (out[id] ?: 0) + (end - start) / Dates.MINUTE
        }
        return out
    }

    fun row(goalMinutes: Long, tracked: Long, planned: Long?, past: Boolean = false): GoalRow {
        val goal = goalMinutes.coerceAtLeast(0)
        val done = tracked.coerceAtLeast(0)
        val left = (goal - done).coerceAtLeast(0)
        val plan = planned?.coerceIn(0, left)
        val toPlan = plan?.let { left - it }
        val state = when {
            left <= 0 -> GoalRow.State.DONE
            toPlan != null && toPlan <= 0 -> GoalRow.State.PLANNED
            else -> GoalRow.State.OPEN
        }
        return GoalRow(
            goal = goal, tracked = done, left = left, planned = plan, toPlan = toPlan, state = state,
            extra = (done - goal).coerceAtLeast(0),
            barDone = if (goal > 0) minOf(1f, done.toFloat() / goal) else 0f,
            barPlanned = if (goal > 0) (plan ?: 0).toFloat() / goal else 0f,
            past = past,
        )
    }

    /**
     * The goals of a week. [minutes]: tracked minutes per project in the period; [from]/[to]: the
     * period's week; [loadedFrom]/[loadedTo]: the stretch of the calendar that is loaded. Slots
     * count from [now] (a week that is over has none left; next week counts whole).
     */
    fun week(
        settings: PlannerSettings,
        minutes: Map<String, Long>,
        events: List<CalEvent>,
        period: TimePeriod,
        from: Long,
        to: Long,
        now: Long,
        loadedFrom: Long,
        loadedTo: Long,
    ): WeekGoals {
        if (!inPeriod(period)) return WeekGoals()
        val withGoal = settings.projects.filter(::has)
        if (withGoal.isEmpty()) return WeekGoals()
        val start = maxOf(from, now)
        val past = start >= to
        val known = past || (loadedTo > loadedFrom && loadedFrom <= start && loadedTo >= to)
        val slots = if (known && !past) plannedBlockMinutes(events, settings, start, to) else emptyMap()
        val rows = LinkedHashMap<String, GoalRow>()
        var left = 0L
        var toPlan = 0L
        for (p in withGoal) {
            val r = row((normalize(p.weekGoal)!! * 60).roundToLong(), minutes[p.id] ?: 0, if (known) slots[p.id] ?: 0 else null, past)
            rows[p.id] = r
            left += r.left
            toPlan += r.toPlan ?: 0
        }
        return WeekGoals(rows, GoalTotal(left, if (known) toPlan else null, past))
    }

    /**
     * For the appointment form with a project: what is still to plan of [project]'s weekly goal once
     * the block [start] up to [end] is saved. [tracked]: the project's minutes tracked in the block's
     * week [from] up to [to]; [skip]: the key of the event being edited (it counts as this block).
     * Null without a goal, for a block that is over or outside that week, and while the week is not
     * all loaded (Windows/web: goalAfterSlot).
     */
    fun afterBlock(
        project: Project?,
        settings: PlannerSettings,
        tracked: Long,
        events: List<CalEvent>,
        start: Long,
        end: Long,
        from: Long,
        to: Long,
        now: Long,
        loadedFrom: Long,
        loadedTo: Long,
        skip: String? = null,
    ): GoalRow? {
        if (project == null || !has(project)) return null
        if (end <= start || end <= now || start < from || start >= to) return null
        if (loadedTo <= loadedFrom || loadedFrom > from || loadedTo < to) return null
        val since = maxOf(from, now)
        val planned = plannedBlockMinutes(events, settings, since, to, skip)[project.id] ?: 0
        val own = ((minOf(end, to) - maxOf(start, since)) / Dates.MINUTE).coerceAtLeast(0)
        return row((normalize(project.weekGoal)!! * 60).roundToLong(), tracked, planned + own)
    }

    /**
     * How long a new time slot dragged from a project's card is: the usual length, shorter when less
     * is still to plan (at least a quarter, in quarters).
     */
    fun dragSlotMinutes(row: GoalRow?, usual: Int = USUAL_SLOT): Int {
        val toPlan = row?.toPlan ?: return usual
        if (toPlan <= 0) return usual
        return (ceil(toPlan / 15.0) * 15).toInt().coerceIn(15, usual)
    }
}
