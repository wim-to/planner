package to.wim.planner.ui.calendar

/**
 * Where the items of one week of the month view go, as Google Calendar's month: an item on more
 * than one day of the week is one bar across those days, the rest a chip on their day. Each goes under
 * all that is already on its days, so every day keeps the same order (the calendars'; Wim, 2026-12-29). A day whose items need more lines than fit shows one line less and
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
     * [days]: the items of each day of the week; an item on several days is the same [key] on each.
     * [order]: which goes first. [whole]: an item for the whole day; of the others the ones that run over
     * midnight go before those of one day, or they would leave empty lines on their second day.
     * [fit]: the lines a day has room for. [folds]: what makes room first on a day with too much (all-day
     * events; Wim, 2026-12-29): one line less at a time, the last in the order first, until the rest fits or one is left. Only then
     * do the others fold.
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
        val left = spans.values.sortedWith(compareBy<Span>({ !whole(it.item) }, { !whole(it.item) && it.first == it.last }).thenComparing({ it.item }, order)).toMutableList()
        val folded = IntArray(n)
        while (true) {
            val used = IntArray(n)
            val placed = left.map { s ->
                val line = (s.first..s.last).maxOf { used[it] }
                (s.first..s.last).forEach { used[it] = line + 1 }
                Bar(s.item, s.first, s.last, line)
            }
            // A day with too much (its "+N more" takes a line too) that still has more than one to fold.
            val drop = (0 until n).firstNotNullOfOrNull { c ->
                if (used[c] + (if (folded[c] > 0) 1 else 0) <= fit) null
                else left.filter { c in it.first..it.last && folds(it.item) }.takeIf { it.size > 1 }?.last()
            } ?: return cap(placed, n, fit, folded)
            left -= drop
            (drop.first..drop.last).forEach { folded[it]++ }
        }
    }

    /**
     * [placed] bars, each already on its line, over [n] columns, cut to [fit] lines a day: a day whose
     * items need more shows one line less and "+N more" on the last line, and a bar left out for one of
     * its days is left out on all of them. The day views' all-day row folds this way (audit S-4).
     * [folded]: how many of each day's items were left out before, which "+N more" counts too.
     */
    fun <T> cap(placed: List<Bar<T>>, n: Int, fit: Int, folded: IntArray = IntArray(n)): Week<T> {
        val taken = Array(n) { HashSet<Int>() }
        placed.forEach { b -> (b.first..b.last).forEach { if (it in 0 until n) taken[it] += b.line } }
        // Per day: all lines fit, or one line less and the last for "+N more".
        val short = (fit - 1).coerceAtLeast(0)
        val limit = IntArray(n) { c -> if (folded[c] == 0 && (taken[c].isEmpty() || taken[c].max() < fit)) fit else short }
        // A bar left out for one of its days is left out on all of them: those days need "+N more" too.
        var shown: List<Bar<T>>
        do {
            shown = placed.filter { b -> (b.first..b.last).all { b.line < limit[it] } }
            var changed = false
            (placed - shown.toSet()).forEach { b -> (b.first..b.last).forEach { if (limit[it] != short) { limit[it] = short; changed = true } } }
        } while (changed)
        val hidden = IntArray(n) { c -> folded[c] + placed.count { c in it.first..it.last } - shown.count { c in it.first..it.last } }
        val moreLine = IntArray(n) { c -> if (hidden[c] > 0) shown.filter { c in it.first..it.last }.maxOfOrNull { it.line + 1 } ?: 0 else 0 }
        return Week(shown, hidden, moreLine)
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
