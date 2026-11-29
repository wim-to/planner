package to.wim.planner.ui.time

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeGroups
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.dialogs.DeleteEntryConfirm
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * "Tijd", the second tab next to Taken (bottom sheet on a phone, side pane on a tablet), as Time Tracker's main screen: "Lopende timers" when more than one runs (stop, open, discard, continue here) and "Recent", the last 15 stopped entries with ▶.
 */
@Composable
fun TimeList(model: CalendarModel, vm: PlannerViewModel, day: java.time.LocalDate, onOpenEntry: (TimeEntry) -> Unit, modifier: Modifier = Modifier) {
    var confirmDelete by remember { mutableStateOf<TimeEntry?>(null) }
    Box(modifier) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val running = TimeTracking.runningTimers(model.data.entries)
            if (running.size > 1) {
                Heading(stringResource(R.string.time_running_list))
                val here = model.data.running?.id
                running.forEach { e ->
                    EntryRow(model, e, subtitleExtra = if (e.id == here) stringResource(R.string.timer_this_device) else null, onClick = { vm.continueHere(e) }, clickLabel = stringResource(R.string.timer_continue_here), onDelete = { confirmDelete = e }) {
                        IconButton(onClick = { vm.stopTimer(e) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop_this, title(model, e))) }
                    }
                }
            }
            // The shown day's entries, Toggl Track included (read only), as on the PC and the website.
            val dayList = TimeTracking.dayList(model.data.entries + model.state.toggl, day, model.zone)
            GroupSwitch(model.settings.groupByProject) { on -> vm.updateSettings { it.copy(groupByProject = on) } }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Format.dayLong(day).replaceFirstChar { it.titlecase() }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    Format.duration(TimeTracking.minutes(dayList, model.now), stringResource(R.string.hour_short)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (dayList.isEmpty()) {
                Text(
                    stringResource(R.string.time_day_none),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val dayRow: @Composable (TimeEntry) -> Unit = { e ->
                EntryRow(model, e, subtitleExtra = if (e.readOnly) stringResource(R.string.place_toggl) else null, onClick = { onOpenEntry(e) }, clickLabel = stringResource(R.string.action_open), onDelete = { confirmDelete = e }) {}
            }
            if (model.settings.groupByProject) {
                TimeGroups.byProject(dayList, model.settings.projects, model.now).forEach { g ->
                    GroupHeader(g.project?.name ?: stringResource(R.string.time_no_project), hexColor(g.project?.color), Format.duration(g.minutes, stringResource(R.string.hour_short)))
                    g.entries.forEach { dayRow(it) }
                }
            } else {
                dayList.forEach { dayRow(it) }
            }
            Heading(stringResource(R.string.time_recent))
            if (model.state.recentError) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.time_recent_error), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = vm::loadRecent) { Text(stringResource(R.string.action_retry)) }
                }
            }
            val recent = model.data.recent
            if (recent.isEmpty() && !model.state.recentError) {
                Text(
                    stringResource(R.string.time_recent_none),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val recentRow: @Composable (TimeEntry) -> Unit = { e ->
                EntryRow(model, e, subtitleExtra = null, onClick = { onOpenEntry(e) }, clickLabel = stringResource(R.string.action_edit), onDelete = { confirmDelete = e }) {
                    IconButton(onClick = { vm.restartEntry(e) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_restart)) }
                }
            }
            if (model.settings.groupByProject) {
                TimeGroups.byProject(recent, model.settings.projects, model.now).forEach { g ->
                    GroupHeader(g.project?.name ?: stringResource(R.string.time_no_project), hexColor(g.project?.color), Format.duration(g.minutes, stringResource(R.string.hour_short)))
                    g.entries.forEach { recentRow(it) }
                }
            } else {
                recent.forEach { recentRow(it) }
            }
        }
    }
    confirmDelete?.let { e ->
        DeleteEntryConfirm(e, onConfirm = {
            confirmDelete = null
            vm.deleteEntry(e) {}
        }, onDismiss = { confirmDelete = null })
    }
}

/** The "Per project groeperen" switch above the list of entries (synced setting groupByProject). */
@Composable
private fun GroupSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.time_group_by_project), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = on, onCheckedChange = null)
    }
}

/** A project block: colour dot, name and the total of its entries. */
@Composable
private fun GroupHeader(name: String, color: androidx.compose.ui.graphics.Color, total: String) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ColorDot(color, size = 12)
        Spacer(Modifier.width(16.dp))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(total, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun title(model: CalendarModel, e: TimeEntry): String = e.description.ifBlank { model.settings.project(e.projectId)?.name.orEmpty() }

@Composable
private fun Heading(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** One entry: project colour, description, project with date and times; open in Notion and delete as the settings allow. */
@Composable
private fun EntryRow(
    model: CalendarModel,
    e: TimeEntry,
    subtitleExtra: String?,
    onClick: () -> Unit,
    clickLabel: String,
    onDelete: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val project = model.settings.project(e.projectId)
    val zone = model.zone
    val day = Dates.dayOf(e.start, zone)
    // A running entry shows only its start, as on the PC ("16:30–28:42:10" read as a time range).
    val times = Format.time(e.start) + (e.end?.let { "–" + Format.time(it) } ?: "")
    val subtitle = listOfNotNull(project?.name, Format.shortDate(day) + " " + times, subtitleExtra).joinToString(" · ")
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 56.dp).clickable(onClickLabel = clickLabel, onClick = onClick).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorDot(hexColor(project?.color), size = 12)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title(model, e), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Two lines: next to three icon buttons on a phone one line cut off the times.
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val url = e.url
        if (model.settings.showNotionLink && url != null) {
            IconButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_in_notion)) }
        }
        if (model.settings.showArchiveAction && !e.readOnly) {
            val label = stringResource(if (e.running) R.string.timer_discard else R.string.action_delete)
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, label) }
        }
        trailing()
    }
}
