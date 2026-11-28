package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import java.time.LocalDate

/** Month: six weeks of days with their first items; the chosen day's agenda below. */
@Composable
fun MonthView(
    days: List<LocalDate>,
    month: LocalDate,
    selected: LocalDate,
    model: CalendarModel,
    onSelect: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    modifier: Modifier = Modifier,
) {
    val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
    val today = java.time.Instant.ofEpochMilli(model.now).atZone(model.zone).toLocalDate()
    val agendas = days.associateWith { Agenda.day(it, input, model.state.membership, model.settings, model.zone) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            days.take(7).forEach { d ->
                Text(Format.dayShort(d), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(4.dp))
            }
        }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                week.forEach { d ->
                    val items = agendas[d].orEmpty()
                    val inMonth = d.month == month.month
                    Column(
                        Modifier.weight(1f).fillMaxSize().padding(1.dp)
                            .border(1.dp, if (d == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                            .clickable { if (d == selected) onOpenDay(d) else onSelect(d) }
                            .semantics { contentDescription = Format.dayLong(d) }
                            .padding(2.dp)
                            .alpha(if (inMonth) 1f else 0.5f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Box(
                            Modifier.size(22.dp).background(if (d == today) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(d.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium, color = if (d == today) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                        items.take(3).forEach { it ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ColorDot(hexColor(it.color), size = 6)
                                Spacer(Modifier.width(2.dp))
                                Text(it.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (items.size > 3) Text(pluralStringResource(R.plurals.month_more, items.size - 3, items.size - 3), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        HorizontalDivider()
        Text(Format.dayLong(selected).replaceFirstChar { it.titlecase() }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        val list = agendas[selected] ?: Agenda.day(selected, input, model.state.membership, model.settings, model.zone)
        if (list.isEmpty()) {
            Text(stringResource(R.string.day_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().weight(0.9f)) {
            items(list, key = { it.key }) { a -> AgendaRow(a, model.now, onOpenEvent, onOpenTask) }
        }
    }
}

@Composable
fun AgendaRow(a: AgendaItem, now: Long, onOpenEvent: (CalEvent) -> Unit, onOpenTask: (Task) -> Unit) {
    ListItem(
        headlineContent = { Text(a.title.ifBlank { stringResource(R.string.no_title) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val time = if (a.allDay) stringResource(R.string.all_day) else Format.range(a.start, a.end)
            Text(if (a.tasks.isEmpty()) time else time + " · " + a.tasks.joinToString(", ") { it.title }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        leadingContent = { ColorDot(hexColor(a.color), size = 12) },
        modifier = Modifier.heightIn(min = 56.dp).alpha(if (a.end <= now) 0.5f else 1f).clickable {
            a.event?.let(onOpenEvent) ?: a.task?.let(onOpenTask)
        },
    )
}
