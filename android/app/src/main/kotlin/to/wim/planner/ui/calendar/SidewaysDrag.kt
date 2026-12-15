package to.wim.planner.ui.calendar

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import kotlin.math.sign

/**
 * A sideways drag over content that also scrolls up and down (the time grid), as Google
 * Calendar's day columns. It looks at every move before the content does (the Initial pass), and
 * [SwipeSlop] decides by the direction the finger moved most. Compose's own horizontal drag looks
 * after the content: when one slow frame delivered a move past the touch slop both ways at once,
 * the vertical scroll took it and the week stayed put (Wim, 2026-12-03). Once sideways, the drag
 * keeps the finger, also when it drifts up or down.
 */
suspend fun PointerInputScope.detectSidewaysDrag(
    onDragStart: (Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, amount: Float) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val slop = viewConfiguration.touchSlop
    val longPress = viewConfiguration.longPressTimeoutMillis
    var id = down.id
    var dx = 0f
    // Until the finger has clearly gone sideways, it may still be a tap, a long press or a scroll.
    var first: PointerInputChange
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == id } ?: return@awaitEachGesture
        if (change.isConsumed) return@awaitEachGesture
        // A second finger before the swipe began: a pinch (zoom), not a swipe.
        if (event.changes.count { it.pressed } > 1) return@awaitEachGesture
        // Every point of the move with its own time: on a slow frame a move that began in time
        // arrives late, and must not count as a finger held still (a long press).
        val samples = change.historical.map { it.position to it.uptimeMillis } + (change.position to change.uptimeMillis)
        var owner = SwipeSlop.Owner.UNDECIDED
        for ((position, time) in samples) {
            val d = position - down.position
            owner = SwipeSlop.owner(d.x, d.y, slop, time - down.uptimeMillis, longPress)
            dx = d.x
            if (owner != SwipeSlop.Owner.UNDECIDED) break
        }
        when (owner) {
            // Lifted before it went anywhere: a tap, not a swipe.
            SwipeSlop.Owner.UNDECIDED -> if (change.pressed) continue else return@awaitEachGesture
            SwipeSlop.Owner.OTHER -> return@awaitEachGesture
            SwipeSlop.Owner.SIDEWAYS -> {
                change.consume()
                first = change
                dx = (change.position - down.position).x
                break
            }
        }
    }
    onDragStart(first.position)
    onDrag(first, dx - sign(dx) * slop)
    // A whole quick flick can arrive at once with the lift (a very busy frame): it still counts.
    if (!first.pressed) {
        onDragEnd()
        return@awaitEachGesture
    }
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == id }
        if (change == null) {
            onDragCancel()
            return@awaitEachGesture
        }
        if (change.changedToUpIgnoreConsumed()) {
            change.consume()
            // Another finger still down carries the drag on, as Compose's own drag does.
            val other = event.changes.firstOrNull { it.pressed && it.id != id }
            if (other == null) {
                onDragEnd()
                return@awaitEachGesture
            }
            id = other.id
            continue
        }
        val amount = change.positionChangeIgnoreConsumed().x
        change.consume()
        onDrag(change, amount)
    }
}
