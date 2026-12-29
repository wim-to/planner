package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.ProjectLine
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.TimerWhenRow
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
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
    // The day picked for a running timer's start ([TimeTracking.pickedDay]).
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.start, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.end ?: if (running) model.now else entry.start, zone)) }
    var projectId by rememberSaveable { mutableLongStateOf(entry.togglProjectId ?: 0L) }
    var taskId by rememberSaveable { mutableLongStateOf(entry.togglTaskId ?: 0L) }
    var billable by rememberSaveable { mutableStateOf(entry.billable ?: false) }
    var saving by rememberKept { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmNextDay by rememberSaveable { mutableStateOf(false) }
    // What the form opened with, to know whether closing would lose a change.
    var seen by rememberKept { mutableStateOf(entry) }
    var endMin0 by rememberSaveable { mutableIntStateOf(endMin) }
    val filled = listOf(description, day, startMin, endMin, projectId, taskId, billable)
    fun of(e: TimeEntry) = listOf(e.description, Dates.dayOf(e.start, zone).toString(), Dates.minuteOfDay(e.start, zone), endMin0, e.togglProjectId ?: 0L, e.togglTaskId ?: 0L, e.billable ?: false)
    // What Toggl says now, for every field that was not changed here.
    LaunchedEffect(entry) {
        if (seen == entry) return@LaunchedEffect
        description = TimeTracking.follow(description, seen.description, entry.description)
        if (day == Dates.dayOf(seen.start, zone).toString() && startMin == Dates.minuteOfDay(seen.start, zone)) {
            day = Dates.dayOf(entry.start, zone).toString()
            startMin = Dates.minuteOfDay(entry.start, zone)
        }
        entry.end?.let {
            val now = Dates.minuteOfDay(it, zone)
            endMin = TimeTracking.follow(endMin, endMin0, now)
            endMin0 = now
        }
        projectId = TimeTracking.follow(projectId, seen.togglProjectId ?: 0L, entry.togglProjectId ?: 0L)
        taskId = TimeTracking.follow(taskId, seen.togglTaskId ?: 0L, entry.togglTaskId ?: 0L)
        billable = TimeTracking.follow(billable, seen.billable ?: false, entry.billable ?: false)
        seen = entry
    }
    // A running timer's clock, to the second.
    val tick by vm.now.collectAsState()

    val d = LocalDate.parse(day)
    val start = TimeTracking.editedStart(entry.start, d, startMin, zone)
    val end = if (running) null else TimeTracking.editedEnd(entry.start, entry.end, d, startMin, endMin, zone) ?: start
    val edit = TogglEdit(description, projectId.takeIf { it > 0 }, start, end, taskId.takeIf { it > 0 }, billable)
    val valid = (Toggl.validEdit(edit, running) || (start == entry.start && end == (entry.end ?: entry.start))) && (!running || start <= tick)
    val save = {
        saving = true
        vm.saveTogglEntry(entry, edit) { ok ->
            saving = false
            if (ok) onDismiss()
        }
    }
    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = valid,
        saving = saving,
        dirty = filled != of(seen),
        onDismiss = onDismiss,
        onConfirm = {
            // An end that moves to the next day here is asked about, as for a Notion time entry.
            val over = { a: Long, b: Long? -> b != null && Dates.dayOf(b, zone) != Dates.dayOf(a, zone) }
            if (over(start, end) && !over(entry.start, entry.end)) confirmNextDay = true else save()
        },
        actions = {
            // As the event's "Open in Google": Toggl's timer page (Toggl has no link to one entry).
            IconTooltip(stringResource(R.string.toggl_edit)) { IconButton(onClick = { context.openWeb(Toggl.TIMER_URL) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.toggl_edit)) } }
            if (running) {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { saving = true; vm.stopTogglTimer(entry, edit.takeIf { filled != of(seen) }) { ok -> saving = false; if (ok) onDismiss() } }, enabled = !saving && valid) {
                    Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop))
                }
            }
        },
        onDelete = { confirmDelete = true },
    ) {
        PlainField(
            description,
            { description = it },
            stringResource(R.string.event_title_hint),
            Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            style = MaterialTheme.typography.headlineSmall,
            singleLine = false,
        )
        ProjectLine(hexColor(project?.color), project?.name.orEmpty(), Place.TOGGL)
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
        // The day and times in one row and the picker of a task's planning (Wim, 2026-12-06).
        FormRow(Icons.Outlined.Schedule) {
            TimerWhenRow(
                d,
                startMin,
                if (running) null else endMin,
                Dates.dayOf(model.now, zone),
                { pd, ps, pe ->
                    if (running && (pd != d || ps != startMin)) {
                        // Later than now on a running timer: it started yesterday (as a Notion timer).
                        val on = TimeTracking.pickedDay(pd, d, picked?.let(LocalDate::parse), startMin, tick, zone)
                        picked = on.toString()
                        day = Dates.dayOf(TimeTracking.startAt(ps, tick, zone, on), zone).toString()
                    } else day = pd.toString()
                    startMin = ps
                    pe?.let { endMin = it }
                },
                Modifier.weight(1f),
                endRequired = !running,
                withEnd = !running,
                endNextDay = true,
                maxDay = null,
            )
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
    }
    if (confirmNextDay) {
        ConfirmDialog(
            stringResource(R.string.timer_next_day_title),
            stringResource(R.string.timer_next_day_body),
            stringResource(R.string.timer_next_day),
            onConfirm = {
                confirmNextDay = false
                save()
            },
            onDismiss = { confirmNextDay = false },
            dismiss = stringResource(R.string.timer_edit_end),
        )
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
