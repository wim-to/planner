package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.api.DatabaseHit
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.RoutineSources
import to.wim.planner.data.model.RoutineCat
import to.wim.planner.data.model.RoutineEvents
import to.wim.planner.data.model.ListReorder
import to.wim.planner.data.model.RoutineOrder
import to.wim.planner.data.model.Routines
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.MoveArrows
import to.wim.planner.ui.components.MultiChoiceField
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.settings.CardField
import to.wim.planner.ui.settings.ColorPicker
import to.wim.planner.ui.settings.DatabasePicker
import to.wim.planner.ui.settings.SourceCard
import to.wim.planner.ui.settings.SourcesAddMenu
import to.wim.planner.viewmodel.PlannerViewModel

/** Routines need Notion: a line and a button to connect it. */
@Composable
private fun NeedNotion(onSignIn: (Service) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp)) {
        Text(stringResource(R.string.routine_need_notion), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.padding(top = 16.dp))
        Button(onClick = { onSignIn(Service.NOTION) }, shapes = ButtonDefaults.shapes()) {
            PlaceIcon(Place.NOTION)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.routine_connect_notion))
        }
    }
}

/**
 * Instellingen › Routines (docs/planner-spec.md, "Routines"): every project with its routine
 * databases (opens the project's Routines page). Without Notion it asks to connect Notion first.
 * A category's colour and default length are on the Routines page of its project (2026-12-16).
 */
@Composable
fun RoutinesSettingsPage(vm: PlannerViewModel, settings: PlannerSettings, onSignIn: (Service) -> Unit, onOpenProject: (Project) -> Unit) {
    if (!vm.routinesNotionConnected()) {
        NeedNotion(onSignIn)
        return
    }
    val all = RoutineSources.of(settings)
    val off = stringResource(R.string.off)
    TileGroup {
        settings.projects.forEach { p ->
            SettingRow(
                title = p.name,
                subtitle = all.filter { it.project.id == p.id && it.source.ready }.joinToString(", ") { it.source.dbTitle.ifBlank { "Notion" } }.ifEmpty { off },
                leading = { ColorDot(hexColor(p.color), size = 24) },
                onClick = { onOpenProject(p) },
            )
        }
    }
}

/**
 * Project › Routines (Wim, 2026-12-16): the project's routine databases built like its task
 * databases on Takenbronnen: the heading with Toevoegen (make new databases in Notion, or link an
 * existing pair), then one card per database with its arrows, Bron verwijderen and the categories it
 * takes (all by default). Under them a card per category with its arrows, colour and default length.
 */
@Composable
fun ProjectRoutinesPage(vm: PlannerViewModel, settings: PlannerSettings, project: Project, onSignIn: (Service) -> Unit, heading: @Composable () -> Unit) {
    if (!vm.routinesNotionConnected()) {
        heading()
        NeedNotion(onSignIn)
        return
    }
    val state by vm.routines.collectAsState()
    val scope = rememberCoroutineScope()
    val own = RoutineSources.of(settings).filter { it.project.id == project.id }.map { it.source }
    // Which picker is open: "page" (where to make the databases), "routines" or "log" (to link).
    var picker by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The page picked to make the databases in, waiting for the confirmation.
    var target by remember { mutableStateOf<Pair<DatabaseHit, String>?>(null) }
    // The routines database picked to link, waiting for its log.
    var linking by remember { mutableStateOf<Pair<DatabaseHit, String>?>(null) }
    val noCategory = stringResource(R.string.routine_no_category)
    val allCats = stringResource(R.string.routine_source_all)
    Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { heading() }
        SourcesAddMenu(
            listOf(
                Triple(R.string.routine_create, !busy) { picker = "page" },
                Triple(R.string.routine_link_existing, true) { picker = "routines" },
            ),
        )
    }
    if (own.isEmpty()) Text(stringResource(R.string.routine_sources_none), Modifier.padding(horizontal = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    own.forEachIndexed { i, src ->
        val remove = stringResource(R.string.source_remove)
        SourceCard(
            Place.NOTION,
            src.dbTitle.ifBlank { stringResource(R.string.routine_db_label) },
            src.logTitle.ifBlank { null },
            actions = {
                MoveArrows(i, own.size) { from, to -> vm.moveRoutineSource(project.id, from, to) }
                IconTooltip(remove) { IconButton(onClick = { vm.removeRoutineSource(project.id, i) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = remove) } }
            },
        ) {
            if (src.ready) {
                val found = state.list.filter { it.source == src.key }.map { it.category }
                val options = (found + src.cats.orEmpty()).distinct().sortedWith(compareBy({ it.isEmpty() }, { it.lowercase() }))
                if (options.size > 1 || src.cats != null) {
                    val label = { c: String -> c.ifEmpty { noCategory } }
                    val chosen = src.cats.orEmpty()
                    MultiChoiceField(
                        label = stringResource(R.string.routine_categories),
                        value = if (chosen.isEmpty()) allCats else chosen.joinToString(", ") { label(it) },
                        options = options.map(label),
                        chosen = chosen.map(label),
                        onChange = { picked -> vm.setRoutineSourceCats(project.id, i, options.filter { label(it) in picked }) },
                        contentPadding = CardField,
                    )
                }
            }
        }
    }
    ProjectRoutineCategories(vm, settings, project)
    val title = stringResource(R.string.routine_created_title)
    val logTitle = stringResource(R.string.routine_created_log_title)
    target?.let { (hit, acct) ->
        ConfirmDialog(
            title = stringResource(R.string.routine_create_q, hit.title),
            text = null,
            confirm = stringResource(R.string.routine_create_ok),
            onConfirm = {
                target = null
                busy = true
                vm.createRoutineDbs(project.id, acct, hit.id, title, logTitle) { ok ->
                    busy = false
                    if (ok) vm.emit(Notice.RoutineDbsCreated)
                }
            },
            onDismiss = { target = null },
        )
    }
    when (val p = picker) {
        "routines", "log" -> DatabasePicker(
            vm,
            title = stringResource(if (p == "log") R.string.routine_choose_log else R.string.routine_choose_db),
            search = { q, acct -> vm.routineDatabases(acct, q) },
            onDismiss = { picker = null; linking = null },
            onPick = { hit, acct ->
                picker = null
                scope.launch {
                    val missing = vm.routineMissing(acct, hit.id, p == "log")
                    val first = linking
                    when {
                        missing == null -> vm.emit(Notice.WriteFailed(Service.NOTION, false, null))
                        missing.isNotEmpty() -> vm.emit(Notice.RoutinesMissing(hit.title, missing.joinToString(", ")))
                        p == "routines" -> { linking = hit to acct; picker = "log" }
                        first != null -> { linking = null; vm.linkRoutineDbs(project.id, first.second, first.first, hit) }
                    }
                }
            },
        )
        "page" -> DatabasePicker(
            vm,
            title = stringResource(R.string.routine_create_in),
            empty = stringResource(R.string.routine_pages_none),
            search = { q, acct -> vm.routinePages(acct, q) },
            onDismiss = { picker = null },
            onPick = { hit, acct ->
                picker = null
                target = hit to acct
            },
        )
    }
}

/**
 * The categories of a project's routines, one card each (Wim, 2026-12-16): the arrows set their
 * order (kept among every project's in the synced `routineCatOrder`), Kleur its own colour
 * (`routines.cats.<name>.color`, else the project's) and Standaardduur how long a planned moment lasts
 * when the routine has no length of its own.
 */
@Composable
private fun ProjectRoutineCategories(vm: PlannerViewModel, settings: PlannerSettings, project: Project) {
    val state by vm.routines.collectAsState()
    val order = RoutineOrder.of(settings)
    val own = state.list.filter { it.projectId == project.id }
    val names = Routines.categories(own, order)
    if (names.isEmpty()) return
    val allNames = Routines.categories(state.list, order)
    val cats = settings.routines?.cats.orEmpty()
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    SectionTitle(stringResource(R.string.routine_categories))
    names.forEachIndexed { i, name ->
        val c = cats[name] ?: RoutineCat()
        val color = c.color ?: project.color
        SourceCard(
            place = null,
            title = name,
            subtitle = null,
            leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(color), size = 20) } },
            actions = { MoveArrows(i, names.size) { from, to -> vm.updateSettings { s -> s.copy(routineCatOrder = ListReorder.within(allNames, ListReorder.move(names, from, to))) } } },
        ) {
            SettingRow(
                title = stringResource(R.string.color),
                subtitle = if (c.color == null) stringResource(R.string.routine_cat_color_project) else null,
                onClick = { picking = name },
            ) { ColorDot(hexColor(color), size = 24) }
            var text by remember(name, c.minutes) { mutableStateOf(c.minutes?.toString().orEmpty()) }
            OutlinedTextField(
                text,
                { v ->
                    text = v.filter(Char::isDigit).take(4)
                    vm.setRoutineCat(name, c.copy(minutes = text.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(1440)))
                },
                label = { Text(stringResource(R.string.routine_default_duration)) },
                placeholder = { Text((cats[""]?.minutes ?: RoutineEvents.DEFAULT_MIN).toString()) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().padding(CardField),
            )
            // This category's notifications (Wim, 2026-12-16): the synced `notify.routinesMuted`.
            SwitchRow(
                title = stringResource(R.string.settings_notifications),
                checked = name !in settings.notify.routinesMuted,
                onChange = { on -> vm.updateSettings { s -> s.copy(notify = s.notify.copy(routinesMuted = if (on) s.notify.routinesMuted - name else (s.notify.routinesMuted + name).distinct())) } },
            )
        }
    }
    picking?.let { name ->
        val c = cats[name] ?: RoutineCat()
        ColorPicker(
            c.color,
            onPick = { picked -> vm.setRoutineCat(name, c.copy(color = picked)); picking = null },
            onDismiss = { picking = null },
            defaultLabel = stringResource(R.string.routine_cat_color_project),
        )
    }
}
