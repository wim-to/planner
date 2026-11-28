package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.DatePickerButton
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.TimePickerButton
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.TimerPrompt
import java.time.LocalDate
import androidx.compose.foundation.selection.toggleable

/** Tijd: edit a logged entry (description, day, start, end), stop a running one, or delete it. */
@Composable
fun TimeEntryDialog(entry: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val zone = model.zone
    var description by rememberSaveable { mutableStateOf(entry.description) }
    var day by rememberSaveable { mutableStateOf(Dates.dayOf(entry.start, zone).toString()) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.start, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(entry.end?.let { Dates.minuteOfDay(it, zone) } ?: Dates.minuteOfDay(model.now, zone)) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val d = LocalDate.parse(day)
    val valid = entry.running || endMin > startMin
    FullScreenDialog(
        title = stringResource(R.string.time_entry),
        confirm = stringResource(R.string.action_save),
        confirmEnabled = valid && !saving,
        onDismiss = onDismiss,
        onConfirm = {
            saving = true
            vm.saveEntry(entry, Dates.at(d, startMin, zone), if (entry.running) null else Dates.at(d, endMin, zone), description) { ok -> saving = false; if (ok) onDismiss() }
        },
        actions = { IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) } },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(model.settings.project(entry.projectId)?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.field_description)) }, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerButton(stringResource(R.string.field_date), d, Format.dayMedium(d), { day = it.toString() })
                TimePickerButton(stringResource(R.string.field_start), startMin, { startMin = it })
                if (!entry.running) TimePickerButton(stringResource(R.string.field_end), endMin, { endMin = it })
            }
            if (!valid) Text(stringResource(R.string.error_end_before_start), color = MaterialTheme.colorScheme.error)
            if (entry.running) {
                Text(stringResource(R.string.timer_running_for, TimeTracking.clock(model.now - entry.start)), style = MaterialTheme.typography.titleMedium)
                Button(onClick = { vm.stopTimer(entry) { }; onDismiss() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.timer_stop)) }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(stringResource(R.string.delete_entry_title), entry.description, stringResource(R.string.action_delete), onConfirm = {
            confirmDelete = false
            vm.deleteEntry(entry) { ok -> if (ok) onDismiss() }
        }, onDismiss = { confirmDelete = false })
    }
}

/** A new timer without a task: omschrijving and project (opdracht is asked at Stop when needed). */
@Composable
fun NewTimerDialog(model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val projects = model.settings.projects.filter { it.time?.ready == true }
    var description by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf(projects.firstOrNull()?.id) }
    val required = model.settings.project(project)?.time?.descriptionRequired == true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_timer)) },
        text = {
            if (projects.isEmpty()) {
                Text(stringResource(R.string.notice_time_not_set_up))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        description,
                        { description = it },
                        label = { Text(stringResource(if (required) R.string.field_description_required else R.string.field_description)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ChoiceField(
                        label = stringResource(R.string.field_project),
                        value = model.settings.project(project)?.name.orEmpty(),
                        options = projects,
                        optionLabel = { it.name },
                        onChoose = { project = it.id },
                        leading = { ColorDot(hexColor(it.color)) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { project?.let { vm.startTimer(it, description.trim(), null) }; onDismiss() },
                enabled = project != null && (!required || description.isNotBlank()),
            ) { Text(stringResource(R.string.timer_start)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** "Timer wisselen?" and the opdracht picker at Stop. */
@Composable
fun TimerPromptDialog(prompt: TimerPrompt, vm: PlannerViewModel) {
    when (prompt) {
        is TimerPrompt.Switch -> AlertDialog(
            onDismissRequest = vm::dismissPrompt,
            title = { Text(stringResource(R.string.timer_switch_title)) },
            text = { Text(stringResource(R.string.timer_switch_body, prompt.running.description.ifBlank { "…" }, prompt.description.ifBlank { "…" })) },
            confirmButton = { TextButton(onClick = vm::confirmSwitch) { Text(stringResource(R.string.timer_switch_confirm)) } },
            dismissButton = { TextButton(onClick = vm::dismissPrompt) { Text(stringResource(R.string.action_cancel)) } },
        )
        is TimerPrompt.PickOpdracht -> {
            var pick by remember { mutableStateOf<String?>(null) }
            AlertDialog(
                onDismissRequest = vm::dismissPrompt,
                title = { Text(stringResource(R.string.opdracht_title)) },
                text = {
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(prompt.options.size) { i ->
                            val (id, name) = prompt.options[i]
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(pick == id, onClick = { pick = id }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(pick == id, null)
                                Text(name, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { pick?.let(vm::stopWithOpdracht) }, enabled = pick != null) { Text(stringResource(R.string.timer_stop)) } },
                dismissButton = { TextButton(onClick = vm::dismissPrompt) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
    }
}

/** What a quick add starts with (from "+ Taak" or a shared link). */
data class QuickAdd(val title: String = "", val link: String? = null)

/** "+ Taak": project, its Notion database or ClickUp list, title, optional deadline and planning. */
@Composable
fun QuickAddDialog(start: QuickAdd, model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val zone = model.zone
    val targets = model.settings.projects.flatMap { p ->
        p.sources.filter { it is NotionSource || (it is ClickUpSource && it.level == "list") }.map { p to it }
    }
    var target by remember { mutableStateOf(targets.firstOrNull()) }
    var title by rememberSaveable { mutableStateOf(start.title) }
    var link by rememberSaveable { mutableStateOf(start.link.orEmpty()) }
    var deadline by remember { mutableStateOf<LocalDate?>(null) }
    var plan by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf(Dates.dayOf(model.now, zone)) }
    var startMin by remember { mutableIntStateOf(9 * 60) }
    var saving by remember { mutableStateOf(false) }
    FullScreenDialog(
        title = stringResource(R.string.quick_add_task),
        confirm = stringResource(R.string.action_add),
        confirmEnabled = target != null && title.isNotBlank() && !saving,
        onDismiss = onDismiss,
        onConfirm = {
            val (p, src) = target ?: return@FullScreenDialog
            saving = true
            val pl = if (plan) Plan(Dates.at(day, startMin, zone), Dates.at(day, startMin, zone) + Dates.HOUR, false) else null
            vm.createTask(p.id, src.key, title.trim(), link.trim().ifEmpty { null }, deadline, pl) { ok -> saving = false; if (ok) onDismiss() }
        },
    ) {
        if (targets.isEmpty()) {
            Text(stringResource(R.string.quick_add_no_source), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@FullScreenDialog
        }
        ChoiceField(
            label = stringResource(R.string.field_where),
            value = target?.let { "${it.first.name}: ${it.second.title}" }.orEmpty(),
            options = targets,
            optionLabel = { "${it.first.name}: ${it.second.title}" },
            onChoose = { target = it },
            leading = { ColorDot(hexColor(it.first.color)) },
        )
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.field_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(link, { link = it }, label = { Text(stringResource(R.string.field_link)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.field_deadline), Modifier.weight(1f))
                DatePickerButton(stringResource(R.string.field_deadline), deadline, deadline?.let(Format::dayMedium) ?: stringResource(R.string.none), { deadline = it })
                if (deadline != null) TextButton(onClick = { deadline = null }) { Text(stringResource(R.string.action_clear)) }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(plan, role = Role.Switch) { plan = it }, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.quick_add_plan), Modifier.weight(1f))
                Switch(plan, onCheckedChange = null)
            }
            if (plan) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePickerButton(stringResource(R.string.field_date), day, Format.dayMedium(day), { day = it })
                    TimePickerButton(stringResource(R.string.field_start), startMin, { startMin = it })
                }
            }
        }
    }
}
