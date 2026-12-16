package to.wim.planner.viewmodel

/** When opening Routines reloads them from Notion: not more than once in [MIN_MS]. */
object RoutineReload {
    const val MIN_MS = 5 * 60_000L

    fun due(last: Long, now: Long): Boolean = last == 0L || now - last >= MIN_MS
}
