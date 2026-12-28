package to.wim.planner.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.ZoneId

/** Which date of a task Taken's date filter looks at; [id] is what this device stores (as Windows). */
enum class TaskDateField(val id: String) { DEADLINE("deadline"), PLANNING("planning") }

/** The periods of Taken's date filter, relative to today; [id] is what this device stores (as Windows). */
enum class TaskDateRange(val id: String) {
    // The same periods and order as Tijd and Routines (Wim, 2026-12-14), plus Taken's own Achterstallig and Zonder datum.
    TODAY("today"),
    LAST_MONTH("lastMonth"),
    LAST_WEEK("lastWeek"),
    THIS_WEEK("thisWeek"),
    NEXT_WEEK("nextWeek"),
    THIS_MONTH("thisMonth"),
    OVERDUE("overdue"),
    NONE("none"),
    CUSTOM("custom"),
    ANY("any"),
    ;

    /** The shared period this range is (Taken's bar buttons and the summary), or null for Achterstallig and Zonder datum. */
    val kind: TimePeriod.Kind?
        get() = when (this) {
            TODAY -> TimePeriod.Kind.DAY
            LAST_MONTH -> TimePeriod.Kind.LAST_MONTH
            LAST_WEEK -> TimePeriod.Kind.LAST_WEEK
            THIS_WEEK -> TimePeriod.Kind.WEEK
            NEXT_WEEK -> TimePeriod.Kind.NEXT_WEEK
            THIS_MONTH -> TimePeriod.Kind.MONTH
            CUSTOM -> TimePeriod.Kind.CUSTOM
            ANY -> TimePeriod.Kind.ALL
            OVERDUE, NONE -> null
        }

    companion object {
        /** Taken's range for a shared period. */
        fun of(kind: TimePeriod.Kind): TaskDateRange = entries.first { it.kind == kind }

        /** The ranges Taken's bar shows as buttons (Deze week, Deze maand, Alle): they light no filter mark. */
        val QUICK = listOf(THIS_WEEK, THIS_MONTH, ANY)

        /**
         * As the filter lists them, from long ago to far ahead (Wim, 2026-12-17): Achterstallig, the
         * shared periods in their order, then Zonder datum, Aangepast and Alle.
         */
        val shownOrder: List<TaskDateRange> =
            listOf(OVERDUE) + TimePeriod.Kind.shownOrder.filter { it != TimePeriod.Kind.CUSTOM && it != TimePeriod.Kind.ALL }.map { of(it) } + listOf(NONE, CUSTOM, ANY)
    }
}

/** Taken's date filter: [field] in [range], or ([TaskDateRange.CUSTOM]) between [from] and [to] (both days included, either may be open). */
data class TaskDateFilter(
    val field: TaskDateField = TaskDateField.DEADLINE,
    val range: TaskDateRange = TaskDateRange.ANY,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
)

/**
 * The date filter of Taken (Wim, 2026-12-03): tasks by deadline or planning in a period relative to
 * today, without that date, or between two chosen days. Kept on this device only, like Taken's
 * other filters; the same rules as Windows' lib/taskRange.js and stored in the same shape
 * ({field, range, from, to}).
 */
object TaskRange {
    /** A stored date filter (JSON) to a valid one; anything unknown means "every date". */
    fun normalize(element: JsonElement?): TaskDateFilter {
        val o = element as? JsonObject ?: return TaskDateFilter()
        val str = { k: String -> (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content }
        val day = { k: String -> str(k)?.takeIf { DAY.matches(it) }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
        return TaskDateFilter(
            field = TaskDateField.entries.firstOrNull { it.id == str("field") } ?: TaskDateField.DEADLINE,
            range = TaskDateRange.entries.firstOrNull { it.id == str("range") } ?: TaskDateRange.ANY,
            from = day("from"),
            to = day("to"),
        )
    }

    fun decode(text: String?): TaskDateFilter =
        normalize(text?.let { runCatching { PlannerJson.parseToJsonElement(it) }.getOrNull() })

    fun encode(f: TaskDateFilter): String = jsonOf(
        "field" to f.field.id,
        "range" to f.range.id,
        "from" to (f.from?.toString() ?: ""),
        "to" to (f.to?.toString() ?: ""),
    ).toString()

    /** True when the date filter leaves tasks out. */
    fun on(f: TaskDateFilter): Boolean =
        f.range != TaskDateRange.ANY && !(f.range == TaskDateRange.CUSTOM && f.from == null && f.to == null)

    /** The [start, end) days of a range relative to [today] ([weekStart] 1 = Monday … 7 = Sunday), or null for any/none/custom. */
    fun rangeDays(range: TaskDateRange, today: LocalDate, weekStart: Int): Pair<LocalDate, LocalDate>? {
        val week = Dates.weekStartOf(today, weekStart)
        return when (range) {
            TaskDateRange.OVERDUE -> LocalDate.MIN to today
            TaskDateRange.TODAY -> today to today.plusDays(1)
            TaskDateRange.LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1) to today.withDayOfMonth(1)
            TaskDateRange.LAST_WEEK -> week.minusDays(7) to week
            TaskDateRange.THIS_WEEK -> week to week.plusDays(7)
            TaskDateRange.NEXT_WEEK -> week.plusDays(7) to week.plusDays(14)
            TaskDateRange.THIS_MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(1).plusMonths(1)
            else -> null
        }
    }

    /** The day of a date value: a day as it is, a moment as its day in [zone]. */
    private fun dayOf(value: String?, zone: ZoneId): LocalDate? {
        if (value.isNullOrBlank()) return null
        return if (Dates.isDateOnly(value)) Dates.parseDay(value) else Dates.parse(value, zone)?.let { Dates.dayOf(it, zone) }
    }

    /** An open task whose deadline is before [today]: Te laat. */
    fun isLate(task: Task, today: LocalDate, zone: ZoneId): Boolean =
        !task.done && dayOf(task.deadlineFull ?: task.deadline, zone)?.let { it < today } == true

    /**
     * True when [task] passes the date filter: its deadline or planning day in the range. Te laat is
     * never hidden by the period (Wim, 2026-12-16), on every platform.
     */
    fun passes(task: Task, f: TaskDateFilter, today: LocalDate, weekStart: Int, zone: ZoneId): Boolean {
        if (!on(f)) return true
        if (isLate(task, today, zone)) return true
        val day = dayOf(if (f.field == TaskDateField.PLANNING) task.ps else task.deadlineFull ?: task.deadline, zone)
        if (f.range == TaskDateRange.NONE) return day == null
        if (day == null) return false
        if (f.range == TaskDateRange.CUSTOM) return (f.from == null || day >= f.from) && (f.to == null || day <= f.to)
        val (a, b) = rangeDays(f.range, today, weekStart) ?: return true
        return day >= a && day < b
    }

    private val DAY = Regex("^\\d{4}-\\d{2}-\\d{2}$")
}
