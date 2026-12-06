package to.wim.planner.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import to.wim.planner.BuildConfig
import to.wim.planner.ui.components.ChoiceRow
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.MainSwitchRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.TimePickerDialogFor
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.ui.theme.Motion
import to.wim.planner.ui.theme.rememberReducedMotion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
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
import to.wim.planner.ui.components.openWeb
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
import to.wim.planner.ui.components.PanelAction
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
import to.wim.planner.data.model.BirthdayAlert
import to.wim.planner.data.model.NotifySettings
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.SwitchRow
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

    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val reduced = rememberReducedMotion()
    FullScreenDialog(
        title = stringResource(
            when (page) {
                SettingsPage.ACCOUNTS -> R.string.settings_accounts
                SettingsPage.CALENDARS -> R.string.settings_calendars
                SettingsPage.PROJECTS -> R.string.settings_projects
                SettingsPage.NOTIFICATIONS -> R.string.settings_notifications
                SettingsPage.DISPLAY -> R.string.settings_display
                null -> R.string.settings
            },
        ),
        confirm = null,
        // Back on a page returns to the list of pages; on the list it closes Settings.
        onDismiss = { if (page != null) page = null else onDismiss() },
        onConfirm = {},
        large = true,
        back = true,
        pageKey = page,
    ) {
        val slidePx = with(LocalDensity.current) { Motion.SharedAxisSlide.roundToPx() }
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                // Forward into a page, back to the list (Material 3 "forward and backward").
                if (reduced) Motion.fadeOnly() else Motion.sharedAxisX(forward = targetState != null, slidePx = slidePx)
            },
            label = "settingsPage",
        ) { shown ->
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                when (shown) {
                    null -> SettingsHub(
                        settings = settings,
                        calendars = calendars,
                        accounts = accounts,
                        accountLists = accountLists,
                        onOpen = { page = it },
                        onExport = { export.launch("planner-settings.json") },
                        onImport = { import.launch(arrayOf("application/json", "text/plain")) },
                    )
                    SettingsPage.ACCOUNTS -> AccountsSection(vm, accounts, accountLists, onSignIn)
                    SettingsPage.CALENDARS -> CalendarsPage(vm, settings, calendars, accountLists[Service.GOOGLE].orEmpty(), onColor = { colorFor = it })
                    SettingsPage.PROJECTS -> ProjectsPage(vm, settings, onEdit = { editing = it })
                    SettingsPage.NOTIFICATIONS -> NotifySection(settings.notify, vm, birthdaysShown = calendars.any { it.birthdays && settings.cal[it.id]?.on != false })
                    SettingsPage.DISPLAY -> DisplayPage(vm, settings, view.dynamicColor)
                }
            }
        }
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
        val info = calendars.firstOrNull { it.id == id }
        val local = info == null || info.birthdays || DeviceCalendars.isDevice(id)
        ColorPicker(current = settings.cal[id]?.color ?: info?.color, allowDefault = local, calendar = true, onPick = { color ->
            if (color != null && !local) {
                vm.setCalendarColor(id, color)
            } else {
                vm.updateSettings { s -> s.copy(cal = s.cal + (id to (s.cal[id] ?: CalendarPref()).copy(color = color))) }
            }
            colorFor = null
        }, onDismiss = { colorFor = null })
    }
}

/** The list of settings pages: each with what is set there, then the backup of all of it. */
@Composable
private fun SettingsHub(
    settings: PlannerSettings,
    calendars: List<CalendarInfo>,
    accounts: Map<Service, AccountState>,
    accountLists: Map<Service, List<AccountInfo>>,
    onOpen: (SettingsPage) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val res = LocalResources.current
    val connected = SettingsOverview.connected(accounts, accountLists)
    val (shown, all) = SettingsOverview.calendarsShown(calendars, settings.cal)
    val (names, more) = SettingsOverview.projectNames(settings.projects)
    val notify = SettingsOverview.notifyParts(settings.notify).map {
        stringResource(
            when (it) {
                SettingsOverview.NotifyPart.EVENTS -> R.string.events
                SettingsOverview.NotifyPart.PLANNING -> R.string.planning
                SettingsOverview.NotifyPart.DEADLINE -> R.string.field_deadline
            },
        )
    }
    val theme = stringResource(themeLabel(settings.theme.takeIf { it == "light" || it == "dark" } ?: "system"))
    val language = AppLanguage.NAMES[AppLanguage.normalize(settings.lang)]
    TileGroup {
        SettingRow(
            title = stringResource(R.string.settings_accounts),
            subtitle = if (connected.isEmpty()) stringResource(R.string.account_disconnected) else connected.joinToString(", ") { Format.service(res, it) },
            icon = Icons.Outlined.Person,
            onClick = { onOpen(SettingsPage.ACCOUNTS) },
        )
        SettingRow(
            title = stringResource(R.string.settings_calendars),
            subtitle = if (all == 0) null else stringResource(R.string.settings_calendars_summary, shown, all),
            icon = Icons.Outlined.CalendarMonth,
            onClick = { onOpen(SettingsPage.CALENDARS) },
        )
        SettingRow(
            title = stringResource(R.string.settings_projects),
            subtitle = when {
                names.isEmpty() -> null
                more > 0 -> names.joinToString(", ") + " " + pluralStringResource(R.plurals.month_more, more, more)
                else -> names.joinToString(", ")
            },
            icon = Icons.Outlined.Folder,
            onClick = { onOpen(SettingsPage.PROJECTS) },
        )
        SettingRow(
            title = stringResource(R.string.settings_notifications),
            subtitle = if (notify.isEmpty()) stringResource(R.string.off) else notify.joinToString(", "),
            icon = Icons.Outlined.Notifications,
            onClick = { onOpen(SettingsPage.NOTIFICATIONS) },
        )
        SettingRow(
            title = stringResource(R.string.settings_display),
            subtitle = if (language != null) "$theme \u00b7 $language" else theme,
            icon = Icons.Outlined.Palette,
            onClick = { onOpen(SettingsPage.DISPLAY) },
        )
    }
    SectionTitle(stringResource(R.string.settings_backup))
    TileGroup {
        SettingRow(title = stringResource(R.string.action_export), icon = Icons.Outlined.FileUpload, onClick = onExport)
        SettingRow(title = stringResource(R.string.action_import), icon = Icons.Outlined.FileDownload, onClick = onImport)
    }
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleSmall)
        Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Calendars: which ones show and in what colour, the phone's own calendars, and where time slots go. */
@Composable
private fun CalendarsPage(vm: PlannerViewModel, settings: PlannerSettings, calendars: List<CalendarInfo>, googleAccounts: List<AccountInfo>, onColor: (String) -> Unit) {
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
                IconButton(onClick = { onColor(c.id) }, modifier = Modifier.semantics { contentDescription = colorLabel }) {
                    ColorDot(hexColor(pref.color ?: c.color), size = 20)
                }
            },
        )
    }

    @Composable
    fun group(label: String?, list: List<CalendarInfo>) {
        if (list.isEmpty()) return
        if (label != null) SectionTitle(label)
        TileGroup { list.forEach { calendarRow(it) } }
    }
    if (calendars.isEmpty()) {
        Text(stringResource(R.string.calendars_none), Modifier.padding(horizontal = 32.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // With extra Google accounts: a group per account, headed by its e-mail (the main account first).
    val (phoneCals, googleCals) = calendars.partition { DeviceCalendars.isDevice(it.id) }
    if (googleAccounts.size <= 1) {
        val (mine, other) = SharedCalendars.group(calendars)
        if (other.isEmpty()) {
            group(null, mine)
        } else {
            group(stringResource(R.string.calendars_mine), mine)
            group(stringResource(R.string.calendars_other), other)
        }
    } else {
        AccountGroups.group(googleCals, googleAccounts.map { it.acct }) { it.acct }.forEach { (acct, list) ->
            val (mine, other) = SharedCalendars.group(list)
            group(googleAccounts.firstOrNull { it.acct == acct }?.label ?: Format.service(LocalResources.current, Service.GOOGLE), mine + other)
        }
        group(stringResource(R.string.device_calendar_label), phoneCals)
    }
    Spacer(Modifier.size(16.dp))
    TileGroup { DeviceCalendarsSwitch(vm) }
    SectionTitle(stringResource(R.string.slot_calendar))
    TileGroup {
        val slot = calendars.firstOrNull { it.id == settings.slotCal }
        ChoiceRow(
            title = stringResource(R.string.field_calendar),
            value = slot?.name ?: stringResource(R.string.none),
            options = listOf<CalendarInfo?>(null) + calendars.filter { it.writable },
            optionLabel = { it?.name ?: stringResource(R.string.none) },
            onChoose = { c -> vm.updateSettings { it.copy(slotCal = c?.id) } },
            icon = Icons.Outlined.CalendarMonth,
            selected = slot,
        )
    }
}

/** Projects: in the order of the task list, each opening its editor, and a row to add one. */
@Composable
private fun ProjectsPage(vm: PlannerViewModel, settings: PlannerSettings, onEdit: (Project) -> Unit) {
    TileGroup {
        settings.projects.forEachIndexed { i, p ->
            SettingRow(
                title = p.name.ifBlank { stringResource(R.string.no_title) },
                subtitle = p.sources.joinToString(", ") { it.title }.ifEmpty { null },
                onClick = { onEdit(p) },
                // The colour leads, as for the calendars.
                leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.updateSettings { s -> s.copy(projects = s.projects.toMutableList().apply { add(i - 1, removeAt(i)) }) } }, enabled = i > 0) {
                        Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up))
                    }
                    IconButton(onClick = { vm.updateSettings { s -> s.copy(projects = s.projects.toMutableList().apply { add(i + 1, removeAt(i)) }) } }, enabled = i < settings.projects.size - 1) {
                        Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down))
                    }
                }
            }
        }
        SettingRow(title = stringResource(R.string.project_add), icon = Icons.Outlined.Add, onClick = { onEdit(newProject(settings)) })
    }
}

/** Display: theme and colours, language and how dates and times read, and what the Time screen shows. */
@Composable
private fun DisplayPage(vm: PlannerViewModel, settings: PlannerSettings, dynamicColor: Boolean) {
    val theme = settings.theme.takeIf { it == "light" || it == "dark" } ?: "system"
    SectionTitle(stringResource(R.string.theme), padding = PaddingValues(start = 32.dp, end = 32.dp, bottom = 8.dp))
    TileGroup {
        Tile(padding = PaddingValues(16.dp)) {
            ThemePreview(theme, dynamicColor, Modifier.padding(bottom = 16.dp))
            ConnectedChoice(
                options = listOf("system", "light", "dark"),
                selected = theme,
                optionLabel = { stringResource(themeLabel(it)) },
                onChoose = { t -> vm.updateSettings { it.copy(theme = t) } },
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Kept on this device only, off by default so the app's own colours show.
            SwitchRow(
                title = stringResource(R.string.dynamic_color),
                subtitle = stringResource(R.string.dynamic_color_help),
                checked = dynamicColor,
                onChange = vm::setDynamicColor,
            )
        }
    }

    SectionTitle(stringResource(R.string.settings_language_time))
    TileGroup {
        val languageLabel: @Composable (String) -> String = { l -> AppLanguage.NAMES[l] ?: stringResource(R.string.language_system) }
        val lang = AppLanguage.normalize(settings.lang)
        ChoiceRow(
            title = stringResource(R.string.language),
            value = languageLabel(lang),
            options = AppLanguage.CHOICES,
            optionLabel = languageLabel,
            onChoose = { l -> vm.updateSettings { it.copy(lang = l) } },
            icon = Icons.Outlined.Language,
            selected = lang,
        )
        val locale = LocalConfiguration.current.locales[0]
        ChoiceRow(
            title = stringResource(R.string.week_start),
            value = java.time.DayOfWeek.of(settings.weekStart).getDisplayName(java.time.format.TextStyle.FULL, locale),
            options = (1..7).toList(),
            optionLabel = { java.time.DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL, locale) },
            onChoose = { d -> vm.updateSettings { it.copy(weekStart = d) } },
            icon = Icons.Outlined.DateRange,
            selected = settings.weekStart,
        )
        // The grid always shows the whole day; this is the hour it opens at (an hour before now on
        // today). The end hour stays in the synced settings for the PC, which fits its rows to it.
        ChoiceRow(
            title = stringResource(R.string.hours_from),
            value = Format.hourLabel(settings.hoursFrom),
            options = (0..22).toList(),
            optionLabel = { Format.hourLabel(it) },
            onChoose = { h -> vm.updateSettings { it.copy(hoursFrom = h, hoursTo = maxOf(it.hoursTo, h + 1)) } },
            icon = Icons.Outlined.WbTwilight,
            selected = settings.hoursFrom,
        )
        ChoiceRow(
            title = stringResource(R.string.date_format),
            value = settings.dateFormat,
            options = DisplayFormat.DATE_FORMATS,
            optionLabel = { it },
            onChoose = { f -> vm.updateSettings { it.copy(dateFormat = f) } },
            icon = Icons.Outlined.Event,
            selected = settings.dateFormat,
        )
        Tile {
            // Led by an icon as the rows above it, so the names line up.
            Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Schedule, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.time_format), style = MaterialTheme.typography.titleMedium)
            }
            ConnectedChoice(
                options = DisplayFormat.TIME_FORMATS,
                selected = settings.timeFormat,
                optionLabel = { stringResource(if (it == "12h") R.string.time_12h else R.string.time_24h) },
                onChoose = { f -> vm.updateSettings { it.copy(timeFormat = f) } },
            )
        }
    }

    // "Tijdregistratie": its own heading in the display section, as on the PC.
    SectionTitle(stringResource(R.string.time_tracking))
    TileGroup {
        SwitchRow(title = stringResource(R.string.show_notion_link), checked = settings.showNotionLink, onChange = { v -> vm.updateSettings { it.copy(showNotionLink = v) } })
        SwitchRow(title = stringResource(R.string.show_archive_action), checked = settings.showArchiveAction, onChange = { v -> vm.updateSettings { it.copy(showArchiveAction = v) } })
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

private fun themeLabel(t: String) = when (t) {
    "light" -> R.string.theme_light
    "dark" -> R.string.theme_dark
    else -> R.string.theme_system
}

/** Meldingen: events follow Google's reminders; tasks at planning and deadline; long timers. */
@Composable
private fun NotifySection(n: NotifySettings, vm: PlannerViewModel, birthdaysShown: Boolean) {
    val context = LocalContext.current
    fun set(t: (NotifySettings) -> NotifySettings) = vm.updateSettings { it.copy(notify = t(it.notify)) }
    val notificationsOff = !NotificationManagerCompat.from(context).areNotificationsEnabled()
    val alarmsOff = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !vm.exactAlarmsAllowed()
    if (notificationsOff) {
        WarningTile(stringResource(R.string.notifications_off), stringResource(R.string.notifications_off_help)) {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    }
    if (alarmsOff) {
        WarningTile(stringResource(R.string.exact_alarms_off), stringResource(R.string.exact_alarms_help)) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
        }
    }
    // Order (Wim, 2026-12-05): Afspraken, Verjaardagen, Taken, Timer.
    SectionTitle(stringResource(R.string.events))
    MainSwitchRow(title = stringResource(R.string.notify_events), checked = n.events, onChange = { v -> set { it.copy(events = v) } }, subtitle = stringResource(R.string.notify_events_help))
    Spacer(Modifier.size(8.dp))
    TileGroup {
        SettingRow(title = stringResource(R.string.notify_google_link), icon = Icons.AutoMirrored.Outlined.OpenInNew, onClick = {
            context.openWeb("https://calendar.google.com/calendar/r/settings")
        })
    }
    // Google's birthdays: Planner's own setting, only while a birthdays calendar is shown (Wim, 2026-12-05).
    if (birthdaysShown) {
        SectionTitle(stringResource(R.string.calendar_birthdays))
        TileGroup {
            SwitchRow(title = stringResource(R.string.notify_birthdays), checked = n.birthdays, onChange = { v -> set { it.copy(birthdays = v) } })
            if (n.birthdays) {
                n.birthdayAlerts.forEachIndexed { i, a ->
                    BirthdayAlertRow(
                        alert = a,
                        canRemove = n.birthdayAlerts.size > 1,
                        onChange = { b -> set { it.copy(birthdayAlerts = NotifySettings.cleanAlerts(it.birthdayAlerts.mapIndexed { j, x -> if (j == i) b else x })) } },
                        onRemove = { set { it.copy(birthdayAlerts = it.birthdayAlerts.filterIndexed { j, _ -> j != i }) } },
                    )
                }
                if (n.birthdayAlerts.size < NotifySettings.BIRTHDAY_MAX) {
                    SettingRow(title = stringResource(R.string.birthday_add), icon = Icons.Outlined.Add, onClick = {
                        set { it.copy(birthdayAlerts = it.birthdayAlerts + NotifySettings.nextAlert(it.birthdayAlerts)) }
                    })
                }
            }
        }
        Spacer(Modifier.size(8.dp))
    }
    SectionTitle(stringResource(R.string.tasks))
    TileGroup {
        SwitchRow(title = stringResource(R.string.notify_planning), checked = n.taskPlanning, onChange = { v -> set { it.copy(taskPlanning = v) } })
        SwitchRow(title = stringResource(R.string.notify_deadline), checked = n.taskDeadline, onChange = { v -> set { it.copy(taskDeadline = v) } })
        ChoiceRow(
            title = stringResource(R.string.notify_lead),
            value = leadLabel(n.lead),
            options = NotifySettings.LEADS,
            optionLabel = { leadLabel(it) },
            onChoose = { v -> set { it.copy(lead = v) } },
            selected = n.lead,
        )
        var pickAllDay by rememberSaveable { mutableStateOf(false) }
        SettingRow(title = stringResource(R.string.notify_all_day_at), subtitle = Format.minuteLabel(n.allDayMinute), onClick = { pickAllDay = true })
        if (pickAllDay) {
            TimePickerDialogFor(stringResource(R.string.notify_all_day_at), n.allDayMinute, { m -> set { it.copy(allDayTime = Format.minuteText(m)) } }, onDismiss = { pickAllDay = false })
        }
    }
    SectionTitle(stringResource(R.string.kind_timer))
    TileGroup {
        ChoiceRow(
            title = stringResource(R.string.notify_long_running),
            value = longLabel(n.longRunningHours),
            options = NotifySettings.LONG_RUNNING,
            optionLabel = { longLabel(it) },
            onChoose = { v -> set { it.copy(longRunningHours = v) } },
            selected = n.longRunningHours,
        )
    }
}

/**
 * One birthday notification as one row, "1 dag ervoor om 09:00": a tap picks the day from a menu,
 * then the time.
 */
@Composable
private fun BirthdayAlertRow(alert: BirthdayAlert, canRemove: Boolean, onChange: (BirthdayAlert) -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var pickDays by rememberSaveable { mutableStateOf<Int?>(null) }
    Box {
        SettingRow(
            title = stringResource(R.string.birthday_alert, birthdayDaysLabel(alert.days), Format.minuteLabel(alert.minute)),
            icon = Icons.Outlined.Notifications,
            onClick = { menu = true },
        ) {
            if (canRemove) {
                IconButton(onClick = onRemove) { Icon(Icons.Outlined.Delete, stringResource(R.string.birthday_remove)) }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, offset = androidx.compose.ui.unit.DpOffset(16.dp, 0.dp)) {
            NotifySettings.BIRTHDAY_DAYS.forEach { d ->
                DropdownMenuItem(text = { Text(birthdayDaysLabel(d)) }, onClick = {
                    menu = false
                    pickDays = d
                })
            }
        }
    }
    pickDays?.let { d ->
        TimePickerDialogFor(birthdayDaysLabel(d), alert.minute, { m -> onChange(BirthdayAlert(d, Format.minuteText(m))) }, onDismiss = { pickDays = null })
    }
}

@Composable
private fun birthdayDaysLabel(days: Int): String = when (days) {
    0 -> stringResource(R.string.birthday_on_the_day)
    1 -> stringResource(R.string.birthday_day_before)
    7 -> stringResource(R.string.birthday_week_before)
    else -> stringResource(R.string.birthday_days_before, days)
}

/** Something on the phone keeps notifications from working: what, and a tap to put it right. */
@Composable
private fun WarningTile(title: String, text: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .clip(AppShapes.Tiles)
            .background(scheme.errorContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.WarningAmber, null, tint = scheme.onErrorContainer)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onErrorContainer)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onErrorContainer)
        }
    }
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
 * with only Uitloggen; then per service every connected account with Loskoppelen (after a yes/no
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
    val extraGoogle = { context.openWeb(vm.signInUrl(Service.GOOGLE, extra = true)) }
    val problem by vm.accountsProblem.collectAsState()
    val gtt by vm.gtaskTimes.collectAsState()
    val settings by vm.settings.collectAsState()
    val googleAccounts = lists[Service.GOOGLE].orEmpty()
    // Google Tasks times sits under the Google account it reads (often an extra one).
    val gttAt = if (signedIn) GtaskTimes.gttHost(googleAccounts, settings.projects.flatMap { it.sources }.filterIsInstance<GoogleTasksSource>(), gtt) else null
    val gttUnder: @Composable () -> Unit = { GtaskTimesSetting(vm, googleAccounts) }

    TileGroup {
        AccountTile(
            place = Place.GOOGLE,
            name = main.label ?: Format.service(res, Service.GOOGLE),
            status = when (main.status) {
                AccountStatus.CONNECTED -> stringResource(R.string.account_main)
                AccountStatus.EXPIRED -> stringResource(R.string.account_expired)
                AccountStatus.DISCONNECTED -> stringResource(R.string.account_disconnected)
            },
            error = main.status == AccountStatus.EXPIRED,
        ) {
            when (main.status) {
                AccountStatus.CONNECTED -> TextButton(onClick = { signOut = true }) { Text(stringResource(R.string.action_sign_out)) }
                AccountStatus.EXPIRED -> TextButton(onClick = { onSignIn(Service.GOOGLE) }) { Text(stringResource(R.string.action_sign_in_again)) }
                AccountStatus.DISCONNECTED -> TextButton(onClick = { onSignIn(Service.GOOGLE) }) { Text(stringResource(R.string.action_connect)) }
            }
        }
    }
    if (!signedIn) {
        Text(stringResource(R.string.account_needs_google), Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (gttAt == Accounts.MAIN) gttUnder()
    // The other accounts come from the Planner server: say so when fetching them failed, rather than
    // showing them as gone without a reason.
    if (signedIn) {
        problem?.let { p ->
            Text(
                stringResource(R.string.accounts_sync_failed, to.wim.planner.data.repo.PlannerRepository.syncReason(p)),
                Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    for (service in listOf(Service.GOOGLE, Service.NOTION, Service.CLICKUP, Service.TOGGL)) {
        SectionTitle(Format.service(res, service))
        val list = lists[service].orEmpty().filter { it.acct != Accounts.MAIN }
        val accountTile: @Composable (AccountInfo) -> Unit = { a ->
            val again = when (service) {
                Service.GOOGLE -> extraGoogle
                Service.TOGGL -> ({ addToggl = true })
                else -> ({ onSignIn(service) })
            }
            AccountTile(
                place = servicePlace(service),
                name = a.label ?: Format.service(res, service),
                status = stringResource(if (a.status == AccountStatus.EXPIRED) R.string.account_expired else R.string.account_connected),
                error = a.status == AccountStatus.EXPIRED,
            ) {
                when {
                    a.status == AccountStatus.EXPIRED -> TextButton(onClick = again) { Text(stringResource(R.string.action_sign_in_again)) }
                    // As Time Tracker: Notion's own page picker again, to share more (or fewer) pages with Planner.
                    service == Service.NOTION -> TextButton(onClick = again) { Text(stringResource(R.string.action_choose_pages)) }
                }
                TextButton(onClick = { unlink = service to a }) { Text(stringResource(R.string.action_disconnect)) }
            }
        }
        val addRow: @Composable () -> Unit = {
            SettingRow(
                title = stringResource(R.string.account_add),
                icon = Icons.Outlined.Add,
                enabled = signedIn,
                onClick = {
                    when (service) {
                        Service.GOOGLE -> extraGoogle()
                        Service.TOGGL -> addToggl = true
                        else -> onSignIn(service)
                    }
                },
            )
        }
        // Google Tasks times sits right under its account, so that account closes a group of its own.
        val cut = if (service == Service.GOOGLE) list.indexOfFirst { it.acct == gttAt } else -1
        if (cut >= 0) {
            TileGroup { list.take(cut + 1).forEach { accountTile(it) } }
            gttUnder()
            Spacer(Modifier.height(12.dp))
        }
        TileGroup {
            list.drop(cut + 1).forEach { accountTile(it) }
            addRow()
        }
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
        primary = PanelAction(stringResource(R.string.action_connect), enabled = key.isNotBlank(), busy = busy) {
            busy = true
            scope.launch {
                error = togglError(vm.repo.connectToggl(key))
                busy = false
                if (error == null) onDismiss()
            }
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
 * away until opened, also while connected, as on Windows.
 */
@Composable
private fun GtaskTimesSetting(vm: PlannerViewModel, googleAccounts: List<AccountInfo>) {
    val state by vm.gtaskTimes.collectAsState()
    val connected = state?.connected == true
    var expanded by rememberSaveable { mutableStateOf(false) }
    var connect by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<GttError?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.loadGtaskTimes(force = true) }

    Spacer(Modifier.height(12.dp))
    TileGroup {
        SettingRow(title = stringResource(R.string.gtt_title), onClick = { expanded = !expanded }) {
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
        }
    }
    if (!expanded) return
    Column(Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        TileGroup {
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
        }
    } else {
        TextButton(
            onClick = { connect = true },
            enabled = st != null && !busy,
            modifier = Modifier.padding(horizontal = 24.dp),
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
        primary = PanelAction(stringResource(R.string.action_connect), enabled = email.isNotBlank() && token.isNotBlank(), busy = busy) {
            busy = true
            error = null
            scope.launch {
                error = vm.connectGtaskTimes(email, token, hints.lists)
                busy = false
                if (error == null) onDismiss()
            }
        },
    ) {
        Text(stringResource(R.string.gtt_warning), style = MaterialTheme.typography.bodyMedium)
        Text("1. " + stringResource(R.string.gtt_step1), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { context.openWeb(GtaskTimes.EMBEDDED_SETUP) },
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(GtaskTimes.EMBEDDED_SETUP.removePrefix("https://"))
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

/** The service's icon on the Accounts page, as the main Google account's. */
private fun servicePlace(service: Service): Place = when (service) {
    Service.GOOGLE -> Place.GOOGLE
    Service.NOTION -> Place.NOTION
    Service.CLICKUP -> Place.CLICKUP
    Service.TOGGL -> Place.TOGGL
}

/**
 * An account on the Accounts page, the main Google account and every other one alike: the service's
 * icon, the name on a line of its own (an e-mail address needs the width) over its [status], and
 * the [actions] under them on the right.
 */
@Composable
private fun AccountTile(place: Place, name: String, status: String, error: Boolean, actions: @Composable RowScope.() -> Unit) {
    Tile(padding = PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Full size here: it leads the tile as the icons of the other settings tiles do.
            PlaceIcon(place, glyph = 24.dp)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, content = actions)
    }
}
