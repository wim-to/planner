package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The repeat rule of an event ("Herhalen" in the event form), with Google Calendar's own choices:
 * every so many days, weeks (on chosen days), months (on the day of the month or its weekday) or
 * years, without an end, up to a last day or a number of times. Google keeps it as an RRULE line on
 * the series; a rule the form can't show (made elsewhere) reads as [OTHER] and stays as it is.
 * Windows: lib/eventRepeat.js.
 */
object EventRepeat {
    const val NONE = "none"
    const val DAILY = "daily"
    const val WEEKLY = "weekly"
    const val MONTHLY = "monthly"
    const val YEARLY = "yearly"
    const val OTHER = "other"
    val KINDS = listOf(NONE, DAILY, WEEKLY, MONTHLY, YEARLY)

    /** Google's own limits. */
    const val MAX_EVERY = 99
    const val MAX_COUNT = 730

    /** How a month repeats: on the 22nd, the fourth Tuesday or the last Tuesday. */
    enum class By { DAY, NTH, LAST }

    enum class End { NEVER, UNTIL, COUNT }

    enum class Problem { EVERY, COUNT, UNTIL }

    private val BYDAY = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    /**
     * [every]: each so many days, weeks, months or years (0 while the field is empty). [days]
     * (1 = Monday … 7) is empty until a day is chosen. [until] is the last day and [count] the
     * number of times, each only with its own [end]. [weekStart]: the first day of the week a rule
     * made elsewhere counts with.
     */
    data class Rule(
        val kind: String = NONE,
        val every: Int = 1,
        val days: List<Int> = emptyList(),
        val by: By = By.DAY,
        val end: End = End.NEVER,
        val until: LocalDate? = null,
        val count: Int = 10,
        val weekStart: String? = null,
    ) {
        /** Whether there is a rule here that the form can change part by part. */
        val repeats: Boolean get() = kind != NONE && kind != OTHER
    }

    /** Which of its month's Mondays, Tuesdays … [d] is: 1 to 5. */
    fun nthOf(d: LocalDate): Int = (d.dayOfMonth + 6) / 7

    /** Whether [d] is its month's last Monday, Tuesday … */
    fun isLastOf(d: LocalDate): Boolean = d.dayOfMonth > d.lengthOfMonth() - 7

    /** The ways a month can repeat an event on [start]; a fifth weekday only as the last (not every month has five). */
    fun monthChoices(start: LocalDate): List<By> = listOfNotNull(By.DAY, By.NTH.takeIf { nthOf(start) < 5 }, By.LAST.takeIf { isLastOf(start) })

    /** [Rule.by] as [start] allows it: the fourth Tuesday moved to a fifth one is the last, the last moved forward its number. */
    fun monthBy(rule: Rule, start: LocalDate): By = when {
        rule.by in monthChoices(start) -> rule.by
        rule.by == By.NTH -> By.LAST
        else -> By.NTH
    }

    /** The days a weekly event repeats on. The day it starts on is always one: Google counts the first event anyway. */
    fun days(rule: Rule, start: LocalDate): List<Int> = (rule.days + start.dayOfWeek.value).distinct().sorted()

    /** [rule] with weekday [d] switched on or off; the start's own day stays on. */
    fun toggle(rule: Rule, start: LocalDate, d: Int): Rule {
        if (d == start.dayOfWeek.value) return rule
        val now = days(rule, start)
        return rule.copy(days = if (d in now) now - d else (now + d).sorted())
    }

    /** [rule] with another [end]; a last day starts a while after [start]: a month, three months, a year or five years. */
    fun withEnd(rule: Rule, start: LocalDate, end: End): Rule {
        if (end != End.UNTIL || rule.until != null) return rule.copy(end = end)
        val months = when (rule.kind) {
            DAILY -> 1L
            WEEKLY -> 3L
            MONTHLY -> 12L
            else -> 60L
        }
        return rule.copy(end = end, until = start.plusMonths(months))
    }

    /** What is wrong with [rule], or null: an empty number, or a last day before the event's first day. */
    fun problem(rule: Rule, start: LocalDate): Problem? = when {
        !rule.repeats -> null
        rule.every < 1 -> Problem.EVERY
        rule.end == End.COUNT && rule.count < 1 -> Problem.COUNT
        rule.end == End.UNTIL && rule.until?.isBefore(start) == true -> Problem.UNTIL
        else -> null
    }

    /**
     * The recurrence lines for Google (empty when it doesn't repeat). The last day counts in full.
     * UNTIL is a day for an all-day event, else a moment in UTC; a whole day of out of office or
     * focus time ([type]) is a timed event in Google ([StatusEvents.times]).
     */
    fun lines(rule: Rule, start: LocalDate, allDay: Boolean, zone: ZoneId, type: String? = null): List<String> {
        if (!rule.repeats) return emptyList()
        val parts = mutableListOf("FREQ=" + rule.kind.uppercase())
        if (rule.every > 1) parts += "INTERVAL=${rule.every}"
        rule.weekStart?.let { parts += "WKST=$it" }
        if (rule.kind == WEEKLY) parts += "BYDAY=" + days(rule, start).joinToString(",") { BYDAY[it - 1] }
        if (rule.kind == MONTHLY) {
            val by = monthBy(rule, start)
            if (by != By.DAY) parts += "BYDAY=${if (by == By.LAST) -1 else nthOf(start)}${BYDAY[start.dayOfWeek.value - 1]}"
        }
        if (rule.end == End.COUNT) parts += "COUNT=${rule.count}"
        if (rule.end == End.UNTIL) rule.until?.let { day ->
            val asDay = allDay && type != StatusEvents.AWAY && type != StatusEvents.FOCUS
            val last = if (asDay) Dates.startOfDay(day, zone) else day.atTime(LocalTime.of(23, 59, 59)).atZone(zone).toInstant().toEpochMilli()
            parts += "UNTIL=" + Recurrence.until(last, asDay, zone)
        }
        return listOf("RRULE:" + parts.joinToString(";"))
    }

    /** An UNTIL as the last day it includes; one that stops before [start]'s time of day excludes its own day. */
    private fun lastDay(value: String, start: LocalDateTime, zone: ZoneId): LocalDate? = runCatching {
        if ('T' !in value) return@runCatching LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE)
        val at = LocalDateTime.parse(value.removeSuffix("Z"), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
            .let { if (value.endsWith("Z")) it.atZone(ZoneOffset.UTC).withZoneSameInstant(zone).toLocalDateTime() else it }
        if (at.toLocalTime() < start.toLocalTime()) at.toLocalDate().minusDays(1) else at.toLocalDate()
    }.getOrNull()

    /**
     * The form's repeat of a series with these recurrence [lines], seen from its occurrence at
     * [start] on the clock of [zone]. [OTHER] for a rule the form has no choice for.
     */
    fun read(lines: List<String>, start: LocalDateTime, zone: ZoneId): Rule {
        if (lines.isEmpty()) return Rule()
        val other = Rule(OTHER)
        val rule = lines.singleOrNull { it.startsWith("RRULE:") } ?: return other
        if (lines.any { it.startsWith("RDATE") || it.startsWith("EXRULE") }) return other
        val p = rule.removePrefix("RRULE:").uppercase().split(';').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val kind = p["FREQ"].orEmpty().lowercase()
        if (kind == NONE || kind !in KINDS) return other
        if (p.keys.any { it !in setOf("FREQ", "INTERVAL", "COUNT", "UNTIL", "WKST", "BYDAY", "BYMONTHDAY", "BYMONTH") }) return other
        val every = p["INTERVAL"].let { if (it == null) 1 else it.toIntOrNull()?.takeIf { n -> n >= 1 } ?: return other }
        val day = start.toLocalDate()
        // Its own day of the month or month, written out, says the same as leaving it out.
        p["BYMONTHDAY"]?.let { if ((kind != MONTHLY && kind != YEARLY) || it.toIntOrNull() != day.dayOfMonth) return other }
        p["BYMONTH"]?.let { if (kind != YEARLY || it.toIntOrNull() != day.monthValue) return other }
        var out = Rule(kind, every, weekStart = p["WKST"]?.takeIf { it != "MO" })
        val byDay = p["BYDAY"]
        if (byDay != null) {
            val own = BYDAY[day.dayOfWeek.value - 1]
            out = when {
                kind == WEEKLY -> out.copy(days = byDay.split(',').map { BYDAY.indexOf(it) + 1 }.also { if (0 in it) return other }.sorted())
                kind != MONTHLY || "BYMONTHDAY" in p -> return other
                byDay == "-1$own" && isLastOf(day) -> out.copy(by = By.LAST)
                byDay.replace("+", "") == "${nthOf(day)}$own" && nthOf(day) < 5 -> out.copy(by = By.NTH)
                else -> return other
            }
        } else if (kind == WEEKLY) {
            out = out.copy(days = listOf(day.dayOfWeek.value))
        }
        val count = p["COUNT"]
        val until = p["UNTIL"]
        return when {
            count != null -> out.copy(end = End.COUNT, count = count.toIntOrNull()?.takeIf { it >= 1 } ?: return other)
            until != null -> out.copy(end = End.UNTIL, until = lastDay(until, start, zone) ?: return other)
            else -> out
        }
    }

    /** Whether two repeats write the same rule for an event on [start]. */
    fun same(a: Rule, b: Rule, start: LocalDate): Boolean =
        a.kind == b.kind && (a.kind == OTHER || lines(a, start, true, ZoneOffset.UTC) == lines(b, start, true, ZoneOffset.UTC))

    /** The first day from [from] on that [rule] (seen from its occurrence on [base]) falls on. */
    fun firstOn(rule: Rule, from: LocalDate, base: LocalDate): LocalDate {
        val days = days(rule, base)
        val by = monthBy(rule, base)
        // Eight years and a bit: 29 February can be that far away.
        return generateSequence(from) { it.plusDays(1) }.take(3000).firstOrNull { d ->
            when (rule.kind) {
                WEEKLY -> d.dayOfWeek.value in days
                YEARLY -> d.dayOfMonth == base.dayOfMonth && d.monthValue == base.monthValue
                MONTHLY -> when (by) {
                    By.DAY -> d.dayOfMonth == base.dayOfMonth
                    By.NTH -> d.dayOfWeek == base.dayOfWeek && nthOf(d) == nthOf(base)
                    By.LAST -> d.dayOfWeek == base.dayOfWeek && isLastOf(d)
                }
                else -> true
            }
        } ?: from
    }

    /** What to write for a changed rule; [lines] is null when it no longer repeats. */
    data class Applied(val start: Long, val end: Long, val lines: List<String>?)

    /**
     * A series (or an event that starts repeating) from [start] to [end] with [rule], chosen on its
     * occurrence at [base]. The start moves on to the first day of the rule, as Google shows the first
     * event also on a day that isn't in it. Dates left out by hand ([old]) stay out. The days are
     * those of a clock in [zone].
     */
    fun apply(rule: Rule, start: Long, end: Long, base: Long, asDates: Boolean, zone: ZoneId, old: List<String> = emptyList()): Applied {
        if (rule.kind == NONE) return Applied(start, end, null)
        val from = Instant.ofEpochMilli(start).atZone(zone)
        val chosen = Dates.dayOf(base, zone)
        val first = firstOn(rule, from.toLocalDate(), chosen)
        val at = if (first == from.toLocalDate()) start else first.atTime(from.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
        return Applied(at, Dates.shiftOnClock(end, start, at, zone), lines(rule, chosen, asDates, zone) + old.filter { it.startsWith("EXDATE") })
    }

    /** The recurrence lines of the series [master]. */
    fun linesOf(master: JsonObject): List<String> = master.a("recurrence").mapNotNull { (it as? JsonPrimitive)?.content }

    /** Where the series has the occurrence [e] once the event moves to [start], on a clock in [clock]. */
    fun occurrenceAt(e: CalEvent, start: Long, asDates: Boolean, clock: ZoneId): Long = Recurrence.moveOn(e.originalStart ?: e.start, e.start, start, asDates, clock)

    /**
     * How the series [master] repeats for the form of its occurrence [e], which now starts at
     * [start], and the day the rule is read from. Its days move along with a changed start, as they
     * do when it is saved. [device]: this phone's time zone, for a series of whole days ([asDates]).
     */
    fun ofSeries(master: JsonObject, e: CalEvent, start: Long, asDates: Boolean, device: ZoneId): Pair<Rule, LocalDate> {
        val zone = Recurrence.zoneOf(master) ?: device
        val clock = if (asDates) device else zone
        val at = occurrenceAt(e, start, asDates, clock)
        val base = Instant.ofEpochMilli(at).atZone(clock).toLocalDateTime()
        return read(Recurrence.move(linesOf(master), e.originalStart ?: e.start, at, asDates, zone, device), base, clock) to base.toLocalDate()
    }

    /**
     * The rule for the new series of "this and following". A number of times that wasn't changed
     * covers the whole old series ([old]), so the new one gets what is left of it: [rest], its share
     * of the old rule ([Recurrence.continueFrom]). [at]: the occurrence, on the clock of [zone].
     */
    fun following(rule: Rule, old: List<String>, rest: List<String>, at: LocalDateTime, zone: ZoneId): Rule {
        val was = read(old, at, zone)
        if (rule.end != End.COUNT || was.end != End.COUNT || was.count != rule.count) return rule
        val left = read(rest, at, zone)
        return rule.copy(end = left.end, count = left.count, until = left.until)
    }

    /** The id Google gives the occurrence of series [id] that starts at [start]. */
    fun instanceId(id: String, start: Long, asDates: Boolean, zone: ZoneId): String = "${id}_${Recurrence.until(start, asDates, zone)}"

    /** Where the occurrence [id] of [series] stands, or null when [id] isn't one of its occurrences. */
    fun instanceStart(id: String, series: String, zone: ZoneId): Long? {
        val at = id.takeIf { it.startsWith("${series}_") }?.substring(series.length + 1) ?: return null
        return runCatching {
            if ('T' !in at) return@runCatching Dates.startOfDay(LocalDate.parse(at, DateTimeFormatter.BASIC_ISO_DATE), zone)
            LocalDateTime.parse(at, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")).toInstant(ZoneOffset.UTC).toEpochMilli()
        }.getOrNull()
    }

    /**
     * How a series changed: its place [from] went to [to], in series [id], now with days or times
     * ([asDates]), on the clock [clock], and in another time zone when [rezoned] is set. [after]: only
     * the occurrences from that moment on went along. [lines] and [zone]: how the series repeated.
     */
    data class Change(val id: String, val from: Long, val to: Long, val asDates: Boolean, val clock: ZoneId, val rezoned: ZoneId? = null, val after: Long? = null, val lines: List<String> = emptyList(), val zone: ZoneId = clock)

    /**
     * The new id of occurrence [id] of [series] after [c]: Google names an occurrence after its series
     * and the moment it stands at, so another time, day, zone or series renames them all. Null for an id
     * that isn't renamed. Everything Planner links to an occurrence goes through here. Windows: renamedInstance.
     */
    fun renamed(id: String, series: String, c: Change, device: ZoneId): String? {
        val at = instanceStart(id, series, device) ?: return null
        if (c.after != null && at < c.after) return null
        val moved = Recurrence.moved(c.lines, at, c.from, c.to, c.asDates, c.zone, c.clock) ?: return null
        return instanceId(c.id, if (c.rezoned != null && !c.asDates) EventExtras.rezone(moved, c.clock, c.rezoned) else moved, c.asDates, device)
    }

    /** Project time, a planned routine and a birthday repeat (or don't) by their own rules. */
    fun canChange(e: CalEvent): Boolean = e.routineId == null && e.eventType != "birthday" && e.eventType != "fromGmail"

    /** Sunday is the one weekday of another gender in Italian, so its texts stand apart. */
    fun isSunday(d: LocalDate): Boolean = d.dayOfWeek == DayOfWeek.SUNDAY
}
