package to.wim.planner.ui.settings

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import to.wim.planner.BuildConfig
import to.wim.planner.R
import to.wim.planner.data.api.GtaskTimesException
import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.AccountGroups
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.BirthdayAlert
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarOrder
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.ClaudeConnector
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.DeviceCalendars
import to.wim.planner.data.model.DisplayFormat
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.ListReorder
import to.wim.planner.data.model.NotifySettings
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.SharedCalendars
import to.wim.planner.data.repo.Notice
import to.wim.planner.data.repo.TogglConnect
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.CheckSwitch
import to.wim.planner.ui.components.ChoiceRow
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.IconPicker
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.LocalPageScrollArea
import to.wim.planner.ui.components.LocalTileColor
import to.wim.planner.ui.components.MainSwitchRow
import to.wim.planner.ui.components.OptionsMenu
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.TimePickerDialogFor
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.routines.usedIcons
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.ui.theme.Motion
import to.wim.planner.ui.theme.rememberReducedMotion
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.watch.CompactIcons
import java.time.LocalDate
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
    /** The calendars with an out of office or working location among the loaded events ([DayLabels.typeCalendars]). */
    statusCals: Set<String> = emptySet(),
    /** The page to open on (the Routines tab's setup opens Routines). */
    start: SettingsPage? = null,
) {
    val accountLists by vm.accountLists.collectAsState()
    val context = LocalContext.current
    val view by vm.view.collectAsState()
    val routineCount = vm.routines.collectAsState().value.list.size
    var editing by rememberKept { mutableStateOf<Project?>(null) }
    var colorFor by rememberSaveable { mutableStateOf<String?>(null) }
    val connected = { svc: Service -> accounts[svc]?.status == AccountStatus.CONNECTED }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(vm.repo.exportSettings().toByteArray()) } }
            .onFailure { vm.emit(Notice.WriteFailed(null, false, it.message)) }
    }
    var importing by remember { mutableStateOf<String?>(null) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        // Importing replaces every setting on every device: asked first, as on the PC.
        if (text == null) vm.emit(Notice.ImportFailed) else importing = text
    }
    importing?.let { text ->
        ConfirmDialog(
            title = stringResource(R.string.import_confirm_title),
            text = stringResource(R.string.import_confirm_body),
            confirm = stringResource(R.string.action_import),
            onConfirm = {
                importing = null
                vm.emit(if (vm.repo.importSettings(text)) Notice.SettingsImported else Notice.ImportFailed)
            },
            onDismiss = { importing = null },
        )
    }

    var page by rememberSaveable { mutableStateOf(start) }
    // The calendar whose own page is open (SettingsPage.CALENDAR).
    var calPage by rememberSaveable { mutableStateOf<String?>(null) }
    // A Google account's own page inside Accounts (Google Tasks, advanced): its acct.
    var googleAcct by rememberSaveable { mutableStateOf<String?>(null) }
    // The project whose own page or part (Tijdsloten, Takenbronnen, Tijdregistratie) is open, and the
    // page a part was opened from: the project's page or the Kalender, Taken or Tijd page.
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    var partFrom by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val project = settings.projects.firstOrNull { it.id == projectId }
    val projectPages = setOf(SettingsPage.PROJECT, SettingsPage.PROJECT_SLOTS, SettingsPage.PROJECT_SOURCES, SettingsPage.PROJECT_TIME, SettingsPage.PROJECT_NOTES, SettingsPage.PROJECT_ROUTINES)
    val openPart = { p: Project, part: SettingsPage, from: SettingsPage -> projectId = p.id; partFrom = from; page = part }
    var deleteProject by rememberSaveable { mutableStateOf(false) }
    val openAccount = accountLists[Service.GOOGLE].orEmpty().firstOrNull { it.acct == googleAcct }.takeIf { page == SettingsPage.ACCOUNTS }
    val reduced = rememberReducedMotion()
    FullScreenDialog(
        title = openAccount?.let { it.label ?: accounts[Service.GOOGLE]?.label ?: Format.service(LocalResources.current, Service.GOOGLE) } ?: stringResource(
            when (page) {
                SettingsPage.ACCOUNTS -> R.string.settings_accounts
                SettingsPage.CALENDARS -> R.string.settings_calendars
                SettingsPage.CALENDAR_VIEW -> R.string.calendar_view
                SettingsPage.SLOTS -> R.string.slots_section
                SettingsPage.NOTES -> R.string.notes_title
                SettingsPage.PROJECTS -> R.string.settings_projects
                SettingsPage.SOURCES -> R.string.sources
                SettingsPage.TIME -> R.string.time_tracking
                SettingsPage.ROUTINES -> R.string.main_routines
                SettingsPage.HEALTH -> R.string.hc_source
                SettingsPage.NOTIFICATIONS -> R.string.settings_notifications
                SettingsPage.DISPLAY -> R.string.settings_display
                SettingsPage.CLAUDE -> R.string.claude_title
                SettingsPage.CALENDAR -> R.string.settings_calendars
                SettingsPage.ORDER, SettingsPage.PROJECT_ORDER, SettingsPage.ROUTINE_ORDER -> R.string.settings_order
                SettingsPage.PROJECT -> R.string.settings_projects
                SettingsPage.PROJECT_SLOTS -> R.string.slots_section
                SettingsPage.PROJECT_SOURCES -> R.string.sources
                SettingsPage.PROJECT_TIME -> R.string.time_tracking
                SettingsPage.PROJECT_NOTES -> R.string.notes_title
                SettingsPage.PROJECT_ROUTINES -> R.string.main_routines
                null -> R.string.settings
            },
        ).let { title ->
            when {
                page == SettingsPage.CALENDAR && openAccount == null -> calendars.firstOrNull { it.id == calPage }?.name ?: title
                page == SettingsPage.PROJECT -> project?.name?.ifBlank { null } ?: title
                else -> title
            }
        },
        // Volgorde ends with Klaar, back on its page (Agenda's, Projecten or Routines; Wim, 2026-12-12 and 2026-12-14).
        confirm = if (page in ORDER_PAGES) stringResource(R.string.action_done) else null,
        // Back on an account's page returns to Accounts, on a page to the list of pages; on the list it closes Settings.
        onDismiss = {
            when {
                openAccount != null -> googleAcct = null
                page == SettingsPage.CALENDAR || page == SettingsPage.ORDER -> page = SettingsPage.CALENDARS
                page == SettingsPage.PROJECT_ORDER -> page = SettingsPage.PROJECTS
                page == SettingsPage.ROUTINE_ORDER -> page = SettingsPage.ROUTINES
                page == SettingsPage.HEALTH -> page = SettingsPage.ROUTINES
                page == SettingsPage.PROJECT -> page = SettingsPage.PROJECTS
                page in projectPages -> page = partFrom ?: SettingsPage.PROJECTS
                page != null -> page = null
                else -> onDismiss()
            }
        },
        onConfirm = {
            page = when (page) {
                SettingsPage.ORDER -> SettingsPage.CALENDARS
                SettingsPage.PROJECT_ORDER -> SettingsPage.PROJECTS
                SettingsPage.ROUTINE_ORDER -> SettingsPage.ROUTINES
                else -> page
            }
        },
        actions = {
            // Volgorde opens the order of every account's calendars (Wim, 2026-12-12), of the projects
            // or of the routines and their categories (Wim, 2026-12-14): one page for all three.
            val orderPage = when {
                page == SettingsPage.CALENDARS && openAccount == null && calendars.isNotEmpty() -> SettingsPage.ORDER
                page == SettingsPage.PROJECTS && settings.projects.size > 1 -> SettingsPage.PROJECT_ORDER
                page == SettingsPage.ROUTINES && settings.routines?.ready == true && routineCount > 1 -> SettingsPage.ROUTINE_ORDER
                else -> null
            }
            if (orderPage != null) {
                TextButton(onClick = { page = orderPage }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.SwapVert, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.settings_order))
                }
            }
        },
        large = true,
        back = true,
        pageKey = page to (openAccount?.acct ?: calPage.takeIf { page == SettingsPage.CALENDAR } ?: projectId.takeIf { page in projectPages }),
        onDelete = if (page == SettingsPage.PROJECT && project != null) ({ deleteProject = true }) else null,
    ) {
        val slidePx = with(LocalDensity.current) { Motion.SharedAxisSlide.roundToPx() }
        val depth = { k: Pair<SettingsPage?, String?> ->
            when {
                k.first == null -> 0
                k.first in projectPages && k.first != SettingsPage.PROJECT -> if (partFrom == SettingsPage.PROJECT) 3 else 2
                k.second == null && k.first != SettingsPage.CALENDAR && k.first !in ORDER_PAGES && k.first != SettingsPage.HEALTH -> 1
                else -> 2
            }
        }
        AnimatedContent(
            targetState = page to (openAccount?.acct ?: calPage.takeIf { page == SettingsPage.CALENDAR } ?: projectId.takeIf { page in projectPages }),
            transitionSpec = {
                // Forward into a page, back to the list (Material 3 "forward and backward").
                if (reduced) Motion.fadeOnly() else Motion.sharedAxisX(forward = depth(targetState) > depth(initialState), slidePx = slidePx)
            },
            label = "settingsPage",
        ) { (shown, acct) ->
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                val sub = SettingsOverview.sub(shown, acct)
                if (acct != null && sub == SettingsOverview.Sub.CALENDAR) {
                    CalendarPage(vm, settings, calendars, acct, acct in statusCals, onColor = { colorFor = it })
                    return@Column
                }
                if (acct != null && sub == SettingsOverview.Sub.GOOGLE_ACCOUNT) {
                    GoogleAccountPage(vm, acct, accountLists[Service.GOOGLE].orEmpty(), accounts[Service.GOOGLE]?.label)
                    return@Column
                }
                when (shown) {
                    null -> SettingsHub(
                        settings = settings,
                        calendars = calendars,
                        accounts = accounts,
                        accountLists = accountLists,
                        onOpen = { googleAcct = null; page = it },
                        onExport = { export.launch("planner-settings.json") },
                        onImport = { import.launch(arrayOf("application/json", "text/plain")) },
                    )
                    SettingsPage.ACCOUNTS -> AccountsSection(vm, accounts, accountLists, onSignIn, onOpenGoogle = { googleAcct = it })
                    SettingsPage.CALENDARS -> CalendarsPage(vm, settings, calendars, accountLists[Service.GOOGLE].orEmpty(), statusCals, onOpen = { calPage = it; page = SettingsPage.CALENDAR })
                    SettingsPage.CALENDAR_VIEW -> CalendarViewPage(vm, settings)
                    SettingsPage.SLOTS -> ProjectList(settings, SettingsPage.PROJECT_SLOTS, calendars) { openPart(it, SettingsPage.PROJECT_SLOTS, SettingsPage.SLOTS) }
                    SettingsPage.NOTES -> ProjectList(settings, SettingsPage.PROJECT_NOTES, calendars) { openPart(it, SettingsPage.PROJECT_NOTES, SettingsPage.NOTES) }
                    SettingsPage.SOURCES -> ProjectList(settings, SettingsPage.PROJECT_SOURCES, calendars) { openPart(it, SettingsPage.PROJECT_SOURCES, SettingsPage.SOURCES) }
                    SettingsPage.TIME -> TimePage(vm, settings, calendars) { openPart(it, SettingsPage.PROJECT_TIME, SettingsPage.TIME) }
                    SettingsPage.PROJECT -> project?.let { p -> ProjectPage(vm, p, calendars) { part -> openPart(p, part, SettingsPage.PROJECT) } }
                    SettingsPage.PROJECT_SLOTS -> project?.let { p ->
                        ProjectHeading(p)
                        SlotFields(p.slotCal, p.slotFree, vm, onCal = { c -> vm.updateProject(p.id) { it.copy(slotCal = c) } }, onFree = { f -> vm.updateProject(p.id) { it.copy(slotFree = f) } })
                    }
                    SettingsPage.PROJECT_SOURCES -> project?.let { p ->
                        ProjectHeading(p)
                        SourcesEditor(p.sources, vm, connected(Service.NOTION), connected(Service.CLICKUP), connected(Service.GOOGLE), projectColor = p.color) { list -> vm.updateProject(p.id) { it.copy(sources = list) } }
                    }
                    SettingsPage.PROJECT_TIME -> project?.let { p ->
                        ProjectHeading(p)
                        TimeEditor(p, vm, connected(Service.NOTION), connected(Service.GOOGLE), connected(Service.TOGGL)) { np -> vm.updateProject(p.id) { it.copy(time = np.time, toggl = np.toggl) } }
                        // The weekly goal belongs to the hours a project records: only with time tracking set up.
                        if (to.wim.planner.data.model.WeekGoal.has(p.copy(weekGoal = 1.0))) WeekGoalField(vm, p)
                    }
                    SettingsPage.PROJECT_ROUTINES -> project?.let { p ->
                        ProjectHeading(p)
                        ProjectRoutines(vm, settings, p)
                    }
                    SettingsPage.PROJECT_NOTES -> project?.let { p ->
                        ProjectHeading(p)
                        // An event of this project links a note from this database or makes a new one.
                        NotesEditor(p.notes, vm, connected(Service.NOTION)) { n -> vm.updateProject(p.id) { it.copy(notes = n) } }
                    }
                    SettingsPage.CALENDAR -> Unit
                    SettingsPage.ORDER -> OrderPage(vm, settings, calendars, accountLists[Service.GOOGLE].orEmpty(), statusCals)
                    SettingsPage.PROJECT_ORDER -> ProjectsOrderPage(vm, settings)
                    SettingsPage.ROUTINE_ORDER -> RoutinesOrderPage(vm, settings)
                    SettingsPage.PROJECTS -> ProjectsPage(vm, settings, onOpen = { projectId = it.id; page = SettingsPage.PROJECT }, onAdd = { editing = it })
                    SettingsPage.ROUTINES -> to.wim.planner.ui.routines.RoutinesSettingsPage(vm, settings, onSignIn, onOpenHealth = { page = SettingsPage.HEALTH })
                    SettingsPage.HEALTH -> to.wim.planner.ui.routines.HealthSettingsPage(vm)
                    SettingsPage.NOTIFICATIONS -> NotifySection(settings, calendars, vm)
                    SettingsPage.DISPLAY -> DisplayPage(vm, settings, view.dynamicColor)
                    SettingsPage.CLAUDE -> ClaudePage()
                }
            }
        }
    }

    if (deleteProject && project != null) {
        ConfirmDialog(stringResource(R.string.project_delete_title), project.name, stringResource(R.string.action_delete), onConfirm = {
            deleteProject = false
            page = SettingsPage.PROJECTS
            vm.updateSettings { s -> s.copy(projects = s.projects.filter { it.id != project.id }) }
        }, onDismiss = { deleteProject = false }, destructive = true)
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
    val notify = SettingsOverview.notifyParts(settings.notify, routines = settings.routines?.ready == true).map {
        stringResource(
            when (it) {
                SettingsOverview.NotifyPart.EVENTS -> R.string.events
                SettingsOverview.NotifyPart.PLANNING -> R.string.planning
                SettingsOverview.NotifyPart.DEADLINE -> R.string.field_deadline
                SettingsOverview.NotifyPart.ROUTINES -> R.string.main_routines
            },
        )
    }
    val theme = stringResource(themeLabel(settings.theme.takeIf { it == "light" || it == "dark" } ?: "system"))
    val language = AppLanguage.NAMES[AppLanguage.normalize(settings.lang)]
    val sourceCount = SettingsOverview.sourceCount(settings.projects)
    val timeServices = SettingsOverview.timeServices(settings.projects)
    // Grouped like the main tabs, after Accounts and Projecten (Wim, 2026-12-14); a project stays one page.
    TileGroup {
        SettingRow(
            title = stringResource(R.string.settings_accounts),
            subtitle = if (connected.isEmpty()) stringResource(R.string.account_disconnected) else connected.joinToString(", ") { Format.service(res, it) },
            icon = Icons.Outlined.Person,
            onClick = { onOpen(SettingsPage.ACCOUNTS) },
        )
    }
    // A group with one page gets space, not a heading of almost the same name (as on the PC, audit 2026-12-14);
    // after Kalender the lists in the app's order: Taken, Routines, Tijd (Wim, 2026-12-15).
    Spacer(Modifier.size(16.dp))
    TileGroup {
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
    }
    SectionTitle(stringResource(R.string.main_calendar))
    TileGroup {
        SettingRow(
            title = stringResource(R.string.settings_calendars),
            subtitle = if (all == 0) null else stringResource(R.string.settings_calendars_summary, shown, all),
            icon = Icons.Outlined.CalendarMonth,
            onClick = { onOpen(SettingsPage.CALENDARS) },
        )
        SettingRow(
            title = stringResource(R.string.calendar_view),
            subtitle = stringResource(viewName(settings.view)) + " \u00b7 " + java.time.DayOfWeek.of(settings.weekStart).getDisplayName(java.time.format.TextStyle.FULL, LocalConfiguration.current.locales[0]),
            icon = Icons.Outlined.CalendarViewWeek,
            onClick = { onOpen(SettingsPage.CALENDAR_VIEW) },
        )
        SettingRow(
            title = stringResource(R.string.slots_section),
            subtitle = SettingsOverview.slotCalendarNames(settings.projects, calendars).joinToString(", ").ifEmpty { null },
            icon = Icons.Outlined.EventAvailable,
            onClick = { onOpen(SettingsPage.SLOTS) },
        )
        SettingRow(
            title = stringResource(R.string.notes_title),
            subtitle = SettingsOverview.notesNames(settings.projects).joinToString(", ").ifEmpty { null },
            icon = Icons.Outlined.Description,
            onClick = { onOpen(SettingsPage.NOTES) },
        )
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        SettingRow(
            title = stringResource(R.string.sources),
            subtitle = if (sourceCount == 0) null else pluralStringResource(R.plurals.settings_source_count, sourceCount, sourceCount),
            icon = Icons.AutoMirrored.Outlined.ListAlt,
            onClick = { onOpen(SettingsPage.SOURCES) },
        )
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        SettingRow(
            title = stringResource(R.string.main_routines),
            subtitle = stringResource(if (settings.routines?.ready == true) R.string.routine_connected else R.string.off),
            icon = Icons.Outlined.Repeat,
            onClick = { onOpen(SettingsPage.ROUTINES) },
        )
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        SettingRow(
            title = stringResource(R.string.time_tracking),
            subtitle = timeServices.joinToString(", ") { Format.service(res, it) }.ifEmpty { null },
            icon = Icons.Outlined.Timer,
            onClick = { onOpen(SettingsPage.TIME) },
        )
    }
    SectionTitle(stringResource(R.string.settings_general))
    TileGroup {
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
        SettingRow(
            title = stringResource(R.string.claude_title),
            icon = Icons.Outlined.SmartToy,
            onClick = { onOpen(SettingsPage.CLAUDE) },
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

/** Planner in Claude: the MCP server's address and how to add it to Claude (docs/mcp.md). */
@Composable
private fun ClaudePage() {
    val context = LocalContext.current
    val label = stringResource(R.string.claude_address)
    Column(Modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.claude_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = ClaudeConnector.MCP_URL,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = {
                IconButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, ClaudeConnector.MCP_URL))
                }) {
                    Icon(Icons.Outlined.ContentCopy, stringResource(R.string.claude_copy))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text("1. " + stringResource(R.string.claude_step1), style = MaterialTheme.typography.bodyMedium)
        Text("2. " + stringResource(R.string.claude_step2), style = MaterialTheme.typography.bodyMedium)
        Text("3. " + stringResource(R.string.claude_step3), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Calendars: which ones show, each opening its own page ([CalendarPage]), under its own Google
 * account (Wim, 2026-12-12), the compact ones too: in the user's order ([CalendarOrder]), the
 * ordinary calendars first, then the compact ones in the Compact order. The phone's own calendars
 * follow. The order of both is set on [OrderPage] (Volgorde in the top bar).
 */
@Composable
private fun CalendarsPage(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    calendars: List<CalendarInfo>,
    googleAccounts: List<AccountInfo>,
    statusCals: Set<String>,
    onOpen: (String) -> Unit,
) {
    val setOn = { id: String, on: Boolean -> vm.updateSettings { s -> s.copy(cal = s.cal + (id to (s.cal[id] ?: CalendarPref()).copy(on = on))) } }
    val colorOf = { c: CalendarInfo -> hexColor(settings.cal[c.id]?.color ?: c.color) }
    val rank = DayLabels.rank(settings)
    val compactLabel = stringResource(R.string.compact_section)

    @Composable
    fun role(c: CalendarInfo): String? = when {
        DeviceCalendars.isDevice(c.id) -> stringResource(R.string.device_calendar_label)
        SharedCalendars.busyOnly(c) -> stringResource(R.string.calendar_busy_only)
        !c.writable -> stringResource(R.string.calendar_read_only)
        else -> null
    }

    @Composable
    fun group(label: String?, list: List<CalendarInfo>) {
        if (list.isEmpty()) return
        val (compact, plain) = list.partition { DayLabels.compactOn(settings, it.id) }
        if (label != null) SectionTitle(label)
        TileGroup {
            (plain + compact.sortedBy { rank(it.id) }).forEach { c ->
                val isCompact = DayLabels.compactOn(settings, c.id)
                // A person's calendar shows the icons of its compact out of office and working location.
                val types = if (DayLabels.hasTypes(c, c.id in statusCals)) {
                    listOf(DayLabels.Kind.AWAY, DayLabels.Kind.LOCATION).filter { DayLabels.typeOn(settings, c.id, it) }
                } else {
                    emptyList()
                }
                CalendarRow(
                    title = c.name,
                    subtitle = listOfNotNull(compactLabel.takeIf { isCompact }, role(c)).joinToString(" · ").ifEmpty { null },
                    checked = settings.cal[c.id]?.on != false,
                    onCheck = { setOn(c.id, it) },
                    onOpen = { onOpen(c.id) },
                    leading = {
                        if (isCompact) {
                            Icon(CompactIcons.of(DayLabels.calIcon(settings, c.id)), null, Modifier.size(24.dp), tint = colorOf(c))
                        } else {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(colorOf(c), size = 20) }
                        }
                    },
                ) {
                    types.forEach { k ->
                        Icon(
                            entryIcon(settings, DayLabels.Entry(DayLabels.entryKey(c.id, k), c.id, k, c)),
                            stringResource(if (k == DayLabels.Kind.AWAY) R.string.kind_away else R.string.kind_location),
                            Modifier.padding(horizontal = 2.dp).size(18.dp),
                            tint = colorOf(c),
                        )
                    }
                }
            }
        }
    }
    if (calendars.isEmpty()) {
        Text(stringResource(R.string.calendars_none), Modifier.padding(horizontal = 32.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // A group per Google account, headed by its e-mail when there are several (the main account first).
    val ordered = CalendarOrder.sort(calendars, settings)
    val (phoneCals, googleCals) = ordered.partition { DeviceCalendars.isDevice(it.id) }
    if (googleAccounts.size <= 1) {
        group(null, googleCals)
    } else {
        AccountGroups.group(googleCals, googleAccounts.map { it.acct }) { it.acct }.forEach { (acct, list) ->
            group(googleAccounts.firstOrNull { it.acct == acct }?.label ?: Format.service(LocalResources.current, Service.GOOGLE), list)
        }
    }
    group(stringResource(R.string.device_calendar_label).takeIf { googleCals.isNotEmpty() }, phoneCals)
    Spacer(Modifier.size(16.dp))
    TileGroup { DeviceCalendarsSwitch(vm) }
}

/** Changes one project in the synced settings, right away (the pages that hold a part of each project). */
private fun PlannerViewModel.updateProject(id: String, change: (Project) -> Project) =
    updateSettings { s -> s.copy(projects = s.projects.map { if (it.id == id) change(it) else it }) }

/** The colour and name of the project whose part (Tijdsloten, Takenbronnen, Tijdregistratie) is open. */
@Composable
private fun ProjectHeading(p: Project) {
    Row(
        Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 8.dp).semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ColorDot(hexColor(p.color), size = 12)
        Text(p.name.ifBlank { stringResource(R.string.no_title) }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What a project has set in one part: the line under its row on the project's page and on Tijdsloten, Takenbronnen and Tijdregistratie. */
@Composable
private fun partSummary(p: Project, part: SettingsPage, calendars: List<CalendarInfo>): String {
    val res = LocalResources.current
    return when (part) {
        SettingsPage.PROJECT_SLOTS -> to.wim.planner.data.model.SlotCalendar.of(p, calendars)?.let { id ->
            (calendars.firstOrNull { it.id == id }?.name ?: id) + " \u00b7 " + stringResource(if (p.slotFree) R.string.availability_free else R.string.availability_busy)
        } ?: stringResource(R.string.none)
        SettingsPage.PROJECT_SOURCES -> p.sources.joinToString(", ") { it.title }.ifEmpty { stringResource(R.string.none) }
        SettingsPage.PROJECT_ROUTINES -> p.routineCats.orEmpty().joinToString(", ") { it.ifEmpty { res.getString(R.string.routine_no_category) } }.ifEmpty { stringResource(R.string.none) }
        SettingsPage.PROJECT_NOTES -> p.notes?.let { n -> n.dbTitle.ifBlank { null } ?: n.db } ?: stringResource(R.string.none)
        else -> {
            val place = p.time?.let { t -> listOf(Format.service(res, Service.NOTION), t.dbTitle.orEmpty()).filter { it.isNotBlank() }.joinToString(" \u00b7 ") }
                ?: p.toggl?.let { Format.service(res, Service.TOGGL) }
            // The weekly goal too, while the project records time.
            val goal = p.weekGoal?.takeIf { place != null }?.let { stringResource(R.string.goal_value, to.wim.planner.data.model.WeekGoal.text(it).replace('.', ',')) }
            listOfNotNull(place, goal).joinToString(" \u00b7 ").ifEmpty { stringResource(R.string.none) }
        }
    }
}

/**
 * The routine categories project [p] holds (Wim, 2026-12-15): its routines take the project's
 * Projecttijd calendar, busy or free and colour, and show under the project. A category is in one
 * project at most: ticking it here takes it out of the other. Windows: Settings.jsx ProjectRoutines.
 */
@Composable
private fun ProjectRoutines(vm: PlannerViewModel, settings: PlannerSettings, p: Project) {
    if (settings.routines?.ready != true) {
        TileGroup { SettingRow(title = stringResource(R.string.off)) }
        return
    }
    val state by vm.routines.collectAsState()
    val owners = remember(settings.projects) { to.wim.planner.data.model.RoutineEvents.categoryProjects(settings.projects) }
    val names = remember(state.list, settings.routineCatOrder, p.routineCats) {
        (to.wim.planner.data.model.Routines.categories(state.list, to.wim.planner.data.model.RoutineOrder.of(settings)) + (if (state.list.any { it.category.isEmpty() }) listOf("") else emptyList()) + p.routineCats.orEmpty()).distinct()
    }
    TileGroup {
        names.forEach { c ->
            val other = owners[c]?.takeIf { it.id != p.id }
            // A category of another project says which: ticking it moves it here.
            CheckRow(
                title = c.ifEmpty { stringResource(R.string.routine_no_category) } + (other?.let { " \u00b7 ${it.name}" } ?: ""),
                checked = c in p.routineCats.orEmpty(),
                onChange = { on -> vm.setCategoryProject(c, if (on) p.id else null) },
            )
        }
    }
}

/**
 * A project's weekly goal in hours ([to.wim.planner.data.model.WeekGoal]): Tijd shows what is left
 * to do and to plan that week. Empty: no goal. Saved once typing pauses, as the project's name.
 */
@Composable
private fun WeekGoalField(vm: PlannerViewModel, p: Project) {
    val shown = { v: Double? -> to.wim.planner.data.model.WeekGoal.text(v).replace('.', ',') }
    var text by rememberSaveable(p.id) { mutableStateOf(shown(p.weekGoal)) }
    val parsed = to.wim.planner.data.model.WeekGoal.parse(text)
    LaunchedEffect(text) {
        if (parsed == p.weekGoal) return@LaunchedEffect
        // Something typed that is no number is not saved (and does not wipe the goal).
        if (parsed == null && text.isNotBlank()) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        vm.updateProject(p.id) { it.copy(weekGoal = parsed) }
    }
    // Leaving the page within that pause still saves what was typed.
    val pending = androidx.compose.runtime.rememberUpdatedState(if (parsed != p.weekGoal && (parsed != null || text.isBlank())) parsed to true else null to false)
    androidx.compose.runtime.DisposableEffect(p.id) {
        onDispose { pending.value.let { (goal, changed) -> if (changed) vm.updateProject(p.id) { it.copy(weekGoal = goal) } } }
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        Tile {
            OutlinedTextField(
                text, { text = it.take(6) },
                label = { Text(stringResource(R.string.goal_label)) },
                suffix = { Text(stringResource(R.string.goal_hours)) },
                singleLine = true,
                isError = text.isNotBlank() && parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Tijdsloten, Takenbronnen or Tijdregistratie: every project with what it has set there; a row opens
 * that part of the project, the same page as from the project's own page (Wim, 2026-12-14).
 */
@Composable
private fun ProjectList(settings: PlannerSettings, part: SettingsPage, calendars: List<CalendarInfo>, onOpen: (Project) -> Unit) {
    if (settings.projects.isEmpty()) {
        Text(stringResource(R.string.settings_no_projects), Modifier.padding(horizontal = 32.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    TileGroup {
        settings.projects.forEach { p ->
            SettingRow(
                title = p.name.ifBlank { stringResource(R.string.no_title) },
                subtitle = partSummary(p, part, calendars),
                onClick = { onOpen(p) },
                leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
            )
        }
    }
}

/** Tijdregistratie: what the Time screen shows, then the projects, each opening its own Tijdregistratie. */
@Composable
private fun TimePage(vm: PlannerViewModel, settings: PlannerSettings, calendars: List<CalendarInfo>, onOpen: (Project) -> Unit) {
    TileGroup {
        SwitchRow(title = stringResource(R.string.show_notion_link), checked = settings.showNotionLink, onChange = { v -> vm.updateSettings { it.copy(showNotionLink = v) } })
        SwitchRow(title = stringResource(R.string.show_archive_action), checked = settings.showArchiveAction, onChange = { v -> vm.updateSettings { it.copy(showArchiveAction = v) } })
    }
    SectionTitle(stringResource(R.string.settings_projects))
    ProjectList(settings, SettingsPage.PROJECT_TIME, calendars, onOpen)
}

/**
 * A project's own page: its name and colour, a row for each of Tijdsloten, Takenbronnen and
 * Tijdregistratie (each its own page, as from Kalender, Taken and Tijd), and its meeting notes.
 * Changes are saved right away, as on every settings page; delete is in the top bar.
 */
@Composable
private fun ProjectPage(vm: PlannerViewModel, p: Project, calendars: List<CalendarInfo>, onPart: (SettingsPage) -> Unit) {
    var name by rememberSaveable(p.id) { mutableStateOf(p.name) }
    var pickColor by rememberSaveable { mutableStateOf(false) }
    // The name is saved once typing pauses, not at every letter (each save reloads the projects).
    LaunchedEffect(name) {
        if (name.isBlank() || name.trim() == p.name) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        vm.updateProject(p.id) { it.copy(name = name.trim()) }
    }
    TileGroup {
        Tile { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true, isError = name.isBlank(), modifier = Modifier.fillMaxWidth()) }
        SettingRow(title = stringResource(R.string.color), onClick = { pickColor = true }) { ColorDot(hexColor(p.color), size = 24) }
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        SettingRow(title = stringResource(R.string.slots_section), subtitle = partSummary(p, SettingsPage.PROJECT_SLOTS, calendars), icon = Icons.Outlined.EventAvailable, onClick = { onPart(SettingsPage.PROJECT_SLOTS) })
        SettingRow(title = stringResource(R.string.sources), subtitle = partSummary(p, SettingsPage.PROJECT_SOURCES, calendars), icon = Icons.AutoMirrored.Outlined.ListAlt, onClick = { onPart(SettingsPage.PROJECT_SOURCES) })
        SettingRow(title = stringResource(R.string.main_routines), subtitle = partSummary(p, SettingsPage.PROJECT_ROUTINES, calendars), icon = Icons.Outlined.Repeat, onClick = { onPart(SettingsPage.PROJECT_ROUTINES) })
        SettingRow(title = stringResource(R.string.time_tracking), subtitle = partSummary(p, SettingsPage.PROJECT_TIME, calendars), icon = Icons.Outlined.Timer, onClick = { onPart(SettingsPage.PROJECT_TIME) })
        SettingRow(title = stringResource(R.string.notes_title), subtitle = partSummary(p, SettingsPage.PROJECT_NOTES, calendars), icon = Icons.Outlined.Description, onClick = { onPart(SettingsPage.PROJECT_NOTES) })
    }
    Spacer(Modifier.size(16.dp))
    // The same switch as on Meldingen (#176): this project's tasks and running timers.
    TileGroup {
        SwitchRow(title = stringResource(R.string.settings_notifications), checked = p.notify, onChange = { on -> vm.updateProject(p.id) { it.copy(notify = on) } })
        // Private mode (Wim, 2026-12-15): hidden while presenting, with the eye icon above the calendar.
        SwitchRow(title = stringResource(R.string.private_label), subtitle = stringResource(R.string.private_summary), checked = p.private, onChange = { on -> vm.updateProject(p.id) { it.copy(private = on) } })
    }
    if (pickColor) ColorPicker(p.color, onPick = { c -> c?.let { color -> vm.updateProject(p.id) { it.copy(color = color) } }; pickColor = false }, onDismiss = { pickColor = false }, allowDefault = false)
}

/** One row of [OrderPage]. */
private class OrderItem(val key: String, val title: String, val subtitle: String?, val leading: @Composable () -> Unit)

/**
 * Volgorde (Wim, 2026-12-12): one list over every account in two parts. Agenda's: the ordinary
 * calendars, in the order lists, the filter and calendar choices show them (`calOrder`). Compact:
 * the compact calendars and each calendar's compact out of office and working location, the order
 * of the day line's icons everywhere (`compactOrder`). Rows move by their handle or TalkBack's
 * up and down; Klaar in the top bar goes back. Windows: OrderEditor in Settings.jsx.
 */
@Composable
private fun OrderPage(vm: PlannerViewModel, settings: PlannerSettings, calendars: List<CalendarInfo>, googleAccounts: List<AccountInfo>, statusCals: Set<String>) {
    val colorOf = { c: CalendarInfo -> hexColor(settings.cal[c.id]?.color ?: c.color) }
    val several = googleAccounts.size > 1
    val phoneLabel = stringResource(R.string.device_calendar_label)
    val accountOf = { c: CalendarInfo ->
        when {
            DeviceCalendars.isDevice(c.id) -> phoneLabel
            several -> (googleAccounts.firstOrNull { it.acct == c.acct } ?: googleAccounts.firstOrNull())?.label
            else -> null
        }
    }
    val plain = CalendarOrder.sort(calendars, settings).filter { !DayLabels.compactOn(settings, it.id) }
    val entries = DayLabels.entries(settings, calendars, { settings.cal[it]?.on != false }, statusCals)
    val away = stringResource(R.string.kind_away)
    val location = stringResource(R.string.kind_location)
    if (plain.isNotEmpty()) {
        SectionTitle(stringResource(R.string.settings_calendars))
        OrderList(
            plain.map { c -> OrderItem(c.id, c.name, accountOf(c)) { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(colorOf(c), size = 20) } } },
        ) { from, to -> vm.updateSettings { s -> s.copy(calOrder = ListReorder.move(plain.map { it.id }, from, to)) } }
    }
    if (entries.isNotEmpty()) {
        SectionTitle(stringResource(R.string.compact_section))
        OrderList(
            entries.map { e ->
                val name = when (e.kind) {
                    DayLabels.Kind.CALENDAR -> e.cal.name
                    DayLabels.Kind.AWAY -> away
                    DayLabels.Kind.LOCATION -> location
                }
                // A type's row names its calendar; with several accounts every row names its account.
                val sub = listOfNotNull(e.cal.name.takeIf { e.kind != DayLabels.Kind.CALENDAR }, accountOf(e.cal)).joinToString(" · ").ifEmpty { null }
                OrderItem(e.key, name, sub) { Icon(entryIcon(settings, e), null, Modifier.size(24.dp), tint = colorOf(e.cal)) }
            },
        ) { from, to -> vm.updateSettings { s -> s.copy(compactOrder = ListReorder.move(entries.map { it.key }, from, to)) } }
        Text(
            stringResource(R.string.compact_order),
            Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Projecten › Volgorde (Wim, 2026-12-14): the order of the task list and every project choice, as the calendars' [OrderPage]. */
@Composable
private fun ProjectsOrderPage(vm: PlannerViewModel, settings: PlannerSettings) {
    OrderList(
        settings.projects.map { p ->
            OrderItem(p.id, p.name.ifBlank { stringResource(R.string.no_title) }, p.sources.joinToString(", ") { it.title }.ifEmpty { null }) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) }
            }
        },
    ) { from, to -> vm.updateSettings { s -> s.copy(projects = ListReorder.move(s.projects, from, to)) } }
}

/**
 * Routines › Volgorde (Wim, 2026-12-14), as the calendars' [OrderPage]: the categories (with two or
 * more), then the routines; grouped per category when the Routines tab is (Groeperen › Per
 * categorie), so a routine moves within its category. Paused routines are in it too. Windows:
 * Routines.jsx RoutinesOrder.
 */
@Composable
private fun RoutinesOrderPage(vm: PlannerViewModel, settings: PlannerSettings) {
    val state by vm.routines.collectAsState()
    val view by vm.view.collectAsState()
    val order = to.wim.planner.data.model.RoutineOrder.of(settings)
    val cats = to.wim.planner.data.model.Routines.categories(state.list, order)
    val groups = to.wim.planner.data.model.Routines.orderGroups(state.list, order, view.routinesByCategory)
    val noCategory = stringResource(R.string.routine_no_category)
    if (cats.size > 1) {
        SectionTitle(stringResource(R.string.routine_categories))
        OrderList(cats.map { OrderItem(it, it, null) { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(settings.routines?.cats?.get(it)?.color), size = 20) } } }) { from, to ->
            vm.updateSettings { s -> s.copy(routineCatOrder = ListReorder.move(cats, from, to)) }
        }
        Spacer(Modifier.size(16.dp))
    }
    groups.forEachIndexed { g, group ->
        // One list without the categories above it needs no heading.
        when {
            group.category != null -> SectionTitle(group.category.ifEmpty { noCategory })
            cats.size > 1 -> SectionTitle(stringResource(R.string.main_routines))
        }
        OrderList(
            group.routines.map { r ->
                OrderItem(r.id ?: r.name, r.name, r.category.takeIf { group.category == null && it.isNotEmpty() }) {
                    Icon(to.wim.planner.watch.RoutineIcons.of(r.icon), null, Modifier.size(24.dp), tint = to.wim.planner.ui.calendar.routineTint(r))
                }
            },
        ) { from, target -> vm.updateSettings { s -> s.copy(routineOrder = to.wim.planner.data.model.Routines.orderIds(to.wim.planner.data.model.Routines.moveInGroups(groups, g, from, target))) } }
        Spacer(Modifier.size(16.dp))
    }
}

/** The pages that set an order; each ends with Klaar. */
private val ORDER_PAGES = setOf(SettingsPage.ORDER, SettingsPage.PROJECT_ORDER, SettingsPage.ROUTINE_ORDER)

/** Rows that move by dragging their handle (as a slot's tasks), or with TalkBack's up and down. */
@Composable
private fun OrderList(items: List<OrderItem>, onMove: (Int, Int) -> Unit) {
    var dragging by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    // A row and the 2dp gap to the next one.
    val rowPx = with(LocalDensity.current) { (OrderRowHeight + 2.dp).toPx() }
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    val handleLabel = stringResource(R.string.drag_to_reorder)
    // The page this list is on: held near its top or bottom edge, a row scrolls it on, as Planning does
    // (audit A-6). The lifted row follows the finger in the window, plus what the page scrolled since.
    val page = LocalPageScrollArea.current
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val step = with(LocalDensity.current) { 12.dp.toPx() }
    // The finger in the window, where it started, and the page's scroll when the drag started.
    val finger = remember { FloatArray(3) }
    LaunchedEffect(dragging, page) {
        val area = page ?: return@LaunchedEffect
        while (dragging >= 0) {
            withFrameNanos { }
            val view = area.viewport?.takeIf { it.isAttached }?.boundsInWindow() ?: continue
            val by = ListReorder.edgeScroll(finger[0], view.top, view.bottom, edge, step)
            if (by != 0f) {
                area.state.scrollBy(by)
                offset = finger[0] - finger[1] + (area.state.value - finger[2])
            }
        }
    }
    val target = if (dragging >= 0) ListReorder.target(dragging, offset, rowPx, items.size) else -1
    TileGroup {
        val tile = LocalTileColor.current
        items.forEachIndexed { i, item ->
            key(item.key) {
                val lifted = dragging == i
                // The other rows step aside to show where the held row will land.
                val aside by animateFloatAsState(ListReorder.shift(i, dragging, target) * rowPx, label = "order-aside")
                val handle = remember { arrayOfNulls<LayoutCoordinates>(1) }
                ListItem(
                    headlineContent = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = item.subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    leadingContent = item.leading,
                    trailingContent = {
                        // The handle: a 48dp target at the row's end, as Material's reorderable lists.
                        Box(
                            Modifier.size(48.dp).onGloballyPositioned { handle[0] = it }.pointerInput(item.key, i, items.size) {
                                detectDragGestures(
                                    onDragStart = { at ->
                                        val y = handle[0]?.takeIf { it.isAttached }?.localToWindow(at)?.y ?: 0f
                                        finger[0] = y
                                        finger[1] = y
                                        finger[2] = page?.state?.value?.toFloat() ?: 0f
                                        dragging = i
                                        offset = 0f
                                    },
                                    onDragEnd = {
                                        val to = ListReorder.target(i, offset, rowPx, items.size)
                                        dragging = -1
                                        offset = 0f
                                        if (to != i) onMove(i, to)
                                    },
                                    onDragCancel = { dragging = -1; offset = 0f },
                                ) { change, amount ->
                                    change.consume()
                                    val at = handle[0]?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
                                    if (at != null && page != null) {
                                        finger[0] = at
                                        offset = finger[0] - finger[1] + (page.state.value - finger[2])
                                    } else {
                                        offset += amount.y
                                    }
                                }
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.DragIndicator, handleLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = if (lifted) MaterialTheme.colorScheme.surfaceContainerHighest else tile),
                    modifier = Modifier
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) offset else aside }
                        .fillMaxWidth()
                        .height(OrderRowHeight)
                        .semantics {
                            customActions = listOfNotNull(
                                CustomAccessibilityAction(up) { onMove(i, i - 1); true }.takeIf { i > 0 },
                                CustomAccessibilityAction(down) { onMove(i, i + 1); true }.takeIf { i < items.size - 1 },
                            )
                        },
                )
            }
        }
    }
}

/** The height of a row of [OrderList] (two lines). */
private val OrderRowHeight = 72.dp

/** The icon of an entry of the Compact list: its calendar's own, a plane, or a house for the working location. */
private fun entryIcon(settings: PlannerSettings, e: DayLabels.Entry): ImageVector = when (e.kind) {
    DayLabels.Kind.CALENDAR -> CompactIcons.of(DayLabels.calIcon(settings, e.calId))
    DayLabels.Kind.AWAY -> Icons.Outlined.FlightTakeoff
    DayLabels.Kind.LOCATION -> Icons.Outlined.Home
}

/**
 * A calendar's row: a tap opens its page, the switch after the divider shows or hides it (Material's
 * split list item). [checked] null: no switch. [extra] sits before the divider (the move buttons).
 */
@Composable
private fun CalendarRow(
    title: String,
    subtitle: String?,
    checked: Boolean?,
    onCheck: (Boolean) -> Unit,
    onOpen: () -> Unit,
    leading: @Composable () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val showLabel = stringResource(R.string.calendar_show, title)
    SettingRow(title = title, subtitle = subtitle, onClick = onOpen, leading = leading) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            extra()
            if (checked != null) {
                VerticalDivider(Modifier.height(32.dp).padding(horizontal = 8.dp))
                Box(
                    Modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheck).semantics { contentDescription = showLabel },
                    contentAlignment = Alignment.Center,
                ) { CheckSwitch(checked, true) }
            }
        }
    }
}

/**
 * A calendar's own page (Wim, 2026-12-10): its colour, "Compact tonen" and, when on, its icon; for
 * a person's calendar also whether out of office and working location show compactly. Windows:
 * CalendarPage in Settings.jsx.
 */
@Composable
private fun CalendarPage(vm: PlannerViewModel, settings: PlannerSettings, calendars: List<CalendarInfo>, calId: String, seen: Boolean, onColor: (String) -> Unit) {
    val cal = calendars.firstOrNull { it.id == calId } ?: return
    val pref = settings.cal[calId] ?: CalendarPref()
    val color = hexColor(pref.color ?: cal.color)
    val update = { f: (CalendarPref) -> CalendarPref -> vm.updateSettings { s -> s.copy(cal = s.cal + (calId to f(s.cal[calId] ?: CalendarPref()))) } }
    val compact = DayLabels.compactOn(settings, calId)
    val types = DayLabels.hasTypes(cal, seen)
    CompactPreview(
        DayLabels.preview(compact, if (types) pref.away else null, if (types) pref.location else null),
        DayLabels.calIcon(settings, calId),
        color,
    )
    TileGroup {
        SettingRow(
            title = stringResource(R.string.color),
            onClick = { onColor(calId) },
            leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(color, size = 20) } },
        )
        SwitchRow(
            title = stringResource(R.string.settings_compact),
            subtitle = stringResource(R.string.compact_hint),
            checked = compact,
            onChange = { on -> update { DayLabels.withCompact(it, calId, on) } },
        )
    }
    if (compact) {
        val chosen = DayLabels.calIcon(settings, calId)
        SectionTitle(stringResource(R.string.compact_icon))
        TileGroup {
            Tile {
                IconPicker(chosen, { key -> update { DayLabels.withIcon(it, calId, key) } }, usedIcons(vm, settings), stringResource(R.string.compact_icon), color)
            }
        }
    }
    if (types) {
        SectionTitle(stringResource(R.string.compact_types))
        TileGroup {
            SwitchRow(
                title = stringResource(R.string.kind_away),
                checked = pref.away,
                onChange = { on -> update { DayLabels.withType(it, DayLabels.Kind.AWAY, on) } },
                leading = { Icon(Icons.Outlined.FlightTakeoff, null, tint = color) },
            )
            SwitchRow(
                title = stringResource(R.string.kind_location),
                checked = pref.location,
                onChange = { on -> update { DayLabels.withType(it, DayLabels.Kind.LOCATION, on) } },
                leading = { Icon(Icons.Outlined.Home, null, tint = color) },
            )
        }
    }
    Spacer(Modifier.size(16.dp))
    // Private mode (Wim, 2026-12-15): this calendar's events show without details while presenting.
    TileGroup {
        SwitchRow(title = stringResource(R.string.private_label), subtitle = stringResource(R.string.private_summary), checked = pref.private, onChange = { on -> update { it.copy(private = on) } })
    }
    Spacer(Modifier.size(16.dp))
}

/**
 * A sample day at the top of a calendar's page that follows its switches (Wim, 2026-12-12, instead
 * of help text): what goes to an icon at the date, what stays in the all-day row and that events
 * with a time stay in the grid. Windows: CompactPreview in Settings.jsx.
 */
@Composable
private fun CompactPreview(preview: DayLabels.Preview, iconKey: String, color: Color) {
    val today = LocalDate.now()
    val names = mapOf(
        "calendar" to stringResource(R.string.compact_sample_all_day),
        "location" to stringResource(R.string.compact_sample_location),
        "away" to stringResource(R.string.kind_away),
        "meeting" to stringResource(R.string.compact_sample_meeting),
    )
    val title = stringResource(R.string.compact_preview)
    val line = MaterialTheme.colorScheme.outlineVariant
    val hours = listOf(9, 10, 11, 12)
    val hourHeight = 32.dp
    SectionTitle(title)
    TileGroup {
        Tile(padding = PaddingValues(12.dp)) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, line, RoundedCornerShape(12.dp))
                    .clearAndSetSemantics { contentDescription = title },
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Format.dayShort(today), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(today.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 4.dp))
                    preview.icons.forEach { k ->
                        val icon = when (k) {
                            "away" -> Icons.Outlined.FlightTakeoff
                            "location" -> Icons.Outlined.Home
                            else -> CompactIcons.of(iconKey)
                        }
                        Icon(icon, null, Modifier.size(16.dp), tint = color)
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(line))
                if (preview.allDay.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        preview.allDay.forEach { k ->
                            Text(
                                names.getValue(k),
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.22f)).padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(line))
                }
                Box(Modifier.fillMaxWidth().height(hourHeight * (hours.size - 1) + 14.dp).padding(top = 6.dp)) {
                    hours.forEachIndexed { i, h ->
                        Text(
                            Format.hourLabel(h),
                            Modifier.width(44.dp).offset(y = hourHeight * i - 6.dp).padding(end = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                    Box(Modifier.offset(x = 44.dp).width(1.dp).height(hourHeight * (hours.size - 1)).background(line))
                    preview.timed.forEach { b ->
                        val away = b.kind == "away"
                        Text(
                            names.getValue(b.kind) + " · " + Format.minuteLabel(b.hour * 60),
                            Modifier.padding(start = 50.dp, end = 6.dp).offset(y = hourHeight * (b.hour - hours[0]) + 2.dp)
                                .fillMaxWidth().height(hourHeight - 4.dp).clip(RoundedCornerShape(6.dp))
                                .background(color.copy(alpha = if (away) 0.10f else 0.22f))
                                .then(if (away) Modifier.drawBehind {
                                    val gap = 8.dp.toPx()
                                    var x = -size.height
                                    while (x < size.width) {
                                        drawLine(color.copy(alpha = 0.18f), Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 3.dp.toPx())
                                        x += gap
                                    }
                                } else Modifier)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Projects: in the order of the task list (Volgorde in the top bar), each opening its editor, and a row to add one. */
@Composable
private fun ProjectsPage(vm: PlannerViewModel, settings: PlannerSettings, onOpen: (Project) -> Unit, onAdd: (Project) -> Unit) {
    TileGroup {
        settings.projects.forEach { p ->
            SettingRow(
                title = p.name.ifBlank { stringResource(R.string.no_title) },
                subtitle = p.sources.joinToString(", ") { it.title }.ifEmpty { null },
                onClick = { onOpen(p) },
                // The colour leads, as for the calendars.
                leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
            )
        }
        SettingRow(title = stringResource(R.string.project_add), icon = Icons.Outlined.Add, onClick = { onAdd(newProject(settings)) })
    }
}

/** Display: theme and colours, language and how dates and times read, and the summary on top of the lists. */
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

    // Overzicht bovenaan: the summary on top of Routines, Taken and Tijd (as on the PC).
    TileGroup {
        SwitchRow(title = stringResource(R.string.settings_show_stats), checked = settings.showStats, onChange = { v -> vm.updateSettings { it.copy(showStats = v) } })
    }

}

/** Kalenderweergave: the first day of the week, the view a new device opens in and the grid's first hour. */
@Composable
private fun CalendarViewPage(vm: PlannerViewModel, settings: PlannerSettings) {
    TileGroup {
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
        // The view a new device or a fresh install opens in (synced, as the PC's "Standaardweergave");
        // choosing it here also shows it now. The view picked in the calendar stays this device's own.
        val viewLabel: @Composable (String) -> String = { v -> stringResource(viewName(v)) }
        ChoiceRow(
            title = stringResource(R.string.default_view),
            value = viewLabel(settings.view),
            options = SettingsCodec.VIEWS,
            optionLabel = viewLabel,
            onChoose = { v ->
                vm.updateSettings { it.copy(view = v) }
                vm.setView(CalView.of(v))
            },
            icon = Icons.Outlined.CalendarViewWeek,
            selected = settings.view,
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
    color = SettingsCodec.nextProjectColor(settings.projects.map { it.color }),
)


/** The name of a calendar view, as in the view menu. */
private fun viewName(v: String): Int = when (v) {
    "day" -> R.string.view_day
    "3day" -> R.string.view_3day
    "month" -> R.string.view_month
    "schedule" -> R.string.view_schedule
    else -> R.string.view_week
}

private fun themeLabel(t: String) = when (t) {
    "light" -> R.string.theme_light
    "dark" -> R.string.theme_dark
    else -> R.string.theme_system
}

/** Meldingen: events follow Google's reminders; tasks at planning and deadline; long timers. */
@Composable
private fun NotifySection(settings: PlannerSettings, calendars: List<CalendarInfo>, vm: PlannerViewModel) {
    val n = settings.notify
    // Calendars on in Settings (and the projects' time slot calendars), each with its own switch (#176, synced).
    val shown = calendars.filter { settings.cal[it.id]?.on != false || it.id in settings.plannerCalendars }
    val birthdayCals = shown.filter { it.birthdays }
    val eventCals = shown.filter { !it.birthdays }
    val birthdaysShown = birthdayCals.isNotEmpty()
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
    if (n.events && eventCals.size > 1) {
        TileGroup { eventCals.forEach { CalendarNotifyRow(it, settings, vm) } }
        Spacer(Modifier.size(8.dp))
    }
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
        if (n.birthdays && birthdayCals.size > 1) {
            Spacer(Modifier.size(8.dp))
            TileGroup { birthdayCals.forEach { CalendarNotifyRow(it, settings, vm) } }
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
    // One switch per project: its tasks and its running timers (#176, synced).
    if (settings.projects.size > 1) {
        Spacer(Modifier.size(8.dp))
        TileGroup {
            settings.projects.forEach { p ->
                SwitchRow(
                    title = p.name,
                    checked = p.notify,
                    onChange = { on -> vm.updateSettings { s -> s.copy(projects = s.projects.map { if (it.id == p.id) it.copy(notify = on) else it }) } },
                    leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
                )
            }
        }
    }
    // Routines (Wim, 2026-12-14): all of them, the low supply, and a switch per category.
    if (settings.routines?.ready == true) {
        val routines by vm.routines.collectAsState()
        val categories = SettingsOverview.routineCategories(routines.list, to.wim.planner.data.model.RoutineOrder.of(settings))
        SectionTitle(stringResource(R.string.main_routines))
        TileGroup {
            SwitchRow(title = stringResource(R.string.notify_routines), checked = n.routines, onChange = { v -> set { it.copy(routines = v) } })
            if (n.routines) {
                SwitchRow(title = stringResource(R.string.notify_routines_supply), checked = n.routineSupply, onChange = { v -> set { it.copy(routineSupply = v) } })
            }
        }
        if (n.routines && categories.size > 1) {
            Spacer(Modifier.size(8.dp))
            TileGroup {
                categories.forEach { c ->
                    SwitchRow(
                        title = c.ifEmpty { stringResource(R.string.routine_no_category) },
                        checked = c !in n.routinesMuted,
                        onChange = { on -> set { it.copy(routinesMuted = if (on) it.routinesMuted - c else (it.routinesMuted + c).distinct()) } },
                    )
                }
            }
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

/** A calendar's own notification switch under Settings › Notifications (spec section 3, `cal.<id>.notify`). */
@Composable
private fun CalendarNotifyRow(c: CalendarInfo, settings: PlannerSettings, vm: PlannerViewModel) {
    val pref = settings.cal[c.id] ?: CalendarPref()
    SwitchRow(
        title = c.name,
        checked = pref.notify,
        onChange = { on -> vm.updateSettings { s -> s.copy(cal = s.cal + (c.id to (s.cal[c.id] ?: CalendarPref()).copy(notify = on))) } },
        leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(pref.color ?: c.color), size = 20) } },
    )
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
                IconTooltip(stringResource(R.string.birthday_remove)) { IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.birthday_remove)) } }
            }
        }
        val days = NotifySettings.BIRTHDAY_DAYS
        OptionsMenu(menu, onDismissRequest = { menu = false }, options = days, labels = days.map { birthdayDaysLabel(it) }, offset = androidx.compose.ui.unit.DpOffset(16.dp, 0.dp)) { shown ->
            shown.forEach { d ->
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
    onOpenGoogle: (String) -> Unit,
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
    val googleAccounts = lists[Service.GOOGLE].orEmpty()
    LaunchedEffect(signedIn) { if (signedIn) vm.loadGtaskTimes() }
    // Every Google account opens a page of its own (Google Tasks, advanced); its row says when its
    // Google Tasks times are on.
    val gttOn = { a: AccountInfo?, email: String? ->
        !email.isNullOrEmpty() && GtaskTimes.accountView(gtt, email, if (a == null || a.acct == Accounts.MAIN) googleAccounts.mapNotNull { it.label } else null).connected
    }

    TileGroup {
        AccountTile(
            place = Place.GOOGLE,
            name = main.label ?: Format.service(res, Service.GOOGLE),
            onClick = if (signedIn) ({ onOpenGoogle(Accounts.MAIN) }) else null,
            status = when (main.status) {
                AccountStatus.CONNECTED -> stringResource(R.string.account_main) + if (gttOn(null, main.label)) " · " + stringResource(R.string.gtt_row_on) else ""
                AccountStatus.EXPIRED -> stringResource(R.string.account_expired)
                AccountStatus.DISCONNECTED -> stringResource(R.string.account_disconnected)
            },
            error = main.status == AccountStatus.EXPIRED,
        ) {
            when (main.status) {
                AccountStatus.CONNECTED -> TextButton(onClick = { signOut = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_out)) }
                AccountStatus.EXPIRED -> TextButton(onClick = { onSignIn(Service.GOOGLE) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in_again)) }
                AccountStatus.DISCONNECTED -> TextButton(onClick = { onSignIn(Service.GOOGLE) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_connect)) }
            }
        }
    }
    if (!signedIn) {
        Text(stringResource(R.string.account_needs_google), Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
                status = when {
                    a.status == AccountStatus.EXPIRED -> stringResource(R.string.account_expired)
                    service == Service.GOOGLE && gttOn(a, a.label) -> stringResource(R.string.gtt_row_on)
                    else -> stringResource(R.string.account_connected)
                },
                error = a.status == AccountStatus.EXPIRED,
                onClick = if (service == Service.GOOGLE) ({ onOpenGoogle(a.acct) }) else null,
            ) {
                when {
                    a.status == AccountStatus.EXPIRED -> TextButton(onClick = again, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in_again)) }
                    // As Time Tracker: Notion's own page picker again, to share more (or fewer) pages with Planner.
                    service == Service.NOTION -> TextButton(onClick = again, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_choose_pages)) }
                }
                TextButton(onClick = { unlink = service to a }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_disconnect)) }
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
        TileGroup {
            list.forEach { accountTile(it) }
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
            destructive = true,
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
 * A Google account's own page (Settings › Accounts › the account): Google Tasks (advanced), the real
 * times of its Google Tasks tasks (data/model/GtaskTimes.kt), with an information block (Wim,
 * 2026-12-06: allowed here), then the connection, or the steps and the field to make it. Every
 * Google account connects its own. The same page as Windows' GoogleAccountPage.
 */
@Composable
private fun GoogleAccountPage(vm: PlannerViewModel, acct: String, googleAccounts: List<AccountInfo>, mainLabel: String?) {
    val context = LocalContext.current
    val state by vm.gtaskTimes.collectAsState()
    val account = googleAccounts.firstOrNull { it.acct == acct } ?: return
    val email = account.label ?: mainLabel.takeIf { acct == Accounts.MAIN }.orEmpty()
    val view = GtaskTimes.accountView(state, email, if (acct == Accounts.MAIN) googleAccounts.mapNotNull { it.label } else null)
    var typed by rememberSaveable { mutableStateOf("") }
    // Kept in memory only: a sign-in token does not belong in the saved state.
    var token by rememberKept { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<GtaskTimesException?>(null) }
    var unlinkFailed by remember { mutableStateOf<GttError?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.loadGtaskTimes(force = true) }
    val address = email.ifEmpty { typed.trim() }

    SectionTitle(stringResource(R.string.gtt_title), padding = PaddingValues(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 8.dp))
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, null)
            Text(stringResource(R.string.gtt_intro), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.gtt_warning), style = MaterialTheme.typography.bodyMedium)
        }
    }
    val problem = unlinkFailed ?: view.error ?: GttError.EXPIRED.takeIf { view.expired }
    if (problem != null && failed == null) {
        Text(
            stringResource(Format.gttError(problem)) + (view.errorDetail?.takeIf { unlinkFailed == null }?.let { " ($it)" } ?: ""),
            Modifier.padding(start = 32.dp, end = 32.dp, top = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(12.dp))
    if (view.connected) {
        TileGroup {
            SettingRow(
                title = stringResource(R.string.gtt_on),
                subtitle = stringResource(
                    R.string.gtt_summary,
                    pluralStringResource(R.plurals.gtt_open_tasks, view.counts.tasks, view.counts.tasks),
                    pluralStringResource(R.plurals.gtt_with_time, view.counts.timed, view.counts.timed),
                    pluralStringResource(R.plurals.gtt_repeating, view.counts.recurring, view.counts.recurring),
                ),
            ) {
                TextButton(onClick = { confirm = true }, shapes = ButtonDefaults.shapes(), enabled = !busy) { Text(stringResource(R.string.action_disconnect)) }
            }
        }
    } else {
        Column(Modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("1. " + stringResource(R.string.gtt_step1), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = { context.openWeb(GtaskTimes.EMBEDDED_SETUP) },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(GtaskTimes.EMBEDDED_SETUP.removePrefix("https://"))
            }
            Text("2. " + stringResource(R.string.gtt_step2), style = MaterialTheme.typography.bodyMedium)
            Text("3. " + stringResource(R.string.gtt_step3), style = MaterialTheme.typography.bodyMedium)
            if (email.isEmpty()) {
                OutlinedTextField(
                    typed,
                    { typed = it; failed = null },
                    label = { Text(stringResource(R.string.gtt_email)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                token,
                { token = it; failed = null },
                label = { Text(stringResource(R.string.gtt_token)) },
                supportingText = {
                    val e = failed
                    Text(if (e != null) stringResource(Format.gttError(e.kind)) + (e.google?.let { " ($it)" } ?: "") else stringResource(R.string.gtt_token_hint))
                },
                isError = failed != null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(
                onClick = {
                    busy = true
                    failed = null
                    unlinkFailed = null
                    scope.launch {
                        failed = vm.connectGtaskTimes(address, token, acct)
                        if (failed == null) token = ""
                        busy = false
                    }
                },
                enabled = address.isNotEmpty() && token.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.action_connect)) }
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = stringResource(R.string.gtt_disconnect_title),
            text = stringResource(R.string.gtt_disconnect_body),
            confirm = stringResource(R.string.action_disconnect),
            onConfirm = {
                confirm = false
                busy = true
                unlinkFailed = null
                scope.launch {
                    unlinkFailed = vm.disconnectGtaskTimes(view.email)?.kind
                    busy = false
                }
            },
            onDismiss = { confirm = false },
            destructive = true,
        )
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
private fun AccountTile(place: Place, name: String, status: String, error: Boolean, onClick: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit) {
    // [onClick]: the account opens a page of its own (a Google account's).
    Column(
        Modifier
            .fillMaxWidth()
            .tile(LocalTileColor.current)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)),
    ) {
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
