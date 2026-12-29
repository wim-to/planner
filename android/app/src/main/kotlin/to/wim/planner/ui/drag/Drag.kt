package to.wim.planner.ui.drag

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import java.time.LocalDate
import java.time.ZoneId
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.rememberBuzz
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.EventMove
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Routine

/** What is being dragged: a task (to plan, reorder or unplan), an event (to move it), a routine or a project (a new time slot). */
sealed interface DragItem {
    val title: String

    data class TaskItem(val task: Task, val fromHost: String?) : DragItem {
        override val title: String get() = task.title
    }

    data class EventItem(val event: CalEvent) : DragItem {
        override val title: String get() = event.title
    }

    /** A routine from the Routines tab ([moment] null: plan it) or a moment already in the calendar (move it). */
    data class RoutineItem(val routine: Routine, val moment: CalMoment?) : DragItem {
        override val title: String get() = routine.name
    }

    /** A project from the Tijd list beside the calendar: dropped on an hour it becomes a time slot of [minutes]. */
    data class ProjectItem(val project: Project, val minutes: Int) : DragItem {
        override val title: String get() = project.name
    }

    /**
     * Lifted from the list under or beside the calendar (a task or routine not planned yet, a
     * project): its cancel zone lies on that list, where the finger starts (Wim, 2026-12-15).
     */
    val fromList: Boolean
        get() = when (this) {
            is TaskItem -> task.ps == null && fromHost == null
            is RoutineItem -> moment == null
            is ProjectItem -> true
            is EventItem -> false
        }
}

/** Where the finger is now. */
sealed interface DropHit {
    /**
     * A time in the grid; [hostKey] is the slot or meeting under the finger, [index] the place in a
     * slot or meeting. [snapKey]: the planned task or slot of the dragged task's own project it
     * snaps into (dropped on or against it), which makes or grows a time slot.
     */
    data class Time(val start: Long, val hostKey: String?, val index: Int?, val snapKey: String? = null) : DropHit

    data class AllDay(val day: LocalDate) : DropHit

    /**
     * A day of the Planning list, which has no hours (Wim, 2026-12-14): a task, routine or event
     * planned at a time keeps that time on [day]; one without a time gets the whole day.
     */
    data class Day(val day: LocalDate) : DropHit

    /** Back to Taken (unplan). */
    data object Taken : DropHit

    /** Back to the Routines tab of the sheet or side panel (a planned routine leaves the calendar). */
    data object Routines : DropHit

    /** The cancel zone (over the top bar, or on the list the item was lifted from): the drag ends without a change. */
    data object Cancel : DropHit
}

/**
 * How far above the finger the block of an item from a list hangs (Wim, 2026-12-29: under the finger it was
 * hidden), in pixels: all of a short block and the first hour of a long one, with a small [gap]. Plain, so it is unit tested.
 */
object DropLift {
    /** [y]: the finger in a day [day] high. At the day's end the gap closes, so its last quarter can be reached too. */
    fun of(y: Float, day: Float, block: Float, most: Float, gap: Float): Float = minOf(block, most) + minOf(gap, (day - y).coerceAtLeast(0f))
}

/** Long-press drag across the Taken sheet and the calendar. Positions are window coordinates. */
@Stable
class DragController {
    private companion object {
        /** The targets that lie over the calendar and win over it (see [resolve]). */
        val COVERS = listOf("cancel", "taken", "routines")
    }

    var item by mutableStateOf<DragItem?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set
    var hit by mutableStateOf<DropHit?>(null)
        private set

    /** How far below the item's own start it was picked up, in minutes (0: not from the grid). */
    var grabMinutes = 0.0
        private set

    /** Which of its days the finger holds, counted from the item's own first day; null when its source only tells minutes. */
    private var grabDays: Long? = null

    /** The day the item starts on when the finger is over [day]: as far from the finger as where it was picked up. */
    fun startDay(day: LocalDate): LocalDate = grabDays?.let(day::minusDays) ?: EventMove.startDay(day, grabMinutes)

    /** [startDay] on a place for whole days: a task with hours becomes a whole day there, the one under the finger. */
    fun wholeDay(day: LocalDate, zone: ZoneId): LocalDate =
        if ((item as? DragItem.TaskItem)?.let { EventMove.byDays(it.task, zone) } == false) day else startDay(day)

    /** Whether the finger holds the item at a spot of its own block (moved in the grid); else the block hangs above the finger ([DropLift]). */
    var held by mutableStateOf(false)
        private set

    /** The hours show the block about to land above the finger: the card at the finger would cover it. */
    val previewAbove: Boolean get() = !held && (hit as? DropHit.Time)?.let { it.hostKey == null } == true

    /** The finger came down beside the calendar's toolbar ([to.wim.planner.ui.ToolbarPlacement.shields]): nothing is picked up or made there. */
    var shielded = false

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

    /**
     * Removes [key] only while it still holds [resolve]: two lists can use the same key (the drawer's
     * Taken and the Taken tab), and one leaving must not take the other's target with it.
     */
    fun unregister(key: String, resolve: (Offset) -> DropHit?) {
        if (targets[key] === resolve) targets.remove(key)
    }

    /**
     * The source that lifted the item. Only it may move, drop or cancel the drag: an event's task
     * rows are drag sources inside the event's own, and both see the same long press. Without an
     * owner the outer one cancelled the drag while the inner one kept moving it, which left the
     * drop preview on the grid with nothing to drop.
     */
    private var owner: Any? = null

    /** Lifts [i] for [source]; false when another drag already runs. */
    fun start(i: DragItem, at: Offset, source: Any = Unit, grab: Double? = null, days: Long? = null): Boolean {
        if (item != null) return false
        owner = source
        grabMinutes = grab ?: 0.0
        grabDays = days
        held = grab != null
        item = i
        position = at
        hit = resolve(at)
        return true
    }

    fun move(by: Offset, source: Any = Unit) {
        if (item == null || owner != source) return
        position += by
        hit = resolve(position)
    }

    fun moveTo(at: Offset, source: Any = Unit) {
        if (item == null || owner != source) return
        position = at
        hit = resolve(at)
    }

    fun end(source: Any = Unit) {
        if (owner != source) return
        val i = item ?: return
        // Asked again: a list or the hours may have scrolled on under a still finger since the last move.
        val h = resolve(position)
        clear()
        onDrop(i, h.takeUnless { it == DropHit.Cancel })
    }

    fun cancel(source: Any = Unit) {
        if (owner != source) return
        clear()
    }

    /**
     * Asks the targets again with the finger where it is: a list or the hours scrolled on under a
     * finger held still (near an edge), so another time or day lies under it now.
     */
    fun refresh() {
        if (item == null) return
        hit = resolve(position)
    }

    /**
     * Whether something that lies over the calendar takes [p]: the cancel zone, or Taken or the
     * Routines side (on a phone the folded list over the calendar's bottom).
     */
    fun covered(p: Offset): Boolean = COVERS.any { targets[it]?.invoke(p) != null }

    /** Whether [source] lifted the item being dragged now. */
    fun owns(source: Any): Boolean = item != null && owner == source

    private fun clear() {
        item = null
        hit = null
        owner = null
        grabMinutes = 0.0
        grabDays = null
        held = false
    }

    // The cancel zone wins, then Taken: on a phone it lies over the calendar.
    private fun resolve(p: Offset): DropHit? = targets["cancel"]?.invoke(p) ?: targets["taken"]?.invoke(p) ?: targets["routines"]?.invoke(p) ?: targets.values.firstNotNullOfOrNull { it(p) }
}

/**
 * Makes this element a drag source: long-press lifts [item]. [grab] turns the finger's place in the
 * element into minutes below the item's start (a block in the hour grid), so a moved block keeps
 * the spot where the finger holds it. [grabDay]: which of its days the finger holds, for an item on
 * whole days. A long press let go without moving changes nothing; [onHold] is called then (the block's menu).
 */
fun Modifier.dragSource(controller: DragController, grab: ((Offset) -> Double)? = null, grabDay: ((Offset) -> Long)? = null, onHold: (() -> Unit)? = null, item: () -> DragItem?): Modifier = composed {
    val buzz = rememberBuzz()
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // This source's token: only the source that lifted the item moves and drops it.
    val token = remember { Any() }
    val hold = rememberUpdatedState(onHold)
    // The gesture below lives as long as the element: it must lift today's item, not the one it was made with.
    val currentItem = rememberUpdatedState(item)
    val currentGrab = rememberUpdatedState(grab)
    val currentDay = rememberUpdatedState(grabDay)
    // A long press let go near where it began is a hold (the menu), not a drag.
    val travel = remember { HoldTracker() }
    // A row of a lazy list (Planning, Taken) would be disposed once it scrolls out of view under the
    // held item, which cancelled the drag: it stays pinned (composed) while its own drag runs.
    val pinnable = LocalPinnableContainer.current
    val pin = remember { arrayOfNulls<PinnableContainer.PinnedHandle>(1) }
    fun unpin() {
        pin[0]?.release()
        pin[0] = null
    }
    // A source that leaves the screen mid-drag can no longer follow the finger: drop nothing.
    DisposableEffect(controller) {
        onDispose {
            unpin()
            controller.cancel(token)
        }
    }
    this
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(controller) {
            detectDragGesturesAfterLongPress(
                onDragStart = { local ->
                    val c = coords[0]
                    val i = currentItem.value()
                    val at = c?.localToWindow(local) ?: local
                    travel.start(at.x, at.y)
                    if (c != null && i != null && !controller.shielded && controller.start(i, at, token, currentGrab.value?.invoke(local), currentDay.value?.invoke(local))) {
                        if (pin[0] == null) pin[0] = pinnable?.pin()
                        buzz(Buzz.LIFT)
                    }
                },
                onDrag = { change, amount ->
                    if (!controller.owns(token)) return@detectDragGesturesAfterLongPress
                    change.consume()
                    // The finger's place on screen, even when the source moves under it (the Taken
                    // sheet folds down as a drag starts); summed deltas would drift by that move.
                    val c = coords[0]
                    if (c != null && c.isAttached) {
                        val at = c.localToWindow(change.position)
                        travel.move(at.x, at.y)
                        controller.moveTo(at, token)
                    } else {
                        travel.lost()
                        controller.move(amount, token)
                    }
                },
                onDragEnd = {
                    unpin()
                    if (controller.owns(token) && travel.isHold(viewConfiguration.touchSlop)) {
                        controller.cancel(token)
                        hold.value?.invoke()
                    } else {
                        controller.end(token)
                    }
                },
                onDragCancel = {
                    unpin()
                    controller.cancel(token)
                },
            )
        }
}

/** While something is dragged over the hours, every quarter and whole hour it passes can be felt. */
@Composable
fun DragFeel(drag: DragController, zone: ZoneId) {
    val buzz = rememberBuzz()
    LaunchedEffect(drag, zone) {
        var before: Long? = null
        snapshotFlow { (drag.hit as? DropHit.Time)?.start }.collect { now ->
            when (QuarterTick.of(before, now, zone)) {
                QuarterTick.Tick.HOUR -> buzz(Buzz.HOUR)
                QuarterTick.Tick.QUARTER -> buzz(Buzz.QUARTER)
                null -> {}
            }
            before = now
        }
    }
}
