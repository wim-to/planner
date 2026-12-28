package to.wim.planner.ui.calendar

/**
 * Past the end of the hours comes the next day (or week), past the top the one before (Wim, 2026-12-28): the
 * finger has to pull on a good way there, and one touch gives one step. Plain, so it is unit tested.
 * Windows: `lib/edgePull.js`.
 */
class EdgePull(private val distance: Float) {
    private var from = Float.NaN
    private var done = false

    /** The finger is at [y] with the hours at their [top] and or [end]: 1 for the next, -1 for the one before, 0 for nothing yet. */
    fun touch(y: Float, top: Boolean, end: Boolean): Int {
        if (done) return 0
        if (!top && !end) {
            from = Float.NaN
            return 0
        }
        if (from.isNaN()) from = y
        // Only the way past the end that was reached counts.
        if (!end) from = minOf(from, y)
        if (!top) from = maxOf(from, y)
        if (kotlin.math.abs(from - y) < distance) return 0
        done = true
        return if (from > y) 1 else -1
    }

    /** The finger is up: the next touch may go on again. */
    fun lift() {
        from = Float.NaN
        done = false
    }

    companion object {
        /** How far (dp) the finger pulls on past the end. */
        const val PULL = 96
    }
}
