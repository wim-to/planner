package to.wim.planner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import to.wim.planner.data.model.ListReorder
import to.wim.planner.data.model.runSuspendCatching
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import to.wim.planner.ui.components.MoveArrows
import to.wim.planner.ui.components.OptionsMenu
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.planner.R
import to.wim.planner.data.api.CuNode
import to.wim.planner.data.api.DatabaseHit
import to.wim.planner.data.api.GoogleScope
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.AccountGroups
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.DeviceCalendars
import to.wim.planner.data.model.ExtraDef
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.model.ExtraProp
import to.wim.planner.data.model.GTaskList
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.MeetingNotes
import to.wim.planner.data.model.NotesConfig
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.TaskCompletion
import to.wim.planner.data.model.DateFields
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.TaskSource
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.data.model.TimeFields
import to.wim.planner.data.model.TogglClientRef
import to.wim.planner.data.model.TogglConfig
import to.wim.planner.data.model.TogglProject
import to.wim.planner.data.model.TogglWorkspace
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ChoiceRow
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.ConnectedRow
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.ExtraFieldInputs
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.LoadFailed
import to.wim.planner.ui.components.Nested
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.hexColor
import to.wim.planner.data.model.SourceColors
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.viewmodel.PlannerViewModel

/** A project: name, colour, time slots, task sources, time tracking and meeting notes. */
@Composable
fun ProjectEditor(
    project: Project,
    isNew: Boolean,
    vm: PlannerViewModel,
    notionConnected: Boolean,
    clickUpConnected: Boolean,
    googleConnected: Boolean,
    togglConnected: Boolean,
    onSave: (Project) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(project.name) }
    var color by rememberSaveable { mutableStateOf(project.color) }
    var sources by rememberKept { mutableStateOf(project.sources) }
    // The time tracking is a Notion database or Toggl, never both ([Project.withTime], [Project.withToggl]).
    var tracking by rememberKept { mutableStateOf(project) }
    // Where this project's time slots are saved and whether they show as busy or free (Wim, 2026-12-08).
    var slotCal by rememberSaveable { mutableStateOf(project.slotCal) }
    var slotFree by rememberSaveable { mutableStateOf(project.slotFree) }
    var pickColor by rememberSaveable { mutableStateOf(false) }
    // The meeting notes database (MeetingNotes, Wim 2026-12-10).
    var notes by rememberKept { mutableStateOf(project.notes) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    FullScreenDialog(
        title = stringResource(if (isNew) R.string.project_new else R.string.project_edit),
        confirm = stringResource(R.string.action_save),
        confirmEnabled = name.isNotBlank(),
        dirty = name != project.name || color != project.color || sources != project.sources || tracking.time != project.time || tracking.toggl != project.toggl || slotCal != project.slotCal || slotFree != project.slotFree || notes != project.notes,
        onDismiss = onDismiss,
        onConfirm = { onSave(project.copy(name = name.trim(), color = color, sources = sources, time = tracking.time, toggl = tracking.toggl, slotCal = slotCal, slotFree = slotFree, notes = notes)) },
        onDelete = if (!isNew) ({ confirmDelete = true }) else null,
    ) {
        TileGroup {
            Tile { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            SettingRow(title = stringResource(R.string.color), onClick = { pickColor = true }) { ColorDot(hexColor(color), size = 24) }
        }

        SectionTitle(stringResource(R.string.slots_section))
        SlotFields(slotCal, slotFree, vm, onCal = { slotCal = it }, onFree = { slotFree = it })

        SourcesEditor(sources, vm, notionConnected, clickUpConnected, googleConnected, projectColor = color, heading = { SectionTitle(stringResource(R.string.sources)) }) { sources = it }

        // The heading names the section only; the card shows where the entries are kept, as a task source does.
        SectionTitle(stringResource(R.string.time_tracking))
        TimeEditor(tracking, vm, notionConnected, googleConnected, togglConnected) { tracking = it }

        // An event of this project links a note from this database or makes a new one.
        SectionTitle(stringResource(R.string.notes_title))
        NotesEditor(notes, vm, notionConnected) { notes = it }
    }

    if (pickColor) ColorPicker(color, onPick = { c -> c?.let { color = it }; pickColor = false }, onDismiss = { pickColor = false }, allowDefault = false)
    if (confirmDelete) {
        ConfirmDialog(stringResource(R.string.project_delete_title), project.name, stringResource(R.string.action_delete), onConfirm = { confirmDelete = false; onDelete() }, onDismiss = { confirmDelete = false }, destructive = true)
    }
}

/** A project's meeting notes database, or the button to choose one. On the project's own page. */
@Composable
fun NotesEditor(notes: NotesConfig?, vm: PlannerViewModel, notionConnected: Boolean, onChange: (NotesConfig?) -> Unit) {
    var pickNotesDb by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (notes != null) {
        NotesConfigEditor(notes, vm, notionConnected, onChange = onChange, onPickDb = { pickNotesDb = true }, onRemove = { onChange(null) })
    } else {
        FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AddButton(stringResource(R.string.notes_choose), enabled = notionConnected) { pickNotesDb = true }
        }
    }
    if (pickNotesDb) {
        DatabasePicker(vm, onPick = { db, acct ->
            pickNotesDb = false
            // The date and attendees fields are guessed from the database; each can be changed below.
            scope.launch {
                val sc = runCatching { vm.repo.schema(db.id, acct) }.getOrNull()
                onChange(if (sc != null) MeetingNotes.detect(db.id, db.title, sc, stored(acct)) else NotesConfig(db = db.id, dbTitle = db.title, acct = stored(acct)))
            }
        }, onDismiss = { pickNotesDb = false })
    }
}

/**
 * A project's time slot calendar and whether its slots show as busy or free. On the project's own
 * Tijdsloten page in Settings and in the new-project form (Wim, 2026-12-14).
 */
@Composable
fun SlotFields(slotCal: String?, slotFree: Boolean, vm: PlannerViewModel, onCal: (String?) -> Unit, onFree: (Boolean) -> Unit) {
    val slotCalendars = to.wim.planner.data.model.CalendarOrder.sort(
        vm.state.collectAsState().value.data.calendars.filter { it.writable && !it.birthdays && !DeviceCalendars.isDevice(it.id) },
        vm.settings.collectAsState().value,
    )
    TileGroup {
        // Every project has one (Wim, 2026-12-15): without a choice, the main account's own calendar.
        val shown = slotCal ?: to.wim.planner.data.model.SlotCalendar.default(slotCalendars)
        val chosen = slotCalendars.firstOrNull { it.id == shown }
        ChoiceRow(
            title = stringResource(R.string.slot_calendar),
            value = chosen?.name ?: shown ?: stringResource(R.string.none),
            options = slotCalendars,
            optionLabel = { it.name },
            onChoose = { onCal(it.id) },
            selected = chosen,
        )
        ConnectedRow(
            title = stringResource(R.string.slot_show_as),
            options = listOf(false, true),
            optionLabel = { stringResource(if (it) R.string.availability_free else R.string.availability_busy) },
            onChoose = onFree,
            selected = slotFree,
        )
    }
}

/**
 * A project's task sources, each in its own card, and the buttons to add one. On the project's own
 * Takenbronnen page in Settings and in the new-project form (Wim, 2026-12-14).
 */
@Composable
fun SourcesEditor(
    sources: List<TaskSource>,
    vm: PlannerViewModel,
    notionConnected: Boolean,
    clickUpConnected: Boolean,
    googleConnected: Boolean,
    /** The project's colour: a source without its own colour takes it. */
    projectColor: String?,
    /** The heading above the cards; the Add button sits on its right (Wim, 2026-12-16). */
    heading: @Composable () -> Unit,
    onChange: (List<TaskSource>) -> Unit,
) {
    var addNotion by rememberSaveable { mutableStateOf(false) }
    // A new database from Planner's template (Wim, 2026-12-16): the page to make it in, then a confirmation.
    var newNotion by rememberSaveable { mutableStateOf(false) }
    var newIn by remember { mutableStateOf<Pair<DatabaseHit, String>?>(null) }
    var making by remember { mutableStateOf(false) }
    var addClickUp by rememberSaveable { mutableStateOf(false) }
    var addGoogleTasks by rememberSaveable { mutableStateOf(false) }
    val lists by vm.accountLists.collectAsState()
    // The account a source is read with, shown when its service has several.
    fun accountLabel(service: Service, acct: String?): String? {
        val list = lists[service].orEmpty()
        if (list.size <= 1) return null
        return list.firstOrNull { it.acct == (acct ?: Accounts.defaultAcct(service)) }?.label
    }
    val set = { i: Int, src: TaskSource -> onChange(sources.toMutableList().also { it[i] = src }) }
    val remove = { i: Int -> onChange(sources.filterIndexed { j, _ -> j != i }) }
    Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { heading() }
        SourcesAddMenu(
            listOf(
                Triple(R.string.source_add_notion, notionConnected) { addNotion = true },
                Triple(R.string.source_new_notion, notionConnected && !making) { newNotion = true },
                Triple(R.string.source_add_clickup, clickUpConnected) { addClickUp = true },
                Triple(R.string.source_add_gtasks, googleConnected) { addGoogleTasks = true },
            ),
        )
    }
    if (sources.isEmpty()) Text(stringResource(R.string.sources_none), Modifier.padding(horizontal = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    sources.forEachIndexed { i, src ->
        // Up and down arrows on each card once a project has several (Wim, 2026-12-16): no own order page.
        val move = if (sources.size > 1) SourceMove(
            up = if (i > 0) ({ onChange(ListReorder.move(sources, i, i - 1)) }) else null,
            down = if (i < sources.lastIndex) ({ onChange(ListReorder.move(sources, i, i + 1)) }) else null,
        ) else null
        CompositionLocalProvider(LocalSourceMove provides move) {
        when (src) {
            is NotionSource -> NotionSourceRow(src, vm, accountLabel(Service.NOTION, src.acct), projectColor, onChange = { set(i, it) }, onRemove = { remove(i) })
            is ClickUpSource -> ClickUpSourceRow(src, accountLabel(Service.CLICKUP, src.acct), projectColor, onChange = { set(i, it) }, onRemove = { remove(i) })
            is GoogleTasksSource -> GoogleTasksSourceRow(src, accountLabel(Service.GOOGLE, src.acct), projectColor, onChange = { set(i, it) }, onRemove = { remove(i) })
        }
        }
    }
    if (!notionConnected || !clickUpConnected) {
        Text(stringResource(R.string.sources_connect_first), Modifier.padding(horizontal = 32.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (addNotion) DatabasePicker(vm, onPick = { db, acct -> onChange(sources + NotionSource(db.id, db.title, acct = stored(acct))); addNotion = false }, onDismiss = { addNotion = false })
    if (newNotion) {
        DatabasePicker(
            vm,
            title = stringResource(R.string.task_db_create_in),
            empty = stringResource(R.string.routine_pages_none),
            search = { q, acct -> vm.repo.notionPages(acct, q) },
            onPick = { page, acct -> newNotion = false; newIn = page to acct },
            onDismiss = { newNotion = false },
        )
    }
    val dbTitle = stringResource(R.string.task_db_title)
    val names = to.wim.planner.data.model.TaskTemplate.Names(
        stringResource(R.string.task_col_name), stringResource(R.string.task_col_status),
        stringResource(R.string.task_col_planning), stringResource(R.string.task_col_deadline),
    )
    val latest by rememberUpdatedState(sources)
    val change by rememberUpdatedState(onChange)
    newIn?.let { (page, acct) ->
        ConfirmDialog(
            title = stringResource(R.string.task_db_create_q, dbTitle, page.title),
            text = null,
            confirm = stringResource(R.string.routine_create_ok),
            onConfirm = {
                newIn = null
                making = true
                vm.createTaskDb(acct, page.id, dbTitle, names) { src ->
                    making = false
                    if (src != null) change(latest + src)
                }
            },
            onDismiss = { newIn = null },
        )
    }
    if (addClickUp) ClickUpPicker(vm, onPick = { node, acct -> onChange(sources + ClickUpSource(node.level, node.id, node.name, mine = true, team = node.team, acct = stored(acct))); addClickUp = false }, onDismiss = { addClickUp = false })
    if (addGoogleTasks) {
        GoogleTasksPicker(vm, onPick = { l, acct ->
            val a = acct.takeIf { it != Accounts.MAIN }
            if (sources.none { it is GoogleTasksSource && it.id == l.id }) onChange(sources + GoogleTasksSource(l.id, l.title, acct = a))
            addGoogleTasks = false
        }, onDismiss = { addGoogleTasks = false })
    }
}

/**
 * Where a project's time goes: a Notion database or Toggl Track, or the buttons to choose one
 * ([tracking]'s time and toggl). On the project's own Tijdregistratie page in
 * Settings and in the new-project form (Wim, 2026-12-14).
 */
@Composable
fun TimeEditor(
    tracking: Project,
    vm: PlannerViewModel,
    notionConnected: Boolean,
    googleConnected: Boolean,
    togglConnected: Boolean,
    onChange: (Project) -> Unit,
) {
    var choosingToggl by rememberSaveable { mutableStateOf(false) }
    var pickTimeDb by rememberSaveable { mutableStateOf(false) }
    var notTimeDb by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val lists by vm.accountLists.collectAsState()
    // Time entries are pages in a Notion database, or read from Toggl Track.
    val t = tracking.time
    val g = tracking.toggl
    when {
        t != null -> TimeConfigEditor(t, vm, notionConnected, onChange = { onChange(tracking.withTime(it)) }, onPickDb = { pickTimeDb = true }, onRemove = { onChange(tracking.withTime(null)) })
        g != null -> TogglConfigEditor(g, vm, lists[Service.TOGGL].orEmpty(), onChange = { onChange(tracking.withToggl(it)) }, onRemove = { onChange(tracking.withToggl(null)); choosingToggl = false })
        choosingToggl -> TogglSetUp(vm, googleConnected, togglConnected, onReady = { onChange(tracking.withToggl(it)) }, onCancel = { choosingToggl = false })
        else -> FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AddButton(stringResource(R.string.time_tracking_notion), enabled = notionConnected) { pickTimeDb = true }
            AddButton(stringResource(R.string.place_toggl), enabled = true) { choosingToggl = true }
        }
    }
    notTimeDb?.let { Text(stringResource(R.string.time_not_time_db, it), Modifier.padding(horizontal = 32.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    if (pickTimeDb) {
        DatabasePicker(vm, onPick = { db, acct ->
            pickTimeDb = false
            // The fields are guessed from the database; each one can be changed below.
            scope.launch {
                val sc = runCatching { vm.repo.schema(db.id, acct) }.getOrNull()
                val guess = sc?.let { TimeFields.detect(db.id, db.title, it.titleProp, it.timeProps()) }
                notTimeDb = if (sc != null && guess == null) db.title.ifBlank { db.id } else null
                if (guess != null) onChange(tracking.withTime(guess.copy(acct = stored(acct))))
                if (sc == null) onChange(tracking.withTime(TimeConfig(db = db.id, title = "", date = "", status = "", running = "", done = "", dbTitle = db.title, acct = stored(acct))))
                choosingToggl = false
            }
        }, onDismiss = { pickTimeDb = false })
    }
}

/**
 * Toggl Track chosen for a project without a key yet: the API key (checked with Toggl, then kept
 * by the Planner server) and, once connected, the first workspace as the project's scope.
 */
@Composable
private fun TogglSetUp(vm: PlannerViewModel, googleConnected: Boolean, togglConnected: Boolean, onReady: (TogglConfig) -> Unit, onCancel: () -> Unit) {
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready by rememberUpdatedState(onReady)
    LaunchedEffect(togglConnected, attempt) {
        if (!togglConnected) return@LaunchedEffect
        loadFailed = false
        val acct = vm.accountLists.value[Service.TOGGL].orEmpty().firstOrNull { it.status == AccountStatus.CONNECTED }?.acct
        runSuspendCatching { vm.repo.togglWorkspaces(acct) }
            .onSuccess { list -> list.firstOrNull()?.let { ready(TogglConfig(it.id, it.name, TogglConfig.WORKSPACE, acct = stored(acct))) } ?: run { loadFailed = true } }
            .onFailure { loadFailed = true }
    }
    SourceCard(
        Place.TOGGL,
        stringResource(R.string.place_toggl),
        null,
        actions = { IconTooltip(stringResource(R.string.action_cancel)) { IconButton(onClick = onCancel, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_cancel)) } } },
    ) {
        if (!togglConnected) {
            OutlinedTextField(
                key,
                { key = it; error = null },
                label = { Text(stringResource(R.string.toggl_key)) },
                supportingText = { Text(error?.let { stringResource(it) } ?: stringResource(R.string.toggl_key_help)) },
                isError = error != null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().padding(CardField),
            )
            if (!googleConnected) Text(stringResource(R.string.account_needs_google), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        busy = true
                        scope.launch {
                            error = togglError(vm.repo.connectToggl(key))
                            if (error == null) key = ""
                            busy = false
                        }
                    },
                    enabled = googleConnected && key.isNotBlank() && !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.action_connect)) }
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        } else if (loadFailed) {
            LoadFailed(stringResource(R.string.load_failed), onRetry = { attempt++ }, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
        } else {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

/**
 * A project's Toggl setup: workspace (of every connected Toggl account, grouped per account when
 * there are several), scope (the whole workspace, one client or one project) and the client or
 * project.
 */
@Composable
private fun TogglConfigEditor(g: TogglConfig, vm: PlannerViewModel, accounts: List<AccountInfo>, onChange: (TogglConfig) -> Unit, onRemove: () -> Unit) {
    // The workspaces with the account they come from.
    var workspaces by remember { mutableStateOf<List<Pair<String, TogglWorkspace>>?>(null) }
    val connected = accounts.filter { it.status == AccountStatus.CONNECTED }
    val acct = g.acct ?: Accounts.FIRST
    // A scope chosen but not completed with a client or project yet: the setup stays as it was until it is.
    var scope by remember(g.scope) { mutableStateOf(g.scope) }
    var clients by remember(g.workspaceId, g.acct) { mutableStateOf<List<TogglClientRef>?>(null) }
    var projects by remember(g.workspaceId, g.acct) { mutableStateOf<List<TogglProject>?>(null) }
    // The workspaces and the scope's list fail on their own; Opnieuw proberen loads what is missing.
    var attempt by remember { mutableIntStateOf(0) }
    var spacesFailed by remember { mutableStateOf(false) }
    var listFailed by remember(g.workspaceId, g.acct) { mutableStateOf(false) }
    val failed = spacesFailed || listFailed
    LaunchedEffect(attempt) {
        if (workspaces != null) return@LaunchedEffect
        spacesFailed = false
        runSuspendCatching { connected.flatMap { a -> vm.repo.togglWorkspaces(a.acct).map { a.acct to it } } }
            .onSuccess { workspaces = it }.onFailure { spacesFailed = true }
    }
    LaunchedEffect(g.workspaceId, g.acct, scope, attempt) {
        listFailed = false
        when (scope) {
            TogglConfig.CLIENT -> if (clients == null) runSuspendCatching { vm.repo.togglClients(g.workspaceId, g.acct) }.onSuccess { clients = it; listFailed = false }.onFailure { listFailed = true }
            TogglConfig.PROJECT -> if (projects == null) runSuspendCatching { vm.repo.togglProjects(g.workspaceId, g.acct) }.onSuccess { projects = it; listFailed = false }.onFailure { listFailed = true }
        }
    }
    SourceCard(
        Place.TOGGL,
        stringResource(R.string.place_toggl),
        listOfNotNull(g.workspaceName.ifBlank { null }, accounts.takeIf { it.size > 1 }?.firstOrNull { it.acct == acct }?.label).joinToString(" · ").ifEmpty { null },
        actions = { IconTooltip(stringResource(R.string.toggl_remove)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.toggl_remove)) } } },
    ) {
        val spaces = workspaces.orEmpty().ifEmpty { listOf(acct to TogglWorkspace(g.workspaceId, g.workspaceName)) }
        val several = connected.size > 1
        ChoiceField(
            label = stringResource(R.string.toggl_workspace),
            value = g.workspaceName.ifBlank { g.workspaceId.toString() },
            options = spaces,
            optionLabel = { it.second.name.ifBlank { it.second.id.toString() } },
            onChoose = { (a, w) ->
                if (w.id != g.workspaceId || a != acct) onChange(TogglConfig(w.id, w.name, TogglConfig.WORKSPACE, raw = g.raw, acct = stored(a)))
            },
            enabled = workspaces != null,
            contentPadding = CardField,
            groupOf = if (several) ({ (a, _) -> accounts.firstOrNull { it.acct == a }?.label ?: a }) else null,
        )
        ChoiceField(
            label = stringResource(R.string.toggl_scope),
            value = stringResource(scopeLabel(scope)),
            options = TogglConfig.SCOPES,
            optionLabel = { stringResource(scopeLabel(it)) },
            onChoose = { s ->
                scope = s
                if (s == TogglConfig.WORKSPACE) onChange(g.copy(scope = s, id = null, name = null))
            },
            contentPadding = CardField,
        )
        val chosen = if (g.scope == scope) g.name ?: g.id?.toString() else null
        val none = stringResource(R.string.none)
        Nested {
        when (scope) {
            TogglConfig.CLIENT -> ChoiceField(
                label = stringResource(R.string.toggl_client),
                value = chosen ?: none,
                options = clients.orEmpty(),
                optionLabel = { it.name },
                onChoose = { c -> onChange(g.copy(scope = scope, id = c.id, name = c.name)) },
                enabled = clients != null,
                contentPadding = CardField,
            )
            TogglConfig.PROJECT -> ChoiceField(
                label = stringResource(R.string.toggl_project),
                value = chosen ?: none,
                options = projects.orEmpty(),
                optionLabel = { it.name },
                onChoose = { p -> onChange(g.copy(scope = scope, id = p.id, name = p.name)) },
                enabled = projects != null,
                contentPadding = CardField,
            )
        }
        }
        if (failed) {
            Text(stringResource(R.string.load_failed), Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { attempt++ }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.action_retry)) }
        }
        Text(stringResource(R.string.toggl_read_only), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun scopeLabel(scope: String) = when (scope) {
    TogglConfig.CLIENT -> R.string.toggl_client
    TogglConfig.PROJECT -> R.string.toggl_project
    else -> R.string.toggl_workspace
}

/**
 * A task source, a routine database, a routine category or the time database: a card with its place
 * (or [leading]), name and actions on top, its fields below.
 */
@Composable
internal fun SourceCard(place: Place?, title: String, subtitle: String?, actions: @Composable () -> Unit, leading: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = AppShapes.Tiles, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(Modifier.padding(bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) leading() else if (place != null) PlaceIcon(place)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LocalSourceMove.current?.let { m -> MoveArrows(m.up, m.down) }
                actions()
            }
            content()
        }
    }
}

/** Moving a task source one place up or down; null where it can't go further. */
private class SourceMove(val up: (() -> Unit)?, val down: (() -> Unit)?)

/** Set by [SourcesEditor] around each card, so [SourceCard] shows the arrows. */
private val LocalSourceMove = compositionLocalOf<SourceMove?> { null }

/** One Add button with a menu of the kinds of task source; a kind whose service isn't connected is greyed out. */
@Composable
internal fun SourcesAddMenu(entries: List<Triple<Int, Boolean, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        AddButton(stringResource(R.string.action_add), enabled = true) { open = true }
        val labels = entries.map { stringResource(it.first) }
        OptionsMenu(open, onDismissRequest = { open = false }, options = entries, labels = labels) { shown ->
            shown.forEach { e ->
                DropdownMenuItem(text = { Text(stringResource(e.first)) }, enabled = e.second, onClick = { open = false; e.third() })
            }
        }
    }
}

internal val CardField = PaddingValues(horizontal = 12.dp, vertical = 4.dp)

@Composable
private fun AddButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes(), enabled = enabled, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
        Icon(Icons.Rounded.Add, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label)
    }
}

/**
 * A Notion source: the planning and the deadline property, chosen by the user (no guess), and
 * "only tasks assigned to me". An older source with guessed properties is made explicit once.
 */
@Composable
private fun NotionSourceRow(src: NotionSource, vm: PlannerViewModel, account: String?, projectColor: String?, onChange: (NotionSource) -> Unit, onRemove: () -> Unit) {
    var schema by remember(src.db) { mutableStateOf<NotionSchema?>(null) }
    var failed by remember(src.db) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(src.db, attempt) {
        failed = false
        schema = vm.repo.schemaOrLoaded(src.db, src.acct)
        failed = schema == null
    }
    val current by rememberUpdatedState(src)
    val change by rememberUpdatedState(onChange)
    val sc = schema
    val fields = sc?.let { TaskDates.sourceFields(src, it.dates) }
    LaunchedEffect(sc, src.manual) {
        val f = fields
        if (f != null && !current.manual) change(current.copy(manual = true, planning = f.planning, deadline = f.deadline))
    }
    SourceCard(
        Place.NOTION,
        src.title.ifBlank { src.db },
        account,
        actions = { IconTooltip(stringResource(R.string.source_remove)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.source_remove)) } } },
    ) {
        SourceColorRow(src, projectColor) { onChange(it as NotionSource) }
        if (sc != null && fields != null) {
            val none = stringResource(R.string.none)
            // A chosen property the database lost stays the choice until another one is picked.
            val missing = TaskDates.missingDateProp(src, sc.dates)
            val chosen = if (src.manual) DateFields(src.planning?.ifEmpty { null }, src.deadline?.ifEmpty { null }) else fields
            fun set(planning: String?, deadline: String?) = onChange(src.copy(manual = true, planning = planning, deadline = deadline))
            ChoiceField(
                label = stringResource(R.string.field_planning_property),
                value = chosen.planning ?: none,
                options = listOf("") + sc.dates.filter { it != chosen.deadline },
                optionLabel = { it.ifEmpty { none } },
                onChoose = { set(it.ifEmpty { null }, chosen.deadline) },
                contentPadding = CardField,
                isError = chosen.planning != null && chosen.planning !in sc.dates,
            )
            ChoiceField(
                label = stringResource(R.string.field_deadline_property),
                value = chosen.deadline ?: none,
                options = listOf("") + sc.dates.filter { it != chosen.planning },
                optionLabel = { it.ifEmpty { none } },
                onChoose = { set(chosen.planning, it.ifEmpty { null }) },
                contentPadding = CardField,
                isError = chosen.deadline != null && chosen.deadline !in sc.dates,
            )
            val hint = when {
                fields.planning == null && fields.deadline == null -> R.string.source_dates_none
                fields.planning == null -> R.string.source_dates_deadline_only
                fields.deadline == null -> R.string.source_dates_planning_only
                else -> null
            }
            if (missing != null) {
                Text(stringResource(R.string.error_prop_missing, missing, src.title), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else {
                hint?.let { SourceHint(it) }
            }
            val people = sc.people
            if (people.isNotEmpty()) SwitchRow(title = stringResource(R.string.source_mine), checked = src.mine, onChange = { onChange(src.copy(mine = it)) })
            if (src.mine && people.size > 1) Nested {
                ChoiceField(
                    label = stringResource(R.string.source_assignee_prop),
                    value = src.assignee?.takeIf { it in people } ?: people.first(),
                    options = people,
                    optionLabel = { it },
                    onChoose = { onChange(src.copy(assignee = it)) },
                    contentPadding = CardField,
                )
            }
            OpenOnlyRow(src.openOnly) { onChange(src.copy(openOnly = it)) }
            // Which Complete status a ticked-off task gets; with one there is nothing to choose (Wim, 2026-12-11).
            val doneChoices = TaskCompletion.notionChoices(sc)
            if (doneChoices.size > 1) {
                val chosen = src.doneStatus?.takeIf { it in doneChoices }
                ChoiceField(
                    label = stringResource(R.string.source_done_status),
                    value = chosen ?: stringResource(R.string.source_done_status_pick),
                    options = doneChoices,
                    optionLabel = { it },
                    onChoose = { onChange(src.copy(doneStatus = it)) },
                    contentPadding = CardField,
                    isError = chosen == null,
                )
            }
        } else if (failed) {
            LoadFailed(stringResource(R.string.schema_failed), onRetry = { attempt++ }, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
        } else {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

/** "Alleen onvoltooide taken": off, complete tasks load too; Taken shows them only when its filter asks. */
@Composable
private fun OpenOnlyRow(openOnly: Boolean, onChange: (Boolean) -> Unit) {
    SwitchRow(title = stringResource(R.string.source_open_only), checked = openOnly, onChange = onChange)
}

@Composable
private fun SourceHint(text: Int) {
    Text(stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** ClickUp and Google Tasks have one date: the user says whether it is the deadline or the planning. */
@Composable
private fun DateIsField(dateIs: String, onChange: (String) -> Unit) {
    // Two options: the connected buttons, never a drop-down (docs/ui-rules.md).
    Column(Modifier.padding(CardField)) {
        Text(stringResource(R.string.source_date_is), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ConnectedChoice(
            options = listOf(TaskSource.DEADLINE, TaskSource.PLANNING),
            selected = dateIs,
            optionLabel = { stringResource(if (it == TaskSource.PLANNING) R.string.source_date_is_planning else R.string.source_date_is_deadline) },
            onChoose = onChange,
        )
    }
    SourceHint(if (dateIs == TaskSource.PLANNING) R.string.source_dates_planning_only else R.string.source_dates_deadline_only)
}

@Composable
private fun ClickUpSourceRow(src: ClickUpSource, account: String?, projectColor: String?, onChange: (ClickUpSource) -> Unit, onRemove: () -> Unit) {
    SourceCard(
        Place.CLICKUP,
        src.title,
        listOfNotNull(stringResource(levelLabel(src.level)), account).joinToString(" · "),
        actions = { IconTooltip(stringResource(R.string.source_remove)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.source_remove)) } } },
    ) {
        SourceColorRow(src, projectColor) { onChange(it as ClickUpSource) }
        DateIsField(src.dateIs) { onChange(src.copy(dateIs = it)) }
        SwitchRow(title = stringResource(R.string.source_mine), checked = src.mine, onChange = { onChange(src.copy(mine = it)) })
        OpenOnlyRow(src.openOnly) { onChange(src.copy(openOnly = it)) }
    }
}

@Composable
private fun GoogleTasksSourceRow(src: GoogleTasksSource, account: String?, projectColor: String?, onChange: (GoogleTasksSource) -> Unit, onRemove: () -> Unit) {
    SourceCard(
        Place.GTASKS,
        src.title,
        account,
        actions = { IconTooltip(stringResource(R.string.source_remove)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.source_remove)) } } },
    ) {
        SourceColorRow(src, projectColor) { onChange(it as GoogleTasksSource) }
        // Google's date is always the planning (Wim, 2026-12-05): nothing to choose.
        OpenOnlyRow(src.openOnly) { onChange(src.copy(openOnly = it)) }
    }
}

/**
 * A task source's Kleur, first on its card (Wim, 2026-12-16): its own colour over the project's, as a
 * routine category's on Project › Routines; "Project color" until one is picked ([SourceColors]).
 */
@Composable
private fun SourceColorRow(src: TaskSource, projectColor: String?, onChange: (TaskSource) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val own = SourceColors.color(src)
    val shown = own ?: projectColor
    val sameAsProject = stringResource(R.string.routine_cat_color_project)
    SettingRow(
        title = stringResource(R.string.color),
        subtitle = if (own == null) sameAsProject else null,
        onClick = { picking = true },
    ) { ColorDot(hexColor(shown), size = 24) }
    if (picking) {
        ColorPicker(
            own,
            onPick = { picked -> onChange(SourceColors.withColor(src, picked)); picking = false },
            onDismiss = { picking = false },
            defaultLabel = sameAsProject,
        )
    }
}

private fun levelLabel(level: String) = when (level) {
    "workspace" -> R.string.level_workspace
    "space" -> R.string.level_space
    "folder" -> R.string.level_folder
    else -> R.string.level_list
}

private fun NotionSchema.timeProps() = props.map { TimeFields.Prop(it.name, it.type, it.options.map { o -> o.name }, it.relationDb) }

/**
 * The time database in a card (change it, or turn time tracking off) with every field as a
 * drop-down, pre-filled from what was guessed and changeable at any time; then rounding and
 * "description required".
 */
@Composable
private fun TimeConfigEditor(t: TimeConfig, vm: PlannerViewModel, notionConnected: Boolean, onChange: (TimeConfig) -> Unit, onPickDb: () -> Unit, onRemove: () -> Unit) {
    var schema by remember(t.db) { mutableStateOf<NotionSchema?>(null) }
    var failed by remember(t.db) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val current by rememberUpdatedState(t)
    val change by rememberUpdatedState(onChange)
    LaunchedEffect(t.db, attempt) {
        failed = false
        val sc = vm.repo.schemaOrLoaded(t.db, t.acct)
        failed = sc == null
        schema = sc
        if (sc != null) {
            // Fill what is still empty (an older or unfinished setup) with the guess, once.
            val c = current
            val guess = TimeFields.detect(c.db, sc.name, sc.titleProp, sc.timeProps())
            val status = c.status.ifBlank { guess?.status.orEmpty() }
            val values = sc.timeProps().firstOrNull { it.name == status }?.let { TimeFields.guessValues(it.options) } ?: TimeFields.Values("", "")
            val filled = c.copy(
                // The description is always the database's title property.
                title = sc.titleProp,
                date = c.date.ifBlank { guess?.date.orEmpty() },
                status = status,
                running = c.running.ifBlank { values.running },
                done = c.done.ifBlank { values.done },
                dbTitle = sc.name,
            )
            if (filled != c) change(filled)
        }
    }
    SourceCard(
        Place.NOTION,
        t.dbTitle ?: t.db,
        stringResource(R.string.time_database),
        actions = {
            IconButton(onClick = onPickDb, enabled = notionConnected) { Icon(Icons.Outlined.SwapHoriz, stringResource(R.string.time_db_change)) }
            IconTooltip(stringResource(R.string.time_tracking_remove)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.time_tracking_remove)) } }
        },
    ) {
        // "Titel verplicht" first (Wim, 2026-12-06).
        SwitchRow(title = stringResource(R.string.time_description_required), checked = t.descriptionRequired, onChange = { onChange(t.copy(descriptionRequired = it)) })
        val sc = schema
        when {
            failed -> LoadFailed(stringResource(R.string.schema_failed), onRetry = { attempt++ }, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
            sc == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                val props = sc.timeProps()
                val o = TimeFields.options(props)
                val none = stringResource(R.string.none)
                @Composable
                fun field(label: Int, value: String?, list: List<String>, optional: Boolean = false, modifier: Modifier = Modifier, set: (String) -> Unit) = ChoiceField(
                    label = stringResource(label),
                    value = value?.ifEmpty { null } ?: none,
                    options = TimeFields.choices(list, value, optional),
                    optionLabel = { it.ifEmpty { none } },
                    onChoose = set,
                    modifier = modifier,
                    contentPadding = CardField,
                )
                field(R.string.time_date_prop, t.date, o.date) { onChange(t.copy(date = it)) }
                field(R.string.time_status_prop, t.status, o.status) { onChange(TimeFields.withStatus(t, props, it)) }
                val values = o.statusOptions[t.status].orEmpty()
                Nested {
                    field(R.string.time_running_option, t.running, values) { onChange(t.copy(running = it)) }
                    field(R.string.time_done_option, t.done, values) { onChange(t.copy(done = it)) }
                }
                // "Gefactureerd" (Wim, 2026-12-08): Tijd's filter can leave these out. Behind its own switch (Wim, 2026-12-18).
                if (TimeFields.invoicingChoices(t, values).isNotEmpty() || t.invoiced.isNotEmpty()) {
                    SwitchRow(title = stringResource(R.string.time_invoicing), checked = t.invoiced.isNotEmpty(), onChange = { onChange(TimeFields.withInvoicing(t, values, it)) })
                }
                if (t.invoiced.isNotEmpty()) {
                    Nested {
                        field(R.string.time_invoiced_option, t.invoiced, values) { onChange(t.copy(invoiced = it)) }
                        SwitchRow(title = stringResource(R.string.time_invoice_on_stop), checked = t.invoiceOnStop, onChange = { onChange(t.copy(invoiceOnStop = it)) })
                    }
                }
                // "Verplicht" as on an extra field: a timer only starts with a linked task. Behind its own switch (Wim, 2026-12-18).
                if (o.relation.isNotEmpty() || t.taskRelation != null) {
                    SwitchRow(title = stringResource(R.string.time_task_link), checked = t.taskRelation != null, onChange = { onChange(TimeFields.withTaskLink(t, o.relation, it)) })
                }
                t.taskRelation?.let { relation ->
                    Nested {
                        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            field(R.string.time_task_relation, relation, o.relation, modifier = Modifier.weight(1f)) { onChange(t.copy(taskRelation = it)) }
                            RequiredSwitch(t.taskRequired) { onChange(t.copy(taskRequired = it)) }
                        }
                    }
                }
                ExtraPropsEditor(t, props, vm, onChange)
            }
        }
        ChoiceField(
            stringResource(R.string.time_rounding),
            if (t.roundingMinutes == 0) stringResource(R.string.off) else stringResource(R.string.lead_minutes, t.roundingMinutes),
            SettingsCodec.ROUNDING,
            { if (it == 0) stringResource(R.string.off) else stringResource(R.string.lead_minutes, it) },
            { onChange(t.copy(roundingMinutes = it)) },
            contentPadding = CardField,
        )
        if (!t.ready && sc != null) Text(stringResource(R.string.time_incomplete), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * "Extra velden": up to five more properties of the time database, shown on the timer forms; a
 * required one blocks Stop while it is empty, and each can have a value a new timer starts with.
 * Other keys of a field are kept.
 */
@Composable
private fun ExtraPropsEditor(t: TimeConfig, props: List<TimeFields.Prop>, vm: PlannerViewModel, onChange: (TimeConfig) -> Unit) {
    val choices = ExtraFields.choices(props, t)
    val list = t.extraProps
    // The fields with their options (people, related pages), for the default values. Only a change
    // of database or fields reloads them.
    var defs by remember { mutableStateOf<List<ExtraDef>>(emptyList()) }
    val current by rememberUpdatedState(t)
    LaunchedEffect(t.db, list.map { it.propName }) {
        defs = runCatching { vm.repo.extraInfo(current).defs }.getOrDefault(emptyList())
    }
    fun update(next: List<ExtraProp>) = onChange(t.copy(extraProps = next))
    Text(stringResource(R.string.extra_title), Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp), style = MaterialTheme.typography.titleSmall)
    list.forEachIndexed { i, ep ->
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val names = (listOf(ep.propName) + choices.map { it.name }.filter { n -> list.none { it.propName == n } }).distinct()
            ChoiceField(
                label = stringResource(R.string.extra_property),
                value = ep.propName,
                options = names,
                optionLabel = { it },
                onChoose = { n -> update(list.mapIndexed { j, x -> if (j == i && n != x.propName) x.copy(propName = n, type = choices.firstOrNull { it.name == n }?.type, defaultValue = null) else x }) },
                modifier = Modifier.weight(1f),
                contentPadding = CardField,
            )
            RequiredSwitch(ep.required) { v -> update(list.mapIndexed { j, x -> if (j == i) x.copy(required = v) else x }) }
            MoveArrows(i, list.size) { from, to -> update(ListReorder.move(list, from, to)) }
            IconButton(onClick = { update(list.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.extra_remove, ep.propName)) }
        }
        defs.firstOrNull { it.name == ep.propName }?.let { d ->
            Nested { ExtraDefault(d, ep.defaultValue) { v -> update(list.mapIndexed { j, x -> if (j == i) x.copy(defaultValue = v) else x }) } }
        }
    }
    val free = choices.filter { c -> list.none { it.propName == c.name } }
    if (list.size < ExtraFields.MAX && free.isNotEmpty()) {
        Row(Modifier.padding(horizontal = 4.dp)) {
            AddButton(stringResource(R.string.extra_add), true) { update(list + ExtraProp(free.first().name, free.first().type)) }
        }
    }
    if (list.isEmpty() && free.isEmpty()) Text(stringResource(R.string.extra_none_available), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** "Verplicht" beside a field of the time database: the linked task or an extra field. */
@Composable
private fun RequiredSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.extra_required), style = MaterialTheme.typography.labelSmall)
        Switch(checked, onCheckedChange = onChange)
    }
}

/** The value a new time entry gets for an extra field (stored as text, as on Windows). */
@Composable
private fun ExtraDefault(def: ExtraDef, value: String?, onChange: (String?) -> Unit) {
    if (!ExtraFields.hasDefault(def.type)) return
    if (def.type == "checkbox") {
        SwitchRow(title = stringResource(R.string.extra_default_on), checked = value == "true", onChange = { onChange(ExtraFields.defaultString(def.type, it.toString())) })
        return
    }
    val label = stringResource(R.string.extra_default)
    ExtraFieldInputs(
        defs = listOf(def.copy(name = label, required = false)),
        values = mapOf(label to value.orEmpty()),
        // Text is kept as typed (a trailing space while typing); a choice is stored as defaultString makes it.
        onChange = { _, v -> onChange(if (def.type in ExtraFields.TEXT_DEFAULT) v.ifBlank { null } else ExtraFields.defaultString(def.type, v)) },
        contentPadding = CardField,
    )
}

/** How a picked item stores its account: account "0" needs no `acct` (spec section 3). */
private fun stored(acct: String?): String? = acct?.takeIf { it != Accounts.FIRST }

/** The connected accounts of [service], for a picker. */
@Composable
private fun pickerAccounts(vm: PlannerViewModel, service: Service): List<AccountInfo> {
    val lists by vm.accountLists.collectAsState()
    return lists[service].orEmpty().filter { it.status == AccountStatus.CONNECTED }
}

/** A heading above one account's items in a picker list, when there are several accounts. */
@Composable
private fun AccountHeading(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

/**
 * Search the Notion databases Planner was given access to, in every connected Notion account
 * (grouped per account when there are several). [onPick] gets the database and its account.
 */
@Composable
fun DatabasePicker(
    vm: PlannerViewModel,
    onPick: (DatabaseHit, String) -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.pick_database),
    empty: String = stringResource(R.string.databases_none),
    /** What is searched: the account's databases, or (Routines) the pages that can hold new ones. */
    search: suspend (String, String) -> List<DatabaseHit> = { q, acct -> vm.repo.searchDatabases(q, acct) },
) {
    val accounts = pickerAccounts(vm, Service.NOTION)
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Pair<AccountInfo, List<DatabaseHit>>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, accounts, attempt) {
        kotlinx.coroutines.delay(300)
        runSuspendCatching { accounts.map { a -> a to search(query, a.acct) } }
            .onSuccess { hits = it; failed = false }.onFailure { failed = true }
    }
    InputSheet(
        title = title,
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val groups = hits
        when {
            failed -> LoadFailed(stringResource(R.string.load_failed), onRetry = { failed = false; attempt++ })
            groups == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            groups.all { it.second.isEmpty() } -> Text(empty, Modifier.padding(top = 12.dp))
            else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                groups.filter { it.second.isNotEmpty() }.forEach { (a, list) ->
                    if (groups.size > 1) item { AccountHeading(a.label ?: a.acct) }
                    items(list.size) { i ->
                        ListItem(
                            headlineContent = { Text(list[i].title.ifBlank { list[i].id }) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.selectable(false, onClick = { onPick(list[i], a.acct) }, role = Role.Button),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Walk the ClickUp hierarchy and choose a workspace, space, folder or list. The workspaces of every
 * connected ClickUp account come first (grouped per account when there are several); below a
 * workspace everything is read with its account. [onPick] gets the node and its account.
 */
@Composable
private fun ClickUpPicker(vm: PlannerViewModel, onPick: (CuNode, String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val accounts = pickerAccounts(vm, Service.CLICKUP)
    val path = remember { mutableStateListOf<CuNode>() }
    // The account of the workspace being walked.
    var acct by remember { mutableStateOf(Accounts.FIRST) }
    var nodes by remember { mutableStateOf<List<Pair<String, CuNode>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun load() {
        nodes = null
        failed = false
        scope.launch {
            val here = path.lastOrNull()
            val a = acct
            runSuspendCatching {
                when (here?.level) {
                    null -> accounts.flatMap { x -> vm.repo.clickUpTeams(x.acct).map { x.acct to it } }
                    "workspace" -> vm.repo.clickUpSpaces(here.id, a).map { a to it }
                    "space" -> (vm.repo.clickUpFolders(here.team, here.id, a) + vm.repo.clickUpSpaceLists(here.team, here.id, a)).map { a to it }
                    "folder" -> vm.repo.clickUpFolderLists(here.team, here.id, a).map { a to it }
                    else -> emptyList()
                }
            }.onSuccess { nodes = it }.onFailure { failed = true }
        }
    }
    LaunchedEffect(Unit) { load() }
    InputSheet(
        title = path.lastOrNull()?.name ?: stringResource(R.string.source_add_clickup),
        onDismiss = onDismiss,
        primary = path.lastOrNull()?.let { here -> PanelAction(stringResource(R.string.pick_this, here.name)) { onPick(here, acct) } },
        secondary = PanelAction(stringResource(if (path.isEmpty()) R.string.action_cancel else R.string.action_back)) { if (path.isEmpty()) onDismiss() else { path.removeAt(path.size - 1); load() } },
    ) {
        val list = nodes
        when {
            failed -> LoadFailed(stringResource(R.string.load_failed), onRetry = { load() })
            list == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Text(stringResource(R.string.clickup_empty))
            else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                val grouped = AccountGroups.group(list, accounts.map { it.acct }) { it.first }
                grouped.forEach { (a, group) ->
                    if (path.isEmpty() && accounts.size > 1) item { AccountHeading(accounts.firstOrNull { it.acct == a }?.label ?: a) }
                    items(group.size) { i ->
                        val (nodeAcct, n) = group[i]
                        ListItem(
                            headlineContent = { Text(n.name) },
                            supportingContent = { Text(stringResource(levelLabel(n.level))) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.selectable(false, onClick = {
                                acct = nodeAcct
                                if (n.level == "list") onPick(n, nodeAcct) else { path.add(n); load() }
                            }, role = Role.Button),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Choose a task list (`users/@me/lists`) of the main Google account or an extra one (grouped per
 * account when there are several). [onPick] gets the list and its account.
 */
@Composable
private fun GoogleTasksPicker(vm: PlannerViewModel, onPick: (GTaskList, String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val accounts = pickerAccounts(vm, Service.GOOGLE)
    var lists by remember { mutableStateOf<List<Pair<AccountInfo, List<GTaskList>>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var scopeMissing by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(accounts, attempt) {
        failed = false
        runSuspendCatching { accounts.map { a -> a to vm.repo.googleTaskLists(a.acct) } }
            .onSuccess { lists = it; failed = false }
            .onFailure { scopeMissing = GoogleScope.isScopeError(it); failed = true }
    }
    InputSheet(
        title = stringResource(R.string.gtasks_pick_list),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_sign_in_again)) { context.openWeb(vm.signInUrl(Service.GOOGLE)) }.takeIf { scopeMissing },
    ) {
        val groups = lists
        when {
            scopeMissing -> ErrorText(stringResource(R.string.error_google_scope))
            failed -> LoadFailed(stringResource(R.string.load_failed), onRetry = { attempt++ })
            groups == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            groups.all { it.second.isEmpty() } -> Text(stringResource(R.string.gtasks_no_lists))
            else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                groups.filter { it.second.isNotEmpty() }.forEach { (a, list) ->
                    if (groups.size > 1) item { AccountHeading(a.label ?: a.acct) }
                    items(list.size) { i ->
                        val l = list[i]
                        ListItem(
                            headlineContent = { Text(l.title) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.selectable(false, onClick = { onPick(l, a.acct) }, role = Role.Button),
                        )
                    }
                }
            }
        }
    }
}

/** The project's meeting notes database: its date and attendees fields, guessed and changeable (the PC's MeetingNotes card). */
@Composable
private fun NotesConfigEditor(n: NotesConfig, vm: PlannerViewModel, notionConnected: Boolean, onChange: (NotesConfig) -> Unit, onPickDb: () -> Unit, onRemove: () -> Unit) {
    var schema by remember(n.db) { mutableStateOf<NotionSchema?>(null) }
    var failed by remember(n.db) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(n.db, attempt) {
        failed = false
        schema = runCatching { vm.repo.schema(n.db, n.acct) }.getOrNull()
        failed = schema == null
    }
    SourceCard(
        Place.NOTION,
        n.dbTitle.ifEmpty { n.db },
        null,
        actions = {
            IconButton(onClick = onPickDb, enabled = notionConnected) { Icon(Icons.Outlined.SwapHoriz, stringResource(R.string.notes_other)) }
            IconTooltip(stringResource(R.string.notes_off)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.notes_off)) } }
        },
    ) {
        val sc = schema
        when {
            failed -> LoadFailed(stringResource(R.string.schema_failed), onRetry = { attempt++ }, modifier = Modifier.padding(start = 12.dp, end = 4.dp))
            sc == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                val none = stringResource(R.string.none)
                @Composable
                fun field(label: Int, value: String?, type: String, set: (String?) -> Unit) = ChoiceField(
                    label = stringResource(label),
                    value = value ?: none,
                    options = listOf("") + (listOfNotNull(value) + sc.props.filter { it.type == type }.map { it.name }).distinct(),
                    optionLabel = { it.ifEmpty { none } },
                    onChoose = { set(it.ifEmpty { null }) },
                    contentPadding = CardField,
                )
                field(R.string.time_date_prop, n.date, "date") { onChange(n.copy(date = it, title = sc.titleProp)) }
                field(R.string.notes_people, n.people, "people") { onChange(n.copy(people = it, title = sc.titleProp)) }
            }
        }
    }
}
