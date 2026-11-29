package to.wim.planner.data.model

/** What "+" can make: the one place to create anything (as "+" on Windows and the web). */
enum class NewKind { EVENT, SLOT, TASK, TIMER }

object NewKinds {
    /** The kinds "+" offers, in this order: Timer only when time tracking is set up. */
    fun offered(canTime: Boolean): List<NewKind> = NewKind.entries.filter { it != NewKind.TIMER || canTime }

    /** A timer starts now, unless a time was picked in the calendar: then it records that range. */
    fun timerStartsNow(pickedStart: Long?): Boolean = pickedStart == null

    /** The range a picked time stands for: one hour from [start], as a new event. */
    fun pickedRange(start: Long): Pair<Long, Long> = start to start + Dates.HOUR
}
