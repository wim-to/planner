package to.wim.planner.ui.calendar

import java.time.LocalDate

/**
 * The first day the time grid draws from while swiping sideways (plain, so it runs on the JVM).
 * A settled swipe moves it straight away; the view model's first day only takes over when it is a
 * different day and no swipe is under way, so the two can never wait on each other.
 */
object SwipeBase {
    /** The grid's first day after a swipe settled [columns] columns forward (negative: back). */
    fun afterSettle(base: LocalDate, columns: Int): LocalDate = base.plusDays(columns.toLong())

    /**
     * The offset once a swipe of [columns] columns counts (the base moved by them): the columns
     * stay where they are on screen, now measured from the new first day.
     */
    fun offsetAfterCommit(offset: Float, columns: Int, columnPx: Float): Float = offset + columns * columnPx

    /** The first day to take from the view model ([first]), or null to keep [base]. */
    fun follow(base: LocalDate, first: LocalDate, swiping: Boolean): LocalDate? =
        if (first == base || swiping) null else first
}
