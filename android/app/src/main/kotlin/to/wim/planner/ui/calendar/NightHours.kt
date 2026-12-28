package to.wim.planner.ui.calendar

import to.wim.planner.data.model.Dates
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The first hours of the next day under the hour grid (Dag, 3 dagen, Week; Wim, 2026-12-27). They
 * fill the room that lets the last hours scroll clear of "+" and the timer, which was an empty strip.
 * Plain, so it is unit tested; everything in pixels unless it says otherwise.
 */
object NightHours {
    /**
     * How high the night is: at least [least], and down to the bottom of the screen when the whole
     * day, [day] high, is shorter than the visible part of the grid (zoomed out). Never more than a day.
     */
    fun height(viewport: Int, day: Float, least: Float): Float = maxOf(least, minOf(viewport - day, day))

    /** The hours that start within a night of [night] high: their names stand beside it. */
    fun hours(night: Float, hour: Float): Int = if (hour <= 0f) 0 else kotlin.math.ceil(night / hour).toInt().coerceIn(0, 24)

    /** Whether a place [y] from the top of the grid lies in the night, so on the next day. */
    fun isNight(y: Float, day: Float): Boolean = y >= day

    /** Where [ms] stands in minutes from the start of [day], also on the days before (negative) and after it (past 1440). */
    fun minuteFrom(day: LocalDate, ms: Long, zone: ZoneId): Int =
        ChronoUnit.DAYS.between(day, Dates.dayOf(ms, zone)).toInt() * 24 * 60 + Dates.minuteOfDay(ms, zone)

    /**
     * From when to when a block that really runs from [start] to [end] is drawn in the column of
     * [day]. A block over midnight is drawn whole in the day and again, whole, in the [night] under it,
     * each showing its own part, so the two meet without a seam. In the day it runs on to the end of the next
     * day at most; in the night it starts on the day before at the earliest.
     */
    fun span(start: Long, end: Long, day: LocalDate, night: Boolean, zone: ZoneId): Pair<Long, Long> {
        val first = if (night) day.minusDays(1) else day
        return maxOf(start, Dates.startOfDay(first, zone)) to minOf(end, Dates.startOfDay(first.plusDays(2), zone))
    }

    /**
     * The top of a block [height] high that ends by midnight: moved up when it is drawn higher than
     * its time (a short one, or a task without an end), so the night doesn't cover it.
     */
    fun topWithin(top: Float, height: Float, day: Float): Float = maxOf(0f, minOf(top, day - height))
}
