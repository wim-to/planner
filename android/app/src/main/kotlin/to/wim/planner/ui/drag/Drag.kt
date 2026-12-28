package to.wim.planner.ui.drag

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
     * A day of the list or the month, which have no hours (Wim, 2026-12-14): a task, routine or event
     * planned at a time keeps that time on [day]. A task not planned yet gets the first free time there.
     */
    data class Day(val day: LocalDate) : DropHit

    /** Back to Taken (unplan). */
    data object Taken : DropHit

    /** Back to the Routines tab of the sheet or side panel (a planned routine leaves the calendar). */
    data object Routines : DropHit

    /** The cancel zone (over the top bar, or on the list the item was lifted from): the drag ends without a change. */
    data object Cancel : DropHit
}

/** What a dragged item is held on: after [ms] there, [open] brings another day or stage. */
class DragHold(val key: String, val ms: Long, val open: () -> Unit)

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

    /** The day the held item starts on when let go over [day]: an all-day event as far before it as where it was picked up. */
    fun dropDay(day: LocalDate): LocalDate = if ((item as? DragItem.EventItem)?.event?.allDay == true) EventMove.startDay(day, grabMinutes) else day

    /** Drop targets: each turns a window position into a hit, or null when it is not over it. */
    private val targets = LinkedHashMap<String, (Offset) -> DropHit?>()
    var onDrop: (DragItem, DropHit?) -> Unit = { _, _ -> }

    val dragging: Boolean get() = item != null

    /** The day the item was lifted from, when it comes from the list of days. */
    var day: LocalDate? = null
        private set

    /** Called instead of [onDrop] when the item is let go without having moved (a block's menu). */
    private var onStill: (() -> Unit)? = null
    private val travel = HoldTracker()

    /** What opens when the item is held on it: each turns a window position into a [DragHold], or null. */
    private val holds = LinkedHashMap<String, (Offset) -> DragHold?>()
    private val dwell = DragDwell()
    private var openedNow = false

    /** What it is held on now, and how far the hold is (0 to 1). */
    var heldOn by mutableStateOf<String?>(null)
        private set
    var heldFor by mutableFloatStateOf(0f)
        private set

    fun registerHold(key: String, at: (Offset) -> DragHold?) {
        holds[key] = at
    }

    /** Removes [key] only while it still holds [at]: the stage that comes in uses the same key as the one that leaves. */
    fun unregisterHold(key: String, at: (Offset) -> DragHold?) {
        if (holds[key] === at) holds.remove(key)
    }

    /** Another stage or day came in under the finger: what lies there now doesn't open by itself ([DragDwell]). */
    fun opened() {
        openedNow = true
    }

    /** Every frame of a drag ([now] in ms): opens what the item was held on long enough, and says so. */
    fun hold(now: Long): Boolean {
        if (openedNow) dwell.opened(now)
        openedNow = false
        val on = if (item == null || covered(position)) null else holds.values.firstNotNullOfOrNull { it(position) }
        val opens = dwell.over(on?.key, on?.ms ?: 0, now)
        heldOn = if (opens) null else on?.key
        heldFor = if (opens || on == null) 0f else dwell.progress(on.key, now)
        if (opens) on?.open?.invoke()
        return opens
    }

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
     * The finger that lifted the item. Only it may move, drop or cancel the drag: an event's task
     * rows are drag sources inside the event's own, and both see the same long press; the first lifts.
     */
    private var owner: Any? = null

    /** Lifts [i] for [source]; false when another drag already runs. [still]: see [onStill]; [day]: the day of the list it is lifted from. */
    fun start(i: DragItem, at: Offset, source: Any = Unit, grab: Double = 0.0, day: LocalDate? = null, still: (() -> Unit)? = null): Boolean {
        if (item != null) return false
        owner = source
        grabMinutes = grab
        this.day = day
        onStill = still
        travel.start(at.x, at.y)
        dwell.reset()
        openedNow = false
        item = i
        position = at
        hit = resolve(at)
        return true
    }

    fun moveTo(at: Offset, source: Any = Unit) {
        if (item == null || owner != source) return
        position = at
        travel.move(at.x, at.y)
        hit = resolve(at)
    }

    /** The finger is up: it drops the item, or when it moved no further than [slop] it was only held ([onStill]). */
    fun release(source: Any, slop: Float) {
        val still = onStill
        if (still == null || !owns(source) || !travel.isHold(slop)) return end(source)
        cancel(source)
        still()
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

    /** Ends the drag without a change, whoever holds it: the screen it runs on is gone. */
    fun stop() = clear()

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
        day = null
        onStill = null
        heldOn = null
        heldFor = 0f
    }

    // The cancel zone wins, then Taken: on a phone it lies over the calendar.
    private fun resolve(p: Offset): DropHit? = targets["cancel"]?.invoke(p) ?: targets["taken"]?.invoke(p) ?: targets["routines"]?.invoke(p) ?: targets.values.firstNotNullOfOrNull { it(p) }
}

/**
 * Follows the finger of a drag. It stands around everything an item can be lifted from and dropped on, so the
 * drag goes on when what the item was lifted from leaves the screen (the list gives way to the hours).
 */
fun Modifier.dragHost(controller: DragController): Modifier = composed {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    this
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(controller) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        // Before anything under it: a list must not scroll and a button not be tapped by the finger that drags.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (!controller.dragging) continue
                        val finger = event.changes.firstOrNull { controller.owns(it.id) } ?: continue
                        // Taken away by the system, not lifted.
                        val lost = finger.isConsumed
                        event.changes.forEach { it.consume() }
                        if (lost) controller.cancel(finger.id)
                        else {
                            coords[0]?.takeIf { it.isAttached }?.let { controller.moveTo(it.localToWindow(finger.position), finger.id) }
                            if (!finger.pressed) controller.release(finger.id, viewConfiguration.touchSlop)
                        }
                    }
                }
            } finally {
                controller.stop()
            }
        }
}

/**
 * Makes this element a drag source: a long press lifts [item], and [dragHost] takes it from there. [grab] turns
 * the finger's place in the element into minutes below the item's start (a block in the hour grid), so a moved
 * block keeps the spot where the finger holds it. [onHold]: a long press let go without moving calls it (the
 * block's menu) instead of dropping the item where it was. [day]: the day of the list it stands on.
 */
fun Modifier.dragSource(
    controller: DragController,
    grab: ((Offset) -> Double)? = null,
    onHold: (() -> Unit)? = null,
    day: LocalDate? = null,
    item: () -> DragItem?,
): Modifier = composed {
    val buzz = rememberBuzz()
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // The gesture below lives as long as the element: it must lift today's item, not the one it was made with.
    val hold = rememberUpdatedState(onHold)
    val currentItem = rememberUpdatedState(item)
    val currentGrab = rememberUpdatedState(grab)
    val currentDay = rememberUpdatedState(day)
    this
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(controller) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                val at = coords[0]?.takeIf { it.isAttached }?.localToWindow(press.position) ?: return@awaitEachGesture
                val i = currentItem.value() ?: return@awaitEachGesture
                if (controller.start(i, at, press.id, currentGrab.value?.invoke(press.position) ?: 0.0, currentDay.value, hold.value)) buzz(Buzz.LIFT)
            }
        }
}

/** While something is dragged: opens what it is held on, and lets the quarters and hours it passes be felt. */
@Composable
fun DragFeel(drag: DragController, zone: ZoneId) {
    val buzz = rememberBuzz()
    LaunchedEffect(drag.dragging, zone) {
        var start: Long? = null
        while (drag.dragging) {
            val now = withFrameMillis { it }
            if (drag.hold(now)) buzz(Buzz.THRESHOLD)
            val next = (drag.hit as? DropHit.Time)?.start
            when (QuarterTick.of(start, next, zone)) {
                QuarterTick.Tick.HOUR -> buzz(Buzz.HOUR)
                QuarterTick.Tick.QUARTER -> buzz(Buzz.QUARTER)
                null -> {}
            }
            start = next
        }
    }
}

/**
 * Something dragged and held near the top or bottom edge of [area] scrolls it on ([by] in px; false when it
 * is at its end), so a day or hour off screen can be reached. On a phone the folded list over the calendar's
 * bottom is where the edge lies. [left]: what stands still at the left side (the hours' names).
 */
@Composable
fun DragEdgeScroll(drag: DragController, area: () -> LayoutCoordinates?, edge: Dp, step: Dp, left: Dp = 0.dp, by: suspend (Float) -> Boolean) {
    val density = LocalDensity.current
    val scroll by rememberUpdatedState(by)
    LaunchedEffect(drag.dragging, density) {
        val edgePx = with(density) { edge.toPx() }
        val stepPx = with(density) { step.toPx() }
        val leftPx = with(density) { left.toPx() }
        val probe = with(density) { 4.dp.toPx() }
        var moved = false
        // When the finger came into an edge: passing through it doesn't scroll, only staying there a moment does.
        var since = -1L
        while (drag.dragging) {
            val now = withFrameNanos { it }
            // It moved under a finger held still: what lies under it now.
            if (moved) drag.refresh()
            moved = false
            val on = run {
                val b = area()?.takeIf { it.isAttached }?.boundsInWindow() ?: return@run 0f
                val p = drag.position
                if (p.x < b.left + leftPx || p.x > b.right) return@run 0f
                val bottom = EdgeScroll.coveredBottom(p.y, b.bottom, probe, edgePx) { y -> drag.covered(Offset(p.x, y)) } ?: return@run 0f
                EdgeScroll.step(p.y, b.top, bottom, edgePx, stepPx)
            }
            if (on == 0f) since = -1L else if (since < 0L) since = now
            if (on != 0f && EdgeScroll.dwelt(since, now)) moved = scroll(on)
        }
    }
}
