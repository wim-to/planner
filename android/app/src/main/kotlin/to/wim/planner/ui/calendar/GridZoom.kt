package to.wim.planner.ui.calendar

import kotlin.math.abs

/**
 * Vertical zoom of the hour grid (Dag, 3 dagen, Week): one level for the three views, kept on this
 * device only. 1 is the normal height; the PC and website have the same rules (gridZoom.js).
 */
object GridZoom {
    const val MIN = 0.4f
    const val MAX = 4f

    /** A stored or computed level within the limits; anything unreadable is the normal height. */
    fun clamp(z: Float?): Float = if (z == null || z.isNaN() || z <= 0f) 1f else z.coerceIn(MIN, MAX)

    /** Whether the grid is zoomed in or out (Reset zoom only shows then). */
    fun isZoomed(z: Float): Boolean = abs(clamp(z) - 1f) > 0.01f

    /** The stored text of a level; null (nothing stored) for the normal height. */
    fun encode(z: Float): String? = clamp(z).takeIf { isZoomed(it) }?.toString()

    fun decode(text: String?): Float = clamp(text?.toFloatOrNull())

    /**
     * Whether the pinched level [live] still has to be kept: it differs from the [saved] one. A pinch
     * cut short (a drag starting under the fingers restarts the gesture) keeps its level too (audit B7).
     */
    fun unsaved(live: Float, saved: Float): Boolean = abs(clamp(live) - clamp(saved)) > 0.001f

    /**
     * The scroll position that keeps the same time under the fingers: [focus] px below the top of
     * the visible grid, the hour [oldHour] px high before and [newHour] px after.
     */
    fun anchorScroll(scroll: Float, focus: Float, oldHour: Float, newHour: Float): Float =
        if (oldHour <= 0f || newHour <= 0f) maxOf(0f, scroll) else maxOf(0f, (scroll + focus) * newHour / oldHour - focus)
}
