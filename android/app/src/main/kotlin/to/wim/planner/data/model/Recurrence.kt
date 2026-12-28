package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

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
        return lines.mapNotNull { line ->
            // A day added by hand goes along with the part it is in.
            if (line.startsWith("RDATE")) return@mapNotNull mapDates(line, zone, allDay) { ms -> ms.takeIf { it < instanceStart } }
            if (!line.startsWith("RRULE:")) return@mapNotNull line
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
                // Used up (the count and the list don't add up): [lastUntil] decides, else the occurrence itself is left (as Windows).
                val left = if (count != null && before != null) (count - before).takeIf { it >= 1 } ?: 1.takeIf { lastUntil == null } else null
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

    private val MONTH_KEYS = setOf("FREQ", "INTERVAL", "COUNT", "UNTIL", "WKST", "BYDAY", "BYMONTHDAY", "BYMONTH")

    /** The day of [month] that [nth] ("2TU", "-1TU") or else the day [date] falls on; null when that month hasn't got it. */
    private fun dayIn(month: YearMonth, nth: String?, date: Int): LocalDate? {
        if (nth == null) return if (date <= month.lengthOfMonth()) month.atDay(date) else null
        val m = Regex("([+-]?)(\\d)([A-Z]{2})").matchEntire(nth) ?: return null
        val n = m.groupValues[2].toInt()
        val on = DayOfWeek.of(DAYS.indexOf(m.groupValues[3]) + 1)
        val day = month.atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(if (m.groupValues[1] == "-") -n else n, on))
        return day.takeIf { YearMonth.from(it) == month }
    }

    /**
     * How a monthly or yearly repeat moves when an occurrence goes to another day: its months differ
     * in length, so its occurrences don't all move by the same number of days. Each goes to the new
     * rule's day, as many months on as that one did. Windows: monthMove (lib/recurring.js).
     */
    private class MonthMove(
        private val was: String?,
        private val nth: String?,
        private val a: LocalDateTime,
        private val b: LocalDateTime,
        private val step: Long,
        private val zone: ZoneId,
        private val next: ZoneId,
        private val plain: (Long) -> Long,
    ) {
        private val on = ChronoUnit.MONTHS.between(YearMonth.from(a), YearMonth.from(b))

        private fun ms(day: LocalDate) = day.atTime(b.toLocalTime()).atZone(next).toInstant().toEpochMilli()

        private fun goes(month: YearMonth): Long? = dayIn(month.plusMonths(on), nth, b.dayOfMonth)?.let(::ms)

        private fun clock(ms: Long): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()

        /** Where the occurrence at [ms] goes, null when that month hasn't got the day. */
        fun occurrence(ms: Long): Long? = goes(YearMonth.from(clock(ms)))

        /** The same for the first one, or the next that exists. */
        fun start(ms: Long): Long = (0L until 100L).firstNotNullOfOrNull { goes(YearMonth.from(clock(ms)).plusMonths(it * step)) } ?: plain(ms)

        /** The last moment that keeps as many occurrences as [ms] did. */
        fun until(ms: Long): Long {
            val u = clock(ms)
            var month = YearMonth.from(u)
            val day = dayIn(month, was, a.dayOfMonth)
            if (day == null || day.atTime(a.toLocalTime()) > u) month = month.minusMonths(1)
            val last = goes(month) ?: ms(month.plusMonths(on).atEndOfMonth())
            val after = goes(month.plusMonths(1))
            val same = plain(ms)
            return if (same >= last && (after == null || same < after)) same else last
        }
    }

    /** The [MonthMove] of [lines] whose occurrence at [from] goes to [to]; null for any other repeat, or the same day. */
    private fun monthMove(lines: List<String>, from: Long, to: Long, allDay: Boolean, zone: ZoneId, next: ZoneId): MonthMove? {
        val rule = lines.filter { it.startsWith("RRULE:") }.singleOrNull() ?: return null
        val p = rule.removePrefix("RRULE:").uppercase().split(';').filter { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val a = Instant.ofEpochMilli(from).atZone(zone).toLocalDateTime()
        val b = Instant.ofEpochMilli(to).atZone(next).toLocalDateTime()
        val yearly = p["FREQ"] == "YEARLY"
        if (a.toLocalDate() == b.toLocalDate() || (!yearly && p["FREQ"] != "MONTHLY") || p.keys.any { it !in MONTH_KEYS }) return null
        val byDay = p["BYDAY"]
        val nth = byDay?.let { movedNth(it, a.toLocalDate(), b.toLocalDate()) }
        if (byDay != null && (nth == null || yearly || "BYMONTHDAY" in p)) return null
        if (p["BYMONTHDAY"].let { it != null && it != a.dayOfMonth.toString() }) return null
        if (p["BYMONTH"].let { it != null && (!yearly || it != a.monthValue.toString()) }) return null
        val step = (p["INTERVAL"]?.toLongOrNull()?.takeIf { it >= 1 } ?: 1) * (if (yearly) 12 else 1)
        return MonthMove(byDay, nth, a, b, step, zone, next) { moveOn(it, from, to, allDay, zone, next) }
    }

    /**
     * [ms] moved as far as an occurrence goes from [from] to [to]: on the clock of [zone], or, when it
     * becomes whole days ([allDay]), by the days between the calendar there and this phone's ([device]).
     * By the clock here a series in another time zone lands a day off where the clock changes on
     * another date (audit 2026-12-23, round 2). Windows: moveOn.
     */
    fun moveOn(ms: Long, from: Long, to: Long, allDay: Boolean, zone: ZoneId, device: ZoneId = zone): Long {
        if (!allDay) return Dates.shiftOnClock(ms, from, to, zone)
        val a = Instant.ofEpochMilli(from).atZone(zone).toLocalDateTime()
        val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().minusNanos(a.toLocalTime().toNanoOfDay()).toLocalDate()
        val days = ChronoUnit.DAYS.between(a.toLocalDate(), Instant.ofEpochMilli(to).atZone(device).toLocalDate())
        return Dates.startOfDay(day.plusDays(days), device)
    }

    /**
     * Where the occurrence at [ms] of a series ([lines]) goes when the one at [from] goes to [to]; null
     * when it is no longer there. [zone] and [device] as in [move]. Windows: movedOccurrence.
     */
    fun moved(lines: List<String>, ms: Long, from: Long, to: Long, allDay: Boolean, zone: ZoneId, device: ZoneId = zone): Long? {
        val next = if (allDay) device else zone
        val months = monthMove(lines, from, to, allDay, zone, next) ?: return moveOn(ms, from, to, allDay, zone, next)
        return months.occurrence(ms)
    }

    /** Where the series' first occurrence, at [ms], goes: as [moved], or the first one that is there. */
    fun movedStart(lines: List<String>, ms: Long, from: Long, to: Long, allDay: Boolean, zone: ZoneId, device: ZoneId = zone): Long {
        val next = if (allDay) device else zone
        return monthMove(lines, from, to, allDay, zone, next)?.start(ms) ?: moveOn(ms, from, to, allDay, zone, next)
    }

    /**
     * The first day of the week for a weekly rule ([parts]) whose days move by [days], when its days no
     * longer share a week: with "every two weeks on Monday and Thursday" moved to Sunday and Wednesday,
     * the week has to begin on Sunday, or the two days end up in different weeks. Null when the week
     * can stay as it is. Windows: movedWeekStart.
     */
    private fun movedWeekStart(parts: List<Pair<String, String>>, days: Long): String? {
        fun get(key: String) = parts.firstOrNull { it.first == key }?.second
        if (get("FREQ") != "WEEKLY" || (get("INTERVAL")?.toIntOrNull() ?: 1) <= 1) return null
        val first = maxOf(0, DAYS.indexOf(get("WKST") ?: "MO"))
        val weeks = get("BYDAY").orEmpty().split(',').filter { it in DAYS }.map { Math.floorDiv(Math.floorMod(DAYS.indexOf(it) - first, 7) + days, 7L) }
        return if (weeks.toSet().size > 1) DAYS[Math.floorMod(first + days, 7L).toInt()] else null
    }

    /**
     * The recurrence of a series of which an occurrence moves from [from] to [to], as days or times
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
        val months = monthMove(lines, from, to, allDay, zone, next)
        return lines.mapNotNull { line ->
            if (!line.startsWith("RRULE:")) return@mapNotNull mapDates(line, zone, allDay, next) { if (months != null) months.occurrence(it) else moveOn(it, from, to, allDay, zone, next) }
            val parts = line.removePrefix("RRULE:").split(';').filter { it.isNotEmpty() }.map { it.substringBefore('=').uppercase() to it.substringAfter('=').uppercase() }
            val freq = parts.firstOrNull { it.first == "FREQ" }?.second
            val week = movedWeekStart(parts, days)
            val all = if (week == null || parts.any { it.first == "WKST" }) parts else parts + ("WKST" to week)
            "RRULE:" + all.joinToString(";") { (k, v) ->
                val value = when {
                    k == "UNTIL" -> readUntil(v, a, zone)?.let { it.atZone(zone).toInstant().toEpochMilli() }?.let { until(months?.until(it) ?: moveOn(it, from, to, allDay, zone, next), allDay, next) }
                    days == 0L -> null
                    k == "WKST" -> week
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
