package to.wim.planner.ui.routines

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.launch
import to.wim.planner.R
import to.wim.planner.data.model.HealthLinks
import to.wim.planner.data.repo.Notice
import to.wim.planner.health.HealthConnect
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.viewmodel.PlannerViewModel

/** Instellingen › Routines' row to the Health Connect page, with its state. */
@Composable
internal fun HealthSettingsRow(onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val status = remember { HealthConnect.status(ctx) }
    val granted by produceState(emptySet<String>()) { value = runCatching { HealthConnect.granted(ctx) }.getOrDefault(emptySet()) }
    SettingRow(
        title = stringResource(R.string.hc_source),
        subtitle = when {
            status == HealthConnect.Status.UNAVAILABLE -> stringResource(R.string.hc_unavailable)
            status == HealthConnect.Status.UPDATE -> stringResource(R.string.hc_update_needed)
            granted.any { it != HealthConnect.BACKGROUND && it != HealthConnect.HISTORY } -> stringResource(R.string.hc_connected)
            else -> stringResource(R.string.hc_not_connected)
        },
        icon = Icons.Outlined.MonitorHeart,
        onClick = onOpen,
    )
}

/**
 * Instellingen › Routines › Health Connect (docs/planner-spec.md, "Routines"): whether Planner may
 * read it, per kind and in the background, a way to Health Connect's own permissions and to give
 * every permission back.
 */
@Composable
fun HealthSettingsPage(vm: PlannerViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var fetching by remember { mutableStateOf(false) }
    val status = remember(refresh) { HealthConnect.status(ctx) }
    val granted by produceState(emptySet<String>(), refresh) { value = runCatching { HealthConnect.granted(ctx) }.getOrDefault(emptySet()) }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        refresh++
        vm.syncHealth()
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    when (status) {
        HealthConnect.Status.UNAVAILABLE -> {
            EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hc_unavailable))
            return
        }
        HealthConnect.Status.UPDATE -> {
            EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hc_update_needed), actions = {
                Button(onClick = {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PLAY_URL))) }
                }) { Text(stringResource(R.string.hc_update)) }
            })
            return
        }
        HealthConnect.Status.AVAILABLE -> Unit
    }
    val kinds = HealthLinks.KINDS.filter { HealthConnect.supports(ctx, it) }
    val reads = kinds.filter { HealthConnect.permission(it) in granted }
    // Every kind Planner reads, in one request rather than one per kind (Wim, 2026-12-16).
    val missing = HealthLinks.toAsk(HealthConnect.allPermissions(ctx), granted)
    if (reads.isEmpty()) {
        EmptyState(Icons.Outlined.MonitorHeart, stringResource(R.string.hc_not_yet), body = stringResource(R.string.hc_connect_text), actions = {
            Button(onClick = { runCatching { ask.launch(missing) } }) { Text(stringResource(R.string.hc_connect)) }
        })
        return
    }
    TileGroup {
        SettingRow(title = stringResource(R.string.hc_source), subtitle = stringResource(R.string.hc_connected), icon = Icons.Outlined.MonitorHeart)
        if (missing.isNotEmpty()) {
            SettingRow(title = stringResource(R.string.hc_allow_all), icon = Icons.Outlined.DoneAll, onClick = { runCatching { ask.launch(missing) } })
        }
    }
    SectionTitle(stringResource(R.string.hc_what_read))
    TileGroup {
        kinds.forEach { k ->
            SettingRow(
                title = stringResource(HealthNames.kind(k)),
                subtitle = stringResource(if (k in reads) R.string.hc_allowed else R.string.hc_not_asked),
            )
        }
        if (HealthConnect.backgroundSupported(ctx)) {
            SettingRow(
                title = stringResource(R.string.hc_background),
                subtitle = stringResource(if (HealthConnect.BACKGROUND in granted) R.string.hc_allowed else R.string.hc_not_asked),
            )
        }
        if (HealthConnect.historySupported(ctx)) {
            SettingRow(
                title = stringResource(R.string.hc_history),
                subtitle = stringResource(if (HealthConnect.HISTORY in granted) R.string.hc_allowed else R.string.hc_not_asked),
            )
        }
    }
    Spacer(Modifier.padding(top = 16.dp))
    TileGroup {
        SettingRow(
            title = stringResource(R.string.hc_history_fetch),
            icon = Icons.Outlined.History,
            enabled = !fetching,
            onClick = {
                fetching = true
                vm.fetchHealthHistory { n ->
                    fetching = false
                    vm.emit(Notice.HealthHistory(n))
                }
            },
        )
        SettingRow(
            title = stringResource(R.string.hc_open),
            icon = Icons.Outlined.OpenInNew,
            onClick = { runCatching { open.launch(HealthConnect.settingsIntent()) } },
        )
        SettingRow(
            title = stringResource(R.string.hc_disconnect),
            icon = Icons.Outlined.LinkOff,
            onClick = {
                scope.launch {
                    runCatching { HealthConnect.revokeAll(ctx) }
                    refresh++
                    vm.emit(Notice.HealthDisconnected)
                }
            },
        )
    }
}

private const val PLAY_URL = "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"
