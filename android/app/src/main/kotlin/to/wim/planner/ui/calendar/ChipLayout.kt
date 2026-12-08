package to.wim.planner.ui.calendar

import kotlin.math.floor

/**
 * How the tasks of an event fit in its block (Wim, 2026-12-08: a slot keeps its length, so a short
 * one must still show its tasks). Same rule as chipLayout in windows/src/lib/planning.js.
 */
object ChipLayout {
    /** [time]: the time line shows; [header]: tasks on the title's line; [rows]: tasks per line under the title. */
    data class Layout(val time: Boolean, val header: Int, val rows: List<Int>)

    /**
     * [count] tasks in a block [height] high, the title taking [title] and every line under it
     * [line] (any one unit). Room for all tasks and the time: one task per line under the time.
     * Room for the tasks only: the time goes. More tasks than lines: they share the lines side by
     * side, equally wide, the first lines taking one more. No line under the title: the tasks share
     * the title's line.
     */
    fun of(height: Float, count: Int, title: Float, line: Float): Layout {
        val free = floor((height - title) / line).toInt().coerceAtLeast(0)
        return when {
            count == 0 -> Layout(free >= 1, 0, emptyList())
            free == 0 -> Layout(false, count, emptyList())
            count < free -> Layout(true, 0, List(count) { 1 })
            count == free -> Layout(false, 0, List(count) { 1 })
            else -> Layout(false, 0, List(free) { i -> count / free + if (i < count % free) 1 else 0 })
        }
    }

    /**
     * Where a task dropped at a point goes among the [count] tasks as [layout] draws them:
     * [below] is how many lines under the title the point is (negative: on the title's line),
     * [x] how far across the block (0 to 1).
     */
    fun indexAt(layout: Layout, count: Int, below: Float, x: Float): Int {
        if (layout.header > 0) {
            // The title and each task take an equal part of the line.
            val n = layout.header
            return (0 until n).count { k -> (k + 1.5f) / (n + 1) < x }.coerceAtMost(count)
        }
        val at = below - if (layout.time) 1f else 0f
        if (at < 0f) return 0
        val r = floor(at).toInt()
        if (r >= layout.rows.size) return count
        val before = layout.rows.take(r).sum()
        val n = layout.rows[r]
        val inRow = if (n == 1) (if (at - r > 0.5f) 1 else 0) else (0 until n).count { j -> (j + 0.5f) / n < x }
        return (before + inRow).coerceAtMost(count)
    }
}
