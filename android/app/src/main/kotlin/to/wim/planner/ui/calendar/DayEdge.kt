package to.wim.planner.ui.calendar

import to.wim.planner.data.model.Dates
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The end of the day in the hour grid (Dag, 3 dagen, Week): the grid stops at midnight (Wim, 2026-12-28).
 * Plain, so it is unit tested; everything in pixels unless it says otherwise.
 */
object DayEdge {
    /**
     * The empty room under a day [day] high, for a toolbar over the grid's bottom that takes [need] and
     * leaves on scrolling down. Zoomed out so far that the hours barely scroll, or not at all, it could
     * never leave: then there is just enough room to scroll the last hours clear of it.
     */
    fun room(viewport: Int, day: Float, need: Float): Float = when {
        viewport <= 0 || day + need <= viewport -> 0f
        else -> maxOf(0f, need - (day - viewport))
    }

    /** Where [ms] stands in minutes from the start of [day], also on the days before (negative) and after it (past 1440). */
    fun minuteFrom(day: LocalDate, ms: Long, zone: ZoneId): Int =
        ChronoUnit.DAYS.between(day, Dates.dayOf(ms, zone)).toInt() * 24 * 60 + Dates.minuteOfDay(ms, zone)

    /**
     * The top of a block [height] high: moved up when it is drawn higher than its time (a short one, or a
     * task without an end) and would run past the end of the day.
     */
    fun topWithin(top: Float, height: Float, day: Float): Float = maxOf(0f, minOf(top, day - height))
}
