package to.wim.planner.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import androidx.compose.material3.FilledTonalButton
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.FirstRun
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.theme.AppShapes
import androidx.compose.ui.draw.clip
import to.wim.planner.ui.settings.ProjectEditor
import to.wim.planner.ui.settings.newProject
import to.wim.planner.viewmodel.PlannerViewModel
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor

/**
 * First run: sign in to Google, choose calendars, choose the time-slot calendar, connect Notion
 * or ClickUp, make a first project. Everything after Google can be skipped; never shown again.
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
    val google = accounts[Service.GOOGLE]?.status == AccountStatus.CONNECTED
    var step by rememberSaveable { mutableIntStateOf(0) }
    var project by rememberSaveable { mutableStateOf(false) }
    val current = if (!google) 0 else step.coerceAtLeast(1)
    val last = 4
    // A returning user: once Google is connected and the synced settings arrive, there is nothing to set up.
    val skip = FirstRun.skipSetup(google, step, settings)
    LaunchedEffect(skip) { if (skip) vm.markOnboarded() }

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
                        Button(onClick = { onSignIn(Service.GOOGLE) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.onboarding_google)) }
                        Text(stringResource(R.string.onboarding_returning), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        if (accounts[Service.GOOGLE]?.status == AccountStatus.EXPIRED) ErrorText(stringResource(R.string.account_expired))
                    }
                    1 -> {
                        Text(stringResource(R.string.onboarding_calendars), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_calendars_body))
                        if (calendars.isEmpty() && loading) CircularProgressIndicator()
                        if (calendars.isEmpty() && !loading) Text(stringResource(R.string.calendars_none))
                        // One group of tiles, as in Settings.
                        Column(Modifier.clip(AppShapes.Tiles), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        calendars.forEach { c ->
                            val pref = settings.cal[c.id] ?: CalendarPref()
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
                        }
                    }
                    2 -> {
                        Text(stringResource(R.string.onboarding_slot), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_slot_body))
                        // The screen has its own 24dp margins: the heading and field line up with the text above.
                        SectionTitle(stringResource(R.string.slot_calendar), place = Place.GOOGLE, padding = PaddingValues(top = 16.dp))
                        ChoiceField(
                            contentPadding = PaddingValues(0.dp),
                            label = stringResource(R.string.field_calendar),
                            value = calendars.firstOrNull { it.id == settings.slotCal }?.name ?: stringResource(R.string.none),
                            options = listOf<CalendarInfo?>(null) + calendars.filter { it.writable },
                            optionLabel = { it?.name ?: stringResource(R.string.none) },
                            onChoose = { c -> vm.updateSettings { it.copy(slotCal = c?.id) } },
                        )
                    }
                    3 -> {
                        Text(stringResource(R.string.onboarding_sources), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_sources_body))
                        listOf(Service.NOTION to R.string.place_notion, Service.CLICKUP to R.string.place_clickup).forEach { (s, label) ->
                            val on = accounts[s]?.status == AccountStatus.CONNECTED
                            OutlinedButton(onClick = { onSignIn(s) }, enabled = !on, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(if (on) stringResource(R.string.onboarding_connected, stringResource(label)) else stringResource(R.string.onboarding_connect, stringResource(label)))
                            }
                        }
                    }
                    else -> {
                        Text(stringResource(R.string.onboarding_project), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.onboarding_project_body))
                        settings.projects.forEach { Text("• " + it.name) }
                        FilledTonalButton(onClick = { project = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.project_add)) }
                    }
                }
            }
            // "Overslaan" skips the setup steps. The welcome screen has none: the phone app needs the Google sign-in.
            if (current > 0) {
                Row(Modifier.fillMaxWidth().widthIn(max = 560.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.markOnboarded() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_skip)) }
                    Spacer(Modifier.weight(1f))
                    if (current > 1) TextButton(onClick = { step = current - 1 }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_back)) }
                    Button(onClick = { if (current >= last) vm.markOnboarded() else step = current + 1 }, modifier = Modifier.heightIn(min = 48.dp)) {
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
}
