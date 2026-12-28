package to.wim.planner.viewmodel

import to.wim.planner.data.model.Dates
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The calendar views (spec section 6). [id] is the value in the settings document. The one calendar view
 * shows three of them as its stages ([CalendarStage]); [DAY] and [THREE_DAYS] are only read, from older versions.
 */
enum class CalView(val id: String) {
    DAY("day"),
    THREE_DAYS("3day"),
    WEEK("week"),
    MONTH("month"),

    /** The small month over a list of days. */
    SCHEDULE("schedule");

    companion object {
        fun of(id: String?): CalView = entries.firstOrNull { it.id == id } ?: WEEK
    }
}

/** Which days the calendar shows. Plain, so it is unit tested. */
object CalendarRange {
    /** The week of [day]. */
    fun week(day: LocalDate, weekStart: Int): List<LocalDate> = Dates.weekStartOf(day, weekStart).let { first -> (0L until 7L).map(first::plusDays) }

    /** Six weeks from the one that holds the 1st of [day]'s month. */
    private fun month(day: LocalDate, weekStart: Int): List<LocalDate> =
        Dates.weekStartOf(day.withDayOfMonth(1), weekStart).let { first -> (0L until 42L).map(first::plusDays) }

    /** The [weeks] of the list from its first day. */
    fun list(from: LocalDate, weeks: Int): List<LocalDate> = (0L until weeks * 7L).map(from::plusDays)

    /** Weeks the Planning list starts with, and adds each time it is scrolled to its end. */
    const val SCHEDULE_WEEKS = 4

    /**
     * The most the Planning list grows to, either way together (ten years, as the PC): endless in
     * practice, but one stuck scroll can't load without end.
     */
    const val SCHEDULE_MAX_WEEKS = 520

    /** With few items the list grows by itself to fill the screen, up to this many days. */
    const val SCHEDULE_FILL = 182

    /** The longest stretch shown (and loaded) at once for the small month, the list and the week together (days). */
    private const val FAR_DAYS = 366L

    /** Whether the list of [weeks] from [from] goes on with [day]: it holds it already and hasn't grown long; else it starts on it. */
    fun keepsList(from: LocalDate, weeks: Int, day: LocalDate): Boolean =
        !day.isBefore(from) && day.isBefore(from.plusWeeks(weeks.toLong())) && weeks <= 12

    /**
     * Planning scrolled to its top: the first day and the weeks of the list with
     * [SCHEDULE_WEEKS] earlier weeks added above, or null when it holds the most already.
     */
    fun earlierSchedule(anchor: LocalDate, weeks: Int): Pair<LocalDate, Int>? =
        if (weeks >= SCHEDULE_MAX_WEEKS) null else anchor.minusWeeks(SCHEDULE_WEEKS.toLong()) to weeks + SCHEDULE_WEEKS

    /**
     * Every day [stage] has on screen, from the first to the last: the week, the month that is shown, or the
     * list with its small month and, on a [wide] screen, the week beside them. A small month scrolled more than
     * a year from them is left out, or everything in between would load; it loads once a day in it is chosen.
     */
    fun shown(stage: CalView, wide: Boolean, anchor: LocalDate, monthShown: LocalDate?, listFrom: LocalDate, weeks: Int, weekStart: Int): List<LocalDate> {
        val week = week(anchor, weekStart)
        if (stage == CalView.WEEK && !wide) return week
        val month = month(monthShown ?: anchor, weekStart)
        if (stage == CalView.MONTH) return month
        val own = listOf(week, list(listFrom, weeks))
        fun over(parts: List<List<LocalDate>>) = parts.minOf { it.first() }.let { first ->
            first to java.time.temporal.ChronoUnit.DAYS.between(first, parts.maxOf { it.last() })
        }
        val (first, last) = over(own + listOf(month)).takeIf { it.second < FAR_DAYS } ?: over(own)
        return (0L..last).map(first::plusDays)
    }

    /**
     * The days loaded for [days] (first day, exclusive end): the whole month(s) they are in, from the
     * week before to the week after, so going from one stage to another and moving
     * around inside that stretch needs no new load (Wim, 2026-11-29: every view loaded on its own).
     */
    fun loadWindow(days: List<LocalDate>, weekStart: Int): Pair<LocalDate, LocalDate> {
        val first = Dates.weekStartOf(days.first().withDayOfMonth(1), weekStart).minusWeeks(1)
        val last = days.last().withDayOfMonth(days.last().lengthOfMonth())
        return first to Dates.weekStartOf(last, weekStart).plusWeeks(2)
    }

    /** Maand scrolls by the week: its middle row says which month it is, so up to this many weeks above that month show too. */
    private const val MONTH_ABOVE_WEEKS = 3L

    /** The first day that can be on screen in [stage] when it says it shows [days]. */
    fun firstOnScreen(stage: CalView, days: List<LocalDate>): LocalDate =
        if (stage == CalView.MONTH) days.first().minusWeeks(MONTH_ABOVE_WEEKS) else days.first()

    /** How far a fling carries on after the finger lifts, in seconds of its speed. */
    private const val GLIDE_SECONDS = 0.2f

    /**
     * The columns a sideways swipe of the time grid moves (positive = forward, later days): the
     * drag ([offsetPx], positive = to the right) plus a short glide of the fling ([velocity] px/s),
     * rounded to the nearest whole [step] (the whole week), and never more than the [max] columns drawn on either side. A flick faster than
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
}
