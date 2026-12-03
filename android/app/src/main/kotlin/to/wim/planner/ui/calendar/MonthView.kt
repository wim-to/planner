package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.semantics.selected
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
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.ui.Format
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import java.time.LocalDate

/** Height of one item line in a month cell (text plus spacing). */
private val MONTH_LINE = 18.dp

/** Month: six weeks of days with their first items; the chosen day's agenda below. */
@Composable
fun MonthView(
    days: List<LocalDate>,
    month: LocalDate,
    selected: LocalDate,
    model: CalendarModel,
    drag: DragController,
    onSelect: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    modifier: Modifier = Modifier,
) {
    val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
    val today = java.time.Instant.ofEpochMilli(model.now).atZone(model.zone).toLocalDate()
    // Worked out once per change, not on every recomposition (a month step recomposes all 42 days).
    val agendas = remember(days, model.data.calendars, model.data.events, model.data.tasks, model.state.membership, model.settings, model.zone) {
        Agenda.days(days, input, model.state.membership, model.settings, model.zone)
    }
    // Drop target: a task dropped on a day is planned on it for the whole day; an event dragged
    // from the day's list moves to the same time on that day.
    val weeksArea = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val weeks = days.chunked(7)
    DisposableEffect(drag, days) {
        drag.register("month") { p ->
            val c = weeksArea[0]?.takeIf { it.isAttached } ?: return@register null
            val local = c.windowToLocal(p)
            MonthGrid.dayAt(days, local.x, local.y, c.size.width.toFloat(), c.size.height.toFloat())?.let { DropHit.AllDay(it) }
        }
        onDispose { drag.unregister("month") }
    }
    val hovered = (drag.hit as? DropHit.AllDay)?.day
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            days.take(7).forEach { d ->
                Text(Format.dayShort(d), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            }
        }
        val line = MaterialTheme.colorScheme.outlineVariant
        val primary = MaterialTheme.colorScheme.primary
        // One measurement for every cell: how many item lines fit under the day number
        // (one BoxWithConstraints for the month rather than one per cell, which is costly to compose).
        BoxWithConstraints(Modifier.fillMaxWidth().weight(weeks.size.toFloat()).onGloballyPositioned { weeksArea[0] = it }) {
        val fit = MonthGrid.linesThatFit(maxHeight, weeks.size)
        Column(Modifier.fillMaxSize()) {
        weeks.forEach { week ->
            // Weeks are separated by a hairline on top, not by a box around every day.
            Row(Modifier.fillMaxWidth().weight(1f).drawBehind { drawLine(line, Offset(0f, 0f), Offset(size.width, 0f), 1f) }) {
                week.forEach { d ->
                    val items = agendas[d].orEmpty()
                    val inMonth = d.month == month.month
                    val isSelected = d == selected
                    Column(
                        Modifier.weight(1f).fillMaxSize().padding(2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    d == hovered -> primary.copy(alpha = 0.16f)
                                    d == selected -> MaterialTheme.colorScheme.secondaryContainer
                                    else -> Color.Transparent
                                },
                            )
                            .then(
                                when {
                                    d == hovered -> Modifier.border(2.dp, primary, RoundedCornerShape(12.dp))
                                    drag.dragging -> Modifier.border(1.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    else -> Modifier
                                },
                            )
                            .clickable { if (d == selected) onOpenDay(d) else onSelect(d) }
                            .semantics {
                                contentDescription = Format.dayLong(d)
                                this.selected = isSelected
                            }
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                            .alpha(if (inMonth) 1f else 0.5f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            Modifier.size(24.dp).background(if (d == today) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium, color = if (d == today) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                        // Only the lines that fit the cell; the rest becomes "+N meer", never a line cut in half.
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            val shown = if (items.size <= fit) items.size else (fit - 1).coerceAtLeast(0)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items.take(shown).forEach { it ->
                                    Row(Modifier.fillMaxWidth().height(MONTH_LINE - 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        ColorDot(hexColor(it.color), size = 6)
                                        Spacer(Modifier.width(3.dp))
                                        Text(it.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (items.size > shown && fit > 0) {
                                    Text(
                                        pluralStringResource(R.plurals.month_more, items.size - shown, items.size - shown),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip,
                                        modifier = Modifier.height(MONTH_LINE - 2.dp),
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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(Format.dayLong(selected).replaceFirstChar { it.titlecase() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
        // Events, planned tasks and time slots of the chosen day. The area keeps its height, so the
        // weeks above don't jump between a busy and an empty day.
        val list = agendas[selected] ?: Agenda.day(selected, input, model.state.membership, model.settings, model.zone)
        Box(Modifier.fillMaxWidth().weight(0.9f)) {
            if (list.isEmpty()) {
                // Adding goes through the + button, as on days that have events.
                Text(stringResource(R.string.day_no_events), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            } else {
                // Room at the bottom, so the + button never covers the last item.
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(list, key = { it.key }) { a -> AgendaRow(a, model.now, onOpenEvent, onOpenTask, drag) }
                }
            }
        }
    }
}

@Composable
fun AgendaRow(a: AgendaItem, now: Long, onOpenEvent: (CalEvent) -> Unit, onOpenTask: (Task) -> Unit, drag: DragController? = null) {
    ListItem(
        headlineContent = { Text(a.title.ifBlank { stringResource(R.string.no_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val time = if (a.allDay) stringResource(R.string.all_day) else Format.range(a.start, a.end)
            Text(if (a.tasks.isEmpty()) time else time + " · " + a.tasks.joinToString(", ") { it.title }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = { ColorDot(pastColor(hexColor(a.color), a.end <= now), size = 12) },
        // The + button's width kept free on the right, so it never covers a title, even when the
        // day's list is too short to scroll it clear (the bottom padding covers longer lists).
        trailingContent = { Spacer(Modifier.width(56.dp)) },
        modifier = Modifier.heightIn(min = 56.dp)
            .then(
                if (drag == null) Modifier else Modifier.dragSource(drag) {
                    a.event?.let { DragItem.EventItem(it) } ?: a.task?.let { DragItem.TaskItem(it, null) }
                },
            )
            .clickable { a.event?.let(onOpenEvent) ?: a.task?.let(onOpenTask) },
    )
}

/** Which day of the month grid a point is on (plain, so it is unit tested). */
object MonthGrid {
    /**
     * How many item lines fit in a day cell when the weeks get [height] together: the cell less its
     * margin (2 dp around), padding (4 dp top and bottom), the day number (24 dp) and the 2 dp gap.
     */
    fun linesThatFit(height: Dp, weeks: Int): Int {
        if (weeks <= 0) return 0
        val content = height / weeks - 4.dp - 8.dp - 24.dp - 2.dp
        return (content / MONTH_LINE).toInt().coerceAtLeast(0)
    }

    fun dayAt(days: List<LocalDate>, x: Float, y: Float, width: Float, height: Float): LocalDate? {
        if (x < 0 || y < 0 || x > width || y > height || width <= 0 || height <= 0) return null
        val rows = (days.size + 6) / 7
        val col = (x / (width / 7)).toInt().coerceIn(0, 6)
        val row = (y / (height / rows)).toInt().coerceIn(0, rows - 1)
        return days.getOrNull(row * 7 + col)
    }
}
