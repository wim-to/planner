package to.wim.planner.watch

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Which part of something with times that runs over several days one day of a list shows (Planning, the
 * widgets, the watch; Wim, 2026-12-29: "19:30–19:00" on each of its days says nothing). Such a day is one
 * slim line. Windows: dayPart (lib/planning.js).
 */
enum class DayPart {
    /** Its first day, when it takes a day or longer: only the start time. Shorter (22:00–02:00) that day keeps both times. */
    FIRST,

    /** A day it covers whole: the dates it runs. */
    MIDDLE,

    /** Its last day: only the end time. */
    LAST,
    ;

    companion object {
        private const val DAY = 86_400_000L

        /** A day or longer from [start] to [end]: it says little about what is on now or next. */
        fun long(start: Long, end: Long): Boolean = end - start >= DAY

        /** The part [day] shows of [start] to [end] (epoch ms); null: an ordinary item, with both times. */
        fun of(start: Long, end: Long, day: LocalDate, zone: ZoneId): DayPart? {
            val first = dayOf(start, zone)
            val last = lastDay(start, end, zone)
            return when {
                first == last -> null
                day <= first -> if (long(start, end)) FIRST else null
                day < last -> MIDDLE
                else -> LAST
            }
        }

        /** The last day it is on: an end at midnight belongs to the day before. */
        fun lastDay(start: Long, end: Long, zone: ZoneId): LocalDate = dayOf(maxOf(start, end - 1), zone)

        private fun dayOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    }
}
