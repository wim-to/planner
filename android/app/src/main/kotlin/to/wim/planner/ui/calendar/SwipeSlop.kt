package to.wim.planner.ui.calendar

import kotlin.math.abs

/**
 * Who a finger on the time grid belongs to, from how far it moved since it went down (plain, so it
 * runs on the JVM). The direction it moved most decides, even when one slow frame delivers a move
 * past the touch slop both ways at once: before, the hour grid's vertical scroll then took the
 * gesture, because it looks first, and a sideways swipe in the busy week of 28 December stayed
 * put (Wim, 2026-12-03).
 */
object SwipeSlop {
    enum class Owner { UNDECIDED, SIDEWAYS, OTHER }

    /**
     * [dx], [dy]: px moved since the finger went down; [heldMs]: how long it has been down. A finger
     * held still for [longPressMs] is a long press (marking a time range, dragging an item), never
     * a swipe.
     */
    fun owner(dx: Float, dy: Float, slop: Float, heldMs: Long, longPressMs: Long): Owner = when {
        abs(dx) > slop && abs(dx) > abs(dy) -> Owner.SIDEWAYS
        abs(dy) > slop -> Owner.OTHER
        heldMs >= longPressMs -> Owner.OTHER
        else -> Owner.UNDECIDED
    }
}
