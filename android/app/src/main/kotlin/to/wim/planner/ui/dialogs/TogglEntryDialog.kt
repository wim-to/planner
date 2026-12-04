package to.wim.planner.ui.dialogs

import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import to.wim.planner.ui.components.ErrorText
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import to.wim.planner.data.model.TogglEdit
import to.wim.planner.data.model.TogglProject
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.TimeText
import to.wim.planner.viewmodel.PlannerViewModel
import java.time.LocalDate

/**
 * A Toggl Track entry (spec "Toggl Track"), laid out like a Notion time entry: Omschrijving, the
 * Toggl project (the projects of its workspace, or none), date, start and, when stopped, end with
 * the length. Opslaan writes it to Toggl, Verwijderen deletes it there (after a question) and
 * "Openen in Toggl" opens Toggl's timer page (Toggl has no link to a single entry). Planner starts
 * and stops no Toggl timers.
 */
@Composable
fun TogglEntryDialog(entry: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val zone = model.zone
    val project = model.settings.project(entry.projectId)
    val running = entry.running
    var description by rememberSaveable { mutableStateOf(entry.description) }
    var day by rememberSaveable { mutableStateOf(Dates.dayOf(entry.start, zone).toString()) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.start, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.end ?: model.now, zone)) }
    var projectId by rememberSaveable { mutableLongStateOf(entry.togglProjectId ?: 0L) }
    var taskId by rememberSaveable { mutableLongStateOf(entry.togglTaskId ?: 0L) }
    var billable by rememberSaveable { mutableStateOf(entry.billable ?: false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // What the form opened with, to know whether closing would lose a change.
    val opened = rememberSaveable { listOf(description, day, startMin, endMin, projectId, taskId, billable).joinToString("|") }
    // A running timer's clock, to the second.
    val tick by vm.now.collectAsState()

    val d = LocalDate.parse(day)
    val start = Dates.at(d, startMin, zone)
    val end = if (running) null else Dates.at(d, endMin, zone)
    val edit = TogglEdit(description, projectId.takeIf { it > 0 }, start, end, taskId.takeIf { it > 0 }, billable)
    val valid = Toggl.validEdit(edit, running) && (!running || start <= tick)
    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = valid,
        filledConfirm = true,
        saving = saving,
        dirty = listOf(description, day, startMin, endMin, projectId).joinToString("|") != opened,
        onDismiss = onDismiss,
        onConfirm = {
            saving = true
            vm.saveTogglEntry(entry, edit) { ok ->
                saving = false
                if (ok) onDismiss()
            }
        },
        actions = {
            if (running) {
                IconButton(onClick = { saving = true; vm.stopTogglTimer(entry) { ok -> saving = false; if (ok) onDismiss() } }, enabled = !saving) {
                    Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop))
                }
            }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
        },
    ) {
        PlainField(
            description,
            { description = it },
            stringResource(R.string.description_hint),
            Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            style = MaterialTheme.typography.headlineSmall,
            singleLine = false,
        )
        FormDivider()
        val cfg = project?.toggl
        if (cfg != null) TileGroup { Tile(padding = PaddingValues(vertical = 8.dp)) {
            val own = entry.togglProjectId?.let { TogglProject(it, entry.togglProjectName.orEmpty()) }
            TogglFields(
                cfg,
                vm,
                projectId,
                taskId,
                billable,
                { p, t, b ->
                    projectId = p
                    taskId = t
                    billable = b
                },
                PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                own = own,
            )
        } }
        FormDivider()
        TileGroup {
        FormRow(Icons.Outlined.Schedule) {
            DateText(stringResource(R.string.field_date), d, Format.dayMedium(d), { day = it.toString() }, modifier = Modifier.weight(1f))
        }
        FormRow(null) {
            Text(stringResource(R.string.timer_started_at), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TimeText(stringResource(R.string.timer_started_at), startMin, { startMin = it })
        }
        if (!running) {
            FormRow(null) {
                Text(stringResource(R.string.field_end), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TimeText(stringResource(R.string.field_end), endMin, { endMin = it })
            }
        }
        FormRow(Icons.Outlined.Timer) {
            val minutes = (((end ?: tick) - start).coerceAtLeast(0)) / Dates.MINUTE
            val length = Format.duration(minutes, stringResource(R.string.hour_short))
            Text(
                stringResource(R.string.toggl_entry_duration) + ": " + length +
                    if (running) " · " + stringResource(R.string.toggl_entry_running) + " " + TimeTracking.clock(tick - start) else "",
            )
        }
        if (!valid) Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
        }
        FormDivider()
        FilledTonalButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Toggl.TIMER_URL.toUri())) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).heightIn(min = 48.dp),
        ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.toggl_edit))
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.toggl_delete_title),
            stringResource(R.string.toggl_delete_text),
            stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                vm.deleteTogglEntry(entry) { ok -> if (ok) onDismiss() }
            },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}
