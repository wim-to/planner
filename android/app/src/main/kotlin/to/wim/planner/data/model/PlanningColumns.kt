package to.wim.planner.data.model

import java.time.LocalDate

/**
 * The "Planning in twee kolommen" widget (Wim, 2026-12-05): today on the left, with the now
 * marker, and the coming days on the right. Narrower than [TWO_COLUMNS_MIN_WIDTH_DP] it is one
 * list, as the Planning widget.
 */
object PlanningColumns {
    /** Below this width (dp) each column would be too narrow for a title. */
    const val TWO_COLUMNS_MIN_WIDTH_DP = 260

    data class Split(val today: List<AgendaItem>, val later: List<Pair<LocalDate, List<AgendaItem>>>)

    fun twoColumns(widthDp: Float): Boolean = widthDp >= TWO_COLUMNS_MIN_WIDTH_DP

    /** [days] (from [Agenda.upcoming]) split into today's items and the days after it. */
    fun split(days: List<Pair<LocalDate, List<AgendaItem>>>, today: LocalDate): Split =
        Split(days.firstOrNull { it.first == today }?.second.orEmpty(), days.filter { it.first != today })

    /**
     * Where the now marker goes in [items] (a day's list): before the first timed item that
     * starts after [now], or at the end when none does.
     */
    fun nowIndex(items: List<AgendaItem>, now: Long): Int =
        items.indexOfFirst { !it.allDay && it.start > now }.let { if (it < 0) items.size else it }
}
