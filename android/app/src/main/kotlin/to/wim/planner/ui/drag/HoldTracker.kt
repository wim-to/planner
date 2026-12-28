package to.wim.planner.ui.drag

import kotlin.math.hypot

/**
 * Tells a long press that was let go (the block's menu) from a drag. A finger never holds still:
 * its jitter adds up to more than the touch slop, so the farthest it got from where the press
 * began decides, not the path it travelled. Positions in window pixels. Plain Kotlin, tested on
 * the JVM.
 */
class HoldTracker {
    private var x = 0f
    private var y = 0f
    private var farthest = 0f

    fun start(x: Float, y: Float) {
        this.x = x
        this.y = y
        farthest = 0f
    }

    fun move(x: Float, y: Float) {
        farthest = maxOf(farthest, hypot(x - this.x, y - this.y))
    }

    /** The finger's place is no longer known: count it as a drag. */
    fun lost() {
        farthest = Float.MAX_VALUE
    }

    fun isHold(slop: Float): Boolean = farthest < slop
}
