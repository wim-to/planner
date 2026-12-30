package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/**
 * Moving an event to another day by dragging it (Wim, 2026-12-14): an all-day event in the
 * all-day row keeps its number of days; a timed event dropped on a whole day keeps its times.
 * The same rules as Windows and the website (`windows/src/lib/eventMove.js`).
 */
object EventMove {
    private const val DAY_MINUTES = 24 * 60.0

    /** [e]'s start and end moved [days] days on the clock: the same times of day, the same number of days. */
    fun shiftDays(e: CalEvent, days: Long, zone: ZoneId): Pair<Long, Long> =
        Dates.moveToDay(e.start, Dates.dayOf(e.start, zone).plusDays(days), zone) to
            Dates.moveToDay(e.end, Dates.dayOf(e.end, zone).plusDays(days), zone)

    /** Whether [e] is picked up on one of its days instead of at a time: all day, or a day or longer ([WholeDay.long]). */
    fun byDays(e: CalEvent): Boolean = e.allDay || WholeDay.long(e)

    /** The same for a task; one without a planning has no days yet. */
    fun byDays(t: Task, zone: ZoneId): Boolean = Planning.planOf(t, zone)?.let { it.allDay || WholeDay.long(it.start, it.end) } ?: false

    /** An all-day event that now starts on [day]. */
    fun startOn(e: CalEvent, day: LocalDate, zone: ZoneId): Pair<Long, Long> =
        shiftDays(e, ChronoUnit.DAYS.between(Dates.dayOf(e.start, zone), day), zone)

    /**
     * The drag's grab for a bar in the all-day row that starts on [barFirst], each day [dayPx]
     * wide, picked up [x] px from its left: whole days after the event's own first day, as
     * minutes (the drag keeps its grab in minutes).
     */
    fun grabMinutes(e: CalEvent, barFirst: LocalDate, x: Float, dayPx: Float, span: Int, zone: ZoneId): Double {
        return grabDays(e.start, barFirst, x, dayPx, span, zone) * DAY_MINUTES
    }

    /** The same in days, for anything that starts at [start]. */
    fun grabDays(start: Long, barFirst: LocalDate, x: Float, dayPx: Float, span: Int, zone: ZoneId): Long {
        val col = if (dayPx > 0) floor(x / dayPx).toInt().coerceIn(0, maxOf(0, span - 1)) else 0
        return ChronoUnit.DAYS.between(Dates.dayOf(start, zone), barFirst).coerceAtLeast(0) + col
    }

    /**
     * Which of its days [t] is picked up on ([grabDays]). 0 for one whose planning is over: that one shows on
     * today, not on its own days, and goes to the day it is dropped on.
     */
    fun grabDays(t: Task, today: LocalDate, barFirst: LocalDate, x: Float, dayPx: Float, span: Int, zone: ZoneId): Long {
        val plan = Planning.planOf(t, zone) ?: return 0
        if (Planning.plannedPast(t, today, zone)) return 0
        return grabDays(plan.start, barFirst, x, dayPx, span, zone)
    }

    /** The day an all-day event starts on when the finger, [grabMinutes] into it, is over [day]. */
    fun startDay(day: LocalDate, grabMinutes: Double): LocalDate =
        day.minusDays(floor(grabMinutes / DAY_MINUTES).toLong().coerceAtLeast(0))

    /**
     * Whether [e] moves by dragging: a writable calendar, your own event (an invitation's time is
     * the organizer's), not on the phone only and not one of Google's birthdays (Google keeps their dates).
     */
    fun canDrag(e: CalEvent, writable: Boolean): Boolean =
        writable && !e.onDevice && e.eventType != "birthday" && (e.organizerSelf || !e.withOthers)
}
