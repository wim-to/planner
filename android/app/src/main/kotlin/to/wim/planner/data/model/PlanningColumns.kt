package to.wim.planner.data.model

import java.time.LocalDate

/**
 * The "Planning in twee kolommen" widget (Wim, 2026-12-05): one list of the coming days that runs
 * on from the left column into the right one, like newspaper columns, showing what fits without
 * scrolling. Narrower than [TWO_COLUMNS_MIN_WIDTH_DP] it is one column.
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
     * [fontScale]. A heading at the top of a column has no space above it ([top]).
     */
    fun height(line: Line, top: Boolean, fontScale: Float = 1f): Float {
        val (fixed, text) = when (line) {
            is Line.Heading -> (if (top) 2f else 12f) to 16f
            is Line.Item -> when (WidgetLine.of(line.item)) {
                WidgetLine.Kind.TASK -> 4f to 18f
                WidgetLine.Kind.ALL_DAY -> 6f to (if (line.item.tasks.isEmpty()) 20f else 52f)
                WidgetLine.Kind.EVENT -> 6f to (if (line.item.tasks.isEmpty()) 36f else 52f)
            }
        }
        return fixed + text * maxOf(1f, fontScale)
    }

    /**
     * [days] (from [Agenda.upcoming]) as [columns] columns of at most [heightDp] each, filled in
     * order: the first column, then the next. A day that runs on into the next column just
     * continues there, without its heading again (Wim, 2026-12-05); a heading never ends a column
     * on its own. What doesn't fit is left out.
     */
    fun flow(days: List<Pair<LocalDate, List<AgendaItem>>>, columns: Int, heightDp: Float, fontScale: Float = 1f, noHeading: LocalDate? = null): List<List<Line>> {
        val result = List(columns) { mutableListOf<Line>() }
        var col = 0
        var used = 0f
        fun fits(line: Line, extra: Float = 0f) = used + height(line, result[col].isEmpty(), fontScale) + extra <= heightDp
        fun add(line: Line) {
            used += height(line, result[col].isEmpty(), fontScale)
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
            val firstHeight = first?.let { height(it, false, fontScale) } ?: 0f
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
     * How high (dp) a due task is drawn in Agenda naast taken: its title, "Te laat" under it when
     * [late], and the 40dp play button when it can be timed ([play]).
     */
    fun dueHeight(late: Boolean, play: Boolean, fontScale: Float = 1f): Float =
        maxOf(if (play) 44f else 32f, 4f + (if (late) 36f else 20f) * maxOf(1f, fontScale))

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
