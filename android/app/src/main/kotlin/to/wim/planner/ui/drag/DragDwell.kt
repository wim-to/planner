package to.wim.planner.ui.drag

/**
 * What a dragged item is held on opens after a moment (Wim, 2026-12-28): a date its day, the handle or the
 * week's arrow the month. Asked every frame with what lies under the finger. After opening, whatever came to
 * lie there doesn't count until the finger has left it. Plain, so it is unit tested. Windows: `lib/dragDwell.js`.
 */
class DragDwell {
    private var key: String? = null
    private var since = 0L
    private var hold = 0L
    private var skip: String? = null
    private var settledAt = 0L

    /** The finger is on [on] (null: on nothing that opens) at [now] (ms): true once it was held there for [ms]. */
    fun over(on: String?, ms: Long, now: Long): Boolean {
        if (now < settledAt) skip = on else if (on != skip) skip = null
        if (on == null || on == skip) {
            key = null
            return false
        }
        if (on != key) {
            key = on
            since = now
        }
        hold = ms
        if (now - since < ms) return false
        opened(now)
        return true
    }

    /** Another stage or day came in: what lies under the finger once it stands still is skipped. */
    fun opened(now: Long) {
        key = null
        skip = null
        settledAt = now + SETTLE
    }

    /** How far the hold on [on] is, 0 to 1. */
    fun progress(on: String, now: Long): Float = if (key != on || hold <= 0) 0f else ((now - since).toFloat() / hold).coerceIn(0f, 1f)

    /** The drag is over. */
    fun reset() {
        key = null
        skip = null
        settledAt = 0L
    }

    companion object {
        /** On a phone, where the finger covers what it is on. */
        const val PHONE = 800L

        /** On a wide screen: a day, and the arrow of a week. */
        const val DAY = 650L
        const val ARROW = 500L

        /** How long a stage takes to come in, with a little over. */
        const val SETTLE = 360L
    }
}
