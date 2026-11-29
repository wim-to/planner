package to.wim.planner.ui.drag

/**
 * Which slot or meeting a dragged task lands in. Plain Kotlin (no Android types) so it is tested on
 * the JVM. Positions are pixels inside one day column.
 */
object DropTargets {
    /** A slot or meeting as drawn: [left]..[right] and [top]..[bottom]; [takes] = it accepts tasks. */
    data class Area(val key: String, val left: Float, val right: Float, val top: Float, val bottom: Float, val takes: Boolean)

    /**
     * The area under ([x], [y]) that takes tasks. A finger just outside one (within [slop]) still
     * snaps onto it, the nearest one first, so a short meeting is easy to hit.
     */
    fun host(areas: List<Area>, x: Float, y: Float, slop: Float): String? {
        val open = areas.filter { it.takes && x >= it.left - slop && x <= it.right + slop }
        open.firstOrNull { x >= it.left && x <= it.right && y >= it.top && y <= it.bottom }?.let { return it.key }
        return open
            .map { it to distance(it, x, y) }
            .filter { it.second <= slop }
            .minByOrNull { it.second }
            ?.first?.key
    }

    private fun distance(a: Area, x: Float, y: Float): Float {
        val dx = maxOf(a.left - x, 0f, x - a.right)
        val dy = maxOf(a.top - y, 0f, y - a.bottom)
        return maxOf(dx, dy)
    }
}
