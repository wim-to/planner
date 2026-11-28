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
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.TimeText
import to.wim.planner.ui.components.OptionalTime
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

/**
 * Tijd: edit a time entry, running or logged, laid out like the event form: description, project,
 * opdracht (when the project has that relation), date, start and (when stopped) end. A running
 * entry has "Stoppen", which saves the edits first; Bewaren saves without stopping.
 */
@Composable
fun TimeEntryDialog(entry: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val zone = model.zone
    val project = model.settings.project(entry.projectId)
    val cfg = project?.time
    val opdracht0 = entry.opdrachtIds.firstOrNull().orEmpty()
    var description by rememberSaveable { mutableStateOf(entry.description) }
    var day by rememberSaveable { mutableStateOf(Dates.dayOf(entry.start, zone).toString()) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.start, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(entry.end?.let { Dates.minuteOfDay(it, zone) } ?: Dates.minuteOfDay(model.now, zone)) }
    var opdracht by rememberSaveable { mutableStateOf(opdracht0) }
    // "Stoppen om" of a running timer; null stops now.
    var stopMin by rememberSaveable { mutableStateOf<Int?>(null) }
    var options by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(entry.projectId) { if (cfg?.opdracht != null) options = vm.opdrachtOptions(entry) }
    val d = LocalDate.parse(day)
    val start = Dates.at(d, startMin, zone)
    val valid = if (entry.running) start <= model.now else endMin > startMin
    // Only a changed opdracht is written; "" clears it.
    val opdrachtArg = opdracht.takeIf { cfg?.opdracht != null && it != opdracht0 }
    val required = cfg?.descriptionRequired == true
    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = valid && !saving,
        filledConfirm = true,
        onDismiss = onDismiss,
        onConfirm = {
            saving = true
            vm.saveEntry(entry, start, if (entry.running) null else Dates.at(d, endMin, zone), description, opdrachtArg) { ok -> saving = false; if (ok) onDismiss() }
        },
        actions = {
            // A running timer is discarded, never blocked by what a stop would require.
            val label = stringResource(if (TimeTracking.deleteConfirm(entry) == TimeTracking.DeleteConfirm.DISCARD_TIMER) R.string.timer_discard else R.string.action_delete)
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, label) }
        },
    ) {
        PlainField(
            description,
            { description = it },
            stringResource(if (required) R.string.field_description_required else R.string.description_hint),
            Modifier.fillMaxWidth().padding(start = FormIndent, end = 16.dp),
            style = MaterialTheme.typography.headlineSmall,
            singleLine = false,
        )
        if (entry.running) {
            FormRow(Icons.Outlined.Timer) {
                Text(
                    TimeTracking.clock(model.now - start),
                    Modifier.weight(1f).semantics { contentDescription = "" },
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                )
                Button(
                    onClick = {
                        saving = true
                        val end = stopMin?.let { TimeTracking.stopAt(start, it, System.currentTimeMillis(), zone) }
                        vm.saveAndStop(entry, start, description, opdrachtArg, end) { ok -> saving = false; if (ok) onDismiss() }
                    },
                    enabled = valid && !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Stop, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.timer_stop))
                }
            }
        }
        FormDivider()
        FormRow(null, leading = { ColorDot(hexColor(project?.color), size = 14) }) {
            Text(project?.name.orEmpty(), style = MaterialTheme.typography.bodyLarge)
        }
        if (cfg?.opdracht != null) {
            val list = options
            val name = list?.firstOrNull { it.first == opdracht }?.second
            MenuRow(
                icon = Icons.Outlined.WorkOutline,
                label = stringResource(R.string.opdracht),
                options = listOf("") + list.orEmpty().map { it.first },
                optionLabel = { id -> if (id.isEmpty()) stringResource(R.string.none) else list?.firstOrNull { it.first == id }?.second.orEmpty() },
                onChoose = { opdracht = it },
                enabled = list != null,
            ) {
                Text(
                    when {
                        opdracht.isEmpty() -> stringResource(R.string.opdracht_none)
                        name != null -> name
                        else -> "…"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (opdracht.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        FormDivider()
        FormRow(Icons.Outlined.Schedule) {
            DateText(stringResource(R.string.field_date), d, Format.dayMedium(d), { day = it.toString() }, modifier = Modifier.weight(1f))
        }
        FormRow(null) {
            Text(stringResource(R.string.field_start), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TimeText(stringResource(R.string.field_start), startMin, { startMin = it })
        }
        if (entry.running) {
            FormRow(null) {
                OptionalTime(stringResource(R.string.timer_stop_at), stringResource(R.string.timer_stop_at_hint), stopMin, Dates.minuteOfDay(model.now, zone)) { stopMin = it }
            }
        }
        if (!entry.running) {
            FormRow(null) {
                Text(stringResource(R.string.field_end), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TimeText(stringResource(R.string.field_end), endMin, { endMin = it })
            }
        }
        if (!valid) Text(stringResource(R.string.error_end_before_start), Modifier.padding(start = FormIndent, end = 16.dp), color = MaterialTheme.colorScheme.error)
    }
    if (confirmDelete) {
        DeleteEntryConfirm(entry, onConfirm = {
            confirmDelete = false
            vm.deleteEntry(entry) { ok -> if (ok) onDismiss() }
        }, onDismiss = { confirmDelete = false })
    }
}

/** "Timer verwijderen?" for a running timer (nothing is recorded), "Tijd verwijderen?" for a logged entry. */
@Composable
fun DeleteEntryConfirm(entry: TimeEntry, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    when (TimeTracking.deleteConfirm(entry)) {
        TimeTracking.DeleteConfirm.DISCARD_TIMER -> ConfirmDialog(
            stringResource(R.string.timer_discard_title),
            stringResource(R.string.timer_discard_body),
            stringResource(R.string.timer_discard),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
        TimeTracking.DeleteConfirm.DELETE_ENTRY -> ConfirmDialog(stringResource(R.string.delete_entry_title), entry.description, stringResource(R.string.action_delete), onConfirm = onConfirm, onDismiss = onDismiss)
    }
}

/** Cancel and "Timer verwijderen" side by side, for a prompt that blocks a stop. */
@Composable
private fun CancelOrDiscard(entry: TimeEntry, vm: PlannerViewModel) {
    var confirm by remember { mutableStateOf(false) }
    Row {
        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.timer_discard)) }
        TextButton(onClick = vm::dismissPrompt) { Text(stringResource(R.string.action_cancel)) }
    }
    if (confirm) DeleteEntryConfirm(entry, onConfirm = { confirm = false; vm.discardTimer(entry) }, onDismiss = { confirm = false })
}

/** A new timer without a task: omschrijving and project (opdracht is asked at Stop when needed). */
@Composable
fun NewTimerDialog(model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val projects = model.settings.projects.filter { it.time?.ready == true }
    var description by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf(projects.firstOrNull()?.id) }
    // "Begonnen om"; null starts now.
    var since by rememberSaveable { mutableStateOf<Int?>(null) }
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OptionalTime(stringResource(R.string.timer_started_at), stringResource(R.string.timer_started_at_hint), since, Dates.minuteOfDay(model.now, model.zone)) { since = it }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val start = since?.let { TimeTracking.startAt(it, System.currentTimeMillis(), model.zone) }
                    project?.let { vm.startTimer(it, description.trim(), null, start) }
                    onDismiss()
                },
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
                dismissButton = { CancelOrDiscard(prompt.entry, vm) },
            )
        }
        is TimerPrompt.NeedDescription -> {
            var text by rememberSaveable { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = vm::dismissPrompt,
                title = { Text(stringResource(R.string.timer_description_title)) },
                text = {
                    OutlinedTextField(
                        text,
                        { text = it },
                        label = { Text(stringResource(R.string.field_description_required)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = { TextButton(onClick = { vm.stopWithDescription(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.timer_stop)) } },
                dismissButton = { CancelOrDiscard(prompt.entry, vm) },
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
                if (deadline != null) IconButton(onClick = { deadline = null }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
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
