package to.wim.planner.data.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Date and time helpers shared by the data layer. Times are epoch milliseconds, days are
 * [LocalDate]; the time zone is always passed in so the rules are tested with a fixed zone.
 */
object Dates {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR

    /** True for a date-only value such as `2026-11-28` (an all-day planning or a deadline). */
    fun isDateOnly(value: String): Boolean = value.length <= 10

    /** Local ISO time with offset and seconds, as Notion and Google expect: `2026-11-28T14:15:00+01:00`. */
    fun offsetIso(ms: Long, zone: ZoneId): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
            .truncatedTo(ChronoUnit.SECONDS)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    /** Parses a date, a date-time with offset or `Z`, or a local date-time (read in [zone]). */
    fun parse(value: String?, zone: ZoneId): Long? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        return runCatching {
            when {
                isDateOnly(text) -> LocalDate.parse(text).atStartOfDay(zone).toInstant().toEpochMilli()
                text.endsWith("Z") || Regex("""[+-]\d{2}:?\d{2}$""").containsMatchIn(text.substring(10)) ->
                    OffsetDateTime.parse(normalizeOffset(text)).toInstant().toEpochMilli()
                else -> LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
            }
        }.getOrNull()
    }

    private fun normalizeOffset(text: String): String {
        // "+0100" -> "+01:00" (ClickUp and some Notion values leave out the colon).
        val m = Regex("""([+-]\d{2})(\d{2})$""").find(text) ?: return text
        return text.substring(0, m.range.first) + m.groupValues[1] + ":" + m.groupValues[2]
    }

    fun parseDay(value: String?): LocalDate? =
        value?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.substring(0, 10)) }.getOrNull() }

    /**
     * The day a deadline falls on: a date-only value is that date; a value with a time is the day
     * of that moment in [zone] (23:30 in New York is the next day in Brussels).
     */
    fun localDay(value: String?, zone: ZoneId): LocalDate? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        return if (isDateOnly(text)) parseDay(text) else parse(text, zone)?.let { dayOf(it, zone) } ?: parseDay(text)
    }

    fun dayOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun startOfDay(day: LocalDate, zone: ZoneId): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * A timed event from 0:00 to 0:00 in [zone] (one day or several): shown as an all-day event
     * (spec section 6, "Events from midnight to midnight"). Only how it is shown; Google keeps its times.
     */
    fun isWholeDays(start: Long, end: Long, zone: ZoneId): Boolean =
        end > start && start == startOfDay(dayOf(start, zone), zone) && end == startOfDay(dayOf(end, zone), zone)

    /** Minutes since midnight of [ms] in [zone]. */
    fun minuteOfDay(ms: Long, zone: ZoneId): Int {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return t.hour * 60 + t.minute
    }

    /** The next whole hour from [now] (after 23:00 that is 0:00 tomorrow), or on another chosen [day] that hour, at most 23:00. */
    fun nextHour(now: Long, zone: ZoneId, day: LocalDate? = null): Long {
        val today = dayOf(now, zone)
        val minute = (minuteOfDay(now, zone) / 60 + 1) * 60
        if (minute < 24 * 60) return at(day ?: today, minute, zone)
        return if (day == null || day == today) at(today.plusDays(1), 0, zone) else at(day, 23 * 60, zone)
    }

    /**
     * Where [ms] stands on the clock of [day], in minutes: 0 before that day, 1440 after it. Not the
     * time since midnight, which is an hour off on the day the clock changes.
     */
    fun minuteOn(day: LocalDate, ms: Long, zone: ZoneId): Int {
        val at = dayOf(ms, zone)
        return if (at < day) 0 else if (at > day) 24 * 60 else minuteOfDay(ms, zone)
    }

    /** Whether something from [start] to [end] runs over midnight (22:00 to 00:00 doesn't). */
    fun overMidnight(start: Long, end: Long, zone: ZoneId): Boolean = end > start && dayOf(end - 1, zone) != dayOf(start, zone)

    /** [ms] moved to [day], at the same time of day (an event dragged onto another day of the month). */
    fun moveToDay(ms: Long, day: LocalDate, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return t.plusDays(java.time.temporal.ChronoUnit.DAYS.between(t.toLocalDate(), day)).toInstant().toEpochMilli()
    }

    /**
     * [ms] moved by as much as the clock shows between [from] and [to] in [zone] (a whole series
     * that follows one moved instance). Measured on the clock, not in elapsed time: Saturday 10:00
     * to Sunday 10:00 over a clock change is a day, not 23 or 25 hours.
     */
    fun shiftOnClock(ms: Long, from: Long, to: Long, zone: ZoneId): Long {
        val local = { t: Long -> Instant.ofEpochMilli(t).atZone(zone).toLocalDateTime() }
        return local(ms).plus(java.time.Duration.between(local(from), local(to))).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * [day] at [minuteOfDay] on the clock in [zone], the opposite of [minuteOfDay]. The minutes are
     * added to the local date and time, not to the moment of midnight: on the day the clock changes,
     * 14:00 is 840 minutes on the clock but 13 or 15 hours after midnight.
     */
    fun at(day: LocalDate, minuteOfDay: Int, zone: ZoneId): Long =
        day.atStartOfDay().plusMinutes(minuteOfDay.toLong()).atZone(zone).toInstant().toEpochMilli()

    /** First day of the week that holds [day]; [weekStart] 1 = Monday ... 7 = Sunday (spec: weekStart). */
    fun weekStartOf(day: LocalDate, weekStart: Int): LocalDate =
        day.with(TemporalAdjusters.previousOrSame(DayOfWeek.of(weekStart.coerceIn(1, 7))))

    /** ISO week number, as the calendar header shows it. */
    fun isoWeek(day: LocalDate): Int = day.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
}
