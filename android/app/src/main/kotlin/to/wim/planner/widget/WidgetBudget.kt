package to.wim.planner.widget

import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.WidgetLine

/**
 * How long a widget's scrolling list may get. Android hands a widget to the launcher in one message,
 * every row of its list included and once for each size the launcher keeps (upright and on its
 * side), and drops a message of more than about half a megabyte without telling the app: the widget then
 * goes empty or stays behind (Wim, 2026-12-20 and 12-30). So a list stops in time and says how much
 * more there is. The weights are measured, in bytes, a little on the high side. Plain, so it is unit tested.
 */
object WidgetBudget {
    /** What the lists of one widget may weigh together, over all its sizes: well under Android's limit (508 KB). */
    const val TOTAL = 400_000

    /** The frame, the title row and the "+N" line. */
    private const val FRAME = 8_000

    /** A day or group heading. */
    const val HEAD = 2_200
    const val TASK_ROW = 4_500
    const val ROUTINE_ROW = 5_300

    private const val EVENT = 4_300

    /** With half of the row that holds two of them ([to.wim.planner.data.model.WidgetData.rows]): that part is an estimate. */
    private const val ALL_DAY = 3_900
    private const val TASK = 3_000
    private const val INNER_TASK = 1_700

    /** What the lists in one of the widget's [sizes] may weigh. */
    fun perSize(sizes: Int): Int = TOTAL / sizes.coerceAtLeast(1) - FRAME

    /** What a text adds to its row (two bytes a letter): a title or address has no limit. */
    fun text(vararg texts: String?): Int = texts.sumOf { (it?.length ?: 0) * 2 }

    /** What the line of [a] weighs, drawn as [kind]. */
    fun line(a: AgendaItem, kind: WidgetLine.Kind): Int = text(a.title, a.event?.location) + when (kind) {
        WidgetLine.Kind.TASK -> TASK
        WidgetLine.Kind.ALL_DAY -> ALL_DAY
        WidgetLine.Kind.EVENT -> EVENT
    } + if (kind == WidgetLine.Kind.TASK) 0 else a.tasks.sumOf { INNER_TASK + text(it.title) }

    /** The [groups] that are shown (the last ones left out, or a part of one), how many items were [left] out, and what they weigh. */
    data class Cut<T>(val groups: List<List<T>>, val left: Int, val weight: Int)

    /** [groups] from the top for as far as they fit in [room], each with a heading; the first item always shows. */
    fun <T> cut(groups: List<List<T>>, room: Int, weight: (Int, T) -> Int): Cut<T> {
        val shown = mutableListOf<List<T>>()
        var used = 0
        for ((i, group) in groups.withIndex()) {
            val head = used + HEAD
            var sum = head
            val fits = group.takeWhile { item ->
                val next = sum + weight(i, item)
                val ok = next <= room || (sum == head && shown.isEmpty())
                if (ok) sum = next
                ok
            }
            // A heading without a line under it says nothing.
            if (fits.isEmpty() && group.isNotEmpty()) break
            shown += fits
            used = sum
            if (fits.size < group.size) break
        }
        return Cut(shown, groups.sumOf { it.size } - shown.sumOf { it.size }, used)
    }

    /** The room for the agenda above or beside a list that weighs [tasks]: at least half of [room], more where the tasks need less. */
    fun agendaRoom(room: Int, tasks: Int): Int = room - minOf(tasks, room / 2)
}
