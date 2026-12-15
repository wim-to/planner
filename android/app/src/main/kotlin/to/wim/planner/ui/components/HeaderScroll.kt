package to.wim.planner.ui.components

/**
 * The top of Taken, Routines and Tijd (their period and scope buttons and the summary) scrolls away
 * with the list and comes back on the first scroll up, as Material 3's "enter always" top app bar
 * (plain, so it is unit tested; the layout is [ScrollAwayHeader]). The offset is in pixels, from 0
 * (all shown) to -height (all hidden).
 */
object HeaderScroll {
    /** The offset after a scroll of [deltaY] pixels (negative: the list moves up, the header goes with it). */
    fun offset(offset: Float, height: Float, deltaY: Float): Float = if (height <= 0f) 0f else (offset + deltaY).coerceIn(-height, 0f)

    /** The part of [deltaY] the header used: the list scrolls only the rest. */
    fun used(offset: Float, height: Float, deltaY: Float): Float = offset(offset, height, deltaY) - offset

    /** Where a header that was let go half way settles: all shown or all hidden, whichever is nearer. */
    fun settle(offset: Float, height: Float): Float = if (height <= 0f || offset > -height / 2f) 0f else -height
}
