package to.wim.planner.viewmodel

import to.wim.planner.data.model.Dates
import java.time.LocalDate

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

    fun days(view: CalView, anchor: LocalDate, weekStart: Int): List<LocalDate> {
        val first = firstDay(view, anchor, weekStart)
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

    /**
     * How many days a sideways swipe in the 3-day view moves: the number of day columns the finger
     * dragged (rounded), at least one for a fling, at most the three shown. 0 means stay.
     */
    fun swipeDays(dragPx: Float, widthPx: Float, columns: Int, fling: Boolean): Int {
        if (widthPx <= 0f || columns <= 0) return 0
        val n = Math.round(kotlin.math.abs(dragPx) / (widthPx / columns))
        return (if (n == 0 && fling) 1 else n).coerceIn(0, columns)
    }
}
