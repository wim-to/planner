package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Which part of a repeating event an edit or delete applies to (spec: "Also in this release" 3). */
enum class SeriesScope { THIS, FOLLOWING, ALL }

/**
 * "This and following" splits a series: a new series starts at the instance with the same rule
 * for the occurrences that were left, and the old series ends before it (RRULE UNTIL). Plain, so
 * it is unit tested.
 */
object Recurrence {
    private val UNTIL_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private val UNTIL_DAY = DateTimeFormatter.ofPattern("yyyyMMdd")

    /**
     * The answers of the "this / following / all" question, in order; the first is chosen when it
     * opens. [following] false leaves out "this and following" (an invitation's own style), [self]
     * false "this event" (a changed repeat rule is never one occurrence's, as in Google Calendar).
     */
    fun scopeChoices(following: Boolean, self: Boolean = true): List<SeriesScope> =
        listOfNotNull(SeriesScope.THIS.takeIf { self }, SeriesScope.FOLLOWING.takeIf { following }, SeriesScope.ALL)

    /**
     * The master's recurrence lines, ended just before [instanceStart] (UNTIL replaces COUNT and an
     * older UNTIL). An all-day series ends on the day before: Google asks a day there, not a moment.
     */
    fun endBefore(lines: List<String>, instanceStart: Long, allDay: Boolean, zone: ZoneId): List<String> {
        val until = until(instanceStart - 1000, allDay, zone)
        return lines.map { line ->
            if (!line.startsWith("RRULE:")) return@map line
            val parts = line.removePrefix("RRULE:").split(';').filter { p ->
                val k = p.substringBefore('=').uppercase()
                k != "UNTIL" && k != "COUNT"
            }
            "RRULE:" + (parts + "UNTIL=$until").joinToString(";")
        }
    }

    /** True when a rule of the series ends after a number of occurrences (COUNT). */
    fun hasCount(lines: List<String>): Boolean = lines.any { it.startsWith("RRULE:") && countOf(it) != null }

    /** True when the series has dates left out or added by hand: its occurrences can't be counted from its instances. */
    fun hasExtraDates(lines: List<String>): Boolean = lines.any { it.startsWith("EXDATE") || it.startsWith("RDATE") }

    private fun countOf(rule: String): Int? =
        rule.removePrefix("RRULE:").split(';').firstOrNull { it.substringBefore('=').uppercase() == "COUNT" }?.substringAfter('=')?.trim()?.toIntOrNull()

    /** How many of the series' occurrences ([starts], deleted ones included) come before [instanceStart]. */
    fun occurrencesBefore(starts: List<Long>, instanceStart: Long): Int = starts.count { it < instanceStart }

    /** An UNTIL value for an occurrence that starts at [ms]: a day for an all-day series, else the moment in UTC. */
    fun until(ms: Long, allDay: Boolean, zone: ZoneId): String =
        if (allDay) UNTIL_DAY.format(Dates.dayOf(ms, zone)) else UNTIL_FORMAT.format(Instant.ofEpochMilli(ms))

    /**
     * The rule for the new series: the same RRULE (an UNTIL stays), and the days left out or added
     * by hand from [from] on (none without it), as days ([allDay]) or moments; [zone] is the series' own.
     * A COUNT becomes what is left of it after the [before] occurrences of the old series, so both
     * halves together end where the series ended. When that is not known, the new series ends at
     * [lastUntil] (see [until]) instead, the last occurrence of the series. With neither the COUNT
     * stays, so the series still ends.
     */
    fun continueFrom(lines: List<String>, before: Int? = null, lastUntil: String? = null, from: Long? = null, allDay: Boolean = false, zone: ZoneId = ZoneOffset.UTC): List<String> = lines.mapNotNull { line ->
        when {
            line.startsWith("RRULE:") -> {
                val count = countOf(line)
                val left = if (count != null && before != null) (count - before).takeIf { it >= 1 } else null
                val parts = line.removePrefix("RRULE:").split(';').mapNotNull { p ->
                    when {
                        p.substringBefore('=').uppercase() != "COUNT" -> p
                        left != null -> "COUNT=$left"
                        lastUntil != null -> null
                        else -> p
                    }
                }
                "RRULE:" + (if (count != null && left == null && lastUntil != null) parts + "UNTIL=$lastUntil" else parts).joinToString(";")
            }
            line.startsWith("EXDATE") || line.startsWith("RDATE") -> from?.let { mapDates(line, zone, allDay) { ms -> ms.takeIf { it >= from } } }
            else -> line
        }
    }

    /** Whether [e] is the first occurrence of its series [master]: "this and following" is then the whole series. */
    fun isFirst(e: CalEvent, master: JsonObject, zone: ZoneId): Boolean {
        val first = Dates.parse(master.o("start").s("dateTime") ?: master.o("start").s("date"), zone) ?: return false
        return (e.originalStart ?: e.start) <= first
    }

    /** The time zone the series [master] repeats in, or null for this device's (a day, or a name nobody knows). */
    fun zoneOf(master: JsonObject): ZoneId? = master.o("start").s("timeZone")?.let { runCatching { ZoneId.of(it) }.getOrNull() }

    private val DAYS = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    /** An RRULE UNTIL as a local date and time. A day counts in full: its midnight for a series that starts at 0:00, else its last second. */
    private fun readUntil(value: String, start: LocalDateTime, zone: ZoneId): LocalDateTime? = runCatching {
        if ('T' !in value) return@runCatching LocalDate.parse(value, UNTIL_DAY).let { if (start.toLocalTime() == LocalTime.MIDNIGHT) it.atStartOfDay() else it.atTime(23, 59, 59) }
        val at = LocalDateTime.parse(value.removeSuffix("Z"), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
        if (value.endsWith("Z")) at.atZone(ZoneOffset.UTC).withZoneSameInstant(zone).toLocalDateTime() else at
    }.getOrNull()

    /** "2TU" (or "-1TU") for the day of the month [to] is, in the way [value] counted [from]; null when [value] isn't [from]'s day. A fifth week becomes the last: not every month has five. */
    private fun movedNth(value: String, from: LocalDate, to: LocalDate): String? {
        val m = Regex("([+-]?)(\\d)([A-Z]{2})").matchEntire(value) ?: return null
        if (m.groupValues[3] != DAYS[from.dayOfWeek.value - 1]) return null
        val week = (to.dayOfMonth + 6) / 7
        val nth = if (week > 4 || (m.groupValues[1] == "-" && to.dayOfMonth > to.lengthOfMonth() - 7)) -1 else week
        return "$nth${DAYS[to.dayOfWeek.value - 1]}"
    }

    /**
     * The recurrence of a series whose first occurrence moves from [from] to [to], as days or times
     * ([allDay]). The days in the rule move along (every Monday becomes every Wednesday, the 14th
     * the 16th): Google keeps the rule as it is written, so without this the series stays on its
     * old days beside a first occurrence on the new one. An UNTIL and the days left out by hand move
     * by the same amount, so the series keeps as many occurrences and no left-out one comes back, and take the form Google asks ([until]). The days are those
     * of the calendar in [zone], the series' own time zone ([zoneOf]); what becomes a day is one on
     * this device's calendar ([device]). Windows: moveRecurrence.
     */
    fun move(lines: List<String>, from: Long, to: Long, allDay: Boolean, zone: ZoneId, device: ZoneId = zone): List<String> {
        val next = if (allDay) device else zone
        val a = Instant.ofEpochMilli(from).atZone(zone).toLocalDateTime()
        val b = Instant.ofEpochMilli(to).atZone(next).toLocalDateTime()
        val days = ChronoUnit.DAYS.between(a.toLocalDate(), b.toLocalDate())
        return lines.mapNotNull { line ->
            if (!line.startsWith("RRULE:")) return@mapNotNull mapDates(line, zone, allDay, next) { Dates.shiftOnClock(it, from, to, next) }
            val parts = line.removePrefix("RRULE:").split(';').filter { it.isNotEmpty() }.map { it.substringBefore('=').uppercase() to it.substringAfter('=').uppercase() }
            val freq = parts.firstOrNull { it.first == "FREQ" }?.second
            "RRULE:" + parts.joinToString(";") { (k, v) ->
                val value = when {
                    k == "UNTIL" -> readUntil(v, a, zone)?.let { until(Dates.shiftOnClock(it.atZone(zone).toInstant().toEpochMilli(), from, to, next), allDay, next) }
                    days == 0L -> null
                    k == "BYDAY" && freq == "WEEKLY" -> v.split(',').joinToString(",") { d -> DAYS.indexOf(d).let { if (it < 0) d else DAYS[Math.floorMod(it + days, 7)] } }
                    k == "BYDAY" && (freq == "MONTHLY" || freq == "YEARLY") -> movedNth(v, a.toLocalDate(), b.toLocalDate())
                    k == "BYMONTHDAY" && v == a.dayOfMonth.toString() -> b.dayOfMonth.toString()
                    k == "BYMONTH" && v == a.monthValue.toString() -> b.monthValue.toString()
                    else -> null
                }
                "$k=${value ?: v}"
            }
        }
    }

    private val DATE_LINE = Regex("(EXDATE|RDATE)([^:]*):(.*)")
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /** An EXDATE or RDATE line for [dates], as days on a calendar in [zone] ([allDay]) or moments. */
    fun dateLine(name: String, dates: List<Long>, allDay: Boolean, zone: ZoneId): String =
        name + (if (allDay) ";VALUE=DATE:" else ":") + dates.joinToString(",") { until(it, allDay, zone) }

    /**
     * An EXDATE or RDATE line with every date as [fn] answers it, null to leave it out. A day, or a
     * time without a zone of its own, is one in [zone]; days are written on a calendar in [device].
     * Null when no date is left. A line that can't be read, and every other line, stays as it is.
     * Windows: mapDates (lib/zones.js).
     */
    fun mapDates(line: String, zone: ZoneId, allDay: Boolean, device: ZoneId = zone, fn: (Long) -> Long?): String? {
        val m = DATE_LINE.matchEntire(line) ?: return line
        val own = Regex(";TZID=([^;]+)").find(m.groupValues[2])?.groupValues?.get(1)?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
        val dates = m.groupValues[3].split(',').map { v ->
            runCatching {
                when {
                    'T' !in v -> LocalDate.parse(v.trim(), UNTIL_DAY).atStartOfDay(zone)
                    v.trim().endsWith("Z") -> LocalDateTime.parse(v.trim().removeSuffix("Z"), STAMP).atZone(ZoneOffset.UTC)
                    else -> LocalDateTime.parse(v.trim(), STAMP).atZone(own)
                }.toInstant().toEpochMilli()
            }.getOrNull() ?: return line
        }
        val next = dates.map(fn)
        if (next == dates && ('T' !in m.groupValues[3]) == allDay) return line
        val left = next.filterNotNull()
        return if (left.isEmpty()) null else dateLine(m.groupValues[1], left, allDay, device)
    }

    /**
     * [lines] with the occurrences that were deleted one by one ([skipped]: where they stood) as days
     * left out. Google remembers those by their place in the series: once the series moves or goes on
     * as a new one, they would come back. Windows: withSkipped.
     */
    fun withSkipped(lines: List<String>, skipped: List<Long>, allDay: Boolean, zone: ZoneId): List<String> =
        if (skipped.isEmpty()) lines else lines + dateLine("EXDATE", skipped, allDay, zone)

    /** The event id an edit with [scope] goes to: the instance, or the series master. */
    fun targetId(e: CalEvent, scope: SeriesScope): String = if (scope == SeriesScope.THIS) e.id else e.recurringEventId ?: e.id
}
