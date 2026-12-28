package to.wim.planner.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.FirstRun
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.LocalTileColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.settings.ProjectEditor
import to.wim.planner.ui.settings.SettingsPage
import to.wim.planner.ui.settings.SettingsScreen
import to.wim.planner.ui.settings.TogglKeySheet
import to.wim.planner.ui.settings.newProject
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * First run (Wim, 2026-12-18): sign in to Google (one tap through Google Play services, else the
 * browser), the calendars per Google account, the task and time services, a first project. Everything
 * after Google can be skipped; never shown again. An account that used Planner before skips the
 * steps ([FirstRun.skipSetup]); the setup screen ([SetupScreen]) follows either way.
 */
@Composable
fun Onboarding(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    calendars: List<CalendarInfo>,
    accounts: Map<Service, AccountState>,
    loading: Boolean,
    onSignIn: (Service) -> Unit,
) {
    val context = LocalContext.current
    val google = accounts[Service.GOOGLE]?.status == AccountStatus.CONNECTED
    val lists by vm.accountLists.collectAsState()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var project by rememberSaveable { mutableStateOf(false) }
    var openProject by rememberSaveable { mutableStateOf<String?>(null) }
    var toggl by rememberSaveable { mutableStateOf(false) }
    val signIn = rememberGoogleSignIn(vm) { onSignIn(Service.GOOGLE) }
    val current = if (!google) 0 else step.coerceAtLeast(1)
    val last = 3
    // A returning user: once Google is connected and the synced settings arrive, there is nothing to set up.
    val skip = FirstRun.skipSetup(google, step, settings)
    LaunchedEffect(skip) { if (skip) vm.markOnboarded(returning = true) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Progress only once the setup steps start; the welcome screen stands on its own, centred.
            if (current > 0) LinearProgressIndicator(progress = { current / last.toFloat() }, modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp))
            Column(
                Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                verticalArrangement = if (current == 0) Arrangement.spacedBy(16.dp, Alignment.CenterVertically) else Arrangement.spacedBy(16.dp),
                // The welcome group is centred; the setup steps read from the start.
                horizontalAlignment = if (current == 0) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                when (current) {
                    0 -> {
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(96.dp))
                        Text(stringResource(R.string.onboarding_welcome), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Text(stringResource(R.string.onboarding_welcome_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Button(onClick = signIn.start, enabled = !signIn.busy, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.onboarding_google)) }
                        // The phone's own account window only lists the accounts on the phone; the browser takes any.
                        TextButton(onClick = { onSignIn(Service.GOOGLE) }, enabled = !signIn.busy, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.onboarding_other_google))
                        }
                        if (signIn.busy) CircularProgressIndicator(Modifier.size(24.dp))
                        if (accounts[Service.GOOGLE]?.status == AccountStatus.EXPIRED) ErrorText(stringResource(R.string.account_expired))
                    }
                    1 -> {
                        Text(stringResource(R.string.onboarding_calendars), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_calendars_body))
                        if (calendars.isEmpty() && loading) CircularProgressIndicator()
                        if (calendars.isEmpty() && !loading) Text(stringResource(R.string.calendars_none))
                        // One group of tiles per Google account, under the account's name, as in Settings.
                        val labels = lists[Service.GOOGLE].orEmpty().associate { it.acct to it.label }
                        val groups = calendars.groupBy { it.acct }
                        groups.forEach { (acct, cals) ->
                            if (groups.size > 1 || acct != Accounts.MAIN) {
                                SectionTitle(labels[acct] ?: stringResource(R.string.place_google), padding = PaddingValues(start = 16.dp, top = 8.dp))
                            }
                            Column(Modifier.clip(AppShapes.Tiles), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                cals.forEach { c -> CalendarRow(vm, c, settings.cal[c.id] ?: CalendarPref()) }
                            }
                        }
                        OutlinedButton(onClick = { context.openWeb(vm.signInUrl(Service.GOOGLE, extra = true)) }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.onboarding_add_google))
                        }
                    }
                    2 -> {
                        Text(stringResource(R.string.onboarding_sources), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_sources_body))
                        Tiles {
                            SettingRow(stringResource(R.string.place_gtasks), leading = { PlaceIcon(Place.GTASKS, glyph = 24.dp) }) {
                                Text(stringResource(R.string.account_connected), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            listOf(
                                Triple(Service.NOTION, R.string.place_notion, Place.NOTION),
                                Triple(Service.CLICKUP, R.string.place_clickup, Place.CLICKUP),
                                Triple(Service.TOGGL, R.string.place_toggl, Place.TOGGL),
                            ).forEach { (s, label, place) ->
                                val on = accounts[s]?.status == AccountStatus.CONNECTED || lists[s].orEmpty().any { it.status == AccountStatus.CONNECTED }
                                SettingRow(stringResource(label), leading = { PlaceIcon(place, glyph = 24.dp) }) {
                                    if (on) {
                                        Text(stringResource(R.string.account_connected), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        FilledTonalButton(onClick = { if (s == Service.TOGGL) toggl = true else onSignIn(s) }, shapes = ButtonDefaults.shapes()) {
                                            Text(stringResource(R.string.action_connect))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text(stringResource(R.string.onboarding_project), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_project_body))
                        // Each project opens its own Settings page: Taken, Routines, Tijdregistratie, Projecttijd, Weekdoel.
                        if (settings.projects.isNotEmpty()) {
                            Tiles {
                                settings.projects.forEach { p ->
                                    SettingRow(p.name.ifBlank { stringResource(R.string.no_title) }, leading = { ColorDot(hexColor(p.color)) }, onClick = { openProject = p.id })
                                }
                            }
                        }
                        FilledTonalButton(onClick = { project = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.project_add)) }
                    }
                }
            }
            // "Overslaan" skips the setup steps. The welcome screen has none: the phone app needs the Google sign-in.
            if (current > 0) {
                Row(Modifier.fillMaxWidth().widthIn(max = 560.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.markOnboarded() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_skip)) }
                    Spacer(Modifier.weight(1f))
                    if (current > 1) TextButton(onClick = { step = current - 1 }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_back)) }
                    Button(onClick = { if (current >= last) vm.markOnboarded() else step = current + 1 }, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(if (current >= last) R.string.action_done else R.string.action_next))
                    }
                }
            }
        }
    }
    if (project) {
        ProjectEditor(
            project = newProject(settings),
            isNew = true,
            vm = vm,
            notionConnected = accounts[Service.NOTION]?.status == AccountStatus.CONNECTED,
            clickUpConnected = accounts[Service.CLICKUP]?.status == AccountStatus.CONNECTED,
            googleConnected = accounts[Service.GOOGLE]?.status == AccountStatus.CONNECTED,
            togglConnected = accounts[Service.TOGGL]?.status == AccountStatus.CONNECTED,
            onSave = { p -> vm.updateSettings { it.copy(projects = it.projects + p) }; project = false },
            onDelete = { project = false },
            onDismiss = { project = false },
        )
    }
    openProject?.let { id ->
        SettingsScreen(vm, settings, calendars, accounts, onSignIn, onDismiss = { openProject = null }, start = SettingsPage.PROJECT, startProject = id)
    }
    if (toggl) TogglKeySheet(vm, onDismiss = { toggl = false })
}

/** A calendar to show or hide, with its colour. */
@Composable
private fun CalendarRow(vm: PlannerViewModel, c: CalendarInfo, pref: CalendarPref) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).tile(MaterialTheme.colorScheme.surfaceContainer)
            .toggleable(pref.on, role = Role.Checkbox) { on -> vm.updateSettings { s -> s.copy(cal = s.cal + (c.id to pref.copy(on = on))) } }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(pref.on, onCheckedChange = null)
        ColorDot(hexColor(pref.color ?: c.color))
        Text(c.name, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Rows as one block of tiles, flush with the step's text (a [to.wim.planner.ui.components.TileGroup] without its own margin). */
@Composable
internal fun Tiles(content: @Composable ColumnScope.() -> Unit) {
    val color = MaterialTheme.colorScheme.surfaceContainer
    CompositionLocalProvider(LocalTileColor provides color) {
        Column(Modifier.fillMaxWidth().clip(AppShapes.Tiles), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}
