package to.wim.planner.ui.calendar

import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DayLabels
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The list of days per week and the small month (Wim, 2026-12-28): what lasts several days is a slim row on
 * every day of it, and a thin line in the small month. Plain, so it is unit tested. Windows: `lib/scheduleWeeks.js`.
 */
object ScheduleWeeks {
    /** An item of several days: from [first] to [last]; [from] and [until] say when it starts and ends if it has times (ms). */
    data class Span(val first: LocalDate, val last: LocalDate, val from: Long? = null, val until: Long? = null)

    /** Day [n] of [of] of such an item, with its start on the first day and its end on the last. */
    data class Part(val n: Int, val of: Int, val from: Long? = null, val until: Long? = null)

    /** A day of the list: what lasts several days ([long]), the rest of its items and its day line. Null: not loaded yet. */
    data class Day(val day: LocalDate, val long: List<AgendaItem>?, val items: List<AgendaItem>, val labels: List<AgendaItem>)

    data class Week(val start: LocalDate, val end: LocalDate, val days: List<Day>)

    /** A thin line of the small month over the days [first] to [last] of its week (0 to 6). */
    data class Line(val item: AgendaItem, val first: Int, val last: Int, val line: Int)

    /** A week of the small month: its lines, and per day the blocks under them ([AgendaItem] or [CalMoment]). */
    data class Small(val lines: List<Line>, val blocks: List<List<Any>>)

    /** Lines of several days in a week of the small month; the rest become blocks. */
    const val LINES = 2

    /** Blocks on a day of the small month. */
    const val BLOCKS = 8

    /**
     * The days [a] is on when they are several: whole days, or an event of a day and more. Null for everything
     * else, also a party until two at night, an old task brought to today and a working location (on nearly every day).
     */
    fun span(a: AgendaItem, zone: ZoneId): Span? {
        if (a.overdue || a.label == DayLabels.Kind.LOCATION) return null
        val timed = !a.allDay
        if (timed && (a.event == null || a.end - a.start < Dates.DAY)) return null
        val first = Dates.dayOf(a.start, zone)
        val last = Dates.dayOf(maxOf(a.end - 1, a.start), zone)
        return if (last <= first) null else Span(first, last, a.start.takeIf { timed }, a.end.takeIf { timed })
    }

    /** Which day of [a] it is on [day], or null when it isn't one of several days. */
    fun part(a: AgendaItem, day: LocalDate, zone: ZoneId): Part? = span(a, zone)?.let { part(it, day) }

    /** Which day of whole days from [start] to [end] (ms) it is on [day], or null when it is one day or not on [day] (an old task brought to today). */
    fun part(start: Long, end: Long, day: LocalDate, zone: ZoneId): Part? {
        val s = Span(Dates.dayOf(start, zone), Dates.dayOf(maxOf(end - 1, start), zone))
        return if (s.last <= s.first || day < s.first || day > s.last) null else part(s, day)
    }

    private fun part(s: Span, day: LocalDate): Part {
        val n = ChronoUnit.DAYS.between(s.first, day).toInt() + 1
        val of = ChronoUnit.DAYS.between(s.first, s.last).toInt() + 1
        return Part(n, of, s.from.takeIf { n == 1 }, s.until.takeIf { n == of })
    }

    /** [days] ([Agenda.schedule]) per week, each with all its days; items of several days keep their order from day to day. */
    fun weeks(days: List<Pair<LocalDate, List<AgendaItem>?>>, weekStart: Int, zone: ZoneId): List<Week> =
        days.groupBy { Dates.weekStartOf(it.first, weekStart) }.map { (start, own) ->
            Week(
                start, start.plusDays(6),
                own.map { (day, items) ->
                    val (long, rest) = items.orEmpty().map { it to span(it, zone) }.partition { it.second != null }
                    val sorted = long.sortedWith(compareBy({ it.second!!.first }, { -it.second!!.last.toEpochDay() })).map { it.first }
                    Day(day, sorted.takeIf { items != null }, Agenda.unlabelled(rest.map { it.first }), rest.map { it.first }.filter { it.label != null })
                },
            )
        }

    /**
     * A week of the small month: per day its items and routine moments ([moments]). What lasts several days
     * becomes a line, at most [LINES] under each other; the rest a block, whole days first and then by [start].
     */
    fun small(days: List<List<AgendaItem>>, moments: List<List<CalMoment>>, zone: ZoneId, start: (CalMoment) -> Long?): Small {
        val shown = days.map { day -> day.filter { it.label != DayLabels.Kind.LOCATION } }
        val lines = MonthLayout.week(shown.map { day -> day.filter { span(it, zone) != null } }, Int.MAX_VALUE) { it.barKey }
            .bars.filter { it.line < LINES }.map { Line(it.item, it.first, it.last, it.line) }
        val drawn = lines.mapTo(HashSet()) { it.item.barKey }
        return Small(
            lines,
            shown.mapIndexed { i, day -> scheduleRows(day.filter { it.barKey !in drawn }, moments.getOrNull(i).orEmpty(), start).take(BLOCKS) },
        )
    }
}
