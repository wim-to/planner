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

/**
 * The first days a grid told the view model after its own swipes and that have not come back yet.
 * The view model answers a moment later; when the finger is already on the next swipe by then
 * (no glide is running while it drags), that answer names an older week than the grid shows. It
 * is the grid's own step coming back and must not pull the grid back: up to 1.10.4 it did, and
 * one of five quick swipes was lost on a slow frame. Plain, so it runs on the JVM.
 */
class SwipeEchoes {
    private val told = ArrayDeque<LocalDate>()

    /** The grid moved to [day] by a swipe and tells the view model. */
    fun told(day: LocalDate) {
        told.addLast(day)
        while (told.size > KEEP) told.removeFirst()
    }

    /**
     * True when [first] from the view model is one of the grid's own steps coming back; that step
     * and the ones before it are then done with. False for a day from somewhere else (Vandaag, the
     * date picker): everything still expected is forgotten, that day takes over.
     */
    fun own(first: LocalDate): Boolean {
        val i = told.indexOf(first)
        if (i < 0) {
            told.clear()
            return false
        }
        repeat(i + 1) { told.removeFirst() }
        return true
    }

    private companion object {
        const val KEEP = 32
    }
}

