package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId

/**
 * The Planning widget when it is wide (Wim, 2026-12-05, kept in 2026-12-06's widget set): one
 * list of the coming days that runs on from the left column into the right one, like newspaper
 * columns, showing what fits without scrolling. Narrower than [TWO_COLUMNS_MIN_WIDTH_DP] it is one
 * column that scrolls.
 */
object PlanningColumns {
    /** Below this width (dp) each column would be too narrow for a title. */
    const val TWO_COLUMNS_MIN_WIDTH_DP = 260

    /** A line in a column: a day heading or an agenda item of that day. */
    sealed interface Line {
        val day: LocalDate

        data class Heading(override val day: LocalDate) : Line

        data class Item(override val day: LocalDate, val item: AgendaItem) : Line
    }

    fun twoColumns(widthDp: Float): Boolean = widthDp >= TWO_COLUMNS_MIN_WIDTH_DP

    /**
     * How high (dp) a line is drawn in the widget, a little on the safe side, for text at
     * [fontScale]. A heading at the top of a column has no space above it ([top]). An event lists
     * its tasks on a line each under it; one going on at [now] sits in a tonal block with padding.
     */
    fun height(line: Line, top: Boolean, fontScale: Float = 1f, now: Long = Long.MIN_VALUE): Float {
        val scale = maxOf(1f, fontScale)
        return when (line) {
            is Line.Heading -> (if (top) 2f else 12f) + 16f * scale
            is Line.Item -> {
                val tasks = line.item.tasks.size * TASK_LINE * scale
                when (WidgetLine.of(line.item, line.day, ZoneId.systemDefault())) {
                    WidgetLine.Kind.TASK -> 4f + 18f * scale
                    WidgetLine.Kind.ALL_DAY -> 6f + 20f * scale + tasks
                    WidgetLine.Kind.EVENT -> 6f + 36f * scale + tasks + (if (WidgetData.ongoing(line.item, now)) ONGOING_PADDING else 0f)
                }
            }
        }
    }

    /** A task line under an event (dp at font scale 1). */
    private const val TASK_LINE = 17f

    /** The tonal block around an event going on now adds this (dp). */
    private const val ONGOING_PADDING = 10f

    /**
     * [days] (from [Agenda.upcoming]) as [columns] columns of at most [heightDp] each, filled in
     * order: the first column, then the next. A day that runs on into the next column just
     * continues there, without its heading again (Wim, 2026-12-05); a heading never ends a column
     * on its own. What doesn't fit is left out.
     */
    fun flow(days: List<Pair<LocalDate, List<AgendaItem>>>, columns: Int, heightDp: Float, fontScale: Float = 1f, noHeading: LocalDate? = null, now: Long = Long.MIN_VALUE): List<List<Line>> {
        val result = List(columns) { mutableListOf<Line>() }
        var col = 0
        var used = 0f
        fun fits(line: Line, extra: Float = 0f) = used + height(line, result[col].isEmpty(), fontScale, now) + extra <= heightDp
        fun add(line: Line) {
            used += height(line, result[col].isEmpty(), fontScale, now)
            result[col] += line
        }
        fun nextColumn(): Boolean {
            if (col + 1 >= columns) return false
            col++
            used = 0f
            return true
        }
        for ((day, items) in days) {
            // Today needs no heading under a title that already is today's date (Wim, 2026-12-05).
            if (day != noHeading) {
            val heading = Line.Heading(day)
            val first = items.firstOrNull()?.let { Line.Item(day, it) }
            // The heading with at least its first item, else both in the next column.
            val firstHeight = first?.let { height(it, false, fontScale, now) } ?: 0f
            if (!fits(heading, firstHeight)) {
                if (!nextColumn() || !fits(heading, firstHeight)) return result
            }
            add(heading)
            }
            for (item in items) {
                val line = Line.Item(day, item)
                if (!fits(line)) {
                    if (!nextColumn() || !fits(line)) return result
                }
                add(line)
            }
        }
        return result
    }

    /**
     * How high (dp) a due task is drawn in Agenda en taken: its title with project and deadline
     * under it, and the 40dp play button when it can be timed ([play]).
     */
    fun dueHeight(play: Boolean, fontScale: Float = 1f): Float =
        maxOf(if (play) 44f else 32f, 4f + 36f * maxOf(1f, fontScale))

    /** How many of the rows with these [heights] fit, from the top, in [heightDp]. */
    fun fitting(heights: List<Float>, heightDp: Float): Int {
        var used = 0f
        heights.forEachIndexed { i, h ->
            used += h
            if (used > heightDp) return i
        }
        return heights.size
    }

    /**
     * Where the now marker goes in [items] (a day's list): before the first timed item that
     * starts after [now], or at the end when none does.
     */
    fun nowIndex(items: List<AgendaItem>, now: Long): Int =
        items.indexOfFirst { !it.allDay && it.start > now }.let { if (it < 0) items.size else it }
}
