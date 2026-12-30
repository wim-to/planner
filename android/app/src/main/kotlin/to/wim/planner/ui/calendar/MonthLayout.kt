package to.wim.planner.ui.calendar

/**
 * Where the items of one week of the month view go, as Google Calendar's month: an item on more
 * than one day of the week is one bar across those days, the rest a chip on their day. The bars go on
 * top, the one-day items under them, each of the two in the order of the calendars (Wim, 2026-12-30: a birthday above a
 * week-long bar left an empty line on the six other days). Each goes under all that is already on its days. A day whose
 * items need more lines than fit shows one line less and "+N more" on the last line. Plain, so it is unit tested.
 */
object MonthLayout {
    /** One bar or chip: the days it covers ([first]..[last], columns 0–6) and its line. */
    data class Bar<T>(val item: T, val first: Int, val last: Int, val line: Int)

    /** The bars that are shown, and per column how many items it leaves out ("+N more", 0 for none) and on which line that goes. */
    data class Week<T>(val bars: List<Bar<T>>, val hidden: IntArray, val moreLine: IntArray) {
        /** How many lines from the top the items of column [col] take, "+N more" included. */
        fun linesUsed(col: Int): Int =
            maxOf(if (hidden[col] > 0) moreLine[col] + 1 else 0, bars.filter { col in it.first..it.last }.maxOfOrNull { it.line + 1 } ?: 0)
    }

    /**
     * [days]: the items of each day of the week; an item on several days is the same [key] on each.
     * [order]: which goes first, among the items on several of the days and then among the others. [whole]: an item for
     * the whole day, before the ones with a time.
     * [fit]: the lines a day has room for. [folds]: what makes room first on a day with too much (all-day
     * events; Wim, 2026-12-29): one line less at a time, the last in the order first, until the rest fits or one is left. Only then
     * do the others fold.
     * The one-day items make room before a bar does: a long event that is gone on one of its days looks wrong (Wim,
     * 2026-12-30). Only where the bars alone are too many one makes room, on the days that are too full, and goes on
     * beside them, so no day says "+1 more" while it has room. A line left free above a
     * bar is used only by what would not fit otherwise.
     */
    fun <T> week(days: List<List<T>>, fit: Int, key: (T) -> String, order: Comparator<T>, folds: (T) -> Boolean = { false }, whole: (T) -> Boolean = { true }): Week<T> {
        val n = days.size
        data class Span(val item: T, val first: Int, val last: Int)
        val spans = LinkedHashMap<String, Span>()
        days.forEachIndexed { col, items ->
            items.forEach { item ->
                val k = key(item)
                val s = spans[k]
                spans[k] = if (s == null) Span(item, col, col) else s.copy(last = col)
            }
        }
        val sorted = spans.values.sortedWith(compareBy<Span>({ it.first == it.last }, { !whole(it.item) }).thenComparing({ it.item }, order))
        // Per day, which of [sorted] made room there.
        val out = List(n) { HashSet<Int>() }
        // The lines for items: "+N more" takes one too.
        fun room(col: Int) = if (out[col].isEmpty()) fit else fit - 1
        while (true) {
            val taken = List(n) { HashSet<Int>() }
            val placed = mutableListOf<Pair<Int, Bar<T>>>()
            fun place(index: Int, first: Int, last: Int) {
                val cols = first..last
                val under = cols.maxOf { c -> (taken[c].maxOrNull() ?: -1) + 1 }
                val line = if (cols.all { under < room(it) }) under else (0 until under).firstOrNull { l -> cols.none { l in taken[it] } } ?: under
                cols.forEach { taken[it] += line }
                placed += index to Bar(sorted[index].item, first, last, line)
            }
            sorted.forEachIndexed { index, s ->
                var from = s.first
                for (c in s.first..s.last) if (index in out[c]) {
                    if (from < c) place(index, from, c - 1)
                    from = c + 1
                }
                if (from <= s.last) place(index, from, s.last)
            }
            val on = List(n) { c -> placed.filter { (_, b) -> c in b.first..b.last } }
            // A day with too many items first, then one where a bar's other days push it too low.
            val full = (0 until n).firstOrNull { on[it].isNotEmpty() && on[it].size > room(it) }
            val low = (0 until n).firstOrNull { c -> on[c].any { (_, b) -> b.line >= room(c) } }
            when {
                // All-day items of that one day first, down to one all-day line; then what comes last. The bars stay longest.
                full != null -> {
                    val allDay = on[full].filter { (_, b) -> folds(b.item) }
                    val first = if (allDay.size > 1) allDay.filter { (i, _) -> sorted[i].first == sorted[i].last } else emptyList()
                    out[full] += first.ifEmpty { on[full] }.last().first
                }
                low != null -> out[low] += on[low].maxBy { (_, b) -> b.line }.first
                else -> return Week(
                    placed.map { it.second },
                    IntArray(n) { out[it].size },
                    IntArray(n) { c -> if (out[c].isEmpty()) 0 else (taken[c].maxOrNull() ?: -1) + 1 },
                )
            }
        }
    }

    /**
     * The all-day row of the day views: each page of [page] days laid out on its own, so an item on
     * the page before or after never pushes the shown page's items down a line (Wim, 2026-12-14:
     * an empty line above a lone all-day event wasted room). A bar over a page edge is cut there.
     */
    fun <T> pages(days: List<List<T>>, page: Int, key: (T) -> String, order: Comparator<T>): List<Bar<T>> =
        days.chunked(page).flatMapIndexed { p, chunk ->
            week(chunk, Int.MAX_VALUE, key, order).bars.map { it.copy(first = it.first + p * page, last = it.last + p * page) }
        }

    /** How many lines page [p] of [bars] uses (0 when it has none). */
    fun <T> linesOn(bars: List<Bar<T>>, page: Int, p: Int): Int =
        bars.filter { it.first / page == p }.maxOfOrNull { it.line + 1 } ?: 0
}
