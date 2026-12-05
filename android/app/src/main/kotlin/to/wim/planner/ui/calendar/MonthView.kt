package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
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

/**
 * Month, as Google Calendar's: the weeks of the month fill the whole area, each day with as many
 * items (events, time slots, planned tasks) as fit its cell and "+N more" for the rest. A tap on a
 * day opens it in the day view; an item can be dragged to another day.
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
    val agendas = remember(shown, model.data.calendars, model.data.events, model.data.tasks, model.state.membership, model.settings, model.zone) {
        Agenda.days(shown, input, model.state.membership, model.settings, model.zone)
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
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            shown.take(7).forEach { d ->
                Text(Format.dayShort(d), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            }
        }
        val line = MaterialTheme.colorScheme.outlineVariant
        val primary = MaterialTheme.colorScheme.primary
        // One measurement for every cell: how many item lines fit under the day number
        // (one BoxWithConstraints for the month rather than one per cell, which is costly to compose).
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(bottom = 4.dp).onGloballyPositioned { weeksArea[0] = it }) {
            val fit = MonthGrid.linesThatFit(maxHeight, weeks.size)
            Column(Modifier.fillMaxSize()) {
                weeks.forEach { week ->
                    // Weeks are separated by a hairline on top, not by a box around every day.
                    Row(Modifier.fillMaxWidth().weight(1f).drawBehind { drawLine(line, Offset(0f, 0f), Offset(size.width, 0f), 1f) }) {
                        week.forEach { d ->
                            MonthCell(
                                d, agendas[d].orEmpty(), fit, inMonth = d.month == month.month, isToday = d == today,
                                hovered = d == hovered, dragging = drag.dragging, primary = primary, model = model, drag = drag,
                                onOpenDay = onOpenDay, modifier = Modifier.weight(1f).fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthCell(
    d: LocalDate,
    items: List<AgendaItem>,
    fit: Int,
    inMonth: Boolean,
    isToday: Boolean,
    hovered: Boolean,
    dragging: Boolean,
    primary: Color,
    model: CalendarModel,
    drag: DragController,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier.padding(horizontal = 1.dp, vertical = 2.dp)
            .clip(shape)
            .background(if (hovered) primary.copy(alpha = 0.16f) else Color.Transparent)
            .then(
                when {
                    hovered -> Modifier.border(2.dp, primary, shape)
                    dragging -> Modifier.border(1.dp, primary.copy(alpha = 0.35f), shape)
                    else -> Modifier
                },
            )
            .clickable { onOpenDay(d) }
            .semantics { contentDescription = Format.dayLong(d) }
            .padding(top = 2.dp)
            .alpha(if (inMonth) 1f else 0.5f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(22.dp).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium, color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(2.dp))
        // Only the lines that fit the cell; the rest becomes "+N more", never a line cut in half.
        val shown = MonthGrid.itemsShown(items.size, fit)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MONTH_LINE - MONTH_CHIP)) {
            items.take(shown).forEach { a -> MonthChip(a, model, drag) }
            if (items.size > shown && fit > 0) {
                Text(
                    pluralStringResource(R.plurals.month_more, items.size - shown, items.size - shown),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.height(MONTH_CHIP).padding(horizontal = 3.dp),
                )
            }
        }
    }
}

/** One item in a month cell: its title on a chip in its colour, faded once it is over. */
@Composable
private fun MonthChip(a: AgendaItem, model: CalendarModel, drag: DragController) {
    val color = pastColor(hexColor(a.color), a.end <= model.now)
    Box(
        Modifier.fillMaxWidth().height(MONTH_CHIP).clip(RoundedCornerShape(4.dp))
            .background(blockFill(color, if (a.slot) 0.45f else 1f))
            .dragSource(drag) { a.event?.let { DragItem.EventItem(it) } ?: a.task?.let { DragItem.TaskItem(it, null) } }
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            a.title.ifBlank { stringResource(R.string.no_title) },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
        )
    }
}

/** Which day of the month grid a point is on, and what fits a cell (plain, so it is unit tested). */
object MonthGrid {
    /**
     * How many item lines fit in a day cell when the weeks get [height] together: the cell less its
     * margin (2 dp top and bottom), padding (2 dp top), the day number (22 dp) and the 2 dp under it;
     * each line is a chip and a gap, and the last line needs no gap.
     */
    fun linesThatFit(height: Dp, weeks: Int): Int {
        if (weeks <= 0) return 0
        val content = height / weeks - 4.dp - 2.dp - 22.dp - 2.dp
        return ((content + (MONTH_LINE - MONTH_CHIP)) / MONTH_LINE).toInt().coerceAtLeast(0)
    }

    /** How many of [count] items a cell with room for [fit] lines shows: all, or one less to leave a line for "+N more". */
    fun itemsShown(count: Int, fit: Int): Int = if (count <= fit) count else (fit - 1).coerceAtLeast(0)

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
