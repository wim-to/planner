package to.wim.planner.ui.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Start
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.R
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.CuStatus
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.ClickUpDetails
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DeadlineLabel
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.FormRebase
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.NotionBlocks
import to.wim.planner.data.model.NotionProps
import to.wim.planner.data.model.KeepRest
import to.wim.planner.data.model.People
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlanChange
import to.wim.planner.data.model.PlanFields
import to.wim.planner.data.model.PlanForm
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.TaskProps
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.o
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.CheckSwitch
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.CompleteTaskDialog
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.DeadlineChip
import to.wim.planner.ui.components.DeadlineTimeButton
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.LinkField
import to.wim.planner.ui.components.LoadFailed
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.PriorityChip
import to.wim.planner.ui.components.ProjectLine
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.StatusButton
import to.wim.planner.ui.components.StatusChoice
import to.wim.planner.ui.components.TagChip
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.WhenRow
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.tileListItemColors
import to.wim.planner.ui.components.whenText
import to.wim.planner.viewmodel.PlannerViewModel
import java.time.LocalDate
import java.time.ZoneId

/** What the task screen holds while it is open: the loaded choices and what was changed. Kept over a rotation. */
private class TaskForm(private var task: Task, private val dueZone: ZoneId) {
    // Notion: the page's own properties. ClickUp: statuses and members of the list.
    var schema by mutableStateOf<NotionSchema?>(null)
    var loaded by mutableStateOf(false)
    var failed by mutableStateOf(false)
    /** Notion: the page couldn't be read now (offline): the title, status and planning come from the loaded task. */
    var partial by mutableStateOf(false)
    val before = mutableStateMapOf<String, Any?>()
    val values = mutableStateMapOf<String, Any?>()
    /** The page's dates as Notion has them, with their end (the rows show the start). */
    val dates = mutableMapOf<String, JsonObject>()
    /** The page's properties as Notion has them: its texts may hold links and looks the rows don't show ([KeepRest]). */
    var page: JsonObject? = null
    var users by mutableStateOf<List<Person>>(emptyList())
    var statuses by mutableStateOf<List<CuStatus>>(emptyList())
    var cuStatus by mutableStateOf(task.status)
    /** The deadline's day and minute, except a Notion property's ([values]). */
    var due by mutableStateOf(dueOf(task, dueZone).first)
    var dueMin by mutableStateOf(dueOf(task, dueZone).second)
    /** Notion: the page's relation properties, each with the keys of the related pages (their titles are read separately). */
    var relations by mutableStateOf<List<Pair<String, List<String>>>>(emptyList())
    var cuPeople by mutableStateOf(task.people.map { it.id }.toSet())
    var gtTitle by mutableStateOf(task.title)
    var gtNotes by mutableStateOf(task.notes.orEmpty())

    /**
     * The task changed elsewhere while the form is open: a field not touched here takes the new
     * value ([FormRebase]), so Opslaan never puts the old one back.
     */
    fun follow(now: Task) {
        if (now === task) return
        val was = task
        task = now
        cuStatus = FormRebase.field(cuStatus, was.status, now.status)
        val next = FormRebase.field(due to dueMin, dueOf(was, dueZone), dueOf(now, dueZone))
        due = next.first
        dueMin = next.second
        cuPeople = FormRebase.set(cuPeople, was.people.map { it.id }.toSet(), now.people.map { it.id }.toSet())
        gtTitle = FormRebase.field(gtTitle, was.title, now.title)
        gtNotes = FormRebase.field(gtNotes, was.notes.orEmpty(), now.notes.orEmpty())
    }
}

/** The day and the minute of [task]'s deadline in [zone]. */
private fun dueOf(task: Task, zone: ZoneId): Pair<LocalDate?, Int?> =
    (task.deadlineFull ?: task.deadline).let { Dates.localDay(it, zone) to NewKinds.deadlineMinute(it, zone) }

/** The planning card while the screen is open: the planning fields, the time slot and the meeting link. */
private class PlanDraft(val saved: PlanFields, val savedSlot: CalEvent?) {
    var fields by mutableStateOf(saved)
    var slot by mutableStateOf(savedSlot)
    var leaveMeeting by mutableStateOf(false)
}

/** Taak: the status beside the project, the Deadline and Planning cards, then Eigenschappen, then Tijd. */
@Composable
fun TaskDialog(task: Task, model: CalendarModel, vm: PlannerViewModel, onOpenEntry: (TimeEntry) -> Unit, onStartTimer: (Task) -> Unit, onDismiss: () -> Unit, planFirst: Boolean = false, completeFirst: Boolean = false) {
    val context = LocalContext.current
    val zone = model.zone
    // ClickUp keeps the deadline's time in its account's time zone.
    val cuZone = if (task.kind == SourceKind.CLICKUP) vm.repo.clickUpZone(task) else zone
    // A deadline Planner keeps itself (TaskDates): not one of the service's fields.
    val ownDue = task.dueIn == TaskDates.PLANNER
    val dueZone = if (ownDue) zone else cuZone
    val form = rememberKept(task.id, dueZone) { TaskForm(task, dueZone) }
    LaunchedEffect(task) { form.follow(task) }
    // What can't be written to the service is read-only (Wim, 2026-12-04). Google Tasks keeps a time
    // only through Google Tasks times, and nothing of a repeating task can change here.
    val gtt by vm.gtaskTimes.collectAsState()
    val planAccess = remember(task, gtt) { vm.repo.planAccess(task) }
    // Google's deadline comes with every task; Planner writes its day only through Google Tasks times.
    val dlAccess = remember(task, gtt) { vm.repo.deadlineAccess(task) }
    val dueEditable = dlAccess != GtaskTimes.Access.NONE
    // No line for a day-only planning (no help text, docs/ui-rules.md): the fields show what can be set.
    val whenHint = when {
        task.kind != SourceKind.GTASKS || task.planIn == TaskDates.NONE -> null
        task.gOnly -> stringResource(R.string.gtasks_repeating_only)
        // A planning Planner keeps can change, repeating or not.
        task.gRecurring && task.planIn == TaskDates.SERVICE -> stringResource(R.string.gtasks_repeating_when)
        else -> null
    }
    var schema by form::schema
    var loaded by form::loaded
    var failed by form::failed
    var partial by form::partial
    val before = form.before
    val values = form.values
    var users by form::users
    var statuses by form::statuses
    var cuStatus by form::cuStatus
    var due by form::due
    var dueMin by form::dueMin
    val relations = form.relations
    var cuPeople by form::cuPeople
    var gtTitle by form::gtTitle
    var gtNotes by form::gtNotes
    var saving by rememberKept { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // Voltooien on a reminder opens the task with this question at once (Wim, 2026-12-17).
    var confirmComplete by rememberSaveable { mutableStateOf(completeFirst && vm.canComplete(task)) }
    var attempt by remember { mutableIntStateOf(0) }
    val host = model.state.membership.hostOf[task.id]?.let { k -> model.data.events.firstOrNull { it.key == k } }
    val savedSlot = host?.takeIf { model.isSlot(it) }
    val meeting = host?.takeIf { !model.isSlot(it) }
    val planDraft = rememberKept(task.id, task.ps, savedSlot?.key) {
        val own = Planning.planOf(task, zone)
        PlanDraft(if (own != null) PlanForm.of(own, zone, Planning.noEnd(task)) else PlanForm.of(savedSlot?.let { Plan(it.start, it.end, false) }, zone), savedSlot)
    }

    // A Notion task's page text and a ClickUp task's details, read-only (Wim, 2026-12-12), read once
    // when the screen opens.
    var body by remember(task.id) { mutableStateOf<NotionBlocks.Body?>(null) }
    var cu by remember(task.id) { mutableStateOf<ClickUpDetails.Details?>(null) }
    LaunchedEffect(task.id) {
        when (task.kind) {
            SourceKind.NOTION -> body = vm.repo.notionBody(task)
            SourceKind.CLICKUP -> vm.repo.clickUpDetails(task).let { cu = it; body = it?.body }
            else -> Unit
        }
    }

    LaunchedEffect(task.id, attempt) {
        // After a rotation the loaded choices are still here, and so is what was typed.
        if (loaded && !failed && !partial) return@LaunchedEffect
        loaded = false
        failed = false
        if (task.kind == SourceKind.NOTION) {
            val sc = vm.repo.schemaFor(task)
            val page = vm.repo.notionPage(task)
            if (sc == null) {
                failed = true
            } else if (page == null) {
                schema = sc
                sc.statusProp?.takeIf { p -> !partial && sc.props.any { it.name == p && it.type in TaskProps.EDITABLE } }?.let { p ->
                    before[p] = task.status
                    values[p] = task.status
                }
                partial = true
            } else {
                schema = sc
                // What was already changed while the page couldn't be read stays.
                val typed = values.filter { (k, v) -> v != before[k] }
                partial = false
                form.page = page.o("properties")
                sc.props.filter { it.type in TaskProps.EDITABLE && it.name != task.planProp }.forEach { p ->
                    val v = TaskProps.read(p.type, page.o("properties").o(p.name))
                    before[p.name] = v
                    if (p.type == "date") page.o("properties").o(p.name).o("date")?.let { form.dates[p.name] = it }
                    values[p.name] = if (p.name in typed) typed[p.name] else v
                }
                form.relations = sc.props.filter { it.type == "relation" }.map { p ->
                    p.name to NotionProps.relationIds(page.o("properties").o(p.name)).map(Facets::pageKey)
                }.filter { it.second.isNotEmpty() }
                if (sc.props.any { it.type == "people" }) users = vm.repo.taskPeople(task)
            }
        } else if (task.kind == SourceKind.CLICKUP) {
            statuses = vm.repo.clickUpStatuses(task)
            users = vm.repo.taskPeople(task)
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
    // Notion's own deadline is one of the page's properties (values).
    val dueChanged = dueEditable && (task.kind != SourceKind.NOTION || ownDue) && (due to dueMin) != dueOf(task, dueZone)
    val dirty = planChange != PlanChange.None || planDraft.leaveMeeting || when (task.kind) {
        SourceKind.NOTION -> gtTitle != task.title || dueChanged || before.toMap() != values.toMap()
        SourceKind.GTASKS -> gtTitle != task.title || gtNotes != task.notes.orEmpty() || dueChanged
        SourceKind.CLICKUP -> gtTitle != task.title || cuStatus != task.status || dueChanged || cuPeople != task.people.map { it.id }.toSet()
    }

    // "Opslaan" saves the whole form: a planning changed here goes along, on the task as just saved.
    // Planning it anew also takes it out of its slot and meeting (spec "Plan by dragging").
    fun finish(updated: Task, then: () -> Unit) {
        when (val c = planChange) {
            PlanChange.None -> {
                if (planDraft.leaveMeeting) vm.leaveMeeting(updated)
                then()
            }
            // What follows (Voltooien) waits for the planning: refused, it would show the task open again.
            PlanChange.Unplan -> vm.planTask(updated, null, onDone = then)
            is PlanChange.At -> vm.planTask(updated, c.plan, leave = c.leave, onDone = then)
            is PlanChange.IntoSlot -> vm.planTask(updated, c.plan, c.key, onDone = then)
        }
        onDismiss()
    }

    /** [then]: what happens next with the task as saved. */
    fun save(then: (Task) -> Unit = {}) {
        fun done(updated: Task) {
            finish(updated) { then(updated) }
        }
        saving = true
        val dueValue = NewKinds.deadlineValue(due, dueMin, dueZone)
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
            if (fwd.isEmpty() && !dueChanged) return done(task)
            val edited = task.copy(title = title, notes = gtNotes)
            val updated = when {
                !dueChanged -> edited
                ownDue -> TaskDates.dueOn(edited, dueValue)
                task.dueField == TaskDates.DATE -> TaskDates.dueOn(edited, dueValue).copy(serviceDate = due?.toString(), gTime = dueValue?.let { GtaskTimes.dayAndTime(it, zone) }?.second)
                else -> TaskDates.dueOn(edited, dueValue).copy(gDeadline = dueValue)
            }
            vm.saveGoogleTask(task, JsonObject(fwd), updated, JsonObject(back), dueChanged, dueValue) { ok -> saving = false; if (ok) done(updated) }
        } else if (task.kind == SourceKind.NOTION) {
            val (props, undo) = TaskProps.diff(types, before.toMap(), values.toMap(), form.dates)
            // The title is a property too: Notion keeps it (Wim, 2026-12-05).
            val title = gtTitle.trim().ifEmpty { task.title }
            val titleProp = schema?.titleProp?.takeIf { it.isNotEmpty() && title != task.title }
            val texts = types.filterValues { it == "rich_text" }.keys + listOfNotNull(titleProp)
            // Not read (offline): the title as it was last read keeps its links, when it is still this title.
            val seen = task.seen.o("properties")?.takeIf { p -> schema?.titleProp?.let { NotionProps.plainText(p.o(it)) } == task.title }
            val was = (form.page ?: seen)?.let { p -> JsonObject(p.filterKeys { it in texts }) }
            val fwd = KeepRest.keep(if (titleProp != null) JsonObject(props + (titleProp to TaskProps.title(title))) else props, was)
            val back = JsonObject((if (titleProp != null) undo + (titleProp to TaskProps.title(task.title)) else undo) + KeepRest.restored(fwd.keys, was))
            if (fwd.isEmpty() && !dueChanged) return done(task)
            val st = schema?.statusProp?.let { values[it] as? String } ?: task.status
            val opt = schema?.statusOptions?.firstOrNull { it.name == st }
            val dl = if (ownDue) dueValue else task.deadlineProp?.let { if (it in values.keys) values[it] as? String else task.deadlineFull ?: task.deadline }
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
            if (dueChanged && !ownDue) {
                fwd.putAll(ClickUpClient.dateFields(task.dueField, dueValue, cuZone))
                back.putAll(ClickUpClient.dateFields(task.dueField, task.deadlineFull ?: task.deadline, cuZone))
            }
            val oldPeople = task.people.map { it.id }.toSet()
            if (cuPeople != oldPeople) {
                fun ids(s: Set<String>) = JsonArray(s.mapNotNull { it.toLongOrNull()?.let(::JsonPrimitive) })
                fwd["assignees"] = JsonObject(mapOf("add" to ids(cuPeople - oldPeople), "rem" to ids(oldPeople - cuPeople)))
                back["assignees"] = JsonObject(mapOf("add" to ids(oldPeople - cuPeople), "rem" to ids(cuPeople - oldPeople)))
            }
            if (fwd.isEmpty() && !dueChanged) return done(task)
            val st = statuses.firstOrNull { it.name == cuStatus }
            val updated = task.copy(
                title = title,
                status = cuStatus,
                statusGroup = st?.type ?: task.statusGroup,
                statusColor = st?.color ?: task.statusColor,
                deadline = if (dueChanged) dueValue?.take(10) else task.deadline,
                deadlineFull = if (dueChanged) dueValue else task.deadlineFull,
                people = users.filter { it.id in cuPeople }.ifEmpty { task.people.filter { it.id in cuPeople } },
            )
            vm.saveClickUpTask(task, JsonObject(fwd), updated, JsonObject(back)) { ok -> saving = false; if (ok) done(updated) }
        }
    }

    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = loaded && !failed && PlanForm.valid(planDraft.fields),
        dirty = dirty,
        saving = saving,
        onDismiss = onDismiss,
        onConfirm = { save() },
        // Every kind of task can be deleted (Wim, 2026-12-05), except a repeating Google task only Google's sync service shows; Notion keeps the page in its trash.
        onDelete = if (task.kind == SourceKind.GTASKS && task.gOnly) null else ({ confirmDelete = true }),
        // Ticking off, after "Taak voltooien?", for every source that can hold it (Wim, 2026-12-06).
        secondary = if (vm.canComplete(task)) PanelAction(stringResource(R.string.action_complete), enabled = !saving && (loaded || attempt == 0)) { confirmComplete = true } else null,
        actions = { IconTooltip(stringResource(
            when (task.kind) {
                SourceKind.NOTION -> R.string.open_in_notion
                SourceKind.CLICKUP -> R.string.open_in_clickup
                SourceKind.GTASKS -> R.string.open_in_gtasks
            },
        )) { IconButton(onClick = { context.openWeb(task.url) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(
            when (task.kind) {
                SourceKind.NOTION -> R.string.open_in_notion
                SourceKind.CLICKUP -> R.string.open_in_clickup
                SourceKind.GTASKS -> R.string.open_in_gtasks
            },
        )) } } },
    ) {
        // The title gets room to wrap here instead of being cut off in the top bar.
        val project = model.settings.project(task.projectId)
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
        val kept = when (task.kind) {
            SourceKind.NOTION -> Place.NOTION
            SourceKind.CLICKUP -> Place.CLICKUP
            SourceKind.GTASKS -> Place.GTASKS
        }
        // The status as a menu button right under the title, before the project (Wim, 2026-12-12).
        val statusProp = schema?.statusProp?.takeIf { task.kind == SourceKind.NOTION && it in values.keys }
        val statusButton: (@Composable () -> Unit)? = when {
            !loaded || failed -> null
            statusProp != null -> {
                { StatusButton(values[statusProp] as? String, schema!!.statusOptions.map { StatusChoice(it.name, it.color) }) { values[statusProp] = it } }
            }
            task.kind == SourceKind.CLICKUP && (statuses.isNotEmpty() || task.priority != null) -> {
                {
                    // The priority beside the status, read-only (Wim, 2026-12-12).
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (statuses.isNotEmpty()) StatusButton(cuStatus, statuses.map { StatusChoice(it.name, it.color) }) { cuStatus = it }
                        task.priority?.let { PriorityChip(it) }
                    }
                }
            }
            else -> null
        }
        ProjectLine(hexColor(project?.color), project?.name.orEmpty(), kept, leading = statusButton)
        if (task.kind == SourceKind.CLICKUP && task.tags.isNotEmpty()) {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { task.tags.forEach { TagChip(it) } }
        }
        if (loaded && !failed) {
            val slots = PlanForm.slotChoices(model.data.events, model.settings, task.projectId, model.now, savedSlot?.key)
            // The other projects' slots: found by typing in the Tijdslot menu (Wim, 2026-12-20).
            val moreSlots = PlanForm.slotChoicesMore(model.data.events, model.settings, task.projectId, model.now)
            when (task.kind) {
                SourceKind.NOTION -> {
                    // The deadline keeps an optional time (Notion does, and Planner).
                    val dlProp = task.deadlineProp?.takeIf { it in values.keys }
                    val dl = dlProp?.let { values[it] as? String }
                    WhenSection(
                        task, model, planDraft, slots, meeting,
                        deadline = if (ownDue) due else Dates.localDay(dl, zone),
                        moreSlots = moreSlots,
                        hasDeadline = ownDue || dlProp != null || (partial && task.deadline != null),
                        deadlineEditable = ownDue || !partial,
                        onDeadline = { d, m ->
                            if (ownDue) {
                                due = d
                                dueMin = m
                            } else {
                                dlProp?.let { values[it] = NewKinds.deadlineValue(d, m, zone) }
                            }
                        },
                        ownMinutes = { vm.repo.ownMinutes(task) },
                        deadlineMinute = if (ownDue) dueMin else NewKinds.deadlineMinute(dl, zone),
                        withTime = true,
                        planAccess = planAccess,
                        openPicker = planFirst && attempt == 0,
                    )
                }
                SourceKind.GTASKS -> WhenSection(
                    task, model, planDraft, slots, meeting,
                    deadline = due,
                    moreSlots = moreSlots,
                    hasDeadline = !task.calendarOnly,
                    onDeadline = { d, m -> due = d; dueMin = m },
                    ownMinutes = { vm.repo.ownMinutes(task) },
                    deadlineMinute = dueMin,
                    withTime = dlAccess == GtaskTimes.Access.ALL,
                    planAccess = planAccess,
                    deadlineEditable = dueEditable,
                    hint = whenHint,
                    openPicker = planFirst && attempt == 0,
                )
                SourceKind.CLICKUP -> WhenSection(
                    task, model, planDraft, slots, meeting, due, !task.calendarOnly, { d, m -> due = d; dueMin = m }, { vm.repo.ownMinutes(task) }, dueMin, true, planAccess,
                    openPicker = planFirst && attempt == 0,
                    moreSlots = moreSlots,
                    // ClickUp's start date and time estimate, read-only in the planning card; not a start
                    // date that already is the planning or the deadline here.
                    extra = cu?.let { d -> d.start?.takeIf { TaskDates.START_DATE !in listOf(task.planField, task.dueField) } to d.estimateMin }?.takeIf { it.first != null || it.second != null }?.let { (start, estimate) ->
                        {
                            start?.let { st ->
                                val day = Dates.localDay(st, cuZone)
                                val min = NewKinds.deadlineMinute(st, cuZone)
                                if (day != null) ReadOnlyRow(Icons.Outlined.Start, stringResource(R.string.task_start_date), Format.dayMedium(day) + (min?.let { ", " + Format.minuteLabel(it) } ?: ""), place = Place.CLICKUP)
                            }
                            estimate?.let { m ->
                                ReadOnlyRow(Icons.Outlined.HourglassEmpty, stringResource(R.string.task_estimate), Format.duration(m, stringResource(R.string.hour_short)), place = Place.CLICKUP)
                            }
                        }
                    },
                )
            }
        }
        when {
            !loaded -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            failed -> LoadFailed(stringResource(R.string.task_load_failed), onRetry = { attempt++ }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            partial -> LoadFailed(stringResource(R.string.task_load_partial), onRetry = { attempt++ }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            task.kind == SourceKind.NOTION -> schema?.let { sc ->
                body?.let { b -> PageBody(b, stringResource(R.string.task_read_more_notion)) { context.openWeb(task.url) } }
                // Every other property in one card, in the order of the database's first view (the status
                // is the button under the title, the deadline has its own card; Wim, 2026-12-12).
                val order = sc.props.filter { it.name in values.keys && it.name != task.deadlineProp && it.name != sc.statusProp }
                if (order.isNotEmpty() || relations.isNotEmpty()) SectionTitle(stringResource(R.string.task_properties))
                if (order.isNotEmpty() || relations.isNotEmpty()) TileGroup {
                    order.forEach { p ->
                        when (p.type) {
                            "status", "select" -> MenuRow(
                                icon = fieldIcon(p.type),
                                label = p.name,
                                options = listOf<String?>(null) + p.options.map { it.name },
                                optionLabel = { it ?: stringResource(R.string.none) },
                                onChoose = { values[p.name] = it },
                                enabled = true,
                            ) { Text((values[p.name] as? String) ?: stringResource(R.string.none), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            "multi_select" -> {
                                val chosen = (values[p.name] as? List<*>).orEmpty().map { it.toString() }
                                // A value no longer among the options stays in the menu, so it can be taken off.
                                val names = p.options.map { it.name } + chosen.filter { c -> p.options.none { it.name == c } }
                                MultiMenuRow(
                                    icon = fieldIcon(p.type),
                                    label = p.name,
                                    value = chosen.joinToString(", ").ifEmpty { stringResource(R.string.none) },
                                    options = names,
                                    optionLabel = { it },
                                    checked = { it in chosen },
                                    onToggle = { o, on -> values[p.name] = if (on) chosen + o else chosen - o },
                                )
                            }
                            "checkbox" -> FormRow(fieldIcon(p.type), Modifier.toggleable(values[p.name] == true, role = Role.Switch) { values[p.name] = it }) {
                                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                CheckSwitch(values[p.name] == true)
                            }
                            "date" -> {
                                val v = values[p.name] as? String
                                // The deadline keeps an optional time (Notion does); another date keeps the time it has.
                                val withTime = p.name == task.deadlineProp
                                val minute = NewKinds.deadlineMinute(v, zone)
                                val day = Dates.localDay(v, zone)
                                FormRow(fieldIcon(p.type)) {
                                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    DateText(p.name, day, if (v == null) stringResource(R.string.none) else Format.value(v), { values[p.name] = NewKinds.deadlineValue(it, minute, zone) }, end = true, onClear = { values[p.name] = null })
                                }
                                if (withTime) FormRow(null) {
                                    Text(stringResource(R.string.field_deadline_time), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    DeadlineTimeButton(minute, enabled = v != null, onChange = { m -> values[p.name] = NewKinds.deadlineValue(day, m, zone) })
                                }
                            }
                            "people" -> PeopleRow(p.name, (values[p.name] as? List<*>).orEmpty().map { it.toString() }, users) { values[p.name] = it }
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
                    // Relation properties: shown, not edited here, with a lock (Wim, 2026-12-12).
                    relations.forEach { (name, keys) ->
                        FormRow(fieldIcon("relation")) {
                            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    keys.joinToString(", ") { titles[it]?.takeIf { t -> t.isNotEmpty() } ?: "…" },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            Icon(Icons.Outlined.Lock, stringResource(R.string.task_read_only), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            task.kind == SourceKind.GTASKS -> {
                // A repeating task only Google's sync service shows: the Tasks API can't change it (read-only).
                val gOnly = task.gOnly
                if (!gOnly) Spacer(Modifier.height(16.dp))
                if (!gOnly) TileGroup {
                    FormRow(Icons.AutoMirrored.Outlined.Notes, top = true) {
                        LinkField(gtNotes, { gtNotes = it }, stringResource(R.string.field_notes), Modifier.weight(1f), minLines = 3)
                    }
                }
            }
            else -> {
                body?.let { b -> PageBody(b, stringResource(R.string.task_read_more_clickup)) { context.openWeb(task.url) } }
                cu?.let { d -> ClickUpExtras(d) { context.openWeb(it) } }
                // The status is the button under the title (Wim, 2026-12-12).
                SectionTitle(stringResource(R.string.task_properties))
                TileGroup {
                    PeopleRow(stringResource(R.string.field_people), cuPeople.toList(), users.ifEmpty { task.people }) { cuPeople = it.toSet() }
                }
            }
        }
        TimeSection(task, model, onOpenEntry, onStartTimer)
    }

    if (confirmComplete) {
        // Completing closes the task screen: the task leaves the lists and "Ongedaan maken" brings it back.
        CompleteTaskDialog(
            task.title,
            onConfirm = { status ->
                confirmComplete = false
                // What was changed here is saved first.
                if (dirty && loaded && !failed && PlanForm.valid(planDraft.fields)) {
                    save { vm.completeTask(it, status) }
                } else {
                    saving = true
                    vm.completeTask(task, status) { ok -> saving = false; if (ok) onDismiss() }
                }
            },
            onDismiss = { confirmComplete = false },
            choices = remember(task.id) { vm.completeChoices(task) },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.task_delete_title),
            task.title,
            stringResource(R.string.action_delete),
            onConfirm = { confirmDelete = false; saving = true; vm.deleteTask(task) { ok -> saving = false; if (ok) onDismiss() } },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

/**
 * A people property as a dropdown with a check box per person: the people Planner knows by name,
 * and the chosen ones it doesn't as "Onbekend" (never their id, Wim 2026-12-05).
 */
@Composable
private fun PeopleRow(label: String, ids: List<String>, users: List<Person>, onChange: (List<String>) -> Unit) {
    val unknown = stringResource(R.string.person_unknown)
    val options = users.map { it.id } + ids.filter { id -> users.none { it.id == id } }
    MultiMenuRow(
        icon = fieldIcon("people"),
        label = label,
        value = People.names(ids, users, unknown).ifEmpty { stringResource(R.string.none) },
        options = options,
        optionLabel = { id -> People.name(id, users) ?: unknown },
        checked = { it in ids },
        onToggle = { id, on -> onChange(if (on) ids + id else ids - id) },
    )
}

/**
 * The deadline card, then the planning card: a day (none = not planned), a start (none = the
 * whole day) and an end; the project's time slots; the meeting it is linked to. Saved with Opslaan.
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
    // The day and, [withTime], the minute in one call: two calls each wrote the whole value from what
    // the screen held before the pick, so the second undid the first (a new day was lost, Wim 2026-12-12).
    onDeadline: (LocalDate?, Int?) -> Unit,
    ownMinutes: () -> Int,
    deadlineMinute: Int? = null,
    withTime: Boolean = false,
    planAccess: GtaskTimes.Access = GtaskTimes.Access.ALL,
    deadlineEditable: Boolean = true,
    hint: String? = null,
    extra: (@Composable () -> Unit)? = null,
    /** Opened with the calendar button: the planning picker opens at once. */
    openPicker: Boolean = false,
    /** Other projects' slots, found by typing in the Tijdslot menu. */
    moreSlots: List<CalEvent> = emptyList(),
) {
    val zone = model.zone
    val f = draft.fields
    // What the service can't hold is read-only (Wim, 2026-12-04): shown as text; where only a day
    // can be written, no start, end or time slot.
    val canPlan = planAccess != GtaskTimes.Access.NONE
    val dayOnly = planAccess == GtaskTimes.Access.DAY
    // Where the planning is kept: Planner itself, or the task's service.
    val planPlace = when (task.planIn) {
        TaskDates.PLANNER -> Place.PLANNER
        TaskDates.SERVICE -> if (task.kind == SourceKind.GTASKS) Place.GTASKS else Place.CLICKUP
        else -> null
    }
    // The deadline and the planning each in their own card under a heading (Wim, 2026-12-12); the
    // deadline's label is coloured by the time left (DeadlineLabel).
    if (hasDeadline) {
        SectionTitle(stringResource(R.string.field_deadline))
        TileGroup {
            val shown = if (!deadlineEditable) {
                task.deadlineFull ?: task.deadline
            } else {
                deadline?.let { d ->
                    if (withTime && deadlineMinute != null) d.atStartOfDay(zone).plusMinutes(deadlineMinute.toLong()).toOffsetDateTime().toString() else d.toString()
                }
            }
            // The label sits with the date it is about (Wim, 2026-12-12), and only when it adds something:
            // late, today or tomorrow. A later deadline's label would only repeat the date.
            val urgent = shown != null && !task.done && DeadlineLabel.of(shown, model.now, zone)?.urgency != DeadlineLabel.Urgency.Later
            val chip: @Composable () -> Unit = { if (urgent) DeadlineChip(shown, model.now, zone, done = task.done) }
            if (!deadlineEditable) {
                val day = Dates.localDay(task.deadlineFull ?: task.deadline, zone)
                val minute = NewKinds.deadlineMinute(task.deadlineFull, zone)
                FormRow(Icons.Outlined.Flag) {
                    Text(
                        day?.let { Format.dayMedium(it) + (minute?.let { m -> ", " + Format.minuteLabel(m) } ?: "") } ?: stringResource(R.string.none),
                        Modifier.weight(1f).padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    chip()
                }
            } else {
                // Day and time in one row and one picker (Wim, 2026-12-05), the label at its end.
                FormRow(Icons.Outlined.Flag) {
                    WhenRow(
                        null,
                        PlanFields(deadline, deadlineMinute.takeIf { withTime && deadline != null }, null),
                        empty = stringResource(R.string.none),
                        clearLabel = stringResource(R.string.action_delete),
                        withStart = withTime,
                        withEnd = false,
                        noStart = stringResource(R.string.no_time),
                        onPick = { p ->
                            val value = NewKinds.pickedDeadline(p, withTime, zone)
                            onDeadline(Dates.localDay(value, zone), NewKinds.deadlineMinute(value, zone))
                        },
                        onClear = { onDeadline(null, null) },
                        modifier = Modifier.weight(1f),
                        today = Dates.dayOf(model.now, zone),
                    )
                    chip()
                }
            }
        }
    }
    // No planning card where there is nothing to show or change.
    if (!canPlan && f.day == null && hint == null && extra == null) return
    SectionTitle(stringResource(R.string.task_planning))
    TileGroup {
    if (hint != null) {
        FormRow(Icons.Outlined.Info) {
            Text(hint, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (!canPlan && f.day != null) {
        ReadOnlyRow(Icons.Outlined.EventAvailable, stringResource(R.string.task_day), whenText(f, "", noEnd = GtaskTimes.startOnly(task)), place = planPlace)
    }
    if (canPlan) {
    // The day, start and end in one row and one picker (Wim, 2026-12-05); no quick-day chips (Wim: clutter).
    FormRow(Icons.Outlined.EventAvailable) {
        WhenRow(
            stringResource(R.string.task_day),
            f,
            empty = stringResource(R.string.not_planned),
            clearLabel = stringResource(R.string.action_delete),
            withStart = !dayOnly,
            withEnd = true,
            noStart = stringResource(R.string.all_day),
            noEnd = GtaskTimes.startOnly(task),
            startOpen = openPicker,
            onPick = { picked ->
                var next = picked
                val inSlot = draft.slot
                if (inSlot != null && next != f) {
                    // Out of its slot onto another day at the same hours: it keeps the length it has in the slot.
                    if (next.day != f.day && next.start == f.start && next.end == f.end && next.start != null) {
                        next = PlanForm.withStart(next.copy(end = next.start!! + ownMinutes(), days = 0), next.start)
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
    if ((slots.isNotEmpty() || moreSlots.isNotEmpty()) && !dayOnly) {
        MenuRow(
            icon = Icons.AutoMirrored.Outlined.ListAlt,
            label = stringResource(R.string.kind_slot),
            options = listOf<CalEvent?>(null) + slots,
            more = moreSlots,
            optionLabel = { it?.let { e -> slotLabel(e, zone, if (e in moreSlots) model.settings.project(Slots.parse(e, model.settings).projectId)?.name else null) } ?: stringResource(R.string.none) },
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
        ) { Text(draft.slot?.let { slotLabel(it, zone, if (it in moreSlots) model.settings.project(Slots.parse(it, model.settings).projectId)?.name else null) } ?: stringResource(R.string.none), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
    if (meeting != null && !draft.leaveMeeting) {
        FormRow(Icons.Outlined.Groups) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(stringResource(R.string.field_meeting), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(meeting.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconTooltip(stringResource(R.string.leave_meeting)) { IconButton(onClick = { draft.leaveMeeting = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.leave_meeting)) } }
        }
    }
    }
    extra?.invoke()
    }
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

private fun slotLabel(e: CalEvent, zone: ZoneId, project: String? = null): String =
    (project?.let { "$it · " } ?: "") + Format.dayMedium(Dates.dayOf(e.start, zone)) + ", " + Format.minuteLabel(Dates.minuteOfDay(e.start, zone)) + "–" + Format.minuteLabel(Dates.minuteOfDay(e.end, zone).let { if (it == 0) 24 * 60 else it } % (24 * 60))

/** Tijd: logged time for this task against what is planned, its entries, and a play button that opens the new-timer form with the task filled in (as on the PC). */
@Composable
private fun TimeSection(task: Task, model: CalendarModel, onOpenEntry: (TimeEntry) -> Unit, onStartTimer: (Task) -> Unit) {
    val project = model.settings.project(task.projectId)
    if (project?.time?.ready != true) return
    val entries = model.data.entries.filter { task.id in it.taskIds }.sortedByDescending { it.start }
    val logged = TimeTracking.minutes(entries, model.now)
    SectionTitle(stringResource(R.string.time))
    TileGroup {
    FormRow(Icons.Outlined.Timer) {
        Text(
            // A planning is no target for the time (Wim, 2026-12-05): only what was logged.
            stringResource(R.string.time_logged, Format.duration(logged, stringResource(R.string.hour_short))),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        IconTooltip(stringResource(R.string.timer_start_for, task.title)) { IconButton(onClick = { onStartTimer(task) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.timer_start_for, task.title)) } }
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

/**
 * A Notion task's page text, read-only (NotionBlocks): its first lines under "Beschrijving" with a
 * lock, then "Verder lezen in Notion" when the page holds more. The same as the PC's PageBody.
 */
@Composable
private fun PageBody(body: NotionBlocks.Body, moreLabel: String, onOpen: () -> Unit) {
    if (body.lines.isEmpty() && !body.more) return
    LockedTitle(stringResource(R.string.task_description))
    TileGroup {
        if (body.lines.isNotEmpty()) FormRow(null) {
            Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                body.lines.forEach { l ->
                    when (l.kind) {
                        NotionBlocks.Kind.Divider -> Spacer(Modifier.height(8.dp))
                        else -> Text(
                            when (l.kind) {
                                NotionBlocks.Kind.Item -> "• " + l.text
                                NotionBlocks.Kind.Number -> "${l.n}. " + l.text
                                NotionBlocks.Kind.Todo -> (if (l.checked) "☑ " else "☐ ") + l.text
                                else -> l.text
                            },
                            style = when (l.kind) {
                                NotionBlocks.Kind.Heading -> MaterialTheme.typography.titleSmall
                                NotionBlocks.Kind.Code -> MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                                else -> MaterialTheme.typography.bodyMedium
                            },
                            color = if (l.kind == NotionBlocks.Kind.Heading) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (body.more) FormRow(Icons.AutoMirrored.Outlined.OpenInNew, onClick = onOpen) {
            Text(moreLabel, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** A card's heading with a lock: what's in it can't be changed here. */
@Composable
private fun LockedTitle(text: String) {
    Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Outlined.Lock, stringResource(R.string.task_read_only), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A ClickUp task's checklists, subtasks and attachments, read-only (ClickUpDetails), each in its own
 * card; a subtask or attachment opens in ClickUp or the browser. The same as the PC's ClickUpExtras.
 */
@Composable
private fun ClickUpExtras(d: ClickUpDetails.Details, onOpen: (String) -> Unit) {
    d.checklists.forEach { c ->
        LockedTitle(stringResource(R.string.task_checklist))
        TileGroup {
            FormRow(Icons.Outlined.Checklist) {
                Text(
                    (if (c.name.isNotEmpty()) c.name + " · " else "") + stringResource(R.string.task_check_progress, c.done, c.total),
                    Modifier.weight(1f).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            c.items.forEach { x ->
                FormRow(if (x.done) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank) {
                    Text(
                        x.name,
                        Modifier.weight(1f).padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (x.done) TextDecoration.LineThrough else null),
                        color = if (x.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
    if (d.subtasks.isNotEmpty()) {
        LockedTitle(stringResource(R.string.task_subtasks))
        TileGroup {
            d.subtasks.forEach { x ->
                FormRow(if (x.done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, onClick = { onOpen(x.url) }) {
                    Text(
                        x.name,
                        Modifier.weight(1f).padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (x.done) TextDecoration.LineThrough else null),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    if (d.attachments.isNotEmpty()) {
        LockedTitle(stringResource(R.string.task_attachments))
        TileGroup {
            d.attachments.forEach { x ->
                FormRow(Icons.Outlined.AttachFile, onClick = { onOpen(x.url) }) {
                    Text(x.title, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
