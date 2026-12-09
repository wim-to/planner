package to.wim.planner.ui.calendar

import kotlin.math.roundToInt

/** The stretch of time marked by a long press and a drag in the day grid. Plain, so it is unit tested. */
object TimeMark {
    private const val STEP = 15
    private const val DAY = 24 * 60

    /**
     * Minutes of the day from the pressed quarter hour ([anchor]) to where the finger is now
     * ([minute]), either way, in whole quarter hours and at least one.
     */
    fun range(anchor: Int, minute: Int): IntRange {
        val a = (anchor / STEP * STEP).coerceIn(0, DAY - STEP)
        val m = minute.coerceIn(0, DAY)
        return if (m >= a) {
            val end = ((m + STEP - 1) / STEP * STEP).coerceIn(a + STEP, DAY)
            a..end
        } else {
            (m / STEP * STEP)..(a + STEP)
        }
    }

    /**
     * The hour a tap in the hour column picks: the hour whose label (on its line) is nearest to
     * [y] px below midnight, [hourPx] px an hour; 0 to 23.
     */
    fun hourAt(y: Float, hourPx: Float): Int = if (hourPx <= 0f) 0 else (y / hourPx).roundToInt().coerceIn(0, 23)
}
