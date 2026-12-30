package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.rememberBuzz
import kotlinx.coroutines.launch
import to.wim.planner.ui.theme.rememberReducedMotion
import to.wim.planner.data.model.BlockMenu
import to.wim.planner.viewmodel.CalendarRange
import to.wim.planner.viewmodel.PanelFilter
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.window.PopupProperties
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.EventKinds
import to.wim.planner.data.model.EventStyle
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.EventMove
import to.wim.planner.data.model.WholeDay
import to.wim.planner.data.model.Overlap
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.SlotSnap
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.StatusEvents
import to.wim.planner.data.model.Task
import to.wim.planner.data.repo.PlannerData
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DropLift
import to.wim.planner.ui.drag.DropTargets
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import to.wim.planner.ui.drag.EdgeScroll
import to.wim.planner.ui.theme.RefreshBox

/** Everything the calendar draws. */
data class CalendarModel(
    val state: PlannerState,
    val settings: PlannerSettings,
    val now: Long,
    val zone: ZoneId,
    /** Calendars the calendar's own filter leaves out on this device (#171). */
    val calHidden: Set<String> = emptySet(),
    /** The routines and their log, for the moments planned in the calendar ([routineMoments]). */
    val routines: List<Routine> = emptyList(),
    val routineLogs: List<RoutineLog> = emptyList(),
    /** The routines whose "Altijd inplannen" moments are repeating events in Google ([RoutineEvents.seriesRoutines]). */
    val routineSeries: Set<String> = emptySet(),
) {
    /**
     * What the drawing depends on: everything but a load's status (loading, errors) and the times it
     * stamps. Work kept per model (each day's blocks) is kept per [content], so a load that found
     * nothing new, or only flips the loading flag, makes nothing be worked out again.
     */
    val content: List<Any?> by lazy {
        val d = state.data
        listOf(d.calendars, d.events, d.tasks, d.entries, d.ahead, d.rangeFrom, d.rangeTo, d.activeTimerId, state.membership, state.toggl, settings, now, zone, calHidden, routines, routineLogs, routineSeries)
    }

    /** What the calendar draws; a planned routine's event is drawn as the routine ([routineMoments]), not as an event. */
    val data: PlannerData by lazy {
        if (routines.isEmpty()) state.data else state.data.copy(events = state.data.events.filter { it.routineId == null }, ahead = state.data.ahead.filter { it.routineId == null })
    }

    /** The routine moments shown on [day] ([Routines.calendarMoments]); Windows: dayBlocks routineMoments. */
    fun routineMoments(day: LocalDate): List<CalMoment> =
        if (routines.isEmpty()) emptyList()
        else Routines.calendarMoments(routines, routineLogs, day, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), routineSeries)

    /**
     * How long a dragged routine lands, in ms: a planned moment keeps the length of its event, one from
     * the list gets its planning length ([RoutineEvents.place]); Windows: Calendar.jsx landing.
     */
    fun routineDragLength(item: DragItem.RoutineItem): Long =
        (item.moment?.log?.event?.minutes ?: to.wim.planner.data.model.RoutineEvents.place(item.routine, settings.routines?.cats.orEmpty(), settings.projects).minutes).toLong() * Dates.MINUTE

    /** Where timed moment [m] starts, in ms. */
    fun momentStart(m: CalMoment): Long? = m.time?.let { Dates.at(LocalDate.parse(m.day), Routines.minutes(it), zone) }

    /** [settings] as the calendar views see them, with the filter's calendars off. */
    val viewSettings: PlannerSettings by lazy { PanelFilter.calendarView(settings, calHidden) }

    fun visible(e: CalEvent) = PanelFilter.calendarShown(calHidden, e) && !e.declined

    /** A time slot ([Slots.isSlot]). */
    fun isSlot(e: CalEvent) = Slots.isSlot(e, settings)

    /** The open tasks drawn in [e] (its members). */
    fun shownTasks(e: CalEvent): List<Task> = state.membership.members[e.key].orEmpty()

    /** Whether [e] has times but stands above the hours in Dag, 3 dagen and Week, as it takes a day or longer ([WholeDay.long]). */
    fun raised(e: CalEvent): Boolean = !isSlot(e) && WholeDay.long(e)

    /**
     * Whether tasks can be dragged into or out of [e]: a slot's list is in its description, so its
     * calendar must be writable; any other timed event links its tasks in the planning document (as
     * a meeting), so always.
     */
    fun takesTasks(e: CalEvent) = !e.allDay && !StatusEvents.takesNoTasks(e) && (!isSlot(e) || data.calendars.firstOrNull { it.id == e.calendarId }?.writable == true)

    fun eventColor(e: CalEvent): Color {
        if (EventKinds.of(e, settings) == EventKinds.Kind.SLOT) settings.project(EventKinds.projectId(e, settings))?.let { return hexColor(it.color) }
        // Its own colour, else its project's, else its calendar's ([EventStyle]).
        val calendar = settings.cal[e.calendarId]?.color ?: data.calendars.firstOrNull { it.id == e.calendarId }?.color
        return hexColor(EventStyle.color(e, settings.project(e.projectId)?.color, calendar))
    }

    /** Each calendar's place in the order of the lists, for what stands above the hours ([WholeDay.place]). */
    val calendarRank: Map<String, Int> by lazy { WholeDay.rank(data.calendars, settings) }

    fun taskColor(t: Task): Color = hexColor(to.wim.planner.data.model.SourceColors.taskColor(settings.project(t.projectId), t.sourceKey))

    fun taskVisible(t: Task) = !t.done

    /** Whether the calendar draws open task [t]: its project and task database not left out by the filter. */
    fun taskDrawn(t: Task) = taskVisible(t)

    /** Whether [day]'s events are loaded; planned tasks wait for them (no loose block flashing up first). */
    fun eventsLoaded(day: LocalDate) = Agenda.eventsLoaded(data.rangeFrom, data.rangeTo, Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1), zone))
}

/**
 * The fill of a block in [color]: the colour mixed into the surface (26% in light, 42% in dark), so
 * onSurface text reads on it whatever the calendar or project colour is. [amount] scales the mix
 * (time slots use a lighter tint).
 */
@Composable
fun blockFill(color: Color, amount: Float = 1f): Color {
    val surface = MaterialTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    return lerp(surface, color, (if (dark) 0.42f else 0.26f) * amount)
}

/** The colour of a routine moment that is done or skipped ([Routines.calendarSettled]): pulled three quarters of the way toward the surface. */
@Composable
fun settledColor(color: Color, settled: Boolean): Color = if (settled) lerp(color, MaterialTheme.colorScheme.surface, 0.75f) else color

/** An icon tint in [color] pulled toward onSurface so it stays visible on the tonal fill. */
@Composable
fun blockAccent(color: Color): Color = lerp(color, MaterialTheme.colorScheme.onSurface, 0.3f)

/** A dashed rounded outline: a place that takes what is being dragged. */
fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp): Modifier = drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

internal val BLOCK_RADIUS = 8.dp

private val HOUR = 52.dp
private val GUTTER = 44.dp

/** Half the gap between the hour blocks, which the events on them keep too. */
private val CELL_GAP = 1.5.dp

/** Room right of the last column on a phone, so its blocks don't touch the edge of the screen. */
private val EDGE_ROOM = 4.dp

/** The largest text scale the hour labels follow, so they keep fitting [GUTTER]. */
private const val HOUR_MAX_SCALE = 1.3f

/** The space between the finger and the block it drags in from a list ([DropLift]). */
private val LIFT_GAP = 16.dp

/** A sideways flick at least this fast always moves on (as Compose's own pager). */
private val FLING = 400.dp

/** How near the top or bottom of the hours a dragged item scrolls them on, and how fast at most (per frame). */
private val EDGE = 48.dp
private val EDGE_STEP = 6.dp

/** A height made for one line of text, growing with the phone's text size so the line isn't cut in half. */
@Composable
internal fun textHeight(dp: Dp): Dp = dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

/** The least height of a block: one line. */
private val MIN_BLOCK: Dp @Composable get() = textHeight(18.dp)

/** From this height a block has room for a second line of its title. */
private val TWO_LINES: Dp @Composable get() = textHeight(36.dp)

private val SLOT_ROW: Dp @Composable get() = textHeight(22.dp)
/** The title line of an event block (with its top padding): [ChipLayout] counts the lines under it. */
private val SLOT_TITLE: Dp @Composable get() = textHeight(20.dp)
/** How far above the all-day row a drop still lands on it: the date line over it. */
private val ALL_DAY_REACH = 32.dp

/** One line of the all-day row and the 2 dp gap below it: lower in Week, whose columns are narrow. */
@Composable
private fun allDayLine(days: Int): Dp = textHeight(if (days >= WeekDays.COUNT) 22.dp else 24.dp)

/** One block in a day column. */
private data class Block(val key: String, val start: Long, val end: Long, val event: CalEvent? = null, val task: Task? = null, val noEnd: Boolean = false, val moment: CalMoment? = null,
    /** When it really starts and ends: [start] and [end] are only its part on the day. */
    val realStart: Long = start, val realEnd: Long = end)

/** How high a routine moment without a length of its own is drawn (one row, as a task without an end; Windows: ROUTINE_MINUTES). */
private const val ROUTINE_MINUTES = 30L

/**
 * How long a dragged task lands: its own length in the slot it is in (kept on its line), else its
 * planned length when it has a timed one, else an hour.
 */
private fun dragLength(t: Task, model: CalendarModel): Long {
    model.data.events.firstOrNull { model.isSlot(it) && t.id in Slots.parse(it, model.settings).taskIds }?.let { slot ->
        Slots.parse(slot, model.settings).minutes[t.id]?.let { return it * Dates.MINUTE }
    }
    return Planning.planOf(t, model.zone)?.takeIf { !it.allDay }?.let { it.end - it.start } ?: Dates.HOUR
}

/** A day's loose tasks and slots, for snapping a dragged task into a slot of its project. */
private fun snapItems(blocks: List<Block>, model: CalendarModel): List<SlotSnap.Item> = blocks.mapNotNull { b ->
    when {
        b.task != null -> SlotSnap.Item(b.key, b.start, b.end, b.task.projectId, slot = false, taskId = b.task.id)
        b.event != null && !b.event.allDay && model.isSlot(b.event) && model.takesTasks(b.event) ->
            SlotSnap.Item(b.key, b.start, b.end, Slots.parse(b.event, model.settings).projectId, slot = true)
        else -> null
    }
}

/** Day, 3-day and week view: header with dates, all-day row, hour grid. */
@Composable
fun TimeGrid(
    days: List<LocalDate>,
    model: CalendarModel,
    drag: DragController,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onCreate: (Long, Long?) -> Unit,
    onCreateAllDay: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onBlockAction: (CalEvent, BlockMenu.Action) -> Unit,
    onResizeEvent: (CalEvent, Long) -> Unit,
    /** A planned routine moment's bottom edge was dragged: its new length in minutes. */
    onResizeMoment: (CalMoment, Int) -> Unit,
    onStep: (Boolean) -> Unit,
    onShift: (Int) -> Unit,
    byDay: Boolean,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    onZoom: (Float) -> Unit = {},
    /** On a phone: the hours on a white panel under the week row (Wim, 2026-12-28). A wide screen has the dates over the columns only. */
    phone: Boolean = false,
    /** Counts the times someone went back to today: each one scrolls the hours to now. */
    toNow: Int = 0,
    /** Pulled down with the hours at their top. */
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    /** What the toolbar over the grid's bottom takes ([DayEdge.room]). */
    bottomRoom: Dp = 0.dp,
) {
    // Several days side by side: text limited so day numbers and titles still fit (DenseText.kt).
    DenseText(days.size > 1) {
    val zone = model.zone
    val today = Dates.dayOf(model.now, zone)
    // The grid always holds the whole day, as on the PC; "Dag begint om" only sets where it opens.
    val from = 0
    val to = 24
    val density = LocalDensity.current
    // A pinch zooms the hours here at once; the level is saved when the fingers let go, and a
    // Reset zoom (or another level from outside) takes over.
    var liveZoom by remember { mutableFloatStateOf(GridZoom.clamp(zoom)) }
    // Where the fingers have pinched to: the grid laid out at [laidZoom] is stretched to it on the GPU.
    var pinchTarget by remember { mutableFloatStateOf(Float.NaN) }
    LaunchedEffect(zoom) {
        val z = GridZoom.clamp(zoom)
        if (z != liveZoom) {
            liveZoom = z
            pinchTarget = Float.NaN
        }
    }
    // The level this composition lays out, which can be a frame behind [liveZoom].
    val laidZoom = liveZoom
    val hour = HOUR * liveZoom
    val hourPx = with(density) { hour.toPx() }
    val dayPx = hourPx * (to - from)
    val gutterPx = with(density) { GUTTER.toPx() }
    val reachPx = with(density) { ALL_DAY_REACH.toPx() }
    val titlePx = with(density) { SLOT_TITLE.toPx() }
    val rowPx = with(density) { SLOT_ROW.toPx() }
    val slopPx = with(density) { 12.dp.toPx() }
    val minBlockPx = with(density) { MIN_BLOCK.toPx() }
    val liftPx = with(density) { HOUR.toPx() }
    val gapPx = with(density) { LIFT_GAP.toPx() }
    val grid = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val allDayRow = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // True while the dates themselves are the all-day drop target (no all-day row, HeaderLines.AllDay.DROP):
    // then a drop above the dates no longer counts.
    val allDayOnDates = remember { BooleanArray(1) }
    val m = model.state.membership
    // The days before and after are drawn too, just outside the screen, so a sideways swipe shows
    // them while the finger moves (as Google Calendar) and the hour column stays where it is.
    val n = days.size
    // The grid draws from its own first day ([GridSwipe.base]): a swipe moves it at once, the
    // view model follows; another first day from outside (today, the month) takes over.
    // A fresh one for each view: a day or 3-day view's swipes must never leave the week starting on
    // another day than its first (Wim, 2026-12-10).
    val swipe = rememberGridSwipe(days.first(), n, byDay)
    val shown = (-n until 2 * n).map { swipe.base.plusDays(it.toLong()) }
    val viewed = shown.subList(n, 2 * n)
    // A date opens Dag, or in Dag makes a whole-day item; holding one always does (Wim, 2026-12-18).
    val dateTap = HeaderLines.dateTap(n)
    // Worked out once per day and per change of the data, not on every frame of a scroll or drag: after
    // a swipe the days still shown keep their very same lists, so their columns are not drawn again.
    val blockCache = remember(model.content) { HashMap<LocalDate, List<Block>>() }
    val blocksByDay = remember(model.content, shown, days) { (shown + days).distinct().associateWith { day -> blockCache.getOrPut(day) { blocks(day, model) } } }
    // The block a long press let go on: it shows its menu and a handle on its bottom edge to drag
    // its end. A tap elsewhere, Back or a finished resize lets it go.
    var selectedKey by remember { mutableStateOf<String?>(null) }
    // The all-day row shown whole past its lines (audit S-4): this session only.
    var allDayOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(selectedKey != null) { selectedKey = null }
    // A selected block that is gone (deleted, moved off these days) must not leave its handle behind.
    val selectedGone = selectedKey != null && blocksByDay.values.none { list -> list.any { it.key == selectedKey } }
    LaunchedEffect(selectedGone) { if (selectedGone) selectedKey = null }

    // Drop target: the hour grid turns a finger position into a time, a slot or a meeting.
    val hourPxNow by rememberUpdatedState(hourPx)
    DisposableEffect(drag, days, model) {
        drag.register("grid") { p ->
            // As zoomed now: a pinch changes nothing this effect starts again for.
            val hourPx = hourPxNow
            val dayPx = hourPx * (to - from)
            // An all-day event moves between days in the all-day row only (as on Windows and the website).
            // One of a day or longer stands there too: its times stay as they are.
            if ((drag.item as? DragItem.EventItem)?.event?.let { it.allDay || model.raised(it) } == true) return@register null
            if ((drag.item as? DragItem.TaskItem)?.task?.let { Planning.isLong(it, zone) } == true) return@register null
            val c = grid[0]?.takeIf { it.isAttached } ?: return@register null
            // Only the part of the hours that is on screen: scrolled down, the hidden early hours
            // lie under the dates and the all-day row, which take the drop there.
            if (!c.boundsInWindow().contains(p)) return@register null
            val inGrid = c.windowToLocal(p)
            if (inGrid.x < gutterPx || inGrid.x > c.size.width || inGrid.y < -reachPx || inGrid.y > c.size.height) return@register null
            // In the empty room under the day the drop counts at its end.
            val local = inGrid.copy(y = inGrid.y.coerceAtMost(dayPx))
            val dayW = (c.size.width - gutterPx) / days.size
            val col = ((local.x - gutterPx) / dayW).toInt().coerceIn(0, days.size - 1)
            val day = days[col]
            // Unrounded, minus the spot where the block was picked up, then rounded once: the
            // block lands exactly where the preview shows it.
            val dragged = (drag.item as? DragItem.TaskItem)
            val lengthMs = when (val d = drag.item) {
                is DragItem.TaskItem -> dragLength(d.task, model)
                is DragItem.EventItem -> if (d.event.allDay) Dates.HOUR else d.event.end - d.event.start
                is DragItem.RoutineItem -> model.routineDragLength(d)
                is DragItem.ProjectItem -> d.minutes * Dates.MINUTE
                null -> Dates.HOUR
            }
            val length = (lengthMs / Dates.MINUTE).toInt().coerceAtLeast(Planning.SNAP_MINUTES)
            // From a list the block hangs above the finger, so the finger never hides it.
            val lift = if (drag.held) 0f else DropLift.of(local.y, dayPx, maxOf(length / 60f * hourPx, minBlockPx), liftPx, gapPx)
            val minute = from * 60 + (local.y - lift) / hourPx * 60.0
            val overMidnight = when (val d = drag.item) {
                is DragItem.EventItem -> Dates.overMidnight(d.event.start, d.event.end, zone)
                is DragItem.TaskItem -> Planning.planOf(d.task, zone)?.let { !it.allDay && Dates.overMidnight(it.start, it.end, zone) } == true
                else -> false
            }
            val start = Dates.at(day, Planning.dropMinute(minute, drag.grabMinutes, duration = length, overMidnight = overMidnight), zone)
            // The event under the finger (or just next to it) takes the task, as drawn side by
            // side with the events it overlaps.
            val dayBlocks = blocksByDay[day].orEmpty()
            var areaOf: Map<String, DropTargets.Area> = emptyMap()
            val hostKey = if (dragged == null) null else {
                val placement = Overlap.place(dayBlocks.map { Overlap.Item(it.key, it.start, it.end) })
                val w = dayW
                val areas = dayBlocks.mapNotNull { b ->
                    val e = b.event?.takeIf { !it.allDay } ?: return@mapNotNull null
                    val p = placement[b.key]
                    val cols = p?.columns ?: 1
                    val left = w * (p?.column ?: 0) / cols
                    val (top, bottom) = drawnSpan(b, day, zone, hourPx)
                    // A slot takes any task, as an event does (Wim, 2026-12-20; it used to take only its own project's).
                    DropTargets.Area(b.key, left, left + w / cols, top, maxOf(bottom, top + minBlockPx), model.takesTasks(e))
                }
                areaOf = areas.associateBy { it.key }
                DropTargets.host(areas, local.x - gutterPx - col * dayW, local.y, slopPx)
            }
            val host = hostKey?.let { k -> dayBlocks.firstOrNull { it.key == k } }
            val index = host?.let { b ->
                val (top, end) = drawnSpan(b, day, zone, hourPx)
                val bottom = maxOf(end, top + minBlockPx)
                val area = areaOf[b.key]
                // Counted among the rows as drawn (the dragged one included), as the insertion line shows it.
                val count = b.event?.let(model::shownTasks)?.size ?: m.members[b.key].orEmpty().size
                val lay = ChipLayout.of(bottom - top, count, titlePx, rowPx)
                val x = area?.let { (local.x - gutterPx - col * dayW - it.left) / (it.right - it.left).coerceAtLeast(1f) } ?: 0.5f
                ChipLayout.indexAt(lay, count, (local.y - top - titlePx) / rowPx, x.coerceIn(0f, 1f))
            }
            // Not over a slot or meeting: a task snaps onto a planned task or slot of its own project
            // that it overlaps or touches, so the two become one time slot.
            val snapKey = if (dragged == null || host != null) null else {
                val len = dragLength(dragged.task, model)
                SlotSnap.target(snapItems(dayBlocks, model), dragged.task.projectId, start, start + len, dragged.task.id)?.key
            }
            DropHit.Time(start, host?.key, index, snapKey)
        }
        // The all-day row: a task dropped there is planned for that whole day. An item for whole days
        // lands on the day it would start on, as far from the finger as where it was picked up.
        drag.register("allday") { p ->
            val c = allDayRow[0]?.takeIf { it.isAttached } ?: return@register null
            val local = c.windowToLocal(p)
            // On a phone the week row over it takes its own drops.
            val reach = if (allDayOnDates[0] || phone) 0f else reachPx
            if (local.x < gutterPx || local.x > c.size.width || local.y < -reach || local.y > c.size.height) return@register null
            val col = ((local.x - gutterPx) / ((c.size.width - gutterPx) / days.size)).toInt().coerceIn(0, days.size - 1)
            DropHit.AllDay(drag.wholeDay(days[col], zone))
        }
        onDispose {
            drag.unregister("grid")
            drag.unregister("allday")
        }
    }

    // The hours, dates and all-day items lie straight on the tinted background (Wim, 2026-12-29).
    val tones = calendarTones()
    BoxWithConstraints(modifier.background(tones.backdrop).padding(end = if (phone) EDGE_ROOM else 0.dp)) {
        val colPx = with(density) { ((maxWidth - GUTTER) / n).toPx() }
        val colW = (maxWidth - GUTTER) / n
        val reduced = rememberReducedMotion()
        val scope = rememberCoroutineScope()
        // The columns' place: the days before sit left of the screen, plus the finger's offset.
        val shift = { -n * colPx + swipe.offset.value }
        // The gesture below lives across swipes: it must read the current column width and callbacks.
        val columnPx by rememberUpdatedState(colPx)
        val step by rememberUpdatedState(onStep)
        val shiftDays by rememberUpdatedState(onShift)
        val flingPx = with(density) { FLING.toPx() }
        val swipeInput = Modifier.pointerInput(n, byDay, drag.dragging) {
            if (drag.dragging) return@pointerInput
            val tracker = VelocityTracker()
            // The finger's own total, kept here: the offset is moved a frame later, so on a slow
            // frame it still lagged behind a quick flick when the finger came up.
            var total = 0f
            var moved = 0f
            var startMs = -1L
            var endMs = 0L
            detectSidewaysDrag(
                onDragStart = {
                    tracker.resetTracking()
                    total = swipe.offset.value
                    moved = 0f
                    startMs = -1L
                },
                onDrag = { change, amount ->
                    // Every point of the move, also the ones a slow frame gathered into one event.
                    tracker.addPointerInputChange(change)
                    if (startMs < 0L) startMs = change.previousUptimeMillis
                    endMs = change.uptimeMillis
                    moved += amount
                    total = (total + amount).coerceIn(-n * columnPx, n * columnPx)
                    scope.launch { swipe.dragBy(amount, n * columnPx) }
                },
                onDragCancel = { scope.launch { swipe.glideHome(0f, reduced) } },
                onDragEnd = {
                    val v = CalendarRange.flickVelocity(tracker.calculateVelocity().x, moved, endMs - startMs)
                    val cols = CalendarRange.swipeColumns(total, v, columnPx, if (byDay) 1 else n, n, flingPx)
                    scope.launch {
                        // The new days count at once, before the columns glide into place: a next
                        // swipe while they still glide builds on them instead of undoing this one.
                        swipe.commit(cols, columnPx)
                        if (cols != 0) {
                            if (byDay) shiftDays(cols) else step(cols > 0)
                        }
                        swipe.glideHome(v, reduced)
                    }
                },
            )
        }
        Column(swipeInput) {
            // Only a change of the all-day day recomposes the grid, not every step of a drag over the hours.
            val hitAllDay by remember(drag) { androidx.compose.runtime.derivedStateOf { (drag.hit as? DropHit.AllDay)?.day } }
            val draggingTask = drag.item is DragItem.TaskItem || drag.item is DragItem.RoutineItem || drag.item is DragItem.ProjectItem
            // Weekday and date (today in a filled circle).
            val headerPx = remember { mutableIntStateOf(0) }
            // A date opens Dag; the one day of Dag, and any date held, makes a whole-day item.
            val tapDate = { day: LocalDate -> if (dateTap == HeaderLines.DateTap.NEW_ALL_DAY) onCreateAllDay(day) else onOpenDay(day) }
            // Dag on a phone has its date in the hour column, beside the all-day items: no row of its own (Wim, 2026-12-29).
            val dateBeside = phone && n == 1
            Column(Modifier.weight(1f)) {
            if (!dateBeside) Row(Modifier.fillMaxWidth().onSizeChanged { headerPx.intValue = it.height }) {
                Spacer(Modifier.width(GUTTER))
                SlidingDays(shift, colW * shown.size) {
                    shown.forEach { day ->
                        key(day) {
                        if (phone) ColumnDate(
                            day, day == today, narrow = n >= WeekDays.COUNT, onTap = { tapDate(day) }, onNew = { onCreateAllDay(day) }, modifier = Modifier.width(colW),
                        ) else DayHeader(
                            day, day == today, Modifier.width(colW).padding(horizontal = 1.dp),
                            onClick = { tapDate(day) },
                            onNew = { onCreateAllDay(day) },
                        )
                        }
                    }
                }
            }
            // All-day events and tasks planned for a whole day, only when the days on screen have one
            // (Wim, 2026-12-16). It is the only place that plans a dropped task for the whole day (as on
            // Windows) and is outlined while a task is dragged; without a row the dates take that drop
            // (HeaderLines.AllDay.DROP), so the hours never move under the finger.
            // An item on several of the days is one bar across them, as in the month view and
            // Google Calendar (Wim, 2026-12-05); each goes under all that is on its days already.
            val allDay = remember(model.content, shown) { shown.map { day -> allDayItems(day, model) } }
            // Each page (the one shown and the ones a swipe slides in) on its own, and the row only as
            // high as the shown page needs: no empty line for an item on a page that isn't shown.
            val cells = remember(allDay, n) { MonthLayout.pages(allDay, n, { it.key }, compareBy { it.place }) }
            val lines = MonthLayout.linesOn(cells, n, 1)
            val line = allDayLine(n)
            // At most so many lines (HeaderLines.maxLines): more folds into "+N" on the last one; "+N" or the
            // chevron beside the row shows them all, the chevron folds them again (this session).
            val most = HeaderLines.maxLines(with(density) { LocalWindowInfo.current.containerSize.height.toDp() }.value, line.value)
            val canFold = lines > most
            val folded = canFold && !allDayOpen
            val fit = if (folded) MonthLayout.cap(cells.filter { it.first / n == 1 }.map { it.copy(first = it.first - n, last = it.last - n) }, n, most) else null
            val drawn = if (fit == null) cells else cells.filter { it.first / n != 1 } + fit.bars.map { it.copy(first = it.first + n, last = it.last + n) }
            val rowH = line * (if (folded) most else lines) - 2.dp
            val allDayDrag = draggingTask || (drag.item as? DragItem.EventItem)?.event?.let { it.allDay || model.raised(it) } == true
            val allDayMode = HeaderLines.allDay(lines, allDayDrag)
            SideEffect { allDayOnDates[0] = allDayMode == HeaderLines.AllDay.DROP }
            val foldLabel = stringResource(if (folded) R.string.action_expand else R.string.action_collapse)
            val foldState = stringResource(if (folded) R.string.state_collapsed else R.string.state_expanded)
            // A tap on a free part of a day there makes something for that whole day; beside it, in
            // the hour column, for the first day shown (Wim, 2026-12-09).
            if (!dateBeside && allDayMode == HeaderLines.AllDay.DROP) {
                // Behind the dates (drawn first) and taking no room: the hours stay where they are.
                val headerH = with(density) { headerPx.intValue.toDp() }
                Row(
                    Modifier.fillMaxWidth().zIndex(if (phone) 1f else -1f)
                        .layout { m, c ->
                            val p = m.measure(c)
                            layout(p.width, 0) { p.place(0, -p.height) }
                        }
                        .onGloballyPositioned { allDayRow[0] = it },
                ) {
                    Spacer(Modifier.width(GUTTER))
                    SlidingDays(shift, colW * shown.size) {
                        shown.forEach { day ->
                            Box(
                                Modifier.width(colW).height(headerH).padding(1.dp)
                                    .dashedBorder(MaterialTheme.colorScheme.outline, 6.dp)
                                    .background(if (hitAllDay != day) Color.Transparent else if (phone) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(6.dp)),
                            )
                        }
                    }
                }
            }
            // Dag on a phone has room for the all-day items as chips. The row is there without them too, as high as the
            // date: the free room makes something for the whole day and takes a dropped task.
            if (dateBeside) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).onGloballyPositioned { allDayRow[0] = it }) {
                    Box(Modifier.width(GUTTER), contentAlignment = Alignment.TopCenter) {
                        DateStack(swipe.base, swipe.base == today, onTap = { tapDate(swipe.base) }, onHold = { onCreateAllDay(swipe.base) }, most = GUTTER)
                    }
                    DayPages(shift, colW) {
                        shown.forEachIndexed { i, day ->
                            key(day) {
                                DayItems(
                                    day, allDay[i], model, drag, onOpenEvent, onOpenTask, colW,
                                    onCreate = { onCreateAllDay(day) }, hovered = hitAllDay == day, outlined = draggingTask,
                                )
                            }
                        }
                    }
                }
            } else if (allDayMode == HeaderLines.AllDay.ITEMS) Row(Modifier.fillMaxWidth().padding(bottom = 2.dp).onGloballyPositioned { allDayRow[0] = it }) {
                Box(Modifier.width(GUTTER).height(rowH)) {
                    Spacer(Modifier.fillMaxSize().pointerInput(swipe) { detectTapGestures { onCreateAllDay(swipe.base) } })
                    if (canFold) {
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(minOf(rowH, 48.dp))
                                .clickable(onClickLabel = foldLabel) { allDayOpen = !allDayOpen }
                                .semantics { contentDescription = foldLabel; stateDescription = foldState },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(if (folded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                SlidingDays(shift, colW * shown.size) {
                    // Clipped: a busier page sliding in shows only what fits the shown page's row.
                    Box(Modifier.width(colW * shown.size).height(rowH).clipToBounds()) {
                        Row {
                            shown.forEach { day ->
                                Box(
                                    Modifier.width(colW).height(rowH).padding(horizontal = 1.dp)
                                        .pointerInput(day) { detectTapGestures { onCreateAllDay(day) } }
                                        .then(if (draggingTask) Modifier.dashedBorder(MaterialTheme.colorScheme.outline, 6.dp) else Modifier)
                                        .background(if (hitAllDay == day) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(6.dp)),
                                )
                            }
                        }
                        drawn.forEach { bar ->
                            val at = Modifier.offset(x = colW * bar.first + CELL_GAP, y = line * bar.line).width(colW * (bar.last - bar.first + 1) - CELL_GAP * 2).height(line - 2.dp)
                            AllDayChip(bar.item, shown[bar.last], model, drag, onOpenEvent, onOpenTask, shown[bar.first], bar.last - bar.first + 1, colW, n >= WeekDays.COUNT, at)
                        }
                        // "+N" on the last line of a folded day: a tap shows the whole row.
                        if (fit != null) fit.hidden.forEachIndexed { col, count ->
                            if (count > 0) {
                                val more = pluralStringResource(R.plurals.month_more, count, count)
                                Box(
                                    Modifier.offset(x = colW * (n + col) + 1.dp, y = line * fit.moreLine[col]).width(colW - 2.dp).height(line - 2.dp)
                                        .clip(RoundedCornerShape(BLOCK_RADIUS))
                                        .clickable(onClickLabel = foldLabel) { allDayOpen = true }
                                        .semantics { contentDescription = more },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        stringResource(R.string.all_day_more, count),
                                        Modifier.padding(horizontal = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val scroll = rememberScrollState()
            // Once: a rotation keeps the hour the grid was scrolled to.
            var placed by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                if (placed) return@LaunchedEffect
                // Open at the current hour when today is shown, else at the start of the day range.
                val h = GridScroll.openHour(today in days, Dates.minuteOfDay(model.now, zone), model.settings.hoursFrom, model.settings.hoursTo)
                scroll.scrollTo((h * hourPx).toInt())
                placed = true
            }
            // Back to today by hand: the hours go to now too, also when today was already on screen.
            var wentToNow by rememberSaveable { mutableIntStateOf(toNow) }
            LaunchedEffect(toNow) {
                if (toNow == wentToNow) return@LaunchedEffect
                wentToNow = toNow
                scroll.animateScrollTo((GridScroll.openHour(true, Dates.minuteOfDay(model.now, zone), model.settings.hoursFrom, model.settings.hoursTo) * hourPx).toInt())
            }
            // Held near the top or bottom of the hours while dragging, they scroll on, so an hour off
            // screen can be reached (as Planning does with its days). The edge at the bottom lies where
            // the folded list starts to cover the hours on a phone.
            val edgePx = with(density) { EDGE.toPx() }
            val edgeStep = with(density) { EDGE_STEP.toPx() }
            val probe = with(density) { 4.dp.toPx() }
            LaunchedEffect(drag.dragging) {
                var moved = false
                // When the finger came into an edge: passing through it on the way to the all-day row
                // or the list doesn't scroll, only staying there a moment does.
                var since = -1L
                while (drag.dragging) {
                    val now = withFrameNanos { it }
                    // The hours moved under a finger held still: what lies under it now.
                    if (moved) drag.refresh()
                    moved = false
                    val by = run {
                        val c = grid[0]?.takeIf { it.isAttached } ?: return@run 0f
                        val b = c.boundsInWindow()
                        val p = drag.position
                        if (p.x < b.left + gutterPx || p.x > b.right) return@run 0f
                        val bottom = EdgeScroll.coveredBottom(p.y, b.bottom, probe, edgePx) { y -> drag.covered(Offset(p.x, y)) } ?: return@run 0f
                        EdgeScroll.step(p.y, b.top, bottom, edgePx, edgeStep)
                    }
                    if (by == 0f) since = -1L else if (since < 0L) since = now
                    if (by != 0f && EdgeScroll.dwelt(since, now)) moved = scroll.scrollBy(by) != 0f
                }
            }
            val saveZoom by rememberUpdatedState(onZoom)
            val savedZoom by rememberUpdatedState(zoom)
            // While pinching the grid is stretched on the GPU (pinchTarget / laidZoom) around the fingers and only
            // laid out again every GridZoom.STEP, and once more when the fingers lift: smooth instead of a full
            // layout of every day per frame.
            var pinchFocus by remember { mutableFloatStateOf(0f) }
            val pinchInput = Modifier.pointerInput(drag.dragging) {
                if (drag.dragging) return@pointerInput
                // A drag starting mid-pinch restarts this input before the pinch ends: keep its level anyway (audit B7).
                try {
                    detectVerticalPinch(
                        onPinch = { factor, focus ->
                            val base = if (pinchTarget.isNaN()) liveZoom else pinchTarget
                            val next = GridZoom.clamp(base * factor)
                            pinchFocus = focus
                            pinchTarget = next
                            if (GridZoom.relayout(liveZoom, next)) liveZoom = next
                        },
                        onEnd = {
                            if (!pinchTarget.isNaN()) liveZoom = pinchTarget
                            saveZoom(liveZoom)
                        },
                    )
                } finally {
                    if (!pinchTarget.isNaN()) liveZoom = pinchTarget
                    if (GridZoom.unsaved(liveZoom, savedZoom)) saveZoom(liveZoom)
                }
            }
            // Room under midnight only where the hours barely scroll, so the toolbar can always leave.
            val needPx = with(density) { bottomRoom.toPx() }
            val room = with(density) { DayEdge.room(scroll.viewportSize, dayPx, needPx).toDp() }
            // The hours' new height and the scroll that keeps the time under the fingers must show in the same
            // frame: the scroll moves after the hours are measured and before they are placed. A frame later,
            // blocks of other hours flashed through the grid (Wim, 2026-12-28).
            val laidHour = remember { FloatArray(1) { Float.NaN } }
            val keepTime = Modifier.layout { measurable, constraints ->
                val old = laidHour[0]
                // Read before measuring: a shorter grid already limits the scroll itself.
                val before = Snapshot.withoutReadObservation { scroll.value }
                val placeable = measurable.measure(constraints)
                laidHour[0] = hourPx
                if (!old.isNaN() && old != hourPx) {
                    Snapshot.withoutReadObservation {
                        if (!pinchTarget.isNaN()) scroll.dispatchRawDelta(GridZoom.anchorScroll(before.toFloat(), pinchFocus, old, hourPx) - scroll.value)
                    }
                }
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            RefreshBox(refreshing, onRefresh, Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(pinchInput).then(keepTime).verticalScroll(scroll)) {
                Column(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            // Against the level laid out here, so a frame drawn before the new layout is stretched right too.
                            val stretch = if (pinchTarget.isNaN()) 1f else pinchTarget / laidZoom
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleY = stretch
                            translationY = if (stretch == 1f) 0f else {
                                val day = dayPx * stretch
                                val most = day + DayEdge.room(scroll.viewportSize, day, needPx) - scroll.viewportSize
                                GridZoom.stretchShift(scroll.value.toFloat(), pinchFocus, stretch, most)
                            }
                        }
                        .onGloballyPositioned { grid[0] = it },
                ) {
                    Row(
                        Modifier.fillMaxWidth().height(hour * (to - from)),
                    ) {
                        // The hours stay put while the days slide.
                        // The hours grow with the text size only so far: past that "08:00" no longer fits the column and broke in two.
                        val hourStyle = MaterialTheme.typography.labelSmall.let { st -> st.copy(fontSize = st.fontSize * (HOUR_MAX_SCALE / LocalDensity.current.fontScale).coerceAtMost(1f)) }
                        // A tap on an hour makes something at that hour, on the first day shown (Wim, 2026-12-09).
                        Column(
                            Modifier.width(GUTTER).fillMaxHeight().pointerInput(swipe, hourPx) {
                                detectTapGestures { o ->
                                    if (selectedKey != null) selectedKey = null
                                    else onCreate(Dates.at(swipe.base, TimeMark.hourAt(o.y, hourPx) * 60, zone), null)
                                }
                            },
                        ) {
                            for (h in from until to) {
                                Box(Modifier.height(hour).fillMaxWidth().padding(end = 6.dp), contentAlignment = Alignment.TopEnd) {
                                    if (h > from) Text(Format.hourLabel(h), style = hourStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, modifier = Modifier.offset(y = (-7).dp))
                                }
                            }
                        }
                        SlidingDays(shift, colW * shown.size, Modifier.fillMaxHeight()) {
                            shown.forEach { day ->
                                key(day) {
                                DayColumn(
                                    day = day,
                                    blocks = blocksByDay[day].orEmpty(),
                                    model = model,
                                    drag = drag,
                                    hourPx = hourPx,
                                    onOpenEvent = onOpenEvent,
                                    onOpenTask = onOpenTask,
                                    onCreate = onCreate,
                                    onBlockAction = onBlockAction,
                                    selectedKey = selectedKey,
                                    onSelect = { selectedKey = it },
                                    onResizeEvent = onResizeEvent,
                                    onResizeMoment = onResizeMoment,
                                    modifier = Modifier.width(colW).fillMaxHeight().hourBlocks(tones.panel, hourPx, to - from, if (n >= WeekDays.COUNT) 5.dp else 7.dp),
                                )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(room))
                }
            }
            }
            }
        }
    }
    }
}

/** Each hour of a day as a soft block, with the background between them in place of lines (Wim, 2026-12-29, as Google Calendar). */
private fun Modifier.hourBlocks(color: Color, hourPx: Float, hours: Int, radius: Dp): Modifier = drawBehind {
    val gap = CELL_GAP.toPx()
    val block = Size(size.width - gap * 2, hourPx - gap * 2)
    for (h in 0 until hours) drawRoundRect(color, Offset(gap, h * hourPx + gap), block, CornerRadius(radius.toPx()))
}

/** The time of a block that is being made or dropped, at its top; it may stick out under a short one. */
@Composable
private fun TimeTag(text: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(4.dp), modifier = modifier) {
        Text(
            text, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

/**
 * The row of day columns, wider than the screen: it starts at the left edge, slides by [shift]
 * pixels and is clipped to the room right of the hour column.
 */
@Composable
private fun RowScope.SlidingDays(shift: () -> Float, width: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.weight(1f).clipToBounds()) {
        Row(
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width)
                .graphicsLayer { translationX = shift() },
        ) { content() }
    }
}

/**
 * The sideways swipe of the day columns. The grid draws from its own first day ([base]) plus the
 * finger's [offset]. When a swipe ends on other days, [base] moves by those columns and the
 * offset by as many columns back in the same frame, before the view model is told and before the
 * columns glide into place. A next swipe during that glide builds on it: up to 1.3.4 a swipe only
 * counted once the glide had fully stopped (about a second), so quick swipes in a row cancelled
 * each other and only the first one moved the week (Wim's Pixel 9a, 2026-12-03). See [SwipeBase].
 */
@Stable
private class GridSwipe(first: LocalDate) {
    val offset = Animatable(0f)
    var base by mutableStateOf(first)
        private set
    private val follower = SwipeFollow()

    suspend fun dragBy(amount: Float, max: Float) {
        offset.snapTo((offset.value + amount).coerceIn(-max, max))
    }

    /**
     * Makes the swipe of [columns] columns count at once: [base] moves by them and the offset by
     * as many columns back, in the same frame, so nothing jumps on screen.
     */
    suspend fun commit(columns: Int, columnPx: Float) {
        if (columns == 0) return
        base = SwipeBase.afterSettle(base, columns)
        follower.swiped(base)
        offset.snapTo(SwipeBase.offsetAfterCommit(offset.value, columns, columnPx))
    }

    /** Glides the columns back into place; a new swipe may take over halfway, nothing is lost. */
    suspend fun glideHome(velocity: Float, reduced: Boolean) {
        try {
            if (reduced) offset.snapTo(0f) else offset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow), initialVelocity = velocity)
        } catch (_: kotlinx.coroutines.CancellationException) {
            // A new swipe took the columns over where they were.
            return
        }
        // Vandaag or another view's day came during the glide: it takes over now.
        follower.settled(base)?.let { base = it }
    }

    /** The view model's first day: taken over when it differs; during a glide, once it stops ([SwipeFollow]). */
    suspend fun follow(first: LocalDate) {
        // The grid's own step coming back, maybe an older one than it shows by now: never a reason to move.
        val next = follower.answer(base, first, offset.isRunning) ?: return
        base = next
        offset.snapTo(0f)
    }
}

@Composable
private fun rememberGridSwipe(first: LocalDate, columns: Int, byDay: Boolean): GridSwipe {
    val s = remember(columns, byDay) { GridSwipe(first) }
    LaunchedEffect(s, first) { s.follow(first) }
    return s
}

/** "za 28" on one line, today's date in a filled circle. A tap beside the date makes something for that whole day (Wim, 2026-12-29). */
@Composable
private fun DayHeader(
    day: LocalDate,
    isToday: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onNew: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val newLabel = stringResource(R.string.action_new)
    val buzz = rememberBuzz()
    val spoken = spokenDay(day, isToday)
    val tap by rememberUpdatedState(onClick)
    val hold by rememberUpdatedState(onNew)
    // Lit while pressed, as a clickable's ripple, so a hold shows which date it is for.
    var pressed by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.heightIn(min = 40.dp).pointerInput(Unit) { detectTapGestures { hold() } },
        contentAlignment = Alignment.TopCenter,
    ) {
        val weekdayStyle = if (maxWidth < 52.dp) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
        Row(
            Modifier.heightIn(min = 40.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .background(if (pressed) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { tap() },
                    onLongPress = { buzz(Buzz.LIFT); hold() },
                )
            }
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                role = Role.Button
                onClick { tap(); true }
                onLongClick(newLabel) { hold(); true }
            }.padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        ) {
            Text(
                Format.dayShort(day),
                style = weekdayStyle,
                color = if (isToday) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            Box(Modifier.size(textHeight(24.dp)).background(if (isToday) primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                Text(
                    day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * One line above the hours: an event as its block in the hours, only slimmer (Wim, 2026-12-29: no icons,
 * no other shape), a task or routine outlined as it is there. [narrow]: a column of Week.
 */
@Composable
private fun AllDayChip(
    entry: AllDayEntry,
    day: LocalDate,
    model: CalendarModel,
    drag: DragController,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    barFirst: LocalDate,
    span: Int,
    colW: Dp,
    narrow: Boolean,
    modifier: Modifier = Modifier,
) {
    val e = entry.event
    val t = entry.task
    if (entry.moment != null) {
        RoutineChip(entry.moment, drag, modifier, narrow = narrow)
        return
    }
    val zone = model.zone
    // An all-day event you may move drags to another day, keeping its days (Wim, 2026-12-14), one of a day or longer its times too.
    val raised = e != null && model.raised(e)
    val movable = e != null && (e.allDay || raised) && EventMove.canDrag(e, model.data.calendars.firstOrNull { it.id == e.calendarId }?.writable == true)
    val dayPx = with(LocalDensity.current) { colW.toPx() }
    val color = e?.let(model::eventColor) ?: t?.let(model::taskColor) ?: MaterialTheme.colorScheme.outline
    val radius = if (narrow) 6.dp else BLOCK_RADIUS
    val shape = RoundedCornerShape(radius)
    // An event filled, a task outlined, as in the hours.
    val look = if (e != null) Modifier.clip(shape).background(blockFill(color)) else Modifier.plannedLook(color, calendarTones().panel, shape)
    val style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
    Row(
        modifier.then(look)
            .clickable { if (e != null) onOpenEvent(e) else t?.let(onOpenTask) }
            .then(
                when {
                    t != null -> Modifier.dragSource(drag, grabDay = { o -> EventMove.grabDays(t, Dates.dayOf(model.now, zone), barFirst, o.x, dayPx, span, zone) }) { DragItem.TaskItem(t, null) }
                    e != null && movable -> Modifier.dragSource(drag, { o -> EventMove.grabMinutes(e, barFirst, o.x, dayPx, span, zone) }) { DragItem.EventItem(e) }
                    else -> Modifier
                },
            )
            .padding(horizontal = if (narrow) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (t != null && day == Dates.dayOf(model.now, zone) && Planning.plannedPast(t, day, zone)) {
            // Its old day in the error colour where the time would be (Wim, 2026-12-08).
            Text(Format.overdueSince(t), maxLines = 1, style = style.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(4.dp))
        }
        // What stands before the title: ItemMark.
        val icon = ItemMark.icon(ItemMark.of(e, t, e != null && model.isSlot(e)), narrow)
        if (icon != null) {
            TitleIcon(icon, blockAccent(color))
            Spacer(Modifier.width(if (narrow) 2.dp else 4.dp))
        }
        Text(
            if (e != null) shownTitle(e, e.title) else t?.title.orEmpty(),
            maxLines = 1,
            overflow = if (narrow) TextOverflow.Clip else TextOverflow.Ellipsis,
            softWrap = !narrow,
            style = style,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Dag's items over the hours on a phone (Wim, 2026-12-28): everything for the whole day, two on a line and
 * one without a neighbour over the whole width (Wim, 2026-12-29). A tap beside them makes something for
 * the whole day.
 */
@Composable
private fun DayItems(
    day: LocalDate,
    items: List<AllDayEntry>,
    model: CalendarModel,
    drag: DragController,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    colW: Dp,
    onCreate: () -> Unit,
    hovered: Boolean,
    outlined: Boolean,
) {
    val create by rememberUpdatedState(onCreate)
    val line = allDayLine(1) - 2.dp
    // Many of them (open tasks of earlier days) scroll, so the hours keep their room (the PC: two fifths of the window).
    val most = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.4f
    Column(
        Modifier.width(colW).pointerInput(Unit) { detectTapGestures { create() } }
            .then(if (outlined) Modifier.dashedBorder(MaterialTheme.colorScheme.outline, 6.dp) else Modifier)
            .background(if (hovered) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(6.dp))
            .padding(top = 3.dp)
            .padding(start = CELL_GAP, end = 8.dp).heightIn(min = textHeight(DATE_STACK) - 4.dp, max = most).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        items.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { AllDayChip(it, day, model, drag, onOpenEvent, onOpenTask, day, 1, colW, false, Modifier.weight(1f).height(line)) }
            }
        }
    }
}

/** Dag's pages side by side (the day before, the day, the day after): as high as the day in the middle asks. */
@Composable
private fun RowScope.DayPages(shift: () -> Float, width: Dp, content: @Composable () -> Unit) {
    Layout(content, Modifier.weight(1f).clipToBounds()) { pages, constraints ->
        val w = width.roundToPx()
        val placed = pages.map { it.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = 0)) }
        layout(constraints.maxWidth, placed[placed.size / 2].height) {
            placed.forEachIndexed { i, p -> p.placeWithLayer(i * w, 0) { translationX = shift() } }
        }
    }
}

private fun yOf(ms: Long, day: LocalDate, from: Int, to: Int, zone: ZoneId, hourPx: Float): Float {
    val minute = Dates.minuteOn(day, ms, zone).coerceIn(from * 60, to * 60)
    return (minute - from * 60) / 60f * hourPx
}

/** The top and bottom in the column of [day] of what runs from [start] to [end], cut at its midnights. */
private fun drawnSpan(start: Long, end: Long, day: LocalDate, zone: ZoneId, hourPx: Float): Pair<Float, Float> {
    fun y(ms: Long) = DayEdge.minuteFrom(day, ms, zone).coerceIn(0, 24 * 60) / 60f * hourPx
    return y(start) to y(end)
}

private fun drawnSpan(b: Block, day: LocalDate, zone: ZoneId, hourPx: Float) = drawnSpan(b.realStart, b.realEnd, day, zone, hourPx)

/**
 * Whether [e] stands above the hours on the day [from, to): for the whole day, or with times that take a day or
 * longer (Wim, 2026-12-29: it filled every column from top to bottom). A slot stays in the hours, where its tasks are drawn.
 */
private fun aboveHours(e: CalEvent, from: Long, to: Long, model: CalendarModel): Boolean =
    e.allDay || (!model.isSlot(e) && (WholeDay.covers(e, from, to) || WholeDay.long(e)))

private fun blocks(day: LocalDate, model: CalendarModel): List<Block> {
    val zone = model.zone
    val from = Dates.startOfDay(day, zone)
    val to = Dates.startOfDay(day.plusDays(1), zone)
    val m = model.state.membership
    // A working location and a whole day away stand above the hours, also when they have hours.
    val events = model.data.events.filter { !it.allDay && model.visible(it) && it.start < to && it.end > from && !aboveHours(it, from, to, model) }
        .map { Block(it.key, maxOf(it.start, from), minOf(it.end, to), event = it, realStart = it.start, realEnd = it.end) }
    val loaded = model.eventsLoaded(day)
    // A bar above the hours draws no tasks: those of an event that stands there show at their own time.
    val raised = model.data.events.filter { model.visible(it) && model.raised(it) }.mapTo(HashSet()) { it.key }
    // An open task stays on its own day (Wim, 2026-12-12); without a deadline it also shows on today's all-day row (allDayItems).
    val tasks = model.data.tasks.filter { loaded && model.taskDrawn(it) && m.hostOf[it.id].let { h -> h == null || h in raised } }.mapNotNull { t ->
        val p = Planning.planOf(t, zone) ?: return@mapNotNull null
        val end = Planning.shownEnd(t, p)
        if (p.allDay || WholeDay.long(p.start, end) || p.start >= to || end <= from) null else Block("task:${t.id}", maxOf(p.start, from), minOf(end, to), task = t, noEnd = Planning.noEnd(t), realStart = p.start, realEnd = end)
    }
    // Planned routine moments with a time: as long as their Google event, else one row like a task without an end.
    val routines = if (!loaded) emptyList() else model.routineMoments(day).mapNotNull { m ->
        val at = model.momentStart(m) ?: return@mapNotNull null
        val minutes = m.log?.event?.minutes
        if (minutes != null) Block(m.id, at, minOf(at + minutes * Dates.MINUTE, to), moment = m)
        else Block(m.id, at, minOf(at + ROUTINE_MINUTES * Dates.MINUTE, to), noEnd = true, moment = m)
    }
    return (events + tasks + routines).sortedBy { it.start }
}

/** What stands above the hours: an event, a task or a routine moment; the same [key] on several days makes one bar across them. */
private data class AllDayEntry(val event: CalEvent?, val task: Task?, val key: String, val place: WholeDay.Place, val moment: CalMoment? = null)

/** What stands above the hours of [day], in its order ([WholeDay.Place]). */
private fun allDayItems(day: LocalDate, model: CalendarModel): List<AllDayEntry> {
    val zone = model.zone
    val from = Dates.startOfDay(day, zone)
    val to = Dates.startOfDay(day.plusDays(1), zone)
    val events = model.data.events.filter { model.visible(it) && it.start < to && it.end > from && aboveHours(it, from, to, model) }
        .map { AllDayEntry(it, null, it.key, WholeDay.place(it, model.calendarRank)) }
    val loaded = model.eventsLoaded(day)
    val today = Dates.dayOf(model.now, zone)
    val tasks = model.data.tasks.filter { loaded && model.taskDrawn(it) }.mapNotNull { t ->
        val p = Planning.planOf(t, zone) ?: return@mapNotNull null
        if ((p.allDay || WholeDay.long(p.start, p.end)) && p.start < to && p.end > from) AllDayEntry(null, t, "task:${t.id}", WholeDay.place(t, p.start, overdue = false)) else null
    }
    // Open tasks without a deadline planned before today come before today's own (Wim, 2026-12-08 and
    // 2026-12-12), also from a slot or meeting, unless that slot or meeting is on today itself.
    // Their own key keeps them apart from the item on their own day (Wim, 2026-12-22).
    val here = model.data.events.filter { it.start < to && it.end > from && !model.raised(it) }.mapTo(HashSet()) { it.key }
    val overdue = if (day != today || !loaded) emptyList() else {
        val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
        Agenda.overdue(today, input, zone)
            .filter { t -> model.taskDrawn(t) && model.state.membership.hostOf[t.id] !in here }.mapIndexed { i, t -> AllDayEntry(null, t, "task:${t.id}@today", WholeDay.place(t, i.toLong(), overdue = true)) }
    }
    val moments = if (!loaded) emptyList() else model.routineMoments(day).filter { it.time == null }
        .mapIndexed { i, m -> AllDayEntry(null, null, m.id, WholeDay.placeMoment(i, m.routine.name), m) }
    return (events + overdue + tasks + moments).sortedBy { it.place }
}

@Composable
private fun DayColumn(
    day: LocalDate,
    blocks: List<Block>,
    model: CalendarModel,
    drag: DragController,
    hourPx: Float,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onCreate: (Long, Long?) -> Unit,
    onBlockAction: (CalEvent, BlockMenu.Action) -> Unit,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
    onResizeEvent: (CalEvent, Long) -> Unit,
    onResizeMoment: (CalMoment, Int) -> Unit,
    modifier: Modifier,
) {
    val zone = model.zone
    // The end a selected block's handle is being dragged to (ms), shown before it is saved.
    var resizeEnd by remember { mutableStateOf<Long?>(null) }
    val from = 0
    val to = 24
    val density = LocalDensity.current
    val placement = remember(blocks) { Overlap.place(blocks.map { Overlap.Item(it.key, it.start, it.end) }) }
    val dayPx = hourPx * (to - from)
    val dayStart = Dates.startOfDay(day, zone)
    val dayEnd = Dates.startOfDay(day.plusDays(1), zone)
    // Only the day under the finger recomposes while a drag moves, not every day column.
    val hitHereState = remember(drag, dayStart, dayEnd) { androidx.compose.runtime.derivedStateOf { (drag.hit as? DropHit.Time)?.takeIf { it.start in dayStart until dayEnd } } }
    val hitHere = hitHereState.value
    fun dp(px: Float): Dp = with(density) { px.toDp() }

    val buzz = rememberBuzz()
    // A stretch of time being marked with a long press and a drag (minutes of the day), as in Google Calendar.
    var marked by remember { mutableStateOf<IntRange?>(null) }
    // The gestures below start once: after a zoom, a selection or a new form they read what holds now.
    val hourNow by rememberUpdatedState(hourPx)
    val selectedNow by rememberUpdatedState(selectedKey)
    val selectNow by rememberUpdatedState(onSelect)
    val createNow by rememberUpdatedState(onCreate)
    val minuteAt = { y: Float -> (from * 60 + (y / hourNow * 60).toInt()).coerceIn(0, 24 * 60) }
    // Whether a long press at (x, y) lands on a block: that block drags itself instead.
    val onBlock = { x: Float, y: Float, w: Float ->
        blocks.any { b ->
            val p = placement[b.key]
            val cols = p?.columns ?: 1
            val left = w * (p?.column ?: 0) / cols
            x >= left && x <= left + w / cols &&
                y >= yOf(b.start, day, from, to, zone, hourNow) && y <= yOf(b.end, day, from, to, zone, hourNow)
        }
    }
    BoxWithConstraints(
        modifier.pointerInput(day, from) {
            detectTapGestures { o ->
                // A tap beside a selected block only lets it go.
                if (selectedNow != null) {
                    selectNow(null)
                    return@detectTapGestures
                }
                val minute = from * 60 + (o.y / hourNow * 60).toInt()
                createNow(Dates.at(day, Planning.snapMinute(minute - 15).coerceIn(0, 24 * 60 - 60), zone), null)
            }
        }.pointerInput(day, blocks) {
            var anchor = 0
            detectDragGesturesAfterLongPress(
                onDragStart = { o ->
                    if (drag.dragging || drag.shielded || onBlock(o.x, o.y, size.width.toFloat())) return@detectDragGesturesAfterLongPress
                    buzz(Buzz.LIFT)
                    anchor = Planning.snapMinute(minuteAt(o.y) - 15).coerceIn(0, 24 * 60 - 15)
                    marked = TimeMark.range(anchor, anchor)
                },
                onDrag = { change, _ ->
                    if (marked == null) return@detectDragGesturesAfterLongPress
                    change.consume()
                    marked = TimeMark.range(anchor, minuteAt(change.position.y))
                },
                onDragEnd = {
                    marked?.let { r -> createNow(Dates.at(day, r.first, zone), Dates.at(day, r.last, zone)) }
                    marked = null
                },
                onDragCancel = { marked = null },
            )
        },
    ) {
        val width = maxWidth
        // The marked stretch: a block in the primary colour with its times, over the blocks that are there.
        marked?.let { r ->
            val top = r.first / 60f * hourPx
            val bottom = r.last / 60f * hourPx
            Box(
                Modifier.offset(y = dp(top)).width(width).height(dp(bottom - top)).zIndex(1f).padding(CELL_GAP)
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(BLOCK_RADIUS))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), RoundedCornerShape(BLOCK_RADIUS)),
            )
            // Beside the box, not in it: a quarter of an hour is lower than the label.
            TimeTag(Format.minuteLabel(r.first) + "–" + Format.minuteLabel(r.last), Modifier.offset(y = dp(top)).zIndex(1f).padding(3.dp))
        }
        // Where a block is picked up, in minutes below its start (the box's padding included).
        val padPx = with(density) { CELL_GAP.toPx() }
        blocks.forEach { b ->
            val p = placement[b.key]
            val cols = p?.columns ?: 1
            val col = p?.column ?: 0
            val selected = b.key == selectedKey
            val (startY, endY) = drawnSpan(b, day, zone, hourPx)
            val bottom = (if (selected) resizeEnd else null)?.let { yOf(it, day, from, to, zone, hourPx) } ?: endY
            // A task with no end is one row high, like a task in a time slot.
            val h = if (b.noEnd) SLOT_ROW else dp(bottom - startY).coerceAtLeast(MIN_BLOCK)
            // Everything stays above midnight, also a short block drawn higher than its time.
            val top = DayEdge.topWithin(startY, with(density) { h.toPx() }, dayPx)
            // Where a block is picked up, from its real start: the hours it ran before this column count too.
            val startMinute = DayEdge.minuteFrom(day, b.realStart, zone)
            val grab = { o: Offset -> (top + o.y + padPx) / hourPx * 60.0 - startMinute }
            // On a whole day it goes by days: after midnight it is held on its second one.
            val grabDay = { _: Offset -> EventMove.grabDays(b.realStart, day, 0f, 1f, 1, zone) }
            val x = width * col / cols
            // The block a dragged task is about to snap into: lit up in the project's colour.
            val snapTint = (drag.item as? DragItem.TaskItem)?.takeIf { hitHere?.snapKey == b.key }?.let { model.taskColor(it.task) }
            // A narrow block (every day in Week on a phone) wraps its title over its height (BlockText).
            val narrow = BlockText.narrow((width / cols).value)
            val box = Modifier.offset(x = x, y = dp(top)).width(width / cols).height(h).padding(CELL_GAP)
                .then(if (snapTint != null) Modifier.border(3.dp, snapTint, RoundedCornerShape(BLOCK_RADIUS)) else Modifier)
            // Keyed: a block keeps its own gesture and state when the blocks around it change.
            key(b.key) {
            when {
                b.event != null -> EventBlock(
                    b.event, model, drag, box, grab, grabDay,
                    compact = h < TWO_LINES,
                    narrow = narrow,
                    height = h,
                    insertAt = hitHere?.takeIf { it.hostKey == b.key }?.index,
                    onOpen = { onSelect(null); onOpenEvent(b.event) },
                    onOpenTask = onOpenTask,
                    onAction = { onSelect(null); onBlockAction(b.event, it) },
                    selected = selected,
                    onSelect = { onSelect(b.key) },
                    previewEnd = if (selected) resizeEnd else null,
                )
                b.task != null -> TaskBlock(b.task, model.taskColor(b.task), drag, box, grab, grabDay, oneLine = b.noEnd, narrow = narrow, height = h) { onOpenTask(b.task) }
                // As long as its Google event; a long press lets go of it selected, with a handle on its end.
                b.moment != null -> RoutineChip(
                    b.moment, drag, box, grab = grab, narrow = narrow,
                    height = if (!b.noEnd && h >= TWO_LINES) h else null,
                    resizing = if (selected) resizeEnd?.let { Format.range(b.start, it) } else null,
                    onHold = if (b.noEnd) null else ({ onSelect(b.key) }),
                )
            }
            }
        }
        // The selected block's handle: drag it up or down to change where the block ends, in
        // quarter hours (Google Calendar's handle). Only a block Planner may change has one.
        // One that runs past midnight has it only in the day it ends: a drag ends in its own day.
        // A planned routine's moment in Google Calendar has one too (as long as its event).
        blocks.firstOrNull { it.key == selectedKey && ((it.event != null && canResize(it.event, model) && Planning.resizesIn(it.event.end, dayEnd)) || (it.moment != null && !it.noEnd)) }?.let { b ->
            val (bStart, bEnd) = b.event?.let { it.start to it.end } ?: (b.start to b.end)
            val itemKey = b.event?.key ?: b.key
            val save: (Long) -> Unit = { end -> b.event?.let { onResizeEvent(it, end) } ?: b.moment?.let { onResizeMoment(it, ((end - bStart) / Dates.MINUTE).toInt()) } }
            val p = placement[b.key]
            val cols = p?.columns ?: 1
            val left = width * (p?.column ?: 0) / cols
            val bottom = yOf(resizeEnd ?: bEnd, day, from, to, zone, hourPx)
            val startMinute = Dates.minuteOn(day, bStart, zone)
            val label = stringResource(R.string.resize_handle)
            Box(
                Modifier.offset(x = left + width / cols / 2 - HANDLE / 2, y = dp(bottom) - HANDLE / 2).size(HANDLE)
                    .semantics { contentDescription = label }
                    .pointerInput(itemKey, day, hourPx, bStart, bEnd) {
                        var y = 0f
                        detectVerticalDragGestures(
                            onDragStart = {
                                y = yOf(bEnd, day, from, to, zone, hourPx)
                                resizeEnd = bEnd
                                buzz(Buzz.LIFT)
                            },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                y += dy
                                resizeEnd = Dates.at(day, Planning.resizeMinute(startMinute, from * 60 + y / hourPx * 60.0), zone)
                            },
                            onDragEnd = {
                                resizeEnd?.takeIf { it != bEnd }?.let(save)
                                resizeEnd = null
                                onSelect(null)
                            },
                            onDragCancel = { resizeEnd = null },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(14.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
            }
        }
        // The drop preview: a block at the snapped time with the time as a label. Snapping into a
        // slot shows the slot it makes (or grows) in the project's colour, with what will happen.
        if (hitHere != null && hitHere.hostKey == null) {
            val dragged = drag.item
            val len = when (dragged) {
                is DragItem.EventItem -> dragged.event.end - dragged.event.start
                is DragItem.TaskItem -> dragLength(dragged.task, model)
                is DragItem.RoutineItem -> model.routineDragLength(dragged)
                is DragItem.ProjectItem -> dragged.minutes * Dates.MINUTE
                null -> Dates.HOUR
            }
            val target = hitHere.snapKey?.let { k -> blocks.firstOrNull { it.key == k } }
            val (pStart, pEnd) = when {
                target == null -> hitHere.start to hitHere.start + len
                target.task != null -> SlotSnap.merged(hitHere.start to len, target.start to dragLength(target.task, model))
                else -> target.start to target.end + len
            }
            val tint = if (target != null && dragged is DragItem.TaskItem) model.taskColor(dragged.task) else if (dragged is DragItem.ProjectItem) hexColor(dragged.project.color) else MaterialTheme.colorScheme.primary
            val (top, bottom) = drawnSpan(pStart, pEnd, day, zone, hourPx)
            Box(
                Modifier.offset(y = dp(top)).width(width).height(dp(bottom - top).coerceAtLeast(MIN_BLOCK)).padding(1.dp)
                    .border(if (target != null) 3.dp else 2.dp, tint, RoundedCornerShape(6.dp))
                    .background(tint.copy(alpha = if (target != null) 0.2f else 0.12f), RoundedCornerShape(BLOCK_RADIUS)),
            )
            Column(Modifier.offset(y = dp(top)).width(width).padding(3.dp)) {
                TimeTag(if (target != null) stringResource(R.string.slot_merge_hint) + " · " + Format.time(pStart) else Format.time(hitHere.start))
                // What is being dropped, while no card with its name hangs over it.
                if (drag.previewAbove && target == null && dragged != null) Text(
                    dragged.title, Modifier.padding(horizontal = 2.dp),
                    style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Now line.
        if (model.now in dayStart until dayEnd) {
            val y = yOf(model.now, day, from, to, zone, hourPx)
            val red = MaterialTheme.colorScheme.error
            Box(Modifier.offset(y = dp(y) - 1.dp).fillMaxWidth().height(2.dp).background(red))
            // Against the edge of the hours half of it was cut off: the first column has no room beside it.
            Box(Modifier.offset(x = 0.dp, y = dp(y) - 5.dp).size(10.dp).background(red, CircleShape))
        }
    }
}

@Composable
private fun EventBlock(
    e: CalEvent,
    model: CalendarModel,
    drag: DragController,
    modifier: Modifier,
    grab: (Offset) -> Double,
    grabDay: (Offset) -> Long,
    compact: Boolean,
    narrow: Boolean,
    height: Dp,
    insertAt: Int?,
    onOpen: () -> Unit,
    onOpenTask: (Task) -> Unit,
    onAction: (BlockMenu.Action) -> Unit,
    selected: Boolean,
    onSelect: () -> Unit,
    previewEnd: Long?,
) {
    val color = model.eventColor(e)
    val slot = model.isSlot(e)
    val fg = MaterialTheme.colorScheme.onSurface
    val accent = blockAccent(color)
    // A time slot in its project's full colour, known by its icon (Wim, 2026-12-09).
    val fill = blockFill(color)
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    // While a task is dragged, every slot or meeting that takes it is marked; the one under the finger stands out.
    val primary = MaterialTheme.colorScheme.primary
    val target = drag.item is DragItem.TaskItem && model.takesTasks(e)
    val outline = when {
        selected -> Modifier.border(2.dp, primary, shape)
        insertAt != null -> Modifier.border(2.dp, primary, shape).background(primary.copy(alpha = 0.16f))
        target -> Modifier.border(1.5.dp, primary.copy(alpha = 0.7f), shape)
        // Filled without a line: an outline means a planned task ([plannedLook], Wim, 2026-12-28). Shown as
        // free (Beschikbaar) looks the same; only its details say it (Wim, 2026-12-29).
        else -> Modifier
    }
    val kids = model.shownTasks(e)
    val icon = ItemMark.icon(ItemMark.of(e, null, slot), narrow)
    val kind = statusKindName(e) ?: stringResource(
        when {
            slot -> R.string.kind_slot
            e.withOthers -> R.string.kind_meeting
            else -> R.string.kind_event
        },
    )
    val title = shownTitle(e, e.title)
    // The block's menu: long-press and let go without moving (long-press and move still drags).
    val writable = !e.onDevice && model.data.calendars.firstOrNull { it.id == e.calendarId }?.writable == true && (e.organizerSelf || !e.withOthers)
    val menuKind = when {
        StatusEvents.isStatus(e) -> BlockMenu.Kind.STATUS
        slot -> BlockMenu.Kind.SLOT
        e.withOthers -> BlockMenu.Kind.MEETING
        else -> BlockMenu.Kind.EVENT
    }
    val actions = BlockMenu.actions(menuKind, e.allDay, writable, kids.size)
    var menuOpen by remember { mutableStateOf(false) }
    // A long press let go selects the block: its menu opens and its end gets a handle.
    val resizable = canResize(e, model)
    // A slot keeps its length, so its tasks fit in it: side by side when lines run short (ChipLayout).
    val lay = if (kids.isEmpty()) null else ChipLayout.of(height.value, kids.size, SLOT_TITLE.value, SLOT_ROW.value)
    val inline = lay != null && lay.header > 0
    // Narrow with no tasks: the title takes the whole block, wrapped, .
    val wrap = narrow && kids.isEmpty()
    val oneLine = if (lay != null) inline else compact
    val chip: @Composable (Int, Task, Modifier, Boolean) -> Unit = { i, t, m, alone ->
        if (!alone && insertAt == i) Box(Modifier.width(3.dp).height(SLOT_ROW).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
        // In a slot: the time the task has of its own there, before its title (Wim, 2026-12-19). A
        // narrow column keeps its width for the title; the time is in the slot's dialog.
        val own = if (!narrow && !e.allDay && Slots.inWindow(t, e.start, e.end, model.zone)) Slots.ownTime(t, e.start, e.end, model.zone)?.start else null
        TaskChip(t, m, accent, fg, grip = alone && model.takesTasks(e) && !narrow, drags = model.takesTasks(e), drag, e.key, onOpenTask, narrow = narrow, ownStart = own)
    }
    Column(
        modifier.clip(shape).background(fill).awayStripes(e, color).then(outline)
            .clickable(onClick = onOpen)
            .dragSource(drag, grab, grabDay, onHold = if (actions.isEmpty() && !resizable) null else ({ onSelect(); menuOpen = actions.isNotEmpty() })) { DragItem.EventItem(e) }
            .semantics { contentDescription = "$kind: $title, ${Format.range(e.start, e.end)}" }
            .padding(horizontal = if (narrow) 2.dp else 4.dp, vertical = if (oneLine) 0.dp else if (wrap) NARROW_PAD else 2.dp),
        // A short event is one line, centred, so its title is never cut in half.
        verticalArrangement = if (oneLine) Arrangement.Center else Arrangement.Top,
    ) {
        // Narrow: the icon sits inside the title, so the title gets the width (all of the block's
        // lines when it holds no tasks, one line above its tasks).
        if (narrow && !inline) NarrowTitle(icon, accent, title, fg, if (wrap && !compact) height else null)
        else Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Top) {
            if (icon != null) {
                TitleIcon(icon, accent)
                Spacer(Modifier.width(2.dp))
            }
            BlockTitle(
                title,
                fg,
                // Its tasks, or the time while its end is dragged, stand under one line of title.
                if (kids.isEmpty() && !compact && previewEnd == null) height else null,
                2.dp,
                if (inline) Modifier.weight(1f, fill = false) else Modifier,
            )
            // Too short for a line under the title: the tasks share the title's line.
            if (inline) kids.forEachIndexed { i, t -> chip(i, t, Modifier.weight(1f), false) }
        }
        // The hours beside the grid show the time (Wim, 2026-12-24); only a block whose end is dragged says where it lands.
        if (previewEnd != null && !narrow && !oneLine) Text(Format.range(e.start, previewEnd), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        if (!inline) {
            var at = 0
            (lay?.rows ?: emptyList()).forEach { n ->
                val row = kids.subList(at, (at + n).coerceAtMost(kids.size))
                val first = at
                if (n == 1) {
                    if (insertAt == first) InsertionLine(MaterialTheme.colorScheme.primary)
                    chip(first, row[0], Modifier.fillMaxWidth(), true)
                } else {
                    // More tasks than lines: they share the line, equally wide.
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.forEachIndexed { j, t -> chip(first + j, t, Modifier.weight(1f), false) }
                    }
                }
                at += n
            }
        }
        if (insertAt != null && insertAt >= kids.size) InsertionLine(MaterialTheme.colorScheme.primary)
        // Not focusable, so a finger can take the end handle right away (the menu then closes).
        DropdownMenu(menuOpen && selected, onDismissRequest = { menuOpen = false }, properties = PopupProperties(focusable = false)) {
            actions.forEach { a ->
                DropdownMenuItem(
                    text = { Text(stringResource(blockActionLabel(a))) },
                    onClick = {
                        menuOpen = false
                        onAction(a)
                    },
                )
            }
        }
    }
}

/** Whether Planner may change [e]'s times: a timed event in a writable calendar it organises. */
private fun canResize(e: CalEvent, model: CalendarModel): Boolean =
    !e.allDay && !e.onDevice && model.data.calendars.firstOrNull { it.id == e.calendarId }?.writable == true && e.organizerSelf

/** The text of a block-menu action, in the calendar's menu and the event's own screen. */
fun blockActionLabel(a: BlockMenu.Action): Int = when (a) {
    BlockMenu.Action.SPLIT -> R.string.menu_split
    BlockMenu.Action.FIT -> R.string.menu_fit
}

/** The space above and below a wrapped title in a narrow block. */
private val NARROW_PAD = 1.dp

/**
 * A block's title in a narrow column, in Maand's chip text: its [icon] (if any) inside the text, so
 * the title gets the width, wrapped (hyphenated where the language allows) over as many lines as fit
 * [height]. One line when [height] is null: cut off rather than ended with "…", as in Maand, so
 * as many letters as fit show (Wim, 2026-12-14: Maand showed more than Week).
 */
@Composable
private fun NarrowTitle(icon: ImageVector?, tint: Color, title: String, color: Color, height: Dp?) {
    // Tighter lines than labelSmall's 16 sp, so more of the title fits.
    val style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp, lineBreak = LineBreak.Paragraph)
    val density = LocalDensity.current
    // [height] includes the block's 1 dp margin above and below.
    val lines = if (height == null) 1 else BlockText.lines(height.value - 2f, with(density) { style.lineHeight.toDp() }.value, NARROW_PAD.value)
    val text = buildAnnotatedString {
        if (icon != null) appendInlineContent(NARROW_ICON, " ")
        append(title)
    }
    val inline = if (icon == null) emptyMap() else mapOf(
        NARROW_ICON to InlineTextContent(NARROW_ICON_SIZE) {
            Icon(icon, null, tint = tint, modifier = Modifier.fillMaxSize().padding(end = 1.dp))
        },
    )
    // A word too wide for the column is not broken letter by letter ("Ru / n"): one clipped line instead.
    val (fit, onLayout) = rememberFittingLines(text, style, lines,
        if (icon == null) emptyList() else listOf(AnnotatedString.Range(NARROW_ICON_SIZE, 0, text.length - title.length)))
    val one = fit == 1
    Text(
        text,
        color = color,
        style = style,
        maxLines = fit,
        overflow = if (one) TextOverflow.Clip else TextOverflow.Ellipsis,
        softWrap = !one,
        inlineContent = inline,
        onTextLayout = onLayout,
    )
}

private const val NARROW_ICON = "icon"
private val NARROW_ICON_SIZE = Placeholder(12.sp, 11.sp, PlaceholderVerticalAlign.TextCenter)

/**
 * Over how many of [lines] a title is shown: one when a word would be cut ([BlockText.fitting]). Worked
 * out from the title's width before it is drawn, whatever the block's height, so a zoom that changes
 * the height never shows a wrapped title for one frame and then its single line (Wim, 2026-12-28).
 * The second value takes the text's layout, to learn that width. [icons]: the room of the
 * icons inside the text.
 */
@Composable
private fun rememberFittingLines(text: AnnotatedString, style: TextStyle, lines: Int, icons: List<AnnotatedString.Range<Placeholder>> = emptyList()): Pair<Int, (TextLayoutResult) -> Unit> {
    var width by remember { mutableIntStateOf(0) }
    val onLayout = remember { { r: TextLayoutResult -> width = r.layoutInput.constraints.maxWidth } }
    if (lines <= 1) return 1 to onLayout
    val measurer = rememberTextMeasurer(0)
    val density = LocalDensity.current
    val ends = remember(text.text, style, width, density) {
        if (width <= 0) emptyList() else {
            val r = measurer.measure(text, style, constraints = Constraints(maxWidth = width), placeholders = icons, density = density)
            (0 until r.lineCount).map { r.getLineEnd(it) }
        }
    }
    return BlockText.fitting(text.text, ends, lines) to onLayout
}

/** A block's icon beside the first line of its title, as high as that line, so it stays there when the title wraps. */
@Composable
fun TitleIcon(icon: ImageVector, tint: Color, label: String? = null) {
    val line = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    Box(Modifier.height(line), contentAlignment = Alignment.Center) { Icon(icon, label, tint = tint, modifier = Modifier.size(12.dp)) }
}

/**
 * A block's title beside its icon, wrapped over as many lines as fit [height] with [pad] above and
 * below (the time no longer takes a line: Wim, 2026-12-24); one line when [height] is null. A word
 * too wide for the block isn't broken letter by letter: one line ending in "…" then.
 */
@Composable
fun BlockTitle(title: String, color: Color, height: Dp?, pad: Dp, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelMedium.copy(lineBreak = LineBreak.Paragraph)
    // [height] includes the block's 1 dp margin above and below.
    val lines = if (height == null) 1 else BlockText.lines(height.value - 2f, with(LocalDensity.current) { style.lineHeight.toDp() }.value, pad.value)
    val (fit, onLayout) = rememberFittingLines(remember(title) { AnnotatedString(title) }, style, lines)
    Text(
        title,
        color = color,
        style = style,
        maxLines = fit,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = onLayout,
        modifier = modifier,
    )
}

/** The touch area of a selected block's end handle. */
private val HANDLE = 48.dp

@Composable
private fun InsertionLine(color: Color) {
    Box(Modifier.fillMaxWidth().padding(vertical = 1.dp).height(3.dp).background(color, RoundedCornerShape(2.dp)))
}

/** A task inside an event: a chip with (when alone on its line) a handle, the task icon and its title. */
@Composable
private fun TaskChip(
    t: Task,
    modifier: Modifier,
    accent: Color,
    fg: Color,
    grip: Boolean,
    drags: Boolean,
    drag: DragController,
    hostKey: String,
    onOpenTask: (Task) -> Unit,
    narrow: Boolean = false,
    /** The task's own start in its slot, shown before its title; null when it has the slot's times. */
    ownStart: Long? = null,
) {
    Row(
        modifier.height(SLOT_ROW).clip(RoundedCornerShape(4.dp)).background(calendarTones().panel.copy(alpha = 0.7f))
            .clickable { onOpenTask(t) }
            .then(if (drags) Modifier.dragSource(drag) { DragItem.TaskItem(t, hostKey) } else Modifier)
            .padding(horizontal = if (narrow) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A small handle before the title where the row drags (slots and meetings alike), as the
        // task rows in Taken and on desktop; a chip sharing its line leaves it out for its title.
        if (grip) Icon(Icons.Rounded.DragIndicator, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(11.dp))
        // Narrow: the chip's light surface already marks a task, so the title gets the width.
        if (!narrow) {
            Icon(Icons.Outlined.TaskAlt, null, tint = accent, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(3.dp))
        }
        if (ownStart != null) {
            Text(Format.time(ownStart), color = fg.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Spacer(Modifier.width(3.dp))
        }
        Text(t.title, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TaskBlock(t: Task, color: Color, drag: DragController, modifier: Modifier, grab: (Offset) -> Double, grabDay: (Offset) -> Long, oneLine: Boolean = false, narrow: Boolean = false, height: Dp = 0.dp, onOpen: () -> Unit) {
    val surface = calendarTones().panel
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    // A task with no end is [oneLine] high.
    if (narrow) {
        // A narrow column: the title alone, wrapped over the block; its border already says it is a task ([ItemMark]).
        Box(
            modifier.plannedLook(color, surface, shape)
                .clickable(onClick = onOpen)
                .dragSource(drag, grab, grabDay) { DragItem.TaskItem(t, null) }
                .padding(horizontal = 2.dp, vertical = if (oneLine) 0.dp else NARROW_PAD),
            contentAlignment = if (oneLine) Alignment.CenterStart else Alignment.TopStart,
        ) {
            NarrowTitle(null, blockAccent(color), t.title, MaterialTheme.colorScheme.onSurface, if (oneLine) null else height)
        }
        return
    }
    Row(
        modifier.plannedLook(color, surface, shape)
            .clickable(onClick = onOpen)
            .dragSource(drag, grab, grabDay) { DragItem.TaskItem(t, null) }
            .padding(horizontal = 4.dp, vertical = if (oneLine) 0.dp else 2.dp),
        verticalAlignment = if (oneLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        TitleIcon(Icons.Outlined.TaskAlt, blockAccent(color), stringResource(R.string.kind_task))
        Spacer(Modifier.width(4.dp))
        BlockTitle(t.title, MaterialTheme.colorScheme.onSurface, if (oneLine) null else height, 2.dp)
    }
}
