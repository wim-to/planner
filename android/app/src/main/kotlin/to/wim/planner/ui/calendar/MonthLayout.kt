package to.wim.planner.ui.calendar

/**
 * Where the items of one week of the month view go, as Google Calendar's month: an item on more
 * than one day of the week is one bar across those days, the rest a chip on their day; each takes
 * the lowest free line. A day whose items need more lines than fit shows one line less and
 * "+N more" on the last line. Plain, so it is unit tested.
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
     * [days]: the items of each day of the week in their own order (all-day first, then by start);
     * an item on several days is the same [key] on each. [fit]: the lines a day has room for.
     */
    fun <T> week(days: List<List<T>>, fit: Int, key: (T) -> String): Week<T> {
        val n = days.size
        // Each item once, with the columns it is on and its place on its first day.
        data class Span(val item: T, val first: Int, val last: Int, val order: Int)
        val spans = LinkedHashMap<String, Span>()
        days.forEachIndexed { col, items ->
            items.forEachIndexed { i, item ->
                val k = key(item)
                val s = spans[k]
                spans[k] = if (s == null) Span(item, col, col, i) else s.copy(last = col)
            }
        }
        // Longer bars first (they need one line across days), then by first day and the day's order.
        val sorted = spans.values.sortedWith(compareBy({ -(it.last - it.first) }, { it.first }, { it.order }))
        val taken = Array(n) { HashSet<Int>() }
        val placed = sorted.map { s ->
            var line = 0
            while ((s.first..s.last).any { line in taken[it] }) line++
            (s.first..s.last).forEach { taken[it] += line }
            Bar(s.item, s.first, s.last, line)
        }
        return cap(placed, n, fit)
    }

    /**
     * [placed] bars, each already on its line, over [n] columns, cut to [fit] lines a day: a day whose
     * items need more shows one line less and "+N more" on the last line, and a bar left out for one of
     * its days is left out on all of them. The day views' all-day row folds this way to three lines
     * (audit S-4), its routine moments as one-day bars under the others.
     */
    fun <T> cap(placed: List<Bar<T>>, n: Int, fit: Int): Week<T> {
        val taken = Array(n) { HashSet<Int>() }
        placed.forEach { b -> (b.first..b.last).forEach { if (it in 0 until n) taken[it] += b.line } }
        // Per day: all lines fit, or one line less and the last for "+N more".
        val short = (fit - 1).coerceAtLeast(0)
        val limit = IntArray(n) { c -> if (taken[c].isEmpty() || taken[c].max() < fit) fit else short }
        // A bar left out for one of its days is left out on all of them: those days need "+N more" too.
        var shown: List<Bar<T>>
        do {
            shown = placed.filter { b -> (b.first..b.last).all { b.line < limit[it] } }
            var changed = false
            (placed - shown.toSet()).forEach { b -> (b.first..b.last).forEach { if (limit[it] != short) { limit[it] = short; changed = true } } }
        } while (changed)
        val hidden = IntArray(n) { c -> placed.count { c in it.first..it.last } - shown.count { c in it.first..it.last } }
        val moreLine = IntArray(n) { c -> if (hidden[c] > 0) shown.filter { c in it.first..it.last }.maxOfOrNull { it.line + 1 } ?: 0 else 0 }
        return Week(shown, hidden, moreLine)
    }

    /**
     * The day views lay out the page before and after the visible one too, so a swipe slides them
     * in. A bar from an earlier page would then have its title off screen; cut it at each page
     * edge ([page] days) so every page's piece shows the title (Wim, 2026-12-05).
     */
    /**
     * The all-day row of the day views: each page of [page] days laid out on its own, so an item on
     * the page before or after never pushes the shown page's items down a line (Wim, 2026-12-14:
     * an empty line above a lone all-day event wasted room). A bar over a page edge is cut there.
     */
    fun <T> pages(days: List<List<T>>, page: Int, key: (T) -> String): List<Bar<T>> =
        days.chunked(page).flatMapIndexed { p, chunk ->
            week(chunk, Int.MAX_VALUE, key).bars.map { it.copy(first = it.first + p * page, last = it.last + p * page) }
        }

    /** How many lines page [p] of [bars] uses (0 when it has none). */
    fun <T> linesOn(bars: List<Bar<T>>, page: Int, p: Int): Int =
        bars.filter { it.first / page == p }.maxOfOrNull { it.line + 1 } ?: 0

    fun <T> splitPages(bars: List<Bar<T>>, page: Int): List<Bar<T>> = bars.flatMap { b ->
        (b.first / page..b.last / page).map { p ->
            b.copy(first = maxOf(b.first, p * page), last = minOf(b.last, p * page + page - 1))
        }
    }
}
