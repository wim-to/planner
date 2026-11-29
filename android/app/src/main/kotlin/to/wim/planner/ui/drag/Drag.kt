package to.wim.planner.ui.drag

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.remember
import java.time.LocalDate
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Task

/** What is being dragged: a task (to plan, reorder or unplan) or an event (to move it). */
sealed interface DragItem {
    val title: String

    data class TaskItem(val task: Task, val fromHost: String?) : DragItem {
        override val title: String get() = task.title
    }

    data class EventItem(val event: CalEvent) : DragItem {
        override val title: String get() = event.title
    }
}

/** Where the finger is now. */
sealed interface DropHit {
    /** A time in the grid; [hostKey] is the slot or meeting under the finger, [index] the place in a slot or meeting. */
    data class Time(val start: Long, val hostKey: String?, val index: Int?) : DropHit

    data class AllDay(val day: LocalDate) : DropHit

    /** Back to Taken (unplan). */
    data object Taken : DropHit
}

/** Long-press drag across the Taken sheet and the calendar. Positions are window coordinates. */
@Stable
class DragController {
    var item by mutableStateOf<DragItem?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set
    var hit by mutableStateOf<DropHit?>(null)
        private set

    /** Drop targets: each turns a window position into a hit, or null when it is not over it. */
    private val targets = LinkedHashMap<String, (Offset) -> DropHit?>()
    var onDrop: (DragItem, DropHit?) -> Unit = { _, _ -> }

    val dragging: Boolean get() = item != null

    fun register(key: String, resolve: (Offset) -> DropHit?) {
        targets[key] = resolve
    }

    fun unregister(key: String) {
        targets.remove(key)
    }

    fun start(i: DragItem, at: Offset) {
        item = i
        position = at
        hit = resolve(at)
    }

    fun move(by: Offset) {
        position += by
        hit = resolve(position)
    }

    fun moveTo(at: Offset) {
        position = at
        hit = resolve(at)
    }

    fun end() {
        val i = item ?: return
        val h = hit
        item = null
        hit = null
        onDrop(i, h)
    }

    fun cancel() {
        item = null
        hit = null
    }

    // The Taken zone wins: on a phone it lies over the calendar.
    private fun resolve(p: Offset): DropHit? = targets["taken"]?.invoke(p) ?: targets.values.firstNotNullOfOrNull { it(p) }
}

/** Makes this element a drag source: long-press lifts [item]. */
fun Modifier.dragSource(controller: DragController, item: () -> DragItem?): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    this
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(controller) {
            detectDragGesturesAfterLongPress(
                onDragStart = { local ->
                    val c = coords[0]
                    val i = item()
                    if (c != null && i != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        controller.start(i, c.localToWindow(local))
                    }
                },
                onDrag = { change, amount ->
                    change.consume()
                    // The finger's place on screen, even when the source moves under it (the Taken
                    // sheet folds down as a drag starts); summed deltas would drift by that move.
                    val c = coords[0]
                    if (c != null && c.isAttached) controller.moveTo(c.localToWindow(change.position)) else controller.move(amount)
                },
                onDragEnd = { controller.end() },
                onDragCancel = { controller.cancel() },
            )
        }
}
