package to.wim.planner.ui.calendar

import to.wim.planner.data.model.CalMoment
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.rememberBuzz
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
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

/** The day number's line. */
private val MONTH_NUMBER = 20.dp

/** The top of a day tile: 2 dp, the day number and 2 dp under it. */
private val MONTH_HEAD = MONTH_NUMBER + 4.dp

/** Space around each day tile. */
private val MONTH_GAP = 1.dp

/**
 * Month, as Google Calendar's (Wim, 2026-12-05): a rounded tile per day, five weeks filling the area
 * down to the Taken sheet, and on each day as many items (events, time slots, planned tasks) as fit,
 * each a chip in its colour; an item on several days is one bar across them. When not all fit, the
 * last line says "+N more". The weeks scroll up and down without end (Wim, 2026-12-24), so a week
 * under "+" and the timer bar can always be moved clear of them; the title ([onMonth]) follows the
 * month in the middle, and days of the other months are dimmed. A tap on a day opens it in the day
 * view; holding a day (on an item too) starts a new item for that whole day, as a tap on the all-day
 * row of the time grid (Wim, 2026-12-11). Items don't move in the month: holding one no longer lifts
 * it (Wim, 2026-12-11).
 * The day line ([DayLine]) shows as icons, without the working location (it is on almost every day): on a
 * wide screen beside the number ([iconsBeside]), on a phone at the bottom of the day, only while the day's
 * own items leave that room ([MonthGrid.iconRoom]; Wim, 2026-12-29).
 */
@Composable
fun MonthView(
    anchor: LocalDate,
    scroll: MonthScroll,
    model: CalendarModel,
    drag: DragController,
    onOpenDay: (LocalDate) -> Unit,
    onCreateDay: (LocalDate) -> Unit,
    onMonth: (LocalDate) -> Unit,
    /** Counts the taps on Vandaag: each one scrolls back to today. */
    toToday: Int,
    /** Whether today's week is on screen, so Vandaag shows only while it is not. */
    onTodayShown: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    iconsBeside: Boolean = true,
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
        Row(Modifier.fillMaxWidth()) {
            MonthGrid.week(0, weekStart).forEach { d ->
                Text(
                    Format.dayShort(d), style = MaterialTheme.typography.labelMedium,
                    color = if (d.dayOfWeek == today.dayOfWeek) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
            }
        }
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
            DisposableEffect(anchor, toToday) {
                if (scroll.follow.jumps(anchor, toToday)) {
                    val at = MonthGrid.topWeek(anchor, today, weekStart, MonthGrid.fullWeeks(areaPx, weekPx))
                    scroll.follow.jumped(anchor, at)
                    list.requestScrollToItem(at)
                }
                onDispose {}
            }
            val reportMonth by rememberUpdatedState(onMonth)
            val now by rememberUpdatedState(today)
            LaunchedEffect(scroll, weekStart, weekPx, areaPx) {
                snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (index, offset) ->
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
                    DropHit.AllDay(MonthGrid.week(week, weekStart)[MonthGrid.column(local.x, c.size.width.toFloat())])
                }
                onDispose { drag.unregister("month") }
            }
            val hovered = (drag.hit as? DropHit.AllDay)?.day
            LazyColumn(Modifier.fillMaxSize(), state = list) {
                items(MonthGrid.COUNT) { i ->
                    MonthWeek(
                        remember(i, weekStart) { MonthGrid.week(i, weekStart) }, month, today, model, drag, hovered, fit, chipH, colW, weekH, iconsBeside,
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
    model: CalendarModel,
    drag: DragController,
    hovered: LocalDate?,
    fit: Int,
    chipH: Dp,
    colW: Dp,
    weekH: Dp,
    iconsBeside: Boolean,
    onOpen: (LocalDate) -> Unit,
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
    // A tap anywhere opens the day under it; holding a day starts a new item on it.
    Box(
        modifier.pointerInput(week) {
            detectTapGestures(
                onLongPress = { p ->
                    buzz(Buzz.LIFT)
                    onCreate(week[MonthGrid.column(p.x, size.width.toFloat())])
                },
                onTap = { p -> onOpen(week[MonthGrid.column(p.x, size.width.toFloat())]) },
            )
        },
    ) {
        Row(Modifier.fillMaxSize()) {
            week.forEachIndexed { col, d ->
                val labels = agendas[d].orEmpty().filter { it.label != null && it.label != DayLabels.Kind.LOCATION && it.event != null }
                    .map { model.lineLabel(it.event!!, it.label!!) }
                MonthDay(
                    d, inMonth = YearMonth.from(d) == month, isToday = d == today, past = d < today, hovered = d == hovered, shape = monthTileShape(MonthGrid.corners(d, col), d == today), centred = !iconsBeside, labels = labels, rank = model.labelRank,
                    iconsUnder = MonthGrid.iconRoom(weekH, layout.linesUsed(col), chipH),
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

/** The corners of a month tile: a month's own outer corners are round, today's all of them, the others nearly square. */
private fun monthTileShape(round: MonthGrid.Corners, today: Boolean): Shape {
    fun at(on: Boolean) = if (today || on) 16.dp else 4.dp
    return RoundedCornerShape(topStart = at(round.topStart), topEnd = at(round.topEnd), bottomEnd = at(round.bottomEnd), bottomStart = at(round.bottomStart))
}

/** A day of the month: a tile joined to the days beside it with its number, today's in a filled circle. */
@Composable
private fun MonthDay(
    d: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    past: Boolean,
    hovered: Boolean,
    shape: Shape,
    /** The number in the middle of the tile: nothing stands beside it. */
    centred: Boolean,
    labels: List<LineLabel>,
    /** With a [centred] number: whether the bottom of the tile has room for the [labels]' icons. */
    iconsUnder: Boolean,
    rank: (String) -> Int,
    onOpenEvent: (to.wim.planner.data.model.CalEvent) -> Unit,
    dragging: Boolean,
    primary: Color,
    onOpen: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier,
) {
    val newLabel = stringResource(R.string.action_new)
    val label = Format.dayLong(d)
    val scheme = MaterialTheme.colorScheme
    val tones = calendarTones()
    val fill = when {
        hovered -> scheme.primary.copy(alpha = 0.16f)
        isToday -> scheme.secondaryContainer
        !inMonth -> tones.outside
        // The weekend a shade darker, so the weeks can be told apart.
        d.dayOfWeek.value >= 6 -> tones.weekend
        else -> tones.day
    }
    Column(
        modifier.padding(MONTH_GAP)
            .clip(shape)
            .background(fill)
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
        // The number at the start with the day line's icons beside it, or in the middle on its own.
        // One fixed-height line: the number stays at the top left in every cell (Wim, 2026-12-09).
        Row(Modifier.padding(horizontal = 2.dp).fillMaxWidth().height(MONTH_NUMBER), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (centred) Arrangement.Center else Arrangement.Start) {
        // The first of a month names it: "1 jan".
        val first = d.dayOfMonth == 1 && centred
        Box(
            Modifier.height(MONTH_NUMBER).widthIn(min = MONTH_NUMBER).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (first) Format.dayMonth(d) else d.dayOfMonth.toString(),
                modifier = Modifier.padding(horizontal = if (first && isToday) 5.dp else 0.dp),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                color = when {
                    isToday -> MaterialTheme.colorScheme.onPrimary
                    first -> primary
                    inMonth -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
            )
        }
        // Two places with icons as small as the digits, and the dot when there are more (Wim, 2026-12-12).
        if (!centred) DayLine(labels, iconsOnly = true, rank = rank, max = 2, small = true, center = false, past = past, onOpenEvent = onOpenEvent, onOpenDay = onOpen, modifier = Modifier.weight(1f).clipToBounds())
        }
        if (centred && iconsUnder && labels.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            DayLine(labels, iconsOnly = true, rank = rank, max = 3, small = true, past = past, onOpenEvent = onOpenEvent, onOpenDay = null, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp))
        }
    }
}

/** The text of a month chip: 11sp on a 14sp line, as high as the chip. */
@Composable
internal fun monthText(): TextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp)

/**
 * One item in the month: an event or time slot on a chip filled with a tint of its colour, a time slot with the slot icon in front (Wim, 2026-12-09). A planned task is outlined
 * with a check icon, as in Dag and Week ([plannedLook], Wim, 2026-12-18).
 */
@Composable
private fun MonthChip(a: AgendaItem, model: CalendarModel, modifier: Modifier) {
    val color = hexColor(a.color)
    // A past event fades as in the other views (issue #229; Wim, 2026-12-09); an open task never does.
    val past = Agenda.past(a, model.now, model.zone)
    val task = a.task != null
    // Its colour mixed into the surface, as in the other views (Wim, 2026-12-28).
    val fill = if (task) pastColor(color, past) else blockFill(color, if (past) PAST_FILL else 1f)
    val shape = RoundedCornerShape(4.dp)
    val text = when {
        past -> pastText(true)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val look = if (task) Modifier.plannedLook(fill, calendarTones().panel, shape) else Modifier.clip(shape).background(fill)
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

    /**
     * Whether a day tile in a week [height] high has room at its bottom for a line of icons, under the
     * [used] lines of its own items: an icon never takes the room of an item.
     */
    fun iconRoom(height: Dp, used: Int, chip: Dp): Boolean =
        height - MONTH_GAP * 2 - MONTH_HEAD - (chip + MONTH_CHIP_GAP) * used >= DAY_LINE

    /** A week's height when the weeks share [height]: at least enough for the day number and two lines. */
    fun weekHeight(height: Dp, weeks: Int, chip: Dp): Dp =
        maxOf(height / weeks.coerceAtLeast(1), MONTH_GAP * 2 + MONTH_HEAD + (chip + MONTH_CHIP_GAP) * 2)

    /** Which corners of a day's tile are corners of its month. */
    data class Corners(val topStart: Boolean, val topEnd: Boolean, val bottomEnd: Boolean, val bottomStart: Boolean)

    /** A corner of [day], in column [col] of the week, is its month's when no day of that month lies beside it on either side of the corner. */
    fun corners(day: LocalDate, col: Int): Corners {
        val month = YearMonth.from(day)
        fun other(days: Long) = YearMonth.from(day.plusDays(days)) != month
        val start = col == 0 || other(-1)
        val end = col == 6 || other(1)
        return Corners(start && other(-7), end && other(-7), end && other(7), start && other(7))
    }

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
