package to.wim.planner.ui.dialogs

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import to.wim.planner.ui.components.ChipRow
import to.wim.planner.ui.components.InputSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.SuggestionChip
import to.wim.planner.ui.components.LoadFailed
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.tileListItemColors
import to.wim.planner.ui.components.rememberKept
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.R
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.NotionProps
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.CuStatus
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlanChange
import to.wim.planner.data.model.PlanFields
import to.wim.planner.data.model.PlanForm
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskProps
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.o
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.DeadlineTimeButton
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.DatePickerButton
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.WhenRow
import to.wim.planner.viewmodel.PlannerViewModel
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ViewAgenda
import to.wim.planner.ui.components.CheckSwitch
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.PlainField

/** What the task screen holds while it is open: the loaded choices and what was changed. Kept over a rotation. */
private class TaskForm(task: Task, cuDueMinute: Int?) {
    // Notion: the page's own properties. ClickUp: statuses and members of the list.
    var schema by mutableStateOf<NotionSchema?>(null)
    var loaded by mutableStateOf(false)
    var failed by mutableStateOf(false)
    val before = mutableStateMapOf<String, Any?>()
    val values = mutableStateMapOf<String, Any?>()
    var users by mutableStateOf<List<Person>>(emptyList())
    var statuses by mutableStateOf<List<CuStatus>>(emptyList())
    var cuStatus by mutableStateOf(task.status)
    var cuDue by mutableStateOf(Dates.parseDay(task.deadline))
    var cuDueMin by mutableStateOf(cuDueMinute)
    /** Notion: the page's relation properties, each with the keys of the related pages (their titles are read separately). */
    var relations by mutableStateOf<List<Pair<String, List<String>>>>(emptyList())
    var cuPeople by mutableStateOf(task.people.map { it.id }.toSet())
    var gtTitle by mutableStateOf(task.title)
    var gtNotes by mutableStateOf(task.notes.orEmpty())
}

/** The "Wanneer" card while the screen is open: the planning fields, the time slot and the meeting link. */
private class PlanDraft(val saved: PlanFields, val savedSlot: CalEvent?) {
    var fields by mutableStateOf(saved)
    var slot by mutableStateOf(savedSlot)
    var leaveMeeting by mutableStateOf(false)
}

/** Taak: Wanneer (deadline and planning), then status, people and other simple properties, then Tijd. */
@Composable
fun TaskDialog(task: Task, model: CalendarModel, vm: PlannerViewModel, onOpenEntry: (TimeEntry) -> Unit, onStartTimer: (Task) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val zone = model.zone
    // ClickUp keeps the deadline's time in its account's time zone.
    val cuZone = if (task.kind == SourceKind.CLICKUP) vm.repo.clickUpZone(task) else zone
    val form = rememberKept(task.id) {
        TaskForm(
            task,
            if (task.kind == SourceKind.CLICKUP) NewKinds.deadlineMinute(task.deadlineFull, cuZone) else null,
        )
    }
    // What can't be written to the service is read-only (Wim, 2026-12-04). Google Tasks keeps a time
    // only through Google Tasks times, and nothing of a repeating task can change here.
    val gtt by vm.gtaskTimes.collectAsState()
    val planAccess = remember(task, gtt) { vm.repo.planAccess(task) }
    // Google's deadline is known only through Google Tasks times, and Planner can't write it.
    val gtDeadline = task.kind == SourceKind.GTASKS && gtt?.connected == true
    val whenHint = when {
        task.kind != SourceKind.GTASKS -> null
        task.gOnly -> stringResource(R.string.gtasks_repeating_only)
        task.gRecurring -> stringResource(R.string.gtasks_repeating_when)
        planAccess == GtaskTimes.Access.DAY -> stringResource(R.string.gtasks_day_only)
        else -> null
    }
    var schema by form::schema
    var loaded by form::loaded
    var failed by form::failed
    val before = form.before
    val values = form.values
    var users by form::users
    var statuses by form::statuses
    var cuStatus by form::cuStatus
    var cuDue by form::cuDue
    var cuDueMin by form::cuDueMin
    val relations = form.relations
    var cuPeople by form::cuPeople
    var gtTitle by form::gtTitle
    var gtNotes by form::gtNotes
    var saving by remember { mutableStateOf(false) }
    var pickPeople by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val host = model.state.membership.hostOf[task.id]?.let { k -> model.data.events.firstOrNull { it.key == k } }
    val savedSlot = host?.takeIf { model.isSlot(it) }
    val meeting = host?.takeIf { !model.isSlot(it) }
    val planDraft = rememberKept(task.id, task.ps, savedSlot?.key) {
        val own = Planning.planOf(task, zone)
        PlanDraft(if (own != null) PlanForm.of(own, zone, Planning.noEnd(task)) else PlanForm.of(savedSlot?.let { Plan(it.start, it.end, false) }, zone), savedSlot)
    }

    LaunchedEffect(task.id, attempt) {
        // After a rotation the loaded choices are still here, and so is what was typed.
        if (loaded && !failed) return@LaunchedEffect
        loaded = false
        failed = false
        if (task.kind == SourceKind.NOTION) {
            val sc = vm.repo.schemaFor(task)
            val page = vm.repo.notionPage(task)
            if (sc == null || page == null) {
                failed = true
            } else {
                schema = sc
                sc.props.filter { it.type in TaskProps.EDITABLE && it.name != task.planProp }.forEach { p ->
                    val v = TaskProps.read(p.type, page.o("properties").o(p.name))
                    before[p.name] = v
                    values[p.name] = v
                }
                form.relations = sc.props.filter { it.type == "relation" }.map { p ->
                    p.name to NotionProps.relationIds(page.o("properties").o(p.name)).map(Facets::pageKey)
                }.filter { it.second.isNotEmpty() }
                if (sc.props.any { it.type == "people" }) users = vm.repo.notionUsers(task)
            }
        } else if (task.kind == SourceKind.CLICKUP) {
            statuses = vm.repo.clickUpStatuses(task)
            users = vm.repo.clickUpMembers(task)
        }
        loaded = true
    }

    // Relation properties show the related pages' titles (Wim, 2026-12-04), read with the task's Notion account.
    val titles by vm.pageTitles.collectAsState()
    LaunchedEffect(relations) {
        val acct = model.settings.project(task.projectId)?.sources?.firstOrNull { it.key == task.sourceKey }?.acct
        vm.loadPageTitles(relations.flatMap { it.second }.associateWith { acct })
    }

    val types = schema?.props?.filter { it.name in values.keys }?.associate { it.name to it.type }.orEmpty()

    val planChange = PlanForm.change(planDraft.saved, planDraft.fields, planDraft.savedSlot?.key, planDraft.slot, zone)
    val dirty = planChange != PlanChange.None || planDraft.leaveMeeting || when (task.kind) {
        SourceKind.NOTION -> gtTitle != task.title || before.toMap() != values.toMap()
        SourceKind.GTASKS -> gtTitle != task.title || gtNotes != task.notes.orEmpty()
        SourceKind.CLICKUP -> gtTitle != task.title || cuStatus != task.status || cuDue != Dates.parseDay(task.deadline) || cuDueMin != NewKinds.deadlineMinute(task.deadlineFull, cuZone) || cuPeople != task.people.map { it.id }.toSet()
    }

    // "Bewaren" saves the whole form: a planning changed here goes along, on the task as just saved.
    // Planning it anew also takes it out of its slot and meeting (spec "Plan by dragging").
    fun done(updated: Task) {
        when (val c = planChange) {
            PlanChange.None -> if (planDraft.leaveMeeting) vm.leaveMeeting(updated)
            PlanChange.Unplan -> vm.unplan(updated)
            is PlanChange.At -> vm.planTask(updated, c.plan)
            is PlanChange.IntoSlot -> vm.planTask(updated, c.plan, c.key)
        }
        onDismiss()
    }

    fun save() {
        saving = true
        if (task.kind == SourceKind.GTASKS) {
            val fwd = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
            val back = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
            val title = gtTitle.trim().ifEmpty { task.title }
            if (title != task.title) {
                fwd["title"] = JsonPrimitive(title)
                back["title"] = JsonPrimitive(task.title)
            }
            if (gtNotes != task.notes.orEmpty()) {
                fwd["notes"] = JsonPrimitive(gtNotes)
                back["notes"] = JsonPrimitive(task.notes.orEmpty())
            }
            if (fwd.isEmpty()) return done(task)
            val updated = task.copy(title = title, notes = gtNotes)
            vm.saveGoogleTask(task, JsonObject(fwd), updated, JsonObject(back)) { ok -> saving = false; if (ok) done(updated) }
        } else if (task.kind == SourceKind.NOTION) {
            val (props, undo) = TaskProps.diff(types, before.toMap(), values.toMap())
            // The title is a property too: Notion keeps it (Wim, 2026-12-05).
            val title = gtTitle.trim().ifEmpty { task.title }
            val titleProp = schema?.titleProp?.takeIf { it.isNotEmpty() && title != task.title }
            val fwd = if (titleProp != null) JsonObject(props + (titleProp to TaskProps.title(title))) else props
            val back = if (titleProp != null) JsonObject(undo + (titleProp to TaskProps.title(task.title))) else undo
            if (fwd.isEmpty()) return done(task)
            val st = schema?.statusProp?.let { values[it] as? String } ?: task.status
            val opt = schema?.statusOptions?.firstOrNull { it.name == st }
            val dl = task.deadlineProp?.let { values[it] as? String }
            val updated = task.copy(
                title = title,
                status = st,
                statusGroup = opt?.group ?: task.statusGroup,
                statusColor = opt?.color ?: task.statusColor,
                deadline = dl?.take(10),
                deadlineFull = dl,
            )
            vm.saveNotionTask(task, fwd, updated, back) { ok -> saving = false; if (ok) done(updated) }
        } else {
            val fwd = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
            val back = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
            val title = gtTitle.trim().ifEmpty { task.title }
            if (title != task.title) {
                fwd["name"] = JsonPrimitive(title)
                back["name"] = JsonPrimitive(task.title)
            }
            if (cuStatus != task.status && cuStatus != null) {
                fwd["status"] = JsonPrimitive(cuStatus)
                task.status?.let { back["status"] = JsonPrimitive(it) }
            }
            val oldDue = Dates.parseDay(task.deadline)
            val oldMin = NewKinds.deadlineMinute(task.deadlineFull, cuZone)
            if (cuDue != oldDue || cuDueMin != oldMin) {
                fwd.putAll(ClickUpClient.dueFields(cuDue, cuZone, cuDueMin))
                back.putAll(ClickUpClient.dueFields(oldDue, cuZone, oldMin))
            }
            val oldPeople = task.people.map { it.id }.toSet()
            if (cuPeople != oldPeople) {
                fun ids(s: Set<String>) = JsonArray(s.mapNotNull { it.toLongOrNull()?.let(::JsonPrimitive) })
                fwd["assignees"] = JsonObject(mapOf("add" to ids(cuPeople - oldPeople), "rem" to ids(oldPeople - cuPeople)))
                back["assignees"] = JsonObject(mapOf("add" to ids(oldPeople - cuPeople), "rem" to ids(cuPeople - oldPeople)))
            }
            if (fwd.isEmpty()) return done(task)
            val st = statuses.firstOrNull { it.name == cuStatus }
            val updated = task.copy(
                title = title,
                status = cuStatus,
                statusGroup = st?.type ?: task.statusGroup,
                statusColor = st?.color ?: task.statusColor,
                deadline = cuDue?.toString(),
                deadlineFull = NewKinds.deadlineValue(cuDue, cuDueMin, cuZone),
                people = users.filter { it.id in cuPeople }.ifEmpty { task.people.filter { it.id in cuPeople } },
            )
            vm.saveClickUpTask(task, JsonObject(fwd), updated, JsonObject(back)) { ok -> saving = false; if (ok) done(updated) }
        }
    }

    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = loaded && !failed && PlanForm.valid(planDraft.fields),
        filledConfirm = true,
        dirty = dirty,
        saving = saving,
        onDismiss = onDismiss,
        onConfirm = ::save,
        actions = { IconButton(onClick = { context.openWeb(task.url) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(
            when (task.kind) {
                SourceKind.NOTION -> R.string.open_in_notion
                SourceKind.CLICKUP -> R.string.open_in_clickup
                SourceKind.GTASKS -> R.string.open_in_gtasks
            },
        )) } },
    ) {
        // The title gets room to wrap here instead of being cut off in the top bar.
        val project = model.settings.project(task.projectId)
        if (project != null) {
            Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ColorDot(hexColor(project.color), size = 10)
                Spacer(Modifier.width(8.dp))
                Text(project.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // The title itself is edited in place (Wim, 2026-12-05), except where the service can't
        // change it (a repeating task only Google's sync service shows).
        if (task.gOnly) {
            Text(task.title, Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        } else {
            PlainField(
                gtTitle,
                { gtTitle = it.replace('\n', ' ') },
                stringResource(R.string.field_title),
                Modifier.fillMaxWidth().padding(horizontal = 32.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                singleLine = false,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            )
        }
        FormDivider()
        if (loaded && !failed) {
            val slots = PlanForm.slotChoices(model.data.events, model.settings, task.projectId, model.now, savedSlot?.key)
            when (task.kind) {
                SourceKind.NOTION -> {
                    // The deadline keeps an optional time (Notion does).
                    val dlProp = task.deadlineProp?.takeIf { it in values.keys }
                    val dl = dlProp?.let { values[it] as? String }
                    val dlMin = NewKinds.deadlineMinute(dl, zone)
                    val dlDay = Dates.localDay(dl, zone)
                    WhenSection(
                        task, model, planDraft, slots, meeting,
                        deadline = dlDay,
                        hasDeadline = dlProp != null,
                        onDeadline = { d -> dlProp?.let { values[it] = NewKinds.deadlineValue(d, dlMin, zone) } },
                        ownMinutes = { vm.repo.ownMinutes(task) },
                        deadlineMinute = dlMin,
                        withTime = true,
                        onDeadlineMinute = { m -> dlProp?.let { values[it] = NewKinds.deadlineValue(dlDay, m, zone) } },
                        planAccess = planAccess,
                    )
                }
                SourceKind.GTASKS -> WhenSection(
                    task, model, planDraft, slots, meeting,
                    deadline = Dates.parseDay(task.deadline),
                    hasDeadline = gtDeadline && !task.calendarOnly,
                    onDeadline = {},
                    ownMinutes = { vm.repo.ownMinutes(task) },
                    planAccess = planAccess,
                    deadlineEditable = false,
                    hint = whenHint,
                )
                SourceKind.CLICKUP -> WhenSection(task, model, planDraft, slots, meeting, cuDue, !task.calendarOnly, { cuDue = it; if (it == null) cuDueMin = null }, { vm.repo.ownMinutes(task) }, cuDueMin, true, { cuDueMin = it }, planAccess)
            }
        }
        when {
            !loaded -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            failed -> LoadFailed(stringResource(R.string.task_load_failed), onRetry = { attempt++ }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            task.kind == SourceKind.NOTION -> schema?.let { sc ->
                // Status and deadline first, then the rest in schema order.
                val order = sc.props.filter { it.name in values.keys && it.name != task.deadlineProp }.sortedBy {
                    when (it.name) {
                        sc.statusProp -> 0
                        task.deadlineProp -> 1
                        else -> 2
                    }
                }
                TileGroup {
                    order.forEach { p ->
                        when (p.type) {
                            "status", "select" -> MenuRow(
                                icon = fieldIcon(p.type),
                                label = p.name,
                                options = listOf<String?>(null) + p.options.map { it.name },
                                optionLabel = { it ?: stringResource(R.string.none) },
                                onChoose = { values[p.name] = it },
                                enabled = true,
                            ) { LabeledValue(p.name, (values[p.name] as? String) ?: stringResource(R.string.none)) }
                            "multi_select" -> FormRow(fieldIcon(p.type), top = true) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(p.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    ChipRow {
                                        val chosen = (values[p.name] as? List<*>).orEmpty().map { it.toString() }
                                        p.options.forEach { o ->
                                            FilterChip(
                                                o.name in chosen,
                                                { values[p.name] = if (o.name in chosen) chosen - o.name else chosen + o.name },
                                                label = { Text(o.name) },
                                                leadingIcon = if (o.name in chosen) ({ Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                                            )
                                        }
                                    }
                                }
                            }
                            "checkbox" -> FormRow(fieldIcon(p.type), Modifier.toggleable(values[p.name] == true, role = Role.Switch) { values[p.name] = it }) {
                                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                CheckSwitch(values[p.name] == true)
                            }
                            "date" -> {
                                val v = values[p.name] as? String
                                // The deadline keeps an optional time (Notion does); other dates are days.
                                val withTime = p.name == task.deadlineProp
                                val minute = if (withTime) NewKinds.deadlineMinute(v, zone) else null
                                val day = if (withTime) Dates.localDay(v, zone) else Dates.parseDay(v)
                                FormRow(fieldIcon(p.type)) {
                                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    DatePickerButton(p.name, day, if (v == null) stringResource(R.string.none) else Format.value(v), { values[p.name] = if (withTime) NewKinds.deadlineValue(it, minute, zone) else it.toString() })
                                    if (v != null) IconButton(onClick = { values[p.name] = null }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
                                }
                                if (withTime) FormRow(null) {
                                    Text(stringResource(R.string.field_deadline_time), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    DeadlineTimeButton(minute, enabled = v != null, onChange = { m -> values[p.name] = NewKinds.deadlineValue(day, m, zone) })
                                }
                            }
                            "people" -> PeopleRow(p.name, (values[p.name] as? List<*>).orEmpty().map { it.toString() }, users) { pickPeople = p.name }
                            else -> {
                                val text = (values[p.name] as? String).orEmpty()
                                val rich = p.type == "rich_text"
                                FormRow(fieldIcon(p.type), top = rich) {
                                    Column(Modifier.weight(1f)) {
                                        // The property's name stays visible once there is a value (the placeholder is gone then).
                                        if (text.isNotEmpty()) Text(p.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        PlainField(
                                            text,
                                            { values[p.name] = it },
                                            p.name,
                                            Modifier.fillMaxWidth(),
                                            singleLine = !rich,
                                            keyboardOptions = if (rich) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences) else KeyboardOptions.Default,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Relation properties: "Name: title1, title2" (shown, not edited here).
                    relations.forEach { (name, keys) ->
                        FormRow(Icons.Outlined.Link) {
                            Text(
                                "$name: " + keys.joinToString(", ") { titles[it]?.takeIf { t -> t.isNotEmpty() } ?: "…" },
                                Modifier.weight(1f).padding(vertical = 12.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
                FormDivider()
            }
            task.kind == SourceKind.GTASKS -> {
                // A repeating task only Google's sync service shows: the Tasks API can't change it (read-only).
                val gOnly = task.gOnly
                if (!gOnly) TileGroup {
                    FormRow(Icons.AutoMirrored.Outlined.Notes, top = true) {
                        PlainField(gtNotes, { gtNotes = it }, stringResource(R.string.field_notes), Modifier.weight(1f), singleLine = false, minLines = 3)
                    }
                }
                // A calendar-only task's one date is its planning (below), not a deadline.
                if (!gOnly) Row(Modifier.padding(start = 16.dp + FormIndent, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Completing closes the task screen: the task leaves the lists and "Ongedaan maken" brings it back.
                    FilledTonalButton(onClick = { saving = true; vm.completeGoogleTask(task) { ok -> saving = false; if (ok) onDismiss() } }, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_complete))
                    }
                    OutlinedButton(onClick = { confirmDelete = true }, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
                if (!gOnly) FormDivider()
            }
            else -> {
                TileGroup {
                    MenuRow(
                        icon = Icons.AutoMirrored.Outlined.Label,
                        label = stringResource(R.string.field_status),
                        options = statuses,
                        optionLabel = { it.name },
                        onChoose = { cuStatus = it.name },
                        enabled = true,
                    ) { LabeledValue(stringResource(R.string.field_status), cuStatus ?: stringResource(R.string.none)) }
                    PeopleRow(stringResource(R.string.field_people), cuPeople.toList(), users.ifEmpty { task.people }) { pickPeople = "" }
                }
                FormDivider()
            }
        }
        TimeSection(task, model, onOpenEntry, onStartTimer)
    }

    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.task_delete_title),
            task.title,
            stringResource(R.string.action_delete),
            onConfirm = { confirmDelete = false; saving = true; vm.deleteGoogleTask(task) { ok -> saving = false; if (ok) onDismiss() } },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }

    pickPeople?.let { prop ->
        val chosen = if (task.kind == SourceKind.NOTION) (values[prop] as? List<*>).orEmpty().map { it.toString() }.toSet() else cuPeople
        PeoplePicker(users.ifEmpty { task.people }, chosen, onDone = { picked ->
            if (task.kind == SourceKind.NOTION) values[prop] = picked.toList() else cuPeople = picked
            pickPeople = null
        }, onDismiss = { pickPeople = null })
    }
}

/** A small label above a value, in a form row (a property's name above what it is set to). */
@Composable
private fun LabeledValue(label: String, value: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PeopleRow(label: String, ids: List<String>, users: List<Person>, onEdit: () -> Unit) {
    FormRow(Icons.Outlined.Person, onClick = onEdit, onClickLabel = stringResource(R.string.action_change)) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(ids.map { id -> users.firstOrNull { it.id == id }?.name ?: id }.joinToString(", ").ifEmpty { stringResource(R.string.none) }, style = MaterialTheme.typography.bodyLarge)
        }
        Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PeoplePicker(users: List<Person>, chosen: Set<String>, onDone: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var picked by rememberSaveable { mutableStateOf(chosen.toList()) }
    InputSheet(
        title = stringResource(R.string.field_people),
        onDismiss = onDismiss,
        dirty = picked.toSet() != chosen,
        confirmButton = { Button(onClick = { onDone(picked.toSet()) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 400.dp)) {
            items(users, key = { it.id }) { u ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(u.id in picked, role = Role.Checkbox) { picked = if (it) picked + u.id else picked - u.id }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(u.id in picked, null)
                    Text(u.name, Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

/**
 * Wanneer: the deadline, then the planning as a day (none = not planned), a start (none = the
 * whole day) and an end; the project's time slots; the meeting it is linked to. Saved with Bewaren.
 */
@Composable
private fun WhenSection(
    task: Task,
    model: CalendarModel,
    draft: PlanDraft,
    slots: List<CalEvent>,
    meeting: CalEvent?,
    deadline: LocalDate?,
    hasDeadline: Boolean,
    onDeadline: (LocalDate?) -> Unit,
    ownMinutes: () -> Int,
    deadlineMinute: Int? = null,
    withTime: Boolean = false,
    onDeadlineMinute: (Int?) -> Unit = {},
    planAccess: GtaskTimes.Access = GtaskTimes.Access.ALL,
    deadlineEditable: Boolean = true,
    hint: String? = null,
) {
    val zone = model.zone
    val f = draft.fields
    // What the service can't hold is read-only (Wim, 2026-12-04): shown as text; where only a day
    // can be written, no start, end or time slot.
    val canPlan = planAccess != GtaskTimes.Access.NONE
    val dayOnly = planAccess == GtaskTimes.Access.DAY
    // Where the planning is kept: Planner itself, or the task's service (its one date).
    val planPlace = when (task.planIn) {
        TaskDates.PLANNER -> Place.PLANNER
        TaskDates.SERVICE -> if (task.kind == SourceKind.GTASKS) Place.GTASKS else Place.CLICKUP
        else -> null
    }
    TileGroup {
    if (hint != null) {
        FormRow(Icons.Outlined.Info) {
            Text(hint, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (hasDeadline && !deadlineEditable) {
        val day = Dates.parseDay(task.deadline)
        val minute = NewKinds.deadlineMinute(task.deadlineFull, zone)
        ReadOnlyRow(Icons.Outlined.Flag, stringResource(R.string.field_deadline), day?.let { Format.dayMedium(it) + (minute?.let { m -> ", " + Format.minuteLabel(m) } ?: "") } ?: stringResource(R.string.none))
    }
    // Day and time in one row and one picker (Wim, 2026-12-05).
    if (hasDeadline && deadlineEditable) FormRow(Icons.Outlined.Flag) {
        WhenRow(
            stringResource(R.string.field_deadline),
            PlanFields(deadline, deadlineMinute.takeIf { withTime && deadline != null }, null),
            empty = stringResource(R.string.none),
            clearLabel = stringResource(R.string.action_clear),
            withStart = withTime,
            withEnd = false,
            noStart = stringResource(R.string.no_time),
            onPick = { p ->
                onDeadline(p.day)
                if (withTime) onDeadlineMinute(p.start)
            },
            onClear = {
                onDeadline(null)
                if (withTime) onDeadlineMinute(null)
            },
            modifier = Modifier.weight(1f),
            today = Dates.dayOf(model.now, zone),
        )
    }
    if (!canPlan && f.day != null) {
        val time = f.start?.let { st -> ", " + Format.minuteLabel(st) + if (!GtaskTimes.startOnly(task) && f.end != null) "–" + Format.minuteLabel(f.end!! % (24 * 60)) else "" } ?: ""
        ReadOnlyRow(Icons.Outlined.Schedule, stringResource(R.string.planning), Format.dayMedium(f.day!!) + time, place = planPlace)
    }
    if (canPlan) {
    // The day, start and end in one row and one picker (Wim, 2026-12-05).
    FormRow(Icons.Outlined.Schedule) {
        WhenRow(
            stringResource(R.string.planning),
            f,
            empty = stringResource(R.string.not_planned),
            clearLabel = stringResource(R.string.action_unplan),
            withStart = !dayOnly,
            withEnd = true,
            noStart = stringResource(R.string.all_day),
            noEnd = GtaskTimes.startOnly(task),
            onPick = { picked ->
                var next = picked
                val inSlot = draft.slot
                if (inSlot != null && next != f) {
                    // Out of its slot onto another day at the same hours: it keeps the length it has in the slot.
                    if (next.day != f.day && next.start == f.start && next.end == f.end && next.start != null) {
                        next = PlanForm.withStart(next.copy(end = next.start!! + ownMinutes()), next.start)
                    }
                    draft.slot = null
                }
                draft.fields = next
            },
            onClear = {
                draft.fields = PlanForm.withDay(f, null)
                draft.slot = null
            },
            modifier = Modifier.weight(1f),
            today = Dates.dayOf(model.now, zone),
        )
        // Where the planning is kept.
        if (planPlace != null) PlaceIcon(planPlace)
    }
    if (f.day == null) {
        val today = Dates.dayOf(model.now, zone)
        val locale = LocalConfiguration.current.locales[0]
        FormRow(null) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanForm.quickDays(today, model.settings.weekStart).forEachIndexed { i, day ->
                    val label = when (i) {
                        0 -> stringResource(R.string.today)
                        1 -> stringResource(R.string.group_tomorrow)
                        else -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) }
                    }
                    SuggestionChip(onClick = { draft.fields = PlanForm.withDay(f, day) }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
    }
    if (slots.isNotEmpty() && !dayOnly) {
        MenuRow(
            icon = Icons.Outlined.ViewAgenda,
            label = stringResource(R.string.kind_slot),
            options = listOf<CalEvent?>(null) + slots,
            optionLabel = { it?.let { e -> slotLabel(e, zone) } ?: stringResource(R.string.none) },
            onChoose = { picked ->
                val was = draft.slot
                draft.slot = picked
                draft.fields = when {
                    picked != null -> PlanForm.of(Plan(picked.start, picked.end, false), zone)
                    // Out of the slot: planned at its start for the task's own length.
                    was != null -> PlanForm.of(Plan(was.start, was.start + ownMinutes() * Dates.MINUTE, false), zone)
                    else -> f
                }
            },
            enabled = true,
        ) { LabeledValue(stringResource(R.string.kind_slot), draft.slot?.let { slotLabel(it, zone) } ?: stringResource(R.string.none)) }
    }
    if (meeting != null && !draft.leaveMeeting) {
        FormRow(Icons.Outlined.Groups) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(stringResource(R.string.field_meeting), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(meeting.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { draft.leaveMeeting = true }) { Icon(Icons.Rounded.Close, stringResource(R.string.leave_meeting)) }
        }
    }
    }
    }
    FormDivider()
}

/** A label with a value that can't be changed here. [place]: where it is kept, shown after the value. */
@Composable
private fun ReadOnlyRow(icon: ImageVector, label: String, value: String, place: Place? = null) {
    FormRow(icon) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (place != null) {
            Spacer(Modifier.width(8.dp))
            PlaceIcon(place)
        }
    }
}

private fun slotLabel(e: CalEvent, zone: ZoneId): String =
    Format.dayMedium(Dates.dayOf(e.start, zone)) + ", " + Format.minuteLabel(Dates.minuteOfDay(e.start, zone)) + "–" + Format.minuteLabel(Dates.minuteOfDay(e.end, zone).let { if (it == 0) 24 * 60 else it } % (24 * 60))

/** Tijd: logged time for this task against what is planned, its entries, and a play button that opens the new-timer form with the task filled in (as on the PC). */
@Composable
private fun TimeSection(task: Task, model: CalendarModel, onOpenEntry: (TimeEntry) -> Unit, onStartTimer: (Task) -> Unit) {
    val project = model.settings.project(task.projectId)
    if (project?.time?.ready != true) return
    val entries = model.data.entries.filter { task.id in it.taskIds }.sortedByDescending { it.start }
    val logged = TimeTracking.minutes(entries, model.now)
    val planned = Planning.planOf(task, model.zone)?.takeIf { !it.allDay }?.let { (it.end - it.start) / Dates.MINUTE }
    SectionTitle(stringResource(R.string.time))
    TileGroup {
    FormRow(Icons.Outlined.Timer) {
        Text(
            if (planned != null) stringResource(R.string.time_logged_vs_planned, Format.duration(logged, stringResource(R.string.hour_short)), Format.duration(planned, stringResource(R.string.hour_short))) else stringResource(R.string.time_logged_unplanned, Format.duration(logged, stringResource(R.string.hour_short))),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        IconButton(onClick = { onStartTimer(task) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_start_for, task.title)) }
    }
    entries.forEach { e ->
        ListItem(
            headlineContent = { Text(e.description.ifBlank { task.title }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = { Text(Format.dayMedium(Dates.dayOf(e.start, model.zone)) + ", " + Format.range(e.start, e.end ?: model.now)) },
            colors = tileListItemColors(),
            // Tapping the row edits the entry.
            modifier = Modifier.heightIn(min = 56.dp).clickable(onClickLabel = stringResource(R.string.action_edit)) { onOpenEntry(e) },
        )
    }
    }
}
