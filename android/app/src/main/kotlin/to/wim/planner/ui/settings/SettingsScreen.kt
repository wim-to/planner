package to.wim.planner.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import to.wim.planner.data.model.SharedCalendars
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.DisplayFormat
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import to.wim.planner.ui.components.rememberKept
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import to.wim.planner.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.OutlinedButton
import to.wim.planner.data.api.GtaskTimesException
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.GttError
import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.model.AccountGroups
import to.wim.planner.data.repo.TogglConnect
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.InputSheet
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.DeviceCalendars
import to.wim.planner.data.model.NotifySettings
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.TimePickerButton
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PlannerViewModel
import java.util.UUID

/** Instellingen: accounts, calendars, projects, notifications, display, export and import. */
@Composable
fun SettingsScreen(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    calendars: List<CalendarInfo>,
    accounts: Map<Service, AccountState>,
    onSignIn: (Service) -> Unit,
    onDismiss: () -> Unit,
) {
    val accountLists by vm.accountLists.collectAsState()
    val context = LocalContext.current
    val view by vm.view.collectAsState()
    var editing by rememberKept { mutableStateOf<Project?>(null) }
    var colorFor by rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(vm.repo.exportSettings().toByteArray()) } }
            .onFailure { vm.emit(Notice.WriteFailed(null, false, it.message)) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        vm.emit(if (text != null && vm.repo.importSettings(text)) Notice.SettingsImported else Notice.ImportFailed)
    }

    FullScreenDialog(title = stringResource(R.string.settings), confirm = null, onDismiss = onDismiss, onConfirm = {}, large = true, back = true) {
        SectionTitle(stringResource(R.string.settings_accounts))
        AccountsSection(vm, accounts, accountLists, onSignIn)

        SectionTitle(stringResource(R.string.settings_calendars))
        if (calendars.isEmpty()) Text(stringResource(R.string.calendars_none), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        @Composable
        fun calendarRow(c: CalendarInfo) {
            val pref = settings.cal[c.id] ?: CalendarPref()
            val colorLabel = stringResource(R.string.color) + ": " + c.name
            val role = when {
                DeviceCalendars.isDevice(c.id) -> stringResource(R.string.device_calendar_label)
                SharedCalendars.busyOnly(c) -> stringResource(R.string.calendar_busy_only)
                !c.writable -> stringResource(R.string.calendar_read_only)
                else -> null
            }
            SwitchRow(
                title = c.name,
                subtitle = role,
                checked = pref.on,
                onChange = { on -> vm.updateSettings { s -> s.copy(cal = s.cal + (c.id to pref.copy(on = on))) } },
                leading = {
                    IconButton(onClick = { colorFor = c.id }, modifier = Modifier.semantics { contentDescription = colorLabel }) {
                        ColorDot(hexColor(pref.color ?: c.color), size = 20)
                    }
                },
            )
        }
        // With extra Google accounts: a group per account, headed by its e-mail (the main account first).
        val googleAccounts = accountLists[Service.GOOGLE].orEmpty()
        val (phoneCals, googleCals) = calendars.partition { DeviceCalendars.isDevice(it.id) }
        if (googleAccounts.size <= 1) {
            val (mine, other) = SharedCalendars.group(calendars)
            if (other.isEmpty()) {
                mine.forEach { calendarRow(it) }
            } else {
                GroupLabel(stringResource(R.string.calendars_mine))
                mine.forEach { calendarRow(it) }
                GroupLabel(stringResource(R.string.calendars_other))
                other.forEach { calendarRow(it) }
            }
        } else {
            AccountGroups.group(googleCals, googleAccounts.map { it.acct }) { it.acct }.forEach { (acct, list) ->
                GroupLabel(googleAccounts.firstOrNull { it.acct == acct }?.label ?: Format.service(LocalResources.current, Service.GOOGLE))
                val (mine, other) = SharedCalendars.group(list)
                (mine + other).forEach { calendarRow(it) }
            }
            if (phoneCals.isNotEmpty()) {
                GroupLabel(stringResource(R.string.device_calendar_label))
                phoneCals.forEach { calendarRow(it) }
            }
        }
        DeviceCalendarsSwitch(vm)
        SectionTitle(stringResource(R.string.slot_calendar))
        ChoiceField(
            label = stringResource(R.string.field_calendar),
            value = calendars.firstOrNull { it.id == settings.slotCal }?.name ?: stringResource(R.string.none),
            options = listOf<CalendarInfo?>(null) + calendars.filter { it.writable },
            optionLabel = { it?.name ?: stringResource(R.string.none) },
            onChoose = { c -> vm.updateSettings { it.copy(slotCal = c?.id) } },
        )

        SectionTitle(stringResource(R.string.settings_projects))
        settings.projects.forEachIndexed { i, p ->
            SettingRow(
                title = p.name.ifBlank { stringResource(R.string.no_title) },
                subtitle = p.sources.joinToString(", ") { it.title }.ifEmpty { null },
                onClick = { editing = p },
                // The colour leads, as for the calendars above.
                leading = { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.updateSettings { s -> s.copy(projects = s.projects.toMutableList().apply { add(i - 1, removeAt(i)) }) } }, enabled = i > 0) {
                        Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up))
                    }
                    IconButton(onClick = { vm.updateSettings { s -> s.copy(projects = s.projects.toMutableList().apply { add(i + 1, removeAt(i)) }) } }, enabled = i < settings.projects.size - 1) {
                        Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down))
                    }
                    // The row opens the project editor.
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = { editing = newProject(settings) }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
            Icon(Icons.Outlined.Add, null)
            Text(stringResource(R.string.project_add), Modifier.padding(start = 8.dp))
        }

        NotifySection(settings.notify, vm)

        SectionTitle(stringResource(R.string.settings_display))
        SegmentedChoice(
            label = stringResource(R.string.theme),
            options = listOf("system", "light", "dark"),
            selected = settings.theme.takeIf { it == "light" || it == "dark" } ?: "system",
            optionLabel = { stringResource(themeLabel(it)) },
            onChoose = { t -> vm.updateSettings { it.copy(theme = t) } },
        )
        val languageLabel: @Composable (String) -> String = { l -> AppLanguage.NAMES[l] ?: stringResource(R.string.language_system) }
        ChoiceField(
            label = stringResource(R.string.language),
            value = languageLabel(AppLanguage.normalize(settings.lang)),
            options = AppLanguage.CHOICES,
            optionLabel = languageLabel,
            onChoose = { l -> vm.updateSettings { it.copy(lang = l) } },
        )
        val locale = LocalConfiguration.current.locales[0]
        ChoiceField(
            label = stringResource(R.string.week_start),
            value = java.time.DayOfWeek.of(settings.weekStart).getDisplayName(java.time.format.TextStyle.FULL, locale),
            options = (1..7).toList(),
            optionLabel = { java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL, locale) },
            onChoose = { d -> vm.updateSettings { it.copy(weekStart = d) } },
        )
        // The grid always shows the whole day; this is the hour it opens at (an hour before now on
        // today). The end hour stays in the synced settings for the PC, which fits its rows to it.
        ChoiceField(
            label = stringResource(R.string.hours_from),
            value = Format.hourLabel(settings.hoursFrom),
            options = (0..22).toList(),
            optionLabel = { Format.hourLabel(it) },
            onChoose = { h -> vm.updateSettings { it.copy(hoursFrom = h, hoursTo = maxOf(it.hoursTo, h + 1)) } },
        )
        ChoiceField(
            label = stringResource(R.string.date_format),
            value = settings.dateFormat,
            options = DisplayFormat.DATE_FORMATS,
            optionLabel = { it },
            onChoose = { f -> vm.updateSettings { it.copy(dateFormat = f) } },
        )
        SegmentedChoice(
            label = stringResource(R.string.time_format),
            options = DisplayFormat.TIME_FORMATS,
            selected = settings.timeFormat,
            optionLabel = { stringResource(if (it == "12h") R.string.time_12h else R.string.time_24h) },
            onChoose = { f -> vm.updateSettings { it.copy(timeFormat = f) } },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Kept on this device only (as Time Tracker), off by default so the app's own colours show.
            SwitchRow(
                title = stringResource(R.string.dynamic_color),
                subtitle = stringResource(R.string.dynamic_color_help),
                checked = view.dynamicColor,
                onChange = vm::setDynamicColor,
            )
        }
        // "Tijdregistratie": its own heading in the display section, as on the PC.
        GroupLabel(stringResource(R.string.time_tracking))
        SwitchRow(title = stringResource(R.string.show_notion_link), checked = settings.showNotionLink, onChange = { v -> vm.updateSettings { it.copy(showNotionLink = v) } })
        SwitchRow(title = stringResource(R.string.show_archive_action), checked = settings.showArchiveAction, onChange = { v -> vm.updateSettings { it.copy(showArchiveAction = v) } })

        SectionTitle(stringResource(R.string.settings_backup))
        SettingRow(title = stringResource(R.string.action_export), icon = Icons.Outlined.FileUpload, onClick = { export.launch("planner-settings.json") })
        SettingRow(title = stringResource(R.string.action_import), icon = Icons.Outlined.FileDownload, onClick = { import.launch(arrayOf("application/json", "text/plain")) })
        Spacer(Modifier.size(24.dp))
    }

    editing?.let { p ->
        ProjectEditor(
            project = p,
            isNew = settings.projects.none { it.id == p.id },
            vm = vm,
            notionConnected = accounts[Service.NOTION]?.status == AccountStatus.CONNECTED,
            clickUpConnected = accounts[Service.CLICKUP]?.status == AccountStatus.CONNECTED,
            googleConnected = accounts[Service.GOOGLE]?.status == AccountStatus.CONNECTED,
            togglConnected = accounts[Service.TOGGL]?.status == AccountStatus.CONNECTED,
            onSave = { np ->
                vm.updateSettings { s -> s.copy(projects = if (s.projects.any { it.id == np.id }) s.projects.map { if (it.id == np.id) np else it } else s.projects + np) }
                editing = null
            },
            onDelete = { vm.updateSettings { s -> s.copy(projects = s.projects.filter { it.id != p.id }) }; editing = null },
            onDismiss = { editing = null },
        )
    }
    colorFor?.let { id ->
        ColorPicker(current = settings.cal[id]?.color, onPick = { color ->
            vm.updateSettings { s -> s.copy(cal = s.cal + (id to (s.cal[id] ?: CalendarPref()).copy(color = color))) }
            colorFor = null
        }, onDismiss = { colorFor = null })
    }
}

/**
 * "Calendars on this phone": reads the phone's own calendars (read only). Asks for the
 * permission when turned on; when Android no longer asks, opens Planner's system settings.
 */
@Composable
private fun DeviceCalendarsSwitch(vm: PlannerViewModel) {
    val context = LocalContext.current
    val on by vm.deviceCalendars.collectAsState()
    LaunchedEffect(Unit) { vm.checkDeviceCalendars() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            vm.setDeviceCalendars(true)
        } else {
            val activity = context as? Activity
            if (activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_CALENDAR)) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }
        }
    }
    SwitchRow(
        title = stringResource(R.string.device_calendars),
        checked = on,
        onChange = { v ->
            when {
                !v -> vm.setDeviceCalendars(false)
                vm.deviceCalendarsAllowed() -> vm.setDeviceCalendars(true)
                else -> ask.launch(Manifest.permission.READ_CALENDAR)
            }
        },
        leading = {
            // As wide as the colour buttons above, so the names line up.
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Smartphone, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

fun newProject(settings: PlannerSettings) = Project(
    id = "p" + UUID.randomUUID().toString().replace("-", "").take(10),
    name = "",
    color = SettingsCodec.nextProjectColor(settings.projects.size),
)

/** A short set of exclusive options shown at once: a label above a segmented button row. */
@Composable
private fun <T> SegmentedChoice(label: String, options: List<T>, selected: T, optionLabel: @Composable (T) -> String, onChoose: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, o ->
                SegmentedButton(
                    selected = o == selected,
                    onClick = { onChoose(o) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(optionLabel(o), maxLines = 1) }
            }
        }
    }
}

private fun themeLabel(t: String) = when (t) {
    "light" -> R.string.theme_light
    "dark" -> R.string.theme_dark
    else -> R.string.theme_system
}

/** Meldingen: events follow Google's reminders; tasks at planning and deadline; long timers. */
@Composable
private fun NotifySection(n: NotifySettings, vm: PlannerViewModel) {
    val context = LocalContext.current
    fun set(t: (NotifySettings) -> NotifySettings) = vm.updateSettings { it.copy(notify = t(it.notify)) }
    SectionTitle(stringResource(R.string.settings_notifications))
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        SettingRow(title = stringResource(R.string.notifications_off), subtitle = stringResource(R.string.notifications_off_help), onClick = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        })
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !vm.exactAlarmsAllowed()) {
        SettingRow(title = stringResource(R.string.exact_alarms_off), subtitle = stringResource(R.string.exact_alarms_help), onClick = {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
        })
    }
    SwitchRow(title = stringResource(R.string.notify_events), checked = n.events, onChange = { v -> set { it.copy(events = v) } }, subtitle = stringResource(R.string.notify_events_help))
    SettingRow(title = stringResource(R.string.notify_google_link), icon = Icons.AutoMirrored.Outlined.OpenInNew, onClick = {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://calendar.google.com/calendar/r/settings".toUri()))
    })
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    SwitchRow(title = stringResource(R.string.notify_planning), checked = n.taskPlanning, onChange = { v -> set { it.copy(taskPlanning = v) } })
    SwitchRow(title = stringResource(R.string.notify_deadline), checked = n.taskDeadline, onChange = { v -> set { it.copy(taskDeadline = v) } })
    ChoiceField(
        label = stringResource(R.string.notify_lead),
        value = leadLabel(n.lead),
        options = NotifySettings.LEADS,
        optionLabel = { leadLabel(it) },
        onChoose = { v -> set { it.copy(lead = v) } },
    )
    SettingRow(title = stringResource(R.string.notify_all_day_at)) {
        TimePickerButton(stringResource(R.string.notify_all_day_at), n.allDayMinute, { m -> set { it.copy(allDayTime = Format.minuteText(m)) } })
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    ChoiceField(
        label = stringResource(R.string.notify_long_running),
        value = longLabel(n.longRunningHours),
        options = NotifySettings.LONG_RUNNING,
        optionLabel = { longLabel(it) },
        onChoose = { v -> set { it.copy(longRunningHours = v) } },
    )
}

@Composable
private fun leadLabel(m: Int): String = when (m) {
    0 -> stringResource(R.string.lead_at_time)
    60 -> stringResource(R.string.lead_hour)
    1440 -> stringResource(R.string.lead_day)
    else -> stringResource(R.string.lead_minutes, m)
}

@Composable
private fun longLabel(h: Int): String = if (h == 0) stringResource(R.string.off) else pluralStringResource(R.plurals.after_hours, h, h)

/**
 * Settings › Accounts (spec "Connections"): the main Google account first, labelled Hoofdaccount,
 * with only Afmelden; then per service every connected account with Loskoppelen (after a yes/no
 * question) and one "Account toevoegen". The other accounts need the main sign-in first.
 */
@Composable
private fun AccountsSection(
    vm: PlannerViewModel,
    states: Map<Service, AccountState>,
    lists: Map<Service, List<AccountInfo>>,
    onSignIn: (Service) -> Unit,
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val main = states[Service.GOOGLE] ?: AccountState()
    val signedIn = main.status == AccountStatus.CONNECTED
    var unlink by rememberKept { mutableStateOf<Pair<Service, AccountInfo>?>(null) }
    var addToggl by rememberSaveable { mutableStateOf(false) }
    var signOut by rememberSaveable { mutableStateOf(false) }
    val extraGoogle = { context.startActivity(Intent(Intent.ACTION_VIEW, vm.signInUrl(Service.GOOGLE, extra = true).toUri())) }
    val problem by vm.accountsProblem.collectAsState()
    val gtt by vm.gtaskTimes.collectAsState()
    val settings by vm.settings.collectAsState()
    val googleAccounts = lists[Service.GOOGLE].orEmpty()
    // Google Tasks times sits under the Google account it reads (often an extra one).
    val gttAt = if (signedIn) GtaskTimes.gttHost(googleAccounts, settings.projects.flatMap { it.sources }.filterIsInstance<GoogleTasksSource>(), gtt) else null
    val gttUnder: @Composable () -> Unit = {
        Column(Modifier.padding(start = 16.dp)) { GtaskTimesSetting(vm, googleAccounts) }
    }

    SettingRow(
        title = main.label ?: Format.service(res, Service.GOOGLE),
        subtitle = when (main.status) {
            AccountStatus.CONNECTED -> stringResource(R.string.account_main)
            AccountStatus.EXPIRED -> stringResource(R.string.account_expired)
            AccountStatus.DISCONNECTED -> stringResource(R.string.account_disconnected)
        },
        leading = { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { PlaceIcon(Place.GOOGLE) } },
    ) {
        when (main.status) {
            AccountStatus.CONNECTED -> TextButton(onClick = { signOut = true }) { Text(stringResource(R.string.action_sign_out)) }
            AccountStatus.EXPIRED -> TextButton(onClick = { onSignIn(Service.GOOGLE) }) { Text(stringResource(R.string.action_sign_in_again)) }
            AccountStatus.DISCONNECTED -> TextButton(onClick = { onSignIn(Service.GOOGLE) }) { Text(stringResource(R.string.action_connect)) }
        }
    }
    if (gttAt == Accounts.MAIN) gttUnder()
    // The other accounts come from the Planner server: say so when fetching them failed, rather than
    // showing them as gone without a reason.
    if (signedIn) {
        problem?.let { p ->
            Text(
                stringResource(R.string.accounts_sync_failed, to.wim.planner.data.repo.PlannerRepository.syncReason(p)),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    for (service in listOf(Service.GOOGLE, Service.NOTION, Service.CLICKUP, Service.TOGGL)) {
        GroupLabel(Format.service(res, service))
        val list = lists[service].orEmpty().filter { it.acct != Accounts.MAIN }
        list.forEach { a ->
            SettingRow(
                title = a.label ?: Format.service(res, service),
                subtitle = stringResource(if (a.status == AccountStatus.EXPIRED) R.string.account_expired else R.string.account_connected),
            ) {
                Row {
                    val again = when (service) {
                        Service.GOOGLE -> extraGoogle
                        Service.TOGGL -> ({ addToggl = true })
                        else -> ({ onSignIn(service) })
                    }
                    when {
                        a.status == AccountStatus.EXPIRED -> TextButton(onClick = again) { Text(stringResource(R.string.action_sign_in_again)) }
                        // As Time Tracker: Notion's own page picker again, to share more (or fewer) pages with Planner.
                        service == Service.NOTION -> TextButton(onClick = again) { Text(stringResource(R.string.action_choose_pages)) }
                    }
                    TextButton(onClick = { unlink = service to a }) { Text(stringResource(R.string.action_disconnect)) }
                }
            }
            if (service == Service.GOOGLE && gttAt == a.acct) gttUnder()
        }
        TextButton(
            onClick = {
                when (service) {
                    Service.GOOGLE -> extraGoogle()
                    Service.TOGGL -> addToggl = true
                    else -> onSignIn(service)
                }
            },
            enabled = signedIn,
            modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
        ) {
            Icon(Icons.Outlined.Add, null)
            Text(stringResource(R.string.account_add), Modifier.padding(start = 8.dp))
        }
    }
    if (!signedIn) {
        Text(stringResource(R.string.account_needs_google), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    unlink?.let { (service, a) ->
        ConfirmDialog(
            title = stringResource(R.string.account_disconnect_title, a.label ?: Format.service(res, service)),
            text = stringResource(R.string.account_disconnect_text),
            confirm = stringResource(R.string.action_disconnect),
            onConfirm = {
                unlink = null
                vm.disconnect(service, a.acct)
            },
            onDismiss = { unlink = null },
            destructive = true,
        )
    }
    if (signOut) {
        ConfirmDialog(
            title = stringResource(R.string.sign_out_title),
            text = stringResource(R.string.sign_out_body),
            confirm = stringResource(R.string.action_sign_out),
            onConfirm = {
                signOut = false
                vm.disconnect(Service.GOOGLE, Accounts.MAIN)
            },
            onDismiss = { signOut = false },
        )
    }
    if (addToggl) TogglKeySheet(vm, onDismiss = { addToggl = false })
}

/**
 * The Toggl Track API key of one more Toggl account, in a bottom sheet: checked with Toggl
 * (`GET me`), then kept by the Planner server. The same Toggl user again replaces its account.
 */
@Composable
internal fun TogglKeySheet(vm: PlannerViewModel, onDismiss: () -> Unit) {
    // Kept in memory only: an API key does not belong in the saved state.
    var key by rememberKept { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    InputSheet(
        title = stringResource(R.string.toggl_add_title),
        onDismiss = onDismiss,
        dirty = key.isNotBlank(),
        confirmButton = {
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        error = togglError(vm.repo.connectToggl(key))
                        busy = false
                        if (error == null) onDismiss()
                    }
                },
                enabled = key.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.action_connect)) }
        },
    ) {
        OutlinedTextField(
            key,
            { key = it; error = null },
            label = { Text(stringResource(R.string.toggl_key)) },
            supportingText = { Text(error?.let { stringResource(it) } ?: stringResource(R.string.toggl_key_help)) },
            isError = error != null,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/**
 * Google Tasks times, an advanced option under the Google account it reads (data/model/GtaskTimes.kt):
 * Planner reads and writes the real time of Google Tasks tasks through the Planner server. Folded
 * away until opened (open by itself while connected), as on Windows.
 */
@Composable
private fun GtaskTimesSetting(vm: PlannerViewModel, googleAccounts: List<AccountInfo>) {
    val state by vm.gtaskTimes.collectAsState()
    val connected = state?.connected == true
    var open by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val expanded = open ?: connected
    var connect by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<GttError?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.loadGtaskTimes(force = true) }

    SettingRow(title = stringResource(R.string.gtt_title), onClick = { open = !expanded }) {
        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
    }
    if (!expanded) return
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.gtt_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val st = state
        val problem = failed ?: st?.error ?: GttError.EXPIRED.takeIf { st?.expired == true }
        if (problem != null) {
            val detail = st?.errorDetail?.takeIf { failed == null && st.error != null }
            Text(
                stringResource(Format.gttError(problem)) + (detail?.let { " ($it)" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    val st = state
    if (connected && st != null) {
        val counts = GtaskTimes.counts(st.tasks)
        SettingRow(
            title = st.email.orEmpty(),
            subtitle = stringResource(
                R.string.gtt_summary,
                pluralStringResource(R.plurals.gtt_open_tasks, counts.tasks, counts.tasks),
                pluralStringResource(R.plurals.gtt_with_time, counts.timed, counts.timed),
                pluralStringResource(R.plurals.gtt_repeating, counts.recurring, counts.recurring),
            ),
        ) {
            TextButton(onClick = { confirm = true }, enabled = !busy) { Text(stringResource(R.string.action_disconnect)) }
        }
    } else {
        TextButton(
            onClick = { connect = true },
            enabled = st != null && !busy,
            modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.gtt_connect)) }
    }
    if (confirm) {
        ConfirmDialog(
            title = stringResource(R.string.gtt_disconnect_title),
            text = stringResource(R.string.gtt_disconnect_body),
            confirm = stringResource(R.string.action_disconnect),
            onConfirm = {
                confirm = false
                busy = true
                failed = null
                scope.launch {
                    failed = vm.disconnectGtaskTimes()?.kind
                    busy = false
                }
            },
            onDismiss = { confirm = false },
            destructive = true,
        )
    }
    if (connect) GtaskTimesSheet(vm, googleAccounts, onDismiss = { connect = false })
}

/** Pasting the temporary sign-in for Google Tasks times, in a bottom sheet (as a Toggl key). */
@Composable
private fun GtaskTimesSheet(vm: PlannerViewModel, googleAccounts: List<AccountInfo>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    // The Google account of Planner's Google Tasks lists, which may be an extra one.
    val hints = remember { GtaskTimes.connectHints(settings.projects.flatMap { it.sources }.filterIsInstance<GoogleTasksSource>(), googleAccounts) }
    var email by rememberSaveable { mutableStateOf(hints.email) }
    // Kept in memory only: a sign-in token does not belong in the saved state.
    var token by rememberKept { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<GtaskTimesException?>(null) }
    val scope = rememberCoroutineScope()
    InputSheet(
        title = stringResource(R.string.gtt_connect_title),
        onDismiss = onDismiss,
        dirty = token.isNotBlank(),
        confirmButton = {
            Button(
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        error = vm.connectGtaskTimes(email, token, hints.lists)
                        busy = false
                        if (error == null) onDismiss()
                    }
                },
                enabled = email.isNotBlank() && token.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.action_connect)) }
        },
    ) {
        Text(stringResource(R.string.gtt_warning), style = MaterialTheme.typography.bodyMedium)
        Text("1. " + stringResource(R.string.gtt_step1), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, GtaskTimes.EMBEDDED_SETUP.toUri())) },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
            Text(GtaskTimes.EMBEDDED_SETUP.removePrefix("https://"), Modifier.padding(start = 8.dp))
        }
        Text("2. " + stringResource(R.string.gtt_step2), style = MaterialTheme.typography.bodyMedium)
        Text("3. " + stringResource(R.string.gtt_step3), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            email,
            { email = it; error = null },
            label = { Text(stringResource(R.string.gtt_email)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            token,
            { token = it; error = null },
            label = { Text(stringResource(R.string.gtt_token)) },
            supportingText = {
                val e = error
                Text(if (e != null) stringResource(Format.gttError(e.kind)) + (e.google?.let { " ($it)" } ?: "") else stringResource(R.string.gtt_token_hint))
            },
            isError = error != null,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** The message for what connecting a Toggl key came to, or null when it is connected. */
internal fun togglError(result: TogglConnect): Int? = when (result) {
    TogglConnect.Connected -> null
    TogglConnect.Refused -> R.string.toggl_key_refused
    TogglConnect.RateLimited -> R.string.error_toggl_rate_limited
    TogglConnect.NotKept -> R.string.toggl_not_kept
    is TogglConnect.Failed -> R.string.toggl_connect_failed
}

/** A small label above a group of rows inside a section. */
@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}
