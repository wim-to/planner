package to.wim.planner.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ArrowDropDownCircle
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import to.wim.planner.R
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.EventTimer
import to.wim.planner.data.model.ExtraDef
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlanFields
import to.wim.planner.data.model.PlanForm
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglChoice
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.ExtraFieldInputs
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.LinkField
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.ProjectLine
import to.wim.planner.ui.components.RunningChip
import to.wim.planner.ui.components.SheetRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.TimerWhenRow
import to.wim.planner.ui.components.WhenRow
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.requiredLabel
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.TimerPrompt
import java.time.LocalDate
import to.wim.planner.ui.components.Loading

/**
 * Tijd: edit a time entry, running or logged, laid out like the event form: description, project,
 * opdracht (when the project has that relation), date, start and (when stopped) end. A running
 * entry has "Stoppen", which saves the edits first; Opslaan saves without stopping.
 */
@Composable
fun TimeEntryDialog(entry: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onOpenTask: (Task) -> Unit, onRestart: () -> Unit, onDismiss: () -> Unit) {
    val zone = model.zone
    val context = LocalContext.current
    val project = model.settings.project(entry.projectId)
    val cfg = project?.time
    // What the fields were filled in with, to know which ones were changed here.
    var opdracht0 by rememberSaveable { mutableStateOf(entry.opdrachtIds.firstOrNull().orEmpty()) }
    var description by rememberSaveable { mutableStateOf(entry.description) }
    var day by rememberSaveable { mutableStateOf(Dates.dayOf(entry.start, zone).toString()) }
    // The day picked for a running timer's start ([TimeTracking.pickedDay]).
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(entry.start, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(entry.end?.let { Dates.minuteOfDay(it, zone) } ?: Dates.minuteOfDay(if (entry.running) model.now else entry.start, zone)) }
    var opdracht by rememberSaveable { mutableStateOf(opdracht0) }
    // "Stoppen om" of a running timer; null stops now.
    var stopMin by rememberSaveable { mutableStateOf<Int?>(null) }
    var endMin0 by rememberSaveable { mutableIntStateOf(endMin) }
    var options by rememberKept { mutableStateOf<List<Pair<String, String>>?>(null) }
    var info by rememberKept { mutableStateOf<PlannerRepository.ExtraInfo?>(null) }
    var extras by rememberKept { mutableStateOf(entry.extraValues) }
    // Fields changed here and not saved yet: a reload (the 60 s poll) never overwrites them.
    val dirty = rememberKept { mutableStateListOf<String>() }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmNextDay by rememberSaveable { mutableStateOf(false) }
    var saving by rememberKept { mutableStateOf(false) }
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
        entry.end?.let {
            val now = Dates.minuteOfDay(it, zone)
            endMin = TimeTracking.follow(endMin, endMin0, now)
            endMin0 = now
        }
        val linked = entry.opdrachtIds.firstOrNull().orEmpty()
        opdracht = TimeTracking.follow(opdracht, opdracht0, linked)
        opdracht0 = linked
        extras = extras + entry.extraValues.filterKeys { "x:$it" !in dirty }
    }
    val d = LocalDate.parse(day)
    val start = TimeTracking.editedStart(entry.start, d, startMin, zone)
    val end = if (entry.running) null else TimeTracking.editedEnd(entry.start, entry.end, d, startMin, endMin, zone)
    // An entry without an end in Notion shows its start; only a time that was changed is written.
    val sameTimes = start == entry.start && end == entry.end
    val valid = if (entry.running) start <= tick else end != null || sameTimes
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
        vm.autoSave(latest, start = sent) { ok -> if (ok && TimeTracking.editedStart(sent, LocalDate.parse(day), startMin, zone) == sent) dirty.remove("start") }
    }
    LaunchedEffect(extras) {
        val changed = dirty.filter { it.startsWith("x:") }.map { it.removePrefix("x:") }
        if (!running || changed.isEmpty()) return@LaunchedEffect
        delay(ExtraFields.AUTOSAVE_DELAY_MS)
        val sent = changed.associateWith { extras[it].orEmpty() }
        vm.autoSave(latest, extraValues = sent) { ok -> if (ok) sent.forEach { (k, v) -> if (extras[k].orEmpty() == v) dirty.remove("x:$k") } }
    }
    // Closing counts as leaving the fields: what is still in its pause (or an emptied description) is
    // saved now, also when another form or a notification takes this one's place.
    var over by remember { mutableStateOf(false) }
    val saveRest by rememberUpdatedState {
        val fields = dirty.filter { it.startsWith("x:") }.map { it.removePrefix("x:") }
        val text = description.takeIf { "description" in dirty && it.trim() != latest.description.trim() }
        val from = start.takeIf { "start" in dirty && valid }
        if (running && !over && (text != null || from != null || fields.isNotEmpty())) {
            vm.autoSave(latest, description = text, start = from, extraValues = fields.associateWith { extras[it].orEmpty() }.ifEmpty { null })
        }
    }
    DisposableEffect(Unit) { onDispose { saveRest() } }
    val close = { onDismiss() }
    val stop = {
        saving = true
        val end = stopMin?.let { TimeTracking.stopAt(start, it, System.currentTimeMillis(), zone) }
        vm.saveAndStop(latest, start, description, opdrachtArg, end, extras) { ok -> saving = false; if (ok) { over = true; onDismiss() } }
    }
    val save = {
        saving = true
        vm.saveEntry(entry, start, if (sameTimes) end else end ?: start, description, opdrachtArg, extras.takeIf { info?.defs?.isNotEmpty() == true }) { ok ->
            saving = false
            if (ok) {
                dirty.clear()
                onDismiss()
            }
        }
    }
    val missing = info?.let { ExtraFields.missingRequired(it.defs, extras) }.orEmpty()
    FullScreenDialog(
        title = "",
        // A running timer saves itself as it is edited, so its main button is Stoppen (Wim, 2026-12-12; as on the PC).
        confirm = stringResource(if (running) R.string.timer_stop else R.string.action_save),
        // "Titel verplicht": a logged entry is not saved without it; a running timer asks at Stop.
        confirmEnabled = valid && !saving && !(required && !running && description.isBlank()),
        saving = saving,
        // A running timer saves itself as it is edited; a logged entry asks before changes are lost.
        dirty = !running && (dirty.isNotEmpty() || endMin != endMin0 || opdracht != opdracht0),
        onDismiss = close,
        onConfirm = {
            if (running) {
                if (TimeTracking.stopAtNextDay(start, stopMin, zone)) confirmNextDay = true else stop()
            } else {
                // An end that moves to the next day here is asked about; an entry that ran over midnight already did.
                val over = { a: Long, b: Long? -> b != null && Dates.dayOf(b, zone) != Dates.dayOf(a, zone) }
                if (over(start, end) && !over(entry.start, entry.end)) confirmNextDay = true else save()
            }
        },
        actions = {
            // ▶ starts a stopped entry again (as Time Tracker's Recent).
            if (!running) IconTooltip(stringResource(R.string.timer_restart)) { IconButton(onClick = onRestart, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.timer_restart)) } }
            val url = entry.url
            if (url != null) {
                IconTooltip(stringResource(R.string.open_in_notion)) { IconButton(onClick = { context.openWeb(url) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.open_in_notion)) } }
            }
        },
        // A running timer is discarded, never blocked by what a stop would require.
        onDelete = { confirmDelete = true },
        deleteLabel = stringResource(if (TimeTracking.deleteConfirm(entry) == TimeTracking.DeleteConfirm.DISCARD_TIMER) R.string.timer_discard else R.string.action_delete),
    ) {
        PlainField(
            description,
            {
                description = it
                if ("description" !in dirty) dirty += "description"
            },
            requiredLabel(stringResource(R.string.event_title_hint), required),
            Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            style = MaterialTheme.typography.headlineSmall,
            singleLine = false,
        )
        // A running timer says so beside its project, with its clock (Wim, 2026-12-12); Stoppen is the main button.
        ProjectLine(hexColor(project?.color), project?.name.orEmpty(), Place.NOTION, if (running) ({ RunningChip(stringResource(R.string.timer_runs, TimeTracking.clock(tick - start))) }) else null)
        FormDivider()
        TileGroup {
        if (cfg?.opdracht != null) {
            val list = options
            val name = list?.firstOrNull { it.first == opdracht }?.second
            MenuRow(
                icon = Icons.Outlined.WorkOutline,
                label = stringResource(R.string.opdracht),
                options = listOf("") + list.orEmpty().map { it.first },
                optionLabel = { id -> if (id.isEmpty()) stringResource(R.string.none) else list?.firstOrNull { it.first == id }?.second.orEmpty() },
                onChoose = {
                    val other = it != opdracht
                    opdracht = it
                    // A running timer saves itself; closing its screen asks nothing.
                    if (running && other) vm.autoSave(latest, opdrachtId = it)
                },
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
        // The day and times in one row and the picker of a task's planning (Wim, 2026-12-06).
        FormRow(Icons.Outlined.Schedule) {
            val today = Dates.dayOf(model.now, zone)
            val nowMin = Dates.minuteOfDay(model.now, zone)
            TimerWhenRow(
                d,
                startMin,
                if (running) stopMin else endMin,
                today,
                { pd, ps, pe ->
                    if (pd != d || ps != startMin) {
                        // Later than now on a running timer: it started yesterday, as "Starttijd" of a new one.
                        val on = TimeTracking.pickedDay(pd, d, picked?.let(LocalDate::parse), startMin, tick, zone)
                        picked = on.toString()
                        day = (if (running) Dates.dayOf(TimeTracking.startAt(ps, tick, zone, on), zone) else pd).toString()
                        startMin = ps
                        if ("start" !in dirty) dirty += "start"
                    }
                    if (running) stopMin = pe else pe?.let { endMin = it }
                },
                Modifier.weight(1f),
                endRequired = !running,
                noEnd = if (running) stringResource(R.string.time_now).replaceFirstChar { it.uppercase() } else null,
                defaultEnd = nowMin,
                endNextDay = true,
                maxDay = if (running) today else null,
            )
        }
        if (!valid) Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
        }
        info?.let { i ->
            if (i.defs.isNotEmpty() || i.missing > 0) {
                FormDivider()
                // A row per field with its type's icon, as on the new timer.
                TileGroup {
                    i.defs.forEach { d ->
                        FormRow(extraIcon(d.type)) {
                            ExtraFieldInputs(
                                listOf(d),
                                extras,
                                { name, v ->
                                    extras = extras + (name to v)
                                    if ("x:$name" !in dirty) dirty += "x:$name"
                                },
                                Modifier.weight(1f),
                                invalid = if (running) missing else emptyList(),
                                contentPadding = PaddingValues(0.dp),
                            )
                        }
                    }
                    if (i.missing > 0 || i.optionsFailed || i.failed) Tile {
                        ExtraFieldInputs(emptyList(), extras, { _, _ -> }, missing = i.missing, optionsFailed = i.optionsFailed, failed = i.failed, contentPadding = PaddingValues(0.dp))
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        DeleteEntryConfirm(entry, onConfirm = {
            confirmDelete = false
            vm.deleteEntry(entry) { ok -> if (ok) { over = true; onDismiss() } }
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
                if (running) stop() else save()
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
        TimeTracking.DeleteConfirm.DELETE_ENTRY -> ConfirmDialog(stringResource(R.string.delete_entry_title), entry.description, stringResource(R.string.action_delete), onConfirm = onConfirm, onDismiss = onDismiss, destructive = true)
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
 * "+" → Timer: omschrijving, project, linked task, Wanneer (the day and times in the picker of a
 * task's planning), opdracht and the extra fields. A bottom sheet, as every form. Without an end
 * it starts a timer ("Timer starten"); with an end it saves that time ("Opslaan", Wim 2026-12-06).
 * [range]: a time picked in the calendar, which fills in the start and end.
 */
@Composable
fun NewTimerSheet(model: CalendarModel, vm: PlannerViewModel, onDismiss: () -> Unit, task: Task? = null, range: Pair<Long, Long>? = null, event: EventTimer.Start? = null) {
    // Projects with a Notion time database or Toggl Track.
    val projects = NewKinds.timerProjects(model.settings.projects)
    // From a task's panel: its title and project, and the timer is linked to the task.
    // From an event's "Timer starten": its project, its title and its first task (EventTimer).
    val fromEvent = event?.takeIf { f -> projects.any { it.id == f.projectId } }
    val fromTask = NewKinds.timerTask(task ?: fromEvent?.task, projects.map { it.id })
    val firstDescription = fromEvent?.description ?: fromTask?.title.orEmpty()
    var description by rememberSaveable { mutableStateOf(firstDescription) }
    var project by rememberSaveable { mutableStateOf(fromEvent?.projectId ?: fromTask?.projectId ?: projects.firstOrNull()?.id) }
    var chosen by rememberSaveable { mutableStateOf(fromTask != null || fromEvent != null) }
    // The task the timer is linked to: from the task's panel, or picked here (Wim, 2026-12-05).
    var taskId by rememberSaveable { mutableStateOf(fromTask?.id) }
    var pickingTask by rememberSaveable { mutableStateOf(false) }
    val linkable = NewKinds.timerLinkable(model.data.tasks.filter { model.taskVisible(it) || it.id == fromTask?.id }, project, model.zone)
    val linkedTask = (linkable.firstOrNull { it.id == taskId } ?: fromTask?.takeIf { it.id == taskId && it.projectId == project })
    // The start as chosen; null shows the current time and starts now. "Datum": today until another day is picked.
    var since by rememberSaveable { mutableStateOf(range?.let { Dates.minuteOfDay(it.first, model.zone) }) }
    var startDay by rememberSaveable { mutableStateOf(range?.let { Dates.dayOf(it.first, model.zone).toString() }) }
    // The end: none starts a timer, one saves the time.
    var endMin by rememberSaveable { mutableStateOf(range?.let { Dates.minuteOfDay(it.second, model.zone).let { m -> if (m == 0) 24 * 60 else m } }) }
    var saving by rememberKept { mutableStateOf(false) }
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
    // What the person changed, not what the form filled in by itself: closing then asks first.
    var touched by rememberSaveable { mutableStateOf(false) }
    val required = model.settings.project(project)?.time?.descriptionRequired == true
    // "Verplicht" next to Relatie naar taak: Starten waits for a linked task of this project.
    val taskMissing = TimeTracking.taskMissing(model.settings.project(project)?.time, linkedTask?.takeIf { it.projectId == project }?.id)
    val taskRequired = model.settings.project(project)?.time?.let { it.taskRequired && it.taskRelation != null } == true
    // A Toggl Track project: the timer runs in Toggl, without extra fields.
    val toggl = NewKinds.isToggl(model.settings.project(project))
    val togglCfg = model.settings.project(project)?.toggl?.takeIf { toggl }
    // Toggl's own choices, reset per Planner project: its project (first the one the scope gives), task and billable.
    var togglProject by rememberSaveable(project) { mutableLongStateOf(Toggl.startProjectId(togglCfg, emptyList()) ?: 0L) }
    var togglTask by rememberSaveable(project) { mutableLongStateOf(0L) }
    var togglBillable by rememberSaveable(project) { mutableStateOf(false) }
    var togglTouched by rememberSaveable(project) { mutableStateOf(false) }
    var togglLoaded by remember(project) { mutableStateOf(false) }
    val today = Dates.dayOf(model.now, model.zone)
    val nowMin = Dates.minuteOfDay(model.now, model.zone)
    val day = startDay?.let(LocalDate::parse) ?: today
    val end = endMin?.let { Dates.at(day, it, model.zone) }
    val endValid = endMin == null || endMin!! > (since ?: nowMin)
    InputSheet(
        title = stringResource(R.string.new_timer),
        onDismiss = onDismiss,
        dirty = description != firstDescription || touched || togglTouched,
        primary = PanelAction(
            stringResource(if (end == null) R.string.timer_start else R.string.action_save),
            enabled = project != null && (toggl || info != null) && (!required || description.isNotBlank()) && (toggl || !taskMissing) && endValid,
            busy = saving,
        ) {
                    val start = if (since == null && startDay == null) null else TimeTracking.startAt(since, System.currentTimeMillis(), model.zone, startDay?.let(LocalDate::parse))
                    val chosen = opdracht.ifEmpty { opdrachten?.singleOrNull()?.first.orEmpty() }.ifEmpty { null }
                    val choice = TogglChoice(togglProject.takeIf { p -> p > 0 }, togglTask.takeIf { t -> t > 0 }, togglBillable.takeIf { togglTouched || togglLoaded })
                    val p = project ?: return@PanelAction
                    if (end != null) {
                        // An end: the time is saved, and the sheet waits for Notion or Toggl.
                        val from = TimeTracking.rangeStart(day, since, System.currentTimeMillis(), model.zone)
                        saving = true
                        val done = { ok: Boolean -> saving = false; if (ok) onDismiss() }
                        if (toggl) vm.startTogglTimer(p, description.trim(), from, choice = choice, stop = end, onDone = done)
                        else vm.createEntry(p, description.trim(), from, end, linkedTask?.takeIf { t -> t.projectId == p }, chosen, extras, onDone = done)
                        return@PanelAction
                    }
                    // The timer bar shows it: no screen of its own after the form (Wim, 2026-12-16).
                    if (toggl) vm.startTogglTimer(p, description.trim(), start, choice = choice, open = false)
                    else vm.startTimer(p, description.trim(), linkedTask?.takeIf { t -> t.projectId == p }, start, extras, chosen, open = false)
                    onDismiss()
        },
    ) {
        if (projects.isEmpty()) {
            Text(stringResource(R.string.notice_time_not_set_up))
            return@InputSheet
        }
        // The timer's title is the form's heading, as on the task and event screens (docs/ui-rules.md).
        PlainField(
            description,
            { description = it },
            requiredLabel(stringResource(R.string.event_title_hint), required),
            Modifier.fillMaxWidth().padding(start = FormIndent - 16.dp),
            style = MaterialTheme.typography.headlineSmall,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        SheetRow(Icons.Outlined.FolderOpen) {
            ChoiceField(
                label = stringResource(R.string.field_project),
                value = model.settings.project(project)?.name.orEmpty(),
                options = projects,
                optionLabel = { it.name },
                onChoose = {
                    if (it.id != project) touched = true
                    project = it.id
                    chosen = true
                },
                leading = { ColorDot(hexColor(it.color)) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp),
            )
        }
        // The linked task: a Notion task of the project, picked by title. Toggl has no link.
        if (!toggl && (linkable.isNotEmpty() || linkedTask != null || taskMissing)) {
            SheetRow(Icons.Outlined.TaskAlt) {
                Column(Modifier.weight(1f).clickable(role = Role.Button) { pickingTask = true }.padding(vertical = 8.dp)) {
                    Text(requiredLabel(stringResource(R.string.kind_task), taskRequired), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        linkedTask?.title ?: stringResource(if (taskRequired) R.string.extra_choose else R.string.toggl_no_task),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (linkedTask == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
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
        // Wanneer: today and the current time until changed (untouched, the timer starts now), and
        // the end that turns the timer into saved time.
        SheetRow(Icons.Outlined.Schedule) {
            // Without an end it is a timer: a start later than now is yesterday's, and shown so.
            // One of a later day shows as now, when it starts.
            val shownAt = if (endMin == null && since != null) TimeTracking.startAt(since, model.now, model.zone, day) else null
            val shownDay = shownAt?.let { Dates.dayOf(it, model.zone) } ?: day
            val shownMin = shownAt?.let { Dates.minuteOfDay(it, model.zone) } ?: since ?: nowMin
            TimerWhenRow(
                shownDay,
                shownMin,
                endMin,
                today,
                { pd, ps, pe ->
                    // With an end it is a time to save, on the day the form shows.
                    val on = if (pe == null) TimeTracking.pickedDay(pd, shownDay, day, since ?: nowMin, model.now, model.zone) else pd
                    startDay = if (on == today) null else on.toString()
                    if (on != day || ps != shownMin) since = ps
                    endMin = pe
                    touched = true
                },
                Modifier.weight(1f),
                defaultEnd = nowMin,
            )
        }
        if (!endValid) SheetRow(null) { ErrorText(stringResource(R.string.error_end_before_start)) }
        if (withOpdracht && !toggl) {
            val list = opdrachten
            val later = stringResource(if (list == null) R.string.loading else R.string.opdracht_later)
            SheetRow(Icons.AutoMirrored.Outlined.Assignment) {
                ChoiceField(
                    label = stringResource(R.string.opdracht),
                    value = list?.firstOrNull { it.first == opdracht }?.second ?: later,
                    options = listOf("") + list.orEmpty().map { it.first },
                    optionLabel = { id -> if (id.isEmpty()) later else list?.firstOrNull { it.first == id }?.second.orEmpty() },
                    onChoose = {
                        opdracht = it
                        touched = true
                    },
                    enabled = list != null,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(0.dp),
                )
            }
        }
        // The project's fields while they load, as on the new-task form.
        if (!toggl && project != null && info == null) SheetRow(null) { Loading() }
        info?.takeIf { !toggl }?.let { i ->
            // One row per field with its type's icon, as on the new-task form.
            i.defs.forEach { d ->
                SheetRow(extraIcon(d.type)) {
                    ExtraFieldInputs(listOf(d), extras, { name, v ->
                        extras = extras + (name to v)
                        touched = true
                    }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp))
                }
            }
            ExtraFieldInputs(emptyList(), extras, { _, _ -> }, missing = i.missing, optionsFailed = i.optionsFailed, failed = i.failed, contentPadding = PaddingValues(vertical = 4.dp))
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
                touched = true
                pickingTask = false
            },
            onDismiss = { pickingTask = false },
            onNone = if (linkedTask != null && !taskRequired) {
                {
                    if (description == linkedTask.title) description = ""
                    taskId = null
                    touched = true
                    pickingTask = false
                }
            } else null,
        )
    }
}

/** "Timer wisselen?" (a yes / no question) and, in a sheet, what a stop still needs. */
@Composable
fun TimerPromptDialog(prompt: TimerPrompt, vm: PlannerViewModel) {
    when (prompt) {
        is TimerPrompt.Switch -> AlertDialog(
            onDismissRequest = vm::dismissPrompt,
            title = { Text(stringResource(R.string.timer_switch_title)) },
            text = { Text(stringResource(R.string.timer_switch_body, prompt.running.description.ifBlank { "…" })) },
            confirmButton = { TextButton(onClick = vm::confirmSwitch, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.timer_switch_confirm)) } },
            dismissButton = { TextButton(onClick = vm::dismissPrompt, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } },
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
                PlainField(
                    text,
                    { text = it },
                    requiredLabel(stringResource(R.string.event_title_hint)),
                    Modifier.fillMaxWidth().padding(start = FormIndent - 16.dp),
                    style = MaterialTheme.typography.headlineSmall,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        }
        is TimerPrompt.NeedExtras -> {
            var values by rememberKept { mutableStateOf(ExtraFields.initialValues(prompt.defs, prompt.entry.extraValues)) }
            val still = ExtraFields.missingRequired(prompt.defs, values)
            // As on Windows: an empty required field turns red only after a try to stop, not
            // before the form was touched (AI testers, 2026-12-11).
            var tried by rememberSaveable { mutableStateOf(false) }
            InputSheet(
                title = stringResource(R.string.timer_fields_title),
                onDismiss = vm::dismissPrompt,
                primary = PanelAction(stringResource(R.string.timer_stop)) {
                    if (still.isEmpty()) vm.stopWithExtras(values.filterKeys { it in prompt.missing }) else tried = true
                },
                destructive = discardAction(prompt.entry, vm),
            ) {
                Text(stringResource(R.string.extra_required_before_stop), style = MaterialTheme.typography.bodyMedium)
                ExtraFieldInputs(
                    prompt.defs.filter { it.name in prompt.missing },
                    values,
                    { name, v -> values = values + (name to v) },
                    invalid = if (tried) still else emptyList(),
                    contentPadding = PaddingValues(vertical = 4.dp),
                )
            }
        }
    }
}

/** What a new task starts with (from "+" or a shared link). */
data class QuickAdd(val title: String = "", val link: String? = null, val start: Long? = null, val end: Long? = null, val allDay: Boolean = false)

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
    // Google Tasks only, as on an open task.
    var notes by rememberSaveable { mutableStateOf("") }
    var deadline by rememberKept { mutableStateOf<LocalDate?>(null) }
    // The deadline's time, only where it can have one.
    var deadlineMinute by rememberKept { mutableStateOf<Int?>(null) }
    // Wanneer as on the task screen (PlanForm): a day (none = not planned), a start (none = the whole
    // day), an end, or a time slot of the project.
    val firstFields = start.start?.let { PlanForm.of(Plan(it, start.end ?: (it + Dates.HOUR), start.allDay), zone, noEnd = start.end == null) } ?: PlanFields(null, null, null)
    var planFields by rememberKept { mutableStateOf(firstFields) }
    var slot by rememberKept { mutableStateOf<CalEvent?>(null) }
    var saving by rememberKept { mutableStateOf(false) }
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
    // Only the dates the source's settings use and its service keeps (NewKinds.newTaskDates); for
    // Google Tasks a time and Google's own deadline only where Google Tasks times can write them,
    // as on an open task (Wim, 2026-12-28).
    var dates by remember { mutableStateOf(NewKinds.newTaskDates(target?.second)) }
    val gtt by vm.gtaskTimes.collectAsState()
    LaunchedEffect(target?.first?.id, target?.second?.key, gtt) {
        val (p, src) = target ?: return@LaunchedEffect
        dates = vm.repo.newTaskDates(p.id, src.key)
    }
    val hasDeadline = dates.deadline != GtaskTimes.Access.NONE
    val deadlineTime = dates.deadline == GtaskTimes.Access.ALL
    val canPlan = dates.planning != GtaskTimes.Access.NONE
    val dayOnly = dates.planning != GtaskTimes.Access.ALL
    // A planning in Google Tasks or ClickUp keeps no end: only a start.
    val startOnly = NewKinds.newTaskStartOnly(target?.second)
    val slots = if (dayOnly) emptyList() else PlanForm.slotChoices(model.data.events, model.settings, target?.first?.id, model.now, null)
    // The other projects' slots: found by typing in the Tijdslot menu (Wim, 2026-12-20).
    val moreSlots = target?.takeUnless { dayOnly }?.let { PlanForm.slotChoicesMore(model.data.events, model.settings, it.first.id, model.now) }.orEmpty()
    val canAdd = target != null && title.isNotBlank() && !saving && fields != null && (!canPlan || PlanForm.valid(if (startOnly) PlanForm.withEnd(planFields, null) else planFields))
    val add = add@{
        val (p, src) = target ?: return@add
        if (!canAdd) return@add
        saving = true
        // The slot picked counts only where the task can take its time.
        val picked = slot.takeUnless { dayOnly }
        val pl = if (!canPlan) null else if (picked != null) Plan(picked.start, picked.end, false) else PlanForm.plan(if (dayOnly) PlanForm.withStart(planFields, null) else if (startOnly) PlanForm.withEnd(planFields, null) else planFields, zone)
        vm.createTask(p.id, src.key, title.trim(), link.trim().ifEmpty { null }, deadline.takeIf { hasDeadline }, pl, fields.orEmpty(), values, deadlineMinute = deadlineMinute.takeIf { deadlineTime }, slotKey = picked?.key, notes = notes) { ok ->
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
        dirty = title.trim() != start.title.trim() || link.trim() != start.link.orEmpty() || notes.isNotBlank() || deadline != null || planFields != firstFields || slot != null,
    ) {
        if (targets.isEmpty()) {
            Text(stringResource(R.string.quick_add_no_source), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@InputSheet
        }
        // The title is the form's heading, as on the task and event screens (docs/ui-rules.md).
        PlainField(
            title,
            { title = it },
            requiredLabel(stringResource(R.string.event_title_hint)),
            Modifier.fillMaxWidth().padding(start = FormIndent - 16.dp),
            style = MaterialTheme.typography.headlineSmall,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
        )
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
            val withTime = deadlineTime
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
        if (canPlan) PlanRows(if (startOnly) PlanForm.withEnd(planFields, null) else planFields, { planFields = it }, slot, { slot = it }, slots, model, dayOnly, withEnd = !startOnly, moreSlots = moreSlots)
        if (target?.second is GoogleTasksSource) {
            SheetRow(Icons.AutoMirrored.Outlined.Notes, top = true) {
                LinkField(notes, { notes = it }, stringResource(R.string.field_notes), Modifier.weight(1f), minLines = 3)
            }
        }
        val defs = fields
        if (defs == null) {
            SheetRow(null) { Loading() }
        } else {
            defs.forEach { d ->
                SheetRow(extraIcon(d.type)) {
                    ExtraFieldInputs(listOf(d), values, { name, v -> values = values + (name to v) }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp))
                }
            }
        }
        // Notion and Google Tasks have no link field: it is kept in the page body or the notes, so the row shows only for a shared link.
        if (start.link != null) {
            SheetRow(Icons.Outlined.Link) {
                PlainField(link, { link = it }, stringResource(R.string.field_link), Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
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
private fun PlanRows(f: PlanFields, onFields: (PlanFields) -> Unit, slot: CalEvent?, onSlot: (CalEvent?) -> Unit, slots: List<CalEvent>, model: CalendarModel, dayOnly: Boolean = false, withEnd: Boolean = true, moreSlots: List<CalEvent> = emptyList()) {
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
    if (slots.isNotEmpty() || moreSlots.isNotEmpty()) {
        // Another project's slot shows its project before its time.
        val label = { e: CalEvent -> (if (e in moreSlots) model.settings.project(Slots.parse(e, model.settings).projectId)?.name?.let { "$it · " } else null).orEmpty() + slotText(e, zone) }
        SheetRow(null) {
            ChoiceField(
                label = stringResource(R.string.kind_slot),
                value = slot?.let(label) ?: stringResource(R.string.none),
                options = listOf<CalEvent?>(null) + slots,
                more = moreSlots,
                optionLabel = { it?.let(label) ?: stringResource(R.string.none) },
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

/** [fieldIcon] of a row of [ExtraFieldInputs]: none for a checkbox, as the icon would be a second, ticked box beside its own. */
private fun extraIcon(type: String): ImageVector? = if (type == "checkbox") null else fieldIcon(type)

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
