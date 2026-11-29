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

    /** [list] with the item at [from] moved to [to]. */
    fun <T> move(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }
}
