package to.wim.planner.ui.dialogs

import to.wim.planner.ui.components.PanelAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.ArrowDropDownCircle
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.vector.ImageVector
import to.wim.planner.data.model.ExtraDef
import to.wim.planner.ui.components.SheetRow
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.ErrorText
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import to.wim.planner.data.model.NewKinds
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.WhenRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.ui.components.ExtraFieldInputs
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglChoice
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
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.TaskSource
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.Task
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
import to.wim.planner.data.model.PlanForm
import to.wim.planner.data.model.PlanFields
import to.wim.planner.data.model.CalEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.SuggestionChip

/**
 * Tijd: edit a time entry, running or logged, laid out like the event form: description, project,
 * opdracht (when the project has that relation), date, start and (when stopped) end. A running
 * entry has "Stoppen", which saves the edits first; Opslaan saves without stopping.
 */
@Composable
fun TimeEntryDialog(entry: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onOpenTask: (Task) -> Unit, onDismiss: () -> Unit) {
    val zone = model.zone
    val context = LocalContext.current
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
    val endMin0 = rememberSaveable { endMin }
    var options by rememberKept { mutableStateOf<List<Pair<String, String>>?>(null) }
    var info by rememberKept { mutableStateOf<PlannerRepository.ExtraInfo?>(null) }
    var extras by rememberKept { mutableStateOf(entry.extraValues) }
    // Fields changed here and not saved yet: a reload (the 60 s poll) never overwrites them.
    val dirty = rememberKept { mutableStateListOf<String>() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmNextDay by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    // A running timer's clock, to the second.
    val tick by vm.now.collectAsState()
    LaunchedEffect(entry.projectId) { if (cfg?.opdracht != null) options = vm.opdrachtOptions(entry) }
    LaunchedEffect(entry.projectId) {
        val i = vm.extraInfo(entry.projectId)
        info = i
        extras = ExtraFields.initialValues(i.defs, extras)
    }
    // What Notion says now, for every field that is not being edited.
    LaunchedEffect(entry) {
        if ("description" !in dirty) description = entry.description
        if ("start" !in dirty) {
            day = Dates.dayOf(entry.start, zone).toString()
            startMin = Dates.minuteOfDay(entry.start, zone)
        }
        extras = extras + entry.extraValues.filterKeys { "x:$it" !in dirty }
    }
    val d = LocalDate.parse(day)
    val start = Dates.at(d, startMin, zone)
    val valid = if (entry.running) start <= tick else endMin > startMin
    // Only a changed opdracht is written; "" clears it.
    val opdrachtArg = opdracht.takeIf { cfg?.opdracht != null && it != opdracht0 }
    val required = cfg?.descriptionRequired == true
    val running = entry.running
    val latest by rememberUpdatedState(entry)

    // A running timer saves itself while it is edited (as Time Tracker): the description 800 ms
    // after the last keystroke (an emptied one only on Done, closing or Stop), the start and the
    // extra fields 600 ms after a change.
    fun saveDescription() {
        if (!running || "description" !in dirty || description.trim() == latest.description.trim()) return
        val sent = description
        vm.autoSave(latest, description = sent) { ok -> if (ok && description == sent) dirty.remove("description") }
    }
    LaunchedEffect(description) {
        if (!running || "description" !in dirty) return@LaunchedEffect
        delay(TimeTracking.DESCRIPTION_AUTOSAVE_DELAY_MS)
        if (TimeTracking.shouldAutoSaveDescription(description, latest.description)) saveDescription()
    }
    LaunchedEffect(start) {
        if (!running || "start" !in dirty || !valid) return@LaunchedEffect
        delay(ExtraFields.AUTOSAVE_DELAY_MS)
        val sent = start
        vm.autoSave(latest, start = sent) { ok -> if (ok && Dates.at(LocalDate.parse(day), startMin, zone) == sent) dirty.remove("start") }
    }
    LaunchedEffect(extras) {
        val changed = dirty.filter { it.startsWith("x:") }.map { it.removePrefix("x:") }
        if (!running || changed.isEmpty()) return@LaunchedEffect
        delay(ExtraFields.AUTOSAVE_DELAY_MS)
        val sent = changed.associateWith { extras[it].orEmpty() }
        vm.autoSave(latest, extraValues = sent) { ok -> if (ok) sent.forEach { (k, v) -> if (extras[k].orEmpty() == v) dirty.remove("x:$k") } }
    }
    val close = {
        // Closing counts as leaving the field: an emptied description is saved now.
        saveDescription()
        onDismiss()
    }
    val stop = {
        saving = true
        val end = stopMin?.let { TimeTracking.stopAt(start, it, System.currentTimeMillis(), zone) }
        vm.saveAndStop(latest, start, description, opdrachtArg, end, extras) { ok -> saving = false; if (ok) onDismiss() }
    }
    val missing = info?.let { ExtraFields.missingRequired(it.defs, extras) }.orEmpty()
    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = valid,
        saving = saving,
        // A running timer saves itself as it is edited; a logged entry asks before changes are lost.
        dirty = !running && (dirty.isNotEmpty() || endMin != endMin0 || opdracht != opdracht0),
        onDismiss = close,
        onConfirm = {
            saving = true
            vm.saveEntry(entry, start, if (running) null else Dates.at(d, endMin, zone), description, opdrachtArg, extras.takeIf { info?.defs?.isNotEmpty() == true }) { ok ->
                saving = false
                if (ok) {
                    dirty.clear()
                    onDismiss()
                }
            }
        },
        actions = {
            // ▶ starts a stopped entry again (as Time Tracker's Recent).
            if (!running) IconButton(onClick = { vm.restartEntry(entry); onDismiss() }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_restart)) }
            val url = entry.url
            if (model.settings.showNotionLink && url != null) {
                IconButton(onClick = { context.openWeb(url) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_in_notion)) }
            }
        },
        // A running timer is discarded, never blocked by what a stop would require.
        onDelete = if (model.settings.showArchiveAction) ({ confirmDelete = true }) else null,
        deleteLabel = stringResource(if (TimeTracking.deleteConfirm(entry) == TimeTracking.DeleteConfirm.DISCARD_TIMER) R.string.timer_discard else R.string.action_delete),
    ) {
        PlainField(
            description,
            {
                description = it
                if ("description" !in dirty) dirty += "description"
            },
            stringResource(if (required) R.string.field_description_required else R.string.description_hint),
            Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            style = MaterialTheme.typography.headlineSmall,
            singleLine = false,
        )
        if (running) TileGroup {
            FormRow(Icons.Outlined.Timer) {
                Text(
                    TimeTracking.clock(tick - start),
                    Modifier.weight(1f).semantics { contentDescription = "" },
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                )
                // Opslaan is the form's one filled button.
                FilledTonalButton(
                    onClick = { if (TimeTracking.stopAtNextDay(start, stopMin, zone)) confirmNextDay = true else stop() },
                    enabled = valid && !saving,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Stop, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.timer_stop))
                }
            }
        }
        FormDivider()
        TileGroup {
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
        // The task it is linked to, the other way round from the task screen's time list: a tap opens
        // the task, or its page in Notion when the task is not among the loaded ones.
        val titles by vm.pageTitles.collectAsState()
        val linked = TimeTracking.linkedTasks(entry, model.data.tasks, titles)
        val unknown = linked.filter { it.task == null }.map { it.id }
        LaunchedEffect(unknown) { if (unknown.isNotEmpty()) vm.loadPageTitles(unknown.associateWith { cfg?.acct }) }
        linked.forEach { l ->
            FormRow(
                Icons.Outlined.TaskAlt,
                onClick = { l.task?.let(onOpenTask) ?: context.openWeb("https://www.notion.so/" + l.id) },
            ) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(stringResource(R.string.kind_task), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(l.title ?: "…", style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        }
        FormDivider()
        TileGroup {
        FormRow(Icons.Outlined.Schedule) {
            DateText(stringResource(R.string.field_date), d, Format.dayMedium(d), {
                day = it.toString()
                if ("start" !in dirty) dirty += "start"
            }, modifier = Modifier.weight(1f))
        }
        FormRow(null) {
            Text(stringResource(R.string.timer_started_at), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TimeText(stringResource(R.string.timer_started_at), startMin, {
                startMin = it
                if ("start" !in dirty) dirty += "start"
            })
        }
        if (running) {
            FormRow(null) {
                OptionalTime(stringResource(R.string.timer_stop_at), stringResource(R.string.timer_stop_at_hint), stopMin, Dates.minuteOfDay(model.now, zone)) { stopMin = it }
            }
        }
        if (!running) {
            FormRow(null) {
                Text(stringResource(R.string.field_end), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TimeText(stringResource(R.string.field_end), endMin, { endMin = it })
            }
        }
        if (!valid) Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
        }
        info?.let { i ->
            if (i.defs.isNotEmpty() || i.missing > 0) {
                FormDivider()
                TileGroup { Tile(padding = PaddingValues(vertical = 8.dp)) {
                ExtraFieldInputs(
                    i.defs,
                    extras,
                    { name, v ->
                        extras = extras + (name to v)
                        if ("x:$name" !in dirty) dirty += "x:$name"
                    },
                    invalid = if (running) missing else emptyList(),
                    missing = i.missing,
                    optionsFailed = i.optionsFailed,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                )
                } }
            }
        }
    }
    if (confirmDelete) {
        DeleteEntryConfirm(entry, onConfirm = {
            confirmDelete = false
            vm.deleteEntry(entry) { ok -> if (ok) onDismiss() }
        }, onDismiss = { confirmDelete = false })
    }
    if (confirmNextDay) {
        // As Time Tracker: an end before the start time is the next day, after a question.
        ConfirmDialog(
            stringResource(R.string.timer_next_day_title),
            stringResource(R.string.timer_next_day_body),
            stringResource(R.string.timer_next_day),
            onConfirm = {
                confirmNextDay = false
                stop()
            },
            onDismiss = { confirmNextDay = false },
            dismiss = stringResource(R.string.timer_edit_end),
        )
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
            destructive = true,
        )
        TimeTracking.DeleteConfirm.DELETE_ENTRY -> ConfirmDialog(stringResource(R.string.delete_entry_title), entry.description, stringResource(R.string.action_delete), onConfirm = onConfirm, onDismiss = onDismiss)
    }
}

/** "Timer verwijderen" next to Annuleren, for a prompt that blocks a stop; it asks first. */
@Composable
private fun discardAction(entry: TimeEntry, vm: PlannerViewModel): PanelAction {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) DeleteEntryConfirm(entry, onConfirm = { confirm = false; vm.discardTimer(entry) }, onDismiss = { confirm = false })
    return PanelAction(stringResource(R.string.timer_discard)) { confirm = true }
}

/** The projects a timer can go in: time tracking set up. */
private fun timeProjects(model: CalendarModel) = model.settings.projects.filter { it.time?.ready == true }

/**
 * "+" → Timer, no time picked: "Nu starten" with omschrijving, project, "Starttijd" and the
 * extra fields (opdracht is asked at Stop when needed). A bottom sheet, as every form.
 */
@Composable
fun NewTimerSheet(model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit, task: Task? = null) {
    // Projects with a Notion time database or Toggl Track.
    val projects = NewKinds.timerProjects(model.settings.projects)
    // From a task's panel: its title and project, and the timer is linked to the task.
    val fromTask = NewKinds.timerTask(task, projects.map { it.id })
    var description by rememberSaveable { mutableStateOf(fromTask?.title.orEmpty()) }
    var project by rememberSaveable { mutableStateOf(fromTask?.projectId ?: projects.firstOrNull()?.id) }
    var chosen by rememberSaveable { mutableStateOf(fromTask != null) }
    // The task the timer is linked to: from the task's panel, or picked here (Wim, 2026-12-05).
    var taskId by rememberSaveable { mutableStateOf(fromTask?.id) }
    var pickingTask by rememberSaveable { mutableStateOf(false) }
    val linkable = NewKinds.timerLinkable(model.data.tasks.filter { model.taskVisible(it) || it.id == fromTask?.id }, project)
    val linkedTask = (linkable.firstOrNull { it.id == taskId } ?: fromTask?.takeIf { it.id == taskId && it.projectId == project })
    // "Starttijd" as chosen; null shows the current time and starts now.
    var since by rememberSaveable { mutableStateOf<Int?>(null) }
    // "Datum", as on the edit screen: today until another day is picked.
    var startDay by rememberSaveable { mutableStateOf<String?>(null) }
    var info by rememberKept { mutableStateOf<PlannerRepository.ExtraInfo?>(null) }
    var extras by rememberKept { mutableStateOf<Map<String, String>>(emptyMap()) }
    // The opdracht choices (null while loading); "" leaves the choice for Stop, as on the web.
    var opdrachten by rememberKept { mutableStateOf<List<Pair<String, String>>?>(null) }
    var opdracht by rememberSaveable { mutableStateOf("") }
    // The project the fields above were loaded for: a rotation keeps them instead of loading again.
    var loadedFor by rememberSaveable { mutableStateOf<String?>(null) }
    var opdrachtenFor by rememberSaveable { mutableStateOf<String?>(null) }
    // The project of the last timer started on this device, until another one is chosen.
    LaunchedEffect(Unit) {
        val last = vm.lastTimeProject()
        if (!chosen && projects.any { it.id == last }) project = last
    }
    LaunchedEffect(project) {
        if (project != null && loadedFor == project && info != null) return@LaunchedEffect
        info = null
        val p = project ?: return@LaunchedEffect
        val i = vm.extraInfo(p)
        info = i
        extras = ExtraFields.initialValues(i.defs)
        loadedFor = p
    }
    val withOpdracht = model.settings.project(project)?.time?.opdracht != null
    LaunchedEffect(project, withOpdracht) {
        val key = "$project/$withOpdracht"
        if (opdrachtenFor == key && opdrachten != null) return@LaunchedEffect
        opdrachten = null
        opdracht = ""
        val p = project ?: return@LaunchedEffect
        opdrachten = if (withOpdracht) vm.opdrachtChoices(p) else emptyList()
        opdrachtenFor = key
    }
    val required = model.settings.project(project)?.time?.descriptionRequired == true
    // A Toggl Track project: the timer runs in Toggl, without extra fields.
    val toggl = NewKinds.isToggl(model.settings.project(project))
    val togglCfg = model.settings.project(project)?.toggl?.takeIf { toggl }
    // Toggl's own choices, reset per Planner project: its project (first the one the scope gives), task and billable.
    var togglProject by rememberSaveable(project) { mutableLongStateOf(Toggl.startProjectId(togglCfg, emptyList()) ?: 0L) }
    var togglTask by rememberSaveable(project) { mutableLongStateOf(0L) }
    var togglBillable by rememberSaveable(project) { mutableStateOf(false) }
    var togglTouched by rememberSaveable(project) { mutableStateOf(false) }
    var togglLoaded by remember(project) { mutableStateOf(false) }
    InputSheet(
        title = stringResource(R.string.new_timer),
        onDismiss = onDismiss,
        dirty = description != fromTask?.title.orEmpty(),
        primary = PanelAction(
            stringResource(R.string.timer_start),
            enabled = project != null && (toggl || info != null) && (!required || description.isNotBlank()),
        ) {
                    val start = if (since == null && startDay == null) null else TimeTracking.startAt(since, System.currentTimeMillis(), model.zone, startDay?.let(LocalDate::parse))
                    val chosen = opdracht.ifEmpty { opdrachten?.singleOrNull()?.first.orEmpty() }.ifEmpty { null }
                    project?.let {
                        if (toggl) vm.startTogglTimer(it, description.trim(), start, choice = TogglChoice(togglProject.takeIf { p -> p > 0 }, togglTask.takeIf { t -> t > 0 }, togglBillable.takeIf { togglTouched || togglLoaded }))
                        else vm.startTimer(it, description.trim(), linkedTask?.takeIf { t -> t.projectId == it }, start, extras, chosen)
                    }
                    onDismiss()
        },
    ) {
        if (projects.isEmpty()) {
            Text(stringResource(R.string.notice_time_not_set_up))
            return@InputSheet
        }
        SheetRow(Icons.AutoMirrored.Outlined.Notes) {
            OutlinedTextField(
                description,
                { description = it },
                label = { Text(stringResource(if (required) R.string.field_description_required else R.string.field_description)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        SheetRow(Icons.Outlined.FolderOpen) {
            ChoiceField(
                label = stringResource(R.string.field_project),
                value = model.settings.project(project)?.name.orEmpty(),
                options = projects,
                optionLabel = { it.name },
                onChoose = {
                    project = it.id
                    chosen = true
                },
                leading = { ColorDot(hexColor(it.color)) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp),
            )
        }
        // The linked task: a Notion task of the project, picked by title. Toggl has no link.
        if (!toggl && (linkable.isNotEmpty() || linkedTask != null)) {
            SheetRow(Icons.Outlined.TaskAlt) {
                Column(Modifier.weight(1f).clickable(role = Role.Button) { pickingTask = true }.padding(vertical = 8.dp)) {
                    Text(stringResource(R.string.kind_task), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        linkedTask?.title ?: stringResource(R.string.toggl_no_task),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (linkedTask == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (linkedTask != null) {
                    IconButton(onClick = {
                        if (description == linkedTask.title) description = ""
                        taskId = null
                    }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
                }
            }
        }
        if (togglCfg != null) {
            TogglFields(
                togglCfg,
                vm,
                togglProject,
                togglTask,
                togglBillable,
                { p, t, b ->
                    togglProject = p
                    togglTask = t
                    togglBillable = b
                    togglTouched = true
                },
                PaddingValues(0.dp),
                onProjects = { list ->
                    togglLoaded = true
                    if (!togglTouched) {
                        val pid = Toggl.startProjectId(togglCfg, list)
                        togglProject = pid ?: 0L
                        togglBillable = list.firstOrNull { it.id == pid }?.billable ?: false
                    }
                },
                withIcons = true,
            )
        }
        // "Datum" and "Starttijd" show today and the current time until changed; untouched, the timer starts now.
        val today = Dates.dayOf(model.now, model.zone)
        val day = startDay?.let(LocalDate::parse) ?: today
        SheetRow(Icons.Outlined.Schedule) {
            DateText(stringResource(R.string.field_date), day, Format.dayMedium(day), { d ->
                startDay = if (d == today || d.isAfter(today)) null else d.toString()
            }, modifier = Modifier.weight(1f))
        }
        SheetRow(null) {
            val label = stringResource(R.string.timer_started_at)
            Text(label, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
            TimeText(label, since ?: Dates.minuteOfDay(model.now, model.zone), { since = it })
            if (since != null) IconButton(onClick = { since = null }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
        }
        if (withOpdracht && !toggl) {
            val list = opdrachten
            val later = stringResource(if (list == null) R.string.loading else R.string.opdracht_later)
            SheetRow(Icons.AutoMirrored.Outlined.Assignment) {
                ChoiceField(
                    label = stringResource(R.string.opdracht),
                    value = list?.firstOrNull { it.first == opdracht }?.second ?: later,
                    options = listOf("") + list.orEmpty().map { it.first },
                    optionLabel = { id -> if (id.isEmpty()) later else list?.firstOrNull { it.first == id }?.second.orEmpty() },
                    onChoose = { opdracht = it },
                    enabled = list != null,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp),
                )
            }
        }
        info?.takeIf { !toggl }?.let { i ->
            // One row per field with its type's icon, as on the new-task form.
            i.defs.forEach { d ->
                SheetRow(fieldIcon(d.type)) {
                    ExtraFieldInputs(listOf(d), extras, { name, v -> extras = extras + (name to v) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp))
                }
            }
            ExtraFieldInputs(emptyList(), extras, { _, _ -> }, missing = i.missing, optionsFailed = i.optionsFailed, contentPadding = PaddingValues(vertical = 4.dp))
        }
    }
    if (pickingTask) {
        TaskPicker(
            model = model,
            tasks = linkable,
            onPick = { t ->
                // An empty description, or the last task's title, becomes the picked task's title.
                if (description.isBlank() || description == linkedTask?.title) description = t.title
                taskId = t.id
                pickingTask = false
            },
            onDismiss = { pickingTask = false },
        )
    }
}

/**
 * "+" → Timer at a time picked in the calendar: records that range (an hour, to adjust) in Notion
 * instead of starting a timer, as on Windows and the web.
 */
@Composable
fun TimerRangeSheet(start: Long, model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val zone = model.zone
    val projects = timeProjects(model)
    val (from, to) = NewKinds.pickedRange(start)
    var description by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf(projects.firstOrNull()?.id) }
    var day by rememberKept { mutableStateOf(Dates.dayOf(from, zone)) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(from, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(to, zone).let { if (it == 0) 24 * 60 else it }) }
    var saving by remember { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val last = vm.lastTimeProject()
        if (!chosen && projects.any { it.id == last }) project = last
    }
    val required = model.settings.project(project)?.time?.descriptionRequired == true
    InputSheet(
        title = stringResource(R.string.kind_timer),
        onDismiss = onDismiss,
        dirty = description.isNotBlank(),
        primary = PanelAction(
            stringResource(R.string.action_create),
            enabled = project != null && endMin > startMin && (!required || description.isNotBlank()),
            busy = saving,
        ) {
            val p = project ?: return@PanelAction
            saving = true
            vm.createEntry(p, description.trim(), Dates.at(day, startMin, zone), Dates.at(day, endMin, zone)) { ok -> saving = false; if (ok) onDismiss() }
        },
    ) {
        if (projects.isEmpty()) {
            Text(stringResource(R.string.notice_time_not_set_up))
            return@InputSheet
        }
        OutlinedTextField(
            description,
            { description = it },
            label = { Text(stringResource(if (required) R.string.field_description_required else R.string.field_description)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        ChoiceField(
            label = stringResource(R.string.field_project),
            value = model.settings.project(project)?.name.orEmpty(),
            options = projects,
            optionLabel = { it.name },
            onChoose = {
                project = it.id
                chosen = true
            },
            leading = { ColorDot(hexColor(it.color)) },
            contentPadding = PaddingValues(vertical = 4.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DatePickerButton(stringResource(R.string.field_date), day, Format.dayMedium(day), { day = it })
            TimePickerButton(stringResource(R.string.field_start), startMin, { m -> val len = endMin - startMin; startMin = m; endMin = (m + len).coerceAtMost(24 * 60) })
            TimePickerButton(stringResource(R.string.field_end), endMin, { endMin = it })
        }
    }
}

/** "Timer wisselen?" (a yes / no question) and, in a sheet, what a stop still needs. */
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
            var pick by rememberSaveable { mutableStateOf<String?>(null) }
            InputSheet(
                title = stringResource(R.string.opdracht_title),
                onDismiss = vm::dismissPrompt,
                primary = PanelAction(stringResource(R.string.timer_stop), enabled = pick != null) { pick?.let(vm::stopWithOpdracht) },
                destructive = discardAction(prompt.entry, vm),
            ) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(prompt.options, key = { it.first }) { (id, name) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(pick == id, onClick = { pick = id }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(pick == id, null)
                            Text(name, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        }
        is TimerPrompt.NeedDescription -> {
            var text by rememberSaveable { mutableStateOf("") }
            InputSheet(
                title = stringResource(R.string.timer_description_title),
                onDismiss = vm::dismissPrompt,
                primary = PanelAction(stringResource(R.string.timer_stop), enabled = text.isNotBlank()) { vm.stopWithDescription(text) },
                destructive = discardAction(prompt.entry, vm),
            ) {
                OutlinedTextField(
                    text,
                    { text = it },
                    label = { Text(stringResource(R.string.field_description_required)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        is TimerPrompt.NeedExtras -> {
            var values by rememberKept { mutableStateOf(ExtraFields.initialValues(prompt.defs, prompt.entry.extraValues)) }
            val still = ExtraFields.missingRequired(prompt.defs, values)
            InputSheet(
                title = stringResource(R.string.timer_fields_title),
                onDismiss = vm::dismissPrompt,
                primary = PanelAction(stringResource(R.string.timer_stop), enabled = still.isEmpty()) { vm.stopWithExtras(values.filterKeys { it in prompt.missing }) },
                destructive = discardAction(prompt.entry, vm),
            ) {
                Text(stringResource(R.string.extra_required_before_stop), style = MaterialTheme.typography.bodyMedium)
                ExtraFieldInputs(
                    prompt.defs.filter { it.name in prompt.missing },
                    values,
                    { name, v -> values = values + (name to v) },
                    invalid = still,
                    contentPadding = PaddingValues(vertical = 4.dp),
                )
            }
        }
    }
}

/** What a new task starts with (from "+" or a shared link). */
data class QuickAdd(val title: String = "", val link: String? = null, val start: Long? = null, val end: Long? = null)

/**
 * "+" → Taak, in the web app's order: title, where (a Notion database, ClickUp list or Google Tasks list), deadline
 * and, for a Notion database, its other simple properties (status first, NewKinds.taskFieldDefs);
 * then (for a shared link only) the link and the planning. Each row is led by an icon, as in the event editor. Maken
 * (or Done on the keyboard) adds it, closes the sheet and the snackbar confirms it (Wim, 2026-12-05),
 * as for an appointment, time slot or timer; a failure keeps the sheet open as it was.
 */
@Composable
fun TaskSheet(start: QuickAdd, model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val zone = model.zone
    val targets = NewKinds.taskTargets(model.settings.projects)
    var target by rememberKept { mutableStateOf(targets.firstOrNull()) }
    var title by rememberSaveable { mutableStateOf(start.title) }
    var link by rememberSaveable { mutableStateOf(start.link.orEmpty()) }
    var deadline by rememberKept { mutableStateOf<LocalDate?>(null) }
    // The deadline's time, only for a source that keeps one (Notion, ClickUp; not Google Tasks).
    var deadlineMinute by rememberKept { mutableStateOf<Int?>(null) }
    // Wanneer as on the task screen (PlanForm): a day (none = not planned), a start (none = the whole
    // day), an end, or a time slot of the project.
    val firstFields = start.start?.let { PlanForm.of(Plan(it, start.end ?: (it + Dates.HOUR), false), zone, noEnd = start.end == null) } ?: PlanFields(null, null, null)
    var planFields by rememberKept { mutableStateOf(firstFields) }
    var slot by rememberKept { mutableStateOf<CalEvent?>(null) }
    var saving by remember { mutableStateOf(false) }
    // The database's other properties; null while they load.
    var fields by rememberKept { mutableStateOf<List<ExtraDef>?>(emptyList()) }
    var values by rememberKept { mutableStateOf<Map<String, String>>(emptyMap()) }
    // Where the properties were loaded for: a rotation keeps what was filled in.
    var fieldsFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(target?.first?.id, target?.second?.key) {
        val (p, src) = target ?: return@LaunchedEffect
        val key = p.id + "/" + src.key
        if (fieldsFor == key && fields != null) return@LaunchedEffect
        fieldsFor = key
        if (src !is NotionSource) {
            fields = emptyList()
            return@LaunchedEffect
        }
        fields = null
        val defs = vm.newTaskFields(p.id, src.key)
        fields = defs
        values = ExtraFields.initialValues(defs)
    }
    // Only the fields the service keeps (Wim, 2026-12-04): no deadline where the source's one date
    // is the planning or the Notion database has none; for Google Tasks' date as the planning a time
    // only with Google Tasks times.
    var hasDeadline by remember { mutableStateOf(true) }
    LaunchedEffect(target?.first?.id, target?.second?.key) {
        val (p, src) = target ?: return@LaunchedEffect
        hasDeadline = vm.repo.newTaskHasDeadline(p.id, src.key)
    }
    val gtt by vm.gtaskTimes.collectAsState()
    val dayOnly = (target?.second as? GoogleTasksSource)?.dateIs == TaskSource.PLANNING && gtt?.connected != true
    // Google Tasks and ClickUp's due date as the planning keep no end: only a start.
    val startOnly = NewKinds.newTaskStartOnly(target?.second)
    val slots = if (dayOnly) emptyList() else PlanForm.slotChoices(model.data.events, model.settings, target?.first?.id, model.now, null)
    val canAdd = target != null && title.isNotBlank() && !saving && fields != null && PlanForm.valid(if (startOnly) planFields.copy(end = null) else planFields)
    val add = add@{
        val (p, src) = target ?: return@add
        if (!canAdd) return@add
        saving = true
        val picked = slot
        val pl = if (picked != null) Plan(picked.start, picked.end, false) else PlanForm.plan(if (dayOnly) planFields.copy(start = null, end = null) else if (startOnly) planFields.copy(end = null) else planFields, zone)
        vm.createTask(p.id, src.key, title.trim(), link.trim().ifEmpty { null }, deadline.takeIf { hasDeadline }, pl, fields.orEmpty(), values, deadlineMinute = deadlineMinute.takeIf { hasDeadline && NewKinds.deadlineHasTime(src) }, slotKey = picked?.key) { ok ->
            saving = false
            if (ok) onDismiss()
        }
    }
    InputSheet(
        title = stringResource(R.string.quick_add_task),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_create), enabled = canAdd, onClick = add).takeIf { targets.isNotEmpty() },
        // Annuleren while there is a form; Sluiten when the sheet only says there is no task source.
        secondary = PanelAction(stringResource(if (targets.isEmpty()) R.string.action_close else R.string.action_cancel), onClick = onDismiss),
        dirty = title.trim() != start.title.trim() || link.trim() != start.link.orEmpty() || deadline != null || planFields != firstFields || slot != null,
    ) {
        if (targets.isEmpty()) {
            Text(stringResource(R.string.quick_add_no_source), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@InputSheet
        }
        SheetRow(Icons.Outlined.TaskAlt) {
            OutlinedTextField(
                title,
                { title = it },
                label = { Text(stringResource(R.string.field_title)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.weight(1f),
            )
        }
        SheetRow(Icons.Outlined.FolderOpen) {
            ChoiceField(
                label = stringResource(R.string.field_project),
                value = target?.let { "${it.first.name}: ${it.second.title}" }.orEmpty(),
                options = targets,
                optionLabel = { "${it.first.name}: ${it.second.title}" },
                onChoose = { target = it },
                leading = { ColorDot(hexColor(it.first.color)) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp),
            )
        }
        // Day and time in one row and one picker (Wim, 2026-12-05).
        if (hasDeadline) SheetRow(Icons.Outlined.Flag) {
            val withTime = NewKinds.deadlineHasTime(target?.second)
            WhenRow(
                stringResource(R.string.field_deadline),
                PlanFields(deadline, deadlineMinute.takeIf { withTime && deadline != null }, null),
                empty = stringResource(R.string.none),
                clearLabel = stringResource(R.string.action_delete),
                withStart = withTime,
                withEnd = false,
                noStart = stringResource(R.string.no_time),
                onPick = { p ->
                    deadline = p.day
                    deadlineMinute = p.start.takeIf { withTime }
                },
                onClear = { deadline = null; deadlineMinute = null },
                modifier = Modifier.weight(1f),
                today = Dates.dayOf(model.now, zone),
            )
        }
        PlanRows(if (startOnly) planFields.copy(end = null) else planFields, { planFields = it }, slot, { slot = it }, slots, model, dayOnly, withEnd = !startOnly)
        val defs = fields
        if (defs == null) {
            SheetRow(null) { CircularProgressIndicator(Modifier.size(24.dp)) }
        } else {
            defs.forEach { d ->
                SheetRow(fieldIcon(d.type)) {
                    ExtraFieldInputs(listOf(d), values, { name, v -> values = values + (name to v) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp))
                }
            }
        }
        // Notion and Google Tasks have no link field: it is kept in the page body or the notes, so the row shows only for a shared link.
        if (start.link != null) {
            SheetRow(Icons.Outlined.Link) {
                OutlinedTextField(link, { link = it }, label = { Text(stringResource(R.string.field_link)) }, singleLine = true, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Wanneer on the new-task form, with the rules of the task screen (PlanForm): Planning as one row
 * whose picker holds the day, Begin (empty = the whole day) and Einde (empty = only a start), with
 * Vandaag, Morgen and the next week's first day while there is none; and the project's time slots.
 */
@Composable
private fun PlanRows(f: PlanFields, onFields: (PlanFields) -> Unit, slot: CalEvent?, onSlot: (CalEvent?) -> Unit, slots: List<CalEvent>, model: CalendarModel, dayOnly: Boolean = false, withEnd: Boolean = true) {
    val zone = model.zone
    // The day, start and end in one row and one picker (Wim, 2026-12-05); no quick-day chips (Wim: clutter).
    SheetRow(Icons.Outlined.EventAvailable) {
        WhenRow(
            stringResource(R.string.planning),
            f,
            empty = stringResource(R.string.not_planned),
            clearLabel = stringResource(R.string.action_delete),
            withStart = !dayOnly,
            withEnd = withEnd,
            noStart = stringResource(R.string.all_day),
            onPick = { picked ->
                if (slot != null && picked != f) onSlot(null)
                onFields(picked)
            },
            onClear = { onFields(PlanForm.withDay(f, null)); onSlot(null) },
            modifier = Modifier.weight(1f),
            today = Dates.dayOf(model.now, zone),
        )
    }
    if (slots.isNotEmpty()) {
        SheetRow(null) {
            ChoiceField(
                label = stringResource(R.string.kind_slot),
                value = slot?.let { slotText(it, zone) } ?: stringResource(R.string.none),
                options = listOf<CalEvent?>(null) + slots,
                optionLabel = { it?.let { e -> slotText(e, zone) } ?: stringResource(R.string.none) },
                onChoose = { picked ->
                    onSlot(picked)
                    if (picked != null) onFields(PlanForm.of(Plan(picked.start, picked.end, false), zone))
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp),
            )
        }
    }
}

private fun slotText(e: CalEvent, zone: java.time.ZoneId): String =
    Format.dayMedium(Dates.dayOf(e.start, zone)) + ", " + Format.minuteLabel(Dates.minuteOfDay(e.start, zone)) + "–" + Format.minuteLabel(Dates.minuteOfDay(e.end, zone).let { if (it == 0) 24 * 60 else it } % (24 * 60))

/** The icon of a property row on the new-task form, by its Notion type. */
internal fun fieldIcon(type: String): ImageVector = when (type) {
    // Each Notion property type its own icon (Wim, 2026-12-05), as Notion itself shows them.
    "status" -> Icons.Outlined.DonutLarge
    "select" -> Icons.Outlined.ArrowDropDownCircle
    "multi_select" -> Icons.AutoMirrored.Outlined.FormatListBulleted
    "people" -> Icons.Outlined.Person
    "relation" -> Icons.Outlined.NorthEast
    "checkbox" -> Icons.Outlined.CheckBox
    "number" -> Icons.Outlined.Numbers
    "url" -> Icons.Outlined.Link
    "email" -> Icons.Outlined.Email
    "phone_number" -> Icons.Outlined.Phone
    "date" -> Icons.Outlined.Event
    "files" -> Icons.Outlined.AttachFile
    else -> Icons.AutoMirrored.Outlined.Notes
}
