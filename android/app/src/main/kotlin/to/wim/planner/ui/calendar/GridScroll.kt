package to.wim.planner.ui.calendar

/** Where the day, 3-day and week grid opens; the grid itself always runs from 00:00 to 24:00. */
object GridScroll {
    /**
     * The hour at the top of the screen when the grid opens: an hour before now when today is
     * shown, else the start of the day from the settings ("Dag begint om").
     */
    fun openHour(todayShown: Boolean, minuteNow: Int, hoursFrom: Int, hoursTo: Int): Int =
        if (todayShown) (minuteNow / 60 - 1).coerceIn(0, 23) else hoursFrom.coerceIn(0, maxOf(0, hoursTo - 1))
}
