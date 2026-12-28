package to.wim.planner.viewmodel

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/**
 * The one calendar view (Wim, 2026-12-28): the same calendar in stages, from the full month to the week
 * with hours, moved between with the handle on its edge instead of view buttons. Plain, so it is unit
 * tested. Windows: `lib/calendarStage.js`.
 *
 * The stages keep the names of the views they grew out of, so the "Default view" of the synced settings
 * and the view kept on a phone stay readable for every version: [CalView.MONTH] (the full month with
 * titles), [CalView.SCHEDULE] (a small month over the list of days) and [CalView.WEEK] (the hours, the
 * chosen day wide).
 */
object CalendarStage {
    /** From this screen width (dp) the small month and the list stand beside the week, so they are one stage. */
    const val WIDE = 1200

    /** The width of the small month and the list beside the week (dp). */
    const val SIDE = 280

    /** How far the handle must be pulled before it lets go in another stage (dp). */
    const val PULL = 30f

    /** The stages a screen has, from the most days to the fewest. */
    fun stages(wide: Boolean): List<CalView> =
        if (wide) listOf(CalView.MONTH, CalView.WEEK) else listOf(CalView.MONTH, CalView.SCHEDULE, CalView.WEEK)

    /** The stage for a kept or chosen [view]: Dag and 3 dagen of older versions are the week, and so is the list where it stands beside it. */
    fun of(view: CalView, wide: Boolean): CalView = when {
        view == CalView.MONTH -> CalView.MONTH
        view == CalView.SCHEDULE && !wide -> CalView.SCHEDULE
        else -> CalView.WEEK
    }

    /** Where a tap on the handle goes: one stage on, and from the last back to the month. */
    fun next(stage: CalView, wide: Boolean): CalView = stages(wide).let { it[(it.indexOf(stage) + 1) % it.size] }

    /** The stage whose edge is nearest to [at]: what shows while the handle is pulled. */
    fun nearest(stops: Map<CalView, Float>, at: Float): CalView = stops.minBy { abs(it.value - at) }.key

    /** Whether the small month, scrolled to the month of [shown] (null: on the chosen day), is on [today]'s month. */
    fun onMonth(shown: LocalDate?, today: LocalDate): Boolean = shown == null || YearMonth.from(shown) == YearMonth.from(today)

    /**
     * The stage a pulled handle lets go in: [stops] says where its edge is in every stage, [at] where it is
     * now. Pulled no more than [pull] (or half the way, where a stage is nearer than that) it stays; further it takes the nearest stage in that direction.
     */
    fun release(stops: Map<CalView, Float>, from: CalView, at: Float, pull: Float = PULL): CalView {
        val start = stops.getValue(from)
        val moved = at - start
        val ahead = stops.filter { (it.value - start) * moved > 0f }
        if (ahead.isEmpty() || abs(moved) <= minOf(pull, ahead.values.minOf { abs(it - start) } / 2)) return from
        return nearest(ahead, at)
    }

    /**
     * How much wider the chosen day of the week is than the others: twice, and four times in a calendar as
     * narrow as a phone ([width] in dp), where seven equal days leave no room for a title.
     */
    fun chosenWeight(width: Float): Float = if (width < 600f) 4f else 2f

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

    /** Hours from which a day gets the next darker tint. */
    private val TINTS = listOf(3.0, 5.5, 8.0, 10.0)

    /** The tint of a day in the month: 0 with nothing planned, else 1 (light) to 5 (dark) by its planned hours. */
    fun tint(minutes: Int): Int = if (minutes <= 0) 0 else 1 + TINTS.count { minutes >= it * 60 }

    /**
     * The top week of the small month ([rows] weeks high) that shows a day in week [dayWeek]: its month's
     * first week, or later when the day would be under the edge.
     */
    fun smallMonthTop(firstWeek: Int, dayWeek: Int, rows: Int): Int = maxOf(firstWeek, dayWeek - rows + 1)

    /**
     * Where a block stands in its day column [width] wide: its left edge and its width. Overlapping blocks
     * lie side by side; in a narrow day that leaves nothing to read, so there each one lies over the one
     * before it, [shift] further in, or less when there are many, so the last one keeps half the day.
     */
    fun blockPlace(col: Int, cols: Int, width: Float, narrow: Boolean, shift: Float = 14f): Pair<Float, Float> {
        if (!narrow || cols < 2) return width * col / cols to width / cols
        val step = minOf(shift, width / 2 / (cols - 1))
        return step * col to width - step * (cols - 1)
    }

    /** The first day of the month after or before [shown]'s, or [today] when that is today's month: where the arrows go. */
    fun stepMonth(shown: LocalDate, forward: Boolean, today: LocalDate): LocalDate {
        val month = YearMonth.from(shown).plusMonths(if (forward) 1 else -1)
        return if (month == YearMonth.from(today)) today else month.atDay(1)
    }
}

/** The seven days of a week side by side, day [chosen] [weight] times as wide as the others, together [width] wide. */
class DayColumns(private val chosen: Int, private val weight: Float, val width: Float) {
    private val unit = width / (COUNT - 1 + weight)

    /** The left edge of day [i]; days of the weeks before and after count on (−7, 7…). */
    fun left(i: Int): Float {
        val page = Math.floorDiv(i, COUNT)
        val day = Math.floorMod(i, COUNT)
        return page * width + unit * day + if (day > chosen) unit * (weight - 1) else 0f
    }

    fun width(i: Int): Float = if (Math.floorMod(i, COUNT) == chosen) unit * weight else unit

    /** From the left edge of day [first] to the right edge of day [last]. */
    fun span(first: Int, last: Int): Float = left(last) + width(last) - left(first)

    /** The day of the week under [x]. */
    fun at(x: Float): Int = (COUNT - 1 downTo 0).firstOrNull { x >= left(it) } ?: 0

    companion object {
        const val COUNT = 7
    }
}

/** What a tapped day does in the one calendar view (Wim, 2026-12-28; before, it opened Dag). Windows: `lib/dayOpen.js`. */
object DayOpen {
    /** Where Back goes: the stage, its chosen day and the month it was scrolled to ([monthJump]: ViewState's, so the weeks stay where they were). */
    data class Place(val view: CalView, val anchor: LocalDate, val monthShown: LocalDate? = null, val monthJump: Int = 0)

    /**
     * From the full month the tapped day opens in the list, or on a [wide] screen in the week beside it. In the
     * small month, the list and the week the day is only chosen; tapped [again] in the small month, it opens the week.
     */
    fun target(from: CalView, wide: Boolean, again: Boolean = false): CalView = when (from) {
        CalView.MONTH -> if (wide) CalView.WEEK else CalView.SCHEDULE
        CalView.SCHEDULE -> if (again) CalView.WEEK else CalView.SCHEDULE
        else -> CalView.WEEK
    }

    /**
     * Where Back goes after a tapped day moved the calendar from the stage of [place] to [to] (Wim,
     * 2026-12-17): that stage and its chosen day. A day that only is chosen keeps the [earlier] way back.
     */
    fun backTo(place: Place, to: CalView, earlier: Place?): Place? = if (place.view != to) place else earlier
}
