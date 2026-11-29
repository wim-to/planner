package to.wim.planner.data.model

import java.time.LocalDate

/**
 * The date and time formats chosen in Settings (synced keys `dateFormat` and `timeFormat`, the
 * same options and output as Time Tracker for Notion and the web app's `lib/format.js`). Numeric
 * dates and every clock time use them; written-out dates (weekday, month name) follow the language.
 */
object DisplayFormat {
    /** Every date format offered in Settings; the first is the default. */
    val DATE_FORMATS = listOf("DD/MM/YYYY", "MM/DD/YYYY", "YYYY-MM-DD")

    /** Every time format offered in Settings; the first is the default. */
    val TIME_FORMATS = listOf("24h", "12h")

    private fun pad(n: Int) = n.toString().padStart(2, '0')

    /** A date as DD/MM/YYYY, MM/DD/YYYY or YYYY-MM-DD (an unknown format reads as the default). */
    fun date(day: LocalDate, format: String = DATE_FORMATS[0]): String {
        val d = pad(day.dayOfMonth)
        val m = pad(day.monthValue)
        val y = day.year.toString()
        return when (format) {
            "MM/DD/YYYY" -> "$m/$d/$y"
            "YYYY-MM-DD" -> "$y-$m-$d"
            else -> "$d/$m/$y"
        }
    }

    /**
     * A short numeric date for narrow rows: day and month in the order of [format] (29/11, 11/29,
     * 11-29), with the year only when [day] is not in [today]'s year.
     */
    fun shortDate(day: LocalDate, today: LocalDate, format: String = DATE_FORMATS[0]): String {
        if (day.year != today.year) return date(day, format)
        val d = pad(day.dayOfMonth)
        val m = pad(day.monthValue)
        return when (format) {
            "MM/DD/YYYY" -> "$m/$d"
            "YYYY-MM-DD" -> "$m-$d"
            else -> "$d/$m"
        }
    }

    /** A clock time as 14:05 or, with 12h, 02:05 PM (as Time Tracker). */
    fun time(hour: Int, minute: Int, format: String = TIME_FORMATS[0]): String =
        if (format == "12h") "${pad(if (hour % 12 == 0) 12 else hour % 12)}:${pad(minute)} ${if (hour >= 12) "PM" else "AM"}" else "${pad(hour)}:${pad(minute)}"

    /** The label of an hour line in the calendar: 14:00, or with 12h the short 2 PM. */
    fun hour(hour: Int, format: String = TIME_FORMATS[0]): String {
        if (format != "12h") return "${pad(hour)}:00"
        val h = Math.floorMod(hour, 24)
        return "${if (h % 12 == 0) 12 else h % 12} ${if (h >= 12) "PM" else "AM"}"
    }
}
