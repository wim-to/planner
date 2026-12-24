package to.wim.planner.ui.calendar

import to.wim.planner.data.model.CalMoment
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.ui.Format
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.readableOn
import java.time.LocalDate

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
 * Month, as Google Calendar's (Wim, 2026-12-05): a rounded tile per day, the weeks filling the
 * whole area down to the Taken sheet ("+" and the timer's pill float over the last week, Wim, 2026-12-24), and on each day as many items (events, time slots, planned tasks) as fit, each a chip
 * in its colour; an item on several days is one bar across them. When not all fit, the last line
 * says "+N more". A tap on a day opens it in the day view; holding a day (on an item too) starts a
 * new item for that whole day, as a tap on the all-day row of the time grid (Wim, 2026-12-11). Items
 * don't move in the month: holding one no longer lifts it (Wim, 2026-12-11).
 * The day line ([DayLine], Wim 2026-12-09) shows as icons beside the number, without the working
 * location (it is on almost every day); no names, so they take no line (Wim, 2026-12-09).
 */
@Composable
fun MonthView(
    days: List<LocalDate>,
    month: LocalDate,
    model: CalendarModel,
    drag: DragController,
    onOpenDay: (LocalDate) -> Unit,
    onCreateDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    DenseText(true) {
    val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
    val today = java.time.Instant.ofEpochMilli(model.now).atZone(model.zone).toLocalDate()
    // Only the weeks that hold a day of the month: five most months, so each day gets more room.
    val shown = remember(days, month) { MonthGrid.shownDays(days, month) }
    // Worked out once per change, not on every recomposition (a month step recomposes all days).
    // Keyed on viewSettings, not settings: the calendar filter's calendars (this device, #171) are in
    // it, so switching one off redraws the month at once (Wim, 2026-12-07).
    val agendas = remember(shown, model.data.calendars, model.data.events, model.data.tasks, model.state.membership, model.viewSettings, model.zone, today) {
        Agenda.days(shown, input, model.state.membership, model.viewSettings, model.zone, today)
    }
    // What the chips show: everything not on the day line (its items are icons beside the number).
    // Planned routine moments come after a day's items (Windows: MonthCell).
    val chips: Map<LocalDate, List<Any>> = remember(agendas, model.routines, model.routineLogs) {
        agendas.mapValues { (d, items) -> Agenda.unlabelled(items) + (if (model.eventsLoaded(d)) model.routineMoments(d) else emptyList()) }
    }
    // Drop target: a task dragged from the task list and dropped on a day is planned on it for the
    // whole day.
    val weeksArea = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // What of the weeks is in sight: the month can scroll.
    val viewArea = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val weeks = shown.chunked(7)
    DisposableEffect(drag, shown) {
        drag.register("month") { p ->
            val c = weeksArea[0]?.takeIf { it.isAttached } ?: return@register null
            if (viewArea[0]?.takeIf { it.isAttached }?.boundsInWindow()?.contains(p) != true) return@register null
            val local = c.windowToLocal(p)
            MonthGrid.dayAt(shown, local.x, local.y, c.size.width.toFloat(), c.size.height.toFloat())?.let { DropHit.AllDay(it) }
        }
        onDispose { drag.unregister("month") }
    }
    val hovered = (drag.hit as? DropHit.AllDay)?.day
    val open by rememberUpdatedState(onOpenDay)
    val create by rememberUpdatedState(onCreateDay)
    val haptic = LocalHapticFeedback.current
    Column(modifier.padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            shown.take(7).forEach { d ->
                Text(
                    Format.dayShort(d), style = MaterialTheme.typography.labelMedium,
                    color = if (d.dayOfWeek == today.dayOfWeek) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
            }
        }
        val primary = MaterialTheme.colorScheme.primary
        // One measurement for the month (one BoxWithConstraints rather than one per day, which is
        // costly to compose): how many item lines fit under a day number. A tap anywhere opens the
        // day under it; holding a day starts a new item on it.
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).clipToBounds().onGloballyPositioned { viewArea[0] = it },
        ) {
            // The month fills the screen. Only where the weeks would get too low to read (a phone on its
            // side) it scrolls.
            val chipH = MONTH_CHIP
            val lineH = chipH + MONTH_CHIP_GAP
            val weekH = MonthGrid.weekHeight(maxHeight, weeks.size, chipH)
            val gridH = weekH * weeks.size
            val scrolls = gridH > maxHeight + 1.dp
            val fit = MonthGrid.linesThatFit(gridH, weeks.size, chipH)
            val colW = maxWidth / 7
            Box(
                // A pull downwards goes on to pull-to-refresh, and a finger that moved is a pull, not a
                // tap that opens a day.
                (if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier.scrollable(rememberScrollableState { 0f }, Orientation.Vertical))
                    .fillMaxWidth().height(gridH)
                .onGloballyPositioned { weeksArea[0] = it }
                .pointerInput(shown) {
                    detectTapGestures(
                        onLongPress = { p ->
                            MonthGrid.dayAt(shown, p.x, p.y, size.width.toFloat(), size.height.toFloat())?.let {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                create(it)
                            }
                        },
                        onTap = { p -> MonthGrid.dayAt(shown, p.x, p.y, size.width.toFloat(), size.height.toFloat())?.let(open) },
                    )
                },
        ) {
            Column(Modifier.fillMaxSize()) {
                weeks.forEach { week ->
                    val layout = remember(week, agendas, fit) { MonthLayout.week(week.map { chips[it].orEmpty() }, fit) { (it as? AgendaItem)?.barKey ?: (it as CalMoment).id } }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        Row(Modifier.fillMaxSize()) {
                            week.forEach { d ->
                                val labels = agendas[d].orEmpty().filter { it.label != null && it.label != DayLabels.Kind.LOCATION && it.event != null }
                                    .map { model.lineLabel(it.event!!, it.label!!) }
                                DayTile(
                                    d, inMonth = d.month == month.month, isToday = d == today, past = d < today, hovered = d == hovered, labels = labels, rank = model.labelRank,
                                    onOpenEvent = { open(d) },
                                    dragging = drag.dragging, primary = primary, onOpen = { open(d) }, onCreate = { create(d) },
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
            }
            }
        }
    }
    }
}

/** A day of the month: a rounded tile with its number, today's in a filled circle. */
@Composable
private fun DayTile(
    d: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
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
    val label = Format.dayLong(d)
    Column(
        modifier.padding(MONTH_GAP)
            .clip(shape)
            .background(if (hovered) primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow)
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
        // The number at the start, the day line's icons beside it.
        // One fixed-height line: the number stays at the top left in every cell (Wim, 2026-12-09).
        Row(Modifier.padding(horizontal = 2.dp).height(MONTH_NUMBER), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(MONTH_NUMBER).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                d.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    isToday -> MaterialTheme.colorScheme.onPrimary
                    inMonth -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
            )
        }
        // Two places with icons as small as the digits, and the dot when there are more (Wim, 2026-12-12).
        DayLine(labels, iconsOnly = true, rank = rank, max = 2, small = true, center = false, past = past, onOpenEvent = onOpenEvent, onOpenDay = onOpen, modifier = Modifier.weight(1f).clipToBounds())
        }
    }
}

/** The text of a month chip: 11sp on a 14sp line, as high as the chip. */
@Composable
internal fun monthText(): TextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp)

/**
 * One item in the month: an event or time slot on a chip filled with its colour (as Google
 * Calendar), a time slot with the slot icon in front (Wim, 2026-12-09). A planned task is outlined
 * with a check icon, as in Dag and Week ([plannedLook], Wim, 2026-12-18).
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

/** Which day of the month grid a point is on, and what fits a cell (plain, so it is unit tested). */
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

    /** The weeks of [days] that hold a day of [month]: a month that fits in five weeks drops the sixth. */
    fun shownDays(days: List<LocalDate>, month: LocalDate): List<LocalDate> =
        days.chunked(7).filter { w -> w.any { it.month == month.month && it.year == month.year } }.flatten().ifEmpty { days }

    fun dayAt(days: List<LocalDate>, x: Float, y: Float, width: Float, height: Float): LocalDate? {
        if (x < 0 || y < 0 || x > width || y > height || width <= 0 || height <= 0) return null
        val rows = (days.size + 6) / 7
        val col = (x / (width / 7)).toInt().coerceIn(0, 6)
        val row = (y / (height / rows)).toInt().coerceIn(0, rows - 1)
        return days.getOrNull(row * 7 + col)
    }
}
