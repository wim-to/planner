package to.wim.planner.viewmodel

import to.wim.planner.data.model.Dates
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** The calendar views (spec section 6). [id] is the value in the settings document. */
enum class CalView(val id: String, val days: Int) {
    DAY("day", 1),
    THREE_DAYS("3day", 3),
    WEEK("week", 7),
    MONTH("month", 42),

    /** "Planning": four weeks from the chosen day as a list, as Google Calendar's schedule. */
    SCHEDULE("schedule", 28);

    companion object {
        fun of(id: String?): CalView = entries.firstOrNull { it.id == id } ?: WEEK

        /**
         * The order of every view menu: Maand, Week, 3 dagen, Dag, from the longest stretch to the shortest,
         * then Planning beside Dag (Wim, 2026-12-29; before, Planning came first).
         */
        val MENU: List<CalView> = listOf(MONTH, WEEK, THREE_DAYS, DAY, SCHEDULE)
    }
}

/**
 * The stretch the Planning list holds around the day it was opened on, and how it grows (endless, as Google
 * Calendar). Plain, so it is unit tested. The day it was opened on stays the same while it grows, so weeks
 * added above never move what is on screen (Wim, 2026-12-29: scrolling stopped for a moment).
 */
data class PlanWeeks(
    val before: Int = 0,
    val after: Int = START,
    /** The day last asked for inside the list (the week row, Vandaag); null: the day it was opened on. */
    val day: LocalDate? = null,
) {
    fun days(anchor: LocalDate): List<LocalDate> {
        val first = anchor.minusWeeks(before.toLong())
        return (0 until (before + after) * 7).map { first.plusDays(it.toLong()) }
    }

    /** [STEP] weeks more at its end ([later]) or its start; null when it holds the most already. */
    fun grown(later: Boolean): PlanWeeks? = when {
        before + after >= MAX -> null
        later -> copy(after = after + STEP)
        else -> copy(before = before + STEP)
    }

    companion object {
        const val START = 4
        const val STEP = 8

        /** Ten years, as the PC: endless in practice, but one stuck scroll can't load without end. */
        const val MAX = 520

        /** The rows and days kept ready beyond the screen. */
        const val ROWS_READY = 30
        const val DAYS_READY = 182

        /**
         * Whether more weeks are fetched on one side, with [rows] rows and [days] days left beyond the
         * screen there: long before a finger gets to the end, so it never waits for the network. With
         * little planned half a year is enough, until the end is near under a finger that keeps [scrolling].
         */
        fun wants(rows: Int, days: Long, scrolling: Boolean): Boolean =
            rows < ROWS_READY && days < DAYS_READY || scrolling && rows < 4
    }
}

/** Which days a view shows around [anchor]. Plain, so it is unit tested. */
object CalendarRange {
    /** First day shown: the day itself (day, 3 days), its week (week) or the week holding the 1st (month). */
    fun firstDay(view: CalView, anchor: LocalDate, weekStart: Int): LocalDate = when (view) {
        CalView.DAY, CalView.THREE_DAYS, CalView.SCHEDULE -> anchor
        CalView.WEEK -> Dates.weekStartOf(anchor, weekStart)
        CalView.MONTH -> Dates.weekStartOf(anchor.withDayOfMonth(1), weekStart)
    }

    fun days(view: CalView, anchor: LocalDate, weekStart: Int, plan: PlanWeeks = PlanWeeks()): List<LocalDate> {
        val first = firstDay(view, anchor, weekStart)
        if (view == CalView.SCHEDULE) return plan.days(anchor)
        return (0 until view.days).map { first.plusDays(it.toLong()) }
    }

    /**
     * The days loaded for [days] (first day, exclusive end): the whole month(s) they are in, from the
     * week before to the week after, so switching between day, 3 days, week and month and moving
     * around inside that stretch needs no new load (Wim, 2026-11-29: every view loaded on its own).
     */
    fun loadWindow(days: List<LocalDate>, weekStart: Int): Pair<LocalDate, LocalDate> {
        val first = Dates.weekStartOf(days.first().withDayOfMonth(1), weekStart).minusWeeks(1)
        val last = days.last().withDayOfMonth(days.last().lengthOfMonth())
        return first to Dates.weekStartOf(last, weekStart).plusWeeks(2)
    }

    /** Maand scrolls by the week: its middle row says which month it is, so up to this many weeks above that month show too. */
    private const val MONTH_ABOVE_WEEKS = 3L

    /** The first day that can be on screen in [view] when it says it shows [days]. */
    fun firstOnScreen(view: CalView, days: List<LocalDate>): LocalDate =
        if (view == CalView.MONTH) days.first().minusWeeks(MONTH_ABOVE_WEEKS) else days.first()

    /** How far a fling carries on after the finger lifts, in seconds of its speed. */
    private const val GLIDE_SECONDS = 0.2f

    /**
     * The columns a sideways swipe of the time grid moves (positive = forward, later days): the
     * drag ([offsetPx], positive = to the right) plus a short glide of the fling ([velocity] px/s),
     * rounded to the nearest whole [step] (1 day in the 3-day view, the whole period in day and
     * week), and never more than the [max] columns drawn on either side. A flick faster than
     * [flingPx] px/s always moves at least one step its way, however short it was: a quick short
     * swipe in the week view stayed put before (2026-12-03, the week of 28 December).
     */
    fun swipeColumns(offsetPx: Float, velocity: Float, columnPx: Float, step: Int, max: Int, flingPx: Float = Float.MAX_VALUE): Int {
        if (columnPx <= 0f || step <= 0) return 0
        val columns = -(offsetPx + velocity * GLIDE_SECONDS) / columnPx
        var steps = (columns / step).roundToInt()
        if (steps == 0 && abs(velocity) >= flingPx && offsetPx * velocity >= 0f) steps = if (velocity < 0f) 1 else -1
        return (steps * step).coerceIn(-max, max)
    }

    /** A gesture this short is a flick; see [flickVelocity]. */
    const val FLICK_MS = 150L

    /**
     * The speed of a sideways swipe in px/s: the tracked speed ([tracked]) or, when that is 0
     * because a slow frame left too few points to measure, the average over the whole gesture
     * ([moved] px in [durationMs]) if it was a quick flick. A drag that took longer and ended
     * with the finger at rest stays at 0.
     */
    fun flickVelocity(tracked: Float, moved: Float, durationMs: Long): Float =
        if (tracked != 0f || durationMs <= 0L || durationMs > FLICK_MS) tracked else moved * 1000f / durationMs

    /**
     * Whether [today] is in view (Wim, 2026-12-15: Vandaag shows only when it is not): Maand on
     * today's month, the other views when [days] hold today. Planning and Maand scroll, so they report
     * whether today's row is on screen themselves.
     */
    fun todayInView(view: CalView, anchor: LocalDate, days: List<LocalDate>, today: LocalDate): Boolean = when (view) {
        CalView.MONTH -> anchor.year == today.year && anchor.month == today.month
        else -> today in days
    }

    /**
     * The day the calendar is on: in Planning the day on top of the list ([top]), as the list also begins weeks
     * before what is on screen; elsewhere the [anchor]. The title names it and another view opens on it.
     */
    fun shownDay(view: CalView, anchor: LocalDate, top: LocalDate?): LocalDate = if (view == CalView.SCHEDULE && top != null) top else anchor

    /**
     * Whether choosing [to] in the row of views goes to today's week: Maand chosen from another view while
     * [anchor] is in today's month (Wim, 2026-12-27). Another month opens as that month.
     */
    fun opensOnToday(from: CalView, to: CalView, anchor: LocalDate, today: LocalDate): Boolean =
        to == CalView.MONTH && from != to && anchor.year == today.year && anchor.month == today.month

    /** The anchor one step back or forward: a day, three days, a week or a month. */
    fun step(view: CalView, anchor: LocalDate, forward: Boolean): LocalDate {
        val n = if (forward) 1L else -1L
        return when (view) {
            CalView.DAY -> anchor.plusDays(n)
            CalView.THREE_DAYS -> anchor.plusDays(3 * n)
            CalView.WEEK -> anchor.plusWeeks(n)
            CalView.MONTH -> anchor.withDayOfMonth(1).plusMonths(n)
            CalView.SCHEDULE -> anchor.plusWeeks(4 * n)
        }
    }
}

/**
 * A tap on a day in Week, 3 dagen, Maand or Planning always opens it in Dag (Wim, 2026-12-17; before,
 * in Dag or Planning, whichever was used last). Windows: `lib/dayOpen.js`. Plain, so it is unit tested.
 */
object DayOpen {
    @Suppress("UNUSED_PARAMETER")
    fun target(current: CalView): CalView = CalView.DAY

    /**
     * Where Back goes after a day opened from [current] at [anchor] (Wim, 2026-12-17: back to the view
     * it came from, such as Maand). A day tapped while already in Dag keeps the earlier way back.
     * Planning goes back to the [tapped] day itself: its list can be scrolled far from [anchor].
     */
    fun backTo(current: CalView, anchor: LocalDate, earlier: Pair<CalView, LocalDate>?, tapped: LocalDate): Pair<CalView, LocalDate>? = when (current) {
        target(current) -> earlier
        CalView.SCHEDULE -> current to tapped
        else -> current to anchor
    }
}
