package to.wim.planner.data.model

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The repeat rule of a new event ("Herhalen" in the event form): every day, week (on chosen days),
 * month or year, with an optional last day. Google keeps it as an RRULE line on the series.
 * Windows: lib/eventRepeat.js.
 */
object EventRepeat {
    const val NONE = "none"
    const val DAILY = "daily"
    const val WEEKLY = "weekly"
    const val MONTHLY = "monthly"
    const val YEARLY = "yearly"
    val KINDS = listOf(NONE, DAILY, WEEKLY, MONTHLY, YEARLY)

    private val BYDAY = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    /** [days] (1 = Monday … 7) is empty until a day is chosen; [until] is the last day, null for no end. */
    data class Rule(val kind: String = NONE, val days: List<Int> = emptyList(), val until: LocalDate? = null)

    /** The days a weekly event repeats on. The day it starts on is always one: Google counts the first event anyway. */
    fun days(rule: Rule, start: LocalDate): List<Int> = (rule.days + start.dayOfWeek.value).distinct().sorted()

    /** [rule] with weekday [d] switched on or off; the start's own day stays on. */
    fun toggle(rule: Rule, start: LocalDate, d: Int): Rule {
        if (d == start.dayOfWeek.value) return rule
        val now = days(rule, start)
        return rule.copy(days = if (d in now) now - d else (now + d).sorted())
    }

    /** True when the last day lies before the event's first day. */
    fun problem(rule: Rule, start: LocalDate): Boolean = rule.kind != NONE && rule.until?.isBefore(start) == true

    /**
     * The recurrence lines for Google (empty when it doesn't repeat). The last day counts in full.
     * UNTIL is a day for an all-day event, else a moment in UTC; a whole day of out of office or
     * focus time ([type]) is a timed event in Google ([StatusEvents.times]).
     */
    fun lines(rule: Rule, start: LocalDate, allDay: Boolean, zone: ZoneId, type: String? = null): List<String> {
        if (rule.kind == NONE || rule.kind !in KINDS) return emptyList()
        val parts = mutableListOf("FREQ=" + rule.kind.uppercase())
        if (rule.kind == WEEKLY) parts += "BYDAY=" + days(rule, start).joinToString(",") { BYDAY[it - 1] }
        rule.until?.let { day ->
            val asDay = allDay && type != StatusEvents.AWAY && type != StatusEvents.FOCUS
            val last = if (asDay) Dates.startOfDay(day, zone) else day.atTime(LocalTime.of(23, 59, 59)).atZone(zone).toInstant().toEpochMilli()
            parts += "UNTIL=" + Recurrence.until(last, asDay, zone)
        }
        return listOf("RRULE:" + parts.joinToString(";"))
    }
}
