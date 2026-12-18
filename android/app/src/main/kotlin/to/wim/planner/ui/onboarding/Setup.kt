package to.wim.planner.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.delay
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.FirstRun
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * The first load on this phone (Wim, 2026-12-18, mockup 3 option A): what is being restored and
 * loaded, row by row. "Planner klaarzetten" for a new account, "Welkom terug" for one that used
 * Planner before. It makes way for the app once nothing is loading, unless a sign-in expired (that
 * row offers it); "Doorgaan" always opens the app, also offline.
 */
@Composable
fun SetupScreen(vm: PlannerViewModel, settings: PlannerSettings, returning: Boolean, onSignIn: (Service) -> Unit) {
    val state by vm.state.collectAsState()
    val lists by vm.accountLists.collectAsState()
    val routines by vm.routines.collectAsState()
    val avatar by vm.avatar.collectAsState()
    val rows = vm.setupRows(settings, lists, state, routines)
    // The routines load from the main screen, which isn't shown yet: start them here so their row ends.
    val routinesReady = vm.routinesReady()
    LaunchedEffect(routinesReady) { if (routinesReady && !routines.loaded && !routines.loading) vm.loadRoutines() }
    val finished = FirstRun.finished(rows)
    val expired = rows.any { it.state == FirstRun.State.EXPIRED }
    LaunchedEffect(finished, expired) {
        if (finished && !expired) {
            delay(600)
            vm.endSetup()
        }
    }
    val first = avatar.name?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }
    val title = when {
        !returning -> stringResource(R.string.setup_title)
        first != null -> stringResource(R.string.setup_welcome_back_name, first)
        else -> stringResource(R.string.setup_welcome_back)
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                LinearProgressIndicator(progress = { FirstRun.progress(rows) }, modifier = Modifier.fillMaxWidth())
                Tiles { rows.forEach { SetupRow(it, onSignIn) } }
            }
            Row(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                Spacer(Modifier.weight(1f))
                Button(onClick = { vm.endSetup() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.setup_continue)) }
            }
        }
    }
}

@Composable
private fun SetupRow(row: FirstRun.Row, onSignIn: (Service) -> Unit) {
    val service = when (row.item) {
        FirstRun.Item.GOOGLE -> Service.GOOGLE
        FirstRun.Item.NOTION -> Service.NOTION
        FirstRun.Item.CLICKUP -> Service.CLICKUP
        FirstRun.Item.TOGGL -> Service.TOGGL
        else -> null
    }
    val title = stringResource(
        when (row.item) {
            FirstRun.Item.SETTINGS -> R.string.settings
            FirstRun.Item.GOOGLE -> R.string.place_google
            FirstRun.Item.NOTION -> R.string.place_notion
            FirstRun.Item.CLICKUP -> R.string.place_clickup
            FirstRun.Item.TOGGL -> R.string.place_toggl
            FirstRun.Item.CALENDAR -> R.string.main_calendar
            FirstRun.Item.TASKS -> R.string.tasks
            FirstRun.Item.ROUTINES -> R.string.main_routines
            FirstRun.Item.TIME -> R.string.time
        },
    )
    val subtitle = row.count?.let { n ->
        if (row.item == FirstRun.Item.SETTINGS) pluralStringResource(R.plurals.setup_projects, n, n) else pluralStringResource(R.plurals.setup_accounts, n, n)
    }
    val icon = when (row.item) {
        FirstRun.Item.SETTINGS -> Icons.Outlined.Settings
        FirstRun.Item.CALENDAR -> Icons.Outlined.CalendarMonth
        FirstRun.Item.TASKS -> Icons.Outlined.TaskAlt
        FirstRun.Item.ROUTINES -> Icons.Outlined.Repeat
        FirstRun.Item.TIME -> Icons.Outlined.Timer
        else -> null
    }
    val place = when (row.item) {
        FirstRun.Item.GOOGLE -> Place.GOOGLE
        FirstRun.Item.NOTION -> Place.NOTION
        FirstRun.Item.CLICKUP -> Place.CLICKUP
        FirstRun.Item.TOGGL -> Place.TOGGL
        else -> null
    }
    SettingRow(title, subtitle, icon = icon, leading = place?.let { { PlaceIcon(it, glyph = 24.dp) } }) {
        when (row.state) {
            FirstRun.State.DONE -> Icon(Icons.Rounded.Check, stringResource(R.string.action_done), tint = MaterialTheme.colorScheme.primary)
            FirstRun.State.BUSY -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            FirstRun.State.FAILED -> Text(stringResource(R.string.setup_not_loaded), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            FirstRun.State.EXPIRED -> FilledTonalButton(onClick = { service?.let(onSignIn) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.setup_sign_in)) }
        }
    }
}

/** What the phone still has to allow for reminders: notifications (Android 13+) and alarms on the minute. */
fun missingPermissions(context: android.content.Context, exactAllowed: Boolean): Pair<Boolean, Boolean> {
    val notify = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    return notify to !exactAllowed
}

/**
 * Asked once, after the setup (mockup 1, step Meldingen; also the only thing a returning user
 * still sees): only what is missing, each with its own Toestaan. The app works without them.
 */
@Composable
fun PermissionsScreen(vm: PlannerViewModel, onDone: () -> Unit) {
    val context = LocalContext.current
    // Bumped when the person comes back from a system prompt or page, to read the permissions again.
    var checked by remember { mutableIntStateOf(0) }
    val (notify, exact) = remember(checked) { missingPermissions(context, vm.exactAlarmsAllowed()) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checked++ }
    val askExact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { checked++ }
    val done = { vm.markNotificationsAsked(); onDone() }
    LaunchedEffect(notify, exact) { if (!notify && !exact) done() }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.settings_notifications), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.onboarding_notify_body))
                Tiles {
                    if (notify) {
                        SettingRow(stringResource(R.string.settings_notifications), icon = Icons.Outlined.Notifications) {
                            FilledTonalButton(onClick = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }, shapes = ButtonDefaults.shapes()) {
                                Text(stringResource(R.string.action_allow))
                            }
                        }
                    }
                    if (exact) {
                        SettingRow(stringResource(R.string.onboarding_exact), stringResource(R.string.exact_alarms_off), icon = Icons.Outlined.Alarm) {
                            FilledTonalButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        runCatching { askExact.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())) }
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.action_allow)) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                TextButton(onClick = done, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_skip)) }
            }
        }
    }
}
