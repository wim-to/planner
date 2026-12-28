package to.wim.planner.ui.calendar

import to.wim.planner.data.model.CalMoment
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import to.wim.planner.data.model.WidgetData
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.rememberBuzz
import to.wim.planner.ui.drag.DragDwell
import to.wim.planner.ui.drag.DragHold
import to.wim.planner.viewmodel.CalendarStage
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.ui.Format
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.readableOn
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/**
 * One item in a month cell: a 14 dp chip, as low as Google Calendar's, so a day shows as many items as
 * can be read (Wim, 2026-12-24). It grows with the text size, so a line is never cut in half.
 */
private val MONTH_CHIP: Dp @Composable get() = textHeight(14.dp)

/** The space under a chip. */
private val MONTH_CHIP_GAP = 1.dp

/** The day number's pill. */
private val MONTH_NUMBER = 22.dp

/** The top of a day tile: 2 dp, the day number and 2 dp under it. */
private val MONTH_HEAD = MONTH_NUMBER + 4.dp

/** Space around each day tile. */
private val MONTH_GAP = 1.dp

/**
 * The full month of a wide screen (Wim, 2026-12-05 and 2026-12-28): five weeks filling the calendar, each day
 * with its date and as many items (events, time slots, planned tasks) as fit, each a chip in its colour; an
 * item on several days is one bar across them. When not all fit, the last line says "+N". The weeks scroll up
 * and down without end (Wim, 2026-12-24); the title ([onMonth]) follows the month in the middle, the chosen
 * day stays. A tap on a day, "+N" or the arrow before the week ([WeekToggle]) opens its week, a tap on an item
 * opens the item; holding a day (on an item too) starts a new item for that whole day (Wim, 2026-12-11).
 * Items don't move in the month (Wim, 2026-12-11), but what is dragged from the tasks can be dropped on a day,
 * or held on one or on the arrow until its week opens. The day line ([DayLine], Wim 2026-12-09) shows as icons
 * beside the number, without the working location (it is on almost every day); no names, so they take no line.
 */
@Composable
fun MonthView(
    /** A day of the month to show. */
    anchor: LocalDate,
    chosen: LocalDate,
    scroll: MonthScroll,
    model: CalendarModel,
    drag: DragController,
    /** Opens the week of this day. */
    onOpenDay: (LocalDate) -> Unit,
    onOpenItem: (Any) -> Unit,
    onCreateDay: (LocalDate) -> Unit,
    onMonth: (LocalDate) -> Unit,
    /** Counts the times the month must go to [anchor]'s, also when it is there already. */
    jump: Int,
    /** False while the calendar is on its way to the week: the weeks stay where they are. */
    active: Boolean,
    /** Whether today's week is on screen, so Vandaag shows only while it is not. */
    onTodayShown: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    DenseText(true) {
    val today = java.time.Instant.ofEpochMilli(model.now).atZone(model.zone).toLocalDate()
    val weekStart = model.settings.weekStart
    val month = YearMonth.from(anchor)
    // Where the weeks are on screen, for a task dragged from the task list.
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val list = scroll.list
    val open by rememberUpdatedState(onOpenDay)
    val openItem by rememberUpdatedState(onOpenItem)
    val create by rememberUpdatedState(onCreateDay)
    val gutterPx = with(LocalDensity.current) { WIDE_GUTTER.toPx() }
    // The day of a week its arrow opens: the chosen one, else today, else its first.
    val dayOf by rememberUpdatedState { week: List<LocalDate> -> chosen.takeIf { it in week } ?: today.takeIf { it in week } ?: week.first() }
    scroll.headPx = with(LocalDensity.current) { NAMES_HEIGHT.roundToPx() }
    Column(modifier) {
        WeekdayNames(weekStart, today, Modifier.padding(start = WIDE_GUTTER))
        // One measurement for the month (one BoxWithConstraints rather than one per day, which is
        // costly to compose): how high a week is and how many item lines fit under a day number.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds().onGloballyPositioned { area[0] = it }) {
            val chipH = MONTH_CHIP
            val weekH = MonthGrid.weekHeight(maxHeight, MonthGrid.WEEKS, chipH)
            val fit = MonthGrid.linesThatFit(weekH, 1, chipH)
            val colW = (maxWidth - WIDE_GUTTER) / 7
            val weekPx = with(LocalDensity.current) { weekH.roundToPx() }
            val areaPx = constraints.maxHeight
            scroll.weekPx = weekPx

            // Another month chosen from outside (Vandaag, the arrows, another view) goes there before the
            // weeks are laid out; the month's own scrolling coming back as the new anchor doesn't. Back from a
            // week the month is where it was left, unless the chosen day isn't in sight there.
            var opened by remember { mutableStateOf(false) }
            DisposableEffect(anchor, jump, active) {
                val chosenWeek = MonthGrid.indexOf(chosen, weekStart)
                val hidden = active && !opened && anchor == chosen && !MonthGrid.inSight(chosenWeek, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, weekPx, areaPx)
                opened = active
                if (active && (scroll.follow.jumps(anchor, jump) || hidden)) {
                    val rows = MonthGrid.fullWeeks(areaPx, weekPx).coerceAtLeast(1)
                    val at = MonthGrid.topWeek(anchor, today, weekStart, rows).let { if (hidden) CalendarStage.smallMonthTop(it, chosenWeek, rows) else it }
                    scroll.follow.jumped(anchor, at)
                    list.requestScrollToItem(at)
                }
                onDispose {}
            }
            val reportMonth by rememberUpdatedState(onMonth)
            val now by rememberUpdatedState(today)
            val still by rememberUpdatedState(active)
            LaunchedEffect(scroll, weekStart, weekPx, areaPx) {
                snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (index, offset) ->
                    // Still rolling on while another stage comes in: that one's month counts.
                    if (!still) return@collect
                    val middle = MonthGrid.weekAt(index, offset, areaPx / 2f, weekPx)
                    scroll.follow.scrolled(index, offset, MonthGrid.monthOf(middle, weekStart), now)?.let { reportMonth(it) }
                }
            }
            val todayWeek = MonthGrid.indexOf(today, weekStart)
            val todayShown by remember(todayWeek, weekPx, areaPx) {
                derivedStateOf { MonthGrid.inSight(todayWeek, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, weekPx, areaPx) }
            }
            val reportToday by rememberUpdatedState(onTodayShown)
            LaunchedEffect(todayShown) { reportToday(todayShown) }

            DisposableEffect(drag, weekStart, weekPx, active) {
                // Under the week it takes nothing.
                if (!active) return@DisposableEffect onDispose { }
                // The week under a point, and its day (null: before the days, on the arrow).
                fun at(p: Offset): Pair<Int, LocalDate?>? {
                    val c = area[0]?.takeIf { it.isAttached && it.boundsInWindow().contains(p) } ?: return null
                    val local = c.windowToLocal(p)
                    val week = MonthGrid.weekAt(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, local.y, weekPx)
                    return week to if (local.x < gutterPx) null else MonthGrid.week(week, weekStart)[MonthGrid.column(local.x - gutterPx, c.size.width - gutterPx)]
                }
                val hold = { p: Offset ->
                    at(p)?.let { (week, day) ->
                        if (day == null) DragHold(weekKey(week), DragDwell.ARROW) { open(dayOf(MonthGrid.week(week, weekStart))) }
                        else DragHold("day:$day", DragDwell.DAY) { open(day) }
                    }
                }
                drag.register("month") { p -> at(p)?.second?.let { DropHit.Day(drag.dropDay(it)) } }
                drag.registerHold("month", hold)
                onDispose {
                    drag.unregister("month")
                    drag.unregisterHold("month", hold)
                }
            }
            val hovered = (drag.hit as? DropHit.Day)?.day
            val load = rememberDayLoad(model)
            LazyColumn(Modifier.fillMaxSize(), state = list) {
                items(MonthGrid.COUNT) { i ->
                    val week = remember(i, weekStart) { MonthGrid.week(i, weekStart) }
                    Row(Modifier.fillMaxWidth().height(weekH)) {
                        WeekToggle(
                            WidgetData.weekNumber(week.first(), weekStart), open = false, held = if (drag.heldOn == weekKey(i)) drag.heldFor else 0f,
                            onClick = { open(dayOf(week)) }, modifier = Modifier.width(WIDE_GUTTER).fillMaxHeight(),
                        )
                        MonthWeek(
                            week, month, today, load, model, drag, hovered, fit, chipH, colW,
                            onOpen = { open(it) }, onOpenItem = { openItem(it) }, onCreate = { create(it) }, modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
    }
}

/** The key of a week's arrow for what is held on it ([DragController.heldOn]). */
private fun weekKey(index: Int) = "week:$index"

/** One week of the month: its day tiles with the bars and chips over them. */
@Composable
private fun MonthWeek(
    week: List<LocalDate>,
    month: YearMonth,
    today: LocalDate,
    load: (LocalDate) -> Int,
    model: CalendarModel,
    drag: DragController,
    hovered: LocalDate?,
    fit: Int,
    chipH: Dp,
    colW: Dp,
    onOpen: (LocalDate) -> Unit,
    onOpenItem: (Any) -> Unit,
    onCreate: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val buzz = rememberBuzz()
    val lineH = chipH + MONTH_CHIP_GAP
    // Worked out once per change, not on every recomposition.
    // Keyed on viewSettings, not settings: the calendar filter's calendars (this device, #171) are in
    // it, so switching one off redraws the month at once (Wim, 2026-12-07).
    val agendas = remember(week, model.data.calendars, model.data.events, model.data.tasks, model.state.membership, model.viewSettings, model.zone, today) {
        val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
        Agenda.days(week, input, model.state.membership, model.viewSettings, model.zone, today)
    }
    // What the chips show: everything not on the day line (its items are icons beside the number).
    // Planned routine moments come after a day's items (Windows: MonthCell).
    val layout = remember(agendas, model.routines, model.routineLogs, model.data.rangeFrom, model.data.rangeTo, fit) {
        val chips: List<List<Any>> = week.map { d -> Agenda.unlabelled(agendas[d].orEmpty()) + (if (model.eventsLoaded(d)) model.routineMoments(d) else emptyList()) }
        MonthLayout.week(chips, fit) { (it as? AgendaItem)?.barKey ?: (it as CalMoment).id }
    }
    val linePx = with(LocalDensity.current) { lineH.toPx() }
    val headPx = with(LocalDensity.current) { (MONTH_GAP + MONTH_HEAD).toPx() }
    // A tap opens the item under it, else the week; holding a day, on an item too, starts a new item on it.
    Box(
        modifier.pointerInput(week, layout) {
            detectTapGestures(
                onLongPress = { p ->
                    buzz(Buzz.LIFT)
                    onCreate(week[MonthGrid.column(p.x, size.width.toFloat())])
                },
                onTap = { p ->
                    val col = MonthGrid.column(p.x, size.width.toFloat())
                    val item = layout.barAt(col, floor((p.y - headPx) / linePx).toInt())
                    if (item != null) onOpenItem(item) else onOpen(week[col])
                },
            )
        },
    ) {
        Row(Modifier.fillMaxSize()) {
            week.forEach { d ->
                val labels = agendas[d].orEmpty().filter { it.label != null && it.label != DayLabels.Kind.LOCATION && it.event != null }
                    .map { model.lineLabel(it.event!!, it.label!!) }
                DayTile(
                    d, inMonth = YearMonth.from(d) == month, isToday = d == today, planned = load(d), past = d < today, hovered = d == hovered, labels = labels, rank = model.labelRank,
                    onOpenEvent = { onOpen(d) },
                    dragging = drag.dragging, primary = primary, onOpen = { onOpen(d) }, onCreate = { onCreate(d) },
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            }
        }
        layout.bars.forEach { bar ->
            val place = Modifier.offset(x = colW * bar.first + MONTH_GAP + 1.dp, y = MONTH_GAP + MONTH_HEAD + lineH * bar.line)
                .width(colW * (bar.last - bar.first + 1) - MONTH_GAP * 2 - 2.dp)
            when (val item = bar.item) {
                is AgendaItem -> MonthChip(item, model, place.height(chipH).semantics(mergeDescendants = true) { role = Role.Button; onClick { onOpenItem(item); true } })
                is CalMoment -> RoutineChip(item, drag, place.height(chipH), month = true)
            }
        }
        layout.hidden.forEachIndexed { col, n ->
            if (n > 0) {
                Text(
                    pluralStringResource(R.plurals.month_more, n, n),
                    style = monthText(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.offset(x = colW * col + MONTH_GAP + 4.dp, y = MONTH_GAP + MONTH_HEAD + lineH * layout.moreLine[col])
                        .width(colW - MONTH_GAP * 2 - 6.dp).height(chipH),
                )
            }
        }
    }
}

/** A day of the month: the pill with its number, and the room for its items under it. */
@Composable
private fun DayTile(
    d: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    planned: Int,
    past: Boolean,
    hovered: Boolean,
    labels: List<LineLabel>,
    rank: (String) -> Int,
    onOpenEvent: (to.wim.planner.data.model.CalEvent) -> Unit,
    dragging: Boolean,
    primary: Color,
    onOpen: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier,
) {
    val newLabel = stringResource(R.string.action_new)
    val shape = RoundedCornerShape(8.dp)
    val label = dateLabel(d, planned)
    Column(
        modifier.background(weekendFill(d)).padding(MONTH_GAP)
            .clip(shape)
            .background(if (hovered) primary.copy(alpha = 0.16f) else Color.Transparent)
            .then(
                when {
                    hovered -> Modifier.border(2.dp, primary, shape)
                    dragging -> Modifier.border(1.dp, primary.copy(alpha = 0.35f), shape)
                    else -> Modifier
                },
            )
            // The grid's own tap and hold open the day and start a new item; this is for screen readers.
            .semantics {
                contentDescription = label
                onClick { onOpen(); true }
                onLongClick(newLabel) { onCreate(); true }
            }
            .padding(top = 2.dp),
    ) {
        // The first of a month says which one it is, where the icons of the day line leave room for it.
        val text = if (d.dayOfMonth == 1 && labels.isEmpty()) Format.dayMonth(d) else d.dayOfMonth.toString()
        DateTile(
            text, filled = isToday, ring = false, CircleShape, MaterialTheme.typography.labelMedium,
            Modifier.fillMaxWidth().padding(horizontal = 1.dp).height(MONTH_NUMBER), other = !inMonth,
            // Two places with icons as small as the digits, and the dot when there are more (Wim, 2026-12-12).
            beside = if (labels.isEmpty()) null else ({
                val shown = if (isToday) MaterialTheme.colorScheme.onPrimary.let { on -> labels.map { it.copy(color = on) } } else labels
                DayLine(shown, iconsOnly = true, rank = rank, max = 2, small = true, center = false, past = past, onOpenEvent = onOpenEvent, onOpenDay = onOpen, modifier = Modifier.weight(1f).clipToBounds())
            }),
        )
    }
}

/** The names of the days over the weeks. */
@Composable
private fun WeekdayNames(weekStart: Int, today: LocalDate, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(NAMES_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        MonthGrid.week(0, weekStart).forEach { d -> WeekdayName(d, today, Modifier.weight(1f)) }
    }
}

/**
 * The small month of a phone (Wim, 2026-12-28): [rows] weeks of [row] high. A day has its number, a thin line
 * for what lasts several days and a small block per item, outlined for what is planned ([ScheduleWeeks.small]).
 * A tap chooses a day: the list goes there; holding one starts an item for that whole day. It scrolls through the
 * weeks without end; the chosen day stays. A task dropped on a day gets the first free time there; held on a
 * day ([onHoldDay]) it brings the hours of that day.
 */
@Composable
fun SmallMonth(
    /** A day of the month to show. */
    anchor: LocalDate,
    chosen: LocalDate,
    rows: Int,
    row: Dp,
    model: CalendarModel,
    drag: DragController,
    onPickDay: (LocalDate) -> Unit,
    onHoldDay: (LocalDate) -> Unit,
    onCreateDay: (LocalDate) -> Unit,
    onMonth: (LocalDate) -> Unit,
    /** Counts the taps on Vandaag. */
    toToday: Int,
    modifier: Modifier = Modifier,
) {
    val today = Dates.dayOf(model.now, model.zone)
    val weekStart = model.settings.weekStart
    val list = rememberLazyListState()
    val follow = remember { MonthFollow(toToday) }
    val load = rememberDayLoad(model)
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val rowPx = with(LocalDensity.current) { row.roundToPx() }
    val areaPx = rowPx * rows
    val chosenWeek = MonthGrid.indexOf(chosen, weekStart)
    val seen = remember { arrayOf<LocalDate?>(null) }
    DisposableEffect(anchor, chosen, toToday, rows) {
        // Another month, or a chosen day (the list was scrolled on to it) under the edge.
        val hidden = chosen != seen[0] && anchor == chosen && !MonthGrid.inSight(chosenWeek, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, rowPx, areaPx)
        seen[0] = chosen
        if (follow.jumps(anchor, toToday) || hidden) {
            // Today's week on the second row, unless the day it goes to would fall outside it.
            val at = CalendarStage.smallMonthTop(MonthGrid.topWeek(anchor, today, weekStart, rows), MonthGrid.indexOf(anchor, weekStart), rows)
            follow.jumped(anchor, at)
            list.requestScrollToItem(at)
        }
        onDispose {}
    }
    val reportMonth by rememberUpdatedState(onMonth)
    val now by rememberUpdatedState(today)
    LaunchedEffect(list, weekStart, rowPx, areaPx) {
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (index, offset) ->
            val middle = MonthGrid.weekAt(index, offset, areaPx / 2f, rowPx)
            follow.scrolled(index, offset, MonthGrid.monthOf(middle, weekStart), now)?.let { reportMonth(it) }
        }
    }
    val holdDay by rememberUpdatedState(onHoldDay)
    DisposableEffect(drag, weekStart, rowPx) {
        fun at(p: Offset): LocalDate? {
            val c = area[0]?.takeIf { it.isAttached && it.boundsInWindow().contains(p) } ?: return null
            val local = c.windowToLocal(p)
            val week = MonthGrid.weekAt(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, local.y, rowPx)
            return MonthGrid.week(week, weekStart)[MonthGrid.column(local.x, c.size.width.toFloat())]
        }
        val hold = { p: Offset -> at(p)?.let { day -> DragHold("day:$day", DragDwell.PHONE) { holdDay(day) } } }
        drag.register("month") { p -> at(p)?.let { DropHit.Day(drag.dropDay(it)) } }
        drag.registerHold("month", hold)
        onDispose {
            drag.unregister("month")
            drag.unregisterHold("month", hold)
        }
    }
    val hovered = (drag.hit as? DropHit.Day)?.day
    val month = YearMonth.from(anchor)
    DenseText(true) {
        Column(modifier.padding(horizontal = 8.dp)) {
            WeekdayNames(weekStart, today)
            LazyColumn(
                Modifier.fillMaxWidth().height(row * rows).onGloballyPositioned { area[0] = it }, state = list,
                flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
            ) {
                items(MonthGrid.COUNT) { i ->
                    SmallWeek(remember(i, weekStart) { MonthGrid.week(i, weekStart) }, month, today, chosen, hovered, load, model, onPickDay, onCreateDay, Modifier.fillMaxWidth().height(row))
                }
            }
        }
    }
}

/** The day number in the small month, the thin lines under it, and the blocks under those. */
private val SMALL_NUMBER = 22.dp
private val SMALL_LINE = 4.dp
private val SMALL_BLOCK_W = 7.dp
private val SMALL_BLOCK_H = 5.dp
private val SMALL_GAP_BLOCK = 2.dp
private const val SMALL_IN_ROW = 4

/** One week of the small month. */
@Composable
private fun SmallWeek(
    week: List<LocalDate>,
    month: YearMonth,
    today: LocalDate,
    chosen: LocalDate,
    hovered: LocalDate?,
    load: (LocalDate) -> Int,
    model: CalendarModel,
    onPickDay: (LocalDate) -> Unit,
    onCreateDay: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val small = remember(week, model.content, model.viewSettings, today) {
        val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
        val agendas = Agenda.days(week.filter(model::eventsLoaded), input, model.state.membership, model.viewSettings, model.zone, today)
        ScheduleWeeks.small(week.map { agendas[it].orEmpty() }, week.map { if (model.eventsLoaded(it)) model.routineMoments(it) else emptyList() }, model.zone, model::momentStart)
    }
    val neutral = MaterialTheme.colorScheme.outline
    val blocks = small.blocks.map { day ->
        day.map { b ->
            when (b) {
                is AgendaItem -> hexColor(if (b.label != null) b.labelColor else b.color) to (b.task != null)
                else -> (routineCatColor((b as CalMoment).routine) ?: neutral) to true
            }
        }
    }
    val lines = small.lines.map { it to hexColor(it.item.labelColor ?: it.item.color) }
    val buzz = rememberBuzz()
    val newLabel = stringResource(R.string.action_new)
    val ground = MaterialTheme.colorScheme.surfaceContainer
    val number = SMALL_NUMBER * LocalDensity.current.fontScale
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (chosen in week) ground else Color.Transparent).drawBehind {
            val day = size.width / 7
            val under = (number + 5.dp).toPx()
            lines.forEach { (l, color) ->
                drawRoundRect(
                    color.copy(alpha = 0.42f), Offset(day * l.first + 6.dp.toPx(), under + SMALL_LINE.toPx() * l.line),
                    Size(day * (l.last - l.first + 1) - 12.dp.toPx(), 2.dp.toPx()), CornerRadius(1.dp.toPx()),
                )
            }
            val w = SMALL_BLOCK_W.toPx()
            val h = SMALL_BLOCK_H.toPx()
            val gap = SMALL_GAP_BLOCK.toPx()
            blocks.forEachIndexed { col, own ->
                // Under the lines of its own day.
                val top = under + SMALL_LINE.toPx() * (small.lines.filter { col in it.first..it.last }.maxOfOrNull { it.line + 1 } ?: 0)
                own.chunked(SMALL_IN_ROW).forEachIndexed { r, line ->
                    val left = day * col + (day - line.size * w - (line.size - 1) * gap) / 2
                    line.forEachIndexed { i, (color, outlined) ->
                        val at = Offset(left + i * (w + gap), top + r * (h + gap))
                        val round = CornerRadius(1.5.dp.toPx())
                        if (outlined) 1.dp.toPx().let { b -> drawRoundRect(color, at + Offset(b / 2, b / 2), Size(w - b, h - b), round, style = Stroke(b)) }
                        else drawRoundRect(color, at, Size(w, h), round)
                    }
                }
            }
        },
    ) {
        week.forEach { d ->
            val label = dateLabel(d, load(d))
            Box(
                Modifier.weight(1f).fillMaxHeight().background(weekendFill(d))
                    .combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = newLabel,
                        onLongClick = { buzz(Buzz.LIFT); onCreateDay(d) },
                    ) { onPickDay(d) }
                    .semantics { contentDescription = label; selected = d == chosen }
                    .padding(top = 2.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                DateTile(
                    d.dayOfMonth.toString(), filled = d == chosen, ring = d == today, CircleShape, MaterialTheme.typography.titleSmall,
                    Modifier.width(34.dp).height(number), other = YearMonth.from(d) != month, hovered = d == hovered,
                )
            }
        }
    }
}

/** The text of a month chip: 11sp on a 14sp line, as high as the chip. */
@Composable
internal fun monthText(): TextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp)

/**
 * One item in the month: an event or time slot on a chip filled with its colour (as Google
 * Calendar), a time slot with the slot icon in front (Wim, 2026-12-09). A planned task is outlined
 * with a check icon, as in the week ([plannedLook], Wim, 2026-12-18).
 */
@Composable
private fun MonthChip(a: AgendaItem, model: CalendarModel, modifier: Modifier) {
    val color = hexColor(a.color)
    // A past event fades as in the other views (issue #229; Wim, 2026-12-09); an open task never does.
    val past = Agenda.past(a, model.now, model.zone)
    val fill = pastColor(color, past)
    val task = a.task != null
    val shape = RoundedCornerShape(4.dp)
    val text = when {
        past -> pastText(true)
        task -> MaterialTheme.colorScheme.onSurface
        else -> readableOn(fill)
    }
    val look = if (task) Modifier.plannedLook(fill, MaterialTheme.colorScheme.surfaceContainerLowest, shape) else Modifier.clip(shape).background(fill)
    Row(
        modifier.then(look)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (a.overdue) {
            // Planned before today and not done (Wim, 2026-12-08): a dot in the error colour stands
            // where the check icon is (the chip is too small for the old date).
            Box(Modifier.size(9.dp).border(1.dp, text, CircleShape).padding(1.dp).background(MaterialTheme.colorScheme.error, CircleShape))
            Spacer(Modifier.width(3.dp))
        } else if (task) {
            Icon(Icons.Outlined.CheckCircleOutline, null, tint = if (past) text else blockAccent(fill), modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(2.dp))
        } else if (a.slot) {
            Icon(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.kind_slot), tint = text, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(2.dp))
        }
        Text(
            shownTitle(a.event, a.title),
            style = monthText(),
            fontWeight = FontWeight.Medium,
            color = text,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
        )
    }
}

/** The weeks of Maand, one after the other, and what fits a cell (plain, so it is unit tested). */
object MonthGrid {
    /**
     * How many item lines fit in a day tile when the weeks get [height] together: the tile less its
     * margin (1 dp around) and its top (the day number with 2 dp above and below); each line is a
     * [chip] high chip and a gap, and the last line needs no gap.
     */
    fun linesThatFit(height: Dp, weeks: Int, chip: Dp): Int {
        if (weeks <= 0) return 0
        val content = height / weeks - MONTH_GAP * 2 - MONTH_HEAD
        return ((content + MONTH_CHIP_GAP) / (chip + MONTH_CHIP_GAP)).toInt().coerceAtLeast(0)
    }

    /** A week's height when the weeks share [height]: at least enough for the day number and two lines. */
    fun weekHeight(height: Dp, weeks: Int, chip: Dp): Dp =
        maxOf(height / weeks.coerceAtLeast(1), MONTH_GAP * 2 + MONTH_HEAD + (chip + MONTH_CHIP_GAP) * 2)

    /** How many weeks fill the screen: most months have five. */
    const val WEEKS = 5

    /** How many weeks the list holds, from the first week of 1970: nearly two hundred years. */
    const val COUNT = 10_000

    private fun firstWeek(weekStart: Int): LocalDate = Dates.weekStartOf(LocalDate.of(1970, 1, 1), weekStart)

    /** The place in the list of the week that holds [day]. */
    fun indexOf(day: LocalDate, weekStart: Int): Int =
        ChronoUnit.WEEKS.between(firstWeek(weekStart), Dates.weekStartOf(day, weekStart)).toInt().coerceIn(0, COUNT - 1)

    /** The seven days of week [index]. */
    fun week(index: Int, weekStart: Int): List<LocalDate> =
        firstWeek(weekStart).plusWeeks(index.toLong()).let { first -> (0L until 7L).map(first::plusDays) }

    /** The month week [index] counts for: the one of its last day, so the week with the 1st starts a month. */
    fun monthOf(index: Int, weekStart: Int): YearMonth = YearMonth.from(week(index, weekStart).last())

    /**
     * The week at the top when Maand goes to the month of [anchor]: the one with the 1st. In today's month
     * it is the week before today's, so today is always on the second row (Wim, 2026-12-27). Only when
     * fewer than three [visible] weeks fit (a phone on its side) today's own week is at the top: the
     * second row would lie under "+" and the timer bar there.
     */
    fun topWeek(anchor: LocalDate, today: LocalDate, weekStart: Int, visible: Int): Int {
        if (YearMonth.from(anchor) != YearMonth.from(today)) return indexOf(anchor.withDayOfMonth(1), weekStart)
        return (indexOf(today, weekStart) - if (visible > 2) 1 else 0).coerceAtLeast(0)
    }

    /** How many whole weeks a screen of [height] pixels shows; a week rounded up to a whole pixel still counts. */
    fun fullWeeks(height: Int, weekPx: Int): Int = (height + WEEKS) / weekPx.coerceAtLeast(1)

    /** The week [y] pixels down the screen, with week [index] at the top scrolled [offset] pixels away. */
    fun weekAt(index: Int, offset: Int, y: Float, weekPx: Int): Int =
        (index + floor((offset + y) / weekPx.coerceAtLeast(1)).toInt()).coerceIn(0, COUNT - 1)

    /** Whether at least half of week [week] is on a screen of [height] pixels. */
    fun inSight(week: Int, index: Int, offset: Int, weekPx: Int, height: Int): Boolean {
        val middle = (week - index) * weekPx - offset + weekPx / 2
        return middle in 0..height
    }

    /** The day of the week (0 to 6) under [x] on a week [width] wide. */
    fun column(x: Float, width: Float, days: Int = 7): Int = if (width <= 0f) 0 else (x / (width / days)).toInt().coerceIn(0, days - 1)
}
