package to.wim.planner.ui.calendar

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.ui.Format
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.components.hexColor
import java.time.LocalDate

/** One item line in a month cell: a 16 dp chip plus the 2 dp gap below it. */
private val MONTH_CHIP = 16.dp
private val MONTH_LINE = MONTH_CHIP + 2.dp

/** The top of a day tile: 4 dp, the day number (22 dp) and 4 dp under it. */
private val MONTH_HEAD = 30.dp

/** Space between the day tiles. */
private val MONTH_GAP = 2.dp

/**
 * Month, as Google Calendar's (Wim, 2026-12-05): a rounded tile per day, the weeks filling the
 * whole area, and on each day as many items (events, time slots, planned tasks) as fit, each a chip
 * in its colour; an item on several days is one bar across them. When not all fit, the last line
 * says "+N more". A tap on a day opens it in the day view; holding an item drags it to another day.
 * The day line ([DayLine], Wim 2026-12-09) shows as icons beside the number, without the working
 * location (it is on almost every day); a holiday's name is a line of small text in its calendar's
 * colour instead of a chip.
 */
@Composable
fun MonthView(
    days: List<LocalDate>,
    month: LocalDate,
    model: CalendarModel,
    drag: DragController,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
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
    // What the chips show: the holidays (one per name) and everything not on the day line.
    val chips = remember(agendas) {
        agendas.mapValues { (_, items) -> Agenda.cellItems(items) }
    }
    // Drop target: a task dropped on a day is planned on it for the whole day; an event dragged
    // from a day moves to the same time on that day.
    val weeksArea = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val weeks = shown.chunked(7)
    DisposableEffect(drag, shown) {
        drag.register("month") { p ->
            val c = weeksArea[0]?.takeIf { it.isAttached } ?: return@register null
            val local = c.windowToLocal(p)
            MonthGrid.dayAt(shown, local.x, local.y, c.size.width.toFloat(), c.size.height.toFloat())?.let { DropHit.AllDay(it) }
        }
        onDispose { drag.unregister("month") }
    }
    val hovered = (drag.hit as? DropHit.AllDay)?.day
    val open by rememberUpdatedState(onOpenDay)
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
        // day under it; holding an item lifts it instead.
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp)
                .onGloballyPositioned { weeksArea[0] = it }
                // The month doesn't scroll, but a pull downwards goes on to pull-to-refresh, and a
                // finger that moved is a pull, not a tap that opens a day.
                .scrollable(rememberScrollableState { 0f }, Orientation.Vertical)
                .pointerInput(shown) {
                    detectTapGestures { p -> MonthGrid.dayAt(shown, p.x, p.y, size.width.toFloat(), size.height.toFloat())?.let(open) }
                },
        ) {
            val fit = MonthGrid.linesThatFit(maxHeight, weeks.size)
            val colW = maxWidth / 7
            Column(Modifier.fillMaxSize()) {
                weeks.forEach { week ->
                    val layout = remember(week, agendas, fit) { MonthLayout.week(week.map { chips[it].orEmpty() }, fit) { it.key } }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        Row(Modifier.fillMaxSize()) {
                            week.forEach { d ->
                                val labels = agendas[d].orEmpty().filter { it.label != null && it.label != DayLabels.Kind.LOCATION && it.event != null }
                                    .map { LineLabel(it.label!!, it.event!!, shownTitle(it.event, it.title), hexColor(it.color)) }
                                DayTile(
                                    d, inMonth = d.month == month.month, isToday = d == today, hovered = d == hovered, labels = labels,
                                    onOpenEvent = { open(d) },
                                    dragging = drag.dragging, primary = primary, onOpen = { open(d) },
                                    modifier = Modifier.weight(1f).fillMaxSize(),
                                )
                            }
                        }
                        layout.bars.forEach { bar ->
                            MonthChip(
                                bar.item, model, drag,
                                Modifier.offset(x = colW * bar.first + MONTH_GAP + 1.dp, y = MONTH_GAP + MONTH_HEAD + MONTH_LINE * bar.line)
                                    .width(colW * (bar.last - bar.first + 1) - MONTH_GAP * 2 - 2.dp),
                            )
                        }
                        layout.hidden.forEachIndexed { col, n ->
                            if (n > 0) {
                                Text(
                                    pluralStringResource(R.plurals.month_more, n, n),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                    modifier = Modifier.offset(x = colW * col + MONTH_GAP + 4.dp, y = MONTH_GAP + MONTH_HEAD + MONTH_LINE * layout.moreLine[col])
                                        .width(colW - MONTH_GAP * 2 - 6.dp).height(MONTH_CHIP),
                                )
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
    hovered: Boolean,
    labels: List<LineLabel>,
    onOpenEvent: (to.wim.planner.data.model.CalEvent) -> Unit,
    dragging: Boolean,
    primary: Color,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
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
            // The grid's own tap opens the day; this is for screen readers.
            .semantics {
                contentDescription = label
                onClick { onOpen(); true }
            }
            .padding(top = 4.dp),
    ) {
        // The number at the start, the day line's icons beside it.
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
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
        DayLine(labels, iconsOnly = true, center = false, onOpenEvent = onOpenEvent, onOpenDay = onOpen, modifier = Modifier.weight(1f).clipToBounds())
        }
    }
}

/**
 * One item in the month: its title on a chip filled with its colour (as Google Calendar); a time
 * slot with the slot icon in front and a task with a check icon (Wim, 2026-12-09).
 */
@Composable
private fun MonthChip(a: AgendaItem, model: CalendarModel, drag: DragController, modifier: Modifier) {
    val color = hexColor(a.color)
    if (a.label == DayLabels.Kind.HOLIDAY) {
        // A holiday is a name in its calendar's colour, not a chip (the day line, Wim 2026-12-09).
        Text(
            a.title,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = blockAccent(color),
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
            modifier = modifier.height(MONTH_CHIP),
        )
        return
    }
    val fill = color
    val text = if (color.luminance() > 0.5f) Color.Black else Color.White
    Row(
        modifier.height(MONTH_CHIP).clip(RoundedCornerShape(4.dp))
            .background(fill)
            .dragSource(drag) { a.event?.let { DragItem.EventItem(it) } ?: a.task?.let { DragItem.TaskItem(it, null) } }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (a.overdue) {
            // Planned before today and not done (Wim, 2026-12-08): on a chip filled with its colour
            // red text can't be read, so a dot in the error colour stands where the check icon is.
            Box(Modifier.size(9.dp).border(1.dp, text, CircleShape).padding(1.dp).background(MaterialTheme.colorScheme.error, CircleShape))
            Spacer(Modifier.width(3.dp))
        } else if (a.task != null) {
            Icon(Icons.Outlined.CheckCircleOutline, null, tint = text, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(2.dp))
        } else if (a.slot) {
            Icon(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.kind_slot), tint = text, modifier = Modifier.size(11.dp))
            Spacer(Modifier.width(2.dp))
        }
        Text(
            shownTitle(a.event, a.title),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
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
     * margin (2 dp around) and its top (the day number with 4 dp above and below); each line is a
     * chip and a gap, and the last line needs no gap.
     */
    fun linesThatFit(height: Dp, weeks: Int): Int {
        if (weeks <= 0) return 0
        val content = height / weeks - MONTH_GAP * 2 - MONTH_HEAD
        return ((content + (MONTH_LINE - MONTH_CHIP)) / MONTH_LINE).toInt().coerceAtLeast(0)
    }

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
