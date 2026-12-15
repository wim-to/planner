package to.wim.planner.data.model

/** Moving a row of a list by dragging its handle (the tasks of a time slot). */
object ListReorder {
    /**
     * Where the row that started at [from] belongs after being dragged [offset] pixels (rows
     * [rowHeight] high, [count] rows): it moves one place for every half row it passes.
     */
    fun target(from: Int, offset: Float, rowHeight: Float, count: Int): Int {
        if (count <= 0 || rowHeight <= 0f) return from
        val steps = kotlin.math.round(offset / rowHeight).toInt()
        return (from + steps).coerceIn(0, count - 1)
    }

    /**
     * How many places the row at [index] steps aside while the row from [from] is held over place
     * [to]: up one (-1) for the rows it passed going down, down one (+1) going up, else 0. The rows
     * make room, so the drop place shows (audit A-6).
     */
    fun shift(index: Int, from: Int, to: Int): Int = when {
        from < 0 || index == from -> 0
        index in (from + 1)..to -> -1
        index in to until from -> 1
        else -> 0
    }

    /**
     * How far (pixels, negative up) a page scrolls this frame while a row is held [y] pixels down a
     * viewport from [top] to [bottom]: [step] when within [edge] of either end, else nothing.
     */
    fun edgeScroll(y: Float, top: Float, bottom: Float, edge: Float, step: Float): Float = when {
        bottom - top <= edge * 2 -> 0f
        y < top + edge -> -step
        y > bottom - edge -> step
        else -> 0f
    }

    /** [list] with the item at [from] moved to [to]. */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }
}
