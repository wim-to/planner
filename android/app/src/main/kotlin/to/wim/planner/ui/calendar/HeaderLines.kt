package to.wim.planner.ui.calendar

/**
 * What the day, 3-day and week view put under the weekday and date (Wim, 2026-12-16): only as many
 * lines as the days on screen need. Plain, so it is unit tested.
 */
object HeaderLines {
    /**
     * The all-day row's lines before the rest folds into "+N" (audit S-4; three until Wim, 2026-12-29:
     * "show more of them before it folds"): six [line]s, fewer on a [window] so low that they would take
     * more than two fifths of it. Windows: ALL_DAY_MAX in Calendar.jsx.
     */
    fun maxLines(window: Float, line: Float): Int = (window * 0.4f / line).toInt().coerceIn(3, 6)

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
