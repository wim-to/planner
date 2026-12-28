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
import androidx.compose.ui.semantics.selected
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
 * The full month (Wim, 2026-12-05 and 2026-12-28): five weeks filling the area down to the handle, each
 * day a pill with its date, tinted by its planned hours ([DateTile]), and under it as many items (events,
 * time slots, planned tasks) as fit, each a chip in its colour; an item on several days is one bar across
 * them. When not all fit, the last line says "+N". The weeks scroll up and down without end (Wim,
 * 2026-12-24); the title ([onMonth]) follows the month in the middle, the chosen day stays. A tap on a day
 * opens it in the list; holding a day (on an item too) starts a new item for that whole day (Wim,
 * 2026-12-11). Items don't move in the month (Wim, 2026-12-11).
 * The day line ([DayLine], Wim 2026-12-09) shows as icons beside the number, without the working
 * location (it is on almost every day); no names, so they take no line (Wim, 2026-12-09).
 */
@Composable
fun MonthView(
    /** A day of the month to show. */
    anchor: LocalDate,
    chosen: LocalDate,
    scroll: MonthScroll,
    model: CalendarModel,
    drag: DragController,
    onOpenDay: (LocalDate) -> Unit,
    onCreateDay: (LocalDate) -> Unit,
    onMonth: (LocalDate) -> Unit,
    /** Counts the times the month must go to [anchor]'s, also when it is there already. */
    jump: Int,
    /** False while the calendar is on its way to another stage: the weeks stay where they are. */
    active: Boolean,
    /** Whether today's week is on screen, so Vandaag shows only while it is not. */
    onTodayShown: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    DenseText(true) {
    val today = java.time.Instant.ofEpochMilli(model.now).atZone(model.zone).toLocalDate()
    val weekStart = model.settings.weekStart
    val month = YearMonth.from(anchor)
    // Where the weeks are on screen, for a task dragged from the task list: dropped on a day it is
    // planned on it for the whole day.
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val list = scroll.list
    val open by rememberUpdatedState(onOpenDay)
    val create by rememberUpdatedState(onCreateDay)
    Column(modifier.padding(horizontal = 4.dp)) {
        WeekdayNames(weekStart, today)
        // One measurement for the month (one BoxWithConstraints rather than one per day, which is
        // costly to compose): how high a week is and how many item lines fit under a day number.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds().onGloballyPositioned { area[0] = it }) {
            val chipH = MONTH_CHIP
            val weekH = MonthGrid.weekHeight(maxHeight, MonthGrid.WEEKS, chipH)
            val fit = MonthGrid.linesThatFit(weekH, 1, chipH)
            val colW = maxWidth / 7
            val weekPx = with(LocalDensity.current) { weekH.roundToPx() }
            val areaPx = constraints.maxHeight

            // Another month chosen from outside (Vandaag, the arrows, another view) goes there before the
            // weeks are laid out; the month's own scrolling coming back as the new anchor doesn't.
            DisposableEffect(anchor, jump, active) {
                if (active && scroll.follow.jumps(anchor, jump)) {
                    val at = MonthGrid.topWeek(anchor, today, weekStart, MonthGrid.fullWeeks(areaPx, weekPx))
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

            DisposableEffect(drag, weekStart, weekPx) {
                drag.register("month") { p ->
                    val c = area[0]?.takeIf { it.isAttached && it.boundsInWindow().contains(p) } ?: return@register null
                    val local = c.windowToLocal(p)
                    val week = MonthGrid.weekAt(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, local.y, weekPx)
                    DropHit.AllDay(drag.dropDay(MonthGrid.week(week, weekStart)[MonthGrid.column(local.x, c.size.width.toFloat())]))
                }
                onDispose { drag.unregister("month") }
            }
            val hovered = (drag.hit as? DropHit.AllDay)?.day
            val load = rememberDayLoad(model)
            LazyColumn(Modifier.fillMaxSize(), state = list) {
                items(MonthGrid.COUNT) { i ->
                    MonthWeek(
                        remember(i, weekStart) { MonthGrid.week(i, weekStart) }, month, today, chosen, load, model, drag, hovered, fit, chipH, colW,
                        onOpen = { open(it) }, onCreate = { create(it) }, modifier = Modifier.fillMaxWidth().height(weekH),
                    )
                }
            }
        }
    }
    }
}

/** One week of the month: its day tiles with the bars and chips over them. */
@Composable
private fun MonthWeek(
    week: List<LocalDate>,
    month: YearMonth,
    today: LocalDate,
    chosen: LocalDate,
    load: (LocalDate) -> Int,
    model: CalendarModel,
    drag: DragController,
    hovered: LocalDate?,
    fit: Int,
    chipH: Dp,
    colW: Dp,
    onOpen: (LocalDate) -> Unit,
    onCreate: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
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
    // A tap anywhere opens the day under it; holding a day starts a new item on it.
    Box(
        modifier.pointerInput(week) {
            detectTapGestures(
                onLongPress = { p ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCreate(week[MonthGrid.column(p.x, size.width.toFloat())])
                },
                onTap = { p -> onOpen(week[MonthGrid.column(p.x, size.width.toFloat())]) },
            )
        },
    ) {
        Row(Modifier.fillMaxSize()) {
            week.forEach { d ->
                val labels = agendas[d].orEmpty().filter { it.label != null && it.label != DayLabels.Kind.LOCATION && it.event != null }
                    .map { model.lineLabel(it.event!!, it.label!!) }
                DayTile(
                    d, inMonth = YearMonth.from(d) == month, isToday = d == today, chosen = d == chosen, planned = load(d), past = d < today, hovered = d == hovered, labels = labels, rank = model.labelRank,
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
                is AgendaItem -> MonthChip(item, model, place.height(chipH))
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
    chosen: Boolean,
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
        modifier.padding(MONTH_GAP)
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
                selected = chosen
                onClick { onOpen(); true }
                onLongClick(newLabel) { onCreate(); true }
            }
            .padding(top = 2.dp),
    ) {
        // The first of a month says which one it is, where the icons of the day line leave room for it.
        val text = if (d.dayOfMonth == 1 && labels.isEmpty()) Format.dayMonth(d) else d.dayOfMonth.toString()
        DateTile(
            text, CalendarStage.tint(planned), chosen, isToday, CircleShape, MaterialTheme.typography.labelMedium,
            Modifier.fillMaxWidth().padding(horizontal = 1.dp).height(MONTH_NUMBER), other = !inMonth,
            // Two places with icons as small as the digits, and the dot when there are more (Wim, 2026-12-12).
            beside = if (labels.isEmpty()) null else ({
                val shown = if (chosen) MaterialTheme.colorScheme.onPrimary.let { on -> labels.map { it.copy(color = on) } } else labels
                DayLine(shown, iconsOnly = true, rank = rank, max = 2, small = true, center = false, past = past && !chosen, onOpenEvent = onOpenEvent, onOpenDay = onOpen, modifier = Modifier.weight(1f).clipToBounds())
            }),
        )
    }
}

/** The names of the days over the weeks. */
@Composable
private fun WeekdayNames(weekStart: Int, today: LocalDate) {
    Row(Modifier.fillMaxWidth().height(NAMES_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        MonthGrid.week(0, weekStart).forEach { d -> WeekdayName(d, today, Modifier.weight(1f)) }
    }
}

/**
 * The small month (Wim, 2026-12-28): only the dates, tinted by their planned hours, [rows] weeks of [row]
 * high. A tap chooses a day; the chosen one tapped again opens the week. It scrolls through the weeks as the
 * full month does; the chosen day stays. A task dropped on a day is planned for that whole day.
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
    onOpenDay: (LocalDate) -> Unit,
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
            val at = CalendarStage.smallMonthTop(MonthGrid.indexOf(anchor.withDayOfMonth(1), weekStart), MonthGrid.indexOf(anchor, weekStart), rows)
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
    DisposableEffect(drag, weekStart, rowPx) {
        drag.register("month") { p ->
            val c = area[0]?.takeIf { it.isAttached && it.boundsInWindow().contains(p) } ?: return@register null
            val local = c.windowToLocal(p)
            val week = MonthGrid.weekAt(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, local.y, rowPx)
            DropHit.AllDay(drag.dropDay(MonthGrid.week(week, weekStart)[MonthGrid.column(local.x, c.size.width.toFloat())]))
        }
        onDispose { drag.unregister("month") }
    }
    val hovered = (drag.hit as? DropHit.AllDay)?.day
    val month = YearMonth.from(anchor)
    val haptic = LocalHapticFeedback.current
    val newLabel = stringResource(R.string.action_new)
    DenseText(true) {
        Column(modifier.padding(horizontal = 8.dp)) {
            WeekdayNames(weekStart, today)
            LazyColumn(
                Modifier.fillMaxWidth().height(row * rows).onGloballyPositioned { area[0] = it }, state = list,
                flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start),
            ) {
                items(MonthGrid.COUNT) { i ->
                    val week = remember(i, weekStart) { MonthGrid.week(i, weekStart) }
                    Row(Modifier.fillMaxWidth().height(row)) {
                        week.forEach { d ->
                            val planned = load(d)
                            val label = dateLabel(d, planned)
                            DateTile(
                                d.dayOfMonth.toString(), CalendarStage.tint(planned), d == chosen, d == today,
                                if (d == chosen) CircleShape else RoundedCornerShape(12.dp), MaterialTheme.typography.titleSmall,
                                Modifier.weight(1f).fillMaxSize().padding(2.dp)
                                    .combinedClickable(
                                        role = Role.Button,
                                        onLongClickLabel = newLabel,
                                        onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onCreateDay(d) },
                                    ) { onOpenDay(d) }
                                    .semantics { contentDescription = label; selected = d == chosen },
                                other = YearMonth.from(d) != month, hovered = d == hovered,
                            )
                        }
                    }
                }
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
    fun column(x: Float, width: Float): Int = if (width <= 0f) 0 else (x / (width / 7)).toInt().coerceIn(0, 6)
}
