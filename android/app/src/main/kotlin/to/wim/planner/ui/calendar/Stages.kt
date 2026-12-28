package to.wim.planner.ui.calendar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.launch
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragDwell
import to.wim.planner.ui.drag.DragHold
import to.wim.planner.ui.rememberBuzz
import to.wim.planner.R
import to.wim.planner.ui.theme.rememberReducedMotion
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarStage
import kotlin.math.roundToInt

/** The strip at the edge of the calendar that holds the handle. */
internal val GRIP = 24.dp

/** How far the handle's touch area goes on over the strip's side. */
private val GRIP_REACH = 12.dp

/** The middle of the strip, where a tap goes to the other stage. */
private val GRIP_TAP = 96.dp

/** A week of the small month. */
private val SMALL_ROW = 50.dp

/** How long a week takes to grow out of its row in the full month, and back. */
private const val GROW_MS = 320

/** The corners of the calendar's white sheet. */
private val SHEET_CORNER = 24.dp

/** The name of a stage: the handle's state and the "Default view" setting. */
fun stageName(stage: CalView): Int = if (stage == CalView.MONTH) R.string.view_month else R.string.view_week

/**
 * Where the edge under the month of a phone stands: on its stop in the stage,
 * under the finger while the handle is pulled, or on its way between two stages. Read in the layout
 * phase ([at]), so nothing is composed again for a step of it.
 */
@Stable
private class StageEdge(stage: CalView, stops: Map<CalView, Float>) {
    var stage by mutableStateOf(stage)
    var stops by mutableStateOf(stops)
    private val move = Animatable(stops.getValue(stage))

    /** The stage it last stood still in, and whether it is on its way back to it. */
    private var rest by mutableStateOf(stage)
    private var returning by mutableStateOf(false)

    var pulled by mutableStateOf(false)
        private set
    private var pullAt by mutableFloatStateOf(0f)

    val busy: Boolean get() = pulled || returning || rest != stage

    fun at(): Float = if (pulled) pullAt else if (returning || rest != stage) move.value else stops.getValue(stage)

    /** The stage whose content shows: while pulled or on its way the nearest one. */
    fun shown(): CalView = if (pulled || rest != stage) CalendarStage.nearest(stops, at()) else stage

    fun grab() {
        pullAt = at()
        pulled = true
    }

    fun pull(by: Float) {
        pullAt = (pullAt + by).coerceIn(stops.values.min(), stops.values.max())
    }

    fun target(pull: Float): CalView = CalendarStage.release(stops, stage, pullAt, pull)

    /** Let go near its own stage: back to its stop. */
    suspend fun goBack(reduced: Boolean) {
        move.snapTo(pullAt)
        returning = true
        pulled = false
        try {
            if (!reduced) move.animateTo(stops.getValue(stage), SPRING)
        } finally {
            returning = false
            // Grabbed again while it still glided to this stage: it has arrived now.
            rest = stage
        }
    }

    /** The view model is in [stage] now: the edge glides there from where it is. */
    suspend fun follow(reduced: Boolean) {
        if (rest == stage && !pulled) return
        move.snapTo(at())
        pulled = false
        if (!reduced) move.animateTo(stops.getValue(stage), SPRING)
        rest = stage
    }

    private companion object {
        val SPRING = spring<Float>(stiffness = Spring.StiffnessMediumLow)
    }
}

@Composable
private fun rememberStageEdge(stage: CalView, stops: Map<CalView, Float>): StageEdge {
    val edge = remember(stops.keys) { StageEdge(stage, stops) }
    val reduced = rememberReducedMotion()
    edge.stops = stops
    edge.stage = stage
    LaunchedEffect(edge, stage) { edge.follow(reduced) }
    return edge
}

/**
 * The calendar's two stages (Wim, 2026-12-28). On a phone the small month over the list of days, folded with the
 * handle under it to the row of dates over the hours of one day. On a [wide] screen the full month and the week,
 * both over the whole calendar; the arrow before a week goes between them, and the week grows out of its row.
 */
@Composable
fun Stages(
    stage: CalView,
    wide: Boolean,
    onStage: (CalView) -> Unit,
    drag: DragController,
    /** The full month; not active while the week lies over it, when it must stay where it is. */
    month: @Composable (active: Boolean) -> Unit,
    /** Where the row of the chosen week is in the full month: its top and its height (px). */
    weekRow: () -> Pair<Float, Float>,
    /** The small month: how many weeks, and how high each is. */
    small: @Composable (rows: Int, row: Dp) -> Unit,
    list: @Composable () -> Unit,
    /** The hours, with this room (px, read while laying out) under the dates for the handle. */
    week: @Composable (gripRoom: () -> Int) -> Unit,
    modifier: Modifier = Modifier,
    /** What floats over the bottom edge (the timer bar): the full month ends above it. */
    floating: Dp = 0.dp,
) {
    if (wide) GrowingStages(stage, month, weekRow, week, floating, modifier)
    else StackedStages(stage, onStage, drag, small, list, week, modifier)
}

@Composable
private fun StackedStages(
    stage: CalView,
    onStage: (CalView) -> Unit,
    drag: DragController,
    small: @Composable (Int, Dp) -> Unit,
    list: @Composable () -> Unit,
    week: @Composable (() -> Int) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current
        val names = NAMES_HEIGHT
        val head = WEEK_HEAD
        val rowH = textHeight(SMALL_ROW)
        // The small month takes at most 60% of the height, so the list keeps the rest.
        val rows = ((maxHeight * 0.6f - names) / rowH).toInt().coerceIn(1, MonthGrid.WEEKS)
        val smallH = names + rowH * rows + 4.dp
        val stops = remember(density, smallH, head) {
            with(density) { mapOf(CalView.MONTH to maxOf(smallH, head + 1.dp).toPx(), CalView.WEEK to head.toPx()) }
        }
        val edge = rememberStageEdge(stage, stops)
        val shown by remember(edge) { derivedStateOf { edge.shown() } }
        val gripPx = with(density) { GRIP.roundToPx() }
        val ground = MaterialTheme.colorScheme.surfaceContainerLowest
        if (shown == CalView.WEEK) {
            val weekStop = stops.getValue(CalView.WEEK)
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = SHEET_CORNER, topEnd = SHEET_CORNER)).background(ground)) {
                week { gripPx + (edge.at() - weekStop).roundToInt().coerceAtLeast(0) }
            }
        } else {
            // The list lies flat under the month's sheet.
            Box(Modifier.fillMaxWidth().requiredHeight((maxHeight - smallH - GRIP).coerceAtLeast(0.dp)).align(Alignment.TopStart).offset { IntOffset(0, edge.at().roundToInt() + gripPx) }) { list() }
            Box(
                Modifier.fillMaxWidth()
                    // As high as the edge says; its content keeps its own height and is cut off there.
                    .layout { measurable, constraints ->
                        val h = edge.at().roundToInt() + gripPx
                        val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                        layout(p.width, h) { p.place(0, 0) }
                    }
                    .clip(RoundedCornerShape(SHEET_CORNER)).background(ground),
            ) {
                Box(Modifier.fillMaxWidth().fixedHeight(smallH).clipToBounds()) { small(rows, rowH) }
                // The strip under the weeks stays free for the handle.
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(GRIP).background(ground))
            }
        }
        Grip(stage, shown, drag, edge, onStage)
    }
}

/**
 * The full month with the week over it. The week grows from its row to the whole calendar and back, and pushes the
 * weeks above and under it out of the way; with reduced motion it is there at once. The month stays built under it,
 * so it is where it was left.
 */
@Composable
private fun GrowingStages(
    stage: CalView,
    month: @Composable (Boolean) -> Unit,
    weekRow: () -> Pair<Float, Float>,
    week: @Composable (() -> Int) -> Unit,
    floating: Dp,
    modifier: Modifier,
) {
    val reduced = rememberReducedMotion()
    val open = remember { Animatable(if (stage == CalView.WEEK) 1f else 0f) }
    // Where the week grows from: read once as it opens or closes, the month under it doesn't move meanwhile.
    val row = remember { FloatArray(2) }
    LaunchedEffect(stage) {
        val to = if (stage == CalView.WEEK) 1f else 0f
        if (open.value == to) return@LaunchedEffect
        // The month first goes to the week it closes on, when that wasn't in sight.
        if (to == 0f) withFrameNanos { }
        weekRow().let { (top, height) -> row[0] = top; row[1] = height }
        if (reduced) open.snapTo(to) else open.animateTo(to, tween(GROW_MS))
    }
    val weekThere by remember { derivedStateOf { open.value > 0f } }
    val monthThere by remember { derivedStateOf { open.value < 1f } }
    val ground = MaterialTheme.colorScheme.surfaceContainerLowest
    Box(modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(SHEET_CORNER)).background(ground)) {
        // Laid out also when it is covered, but not drawn and not there for a screen reader or a finger.
        Box(
            Modifier.fillMaxSize().padding(bottom = floating).then(if (monthThere) Modifier else Modifier.clearAndSetSemantics { }).graphicsLayer {
                val o = open.value
                alpha = if (o >= 1f) 0f else 1f - 0.6f * o
                // The weeks above go up with the top of the one that opens.
                translationY = -row[0].coerceAtLeast(0f) * o
            },
        ) { month(stage == CalView.MONTH) }
        if (stage == CalView.WEEK || weekThere) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val o = open.value
                    translationY = row[0].coerceIn(0f, size.height) * (1f - o)
                    alpha = (o * 3f).coerceAtMost(1f)
                    clip = o < 1f
                    shape = GenericShape { size, _ -> addRect(Rect(0f, 0f, size.width, row[1] + (size.height - row[1]) * o)) }
                }.background(ground)
                    // Nothing under it takes a touch it leaves.
                    .pointerInput(Unit) { },
            ) { week { 0 } }
        }
    }
}

/** Exactly [height] high, also where less room is left: what is under the edge is cut off, not squeezed. */
private fun Modifier.fixedHeight(height: Dp): Modifier = layout { measurable, constraints ->
    val h = height.roundToPx().coerceAtLeast(0)
    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
    layout(p.width, minOf(h, constraints.maxHeight)) { p.place(0, 0) }
}

/**
 * The handle under the month or the dates: Material's bottom sheet handle. Pulled it takes the edge along, a tap
 * goes to the other stage. It is felt when it passes halfway. Something dragged and held on it opens the month
 * above the hours; the handle grows for as long as that takes.
 */
@Composable
private fun Grip(stage: CalView, shown: CalView, drag: DragController, edge: StageEdge, onStage: (CalView) -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val buzz = rememberBuzz()
    val choose by rememberUpdatedState(onStage)
    val current by rememberUpdatedState(stage)
    val interaction = remember { MutableInteractionSource() }
    val pull = rememberDraggableState { edge.pull(it) }
    val seen = remember { arrayOf(shown) }
    LaunchedEffect(shown) {
        if (seen[0] != shown && edge.pulled) buzz(Buzz.THRESHOLD)
        seen[0] = shown
    }
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val spare = with(density) { 8.dp.toPx() }
    DisposableEffect(drag, spare) {
        val hold = { p: Offset ->
            val b = at[0]?.takeIf { it.isAttached }?.boundsInWindow()
            if (current == CalView.WEEK && b != null && p.x in b.left..b.right && p.y in b.top - spare..b.bottom + spare) DragHold(GRIP_HOLD, DragDwell.PHONE) { choose(CalView.MONTH) } else null
        }
        drag.registerHold(GRIP_HOLD, hold)
        onDispose { drag.unregisterHold(GRIP_HOLD, hold) }
    }
    // Between the dates and the all-day row, which both take taps, it keeps to its strip.
    val reach = if (stage == CalView.WEEK) 0.dp else GRIP_REACH
    val label = stringResource(R.string.view_label)
    val state = stringResource(stageName(stage))
    val nextLabel = stringResource(stageName(CalendarStage.other(stage)))
    Box(
        Modifier.offset { IntOffset(0, edge.at().roundToInt()) }.fillMaxWidth().height(GRIP + reach)
            .onGloballyPositioned { at[0] = it }
            .draggable(
                pull, Orientation.Vertical,
                interactionSource = interaction,
                onDragStarted = { edge.grab() },
                onDragStopped = {
                    val to = edge.target(with(density) { CalendarStage.PULL.dp.toPx() })
                    if (to == current) scope.launch { edge.goBack(reduced) } else choose(to)
                },
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier.width(GRIP_TAP).fillMaxHeight()
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = nextLabel) { choose(CalendarStage.other(current)) }
                .semantics { contentDescription = label; stateDescription = state },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.height(GRIP), contentAlignment = Alignment.Center) {
                val held = if (drag.heldOn == GRIP_HOLD) drag.heldFor else 0f
                val colors = MaterialTheme.colorScheme
                Box(Modifier.size(32.dp + 40.dp * held, 4.dp).background(if (held > 0f) colors.primary else colors.onSurfaceVariant, RoundedCornerShape(2.dp)))
            }
        }
    }
}

private const val GRIP_HOLD = "grip"
