package to.wim.planner.viewmodel

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/**
 * The calendar's two stages (Wim, 2026-12-28): the month and the hours. On a phone the month is small, over
 * a list of days, and folds to one row of dates over one day; on a wide screen both fill the calendar, the
 * week with seven equal days. Plain, so it is unit tested. Windows: `lib/calendarStage.js`.
 *
 * The stages keep the names of the views they grew out of, so the "Default view" of the synced settings
 * and the view kept on a phone stay readable for every version.
 */
object CalendarStage {
    /** From this width (dp) the calendar has the full month and the week of seven days. */
    const val PHONE = 600

    /** How far the handle must be pulled before it lets go in the other stage (dp). */
    const val PULL = 30f

    val STAGES = listOf(CalView.MONTH, CalView.WEEK)

    /** The stage for a kept or chosen [view]: the list of an older version is the month, Dag and 3 dagen are the week. */
    fun of(view: CalView): CalView = when (view) {
        CalView.MONTH, CalView.SCHEDULE -> CalView.MONTH
        else -> CalView.WEEK
    }

    /**
     * The stage on screen: an open Taken sheet under the calendar ([sheetOpen]) brings the hours for as long as
     * it is open, unless the month was opened again by hand since ([sheetWeek] false).
     */
    fun of(view: CalView, sheetOpen: Boolean, sheetWeek: Boolean): CalView = if (sheetOpen && sheetWeek) CalView.WEEK else of(view)

    fun other(stage: CalView): CalView = if (stage == CalView.MONTH) CalView.WEEK else CalView.MONTH

    /** The stage whose edge is nearest to [at]: what shows while the handle is pulled. */
    fun nearest(stops: Map<CalView, Float>, at: Float): CalView = stops.minBy { abs(it.value - at) }.key

    /** Whether the month, scrolled to the month of [shown] (null: on the chosen day), is on [today]'s month. */
    fun onMonth(shown: LocalDate?, today: LocalDate): Boolean = shown == null || YearMonth.from(shown) == YearMonth.from(today)

    /**
     * The stage a pulled handle lets go in: [stops] says where its edge is in either stage, [at] where it is
     * now. Pulled no more than [pull] (or half the way, where the other stage is nearer than that) it stays.
     */
    fun release(stops: Map<CalView, Float>, from: CalView, at: Float, pull: Float = PULL): CalView {
        val way = stops.getValue(other(from)) - stops.getValue(from)
        val moved = at - stops.getValue(from)
        return if (moved * way > 0f && abs(moved) > minOf(pull, abs(way) / 2)) other(from) else from
    }

    /** Minutes planned on a day: its timed blocks as (start, end) in ms, overlapping ones counted once. */
    fun plannedMinutes(blocks: List<Pair<Long, Long>>): Int {
        var sum = 0L
        var until = Long.MIN_VALUE
        for ((start, end) in blocks.sortedBy { it.first }) {
            if (end <= until) continue
            sum += end - maxOf(start, until)
            until = end
        }
        return (sum / 60_000).toInt()
    }

    /**
     * The top week of the small month ([rows] weeks high): the week it wants to [start] on, or the nearest one
     * that keeps a day in week [dayWeek] in sight.
     */
    fun smallMonthTop(start: Int, dayWeek: Int, rows: Int): Int = start.coerceIn(dayWeek - rows + 1, dayWeek)

    /** The first day of the month after or before [shown]'s, or [today] when that is today's month: where the arrows go. */
    fun stepMonth(shown: LocalDate, forward: Boolean, today: LocalDate): LocalDate {
        val month = YearMonth.from(shown).plusMonths(if (forward) 1 else -1)
        return if (month == YearMonth.from(today)) today else month.atDay(1)
    }
}

/** The way back from a day opened in the month (Wim, 2026-12-17 and 2026-12-28). Windows: `lib/dayOpen.js`. */
object DayOpen {
    /** Where Back goes: the stage, its chosen day and the month it was scrolled to ([monthJump]: ViewState's, so the weeks stay where they were). */
    data class Place(val view: CalView, val anchor: LocalDate, val monthShown: LocalDate? = null, val monthJump: Int = 0)

    /** A day opened from the month goes back there; one chosen in the week already open keeps the [earlier] way back. */
    fun backTo(place: Place, earlier: Place?): Place? = if (place.view == CalView.MONTH) place else earlier
}
