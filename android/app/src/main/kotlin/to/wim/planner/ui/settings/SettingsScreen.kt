package to.wim.planner.ui.settings

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.AutoAwesome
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
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Watch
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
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
import to.wim.planner.data.model.DeviceNotify
import to.wim.planner.data.model.SourceColors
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
import to.wim.planner.ui.components.MoveArrows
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
import to.wim.planner.ui.dialogs.LocationField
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
    /** With a project's part as [start] (the first-run setup): that project's page; Back closes Settings there. */
    startProject: String? = null,
) {
    val accountLists by vm.accountLists.collectAsState()
    val context = LocalContext.current
    val view by vm.view.collectAsState()
    var editing by rememberKept { mutableStateOf<Project?>(null) }
    var colorFor by rememberSaveable { mutableStateOf<String?>(null) }
    val connected = { svc: Service -> accounts[svc]?.status == AccountStatus.CONNECTED }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(vm.repo.exportSettings().toByteArray()) } }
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
                vm.repo.importSettings(text)?.let { vm.emit(if (it) Notice.SettingsImported else Notice.ImportFailed) }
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
    var projectId by rememberSaveable { mutableStateOf(startProject) }
    var partFrom by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // The page a calendar's or project's own page was opened from when not its list (Meldingen's "Uit voor").
    var calFrom by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var projectFrom by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // The part of Meldingen whose own page is open (Wim, 2026-12-18): a NotifyPart's name.
    var notifyPart by rememberSaveable { mutableStateOf<String?>(null) }
    // A routine opened from a project's Routines page (Wim, 2026-12-16): its own screen over Settings.
    var openRoutine by rememberSaveable { mutableStateOf<String?>(null) }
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
                SettingsPage.BACKUP -> R.string.settings_backup
                SettingsPage.CLAUDE -> R.string.claude_title
                SettingsPage.CALENDAR -> R.string.settings_calendars
                SettingsPage.PROJECT -> R.string.settings_projects
                SettingsPage.PROJECT_SLOTS -> R.string.slots_section
                SettingsPage.PROJECT_SOURCES -> R.string.sources
                SettingsPage.PROJECT_TIME -> R.string.time_tracking
                SettingsPage.PROJECT_NOTES -> R.string.notes_title
                SettingsPage.PROJECT_ROUTINES -> R.string.main_routines
                // Behind the avatar: Instellingen, the projects first (Wim, 2026-12-16).
                null -> R.string.settings
            },
        ).let { title ->
            when {
                page == SettingsPage.CALENDAR && openAccount == null -> calendars.firstOrNull { it.id == calPage }?.name ?: title
                page == SettingsPage.PROJECT -> project?.name?.ifBlank { null } ?: title
                page == SettingsPage.NOTIFICATIONS && notifyPart != null -> NotifyPart.entries.firstOrNull { it.name == notifyPart }?.let { notifyTitle(it) } ?: title
                else -> title
            }
        },
        // Back on an account's page returns to Accounts, on a page to the list of pages; on the list it closes Settings.
        onDismiss = {
            when {
                openAccount != null -> googleAcct = null
                page == SettingsPage.NOTIFICATIONS && notifyPart != null -> notifyPart = null
                startProject != null && page == start -> onDismiss()
                page == SettingsPage.CALENDAR -> page = calFrom ?: SettingsPage.CALENDARS
                page == SettingsPage.HEALTH -> page = SettingsPage.ACCOUNTS
                page == SettingsPage.PROJECT -> page = projectFrom
                page in projectPages -> page = partFrom
                page != null -> page = null
                else -> onDismiss()
            }
        },
        confirm = null,
        onConfirm = {},
        large = true,
        back = true,
        pageKey = page to (openAccount?.acct ?: calPage.takeIf { page == SettingsPage.CALENDAR } ?: projectId.takeIf { page in projectPages } ?: notifyPart.takeIf { page == SettingsPage.NOTIFICATIONS }),
        onDelete = if (page == SettingsPage.PROJECT && project != null) ({ deleteProject = true }) else null,
    ) {
        val slidePx = with(LocalDensity.current) { Motion.SharedAxisSlide.roundToPx() }
        val depth = { k: Pair<SettingsPage?, String?> ->
            when {
                k.first == null -> 0
                k.first in projectPages && k.first != SettingsPage.PROJECT -> if (partFrom == SettingsPage.PROJECT) 3 else 2
                k.second == null && k.first != SettingsPage.CALENDAR && k.first != SettingsPage.HEALTH -> 1
                else -> 2
            }
        }
        AnimatedContent(
            targetState = page to (openAccount?.acct ?: calPage.takeIf { page == SettingsPage.CALENDAR } ?: projectId.takeIf { page in projectPages } ?: notifyPart.takeIf { page == SettingsPage.NOTIFICATIONS }),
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
                    null -> SettingsHome(
                        settings = settings,
                        calendars = calendars,
                        accounts = accounts,
                        accountLists = accountLists,
                        deviceNotify = vm.deviceNotify.collectAsState().value,
                        onOpen = { googleAcct = null; notifyPart = null; page = it },
                    )
                    SettingsPage.ACCOUNTS -> {
                        AccountsSection(vm, accounts, accountLists, onSignIn, onOpenGoogle = { googleAcct = it })
                        AccountsExtras(vm, onOpen = { page = it })
                    }
                    SettingsPage.BACKUP -> BackupPage(
                        onExport = { export.launch("planner-settings.json") },
                        onImport = { import.launch(arrayOf("application/json", "text/plain")) },
                    )
                    SettingsPage.CALENDARS -> {
                        if (calendars.isEmpty()) Text(stringResource(R.string.calendars_none), Modifier.padding(horizontal = 32.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OrderPage(vm, settings, calendars, accountLists[Service.GOOGLE].orEmpty(), statusCals, onOpen = { calPage = it; calFrom = null; page = SettingsPage.CALENDAR })
                    }
                    SettingsPage.CALENDAR_VIEW -> CalendarViewPage(vm, settings)
                    SettingsPage.SLOTS -> ProjectList(settings, SettingsPage.PROJECT_SLOTS, calendars) { openPart(it, SettingsPage.PROJECT_SLOTS, SettingsPage.SLOTS) }
                    SettingsPage.NOTES -> ProjectList(settings, SettingsPage.PROJECT_NOTES, calendars) { openPart(it, SettingsPage.PROJECT_NOTES, SettingsPage.NOTES) }
                    SettingsPage.SOURCES -> ProjectList(settings, SettingsPage.PROJECT_SOURCES, calendars) { openPart(it, SettingsPage.PROJECT_SOURCES, SettingsPage.SOURCES) }
                    SettingsPage.TIME -> TimePage(settings, calendars) { openPart(it, SettingsPage.PROJECT_TIME, SettingsPage.TIME) }
                    SettingsPage.PROJECT -> project?.let { p -> ProjectPage(vm, p, calendars) { part -> openPart(p, part, SettingsPage.PROJECT) } }
                    SettingsPage.PROJECT_SLOTS -> project?.let { p ->
                        ProjectHeading(p)
                        SlotFields(p.slotCal, p.slotFree, vm, onCal = { c -> vm.setProjectSlot(p.id, cal = c) }, onFree = { f -> vm.setProjectSlot(p.id, free = f) })
                    }
                    SettingsPage.PROJECT_SOURCES -> project?.let { p ->
                        SourcesEditor(p.sources, vm, connected(Service.NOTION), connected(Service.CLICKUP), connected(Service.GOOGLE), projectColor = p.color, heading = { ProjectHeading(p) }) { list -> vm.updateProject(p.id) { it.copy(sources = list) } }
                    }
                    SettingsPage.PROJECT_TIME -> project?.let { p ->
                        ProjectHeading(p)
                        TimeEditor(p, vm, connected(Service.NOTION), connected(Service.GOOGLE), connected(Service.TOGGL)) { np -> vm.updateProject(p.id) { it.copy(time = np.time, toggl = np.toggl) } }
                        // The weekly goal belongs to the hours a project records: only with time tracking set up.
                        if (to.wim.planner.data.model.WeekGoal.has(p.copy(weekGoal = 1.0))) WeekGoalField(vm, p)
                    }
                    SettingsPage.PROJECT_ROUTINES -> project?.let { p ->
                        // Built like Takenbronnen (Wim, 2026-12-16): the heading carries Toevoegen.
                        to.wim.planner.ui.routines.ProjectRoutinesPage(vm, settings, p, onSignIn, heading = { ProjectHeading(p) })
                        RoutinesOrder(vm, settings, p, onOpen = { openRoutine = it })
                    }
                    SettingsPage.PROJECT_NOTES -> project?.let { p ->
                        ProjectHeading(p)
                        // An event of this project links a note from this database or makes a new one.
                        NotesEditor(p.notes, vm, connected(Service.NOTION)) { n -> vm.updateProject(p.id) { it.copy(notes = n) } }
                    }
                    SettingsPage.CALENDAR -> Unit
                    SettingsPage.PROJECTS -> ProjectsPage(
                        settings,
                        onOpen = { projectId = it.id; partFrom = null; projectFrom = SettingsPage.PROJECTS; page = SettingsPage.PROJECT },
                        onAdd = { editing = it },
                        onMove = { from, to -> vm.updateSettings { s -> s.copy(projects = ListReorder.move(s.projects, from, to)) } },
                    )
                    SettingsPage.ROUTINES -> to.wim.planner.ui.routines.RoutinesSettingsPage(vm, settings, onSignIn, onOpenProject = { openPart(it, SettingsPage.PROJECT_ROUTINES, SettingsPage.ROUTINES) })
                    SettingsPage.HEALTH -> to.wim.planner.ui.routines.HealthSettingsPage(vm)
                    SettingsPage.NOTIFICATIONS -> {
                        val part = acct?.let { k -> NotifyPart.entries.firstOrNull { it.name == k } }
                        if (part != null) NotifyPage(part, settings, calendars, vm) else NotifySection(settings, calendars, vm) { notifyPart = it }
                    }
                    SettingsPage.DISPLAY -> DisplayPage(vm, settings, view.dynamicColor)
                    SettingsPage.CLAUDE -> ClaudePage()
                }
            }
        }
    }

    openRoutine?.let { id -> to.wim.planner.ui.routines.RoutineDialog(vm, settings, id, onDismiss = { openRoutine = null }) }
    if (deleteProject && project != null) {
        ConfirmDialog(stringResource(R.string.project_delete_title), project.name, stringResource(R.string.action_delete), onConfirm = {
            deleteProject = false
            page = null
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

/**
 * Instellingen, behind the avatar: Agenda's and Projecten as two big tiles side by side on top (Wim,
 * 2026-12-17: "heel nette, gelijkaardige pagina's"), each with its current state, then Accounts, AI
 * assistants, Notifications and Appearance, and the app's version at the bottom.
 */
@Composable
private fun SettingsHome(
    settings: PlannerSettings,
    calendars: List<CalendarInfo>,
    accounts: Map<Service, AccountState>,
    accountLists: Map<Service, List<AccountInfo>>,
    deviceNotify: String?,
    onOpen: (SettingsPage) -> Unit,
) {
    val res = LocalResources.current
    val connected = SettingsOverview.connected(accounts, accountLists)
    val (shown, all) = SettingsOverview.calendarsShown(calendars, settings.cal)
    val notify = SettingsOverview.notifyParts(DeviceNotify.of(deviceNotify, settings).effective(settings.notify), routines = to.wim.planner.data.model.RoutineSources.any(settings)).map {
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
    TileGroup {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            HomeTile(
                title = stringResource(R.string.settings_calendars),
                state = if (all == 0) null else stringResource(R.string.settings_calendars_summary, shown, all),
                icon = Icons.Outlined.CalendarMonth,
                onClick = { onOpen(SettingsPage.CALENDARS) },
            )
            HomeTile(
                title = stringResource(R.string.settings_projects),
                state = pluralStringResource(R.plurals.settings_project_count, settings.projects.size, settings.projects.size),
                icon = Icons.Outlined.Folder,
                onClick = { onOpen(SettingsPage.PROJECTS) },
            )
        }
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        SettingRow(
            title = stringResource(R.string.settings_accounts),
            subtitle = if (connected.isEmpty()) stringResource(R.string.account_disconnected) else connected.joinToString(", ") { Format.service(res, it) },
            icon = Icons.Outlined.Person,
            onClick = { onOpen(SettingsPage.ACCOUNTS) },
        )
        // No single state (the address and steps only): no subtext (CLAUDE.md, settings subtext).
        SettingRow(title = stringResource(R.string.claude_title), icon = Icons.Outlined.AutoAwesome, onClick = { onOpen(SettingsPage.CLAUDE) })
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
        // Back-up as its own page after Weergave, at the same place as on the PC and the website
        // (Wim, 2026-12-17). No single state: no subtext.
        SettingRow(title = stringResource(R.string.settings_backup), icon = Icons.Outlined.SettingsBackupRestore, onClick = { onOpen(SettingsPage.BACKUP) })
    }
    Column(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleSmall)
        Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Under the accounts (Wim, 2026-12-16): what lives on this phone (Health Connect, its own calendars). */
@Composable
private fun AccountsExtras(vm: PlannerViewModel, onOpen: (SettingsPage) -> Unit) {
    SectionTitle(stringResource(R.string.on_this_device))
    TileGroup {
        to.wim.planner.ui.routines.HealthSettingsRow { onOpen(SettingsPage.HEALTH) }
        DeviceCalendarsSwitch(vm)
    }
    Spacer(Modifier.size(16.dp))
}

/** Back-up (Wim, 2026-12-17): its own page after Weergave, as on the PC: Exporteren and Importeren. */
@Composable
private fun BackupPage(onExport: () -> Unit, onImport: () -> Unit) {
    TileGroup {
        SettingRow(title = stringResource(R.string.action_export), icon = Icons.Outlined.FileUpload, onClick = onExport)
        SettingRow(title = stringResource(R.string.action_import), icon = Icons.Outlined.FileDownload, onClick = onImport)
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
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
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
private fun partSummary(p: Project, part: SettingsPage, calendars: List<CalendarInfo>, settings: PlannerSettings): String {
    val res = LocalResources.current
    return when (part) {
        SettingsPage.PROJECT_SLOTS -> to.wim.planner.data.model.SlotCalendar.of(p, calendars)?.let { id ->
            (calendars.firstOrNull { it.id == id }?.name ?: id) + " \u00b7 " + stringResource(if (p.slotFree) R.string.availability_free else R.string.availability_busy)
        } ?: stringResource(R.string.none)
        SettingsPage.PROJECT_SOURCES -> p.sources.joinToString(", ") { it.title }.ifEmpty { stringResource(R.string.none) }
        SettingsPage.PROJECT_ROUTINES -> to.wim.planner.data.model.RoutineSources.of(settings).filter { it.project.id == p.id && it.source.ready }.joinToString(", ") { it.source.dbTitle.ifBlank { "Notion" } }.ifEmpty { stringResource(R.string.off) }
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
 * The text of a field that saves itself: once typing pauses, not at every letter (each save reloads
 * the projects), and when the page is left within that pause. [stored]: the value as it is kept now;
 * a text nobody changed here follows it and is never saved, so a change on another device stays.
 * [changed]: whether what was typed is something else than the stored text, and can be saved.
 */
@Composable
private fun rememberAutoSaved(id: String, stored: String, changed: (typed: String, was: String) -> Boolean, save: (String) -> Unit): androidx.compose.runtime.MutableState<String> {
    val text = rememberSaveable(id) { mutableStateOf(stored) }
    var seen by rememberSaveable(id) { mutableStateOf(stored) }
    LaunchedEffect(id, stored) {
        text.value = to.wim.planner.data.model.TimeTracking.follow(text.value, seen, stored)
        seen = stored
    }
    val pending = changed(text.value, seen)
    LaunchedEffect(id, text.value) {
        if (!pending) return@LaunchedEffect
        kotlinx.coroutines.delay(600)
        save(text.value)
    }
    val leave by androidx.compose.runtime.rememberUpdatedState { if (pending) save(text.value) }
    androidx.compose.runtime.DisposableEffect(id) { onDispose { leave() } }
    return text
}


/**
 * A project's weekly goal in hours ([to.wim.planner.data.model.WeekGoal]): Tijd shows what is left
 * to do and to plan that week. Empty: no goal. Saved once typing pauses, as the project's name.
 */
@Composable
private fun WeekGoalField(vm: PlannerViewModel, p: Project) {
    val shown = { v: Double? -> to.wim.planner.data.model.WeekGoal.text(v).replace('.', ',') }
    val parse = to.wim.planner.data.model.WeekGoal::parse
    var text by rememberAutoSaved(
        p.id,
        shown(p.weekGoal),
        // Something typed that is no number is not saved (and does not wipe the goal).
        changed = { typed, was -> parse(typed) != parse(was) && (parse(typed) != null || typed.isBlank()) },
    ) { typed -> vm.updateProject(p.id) { it.copy(weekGoal = parse(typed)) } }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        Tile {
            OutlinedTextField(
                text, { text = it.take(6) },
                label = { Text(stringResource(R.string.goal_label)) },
                suffix = { Text(stringResource(R.string.goal_hours)) },
                singleLine = true,
                isError = text.isNotBlank() && parse(text) == null,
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
        settings.projects.forEachIndexed { i, p ->
            SettingRow(
                title = p.name.ifBlank { stringResource(R.string.no_title) },
                subtitle = partSummary(p, part, calendars, settings),
                onClick = { onOpen(p) },
                leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
            )
        }
    }
}

/** Tijdregistratie: what the Time screen shows, then the projects, each opening its own Tijdregistratie. */
@Composable
private fun TimePage(settings: PlannerSettings, calendars: List<CalendarInfo>, onOpen: (Project) -> Unit) {
    ProjectList(settings, SettingsPage.PROJECT_TIME, calendars, onOpen)
}

/**
 * A project's own page: its name and colour, a row for each of Tijdsloten, Takenbronnen and
 * Tijdregistratie (each its own page, as from Kalender, Taken and Tijd), and its meeting notes.
 * Changes are saved right away, as on every settings page; delete is in the top bar.
 */
@Composable
internal fun ProjectPage(vm: PlannerViewModel, p: Project, calendars: List<CalendarInfo>, onPart: (SettingsPage) -> Unit) {
    val settings by vm.settings.collectAsState()
    var name by rememberAutoSaved(p.id, p.name, changed = { typed, was -> typed.isNotBlank() && typed.trim() != was }) { typed ->
        vm.updateProject(p.id) { it.copy(name = typed.trim()) }
    }
    var pickColor by rememberSaveable { mutableStateOf(false) }
    TileGroup {
        Tile { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.field_name)) }, singleLine = true, isError = name.isBlank(), modifier = Modifier.fillMaxWidth()) }
        SettingRow(title = stringResource(R.string.color), onClick = { pickColor = true }) { ColorDot(hexColor(p.color), size = 24) }
    }
    Spacer(Modifier.size(16.dp))
    TileGroup {
        SettingRow(title = stringResource(R.string.slots_section), subtitle = partSummary(p, SettingsPage.PROJECT_SLOTS, calendars, settings), icon = Icons.Outlined.EventAvailable, onClick = { onPart(SettingsPage.PROJECT_SLOTS) })
        SettingRow(title = stringResource(R.string.sources), subtitle = partSummary(p, SettingsPage.PROJECT_SOURCES, calendars, settings), icon = Icons.AutoMirrored.Outlined.ListAlt, onClick = { onPart(SettingsPage.PROJECT_SOURCES) })
        SettingRow(title = stringResource(R.string.main_routines), subtitle = partSummary(p, SettingsPage.PROJECT_ROUTINES, calendars, settings), icon = Icons.Outlined.Repeat, onClick = { onPart(SettingsPage.PROJECT_ROUTINES) })
        SettingRow(title = stringResource(R.string.time_tracking), subtitle = partSummary(p, SettingsPage.PROJECT_TIME, calendars, settings), icon = Icons.Outlined.Timer, onClick = { onPart(SettingsPage.PROJECT_TIME) })
        SettingRow(title = stringResource(R.string.notes_title), subtitle = partSummary(p, SettingsPage.PROJECT_NOTES, calendars, settings), icon = Icons.Outlined.Description, onClick = { onPart(SettingsPage.PROJECT_NOTES) })
    }
    if (pickColor) ColorPicker(p.color, onPick = { c -> c?.let { color -> vm.updateProject(p.id) { it.copy(color = color) } }; pickColor = false }, onDismiss = { pickColor = false }, allowDefault = false)
}

/** One row of [OrderPage]. */
private class OrderItem(val key: String, val title: String, val subtitle: String?, val onClick: (() -> Unit)? = null, val leading: @Composable () -> Unit)

/**
 * Volgorde (Wim, 2026-12-12): one list over every account in two parts. Agenda's: the ordinary
 * calendars, in the order lists, the filter and calendar choices show them (`calOrder`). Compact:
 * the compact calendars and each calendar's compact out of office and working location, the order
 * of the day line's icons everywhere (`compactOrder`). Rows move by their handle or TalkBack's
 * up and down; Klaar in the top bar goes back. Windows: OrderEditor in Settings.jsx.
 */
@Composable
private fun OrderPage(vm: PlannerViewModel, settings: PlannerSettings, calendars: List<CalendarInfo>, googleAccounts: List<AccountInfo>, statusCals: Set<String>, onOpen: (String) -> Unit) {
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
    val entries = DayLabels.entries(settings, calendars, { true }, statusCals)
    val away = stringResource(R.string.kind_away)
    val location = stringResource(R.string.kind_location)
    if (plain.isNotEmpty()) {
        // No "Calendars" heading under the page's own title "Calendars" (Wim, 2026-12-16: spacing).
        OrderList(
            plain.map { c -> OrderItem(c.id, c.name, accountOf(c), onClick = { onOpen(c.id) }) { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(colorOf(c), size = 20) } } },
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
                OrderItem(e.key, name, sub, onClick = { onOpen(e.cal.id) }) { Icon(entryIcon(settings, e), null, Modifier.size(24.dp), tint = colorOf(e.cal)) }
            },
        ) { from, to -> vm.updateSettings { s -> s.copy(compactOrder = ListReorder.move(entries.map { it.key }, from, to)) } }
    }
}

/**
 * The order of a project's routines, under its routine databases and categories on Project ›
 * Routines (Wim, 2026-12-16): arrows on each row, no order page; a tap opens the routine. Grouped per category when the
 * Routines tab is, so a routine moves within its category. The project's rows keep their places
 * among every project's in the synced `routineOrder`.
 */
@Composable
private fun RoutinesOrder(vm: PlannerViewModel, settings: PlannerSettings, project: Project, onOpen: (String) -> Unit) {
    val state by vm.routines.collectAsState()
    val view by vm.view.collectAsState()
    val order = to.wim.planner.data.model.RoutineOrder.of(settings)
    val rs = to.wim.planner.data.model.Routines
    val own = state.list.filter { it.projectId == project.id }
    if (own.size < 2) return
    val allIds = rs.orderIds(rs.orderGroups(state.list, order, false).flatMap { it.routines })
    val groups = rs.orderGroups(own, order, view.routinesByCategory)
    val noCategory = stringResource(R.string.routine_no_category)
    groups.forEachIndexed { g, group ->
        SectionTitle(group.category?.ifEmpty { noCategory } ?: stringResource(R.string.main_routines))
        OrderList(
            group.routines.map { r ->
                // A tap opens the routine (Wim, 2026-12-16), as on the Routines tab.
                OrderItem(r.id ?: r.name, r.name, r.category.takeIf { group.category == null && it.isNotEmpty() }, onClick = r.id?.let { id -> { onOpen(id) } }) {
                    Icon(to.wim.planner.watch.RoutineIcons.of(r.icon), null, Modifier.size(24.dp), tint = to.wim.planner.ui.calendar.routineTint(r))
                }
            },
        ) { from, target -> vm.updateSettings { s -> s.copy(routineOrder = ListReorder.within(allIds, rs.orderIds(rs.moveInGroups(groups, g, from, target)))) } }
    }
}

/** Rows in an order the user sets with the up and down arrows at their end ([MoveArrows]). */
@Composable
private fun OrderList(items: List<OrderItem>, onMove: (Int, Int) -> Unit) {
    TileGroup {
        val tile = LocalTileColor.current
        items.forEachIndexed { i, item ->
            key(item.key) {
                ListItem(
                    headlineContent = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = item.subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    leadingContent = item.leading,
                    trailingContent = { MoveArrows(i, items.size, onMove) },
                    colors = ListItemDefaults.colors(containerColor = tile),
                    modifier = Modifier
                        .then(item.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                        .fillMaxWidth()
                        .heightIn(min = OrderRowHeight),
                )
            }
        }
    }
}

/** The least height of a row of [OrderList]. */
private val OrderRowHeight = 56.dp

/** The icon of an entry of the Compact list: its calendar's own, a plane, or a house for the working location. */
private fun entryIcon(settings: PlannerSettings, e: DayLabels.Entry): ImageVector = when (e.kind) {
    DayLabels.Kind.CALENDAR -> CompactIcons.of(DayLabels.calIcon(settings, e.calId))
    DayLabels.Kind.AWAY -> Icons.Outlined.FlightTakeoff
    DayLabels.Kind.LOCATION -> Icons.Outlined.Home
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
    // The standard gap between two groups (Wim, 2026-12-16: the preview and Kleur stuck together).
    Spacer(Modifier.size(16.dp))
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
    // The page's first heading, at its top as Thema on Weergave.
    SectionTitle(title, padding = PaddingValues(start = 32.dp, end = 32.dp, bottom = 8.dp))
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

/**
 * One of the two big tiles on top of Instellingen: the icon in a circle, the page's name and, at the
 * bottom, its current state (CLAUDE.md, settings subtext rule 2). Sits in a [Row] in a [TileGroup].
 */
@Composable
private fun RowScope.HomeTile(title: String, state: String?, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .tile(LocalTileColor.current)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 136.dp)
            .padding(16.dp),
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
        if (state != null) Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Projecten, from its tile on Instellingen: the projects in the user's order (arrows on each row; the
 * task list follows it), each opening its own page, and a row to add one.
 */
@Composable
private fun ProjectsPage(settings: PlannerSettings, onOpen: (Project) -> Unit, onAdd: (Project) -> Unit, onMove: (Int, Int) -> Unit) {
    TileGroup {
        settings.projects.forEachIndexed { i, p ->
            SettingRow(
                title = p.name.ifBlank { stringResource(R.string.no_title) },
                onClick = { onOpen(p) },
                // The colour leads, as for the calendars.
                leading = { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(p.color), size = 20) } },
                trailing = { MoveArrows(i, settings.projects.size, onMove) },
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
    // No "Overzicht bovenaan" switch on the phone: the summary is always there (Wim, 2026-12-16).

    SectionTitle(stringResource(R.string.weather_title))
    TileGroup {
        var home by rememberAutoSaved("home", settings.home, { typed, was -> typed.trim() != was }) { text -> vm.updateSettings { it.copy(home = text.trim()) } }
        LocationField(home, { home = it }, vm.repo.places, enabled = true, hint = stringResource(R.string.home_location))
    }
    Text(
        stringResource(R.string.home_location_help),
        Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
            // In the calendar's order (CalView.MENU): Planning, Maand, Week, 3 dagen, Dag.
            options = CalView.MENU.map { it.id },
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
        // The same 24dp icon as the rows around it, so the names line up (Wim, 2026-12-16: spacing).
        leading = { Icon(Icons.Outlined.Smartphone, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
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
/** The parts of Meldingen, in the app's order (Kalender, Taken, Routines, Tijd; Wim, 2026-12-18). Windows: NOTIFY_PARTS. */
private enum class NotifyPart { EVENTS, TASKS, ROUTINES, TIMER }

@Composable
private fun notifyTitle(part: NotifyPart): String = stringResource(
    when (part) {
        NotifyPart.EVENTS -> R.string.notify_events
        NotifyPart.TASKS -> R.string.tasks
        NotifyPart.ROUTINES -> R.string.main_routines
        NotifyPart.TIMER -> R.string.notify_long_running_title
    },
)

/** What the Meldingen pages show: the calendars without the birthdays one (Verjaardagen has its own switch) and the routine categories with their colour. */
private class NotifyLists(val cals: List<CalendarInfo>, val birthdaysShown: Boolean, val categories: List<Pair<String, String?>>)

@Composable
private fun notifyLists(settings: PlannerSettings, calendars: List<CalendarInfo>, vm: PlannerViewModel): NotifyLists {
    // Calendars on in Settings (and the projects' time slot calendars).
    val shown = calendars.filter { settings.cal[it.id]?.on != false || it.id in settings.plannerCalendars }
    val routines by vm.routines.collectAsState()
    val cats = settings.routines?.cats.orEmpty()
    val categories = if (to.wim.planner.data.model.RoutineSources.any(settings)) {
        SettingsOverview.routineCategories(routines.list, to.wim.planner.data.model.RoutineOrder.of(settings)).map { c ->
            val p = settings.project(routines.list.firstOrNull { it.category == c }?.projectId ?: "")
            c to (cats[c]?.color ?: p?.color)
        }
    } else emptyList()
    return NotifyLists(shown.filter { !it.birthdays }, shown.any { it.birthdays }, categories)
}

/** The switch [part]'s page and its row stand for. */
private fun mainOn(d: DeviceNotify, part: NotifyPart) = when (part) {
    NotifyPart.EVENTS -> d.events
    NotifyPart.TASKS -> d.tasks
    NotifyPart.ROUTINES -> d.routines
    NotifyPart.TIMER -> d.longRunning
}

/** The line under a part's row: its state on this phone, or Uit. Windows: notifySummary. */
@Composable
private fun notifySummary(part: NotifyPart, n: NotifySettings, d: DeviceNotify, lists: NotifyLists): String {
    if (!mainOn(d, part)) return stringResource(R.string.off)
    return when (part) {
        NotifyPart.EVENTS -> if (lists.cals.isEmpty()) stringResource(R.string.notify_on) else stringResource(R.string.notify_cals_on, lists.cals.count { d.on(DeviceNotify.Kind.CAL, it.id) }, lists.cals.size)
        NotifyPart.TASKS -> when {
            d.taskPlanning && d.taskDeadline -> stringResource(R.string.notify_planning_deadline)
            d.taskPlanning -> stringResource(R.string.notify_at_planning)
            d.taskDeadline -> stringResource(R.string.notify_at_deadline)
            else -> stringResource(R.string.off)
        }
        NotifyPart.ROUTINES -> {
            val noCategory = stringResource(R.string.routine_no_category)
            val off = lists.categories.map { it.first }.filter { !d.on(DeviceNotify.Kind.CAT, it) }.map { it.ifEmpty { noCategory } }
            if (off.isEmpty()) stringResource(R.string.notify_on) else stringResource(R.string.notify_cats_off, off.joinToString(", "))
        }
        NotifyPart.TIMER -> stringResource(R.string.notify_after_hours, n.longRunningHours.takeIf { it > 0 } ?: 8)
    }
}

/** The mark beside a switch that holds for this phone (and its watch) only. */
@Composable
private fun DeviceMark(tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val label = stringResource(R.string.on_this_device)
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = label }) {
        Icon(Icons.Outlined.Smartphone, null, Modifier.size(18.dp), tint = tint)
        Icon(Icons.Outlined.Watch, null, Modifier.size(18.dp), tint = tint)
    }
}

/**
 * Settings › Meldingen (Wim, 2026-12-18): one row per part, each opening its own page. Which
 * notifications come is set per phone (its watch follows it; [DeviceNotify]); when they come is synced.
 * Windows: Notifications in Settings.jsx.
 */
@Composable
private fun NotifySection(settings: PlannerSettings, calendars: List<CalendarInfo>, vm: PlannerViewModel, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val saved by vm.deviceNotify.collectAsState()
    val d = DeviceNotify.of(saved, settings)
    val lists = notifyLists(settings, calendars, vm)
    // Asked again when Planner is back on screen after Android's own settings.
    val shown = LocalWindowInfo.current.isWindowFocused
    val notificationsOff = remember(shown) { !NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val alarmsOff = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && remember(shown) { !vm.exactAlarmsAllowed() }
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
    val routinesOn = to.wim.planner.data.model.RoutineSources.any(settings)
    TileGroup {
        NotifyPart.entries.filter { it != NotifyPart.ROUTINES || routinesOn }.forEach { part ->
            // Only a › on these rows, the switch is on the part's own page (Wim, 2026-12-18).
            SettingRow(title = notifyTitle(part), subtitle = notifySummary(part, settings.notify, d, lists), onClick = { onOpen(part.name) }, trailing = {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            })
        }
    }
    Spacer(Modifier.size(16.dp))
}

/**
 * One part of Meldingen, its own page (Wim, 2026-12-18): 1 the part's switch for this phone, 2
 * Herinneringen (synced: when they come), 3 the kinds and 4 the list, both for this phone.
 * Windows: NotifyPage in Settings.jsx.
 */
@Composable
private fun NotifyPage(part: NotifyPart, settings: PlannerSettings, calendars: List<CalendarInfo>, vm: PlannerViewModel) {
    val n = settings.notify
    val context = LocalContext.current
    val saved by vm.deviceNotify.collectAsState()
    val d = DeviceNotify.of(saved, settings)
    val lists = notifyLists(settings, calendars, vm)
    fun set(t: (NotifySettings) -> NotifySettings) = vm.updateSettings { it.copy(notify = t(it.notify)) }
    fun setD(t: (DeviceNotify) -> DeviceNotify) = vm.setDeviceNotify(t)
    val mark: @Composable () -> Unit = { DeviceMark() }
    val on = mainOn(d, part)
    MainSwitchRow(
        title = notifyTitle(part),
        checked = on,
        onChange = { v ->
            setD {
                when (part) {
                    NotifyPart.EVENTS -> it.copy(events = v)
                    NotifyPart.TASKS -> it.copy(tasks = v)
                    NotifyPart.ROUTINES -> it.copy(routines = v)
                    NotifyPart.TIMER -> it.copy(longRunning = v)
                }
            }
        },
        mark = { DeviceMark(if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) },
    )
    if (!on) {
        Spacer(Modifier.size(16.dp))
        return
    }
    val dot = { color: String? -> @Composable { ColorDot(hexColor(color), size = 20) } }
    when (part) {
        NotifyPart.EVENTS -> {
            SectionTitle(stringResource(R.string.notify_reminders))
            TileGroup {
                SettingRow(title = stringResource(R.string.notify_google_link), icon = Icons.AutoMirrored.Outlined.OpenInNew, onClick = {
                    context.openWeb("https://calendar.google.com/calendar/r/settings")
                })
                if (lists.birthdaysShown && d.birthdays) {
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
            if (lists.birthdaysShown) {
                Spacer(Modifier.size(8.dp))
                TileGroup {
                    SwitchRow(title = stringResource(R.string.calendar_birthdays), checked = d.birthdays, onChange = { v -> setD { it.copy(birthdays = v) } }, mark = mark)
                }
            }
            if (lists.cals.isNotEmpty()) {
                SectionTitle(stringResource(R.string.settings_calendars))
                TileGroup {
                    lists.cals.forEach { c ->
                        SwitchRow(title = c.name, checked = d.on(DeviceNotify.Kind.CAL, c.id), onChange = { v -> setD { it.with(DeviceNotify.Kind.CAL, c.id, v) } }, leading = dot(settings.cal[c.id]?.color ?: c.color), mark = mark)
                    }
                }
            }
        }
        NotifyPart.TASKS -> {
            SectionTitle(stringResource(R.string.notify_reminders))
            TileGroup {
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
            Spacer(Modifier.size(8.dp))
            TileGroup {
                SwitchRow(title = stringResource(R.string.notify_at_planning), checked = d.taskPlanning, onChange = { v -> setD { it.copy(taskPlanning = v) } }, mark = mark)
                SwitchRow(title = stringResource(R.string.notify_at_deadline), checked = d.taskDeadline, onChange = { v -> setD { it.copy(taskDeadline = v) } }, mark = mark)
            }
            if (settings.projects.isNotEmpty()) {
                SectionTitle(stringResource(R.string.notify_projects_sources))
                TileGroup {
                    settings.projects.forEach { p ->
                        val pOn = d.on(DeviceNotify.Kind.PROJECT, p.id)
                        SwitchRow(title = p.name, checked = pOn, onChange = { v -> setD { it.with(DeviceNotify.Kind.PROJECT, p.id, v) } }, leading = dot(p.color), mark = mark)
                        p.sources.forEach { src ->
                            SwitchRow(
                                title = src.title,
                                checked = pOn && d.on(DeviceNotify.Kind.SOURCE, src.key),
                                enabled = pOn,
                                onChange = { v -> setD { it.with(DeviceNotify.Kind.SOURCE, src.key, v) } },
                                leading = { Spacer(Modifier.width(20.dp)); ColorDot(hexColor(SourceColors.color(src) ?: p.color), size = 20) },
                                mark = mark,
                            )
                        }
                    }
                }
            }
        }
        NotifyPart.ROUTINES -> {
            Spacer(Modifier.size(16.dp))
            TileGroup {
                SwitchRow(title = stringResource(R.string.notify_low_supply), checked = d.routineSupply, onChange = { v -> setD { it.copy(routineSupply = v) } }, mark = mark)
            }
            if (lists.categories.isNotEmpty()) {
                SectionTitle(stringResource(R.string.routine_categories))
                TileGroup {
                    lists.categories.forEach { (name, color) ->
                        SwitchRow(title = name.ifEmpty { stringResource(R.string.routine_no_category) }, checked = d.on(DeviceNotify.Kind.CAT, name), onChange = { v -> setD { it.with(DeviceNotify.Kind.CAT, name, v) } }, leading = dot(color), mark = mark)
                    }
                }
            }
        }
        NotifyPart.TIMER -> {
            SectionTitle(stringResource(R.string.notify_reminders))
            TileGroup {
                val hours = n.longRunningHours.takeIf { it > 0 } ?: 8
                ChoiceRow(
                    title = stringResource(R.string.notify_after),
                    value = longLabel(hours),
                    options = NotifySettings.LONG_RUNNING.filter { it > 0 },
                    optionLabel = { longLabel(it) },
                    onChoose = { v -> set { it.copy(longRunningHours = v) } },
                    selected = hours,
                )
            }
        }
    }
    Spacer(Modifier.size(16.dp))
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

    // The main account's photo, as on the account button in the top bar (Wim, 2026-12-16).
    val avatar by vm.avatar.collectAsState()
    val photo = remember(avatar.image) {
        avatar.image?.let { bytes -> runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
    }
    TileGroup {
        AccountTile(
            place = Place.GOOGLE,
            name = main.label ?: Format.service(res, Service.GOOGLE),
            onClick = if (signedIn) ({ onOpenGoogle(Accounts.MAIN) }) else null,
            leading = photo?.takeIf { signedIn }?.let { p -> { Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(CircleShape)) } },
            status = when (main.status) {
                // What this account is for (Wim, 2026-12-16: "Hiermee meld je aan bij Planner").
                AccountStatus.CONNECTED -> stringResource(R.string.account_main_sign_in) + if (gttOn(null, main.label)) " · " + stringResource(R.string.gtt_row_on) else ""
                AccountStatus.EXPIRED -> stringResource(R.string.account_expired)
                AccountStatus.DISCONNECTED -> stringResource(R.string.account_disconnected)
            },
            error = main.status == AccountStatus.EXPIRED,
        ) {
            when (main.status) {
                AccountStatus.CONNECTED -> TextButton(onClick = { signOut = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_out)) }
                AccountStatus.EXPIRED -> {
                    TextButton(onClick = { onSignIn(Service.GOOGLE) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_in_again)) }
                    // Also without signing in again first (audit 2026-12-23, round 4).
                    TextButton(onClick = { signOut = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_sign_out)) }
                }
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
        // What still waits is sent now; the number that is left counts down while the question stands.
        LaunchedEffect(Unit) { vm.sendWaiting() }
        val queued by vm.waiting.collectAsState()
        val unsent by vm.unsent.collectAsState()
        val waiting = queued + unsent
        ConfirmDialog(
            title = stringResource(R.string.sign_out_title),
            text = stringResource(R.string.sign_out_body) + if (waiting > 0) "\n\n" + pluralStringResource(R.plurals.sign_out_unsent, waiting, waiting) else "",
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
    var forget by rememberSaveable { mutableStateOf(false) }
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
    if (acct == Accounts.MAIN) {
        Spacer(Modifier.height(24.dp))
        TileGroup {
            SettingRow(title = stringResource(R.string.forget_row)) {
                TextButton(
                    onClick = { forget = true },
                    shapes = ButtonDefaults.shapes(),
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.action_delete)) }
            }
        }
    }
    if (forget) {
        // What waits goes to its own service first; what can't be sent is lost with the sign-out.
        LaunchedEffect(Unit) { vm.sendWaiting() }
        val queued by vm.waiting.collectAsState()
        val unsent by vm.unsent.collectAsState()
        val waiting = queued + unsent
        ConfirmDialog(
            title = stringResource(R.string.forget_title),
            text = stringResource(R.string.forget_body) + if (waiting > 0) "\n\n" + pluralStringResource(R.plurals.sign_out_unsent, waiting, waiting) else "",
            confirm = stringResource(R.string.action_delete),
            onConfirm = {
                forget = false
                busy = true
                vm.deleteServerData { busy = false }
            },
            onDismiss = { forget = false },
            destructive = true,
        )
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
internal fun servicePlace(service: Service): Place = when (service) {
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
private fun AccountTile(place: Place, name: String, status: String, error: Boolean, onClick: (() -> Unit)? = null, leading: (@Composable () -> Unit)? = null, actions: @Composable RowScope.() -> Unit) {
    // [onClick]: the account opens a page of its own (a Google account's). [leading]: the account's photo instead of the service's icon.
    Column(
        Modifier
            .fillMaxWidth()
            .tile(LocalTileColor.current)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(PaddingValues(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Full size here: it leads the tile as the icons of the other settings tiles do.
            if (leading != null) leading() else PlaceIcon(place, glyph = 24.dp)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, content = actions)
    }
}
