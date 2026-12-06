package to.wim.planner.ui.calendar

import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import java.time.LocalDate

/**
 * The layout rules of the folded-out months under the title, the same as on Windows and the
 * website (`windows/src/lib/miniMonths.js`): as many months side by side as the width allows, and a
 * band under the days the calendar shows.
 */
object MiniMonthLayout {
    /** The narrowest a month may be before fewer months are shown, and the gap between two, in dp. */
    const val MONTH_WIDTH = 280f
    const val MONTH_GAP = 24f
    /** The most months side by side, on a very wide screen. */
    const val MAX_MONTHS = 6

    /** How many months fit in [widthDp]: one on a phone, more on a tablet or a phone turned sideways. */
    fun monthsThatFit(widthDp: Float, monthWidth: Float = MONTH_WIDTH, gap: Float = MONTH_GAP, max: Int = MAX_MONTHS): Int {
        if (widthDp <= 0f) return 1
        return ((widthDp + gap) / (monthWidth + gap)).toInt().coerceIn(1, max)
    }

    /** The days the calendar shows now: the week in Week, three days in 3 dagen; Day and Planning mark only the chosen day. */
    fun shownRange(view: CalView, anchor: LocalDate, weekStart: Int): Set<LocalDate> =
        if (view == CalView.WEEK || view == CalView.THREE_DAYS) CalendarRange.days(view, anchor, weekStart).toSet() else emptySet()

    /** Where a day sits in the band: whether the band starts or ends on it (also at the edge of a week row). */
    data class Band(val start: Boolean, val end: Boolean)

    fun band(days: List<LocalDate>, i: Int, range: Set<LocalDate>): Band? {
        if (days[i] !in range) return null
        val col = i % 7
        val prev = col > 0 && days[i - 1] in range
        val next = col < 6 && i + 1 < days.size && days[i + 1] in range
        return Band(start = !prev, end = !next)
    }
}
