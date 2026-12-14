package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.settings.DatabasePicker
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * Instellingen › Routines (docs/planner-spec.md, "Routines"), as the PC's RoutinesSettings: the two
 * Notion databases, chosen or made here. Without Notion it asks to connect Notion first.
 */
@Composable
fun RoutinesSettingsPage(vm: PlannerViewModel, settings: PlannerSettings, onSignIn: (Service) -> Unit) {
    if (!vm.routinesNotionConnected()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp)) {
            Text(stringResource(R.string.routine_need_notion), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.padding(top = 16.dp))
            Button(onClick = { onSignIn(Service.NOTION) }) {
                PlaceIcon(Place.NOTION)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.routine_connect_notion))
            }
        }
        return
    }
    val conf = settings.routines
    val scope = rememberCoroutineScope()
    // Which picker is open: "routines", "log" or "page" (where to make the databases).
    var picker by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val notChosen = stringResource(R.string.routine_not_chosen)
    TileGroup(Modifier.padding(top = 8.dp)) {
        SettingRow(
            title = stringResource(R.string.routine_db_label),
            subtitle = conf?.takeIf { it.db != null }?.dbTitle?.ifBlank { null } ?: notChosen,
            leading = { PlaceIcon(Place.NOTION, glyph = 20.dp) },
            onClick = { picker = "routines" },
        )
        SettingRow(
            title = stringResource(R.string.routine_log_label),
            subtitle = conf?.takeIf { it.log != null }?.logTitle?.ifBlank { null } ?: notChosen,
            leading = { PlaceIcon(Place.NOTION, glyph = 20.dp) },
            onClick = { picker = "log" },
        )
    }
    Spacer(Modifier.padding(top = 16.dp))
    TileGroup {
        SettingRow(title = stringResource(R.string.routine_create), icon = Icons.Rounded.Add, enabled = !busy, onClick = { picker = "page" })
        if (conf != null && (conf.db != null || conf.log != null)) {
            SettingRow(title = stringResource(R.string.action_disconnect), icon = Icons.Outlined.LinkOff, onClick = vm::disconnectRoutines)
        }
    }
    Text(
        stringResource(R.string.routine_storage_hint),
        Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val title = stringResource(R.string.routine_created_title)
    val logTitle = stringResource(R.string.routine_created_log_title)
    when (val p = picker) {
        "routines", "log" -> DatabasePicker(
            vm,
            title = stringResource(if (p == "log") R.string.routine_choose_log else R.string.routine_choose_db),
            search = { q, acct -> vm.routineDatabases(acct, q) },
            onDismiss = { picker = null },
            onPick = { hit, acct ->
                picker = null
                scope.launch {
                    val missing = vm.routineMissing(acct, hit.id, p == "log")
                    when {
                        missing == null -> vm.emit(Notice.WriteFailed(Service.NOTION, false, null))
                        missing.isNotEmpty() -> vm.emit(Notice.RoutinesMissing(hit.title, missing.joinToString(", ")))
                        else -> vm.chooseRoutineDb(p == "log", hit, acct)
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
                busy = true
                vm.createRoutineDbs(acct, hit.id, title, logTitle) { ok ->
                    busy = false
                    if (ok) vm.emit(Notice.RoutineDbsCreated)
                }
            },
        )
    }
}
