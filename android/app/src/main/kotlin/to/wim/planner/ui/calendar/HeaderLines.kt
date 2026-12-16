package to.wim.planner.ui.calendar

/**
 * Which lines the day, 3-day and week view put under the weekday and date (Wim, 2026-12-16): only
 * the ones the days on screen need, the same for every day so the columns line up. Plain, so it is
 * unit tested.
 */
object HeaderLines {
    /** [logged]: the logged time's line; [labels]: the day line with holidays, birthdays and the like. */
    data class Lines(val logged: Boolean, val labels: Boolean)

    /**
     * The lines for the page on screen: [count] days from [first] in [totals] (logged time per day)
     * and [labelCounts] (day line items per day), which also hold the pages a swipe slides in. Those
     * pages get the same lines, so a busier page sliding in never makes the header jump mid-swipe.
     */
    fun of(totals: List<Long>, labelCounts: List<Int>, first: Int, count: Int): Lines {
        val page = first until minOf(first + count, totals.size, labelCounts.size)
        return Lines(logged = page.any { totals[it] > 0 }, labels = page.any { labelCounts[it] > 0 })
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
}
