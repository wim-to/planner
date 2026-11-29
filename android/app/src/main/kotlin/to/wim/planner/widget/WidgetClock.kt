package to.wim.planner.widget

/**
 * The widget's running timer as h:mm:ss, like the timer bar. The widget uses a Chronometer, which
 * ticks by itself but writes mm:ss under an hour, so the hour is put in front until then and the
 * widget is redrawn when the hour is reached. Plain, so it is unit tested.
 */
object WidgetClock {
    private const val HOUR = 3_600_000L

    /** The Chronometer's format for a timer that has run [elapsedMs]: "0:%s" under an hour, else "%s". */
    fun format(elapsedMs: Long): String = if (elapsedMs < HOUR) "0:%s" else "%s"

    /** True when the timer reached its first hour between [beforeMs] and [nowMs] elapsed, so the widget is redrawn. */
    fun reachedHour(beforeMs: Long, nowMs: Long): Boolean = beforeMs < HOUR && nowMs >= HOUR
}
