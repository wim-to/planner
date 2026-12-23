package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The planning fields of the task screen's "Wanneer" card (spec section 5, "Wanneer"): a day, an
 * optional start (none = the whole day) and an optional end (none = only a start, Wim 2026-12-04),
 * in minutes of the day (24 * 60 = midnight).
 * No day = not planned. [days]: how many days after [day] it ends (whole days: how many more there
 * are), so saving the form or picking another day keeps a longer planning's length. [night]: it runs
 * past midnight and is shorter than a day; that stays while its hours are changed step by step.
 */
data class PlanFields(val day: LocalDate?, val start: Int?, val end: Int?, val days: Int = 0, val night: Boolean = false) {
    /** The last day of a planning that ends later than its day, else null. */
    val lastDay: LocalDate? get() = if (days > 0 && (end != null || start == null)) day?.plusDays(days.toLong()) else null
}

/** What "Opslaan" does with the planning, worked out from the fields and the time slot picked. */
sealed interface PlanChange {
    data object None : PlanChange
    data object Unplan : PlanChange
    /** [leave]: no time slot any more, also when [plan] still lies inside the one it was in. */
    data class At(val plan: Plan, val leave: Boolean = false) : PlanChange
    /** Into the time slot [key], at its times. */
    data class IntoSlot(val key: String, val plan: Plan) : PlanChange
}

/** The rules of the "Wanneer" card; windows/src/lib/planFields.js follows the same ones. */
object PlanForm {
    const val DEFAULT_MINUTES = 60
    private const val DAY_END = 24 * 60

    /** [noEnd]: the task has only a start (Planning.noEnd), so the end stays empty. */
    fun of(plan: Plan?, zone: ZoneId, noEnd: Boolean = false): PlanFields = when {
        plan == null -> PlanFields(null, null, null)
        plan.allDay -> PlanFields(Dates.dayOf(plan.start, zone), null, null, wholeDays(plan, zone) - 1)
        noEnd || plan.noEnd -> PlanFields(Dates.dayOf(plan.start, zone), Dates.minuteOfDay(plan.start, zone), null)
        else -> {
            val day = Dates.dayOf(plan.start, zone)
            val end = Dates.minuteOfDay(plan.end, zone)
            // An end at midnight is the end of the day before.
            val days = ChronoUnit.DAYS.between(day, Dates.dayOf(plan.end, zone)).toInt() - if (end == 0) 1 else 0
            val start = Dates.minuteOfDay(plan.start, zone)
            PlanFields(day, start, if (end == 0) DAY_END else end, days.coerceAtLeast(0), night = days == 1 && end in 1..start)
        }
    }

    /** How many whole days [plan] takes; 1 for a time or no planning. */
    fun wholeDays(plan: Plan?, zone: ZoneId): Int =
        if (plan == null || !plan.allDay) 1 else ChronoUnit.DAYS.between(Dates.dayOf(plan.start, zone), Dates.dayOf(plan.end, zone)).toInt().coerceAtLeast(1)

    /** Another day: a planning keeps its hours and its number of days. */
    fun withDay(f: PlanFields, day: LocalDate?): PlanFields = if (day == null) PlanFields(null, null, null) else f.copy(day = day)

    /**
     * A start chosen: a timed planning keeps its length (never past midnight, unless it
     * already ended on a later day); from the whole day,
     * or from a start without an end, it has no end (Wim, 2026-12-04). Null makes it the whole day
     * again.
     */
    fun withStart(f: PlanFields, start: Int?): PlanFields {
        if (start == null) return f.copy(start = null, end = null, days = 0)
        val length = if (f.start == null || f.end == null) 0 else f.days * DAY_END + f.end - f.start
        if (length <= 0) return f.copy(start = start, end = null, days = 0)
        val end = (start + length).let { if (f.days == 0 && !f.night) it.coerceAtMost(DAY_END) else it }
        val days = (end - 1) / DAY_END
        return f.copy(start = start, end = end - days * DAY_END, days = days)
    }

    /**
     * An end chosen. A planning that runs past midnight ends at that hour the first time it comes
     * (the same day or the next one); any other keeps its last day.
     */
    fun withEnd(f: PlanFields, end: Int?): PlanFields {
        if (!f.night || end == null || f.start == null) return f.copy(end = end)
        return f.copy(end = end, days = if (end > f.start) 0 else 1)
    }

    /** An end before or at the start is refused; no end is fine. */
    fun valid(f: PlanFields): Boolean = f.day == null || f.start == null || f.end == null || f.days * DAY_END + f.end > f.start

    /** The planning the fields describe; null when not planned. No end: a moment ([Plan.noEnd]). */
    fun plan(f: PlanFields, zone: ZoneId): Plan? {
        val day = f.day ?: return null
        if (f.start == null) return Plan(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1L + f.days), zone), true)
        val start = Dates.at(day, f.start, zone)
        if (f.end == null) return Plan(start, start + DEFAULT_MINUTES * Dates.MINUTE, false, noEnd = true)
        return Plan(start, Dates.at(day.plusDays(f.days.toLong()), f.end, zone), false)
    }

    /**
     * What to save: the slot picked wins when it changed; else the fields when they changed (and
     * are valid). [savedSlot]/[pickedSlot] are the keys of the slot the task is in and the one chosen.
     */
    fun change(saved: PlanFields, picked: PlanFields, savedSlot: String?, pickedSlot: CalEvent?, zone: ZoneId): PlanChange {
        if (pickedSlot != null && pickedSlot.key != savedSlot) return PlanChange.IntoSlot(pickedSlot.key, Plan(pickedSlot.start, pickedSlot.end, false))
        val leavesSlot = savedSlot != null && pickedSlot == null
        if (!valid(picked)) return PlanChange.None
        if (picked == saved && !leavesSlot) return PlanChange.None
        return plan(picked, zone)?.let { PlanChange.At(it, leavesSlot) } ?: PlanChange.Unplan
    }

    /**
     * The time slots of [projectId] a task can be put into: those that have not ended, soonest
     * first (at most [max]), and the one it is in now ([currentKey]), whatever its time.
     */
    fun slotChoices(events: List<CalEvent>, settings: PlannerSettings, projectId: String?, now: Long, currentKey: String?, max: Int = 10): List<CalEvent> {
        if (projectId == null) return emptyList()
        val own = events.filter { Slots.isSlot(it, settings) && Slots.parse(it, settings).projectId == projectId }
        val list = own.filter { it.end > now }.sortedBy { it.start }.take(max)
        val cur = currentKey?.let { k -> own.firstOrNull { it.key == k } }
        return if (cur != null && cur !in list) listOf(cur) + list else list
    }

    /**
     * The other projects' time slots that have not ended, soonest first (at most [max]): the task
     * form's Tijdslot menu finds them only by typing, since any task may join any slot (Wim,
     * 2026-12-20). Windows/web: slotChoicesMore.
     */
    fun slotChoicesMore(events: List<CalEvent>, settings: PlannerSettings, projectId: String?, now: Long, max: Int = 50): List<CalEvent> =
        events.filter { Slots.isSlot(it, settings) && Slots.parse(it, settings).projectId != projectId && it.end > now }.sortedBy { it.start }.take(max)
}
