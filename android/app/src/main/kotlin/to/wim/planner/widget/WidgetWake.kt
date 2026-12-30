package to.wim.planner.widget

/**
 * When the phone is unlocked, the list widgets (Planning, Agenda en taken, Taken, Routines) are drawn again from
 * what is already loaded (no network). Since Android 16 QPR1 the home screen sometimes drops a
 * widget's list while the phone is locked and shows it empty until the app draws it again. At most
 * once every two minutes, so unlocking again and again costs nothing extra. Plain, so it is unit
 * tested.
 */
class WidgetWake(private val gapMs: Long = GAP_MS) {
    private var last: Long? = null

    /** True when the widgets are to be drawn at [nowMs] (elapsed time): not when they just were. */
    @Synchronized
    fun due(nowMs: Long): Boolean {
        val before = last
        if (before != null && nowMs >= before && nowMs - before < gapMs) return false
        last = nowMs
        return true
    }

    companion object {
        const val GAP_MS = 120_000L
    }
}
