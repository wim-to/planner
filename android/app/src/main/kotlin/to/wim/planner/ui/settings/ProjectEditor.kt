package to.wim.planner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.planner.R
import to.wim.planner.data.api.CuNode
import to.wim.planner.data.api.DatabaseHit
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.TaskSource
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.ui.components.SwitchRow

/** A project: name, colour, task sources and time tracking. */
@Composable
fun ProjectEditor(
    project: Project,
    isNew: Boolean,
    vm: PlannerViewModel,
    notionConnected: Boolean,
    clickUpConnected: Boolean,
    onSave: (Project) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(project.name) }
    var color by remember { mutableStateOf(project.color) }
    var hidden by remember { mutableStateOf(project.hidden) }
    val sources = remember { mutableStateListOf<TaskSource>().apply { addAll(project.sources) } }
    var time by remember { mutableStateOf(project.time) }
    var pickColor by remember { mutableStateOf(false) }
    var addNotion by remember { mutableStateOf(false) }
    var addClickUp by remember { mutableStateOf(false) }
    var pickTimeDb by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    FullScreenDialog(
        title = stringResource(if (isNew) R.string.project_new else R.string.project_edit),
        confirm = stringResource(R.string.action_save),
        confirmEnabled = name.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = { onSave(project.copy(name = name.trim(), color = color, hidden = hidden, sources = sources.toList(), time = time)) },
        actions = { if (!isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) } },
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        SettingRow(title = stringResource(R.string.color), onClick = { pickColor = true }) { ColorDot(hexColor(color), size = 24) }
        SwitchRow(title = stringResource(R.string.project_hidden), checked = hidden, onChange = { hidden = it }, subtitle = stringResource(R.string.project_hidden_help))

        SectionTitle(stringResource(R.string.sources))
        if (sources.isEmpty()) Text(stringResource(R.string.sources_none), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        sources.forEachIndexed { i, src ->
            when (src) {
                is NotionSource -> NotionSourceRow(src, vm, onChange = { sources[i] = it }, onRemove = { sources.removeAt(i) })
                is ClickUpSource -> ClickUpSourceRow(src, onChange = { sources[i] = it }, onRemove = { sources.removeAt(i) })
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { addNotion = true }, enabled = notionConnected, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.source_add_notion)) }
            OutlinedButton(onClick = { addClickUp = true }, enabled = clickUpConnected, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.source_add_clickup)) }
        }
        if (!notionConnected || !clickUpConnected) {
            Text(stringResource(R.string.sources_connect_first), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Time entries are pages in a Notion database.
        SectionTitle(stringResource(R.string.time_tracking), place = Place.NOTION)
        val t = time
        if (t == null) {
            TextButton(onClick = { pickTimeDb = true }, enabled = notionConnected, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.time_tracking_set_up)) }
        } else {
            TimeConfigEditor(t, vm, onChange = { time = it }, onPickDb = { pickTimeDb = true }, onRemove = { time = null })
        }
    }

    if (pickColor) ColorPicker(color, onPick = { c -> c?.let { color = it }; pickColor = false }, onDismiss = { pickColor = false }, allowDefault = false)
    if (addNotion) DatabasePicker(vm, onPick = { db -> sources.add(NotionSource(db.id, db.title)); addNotion = false }, onDismiss = { addNotion = false })
    if (pickTimeDb) {
        DatabasePicker(vm, onPick = { db ->
            time = (time ?: TimeConfig(db = db.id, title = "", date = "", status = "", running = "", done = "")).copy(db = db.id, dbTitle = db.title)
            pickTimeDb = false
        }, onDismiss = { pickTimeDb = false })
    }
    if (addClickUp) ClickUpPicker(vm, onPick = { node -> sources.add(ClickUpSource(node.level, node.id, node.name, mine = false, team = node.team)); addClickUp = false }, onDismiss = { addClickUp = false })
    if (confirmDelete) {
        ConfirmDialog(stringResource(R.string.project_delete_title), project.name, stringResource(R.string.action_delete), onConfirm = { confirmDelete = false; onDelete() }, onDismiss = { confirmDelete = false })
    }
}

@Composable
private fun NotionSourceRow(src: NotionSource, vm: PlannerViewModel, onChange: (NotionSource) -> Unit, onRemove: () -> Unit) {
    var schema by remember(src.db) { mutableStateOf<NotionSchema?>(null) }
    LaunchedEffect(src.db) { schema = runCatching { vm.repo.schema(src.db) }.getOrNull() }
    ListItem(
        headlineContent = { Text(src.title.ifBlank { src.db }) },
        supportingContent = { Text(stringResource(R.string.place_notion)) },
        trailingContent = { IconButton(onClick = onRemove) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.source_remove)) } },
    )
    val sc = schema
    if (sc != null) {
        val plan = sc.planning(src.planning)
        ChoiceField(
            label = stringResource(R.string.field_planning_property),
            value = plan ?: stringResource(R.string.none),
            options = sc.dates,
            optionLabel = { it },
            onChoose = { onChange(src.copy(planning = it)) },
            trailing = { PlaceIcon(Place.NOTION) },
            modifier = Modifier.padding(start = 16.dp),
        )
        ChoiceField(
            label = stringResource(R.string.field_deadline_property),
            value = sc.deadline(src.deadline, plan)?.ifEmpty { null } ?: stringResource(R.string.none),
            options = listOf("") + sc.dates.filter { it != plan },
            optionLabel = { it.ifEmpty { stringResource(R.string.none) } },
            onChoose = { onChange(src.copy(deadline = it)) },
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Composable
private fun ClickUpSourceRow(src: ClickUpSource, onChange: (ClickUpSource) -> Unit, onRemove: () -> Unit) {
    ListItem(
        headlineContent = { Text(src.title) },
        supportingContent = { Text(stringResource(R.string.place_clickup) + " · " + stringResource(levelLabel(src.level))) },
        trailingContent = { IconButton(onClick = onRemove) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.source_remove)) } },
    )
    SwitchRow(title = stringResource(R.string.source_mine), checked = src.mine, onChange = { onChange(src.copy(mine = it)) })
    // The planning of ClickUp tasks is kept by Planner; the deadline is ClickUp's due date.
    Row(Modifier.padding(horizontal = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.planning), style = MaterialTheme.typography.bodyMedium)
        PlaceIcon(Place.PLANNER)
        Text("   " + stringResource(R.string.field_deadline), style = MaterialTheme.typography.bodyMedium)
        PlaceIcon(Place.CLICKUP)
    }
}

private fun levelLabel(level: String) = when (level) {
    "workspace" -> R.string.level_workspace
    "space" -> R.string.level_space
    "folder" -> R.string.level_folder
    else -> R.string.level_list
}

@Composable
private fun TimeConfigEditor(t: TimeConfig, vm: PlannerViewModel, onChange: (TimeConfig) -> Unit, onPickDb: () -> Unit, onRemove: () -> Unit) {
    var schema by remember(t.db) { mutableStateOf<NotionSchema?>(null) }
    var failed by remember(t.db) { mutableStateOf(false) }
    LaunchedEffect(t.db) {
        val sc = runCatching { vm.repo.schema(t.db) }.getOrNull()
        failed = sc == null
        schema = sc
        if (sc != null) {
            // Fill the obvious choices once, the user can change them.
            val status = sc.prop(t.status) ?: sc.props.firstOrNull { it.type == "status" } ?: sc.props.firstOrNull { it.type == "select" }
            onChange(
                t.copy(
                    title = t.title.ifBlank { sc.titleProp },
                    date = t.date.ifBlank { sc.dates.firstOrNull().orEmpty() },
                    status = t.status.ifBlank { status?.name.orEmpty() },
                    dbTitle = sc.name,
                ),
            )
        }
    }
    SettingRow(title = t.dbTitle ?: t.db, subtitle = stringResource(R.string.time_database), onClick = onPickDb) {
        IconButton(onClick = onRemove) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.time_tracking_remove)) }
    }
    val sc = schema
    when {
        failed -> Text(stringResource(R.string.schema_failed), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        sc == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else -> {
            val statusOpts = sc.prop(t.status)?.options.orEmpty().map { it.name }
            val relations = sc.props.filter { it.type == "relation" }.map { it.name }
            ChoiceField(stringResource(R.string.time_date_prop), t.date.ifEmpty { stringResource(R.string.none) }, sc.dates, { it }, { onChange(t.copy(date = it)) })
            ChoiceField(stringResource(R.string.time_status_prop), t.status.ifEmpty { stringResource(R.string.none) }, sc.props.filter { it.type == "status" || it.type == "select" }.map { it.name }, { it }, { onChange(t.copy(status = it, running = "", done = "")) })
            ChoiceField(stringResource(R.string.time_running_option), t.running.ifEmpty { stringResource(R.string.none) }, statusOpts, { it }, { onChange(t.copy(running = it)) })
            ChoiceField(stringResource(R.string.time_done_option), t.done.ifEmpty { stringResource(R.string.none) }, statusOpts, { it }, { onChange(t.copy(done = it)) })
            ChoiceField(stringResource(R.string.time_task_relation), t.taskRelation ?: stringResource(R.string.none), listOf<String?>(null) + relations, { it ?: stringResource(R.string.none) }, { onChange(t.copy(taskRelation = it)) })
            ChoiceField(stringResource(R.string.time_opdracht_relation), t.opdracht ?: stringResource(R.string.none), listOf<String?>(null) + relations, { it ?: stringResource(R.string.none) }, { onChange(t.copy(opdracht = it)) })
            ChoiceField(
                stringResource(R.string.time_rounding),
                if (t.roundingMinutes == 0) stringResource(R.string.off) else stringResource(R.string.lead_minutes, t.roundingMinutes),
                SettingsCodec.ROUNDING,
                { if (it == 0) stringResource(R.string.off) else stringResource(R.string.lead_minutes, it) },
                { onChange(t.copy(roundingMinutes = it)) },
            )
            SwitchRow(title = stringResource(R.string.time_description_required), checked = t.descriptionRequired, onChange = { onChange(t.copy(descriptionRequired = it)) })
            if (!t.ready) Text(stringResource(R.string.time_incomplete), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Search the Notion databases Planner was given access to. */
@Composable
fun DatabasePicker(vm: PlannerViewModel, onPick: (DatabaseHit) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<DatabaseHit>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        kotlinx.coroutines.delay(300)
        runCatching { vm.repo.searchDatabases(query) }.onSuccess { hits = it; failed = false }.onFailure { failed = true }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pick_database)) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val list = hits
                when {
                    failed -> Text(stringResource(R.string.load_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
                    list == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    list.isEmpty() -> Text(stringResource(R.string.databases_none), Modifier.padding(top = 12.dp))
                    else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(list.size) { i ->
                            ListItem(headlineContent = { Text(list[i].title.ifBlank { list[i].id }) }, modifier = Modifier.selectable(false, onClick = { onPick(list[i]) }, role = Role.Button))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Walk the ClickUp hierarchy and choose a workspace, space, folder or list. */
@Composable
private fun ClickUpPicker(vm: PlannerViewModel, onPick: (CuNode) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val path = remember { mutableStateListOf<CuNode>() }
    var nodes by remember { mutableStateOf<List<CuNode>?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun load() {
        nodes = null
        failed = false
        scope.launch {
            val here = path.lastOrNull()
            runCatching {
                when (here?.level) {
                    null -> vm.repo.clickUpTeams()
                    "workspace" -> vm.repo.clickUpSpaces(here.id)
                    "space" -> vm.repo.clickUpFolders(here.team, here.id) + vm.repo.clickUpSpaceLists(here.team, here.id)
                    "folder" -> vm.repo.clickUpFolderLists(here.team, here.id)
                    else -> emptyList()
                }
            }.onSuccess { nodes = it }.onFailure { failed = true }
        }
    }
    LaunchedEffect(Unit) { load() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(path.lastOrNull()?.name ?: stringResource(R.string.source_add_clickup)) },
        text = {
            Column {
                val list = nodes
                when {
                    failed -> Text(stringResource(R.string.load_failed), color = MaterialTheme.colorScheme.error)
                    list == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    list.isEmpty() -> Text(stringResource(R.string.clickup_empty))
                    else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(list.size) { i ->
                            val n = list[i]
                            ListItem(
                                headlineContent = { Text(n.name) },
                                supportingContent = { Text(stringResource(levelLabel(n.level))) },
                                modifier = Modifier.selectable(false, onClick = { if (n.level == "list") onPick(n) else { path.add(n); load() } }, role = Role.Button),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { path.lastOrNull()?.let { here -> TextButton(onClick = { onPick(here) }) { Text(stringResource(R.string.pick_this, here.name)) } } },
        dismissButton = {
            TextButton(onClick = { if (path.isEmpty()) onDismiss() else { path.removeAt(path.size - 1); load() } }) {
                Text(stringResource(if (path.isEmpty()) R.string.action_cancel else R.string.action_back))
            }
        },
    )
}
