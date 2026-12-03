package to.wim.planner.data.model

/**
 * Snapping a dragged task into a time slot of its project (desktop: snapTarget in planning.js).
 * Plain Kotlin, tested on the JVM.
 */
object SlotSnap {
    /**
     * A block of one day as drawn: a loose planned task ([taskId], [projectId]) or a slot of
     * [projectId] ([slot] true). Times in ms.
     */
    data class Item(val key: String, val start: Long, val end: Long, val projectId: String?, val slot: Boolean, val taskId: String? = null)

    /**
     * The block a task of [projectId] dropped at [start]..[end] snaps into: a loose task of the
     * same project or a slot of that project that overlaps the drop or touches it. Other projects
     * and other events never take it; the task's own block ([selfTaskId]) doesn't count. Most
     * overlap wins, then the nearest start. Null: an ordinary drop.
     */
    fun target(items: List<Item>, projectId: String?, start: Long, end: Long, selfTaskId: String?): Item? {
        if (projectId.isNullOrEmpty()) return null
        return items
            .filter { it.projectId == projectId && (it.slot || it.taskId != selfTaskId) && it.start <= end && it.end >= start }
            .maxWithOrNull(compareBy<Item> { minOf(it.end, end) - maxOf(it.start, start) }.thenByDescending { kotlin.math.abs(it.start - start) })
    }

    /**
     * The slot two tasks make: it starts at the earlier start and lasts as long as both together.
     * [a] and [b] are (start, length) in ms. Returns start to end.
     */
    fun merged(a: Pair<Long, Long>, b: Pair<Long, Long>): Pair<Long, Long> {
        val s = minOf(a.first, b.first)
        return s to s + a.second + b.second
    }
}
