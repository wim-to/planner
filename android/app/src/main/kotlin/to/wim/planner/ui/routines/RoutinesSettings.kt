package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.components.ChoiceRow
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedRow
import to.wim.planner.ui.components.MultiChoiceField
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.settings.DatabasePicker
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
 * databases (opens the project's Routines page), then the categories' settings. Without Notion it
 * asks to connect Notion first.
 */
@Composable
fun RoutinesSettingsPage(vm: PlannerViewModel, settings: PlannerSettings, onSignIn: (Service) -> Unit, onOpenProject: (Project) -> Unit) {
    if (!vm.routinesNotionConnected()) {
        NeedNotion(onSignIn)
        return
    }
    val all = RoutineSources.of(settings)
    val off = stringResource(R.string.off)
    TileGroup(Modifier.padding(top = 8.dp)) {
        settings.projects.forEach { p ->
            SettingRow(
                title = p.name,
                subtitle = all.filter { it.project.id == p.id && it.source.ready }.joinToString(", ") { it.source.dbTitle.ifBlank { "Notion" } }.ifEmpty { off },
                leading = { ColorDot(hexColor(p.color), size = 24) },
                onClick = { onOpenProject(p) },
            )
        }
    }
    if (RoutineSources.any(settings)) {
        Spacer(Modifier.padding(top = 16.dp))
        RoutineCategories(vm, settings)
    }
}

/**
 * Project › Routines (Wim, 2026-12-16): the project's routine databases, as its task databases:
 * several, each with the categories it takes (all by default) and Disconnect. New ones are made in
 * Notion by Planner (the default); linking an existing pair comes second.
 */
@Composable
fun ProjectRoutinesPage(vm: PlannerViewModel, settings: PlannerSettings, project: Project, onSignIn: (Service) -> Unit) {
    if (!vm.routinesNotionConnected()) {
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
    own.forEachIndexed { i, src ->
        TileGroup(Modifier.padding(top = 8.dp)) {
            SettingRow(
                title = src.dbTitle.ifBlank { stringResource(R.string.routine_db_label) },
                subtitle = src.logTitle.ifBlank { null },
                leading = { PlaceIcon(Place.NOTION, glyph = 20.dp) },
                trailing = { to.wim.planner.ui.components.MoveArrows(i, own.size) { from, to -> vm.moveRoutineSource(project.id, from, to) } },
            )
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
                    )
                }
            }
            SettingRow(title = stringResource(R.string.action_disconnect), icon = Icons.Outlined.LinkOff, onClick = { vm.removeRoutineSource(project.id, i) })
        }
    }
    Spacer(Modifier.padding(top = 16.dp))
    TileGroup {
        SettingRow(title = stringResource(R.string.routine_create), icon = Icons.Rounded.Add, enabled = !busy, onClick = { picker = "page" })
        SettingRow(title = stringResource(R.string.routine_link_existing), icon = Icons.Outlined.Link, onClick = { picker = "routines" })
    }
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
 * Instellingen › Routines › Categorieën (Wim, 2026-12-14): the calendar a category's planned
 * routines go in when their project has no Projecttijd calendar, busy or free, and how long a
 * moment lasts. "Geen categorie" holds the default. The colour is the project's (2026-12-16).
 */
@Composable
private fun RoutineCategories(vm: PlannerViewModel, settings: PlannerSettings) {
    val state by vm.routines.collectAsState()
    val cats = settings.routines?.cats.orEmpty()
    val calendars = to.wim.planner.data.model.CalendarOrder.sort(
        vm.state.collectAsState().value.data.calendars.filter { it.writable && !it.birthdays && !to.wim.planner.data.model.DeviceCalendars.isDevice(it.id) },
        settings,
    )
    val names = remember(state.list, settings.routineCatOrder) { to.wim.planner.data.model.Routines.categories(state.list, to.wim.planner.data.model.RoutineOrder.of(settings)).filter { it.isNotEmpty() } + "" }
    SectionTitle(stringResource(R.string.routine_categories))
    names.forEach { name ->
        val c = cats[name] ?: RoutineCat()
        val none = stringResource(if (name.isEmpty()) R.string.none else R.string.routine_cat_cal_default)
        TileGroup(Modifier.padding(bottom = 8.dp)) {
            SettingRow(title = name.ifEmpty { stringResource(R.string.routine_no_category) })
            run {
                val chosen = calendars.firstOrNull { it.id == c.cal }
                ChoiceRow(
                    title = stringResource(R.string.routine_cat_cal),
                    value = chosen?.name ?: c.cal ?: none,
                    options = listOf<to.wim.planner.data.model.CalendarInfo?>(null) + calendars,
                    optionLabel = { it?.name ?: none },
                    onChoose = { vm.setRoutineCat(name, c.copy(cal = it?.id)) },
                    selected = chosen,
                )
                ConnectedRow(
                    title = stringResource(R.string.slot_show_as),
                    options = listOf(false, true),
                    optionLabel = { stringResource(if (it) R.string.availability_free else R.string.availability_busy) },
                    onChoose = { vm.setRoutineCat(name, c.copy(free = it)) },
                    selected = c.free,
                )
            }
            Tile {
                var text by remember(name, c.minutes) { mutableStateOf(c.minutes?.toString().orEmpty()) }
                OutlinedTextField(
                    text,
                    { v ->
                        text = v.filter(Char::isDigit).take(4)
                        vm.setRoutineCat(name, c.copy(minutes = text.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(1440)))
                    },
                    label = { Text(stringResource(R.string.routine_duration)) },
                    placeholder = { Text(((if (name.isEmpty()) null else cats[""]?.minutes) ?: RoutineEvents.DEFAULT_MIN).toString()) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
