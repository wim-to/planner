package to.wim.planner.ui.calendar

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Two fingers pinching the hour grid, before the grid itself sees them (the Initial pass): every
 * step gives the change in spread ([onPinch] factor, above 1 wider apart) and the middle between
 * the fingers. While two fingers are down, nothing under them scrolls, swipes, drags or opens. One
 * finger alone is left to the grid. Mostly the up and down spread counts: the grid zooms in height.
 */
suspend fun PointerInputScope.detectVerticalPinch(
    onPinch: (factor: Float, focusY: Float) -> Unit,
    onEnd: () -> Unit,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val minSpread = 8.dp.toPx()
    var pinching = false
    var spread = 0f
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val pressed = event.changes.filter { it.pressed }
        if (pressed.size >= 2) {
            val a = pressed[0].position
            val b = pressed[1].position
            val now = gap(a, b)
            if (pinching && spread > minSpread && now > minSpread) onPinch(now / spread, (a.y + b.y) / 2f)
            pinching = true
            spread = now
            event.changes.forEach { it.consume() }
        } else {
            // After a pinch, the finger left behind does not start a scroll or a tap.
            if (pinching) event.changes.forEach { it.consume() }
            spread = 0f
            if (pressed.isEmpty()) {
                if (pinching) onEnd()
                return@awaitEachGesture
            }
        }
    }
}

private fun gap(a: Offset, b: Offset): Float = abs(a.y - b.y) + abs(a.x - b.x) / 4f
