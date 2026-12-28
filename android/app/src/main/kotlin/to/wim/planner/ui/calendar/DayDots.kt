package to.wim.planner.ui.calendar

/** The dots under a day in the folded-out month. Plain, so it is unit tested. */
object DayDots {
    /**
     * The colours of the [items] on the day from [dayStart] to [dayEnd] (ms): in time order, each
     * colour once, at most [max].
     */
    fun <T, C> colors(dayStart: Long, dayEnd: Long, items: List<T>, start: (T) -> Long, end: (T) -> Long, color: (T) -> C, max: Int = 3): List<C> =
        items.filter { start(it) < dayEnd && end(it) > dayStart }.sortedBy(start).map(color).distinct().take(max)
}
