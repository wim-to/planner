package to.wim.planner.widget

/**
 * When the screen turns on or the phone is unlocked, the list widgets (Planning, Agenda en taken)
 * are drawn again. Since Android 16 QPR1 the home screen sometimes drops a widget's list while the
 * phone is locked and shows it empty until the app draws it again. Screen on and unlock come a
 * moment apart, so one draw covers both. Plain, so it is unit tested.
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
        const val GAP_MS = 3_000L
    }
}
