package to.wim.planner.ui.dialogs

import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.hexColor

/**
 * A Toggl Track entry, read only (spec "Toggl Track"): description, the Toggl project, date,
 * start and end with the length, and "Bewerken in Toggl", which opens Toggl's timer page (Toggl has
 * no link to a single entry). Nothing here can be edited, stopped or deleted.
 */
@Composable
fun TogglEntryDialog(entry: TimeEntry, model: CalendarModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val zone = model.zone
    val project = model.settings.project(entry.projectId)
    val day = Dates.dayOf(entry.start, zone)
    val end = entry.end ?: model.now
    val minutes = ((end - entry.start).coerceAtLeast(0)) / Dates.MINUTE
    val times = if (entry.running) Format.time(entry.start) + "–" else Format.range(entry.start, end)
    FullScreenDialog(title = "", confirm = null, onDismiss = onDismiss, onConfirm = {}) {
        Text(
            entry.description.ifBlank { stringResource(R.string.toggl_no_description) },
            Modifier.fillMaxWidth().padding(start = FormIndent, end = 16.dp, top = 8.dp, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
            color = if (entry.description.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        FormDivider()
        FormRow(null, leading = { ColorDot(hexColor(project?.color), size = 14) }) {
            Text(entry.togglProjectName ?: stringResource(R.string.toggl_no_project), style = MaterialTheme.typography.bodyLarge)
        }
        FormRow(Icons.Outlined.Schedule) {
            Text(Format.dayMedium(day) + " · " + times)
        }
        FormRow(Icons.Outlined.Timer) {
            val length = Format.duration(minutes, stringResource(R.string.hour_short))
            Text(
                stringResource(R.string.toggl_entry_duration) + ": " + length +
                    if (entry.running) " · " + stringResource(R.string.toggl_entry_running) + " " + TimeTracking.clock(model.now - entry.start) else "",
            )
        }
        FormDivider()
        FormRow(null) {
            Text(stringResource(R.string.toggl_read_only), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Toggl.TIMER_URL.toUri())) },
            modifier = Modifier.padding(start = FormIndent, end = 16.dp, top = 8.dp).heightIn(min = 48.dp),
        ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.toggl_edit))
        }
    }
}
