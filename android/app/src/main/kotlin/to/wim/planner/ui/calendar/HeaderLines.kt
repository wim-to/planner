package to.wim.planner.ui.calendar

/**
 * What the day, 3-day and week view put under the weekday and date (Wim, 2026-12-16): only as many
 * lines as the days on screen need. Plain, so it is unit tested.
 */
object HeaderLines {
    /**
     * Everything under the dates stacked per day, each item on the first free line of its day(s), so
     * there is no line per kind (Wim, 2026-12-16: "a fixed line per type leaves needless white space").
     * [top]: per column the one-day items that go first (logged time, then the day line); [bars]: the
     * all-day bars as [MonthLayout.pages] placed them, kept in that order; [after]: per column the
     * one-day items that go last (routine moments). Columns come in pages of [page] days and nothing
     * crosses a page, so a busier page beside the shown one never pushes its items down.
     */
    fun <T> stack(top: List<List<T>>, bars: List<MonthLayout.Bar<T>>, after: List<List<T>>, page: Int): List<MonthLayout.Bar<T>> {
        val n = maxOf(top.size, after.size, (bars.maxOfOrNull { it.last } ?: -1) + 1)
        val taken = Array(n) { HashSet<Int>() }
        fun put(item: T, first: Int, last: Int): MonthLayout.Bar<T> {
            var line = 0
            while ((first..last).any { line in taken[it] }) line++
            (first..last).forEach { taken[it] += line }
            return MonthLayout.Bar(item, first, last, line)
        }
        val out = ArrayList<MonthLayout.Bar<T>>()
        top.forEachIndexed { col, items -> items.forEach { out += put(it, col, col) } }
        bars.sortedWith(compareBy({ it.first / page }, { it.line }, { it.first })).forEach { out += put(it.item, it.first, it.last) }
        after.forEachIndexed { col, items -> items.forEach { out += put(it, col, col) } }
        return out
    }

    /** The all-day row under the dates. */
    enum class AllDay {
        /** Nothing all day on these days and nothing dragged: no row at all. */
        NONE,

        /**
         * Nothing all day, but a task, routine or project is dragged: the dates take the drop that
         * plans it for the whole day, outlined behind them, so the hours stay still under the finger.
         */
        DROP,

        /** The row with its items, as many lines as the busiest day on screen needs. */
        ITEMS,
    }

    fun allDay(lines: Int, dragging: Boolean): AllDay = when {
        lines > 0 -> AllDay.ITEMS
        dragging -> AllDay.DROP
        else -> AllDay.NONE
    }

    /** What a tap on a date above the hours does (Wim, 2026-12-18). */
    enum class DateTap {
        /** Opens that day in Dag (with Back to this view). */
        OPEN_DAY,

        /** Dag shows only that day already: the date makes a new item for the whole day. */
        NEW_ALL_DAY,
    }

    /**
     * A tap on a date: in Dag ([days] = 1) a new whole-day item, as the date has no other job there;
     * in 3 dagen and Week it opens Dag. Holding a date always makes a whole-day item, as in Maand.
     */
    fun dateTap(days: Int): DateTap = if (days <= 1) DateTap.NEW_ALL_DAY else DateTap.OPEN_DAY
}
