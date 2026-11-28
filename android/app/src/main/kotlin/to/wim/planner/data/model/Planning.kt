package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

/** A planned range: [start, end) in epoch ms. For all day, start is 00:00 and end the next day's 00:00. */
data class Plan(val start: Long, val end: Long, val allDay: Boolean)

/** Planning values as stored on a task (`ps`/`pe`, spec section 4). */
data class PlanValues(val ps: String?, val pe: String?)

object Planning {
    const val SNAP_MINUTES = 15

    /** The task's planning as a range, or null when it is not planned. */
    fun planOf(ps: String?, pe: String?, zone: ZoneId): Plan? {
        if (ps.isNullOrBlank()) return null
        val start = Dates.parse(ps, zone) ?: return null
        return if (Dates.isDateOnly(ps)) {
            val last = pe?.takeIf { Dates.isDateOnly(it) }?.let { Dates.parse(it, zone) } ?: start
            Plan(start, Dates.startOfDay(Dates.dayOf(maxOf(last, start), zone).plusDays(1), zone), true)
        } else {
            val end = Dates.parse(pe, zone)?.takeIf { it > start } ?: (start + Dates.HOUR)
            Plan(start, end, false)
        }
    }

    fun planOf(task: Task, zone: ZoneId): Plan? = planOf(task.ps, task.pe, zone)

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
        return PlanValues(Dates.offsetIso(plan.start, zone), Dates.offsetIso(plan.end, zone))
    }

    /** Rounds [ms] to the nearest [minutes] step of the local clock (15-min grid when dragging). */
    fun snap(ms: Long, zone: ZoneId, minutes: Int = SNAP_MINUTES): Long {
        val day = Dates.dayOf(ms, zone)
        val dayStart = Dates.startOfDay(day, zone)
        val step = minutes * Dates.MINUTE
        val snapped = dayStart + ((ms - dayStart).toDouble() / step).roundToLong() * step
        return snapped
    }

    /** Snaps a minute-of-day to the grid and keeps it inside the day. */
    fun snapMinute(minute: Int, step: Int = SNAP_MINUTES): Int =
        (Math.round(minute / step.toDouble()) * step).toInt().coerceIn(0, 24 * 60 - step)
}

/** Deadline groups of the Taken list, in time order (spec section 6). */
sealed interface DeadlineGroup {
    data object Late : DeadlineGroup

    data class Day(val day: LocalDate) : DeadlineGroup

    data object ThisWeek : DeadlineGroup

    data object NextWeek : DeadlineGroup

    data object Later : DeadlineGroup

    data object NoDeadline : DeadlineGroup
}

data class TaskGroup(
    val group: DeadlineGroup,
    /** Tasks still to plan. */
    val open: List<Task>,
    /** Tasks with this deadline that are already planned (collapsed behind "N ingepland"). */
    val planned: List<Task>,
)

object TaskGrouping {
    /**
     * Groups [tasks] by deadline, the same rule as Windows and the website: Te laat; Vandaag, Morgen and
     * every other [visible] day from today, each on its own; Deze week (the rest of this week);
     * Volgende week (next calendar week); Later; Zonder deadline. Empty groups are left out.
     * Within a group: deadline, project order, title.
     */
    fun group(
        tasks: List<Task>,
        today: LocalDate,
        visible: List<LocalDate>,
        weekStart: Int,
        projectOrder: List<String>,
        isPlanned: (Task) -> Boolean,
    ): List<TaskGroup> {
        val days = (visible.filter { it >= today } + today + today.plusDays(1)).toSet()
        val endOfWeek = Dates.weekStartOf(today, weekStart).plusDays(6)
        val nextWeekEnd = endOfWeek.plusDays(7)
        val order = { t: Task -> projectOrder.indexOf(t.projectId).let { if (it < 0) 999 else it } }
        val sorted = tasks.sortedWith(
            compareBy<Task>({ it.deadlineFull ?: it.deadline ?: "9999" }, order, { it.title.lowercase() }),
        )
        val keyed = LinkedHashMap<DeadlineGroup, MutableList<Task>>()
        fun put(g: DeadlineGroup, t: Task) = keyed.getOrPut(g) { mutableListOf() }.add(t)
        for (t in sorted) {
            val d = Dates.parseDay(t.deadline)
            val g = when {
                d == null -> DeadlineGroup.NoDeadline
                d < today -> DeadlineGroup.Late
                d in days -> DeadlineGroup.Day(d)
                d <= endOfWeek -> DeadlineGroup.ThisWeek
                d <= nextWeekEnd -> DeadlineGroup.NextWeek
                else -> DeadlineGroup.Later
            }
            put(g, t)
        }
        // In time order: a day group by its day, Deze week and Volgende week by their first deadline (after a day group on the same day).
        val first = { list: List<Task> -> list.mapNotNull { Dates.parseDay(it.deadline) }.minOrNull()?.toEpochDay() ?: 0L }
        val rank = { g: DeadlineGroup, list: List<Task> ->
            when (g) {
                DeadlineGroup.Late -> Long.MIN_VALUE
                is DeadlineGroup.Day -> g.day.toEpochDay() * 2
                DeadlineGroup.ThisWeek, DeadlineGroup.NextWeek -> first(list) * 2 + 1
                DeadlineGroup.Later -> Long.MAX_VALUE - 1
                DeadlineGroup.NoDeadline -> Long.MAX_VALUE
            }
        }
        return keyed.entries.sortedBy { rank(it.key, it.value) }.map { (g, list) ->
            TaskGroup(g, list.filterNot(isPlanned), list.filter(isPlanned))
        }
    }
}
