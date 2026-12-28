package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.ImportedEvent
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.rememberKept
import java.time.ZoneId

/**
 * Several events from a calendar file: which ones go to which calendar (desktop: ImportPanel).
 * Tapping an event's title opens it alone in the event form instead.
 */
@Composable
fun ImportSheet(
    events: List<ImportedEvent>,
    calendars: List<CalendarInfo>,
    colorOf: (CalendarInfo) -> String?,
    zone: ZoneId,
    onOpen: (ImportedEvent) -> Unit,
    onAdd: (calendarId: String, chosen: List<ImportedEvent>, finished: () -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var calId by rememberSaveable { mutableStateOf((calendars.firstOrNull { it.primary } ?: calendars.firstOrNull())?.id.orEmpty()) }
    LaunchedEffect(calendars.isEmpty()) {
        if (calId.isEmpty()) (calendars.firstOrNull { it.primary } ?: calendars.firstOrNull())?.let { calId = it.id }
    }
    var off by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    // Kept through a rotation: the events are still being added, and a second press would add them twice.
    var adding by rememberKept { mutableStateOf(false) }
    val chosen = events.filterIndexed { i, _ -> i !in off }
    val cal = calendars.firstOrNull { it.id == calId }
    InputSheet(
        title = stringResource(R.string.import_title),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.import_add, chosen.size), enabled = cal != null && chosen.isNotEmpty(), busy = adding) {
            adding = true
            // Nothing could be added: the list stays as it is, and the button works again.
            onAdd(calId, chosen) { adding = false }
        },
    ) {
        ChoiceField(
            label = stringResource(R.string.field_calendar),
            value = cal?.name.orEmpty(),
            options = calendars,
            optionLabel = { it.name },
            onChoose = { calId = it.id },
            leading = { ColorDot(hexColor(colorOf(it))) },
            contentPadding = PaddingValues(),
        )
        events.forEachIndexed { i, e ->
            val on = i !in off
            val title = e.title.ifBlank { stringResource(R.string.no_title) }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = on,
                    onCheckedChange = { off = if (it) off - i else off + i },
                    modifier = Modifier.semantics { contentDescription = title },
                )
                TextButton(onClick = { onOpen(e) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (e.allDay) Format.dayMedium(Dates.dayOf(e.start, zone)) else "${Format.dayMedium(Dates.dayOf(e.start, zone))} ${Format.time(e.start)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
