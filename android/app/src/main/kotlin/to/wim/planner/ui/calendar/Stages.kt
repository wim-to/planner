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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.VerticalDragHandle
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
import kotlinx.coroutines.launch
import to.wim.planner.R
import to.wim.planner.ui.theme.rememberReducedMotion
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarStage
import kotlin.math.roundToInt

/** The strip at the edge of the calendar that holds the handle. */
internal val GRIP = 24.dp

/** How far the handle's touch area goes on over the strip's side. */
private val GRIP_REACH = 12.dp

/** The middle of the strip, where a tap goes one stage on. */
private val GRIP_TAP = 96.dp

/** A week of the small month: under each other on a phone, and beside the week. */
private val SMALL_ROW = 46.dp
private val SIDE_ROW = 38.dp
private const val SIDE_ROWS = 6

/** The corners of the calendar's white sheet. */
private val SHEET_CORNER = 24.dp

/** The name of a stage: the handle's state and the "Default view" setting. */
fun stageName(stage: CalView): Int = when (stage) {
    CalView.MONTH -> R.string.view_month
    CalView.SCHEDULE -> R.string.view_schedule
    else -> R.string.view_week
}

/**
 * Where the edge between the month and what is under (or beside) it stands: on its stop in the stage,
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

    /** On its way from the full month to another stage. */
    val leavesMonth: Boolean get() = rest == CalView.MONTH && stage != CalView.MONTH

    fun at(): Float = if (pulled) pullAt else if (returning || rest != stage) move.value else stops.getValue(stage)

    /** The stage whose content shows: while pulled any of them, on the way only the two it goes between. */
    fun shown(): CalView = when {
        pulled -> CalendarStage.nearest(stops, pullAt)
        rest != stage -> CalendarStage.nearest(stops.filterKeys { it == rest || it == stage }, move.value)
        else -> stage
    }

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
 * The one calendar view (Wim, 2026-12-28): the full month, the small month over the list of days, and
 * the week with its hours, moved between with the handle on the calendar's bottom edge. On a [wide]
 * screen the small month and the list stand beside the week, with the handle between them.
 */
@Composable
fun Stages(
    stage: CalView,
    wide: Boolean,
    onStage: (CalView) -> Unit,
    /** The full month; false while it is on its way out, when it must stay where it is. */
    month: @Composable (active: Boolean) -> Unit,
    /** The small month: how many weeks, and how high each is. */
    small: @Composable (rows: Int, row: Dp) -> Unit,
    list: @Composable () -> Unit,
    /** The week, with this room (px, read while laying out) under its dates for the handle. */
    week: @Composable (gripRoom: () -> Int) -> Unit,
    modifier: Modifier = Modifier,
    /** What floats over the bottom edge (the timer bar): the full month ends above it, handle and all. */
    floating: Dp = 0.dp,
) {
    if (wide) BesideStages(stage, onStage, month, small, list, week, modifier)
    else StackedStages(stage, onStage, month, small, list, week, floating, modifier)
}

@Composable
private fun StackedStages(
    stage: CalView,
    onStage: (CalView) -> Unit,
    month: @Composable (Boolean) -> Unit,
    small: @Composable (Int, Dp) -> Unit,
    list: @Composable () -> Unit,
    week: @Composable (() -> Int) -> Unit,
    floating: Dp,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current
        val names = NAMES_HEIGHT
        val head = WEEK_HEAD
        val rowH = textHeight(SMALL_ROW)
        // The small month takes at most 60% of the height, so the list keeps the rest.
        val rows = ((maxHeight * 0.6f - names) / rowH).toInt().coerceIn(1, MonthGrid.WEEKS)
        val monthH = maxHeight - GRIP - 8.dp - floating
        val smallH = names + rowH * rows + 4.dp
        val stops = remember(density, monthH, smallH, head) {
            with(density) { mapOf(CalView.MONTH to maxOf(monthH, smallH + 1.dp).toPx(), CalView.SCHEDULE to smallH.toPx(), CalView.WEEK to head.toPx()) }
        }
        val edge = rememberStageEdge(stage, stops)
        val shown by remember(edge) { derivedStateOf { edge.shown() } }
        val moving by remember(edge) { derivedStateOf { edge.busy } }
        val gripPx = with(density) { GRIP.roundToPx() }
        val ground = MaterialTheme.colorScheme.surfaceContainerLowest
        if (shown == CalView.WEEK) {
            val weekStop = stops.getValue(CalView.WEEK)
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = SHEET_CORNER, topEnd = SHEET_CORNER)).background(ground)) {
                week { gripPx + (edge.at() - weekStop).roundToInt().coerceAtLeast(0) }
            }
        } else {
            // The list lies flat under the month's sheet; it is also there once the full month is pulled up.
            if (shown == CalView.SCHEDULE || moving) {
                Box(Modifier.fillMaxWidth().requiredHeight((maxHeight - smallH - GRIP).coerceAtLeast(0.dp)).align(Alignment.TopStart).offset { IntOffset(0, edge.at().roundToInt() + gripPx) }) { list() }
            }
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
                Box(Modifier.fillMaxWidth().fixedHeight(if (shown == CalView.MONTH) monthH else smallH).clipToBounds()) {
                    if (shown == CalView.MONTH) month(!edge.leavesMonth) else small(rows, rowH)
                }
                // The strip under the weeks stays free for the handle.
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(GRIP).background(ground))
            }
        }
        Grip(stage, false, edge, onStage)
    }
}

@Composable
private fun BesideStages(
    stage: CalView,
    onStage: (CalView) -> Unit,
    month: @Composable (Boolean) -> Unit,
    small: @Composable (Int, Dp) -> Unit,
    list: @Composable () -> Unit,
    week: @Composable (() -> Int) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current
        val side = CalendarStage.SIDE.dp
        val monthW = maxWidth - GRIP
        val stops = remember(density, monthW) {
            with(density) { mapOf(CalView.MONTH to monthW.toPx(), CalView.WEEK to side.toPx()) }
        }
        val edge = rememberStageEdge(stage, stops)
        val shown by remember(edge) { derivedStateOf { edge.shown() } }
        val gripPx = with(density) { GRIP.roundToPx() }
        val sheet = Modifier.clip(RoundedCornerShape(SHEET_CORNER)).background(MaterialTheme.colorScheme.surfaceContainerLowest)
        if (shown == CalView.MONTH) {
            Box(Modifier.width(monthW).fillMaxHeight().padding(bottom = 8.dp).then(sheet)) { month(!edge.leavesMonth) }
        } else {
            val rowH = textHeight(SIDE_ROW)
            Column(Modifier.width(side).fillMaxHeight()) {
                Box(Modifier.fillMaxWidth().then(sheet).height(NAMES_HEIGHT + rowH * SIDE_ROWS + 8.dp)) { small(SIDE_ROWS, rowH) }
                Box(Modifier.fillMaxWidth().weight(1f)) { list() }
            }
            Box(
                Modifier.width((maxWidth - side - GRIP).coerceAtLeast(0.dp)).fillMaxHeight()
                    .offset { IntOffset(edge.at().roundToInt() + gripPx, 0) }
                    .clip(RoundedCornerShape(topStart = SHEET_CORNER)).background(MaterialTheme.colorScheme.surfaceContainerLowest),
            ) { week { 0 } }
        }
        Grip(stage, true, edge, onStage)
    }
}

/** Exactly [height] high, also where less room is left: what is under the edge is cut off, not squeezed. */
private fun Modifier.fixedHeight(height: Dp): Modifier = layout { measurable, constraints ->
    val h = height.roundToPx().coerceAtLeast(0)
    val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
    layout(p.width, minOf(h, constraints.maxHeight)) { p.place(0, 0) }
}

/**
 * The handle on the calendar's edge: Material's bottom sheet handle, or on a wide screen its vertical
 * drag handle. Pulled it takes the edge along; a tap goes one stage on, and from the week back to the month.
 */
@Composable
private fun Grip(stage: CalView, vertical: Boolean, edge: StageEdge, onStage: (CalView) -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val choose by rememberUpdatedState(onStage)
    val current by rememberUpdatedState(stage)
    val interaction = remember { MutableInteractionSource() }
    val drag = rememberDraggableState { edge.pull(it) }
    // The full month ends right above the handle of Taken: its own reaches up over the last week instead. In
    // the week it lies between the dates and the all-day row, which both take taps: there it keeps to its strip.
    val reach = if (!vertical && stage == CalView.WEEK) 0.dp else GRIP_REACH
    val reachPx = with(density) { reach.roundToPx() }
    val before = if (!vertical && stage == CalView.MONTH) reachPx else if (vertical) reachPx / 2 else 0
    val next = CalendarStage.next(stage, vertical)
    val label = stringResource(R.string.view_label)
    val state = stringResource(stageName(stage))
    val nextLabel = stringResource(stageName(next))
    val at = { (edge.at().roundToInt() - before).let { if (vertical) IntOffset(it, 0) else IntOffset(0, it) } }
    Box(
        Modifier.offset { at() }
            .then(if (vertical) Modifier.fillMaxHeight().width(GRIP + reach) else Modifier.fillMaxWidth().height(GRIP + reach))
            .draggable(
                drag, if (vertical) Orientation.Horizontal else Orientation.Vertical,
                interactionSource = interaction,
                onDragStarted = { edge.grab() },
                onDragStopped = {
                    val to = edge.target(with(density) { CalendarStage.PULL.dp.toPx() })
                    if (to == current) scope.launch { edge.goBack(reduced) } else choose(to)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.then(if (vertical) Modifier.height(GRIP_TAP).fillMaxWidth() else Modifier.width(GRIP_TAP).fillMaxHeight())
                .clickable(interaction, indication = null, role = Role.Button, onClickLabel = nextLabel) { choose(CalendarStage.next(current, vertical)) }
                .semantics { contentDescription = label; stateDescription = state },
        ) {
            // On the middle of the strip, wherever the touch area lies.
            val shift = with(density) { before.toDp() }
            if (vertical) Box(Modifier.padding(start = shift).width(GRIP).fillMaxHeight(), contentAlignment = Alignment.Center) { VerticalDragHandle(interactionSource = interaction) }
            else Box(Modifier.padding(top = shift).height(GRIP).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(2.dp)))
            }
        }
    }
}
