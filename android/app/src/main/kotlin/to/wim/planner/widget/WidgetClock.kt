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

    /** The text size at which a clock of [chars] bold characters fits [width] on one line, at most [max] (all in dp). */
    fun size(width: Float, chars: Int, max: Float): Float = (width / (chars * CHAR)).coerceIn(MIN_SIZE, max.coerceAtLeast(MIN_SIZE))

    /** The text size (in sp) for [size] sp in a place that has room for 1.3 times that, at the phone's [fontScale]. */
    fun capped(size: Float, fontScale: Float): Float = size * (MAX_SCALE / fontScale.coerceAtLeast(0.1f)).coerceAtMost(1f)

    /** [capped], and never so large that its line is higher than [room] dp. */
    fun fitted(size: Float, room: Float, fontScale: Float): Float = minOf(capped(size, fontScale), room / LINE / fontScale.coerceAtLeast(0.1f))

    /** The height (dp) of a line of [size] sp text, at least [min]: it grows with the phone's [fontScale], so a large text is not cut. */
    fun line(min: Float, size: Float, fontScale: Float): Float = maxOf(min, size * 1.25f * fontScale)

    /** How many whole lines of [line] dp fit in [height] dp, at least one. */
    fun lines(height: Float, line: Float): Int = (height / line).toInt().coerceAtLeast(1)

    /** A character of "0:00:00" in bold, on average, as a part of the text size. */
    private const val CHAR = 0.53f
    private const val MIN_SIZE = 8f
    private const val MAX_SCALE = 1.3f

    /** A line of text, as a part of its size. */
    private const val LINE = 1.2f

    /** True when the timer reached its first hour between [beforeMs] and [nowMs] elapsed, so the widget is redrawn. */
    fun reachedHour(beforeMs: Long, nowMs: Long): Boolean = beforeMs < HOUR && nowMs >= HOUR
}
