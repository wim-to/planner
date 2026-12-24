package to.wim.planner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.indication
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import to.wim.planner.data.model.Profile
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.filled.CalendarMonth as FilledCalendarMonth
import androidx.compose.material.icons.filled.TaskAlt as FilledTaskAlt
import androidx.compose.material.icons.filled.Repeat as FilledRepeat
import androidx.compose.material.icons.filled.Timer as FilledTimer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.IconToggleButton
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.CalendarViewDay
import androidx.compose.material.icons.outlined.CalendarViewMonth
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.CalendarViewMonth
import androidx.compose.material.icons.rounded.CalendarViewWeek
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.R
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.BlockMenu
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.EventMove
import to.wim.planner.data.model.EventTimer
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.ImportedEvent
import to.wim.planner.data.model.NewKind
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.QuickActions
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.SeriesScope
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.repo.Notice
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.calendar.DayDots
import to.wim.planner.ui.calendar.LocalRoutineMoment
import to.wim.planner.ui.calendar.MiniMonth
import to.wim.planner.ui.calendar.MiniMonthLayout
import to.wim.planner.ui.calendar.MonthView
import to.wim.planner.ui.calendar.RoutinePlanList
import to.wim.planner.ui.calendar.ScheduleView
import to.wim.planner.ui.calendar.TimeGrid
import to.wim.planner.ui.calendar.detectSidewaysDrag
import to.wim.planner.ui.components.BaseSnackbarHost
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.FilterSection
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.DiscardDialog
import to.wim.planner.ui.components.LabelOrIconChoice
import to.wim.planner.ui.components.LocalOpenForm
import to.wim.planner.ui.components.LocalSnackbars
import to.wim.planner.ui.components.OpenForm
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.dialogs.EventDialog
import to.wim.planner.ui.dialogs.EventTarget
import to.wim.planner.ui.dialogs.ImportSheet
import to.wim.planner.ui.dialogs.NewTimerSheet
import to.wim.planner.ui.dialogs.QuickAdd
import to.wim.planner.ui.dialogs.TaskDialog
import to.wim.planner.ui.dialogs.TaskSheet
import to.wim.planner.ui.dialogs.ScopeDialog
import to.wim.planner.ui.dialogs.TimeEntryDialog
import to.wim.planner.ui.dialogs.TimerPromptDialog
import to.wim.planner.ui.dialogs.TogglEntryDialog
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.routines.RoutineDialog
import to.wim.planner.ui.routines.RoutinesBoard
import to.wim.planner.ui.settings.SettingsPage
import to.wim.planner.ui.settings.SettingsScreen
import to.wim.planner.ui.tasks.FacetFilters
import to.wim.planner.ui.tasks.PanelFilterSheet
import to.wim.planner.ui.tasks.TaskDatesChoice
import to.wim.planner.ui.tasks.TaskScopeChoice
import to.wim.planner.ui.tasks.TasksPanel
import to.wim.planner.ui.tasks.TimePeriodChoice
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.ui.theme.Motion
import to.wim.planner.ui.theme.RefreshBox
import to.wim.planner.ui.theme.readableWidth
import to.wim.planner.ui.theme.rememberReducedMotion
import to.wim.planner.ui.theme.scrimAlpha
import to.wim.planner.ui.time.TimeBoard
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarOpen
import to.wim.planner.viewmodel.CalendarRange
import to.wim.planner.viewmodel.MainTab
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.TasksGroup
import to.wim.planner.viewmodel.ViewState
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sign

/** The peer views, in the menus' order ([CalView.MENU]), with their outlined and selected (Rounded, filled) icons. */
private data class ViewOption(val view: CalView, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val VIEWS = CalView.MENU.map { v ->
    when (v) {
        CalView.DAY -> ViewOption(v, R.string.view_day, Icons.Outlined.CalendarViewDay, Icons.Rounded.CalendarViewDay)
        CalView.THREE_DAYS -> ViewOption(v, R.string.view_3day, Icons.Outlined.ViewWeek, Icons.Rounded.ViewWeek)
        CalView.WEEK -> ViewOption(v, R.string.view_week, Icons.Outlined.CalendarViewWeek, Icons.Rounded.CalendarViewWeek)
        CalView.MONTH -> ViewOption(v, R.string.view_month, Icons.Outlined.CalendarViewMonth, Icons.Rounded.CalendarViewMonth)
        CalView.SCHEDULE -> ViewOption(v, R.string.view_schedule, Icons.Outlined.ViewAgenda, Icons.Rounded.ViewAgenda)
    }
}

/** The corners of the timer bar, as [AppShapes.Group]; folded to a pill they grow to half its height. */
private val BAR_CORNER = 24.dp

/** Room under a list's last row for "+" (56dp and its 16dp margins). */
private val FAB_SPACE = 88.dp

/**
 * How much of the drawer under the calendar shows on a phone while it is folded shut: its handle
 * ([DRAWER_HANDLE]) and the row with the project chips and the filter (48dp and 8dp under it),
 * nothing of the list itself.
 */
private val SHEET_PEEK = 96.dp

/** The drawer's handle area: the 4dp line with 18dp above and under it. */
private val DRAWER_HANDLE = 40.dp

/** The height of Material's bottom navigation bar (without the system's navigation area). */
private val NAV_BAR = 80.dp

/** How much of the screen's height the half open list under the calendar takes. */
private const val SHEET_HALF = 0.55f

/** The four places in the bottom navigation (Wim, 2026-12-16): their name, icon and the filled icon when selected. */
private data class NavPlace(val tab: MainTab, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val NAV_PLACES = listOf(
    NavPlace(MainTab.CALENDAR, R.string.main_calendar, Icons.Outlined.CalendarMonth, Icons.Filled.FilledCalendarMonth),
    NavPlace(MainTab.TASKS, R.string.tasks, Icons.Outlined.TaskAlt, Icons.Filled.FilledTaskAlt),
    NavPlace(MainTab.ROUTINES, R.string.main_routines, Icons.Outlined.Repeat, Icons.Filled.FilledRepeat),
    NavPlace(MainTab.TIME, R.string.time, Icons.Outlined.Timer, Icons.Filled.FilledTimer),
)

/** The largest text scale the places' names follow: larger, "Kalender" broke in two and pushed its icon out of the bar. */
private const val NAV_MAX_SCALE = 1.3f

@Composable
private fun NavLabel(label: Int) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(NAV_MAX_SCALE))) {
        Text(stringResource(label), maxLines = 1, softWrap = false)
    }
}

/** The bottom navigation on a phone: Calendar, Tasks, Routines, Time. */
@Composable
private fun PlannerNavBar(main: MainTab, onChoose: (MainTab) -> Unit) {
    NavigationBar {
        NAV_PLACES.forEach { p ->
            val on = p.tab == main
            NavigationBarItem(
                selected = on,
                onClick = { onChoose(p.tab) },
                icon = { Icon(if (on) p.selectedIcon else p.icon, null) },
                label = { NavLabel(p.label) },
            )
        }
    }
}

/** The same four places as a rail at the side of a wide screen. */
@Composable
private fun PlannerNavRail(main: MainTab, onChoose: (MainTab) -> Unit) {
    NavigationRail {
        Spacer(Modifier.weight(1f))
        NAV_PLACES.forEach { p ->
            val on = p.tab == main
            NavigationRailItem(
                selected = on,
                onClick = { onChoose(p.tab) },
                icon = { Icon(if (on) p.selectedIcon else p.icon, null) },
                label = { NavLabel(p.label) },
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * The planner: the calendar with one list under it (a sheet on a phone) or beside it (a tablet):
 * Taken, Tijd or Routines. The list has three positions on a phone: shut (only its buttons), half
 * open (a short list to drag from) and opened over the whole screen ([MainTab]); no tabs (Wim, 2026-12-15).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: PlannerViewModel, onSignIn: (Service) -> Unit) {
    val res = LocalResources.current
    val settings by vm.settings.collectAsState()
    val state by vm.state.collectAsState()
    val refreshShown by vm.refreshShown.collectAsState()
    val view by vm.view.collectAsState()
    // The minute, not the running timer's seconds: only the timer's own clock redraws every second.
    val now by vm.minute.collectAsState()
    val accounts by vm.accountStates.collectAsState()
    val offline by vm.offline.collectAsState()
    val waiting by vm.waiting.collectAsState()
    val prompt by vm.prompt.collectAsState()
    val target by vm.openTarget.collectAsState()
    val shared by vm.shared.collectAsState()
    val calendarOpen by vm.calendarOpen.collectAsState()
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val routinesNow by vm.routines.collectAsState()
    // Routine moments show only when the routines are set up (planned moments are in Notion).
    val routineList = if (vm.routinesReady()) routinesNow.list else emptyList()
    val routinesReady = vm.routinesReady()
    // Loaded once at the start too, for the moments planned in the calendar.
    LaunchedEffect(routinesReady) { if (routinesReady && !routinesNow.loaded && !routinesNow.loading) vm.loadRoutines() }
    // The calendar's filter: this device's choice, else the synced default (Wim, 2026-12-16).
    val calIds = remember(state.data.calendars) { state.data.calendars.map { it.id } }
    val calHidden = remember(view.calFilter, settings, calIds) { PanelFilter.calendarHidden(view.calFilter, settings, calIds) }
    val model = remember(state, settings, now, zone, calHidden, routineList, routinesNow.all, routinesNow.series) {
        CalendarModel(state, settings, now, zone, calHidden, routineList, routinesNow.all, routinesNow.series)
    }
    // The same list while the days stay the same, so the calendar is not drawn again for any other change of the view.
    val days = remember(view.view, view.anchor, settings.weekStart, view.scheduleWeeks) { CalendarRange.days(view.view, view.anchor, settings.weekStart, view.scheduleWeeks) }
    val today = Dates.dayOf(now, zone)
    // Vandaag shows only while today is out of view (Wim, 2026-12-15); Planning's list tells whether today's row is on screen.
    var scheduleToday by remember { mutableStateOf(true) }
    val todayShown = if (view.view == CalView.SCHEDULE) scheduleToday else CalendarRange.todayInView(view.view, view.anchor, days, today)
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbars.current?.state ?: remember { SnackbarHostState() }
    val drag = remember { DragController() }
    val root = remember { arrayOfNulls<LayoutCoordinates>(1) }

    // Which panel is open is kept through a rotation (rememberKept), so an open form stays open.
    var eventTarget by rememberKept { mutableStateOf<EventTarget?>(null) }
    var taskOpen by rememberKept { mutableStateOf<Task?>(null) }
    // The forms that something outside the screen can replace, and what waits for "Wijzigingen weggooien?".
    val eventForm = remember { OpenForm() }
    val taskForm = remember { OpenForm() }
    val entryForm = remember { OpenForm() }
    val addForm = remember { OpenForm() }
    val routineForm = remember { OpenForm() }
    // Counts the new task forms opened from outside, so each one starts empty.
    var addSeq by rememberSaveable { mutableIntStateOf(0) }
    var replaceAsk by remember { mutableStateOf<(() -> Unit)?>(null) }
    val replacing = { form: OpenForm, same: Boolean, open: () -> Unit -> if (form.dirty && !same) replaceAsk = open else open() }
    val openTarget = { to: EventTarget ->
        val key = { x: EventTarget? -> (x as? EventTarget.Existing)?.event?.key ?: x }
        // Its own reminder while it is open: the form stays on the event as it was opened, else it would
        // save what changed elsewhere meanwhile back to how it was (audit 2026-12-22, round 18).
        if (key(eventTarget) != key(to)) replacing(eventForm, false) { eventTarget = to }
    }
    // Opened with a row's calendar button: the task's planning picker opens at once.
    var taskPlan by rememberKept { mutableStateOf(false) }
    // Opened with Voltooien on a reminder: "Taak voltooien?" shows at once over the task.
    var taskComplete by rememberKept { mutableStateOf(false) }
    // Counts each Voltooien so the question also shows when that task (or another) is already open.
    var completeAsk by rememberKept { mutableIntStateOf(0) }
    // Alles voltooien on a combined reminder: its tasks, for "N taken voltooien?".
    var completeMany by remember { mutableStateOf<List<Task>?>(null) }
    // Several events from a calendar file, to pick from.
    var importList by rememberKept { mutableStateOf<List<ImportedEvent>?>(null) }
    var entryOpen by rememberKept { mutableStateOf<TimeEntry?>(null) }
    // "+" → Timer (start now), a time picked in the calendar (the "+" choice at that time) and Timer at that time.
    var newTimer by rememberKept { mutableStateOf(false) }
    // The task the new-timer form is filled in with (the play button in a task's panel).
    var newTimerTask by rememberKept { mutableStateOf<Task?>(null) }
    // A timer from an event's "Timer starten": its project, title and task (EventTimer).
    var newTimerEvent by rememberKept { mutableStateOf<EventTimer.Start?>(null) }
    var newAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // From the block menu: the event to make a time slot of, and whether it is converted (else cloned).
    // The end of a stretch marked in the calendar (long press and drag); null after a tap.
    var newEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    // A tap on the all-day row: [newAt] is that day's midnight and the new item is for the whole day.
    var newAllDay by rememberSaveable { mutableStateOf(false) }
    /** The time a new timer's form opens with: the stretch marked in the calendar, an hour after a tap. */
    var timerAt by rememberKept { mutableStateOf<Pair<Long, Long>?>(null) }
    var pageGone by rememberSaveable { mutableStateOf(false) }
    var quickAdd by rememberKept { mutableStateOf<QuickAdd?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // The page Settings opens on (the Routines tab's setup opens Routines).
    var settingsStart by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // The routine whose form is open: its id, or "" for a new one.
    var routineOpen by rememberKept { mutableStateOf<String?>(null) }
    // A new routine made at a time picked in the calendar is planned there ("yyyy-MM-dd" + " HH:mm", or the day alone).
    var routineNewAt by rememberKept { mutableStateOf<String?>(null) }
    // A routine moment's menu, and Inplannen… for a routine (and the moment it moves).
    // A routine opened from its moment in the calendar, or with a row's calendar button.
    var routineMoment by rememberKept { mutableStateOf<CalMoment?>(null) }
    var routinePlan by rememberKept { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf(false) }
    val main = view.main
    // The filter sheet open for Taken (0), Tijd (1), the calendar (2) or Routines (3), or none.
    var panelFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    var fabOpen by rememberSaveable { mutableStateOf(false) }
    // The lists of Taken, Routines and Tijd.
    val tasksList = rememberLazyListState()
    val routinesList = rememberLazyListState()
    val timeList = rememberLazyListState()
    // How far a snackbar stays above the bottom of the tab's screen: over "+" while it shows, so
    // "Ongedaan maken" is never under it (an AI tester on a small phone, 2026-12-10).
    var snackLift by remember { mutableIntStateOf(0) }
    // A widget's "+": the choice what to make, with no time picked.
    var chooseNew by rememberSaveable { mutableStateOf(false) }
    var monthOpen by rememberSaveable { mutableStateOf(false) }
    // The month view has no folded-out month of its own.
    LaunchedEffect(view.view) { if (view.view == CalView.MONTH) monthOpen = false }
    // The block menu's actions, from a long press in the calendar or the event's own screen.
    val blockAction = { e: CalEvent, a: BlockMenu.Action ->
        when (a) {
            BlockMenu.Action.SPLIT -> vm.splitSlot(e)
            BlockMenu.Action.FIT -> vm.fitSlot(e)
        }
    }
    var moveAsk by rememberKept { mutableStateOf<Triple<CalEvent, Long, Long>?>(null) }
    var moveScope by rememberKept { mutableStateOf<SeriesScope?>(null) }
    // A repeating event asks which ones move, one with guests whether to tell them (as in its form and on the PC).
    val moveEvent = { e: CalEvent, start: Long, end: Long ->
        val may = e.organizerSelf && state.data.calendars.any { it.id == e.calendarId && it.writable }
        moveScope = if (may && e.recurringEventId != null) null else SeriesScope.THIS
        if (may && (e.recurringEventId != null || e.guests.isNotEmpty())) moveAsk = Triple(e, start, end) else vm.moveEvent(e, start, false, end)
    }

    // Notifications, widgets, launcher shortcuts and the share sheet open a panel here.
    LaunchedEffect(target, state.data, routinesNow.loaded) {
        val t = target ?: return@LaunchedEffect
        val (kind, id) = t.substringBefore(':') to t.substringAfter(':', "")
        when (kind) {
            "event" -> {
                val ev = state.data.events.firstOrNull { it.key == id }
                // Outside the loaded weeks (a birthday's reminder far ahead): read by itself.
                if (ev != null) openTarget(EventTarget.Existing(ev)) else if (state.data.updatedAt != null) vm.openEvent(id)
            }
            "task" -> state.data.tasks.firstOrNull { it.id == id }?.let {
                replacing(taskForm, taskOpen?.id == id && !taskPlan) { taskPlan = false; taskComplete = false; taskOpen = it }
            }
            // Voltooien on a reminder (QuickActions.completeTarget): the task with "Taak voltooien?",
            // several with one question for all; a task done or gone meanwhile is left out.
            "complete" -> {
                val tasks = QuickActions.completeIds(id).mapNotNull { i -> state.data.tasks.firstOrNull { it.id == i && vm.canComplete(it) } }
                if (tasks.size == 1) {
                    replacing(taskForm, false) {
                        taskPlan = false
                        taskComplete = true
                        completeAsk++
                        taskOpen = tasks[0]
                    }
                } else if (tasks.size > 1) {
                    completeMany = tasks
                }
            }
            // A routine row of a widget opens the routine, as a task row opens the task.
            "routine" -> if (routinesNow.loaded) {
                Routines.fromTarget(id, routinesNow.list, routinesNow.all, vm.routineNow(), routinesNow.series)?.let { (r, m) ->
                    replacing(routineForm, routineOpen == r.id) {
                        routinePlan = false
                        routineMoment = m
                        routineOpen = r.id
                    }
                }
            }
            "time" -> (state.data.entries + state.toggl).firstOrNull { it.id == id }?.let { e -> replacing(entryForm, entryOpen?.id == id) { entryOpen = e } }
            "play" -> state.data.tasks.firstOrNull { it.id == id }?.let { vm.startTimer(it.projectId, it.title, it) }
            // The launcher shortcuts (notify/Shortcuts.kt), the widgets and the watch: the list opened over the whole screen.
            "tab" -> MainTab.entries.firstOrNull { it.id == id }?.let { vm.setMain(it) }
            "timer" -> if (id == "stop") state.data.running?.let { run -> if (Toggl.togglId(run.id) != null) vm.stopTogglTimer(run) else vm.stopTimer(run) }
            "day" -> runCatching { java.time.LocalDate.parse(id) }.getOrNull()?.let {
                // A day is the calendar's: a list open over the whole screen makes room.
                vm.setMain(MainTab.CALENDAR)
                vm.openDay(it)
            }
            // A widget's "+" asks first what to make, as "+" in the app.
            "new" -> if (id == NewKinds.CHOOSE) chooseNew = true else when (NewKinds.ofTarget(id)) {
                NewKind.EVENT -> openTarget(EventTarget.New(Dates.at(Dates.dayOf(now, zone), Dates.minuteOfDay(now, zone) / 60 * 60 + 60, zone), false))
                NewKind.SLOT -> openTarget(EventTarget.New(Dates.at(Dates.dayOf(now, zone), Dates.minuteOfDay(now, zone) / 60 * 60 + 60, zone), true))
                NewKind.TIMER -> newTimer = true
                NewKind.TASK -> replacing(addForm, false) { addSeq++; quickAdd = QuickAdd() }
                NewKind.ROUTINE -> replacing(routineForm, routineOpen == "") { routineOpen = "" }
                null -> Unit
            }
        }
        if (kind == "routine") { if (routinesNow.loaded || !vm.routinesReady()) vm.consumeTarget() } else if (kind == "new" || kind == "day" || kind == "tab" || state.data.updatedAt != null) vm.consumeTarget()
    }
    LaunchedEffect(shared) {
        shared?.let { replacing(addForm, false) { addSeq++; quickAdd = QuickAdd(it.first, it.second) } }
        vm.consumeShared()
    }
    // A calendar file or link opened with or shared to Planner.
    LaunchedEffect(calendarOpen) {
        when (val o = calendarOpen ?: return@LaunchedEffect) {
            is CalendarOpen.New -> {
                val one = o.events.singleOrNull()
                if (one != null) openTarget(EventTarget.New(one.start, false, one.end, imported = one)) else importList = o.events
            }
            is CalendarOpen.Event -> openTarget(EventTarget.Existing(o.event))
            is CalendarOpen.Subscribe -> context.openWeb(o.url)
        }
        vm.consumeCalendarOpen()
    }
    LaunchedEffect(Unit) {
        // Counts the messages, so one that was replaced knows a newer one took its place.
        var shown = 0
        // A stop that failed: the timer keeps running, so its message stays until Retry or it is
        // dismissed. Another message shows over it; it comes back after that one.
        var failedStop: Notice.StopFailed? = null
        fun showFailedStop(n: Notice.StopFailed, text: String) {
            failedStop = n
            val mine = shown
            scope.launch {
                val r = snackbar.showSnackbar(text, res.getString(R.string.action_retry), withDismissAction = true, duration = SnackbarDuration.Indefinite)
                if (shown != mine) return@launch
                failedStop = null
                if (r == SnackbarResult.ActionPerformed) vm.retry { n.retry() }
            }
        }
        vm.notices.collect { n ->
            if (n is Notice.PageGone) {
                pageGone = true
                return@collect
            }
            val text = Format.notice(res, n) ?: return@collect
            shown++
            val mine = shown
            if (n is Notice.StopFailed) {
                snackbar.currentSnackbarData?.dismiss()
                showFailedStop(n, text)
                return@collect
            }
            val undo: (suspend () -> Unit)? = when (n) {
                is Notice.Planned -> n.undo ?: ({ vm.repo.planTask(n.task, n.previous, quiet = true); Unit })
                is Notice.Unplanned -> n.undo ?: ({ vm.repo.planTask(n.task, n.previous, quiet = true); Unit })
                is Notice.EventMoved -> n.undo
                is Notice.Merged -> n.undo
                is Notice.SlotAction -> n.undo
                is Notice.EventDeleted -> n.undo
                is Notice.TaskSaved -> n.undo
                is Notice.EventSaved -> n.undo
                is Notice.EventCreated -> n.undo
                is Notice.SlotMade -> n.undo
                is Notice.SlotCreated -> n.undo
                is Notice.TaskCreated -> n.undo
                is Notice.NoteChanged -> n.undo
                is Notice.TimerSaved -> n.undo
                is Notice.TimerStopped -> n.undo
                is Notice.TaskCompleted -> n.undo
                is Notice.TasksCompleted -> n.undo
                is Notice.RoutineTicked -> n.undo
                is Notice.RoutineAutoTicked -> n.undo
                is Notice.RoutinePlanned -> n.undo
                is Notice.RoutineReopened -> n.undo
                is Notice.RoutineSaved -> n.undo
                is Notice.RoutineRestocked -> n.undo
                else -> null
            }
            snackbar.currentSnackbarData?.dismiss()
            scope.launch {
                if (undo == null) {
                    snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
                } else {
                    // "Ongedaan maken" stays 6 seconds.
                    val r = withTimeoutOrNull(6000) { snackbar.showSnackbar(text, res.getString(R.string.action_undo), duration = SnackbarDuration.Indefinite) }
                    if (r == null && shown == mine) snackbar.currentSnackbarData?.dismiss()
                    if (r == SnackbarResult.ActionPerformed) vm.undo(undo)
                }
                if (shown == mine) failedStop?.let { showFailedStop(it, Format.notice(res, it) ?: return@let) }
            }
        }
    }

    drag.onDrop = { item, hit ->
        when (item) {
            is DragItem.TaskItem -> when (hit) {
                is DropHit.Time -> vm.dropTask(item.task, hit.start, hit.hostKey, hit.index, hit.snapKey)
                is DropHit.AllDay -> vm.planAllDay(item.task, hit.day)
                is DropHit.Day -> {
                    val at = if (vm.repo.planAccess(item.task) == to.wim.planner.data.model.GtaskTimes.Access.ALL) Planning.keepTimeOnDay(item.task, hit.day, zone) else null
                    if (at != null) vm.dropTask(item.task, at, null, null) else vm.planAllDay(item.task, hit.day)
                }
                DropHit.Taken -> if (item.task.ps != null) vm.unplan(item.task)
                DropHit.Routines, DropHit.Cancel, null -> {}
            }
            is DragItem.RoutineItem -> when (hit) {
                is DropHit.Time -> {
                    val at = java.time.Instant.ofEpochMilli(hit.start).atZone(zone)
                    vm.dropRoutine(item.routine, item.moment, at.toLocalDate(), "%02d:%02d".format(java.util.Locale.ROOT, at.hour, at.minute))
                }
                is DropHit.AllDay -> vm.dropRoutine(item.routine, item.moment, hit.day, null)
                is DropHit.Day -> vm.dropRoutine(item.routine, item.moment, hit.day, item.moment?.time)
                DropHit.Routines -> item.moment?.let { vm.unplanRoutine(it) }
                DropHit.Taken, DropHit.Cancel, null -> {}
            }
            // A project from Tijd's list: a new time slot of that project.
            is DragItem.ProjectItem -> {
                val nextHour = { day: LocalDate -> Dates.nextHour(now, zone, day) }
                when (hit) {
                    is DropHit.Time -> vm.dropProject(item.project.id, hit.start, item.minutes)
                    // A day without an hour: the form, on that day.
                    is DropHit.AllDay -> openTarget(EventTarget.New(nextHour(hit.day), true, project = item.project.id))
                    is DropHit.Day -> openTarget(EventTarget.New(nextHour(hit.day), true, project = item.project.id))
                    DropHit.Taken, DropHit.Routines, DropHit.Cancel, null -> {}
                }
            }
            is DragItem.EventItem -> {
                // A time in the grid, or a day in the all-day row: an all-day event starts on that
                // day and keeps its days, a timed one keeps its times (as on Windows and the website).
                val e = item.event
                val times = when (hit) {
                    is DropHit.Time -> hit.start to hit.start + (e.end - e.start)
                    is DropHit.AllDay -> if (e.allDay) EventMove.startOn(e, hit.day, zone) else EventMove.shiftDays(e, java.time.temporal.ChronoUnit.DAYS.between(Dates.dayOf(e.start, zone), hit.day), zone)
                    is DropHit.Day -> if (e.allDay) EventMove.startOn(e, hit.day, zone) else EventMove.shiftDays(e, java.time.temporal.ChronoUnit.DAYS.between(Dates.dayOf(e.start, zone), hit.day), zone)
                    else -> null
                }
                if (times != null && times.first != e.start) {
                    moveEvent(e, times.first, times.second)
                }
            }
        }
    }

    // Private mode: a private item shows without its details and doesn't open (Wim, 2026-12-15).
    // A form can lie under what is tapped (a reminder's event over a half-changed task, a widget's "+"
    // over a new event): one with unsaved changes asks first (audit 2026-12-22, round 20).
    val openEvent = { e: CalEvent -> openTarget(EventTarget.Existing(e)) }
    val openTask = { t: Task -> replacing(taskForm, taskOpen?.id == t.id && !taskPlan) { taskPlan = false; taskComplete = false; taskOpen = t } }
    val openEntry = { e: TimeEntry -> replacing(entryForm, entryOpen?.id == e.id) { entryOpen = e } }
    // A timer that started opens its own screen, also after a single tap on ▶ (Wim, 2026-12-11).
    // A form with unsaved changes stays, as on the PC (panelAfterStart): the timer bar shows the timer.
    LaunchedEffect(Unit) { vm.started.collect { e -> if (!taskForm.dirty && !entryForm.dirty) { taskOpen = null; entryOpen = e } } }
    val play = { t: Task -> vm.startTimer(t.projectId, t.title, t) }
    // The days the task groups show one by one; in the month view the week of the chosen day (as on Windows and the web).
    // Timer in "+": Notion connected and a project with time tracking set up.
    val running = model.data.running
    val accountLists by vm.accountLists.collectAsState()
    val connectedAcct = { service: Service, acct: String? ->
        accountLists[service].orEmpty().any { it.acct == (acct ?: Accounts.defaultAcct(service)) && it.status == AccountStatus.CONNECTED }
    }
    // A Notion time database or Toggl Track, with its account connected.
    val canTime = NewKinds.canTrackTime(settings.projects, { connectedAcct(Service.NOTION, it) }, { connectedAcct(Service.TOGGL, it) })
    // Routine in "+" and at a time picked in the calendar, where the new routine is planned (Wim, 2026-12-14).
    val kinds = NewKinds.offered(canTime)
    val kindsAt = kinds
    // "+" (no time: the next hour, a timer starts now) or the choice at a time picked in the calendar.
    // [day]: the day "+" in Kalender makes it on, the one shown rather than today (Wim, 2026-12-09).
    val onNew = { kind: NewKind, at: Long?, day: LocalDate? ->
        fabOpen = false
        chooseNew = false
        val end = newEnd.takeIf { at != null }
        val allDay = newAllDay && at != null
        newAt = null
        newEnd = null
        newAllDay = false
        val start = at ?: Dates.nextHour(now, zone, day)
        // "+" on another day than today: a new task is planned for that day (the whole day).
        val otherDay = day?.takeIf { at == null && it != Dates.dayOf(now, zone) }
        when (kind) {
            NewKind.EVENT -> openTarget(EventTarget.New(start, false, end, allDay = allDay))
            NewKind.SLOT -> openTarget(EventTarget.New(start, true, end))
            // A time picked in the calendar is the new task's planning, as on the PC.
            // A tap (no drag) picks a moment: the task has only a start (Wim, 2026-12-04).
            NewKind.TASK -> replacing(addForm, false) {
                addSeq++
                quickAdd = when {
                    at != null -> QuickAdd(start = at, end = end, allDay = allDay)
                    otherDay != null -> QuickAdd(start = Dates.startOfDay(otherDay, zone), end = Dates.startOfDay(otherDay.plusDays(1), zone), allDay = true)
                    else -> QuickAdd()
                }
            }
            NewKind.TIMER -> if (at == null || NewKinds.timerStartsNow(at)) newTimer = true else timerAt = NewKinds.pickedRange(at, end)
            NewKind.ROUTINE -> if (vm.routinesReady()) {
                replacing(routineForm, routineOpen == "") {
                    routineNewAt = at?.let { a -> Dates.dayOf(a, zone).toString() + if (allDay) "" else " " + Dates.minuteOfDay(a, zone).let { m -> "%02d:%02d".format(java.util.Locale.ROOT, m / 60, m % 60) } }
                    routineOpen = ""
                }
            } else {
                settingsStart = SettingsPage.ROUTINES
                showSettings = true
            }
        }
    }
    run {
        // Shut or half open is remembered on this device (Wim, 2026-12-15), also after a list was opened
        // over the whole screen: lowering it from there leaves the sheet half open.
        // The calendar stays built while another tab shows (KeepTabs), so the sheet keeps its own state.
        val sheet = rememberBottomSheetScaffoldState(
            rememberStandardBottomSheetState(initialValue = if (view.sheetOpen) SheetValue.Expanded else SheetValue.PartiallyExpanded, skipHiddenState = true),
        )
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { root[0] = it }) {
            val wide = maxWidth >= 840.dp
            // The views fit in the calendar's bar beside its icons only on a really wide screen: a
            // tablet held sideways has them in a row under the bar, as a phone (the AI testers lost
            // search and settings off the bar's end).
            val viewsInBar = wide && maxWidth >= VIEWS_IN_BAR_WIDTH
            // The list tab last chosen: on a phone it stays built under the calendar (KeepTabs).
            val lastList = remember { arrayOf(MainTab.TASKS) }
            if (main != MainTab.CALENDAR) lastList[0] = main
            val narrow = maxWidth < 400.dp
            // On a phone the timer bar folds to a pill while scrolling (TimerFold); a new timer opens it again.
            val barEntries by vm.timeBoard.collectAsState()
            val barTimer = Toggl.barTimer(running, barEntries.entries)?.id
            val inMonth = main == MainTab.CALENDAR && view.view == CalView.MONTH
            var timerFolded by rememberSaveable(barTimer) { mutableStateOf(TimerFold.start(inMonth)) }
            // Also when the month steps: a swipe folds an opened bar.
            LaunchedEffect(inMonth, view.anchor) { timerFolded = TimerFold.onView(timerFolded, inMonth) }
            val scrollFolds = remember { ScrollFolds { timerFolded = true } }
            // The timer bar leaves room at its right end for "+" on the same line (Wim, 2026-12-08).
            val fabBesideBar = FabPlacement.besideTimerBar(wide, main == MainTab.CALENDAR) && (main != MainTab.TIME || canTime)
            // A list opened over the whole screen: Taken | Tijd | Routines to change it, offline, search and
            // the button that brings the calendar back with the list half open under it. A list's own
            // filter sits at the end of its period row (Wim, 2026-12-15).
            val offlineShown = offline || waiting > 0
            // Tasks, Routines and Time: the place's name, then offline, search and settings (as the calendar's bar).
            val listBar: @Composable () -> Unit = {
                TopAppBar(
                    title = { Text(stringResource(NAV_PLACES.first { it.tab == lastList[0] }.label)) },
                    actions = {
                        // The list's own filter in the bar, as the calendar's (Wim, 2026-12-17); it filters only the list.
                        when (lastList[0]) {
                            MainTab.TIME -> if (settings.projects.any(TimePeriods::tracks)) FilterButton(true, view, settings) { panelFilter = 1 }
                            MainTab.ROUTINES -> if (routinesNow.list.isNotEmpty()) {
                                to.wim.planner.ui.routines.RoutinesFilterButton(to.wim.planner.viewmodel.ListDefaults.differs(MainTab.ROUTINES, view, settings)) { panelFilter = 3 }
                            }
                            else -> FilterButton(false, view, settings) { panelFilter = 0 }
                        }
                        if (offlineShown) OfflineIndicator(offline, waiting, state.data.onlineAt ?: state.data.updatedAt, vm::pullToRefresh)
                        IconTooltip(stringResource(R.string.search)) { IconButton(onClick = { search = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search)) } }
                        SettingsButton(vm) { showSettings = true }
                    },
                )
            }
            // The month is cut short when the buttons beside it leave no room for it in full
            // (a phone shows four, five with the offline sign; a wide window has its own layout).
            val barIcons = if (offline || waiting > 0) 5 else 4
            val shortTitle = narrow || (!wide && Format.titleNeedsShort(Format.monthTitle(view.anchor, today), maxWidth.value, barIcons))
            // Reset zoom shows only while Dag, 3 dagen or Week is pinched away from the normal height.
            val calendarBar: @Composable () -> Unit = {
                TopAppBar(
                    title = {
                        // The month view already is a month: its title is only the month's name (Wim, 2026-12-05).
                        if (view.view == CalView.MONTH) {
                            Text(Format.monthTitle(view.anchor, today, short = shortTitle), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            // The period is the title; tapping it folds a month out below, as in Google Calendar.
                            val choose = stringResource(R.string.choose_date)
                            val turn by animateFloatAsState(if (monthOpen) 180f else 0f, label = "month-arrow")
                            Row(
                                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = choose) { monthOpen = !monthOpen }.padding(end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(Format.monthTitle(view.anchor, today, short = shortTitle), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                Icon(Icons.Rounded.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.graphicsLayer { rotationZ = turn })
                            }
                        }
                    },
                    actions = {
                        // A phone has the views as a row under this bar (calendarTop); the filter keeps its own icon.
                        // Reset zoom only while Dag, 3 dagen or Week is pinched away from the normal height,
                        // beside the views (as on the PC).
                        if (viewsInBar) {
                            ViewSwitch(view.view, vm::setView, Modifier.padding(end = 8.dp))
                        }
                        CalendarFilterButton(calIds, settings, calHidden) { panelFilter = 2 }
                        if (offline || waiting > 0) OfflineIndicator(offline, waiting, state.data.onlineAt ?: state.data.updatedAt, vm::pullToRefresh)
                        // On a phone Vandaag is at the end of the views' row (calendarTop); here an icon, only while today is out of view.
                        if (viewsInBar && !todayShown) IconTooltip(stringResource(R.string.today)) { IconButton(onClick = vm::today, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Today, contentDescription = stringResource(R.string.today)) } }
                        // On a phone a sideways swipe on the calendar goes to the previous or next period.
                        if (wide) {
                            IconTooltip(stringResource(R.string.previous)) { IconButton(onClick = { vm.step(false) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.ChevronLeft, contentDescription = stringResource(R.string.previous)) } }
                            IconTooltip(stringResource(R.string.next)) { IconButton(onClick = { vm.step(true) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.ChevronRight, contentDescription = stringResource(R.string.next)) } }
                        }
                        IconTooltip(stringResource(R.string.search)) { IconButton(onClick = { search = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search)) } }
                        SettingsButton(vm) { showSettings = true }
                    },
                )
            }
            // On a phone the views are a row of buttons under the bar (Wim, 2026-12-14). It stays while the
            // list under the calendar is half open: the calendar above it is still the one being planned in.
            val calendarTop: @Composable () -> Unit = {
                Column {
                    calendarBar()
                    if (!viewsInBar) {
                        // Planning - Maand - Week - 3 dagen - Dag, then Vandaag at the end of the row (Wim,
                        // 2026-12-16), instead of a floating button over the calendar. It stays in its place
                        // and is only dimmed (disabled) while today is already in view.
                        Row(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LabelOrIconChoice(
                                options = VIEWS,
                                selected = VIEWS.firstOrNull { it.view == view.view } ?: VIEWS.first { it.view == CalView.WEEK },
                                optionLabel = { stringResource(it.label) },
                                optionIcon = { o, on -> if (on) o.selectedIcon else o.icon },
                                onChoose = { vm.setView(it.view) },
                                groupLabel = stringResource(R.string.view_label),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(4.dp))
                            IconTooltip(stringResource(R.string.today)) {
                                IconButton(onClick = vm::today, enabled = !todayShown, shapes = IconButtonDefaults.shapes()) {
                                    Icon(Icons.Rounded.Today, contentDescription = stringResource(R.string.today))
                                }
                            }
                        }
                    }
                }
            }
            val topBar: @Composable () -> Unit = { if (main == MainTab.CALENDAR) calendarTop() else listBar() }
            // monthMax: the room the folded-out month may take. On a phone that is the space above the
            // Taken sheet's peek, so the sheet never covers its last week; on a very short screen it scrolls.
            val calendar: @Composable (Modifier, Dp) -> Unit = { mod, monthMax ->
                CompositionLocalProvider(LocalRoutineMoment provides { m: CalMoment -> routinePlan = false; routineMoment = m; routineOpen = m.routine.id }) {
                Column(mod) {
                    AnimatedVisibility(monthOpen, enter = expandVertically(), exit = shrinkVertically()) {
                        // A dot per colour of what is on a day: the shown events and planned tasks.
                        val dotItems = remember(model.data.events, model.data.tasks, model.viewSettings) {
                            model.data.events.filter(model::visible).map { Triple(it.start, it.end, model.eventColor(it)) } +
                                model.data.tasks.filter(model::taskDrawn).mapNotNull { t -> Planning.planOf(t, zone)?.let { p -> Triple(p.start, p.end, model.taskColor(t)) } }
                        }
                        MiniMonth(
                            view.anchor, today, settings.weekStart, onPick = { vm.setAnchor(it); monthOpen = false },
                            modifier = Modifier.heightIn(max = monthMax).verticalScroll(rememberScrollState()),
                            range = remember(view.view, view.anchor, settings.weekStart) { MiniMonthLayout.shownRange(view.view, view.anchor, settings.weekStart) },
                            dots = { d -> DayDots.colors(Dates.startOfDay(d, zone), Dates.startOfDay(d.plusDays(1), zone), dotItems, { it.first }, { it.second }, { it.third }) },
                        )
                    }
                    Errors(model, onSignIn, onRetry = vm::pullToRefresh)
                    RefreshBox(isRefreshing = refreshShown && !state.initial, onRefresh = vm::pullToRefresh, modifier = Modifier.weight(1f)) {
                        when (view.view) {
                            CalView.MONTH -> PeriodSwipe(enabled = !drag.dragging, onStep = vm::step, modifier = Modifier.fillMaxSize()) {
                                MonthView(
                                    days, view.anchor, model, drag, onOpenDay = vm::openDay,
                                    // Holding a day starts a new item for that whole day, as the all-day row (Wim, 2026-12-11).
                                    onCreateDay = { day -> newAt = Dates.startOfDay(day, zone); newEnd = Dates.startOfDay(day.plusDays(1), zone); newAllDay = true },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            // Planning scrolls on and on downwards, as Google Calendar's schedule: no sideways steps.
                            CalView.SCHEDULE -> ScheduleView(
                                days, model, onOpenDay = vm::openDay, onOpenEvent = openEvent, onOpenTask = openTask,
                                onEndReached = vm::extendSchedule, onStartReached = vm::earlierSchedule, toToday = view.todayRequest, modifier = Modifier.fillMaxSize(), drag = drag,
                                planAccess = { t -> vm.repo.planAccess(t) },
                                onTodayShown = { scheduleToday = it },
                            )
                            // Day, 3 days and week slide their day columns themselves, the hours stay put.
                            else -> TimeGrid(
                                days, model, drag, openEvent, openTask, openEntry,
                                onCreate = { start, end -> newAt = start; newEnd = end; newAllDay = false },
                                onCreateAllDay = { day -> newAt = Dates.startOfDay(day, zone); newEnd = Dates.startOfDay(day.plusDays(1), zone); newAllDay = true },
                                onOpenDay = vm::openDay,
                                onBlockAction = blockAction,
                                onResizeEvent = { e, end -> moveEvent(e, e.start, end) },
                                onResizeMoment = { m, minutes -> vm.dropRoutine(m.routine, m, java.time.LocalDate.parse(m.day), m.time, minutes) },
                                onStep = vm::step,
                                onShift = vm::shiftDays,
                                byDay = view.view == CalView.THREE_DAYS,
                                modifier = Modifier.fillMaxSize(),
                                zoom = view.gridZoom,
                                onZoom = vm::setGridZoom,
                            )
                        }
                    }
                    if (wide) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                }
                }
            }
            // The list under the calendar (a phone's sheet) or beside it (a tablet): Taken, Tijd or Routines,
            // to drag into the calendar. Its first row chooses the list, holds that list's filter and opens
            // it one step further. A planned task or routine dragged back onto its list leaves the calendar.
            // The routines in the one list with the tasks (when its Routines chip is on and they are set up).
            val todoRoutines = if (routinesReady) {
                val shown = routinesNow.list
                to.wim.planner.ui.tasks.TodoRoutines(
                    to.wim.planner.data.model.Routines.filter(shown, view.routinesFilter), routinesNow.all,
                    remember(model.now / 3_600_000) { vm.routineNow() },
                    remember(settings.routineOrder, settings.routineCatOrder) { to.wim.planner.data.model.RoutineOrder.of(settings) },
                    onOpen = { r -> routineMoment = null; routinePlan = false; routineOpen = r.id },
                    onPlan = { r -> routineMoment = null; routinePlan = true; routineOpen = r.id },
                    onTick = { r, st -> vm.tickRoutine(r, st) },
                    weekStart = settings.weekStart,
                )
            } else null
            // Taken per project shows each project's weekly goal under its heading.
            val taskGoals = if (view.tasksGroup == TasksGroup.PROJECT) to.wim.planner.ui.time.rememberTimeData(model, vm, view).goals.rows else emptyMap()
            // The calendar's drawer (Wim, 2026-12-16): the projects as chips to drag into the calendar, then
            // the tasks and routines in one list by Late / Today / This week. No switches or filters: the
            // tabs Tasks and Routines are where lists are sorted and filtered.
            val weekGoals = to.wim.planner.ui.time.rememberTimeData(model, vm, view.copy(timeStatsPeriod = to.wim.planner.data.model.TimePeriod())).goals.rows
            val drawerProjects = settings.projects.filter { PanelFilter.projectKey(it.id) !in calHidden }
            val lists: @Composable (Modifier) -> Unit = { mod ->
                val head: @Composable () -> Unit = {
                    // The drawer's own filter at the end of the chips' row (Wim, 2026-12-16).
                    Row(Modifier.padding(bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        to.wim.planner.ui.tasks.ProjectChips(
                            drawerProjects, weekGoals, drag,
                            onTap = { p -> openTarget(EventTarget.New(Dates.nextHour(now, zone), true, project = p.id)) },
                            modifier = Modifier.weight(1f),
                        )
                        DrawerFilterButton(PanelFilter.drawerChanged(settings, calIds, calHidden)) { panelFilter = 4 }
                    }
                }
                TasksPanel(model, drag, openTask, play, onSetup = { showSettings = true }, onRetry = vm::reload, filter = to.wim.planner.data.model.PanelTaskFilter(), group = TasksGroup.DEADLINE, goals = emptyMap(), modifier = mod, header = head, onComplete = { t, status -> vm.completeTask(t, status) }, canComplete = vm::canComplete, completeChoices = vm::completeChoices,
                    routines = todoRoutines, drawerHidden = PanelFilter.drawerPart(calHidden),
                    onPlan = { t -> replacing(taskForm, false) { taskComplete = false; taskPlan = true; taskOpen = t } }, canPlan = { t -> vm.repo.planAccess(t) != to.wim.planner.data.model.GtaskTimes.Access.NONE },
                    folded = view.tasksCollapsed, onFold = { k, shut -> vm.setFolded(to.wim.planner.data.model.FoldList.TASKS, k, shut) })
            }
            // Taken opened over the whole screen: the task list, with its own filter (on the list's row) and new task ("+").
            val tasksTab: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    RefreshBox(isRefreshing = refreshShown && !state.initial, onRefresh = vm::pullToRefresh, modifier = Modifier.weight(1f)) {
                        // The tab's top (the list's row and the summary) slides away with the list
                        // and comes back on the first scroll up, the same on Taken, Routines and Tijd.
                        // The period row stays; the summary is the list's first row and scrolls with it (Wim, 2026-12-16).
                        Column(Modifier.fillMaxHeight().readableWidth()) {
                            TasksPanel(
                                model, drag, openTask, play, onSetup = { showSettings = true }, onRetry = vm::reload,
                                filter = view.tasksPanelFilter, onClearFilter = vm::resetTasksFilters, group = view.tasksGroup, goals = taskGoals,
                                // The last rows scroll clear of "+".
                                modifier = Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.surface,
                                tileColor = MaterialTheme.colorScheme.surfaceContainer, draggable = false,
                                bottomSpace = FAB_SPACE,
                                onComplete = { t, status -> vm.completeTask(t, status) }, canComplete = vm::canComplete, completeChoices = vm::completeChoices,
                                folded = view.tasksCollapsed, onFold = { k, shut -> vm.setFolded(to.wim.planner.data.model.FoldList.TASKS, k, shut) },
                                listState = tasksList,
                                top = { to.wim.planner.ui.tasks.TaskOverview(model, vm) { panelFilter = 5 } },
                            )
                        }
                    }
                    if (wide) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                }
            }
            // Tijd opened over the whole screen: the chosen period per project, with its own filter (on the list's row) and a new timer ("+").
            val timeTab: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    val board by vm.timeBoard.collectAsState()
                    RefreshBox(
                        isRefreshing = refreshShown,
                        onRefresh = { vm.pullToRefresh(); vm.loadTimeBoard(force = true, pulled = true) },
                        modifier = Modifier.weight(1f),
                    ) {
                        TimeBoard(model, vm, view, onOpenEntry = openEntry, onSetup = { showSettings = true }, onStatsFilter = { panelFilter = 6 }, modifier = Modifier.fillMaxHeight().readableWidth(), listState = timeList)
                    }
                    if (wide) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                }
            }
            // Routines opened over the whole screen: today's routines, the counted ones and the paused ones (docs/planner-spec.md, "Routines").
            val routinesTab: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    val routinesState by vm.routines.collectAsState()
                    RefreshBox(isRefreshing = routinesState.loading && routinesState.loaded, onRefresh = vm::loadRoutines, modifier = Modifier.weight(1f)) {
                        RoutinesBoard(
                            vm, settings,
                            onSetup = { settingsStart = SettingsPage.ROUTINES; showSettings = true },
                            onOpen = { r -> routineOpen = r.id },
                            onNew = { routineOpen = "" },
                            onStatsFilter = { panelFilter = 7 },
                            modifier = Modifier.fillMaxSize().readableWidth(),
                            listState = routinesList,
                        )
                    }
                    if (wide) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                }
            }
            // Back on a list opened over the whole screen brings the calendar back, the list half open under it.
            BackHandler(main != MainTab.CALENDAR) { vm.setMain(MainTab.CALENDAR) }
            // A day opened from Planning, Maand, Week or 3 dagen: Back returns there (Wim, 2026-12-17, as Google Calendar).
            BackHandler(main == MainTab.CALENDAR && view.backTo != null) { vm.back() }
            // The month folded out under the title: Back folds it first, before anything else.
            BackHandler(main == MainTab.CALENDAR && monthOpen) { monthOpen = false }
            // Back with the list half open folds it shut first.
            // Read in its own small scope: the sheet's state changes mid-drag and must not rebuild the whole screen.
            if (!wide && main == MainTab.CALENDAR) SheetBack(sheet.bottomSheetState) { scope.launch { sheet.bottomSheetState.partialExpand() } }
            var sheetAreaHeight by remember { mutableIntStateOf(0) }
            val full: @Composable (Modifier) -> Unit = { mod ->
                when (lastList[0]) {
                    MainTab.TIME -> timeTab(mod)
                    MainTab.ROUTINES -> routinesTab(mod)
                    else -> tasksTab(mod)
                }
            }

            if (wide) {
                // A tablet: the four places as a rail, the calendar with the drawer's list beside it.
                Row(Modifier.fillMaxSize()) {
                PlannerNavRail(main, vm::setMain)
                Scaffold(topBar = topBar, snackbarHost = { BaseSnackbarHost(Modifier.padding(bottom = maxOf(80, snackLift).dp)) }, modifier = Modifier.weight(1f)) { pad ->
                    if (main == MainTab.CALENDAR) {
                        Row(Modifier.padding(pad).fillMaxSize()) {
                            calendar(Modifier.weight(1f).fillMaxHeight(), Dp.Unspecified)
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            lists(Modifier.width(360.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow))
                        }
                    } else {
                        full(Modifier.padding(pad).fillMaxSize())
                    }
                }
                }
            } else {
                // A phone: the calendar and the list tabs both stay built, only the one chosen is laid out
                // and drawn (KeepTabs), so going back to the calendar is instant instead of building the
                // whole week again (Wim, 2026-12-16: 1.25 s on every switch). The navigation stays put below.
                Column(Modifier.fillMaxSize()) {
                    KeepTabs(main == MainTab.CALENDAR, Modifier.weight(1f), first = {
                        // While something is dragged the half open list folds shut, so the calendar is free (and the
                        // list is where a planned item goes back); after the drop it opens again for the next one.
                        var foldedForDrag by remember { mutableStateOf(false) }
                        LaunchedEffect(drag.dragging) {
                            if (drag.dragging) {
                                if (sheet.bottomSheetState.currentValue == SheetValue.Expanded) {
                                    foldedForDrag = true
                                    sheet.bottomSheetState.partialExpand()
                                }
                            } else if (foldedForDrag) {
                                // Also when the opening is interrupted (a swipe, Back): the fold is over.
                                try { sheet.bottomSheetState.expand() } finally { foldedForDrag = false }
                            }
                        }
                        // Shut or half open is kept for the next time, once the sheet has settled. Watched in
                        // effects (snapshotFlow), not read while composing: a drag doesn't rebuild the calendar.
                        val dragging = drag.dragging
                        LaunchedEffect(dragging, foldedForDrag) {
                            if (!dragging && !foldedForDrag) snapshotFlow { sheet.bottomSheetState.currentValue }.collect { vm.setSheetOpen(it == SheetValue.Expanded) }
                        }
                        // The month folded out under the title and the half open list don't fit together:
                        // opening the month folds the list shut, opening the list folds the month back.
                        LaunchedEffect(monthOpen) {
                            if (monthOpen && sheet.bottomSheetState.currentValue == SheetValue.Expanded) sheet.bottomSheetState.partialExpand()
                        }
                        LaunchedEffect(Unit) {
                            snapshotFlow { sheet.bottomSheetState.targetValue }.collect { if (it == SheetValue.Expanded) monthOpen = false }
                        }
                            BottomSheetScaffold(
                                scaffoldState = sheet,
                                topBar = calendarTop,
                                snackbarHost = { BaseSnackbarHost(Modifier.padding(bottom = FabPlacement.overSheet(snackLift, SHEET_PEEK.value.toInt()).dp)) },
                                sheetPeekHeight = SHEET_PEEK,
                                sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                // Our own handle: the scaffold's one drew a square ripple behind the line when tapped (Wim, 2026-12-16).
                                sheetDragHandle = null,
                                sheetContent = {
                                    DrawerHandle(sheet.bottomSheetState)
                                    // A fling that ends in the list no longer bounces the drawer (and its chips).
                                    val state = sheet.bottomSheetState
                                    val guard = remember(state) { to.wim.planner.ui.components.SheetFlingGuard { runCatching { state.requireOffset() }.getOrNull() } }
                                    lists(
                                        Modifier.fillMaxWidth().heightIn(min = 300.dp).fillMaxHeight(SHEET_HALF)
                                            .pointerInput(guard) {
                                                awaitEachGesture {
                                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                    guard.down()
                                                }
                                            }
                                            .nestedScroll(guard),
                                    )
                                },
                                modifier = Modifier.fillMaxSize().onSizeChanged { sheetAreaHeight = it.height },
                            ) { pad ->
                                // The calendar ends on the shut drawer: the scaffold's padding already holds the drawer's
                                // peek (Wim, 2026-12-16: no white band between the hours and the drawer).
                                BoxWithConstraints(
                                    Modifier.padding(pad).fillMaxSize().nestedScroll(scrollFolds)
                                        // A touch on the month folds an opened timer bar; the touch itself still does its work.
                                        .pointerInput(inMonth) {
                                            if (inMonth) awaitEachGesture {
                                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                timerFolded = true
                                            }
                                        },
                                ) {
                                    calendar(Modifier.fillMaxSize(), maxHeight.coerceAtLeast(96.dp))
                                }
                            }
                    }) {
                        Scaffold(topBar = listBar, snackbarHost = { BaseSnackbarHost(Modifier.padding(bottom = snackLift.dp)) }, contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)) { pad ->
                            full(Modifier.padding(pad).fillMaxSize().nestedScroll(scrollFolds))
                        }
                    }
                    PlannerNavBar(main, vm::setMain)
                }
            }

            // "+" and its menu, over a scrim while open: on Kalender the choice of what to make, on
            // Taken a new task, on Tijd a new timer (as the PC's tabs).
            // Hidden while dragging and while a panel covers the screen; with the list half open it rides on the list's top edge.
            val onCalendar = main == MainTab.CALENDAR
            val panelOpen = eventTarget != null || taskOpen != null || entryOpen != null || newTimer || newAt != null || chooseNew || timerAt != null || quickAdd != null || showSettings || search || routineOpen != null
            val fabVisible = !drag.dragging && !panelOpen && (main != MainTab.TIME || canTime)
            LaunchedEffect(fabVisible, main) { if (!fabVisible || !onCalendar) fabOpen = false }
            // Above the shut list under the calendar on a phone; while a timer runs on the timer
            // bar's line beside it (or above it on Kalender on a tablet). The same timer the bar shows, a running Toggl timer too.
            val timerBoard by vm.timeBoard.collectAsState()
            val timerShown = Toggl.barTimer(running, timerBoard.entries) != null
            // On a phone above the bottom navigation (and on Kalender above the shut drawer).
            val fabBase = if (wide) 0.dp else NAV_BAR + if (onCalendar) SHEET_PEEK else 0.dp
            val fabBottom = FabPlacement.bottom(fabBase.value.toInt(), timerShown, fabBesideBar).dp
            // The snackbar's host already stands on the navigation bar (and the drawer), so only what is above that counts.
            SideEffect { snackLift = FabPlacement.snackbarLift(fabVisible, fabBottom.value.toInt() - if (wide) 0 else NAV_BAR.value.toInt()) }
            // On a phone "+" rides on the Taken sheet's top edge while the sheet is pulled up, so the
            // sheet never slides under it (its shadow drawn over the sheet looked broken).
            val peekPx = with(LocalDensity.current) { SHEET_PEEK.roundToPx() }
            val sheetRise: Density.() -> IntOffset = {
                val top = if (wide || !onCalendar) null else runCatching { sheet.bottomSheetState.requireOffset() }.getOrNull()
                IntOffset(0, if (top == null) 0 else FabPlacement.rise(sheetAreaHeight, peekPx, top))
            }
            // Pulled up far, the drawer would push "+" and the timer bar into the top bar: they step aside.
            val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current)
            val overlayNeed = with(LocalDensity.current) { (fabBottom - fabBase + FabPlacement.FAB.dp + if (timerShown && !fabBesideBar) (FabPlacement.BAR_HEIGHT + FabPlacement.MARGIN).dp else 0.dp).roundToPx() }
            val topLimit = statusTop + with(LocalDensity.current) { 64.dp.roundToPx() }
            val overSheetFits by remember(onCalendar, wide, overlayNeed, topLimit) {
                derivedStateOf {
                    val top = if (wide || !onCalendar) null else runCatching { sheet.bottomSheetState.requireOffset() }.getOrNull()
                    top == null || FabPlacement.fitsAboveSheet(top, overlayNeed, topLimit)
                }
            }
            // On a phone the timer bar floats over the screen's bottom on "+"'s line, without a band of its
            // own behind it (Wim, 2026-12-16), and rides on the drawer's top edge with "+".
            if (!wide) AnimatedVisibility(overSheetFits, enter = fadeIn(Motion.enter()), exit = fadeOut(Motion.exit()), modifier = Modifier.align(Alignment.BottomStart)) {
                Box(Modifier.offset(sheetRise).navigationBarsPadding().padding(bottom = fabBase)) {
                    TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar, folded = timerFolded, onUnfold = { timerFolded = false })
                }
            }
            FabScrim(fabOpen && fabVisible) { fabOpen = false }
            AnimatedVisibility(
                fabVisible && overSheetFits,
                enter = fadeIn(Motion.enter()) + scaleIn(Motion.enter(), initialScale = 0.8f),
                exit = fadeOut(Motion.exit()) + scaleOut(Motion.exit(), targetScale = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(sheetRise)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = fabBottom),
            ) {
                when (main) {
                    MainTab.CALENDAR -> FabMenu(fabOpen, { fabOpen = it }, kinds) { onNew(it, null, NewKinds.plusDay(days, view.anchor, today)) }
                    // The same plain "+" on every tab (Wim, 2026-12-16), as on the calendar.
                    MainTab.TASKS -> TabFab(stringResource(R.string.task_add), { quickAdd = QuickAdd() }) { label -> Icon(Icons.Outlined.AddTask, label) }
                    MainTab.ROUTINES -> TabFab(stringResource(R.string.routine_new), { if (vm.routinesReady()) routineOpen = "" else { settingsStart = SettingsPage.ROUTINES; showSettings = true } }) { label -> RoutineAddIcon(label) }
                    MainTab.TIME -> TabFab(stringResource(R.string.timer_start), { newTimer = true }) { label -> Icon(Icons.Rounded.PlayArrow, label) }
                }
            }

            // While something is dragged, a cancel zone: drop it there to change nothing. For an item lifted
            // from the list under the calendar it lies on that (shut) list, where the finger started
            // (Wim, 2026-12-15); for one from the calendar, or beside it on a tablet, over the top bar.
            if (drag.dragging) {
                if (!wide && drag.item?.fromList == true) CancelZone(drag, Modifier.align(Alignment.BottomCenter), onSheet = true)
                else CancelZone(drag, Modifier.align(Alignment.TopCenter))
            }

            // The lifted item follows the finger, a little above and beside it so the finger does not cover it.
            val lift = with(LocalDensity.current) { IntOffset(16.dp.roundToPx(), 32.dp.roundToPx()) }
            drag.item?.let { item ->
                val color = when (item) {
                    is DragItem.TaskItem -> model.taskColor(item.task)
                    is DragItem.EventItem -> model.eventColor(item.event)
                    is DragItem.RoutineItem -> MaterialTheme.colorScheme.outline
                    is DragItem.ProjectItem -> hexColor(item.project.color)
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shadowElevation = 6.dp,
                    // The finger's place is read while placing, not while composing: a drag moves only
                    // this card, it doesn't redraw the whole screen on every step (Wim, 2026-12-16: laggy).
                    modifier = Modifier.offset {
                        val local = root[0]?.takeIf { it.isAttached }?.windowToLocal(drag.position) ?: drag.position
                        IntOffset(local.x.toInt() - lift.x, local.y.toInt() - lift.y)
                    }.widthIn(max = 220.dp),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(color, size = 10)
                        Spacer(Modifier.width(10.dp))
                        Text(item.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    importList?.let { list ->
        // Keyed: what is left after some failed is a new list, with its own ticks and button.
        key(list) {
            ImportSheet(
                events = list,
                calendars = to.wim.planner.data.model.CalendarOrder.sort(state.data.calendars.filter { it.writable }, settings),
                colorOf = { settings.cal[it.id]?.color ?: it.color },
                zone = zone,
                onOpen = { e -> importList = null; openTarget(EventTarget.New(e.start, false, e.end, imported = e)) },
                onAdd = { calId, chosen, finished -> vm.addImported(calId, chosen) { left -> finished(); importList = left.ifEmpty { null } } },
                onDismiss = { importList = null },
            )
        }
    }
    eventTarget?.let {
        // Keyed: a reminder tapped while a form is open starts a fresh one, never the typed text over
        // the other event (audit 2026-12-22, round 16). The same for a time entry below.
        key((it as? EventTarget.Existing)?.event?.key ?: it) {
            CompositionLocalProvider(LocalOpenForm provides eventForm) {
                EventDialog(it, model, vm, onOpenTask = openTask, onAction = blockAction, onDismiss = { eventTarget = null }, onStartTimer = { s -> replacing(eventForm, false) { eventTarget = null; newTimerEvent = s; newTimer = true } })
            }
        }
    }
    taskOpen?.let { t ->
        val live = state.data.tasks.firstOrNull { it.id == t.id } ?: t
        // Keyed: another task, or Voltooien on a reminder while a task is open, starts a fresh dialog
        // (its questions are remembered state, read only once).
        key(t.id, taskPlan, completeAsk) {
            CompositionLocalProvider(LocalOpenForm provides taskForm) {
                TaskDialog(live, model, vm, onOpenEntry = openEntry, onStartTimer = { t -> replacing(taskForm, false) { taskOpen = null; newTimerTask = t; newTimer = true } }, onDismiss = { taskOpen = null; taskPlan = false; taskComplete = false }, planFirst = taskPlan, completeFirst = taskComplete)
            }
        }
    }
    completeMany?.let { tasks ->
        ConfirmDialog(
            title = pluralStringResource(R.plurals.task_complete_all_title, tasks.size, tasks.size),
            text = tasks.joinToString("\n") { it.title },
            confirm = stringResource(R.string.action_complete_all),
            onConfirm = {
                completeMany = null
                // A database that asks which done status: that task opens with "Taak voltooien?" (the first, when several).
                val (ask, plain) = tasks.partition { vm.completeChoices(it).isNotEmpty() }
                if (plain.isNotEmpty()) vm.completeTasks(plain)
                ask.firstOrNull()?.let { replacing(taskForm, false) { taskPlan = false; taskComplete = true; completeAsk++; taskOpen = it } }
            },
            onDismiss = { completeMany = null },
        )
    }
    entryOpen?.let { e ->
        key(e.id) {
            CompositionLocalProvider(LocalOpenForm provides entryForm) {
                if (e.readOnly) {
                    // Toggl Track: shown, never edited.
                    TogglEntryDialog(state.toggl.firstOrNull { it.id == e.id } ?: e, model, vm, onDismiss = { entryOpen = null })
                } else {
                    // A running or visible entry, or one of "Recent".
                    val live = state.data.entries.firstOrNull { it.id == e.id } ?: state.data.recent.firstOrNull { it.id == e.id } ?: e
                    TimeEntryDialog(live, model, vm, onOpenTask = { t -> replacing(entryForm, false) { entryOpen = null; openTask(t) } }, onRestart = { replacing(entryForm, false) { entryOpen = null; vm.restartEntry(live) } }, onDismiss = { entryOpen = null })
                }
            }
        }
    }
    if (newTimer) NewTimerSheet(model, vm, task = newTimerTask, event = newTimerEvent, onDismiss = { newTimer = false; newTimerTask = null; newTimerEvent = null })
    newAt?.let { at ->
        NewAtSheet(at, newEnd, newAllDay, if (newAllDay) NewKinds.offered(canTime, allDay = true) else kindsAt, zone, onPick = { onNew(it, at, null) }, onDismiss = { newAt = null; newEnd = null; newAllDay = false })
    }
    if (chooseNew) NewAtSheet(null, null, false, kinds, zone, onPick = { onNew(it, null, null) }, onDismiss = { chooseNew = false })
    timerAt?.let { range -> NewTimerSheet(model, vm, onDismiss = { timerAt = null }, range = range) }
    if (pageGone) {
        // As Time Tracker: the time entry's page was deleted in Notion (or is no longer shared).
        AlertDialog(
            onDismissRequest = { pageGone = false },
            title = { Text(stringResource(R.string.page_gone_title)) },
            text = { Text(stringResource(R.string.page_gone_body) + " " + stringResource(R.string.page_gone_hint)) },
            confirmButton = { TextButton(onClick = { pageGone = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_close)) } },
        )
    }
    quickAdd?.let { key(addSeq) { CompositionLocalProvider(LocalOpenForm provides addForm) { TaskSheet(it, model, vm, onDismiss = { quickAdd = null }) } } }
    panelFilter?.let { tab ->
        // Every Notion status, not only the ones the loaded tasks have (Wim, 2026-12-05).
        val statuses = remember(settings.projects, state.data.schemas) {
            Facets.notionStatuses(
                settings.projects.flatMap { it.sources }.filterIsInstance<NotionSource>().mapNotNull { src ->
                    state.data.schemas[src.db]?.let { sc -> Facets.StatusList(sc.statusOptions.map { it.name }, sc.doneOptions, src.openOnly) }
                },
            )
        }
        if (tab in 5..7) {
            StatsFilter(tab, settings, statuses, vm, onDismiss = { panelFilter = null })
        } else if (tab == 3) {
            to.wim.planner.ui.routines.RoutinesFilterSheet(vm, onDismiss = { panelFilter = null })
        } else if (tab == 4) {
            DrawerFilterSheet(calIds, settings, calHidden, routinesNow.list, vm, onDismiss = { panelFilter = null })
        } else if (tab == 2) {
            CalendarFilterSheet(state.data.calendars, settings, calHidden, vm, onDismiss = { panelFilter = null })
        } else if (tab == 1) {
            // Tijd lists the projects that record time (a Notion time database or Toggl Track).
            val board by vm.timeBoard.collectAsState()
            val linked = remember(state.data.tasks, board.linked) { Facets.linkedMap(state.data.tasks, board.linked) }
            PanelFilterSheet(
                stringResource(R.string.filter_time), settings.projects.filter(TimePeriods::tracks), view.timeHidden, vm::setTimeHidden, onDismiss = { panelFilter = null },
                changed = to.wim.planner.viewmodel.ListDefaults.differs(MainTab.TIME, view, settings), onReset = { vm.resetList(MainTab.TIME) },
                onSaveDefault = { vm.saveListDefault(MainTab.TIME); panelFilter = null },
                extra = {
                    to.wim.planner.ui.tasks.TimeGroupChoice(view.timeGroup, vm::setTimeGroup)
                    TimePeriodChoice(view.timePeriod, settings.weekStart, Dates.dayOf(model.now, model.zone), onChange = vm::setTimePeriod)
                    // Niet gefactureerd / Alle (Wim, 2026-12-14); only when a project has an invoiced status.
                    if (TimeTracking.invoicingUsed(settings.projects)) {
                        to.wim.planner.ui.tasks.InvoiceScopeChoice(view.timeInvoiced, vm::setTimeInvoiced)
                    }
                },
                after = {
                    val facetsOf = { e: to.wim.planner.data.model.TimeEntry -> Facets.entryFacets(e, settings::extraType, linked) }
                    // Every status of the time databases too (Wim, 2026-12-06).
                    val entryStatuses = remember(settings.projects, state.data.schemas) {
                        Facets.timeStatuses(
                            settings.projects.mapNotNull { it.time }.map { cfg ->
                                val sc = state.data.schemas[cfg.db] ?: state.data.schemas.values.firstOrNull { NotionClient.dashless(it.id) == NotionClient.dashless(cfg.db) }
                                sc?.prop(cfg.status)?.options.orEmpty().map { it.name }
                            },
                        )
                    }
                    FacetFilters(Facets.choices(board.entries, facetsOf, view.timeFilter, mapOf(Facets.STATUS to statuses, Facets.ENTRY_STATUS to entryStatuses)), view.timeFilter, vm::setTimeFilter, time = true)
                },
            )
        } else {
            PanelFilterSheet(
                stringResource(R.string.filter_tasks), settings.projects, view.tasksHidden, vm::setTasksHidden, onDismiss = { panelFilter = null },
                changed = to.wim.planner.viewmodel.ListDefaults.differs(MainTab.TASKS, view, settings), onReset = { vm.resetList(MainTab.TASKS) },
                onSaveDefault = { vm.saveListDefault(MainTab.TASKS); panelFilter = null },
                extra = {
                    to.wim.planner.ui.tasks.TasksGroupChoice(view.tasksGroup, vm::setTasksGroup)
                    TaskScopeChoice(view.tasksUnplanned, vm::setTasksUnplanned)
                    TaskDatesChoice(view.tasksDates, vm::setTasksDates)
                },
                after = {
                    val all = state.data.tasks.filter { !it.calendarOnly && it.projectId !in view.tasksHidden }
                    FacetFilters(Facets.choices(all, Facets::taskFacets, view.tasksFilter, mapOf(Facets.STATUS to statuses)), view.tasksFilter, vm::setTasksFilter)
                },
            )
        }
    }
    prompt?.let { TimerPromptDialog(it, vm) }
    if (search) SearchScreen(model, onOpenTask = { search = false; openTask(it) }, onOpenEvent = { search = false; openEvent(it) }, onDismiss = { search = false })
    if (showSettings) SettingsScreen(vm, settings, state.data.calendars, accounts, onSignIn, onDismiss = { showSettings = false; settingsStart = null }, statusCals = remember(state.data.events) { DayLabels.typeCalendars(state.data.events) }, start = settingsStart)
    routineOpen?.let { id ->
        CompositionLocalProvider(LocalOpenForm provides routineForm) {
            RoutineDialog(
                vm, settings, id.ifEmpty { null },
                onDismiss = { routineOpen = null; routineMoment = null; routinePlan = false; routineNewAt = null },
                moment = routineMoment?.takeIf { it.routine.id == id },
                planFirst = routinePlan,
                newAt = routineNewAt.takeIf { id.isEmpty() },
            )
        }
    }
    // Last, so the question lies over the open form.
    replaceAsk?.let { open -> DiscardDialog(onDiscard = { replaceAsk = null; open() }, onKeep = { replaceAsk = null }) }
    moveAsk?.let { (e, start, end) ->
        val save = { notify: Boolean, scope: SeriesScope -> moveAsk = null; vm.moveEvent(e, start, notify, end, scope) }
        val scope = moveScope
        if (scope == null) {
            ScopeDialog(onPick = { if (e.guests.isEmpty()) save(false, it) else moveScope = it }, onDismiss = { moveAsk = null })
        } else AlertDialog(
            onDismissRequest = { moveAsk = null },
            title = { Text(stringResource(R.string.notify_guests_title)) },
            text = { Text(stringResource(R.string.notify_guests_body)) },
            // Email on the confirm side, as when guests are invited and as Google Calendar (AI testers, 2026-12-19).
            confirmButton = { TextButton(onClick = { save(true, scope) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_yes)) } },
            dismissButton = { TextButton(onClick = { save(false, scope) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_no)) } },
        )
    }
}

/**
 * The summary's own filter of Taken (5), Tijd (6) or Routines (7) (Wim, 2026-12-17): the same choices
 * as the list's filter that a summary can count with ([to.wim.planner.ui.tasks.StatsFilterSheet]).
 */
@Composable
private fun StatsFilter(tab: Int, settings: to.wim.planner.data.model.PlannerSettings, statuses: List<String>, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val view by vm.view.collectAsState()
    val state by vm.state.collectAsState()
    val main = when (tab) { 5 -> MainTab.TASKS; 6 -> MainTab.TIME; else -> MainTab.ROUTINES }
    val period = when (main) { MainTab.TASKS -> view.tasksStatsPeriod; MainTab.TIME -> view.timeStatsPeriod; else -> view.routinesPeriod }
    val filter = when (main) { MainTab.TASKS -> view.tasksStats; MainTab.TIME -> view.timeStats; else -> view.routinesStats }
    val projectGroups = { list: List<to.wim.planner.data.model.Project> -> list.map { to.wim.planner.ui.tasks.StatsGroup(it.id, it.name, hexColor(it.color)) } }
    when (main) {
        MainTab.TASKS -> {
            val all = state.data.tasks.filter { !it.calendarOnly && it.projectId !in filter.hidden }
            to.wim.planner.ui.tasks.StatsFilterSheet(
                period, { vm.setStatsPeriod(main, it) }, filter, { vm.setStatsFilter(main, it) }, { vm.resetStats(main) }, onDismiss,
                groupsTitle = stringResource(R.string.filter_projects), groups = projectGroups(settings.projects), field = true,
                facets = Facets.choices(all, Facets::taskFacets, filter.facets, mapOf(Facets.STATUS to statuses)),
            )
        }
        MainTab.TIME -> {
            val board by vm.timeBoard.collectAsState()
            val linked = remember(state.data.tasks, board.linked) { Facets.linkedMap(state.data.tasks, board.linked) }
            val facetsOf = { e: to.wim.planner.data.model.TimeEntry -> Facets.entryFacets(e, settings::extraType, linked) }
            to.wim.planner.ui.tasks.StatsFilterSheet(
                period, { vm.setStatsPeriod(main, it) }, filter, { vm.setStatsFilter(main, it) }, { vm.resetStats(main) }, onDismiss,
                groupsTitle = stringResource(R.string.filter_projects), groups = projectGroups(settings.projects.filter(TimePeriods::tracks)),
                facets = Facets.choices(board.entries, facetsOf, filter.facets, mapOf(Facets.STATUS to statuses)), time = true,
            )
        }
        else -> {
            val routines by vm.routines.collectAsState()
            val cats = remember(routines.list, settings.routineCatOrder) { to.wim.planner.data.model.Routines.categories(routines.list, to.wim.planner.data.model.RoutineOrder.of(settings)) }
            val none = stringResource(R.string.routine_no_category)
            val groups = (cats + if (routines.list.any { it.category.isEmpty() }) listOf("") else emptyList()).map { c ->
                to.wim.planner.ui.tasks.StatsGroup(c, c.ifEmpty { none }, settings.routines?.cats?.get(c)?.color?.let { hexColor(it) })
            }
            to.wim.planner.ui.tasks.StatsFilterSheet(
                period, { vm.setStatsPeriod(main, it) }, filter, { vm.setStatsFilter(main, it) }, { vm.resetStats(main) }, onDismiss,
                groupsTitle = stringResource(R.string.routine_categories), groups = groups,
            )
        }
    }
}

/** Taken's or Tijd's own filter ([time]), with a dot while it leaves anything out (or Taken shows complete tasks). */
@Composable
internal fun FilterButton(time: Boolean, view: ViewState, settings: to.wim.planner.data.model.PlannerSettings, onClick: () -> Unit) {
    // The dot: the list shows something else than its default (Wim, 2026-12-16).
    val active = to.wim.planner.viewmodel.ListDefaults.differs(if (time) MainTab.TIME else MainTab.TASKS, view, settings)
    val label = stringResource(if (time) R.string.filter_time else R.string.filter_tasks)
    val activeLabel = stringResource(R.string.filter_active)
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (active) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Icon(Icons.Outlined.FilterList, if (active) "$label, $activeLabel" else label)
        }
    }
}

/**
 * Drop here to cancel the drag: a band over the top bar while something is dragged, or ([onSheet])
 * over the shut list under the calendar, as high as that list and the system's navigation area.
 */
@Composable
private fun CancelZone(drag: DragController, modifier: Modifier = Modifier, onSheet: Boolean = false) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(drag) {
        drag.register("cancel") { p ->
            val c = coords[0]?.takeIf { it.isAttached } ?: return@register null
            val l = c.windowToLocal(p)
            if (l.x in 0f..c.size.width.toFloat() && l.y in 0f..c.size.height.toFloat()) DropHit.Cancel else null
        }
        onDispose { drag.unregister("cancel") }
    }
    val over = drag.hit == DropHit.Cancel
    Surface(
        color = if (over) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (over) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        shape = if (onSheet) MaterialTheme.shapes.extraLarge.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp)) else androidx.compose.ui.graphics.RectangleShape,
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth().onGloballyPositioned { coords[0] = it },
    ) {
        Row(
            (if (onSheet) Modifier.navigationBarsPadding().padding(bottom = NAV_BAR).height(SHEET_PEEK) else Modifier.statusBarsPadding().heightIn(min = 64.dp)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Close, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.drop_to_cancel), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/**
 * Instellingen behind the account button at the end of the top bar (the PC has it in the same
 * place): the main Google account's photo (Wim, 2026-12-16); without one, the first letter of the
 * name; signed out, the account icon.
 */
@Composable
private fun SettingsButton(vm: PlannerViewModel, onClick: () -> Unit) {
    val accounts by vm.accountStates.collectAsState()
    val avatar by vm.avatar.collectAsState()
    val google = accounts[Service.GOOGLE]
    val connected = google?.status == AccountStatus.CONNECTED
    val photo = remember(avatar.image) {
        avatar.image?.let { bytes -> runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
    }
    val letter = if (connected) Profile.initialOf(avatar.name, google?.label) else ""
    val label = stringResource(R.string.settings)
    IconTooltip(label) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            when {
                connected && photo != null -> Image(photo, contentDescription = label, contentScale = ContentScale.Crop, modifier = Modifier.size(28.dp).clip(CircleShape))
                letter.isNotEmpty() -> Box(
                    Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) { Text(letter, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge) }
                else -> Icon(Icons.Rounded.AccountCircle, contentDescription = label)
            }
        }
    }
}

/**
 * The drawer's handle: dragging it moves the drawer (the whole drawer drags), a tap opens it half or
 * folds it shut. Pressed, a pill-shaped state layer shows around the line only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerHandle(state: SheetState) {
    val scope = rememberCoroutineScope()
    val open = state.currentValue == SheetValue.Expanded
    val press = remember { MutableInteractionSource() }
    val name = stringResource(R.string.drawer_handle)
    val stateText = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Box(Modifier.fillMaxWidth().height(DRAWER_HANDLE), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(width = 96.dp, height = DRAWER_HANDLE)
                .clickable(press, indication = null, onClickLabel = stringResource(if (open) R.string.action_collapse else R.string.action_expand), role = Role.Button) {
                    scope.launch { if (open) state.partialExpand() else state.expand() }
                }
                .semantics { contentDescription = name; stateDescription = stateText },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(width = 64.dp, height = 28.dp).clip(CircleShape).indication(press, ripple()), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = 32.dp, height = 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
            }
        }
    }
}

/** The drawer's filter: projects, task databases and routine categories, with a dot while it differs from its default. */
@Composable
private fun DrawerFilterButton(active: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.filter_drawer)
    val activeLabel = stringResource(R.string.filter_active)
    IconTooltip(label) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            BadgedBox(badge = { if (active) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
                Icon(Icons.Outlined.FilterList, if (active) "$label, $activeLabel" else label)
            }
        }
    }
}

/** The views with an hour grid, which a pinch zooms. */
private val TIMED_VIEWS = setOf(CalView.DAY, CalView.THREE_DAYS, CalView.WEEK)

/** Which calendars and projects the calendar shows, with a dot while some are hidden (as Taken's and Tijd's filter). */
@Composable
private fun CalendarFilterButton(calendarIds: List<String>, settings: to.wim.planner.data.model.PlannerSettings, hidden: Set<String>, onClick: () -> Unit) {
    val active = PanelFilter.calendarChanged(settings, calendarIds, hidden)
    val label = stringResource(R.string.filter_calendar)
    val activeLabel = stringResource(R.string.filter_active)
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (active) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Icon(Icons.Outlined.FilterList, if (active) "$label, $activeLabel" else label)
        }
    }
}

/**
 * The calendar's filter (Wim, 2026-12-16): every calendar of every account. This device keeps the
 * choice until Clear; Save as default makes it every device's ([PanelFilter.saveCalendarDefault]).
 */
@Composable
private fun CalendarFilterSheet(
    all: List<to.wim.planner.data.model.CalendarInfo>,
    settings: to.wim.planner.data.model.PlannerSettings,
    hidden: Set<String>,
    vm: PlannerViewModel,
    onDismiss: () -> Unit,
) {
    val calendars = to.wim.planner.data.model.CalendarOrder.sort(all, settings)
    val ids = calendars.map { it.id }
    val changed = PanelFilter.calendarChanged(settings, ids, hidden)
    InputSheet(
        title = stringResource(R.string.filter_calendar),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_done), onClick = onDismiss),
        secondary = PanelAction(stringResource(R.string.action_clear), enabled = changed) { vm.resetCalendarFilter(ids, hidden) },
        // Kept on this device until Clear; Save as default makes it every device's (Wim, 2026-12-16).
        tertiary = to.wim.planner.ui.tasks.saveDefaultAction(changed) { vm.saveCalendarDefault(ids, hidden); onDismiss() },
    ) {
        // No heading over the calendars: the sheet's title says it (Wim, 2026-12-17).
        if (calendars.isNotEmpty()) FilterSection(null, list = true) {
            calendars.forEach { c ->
                CheckRow(
                    title = c.name,
                    checked = c.id !in hidden,
                    onChange = { on -> vm.setCalHidden(PanelFilter.toggle(hidden, c.id, on)) },
                    color = hexColor(settings.cal[c.id]?.color ?: c.color),
                    padding = PaddingValues(),
                )
            }
        }
    }
}

/**
 * The drawer's filter under the calendar (Wim, 2026-12-16, second round): the projects, the task
 * databases and the routine categories it lists. Kept on this device until Clear; Save as default
 * makes it every device's ([PanelFilter.saveDrawerDefault]). The calendar itself is not filtered by it.
 */
@Composable
private fun DrawerFilterSheet(
    calendarIds: List<String>,
    settings: to.wim.planner.data.model.PlannerSettings,
    hidden: Set<String>,
    routines: List<to.wim.planner.data.model.Routine>,
    vm: PlannerViewModel,
    onDismiss: () -> Unit,
) {
    val changed = PanelFilter.drawerChanged(settings, calendarIds, hidden)
    val toggle = { key: String, on: Boolean -> vm.setCalHidden(PanelFilter.toggle(hidden, key, on)) }
    InputSheet(
        title = stringResource(R.string.filter_drawer),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_done), onClick = onDismiss),
        secondary = PanelAction(stringResource(R.string.action_clear), enabled = changed) { vm.resetCalendarFilter(calendarIds, hidden, drawer = true) },
        tertiary = to.wim.planner.ui.tasks.saveDefaultAction(changed) { vm.saveCalendarDefault(calendarIds, hidden, drawer = true); onDismiss() },
    ) {
        if (settings.projects.isNotEmpty()) FilterSection(stringResource(R.string.settings_projects), list = true) {
            settings.projects.forEach { p ->
                val key = PanelFilter.projectKey(p.id)
                CheckRow(title = p.name.ifBlank { stringResource(R.string.no_title) }, checked = key !in hidden, onChange = { on -> toggle(key, on) }, color = hexColor(p.color), padding = PaddingValues())
            }
        }
        val sources = settings.projects.flatMap { p -> p.sources.map { p to it } }
        if (sources.size > 1) FilterSection(stringResource(R.string.sources), list = true) {
            sources.forEach { (p, src) ->
                val key = PanelFilter.sourceKey(src.key)
                CheckRow(title = src.title.ifBlank { p.name }, checked = key !in hidden, onChange = { on -> toggle(key, on) }, color = hexColor(p.color), padding = PaddingValues())
            }
        }
        // The categories, and Geen categorie last when some routines have none (as on the PC).
        val categories = remember(routines, settings.routineCatOrder) {
            PanelFilter.drawerCategories(routines, to.wim.planner.data.model.RoutineOrder.of(settings))
        }
        val noCategory = stringResource(R.string.routine_no_category)
        if (categories.isNotEmpty()) FilterSection(stringResource(R.string.routine_categories), list = true) {
            categories.forEach { cat ->
                val key = PanelFilter.routineCategoryKey(cat)
                CheckRow(title = cat.ifEmpty { noCategory }, checked = key !in hidden, onChange = { on -> toggle(key, on) }, color = hexColor(settings.routines?.cats?.get(cat)?.color), padding = PaddingValues())
            }
        }
    }
}

/** The views (Planning, Maand, Week, 3 dagen, Dag) as a connected button group, in the app bar of a wide window. */
/** The width from which the calendar's views fit in its top bar (rail, calendar and the 360 dp list). */
private val VIEWS_IN_BAR_WIDTH = 1360.dp

@Composable
private fun ViewSwitch(current: CalView, onChoose: (CalView) -> Unit, modifier: Modifier = Modifier) {
    ConnectedChoice(
        options = VIEWS,
        selected = VIEWS.first { it.view == current },
        optionLabel = { stringResource(it.label) },
        onChoose = { onChoose(it.view) },
        modifier = modifier,
        fill = false,
    )
}

/** The icon and label of each kind "+" can make; the same in the FAB menu and the choice at a time. */
private fun kindLook(kind: NewKind): Pair<Int, ImageVector> = when (kind) {
    NewKind.EVENT -> R.string.kind_event to Icons.Outlined.Event
    NewKind.SLOT -> R.string.kind_slot to Icons.AutoMirrored.Outlined.ListAlt
    NewKind.TASK -> R.string.kind_task to Icons.Outlined.TaskAlt
    NewKind.TIMER -> R.string.kind_timer to Icons.Outlined.Timer
    NewKind.ROUTINE -> R.string.kind_routine to Icons.Outlined.Repeat
}

/**
 * A tap on a free time in the calendar: what to make there (the "+" choice, at that time). A
 * timer here records an hour from that time instead of starting now. With no time ([at] null) it
 * is the choice a widget's "+" opens: the forms start as "+" in the app.
 */
@Composable
private fun NewAtSheet(at: Long?, end: Long?, allDay: Boolean, kinds: List<NewKind>, zone: ZoneId, onPick: (NewKind) -> Unit, onDismiss: () -> Unit) {
    InputSheet(title = stringResource(R.string.action_new), onDismiss = onDismiss) {
        if (at != null) {
            Text(
                Format.dayMedium(Dates.dayOf(at, zone)) + " · " + when {
                    allDay -> stringResource(R.string.all_day)
                    end != null -> Format.range(at, end)
                    else -> Format.minuteLabel(Dates.minuteOfDay(at, zone))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column {
            kinds.forEach { kind ->
                val (label, icon) = kindLook(kind)
                ListItem(
                    headlineContent = { Text(stringResource(label)) },
                    leadingContent = { Icon(icon, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) { onPick(kind) },
                )
            }
        }
    }
}

/** Dims the screen behind an open FAB menu; a tap outside closes it. */
@Composable
private fun FabScrim(open: Boolean, onClose: () -> Unit) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(open, enter = if (reduced) EnterTransition.None else fadeIn(Motion.fadeSpec()), exit = if (reduced) ExitTransition.None else fadeOut(Motion.fadeSpec())) {
        val close = stringResource(R.string.action_close)
        Box(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha(MaterialTheme.colorScheme.surface.luminance() < 0.5f)))
                .clickable(interactionSource = null, indication = null, onClickLabel = close, onClick = onClose)
                // A screen reader names the scrim "Sluiten" instead of an unlabelled view.
                .semantics { contentDescription = close },
        )
    }
}

/**
 * The Routines tab's "+" (Wim, 2026-12-14): the Routines icon with a small plus, as Taken has its
 * own AddTask and Tijd its play button. [label] null: the FAB's text names it.
 */
@Composable
private fun RoutineAddIcon(label: String?) {
    Box(Modifier.size(24.dp).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)) {
        Icon(Icons.Outlined.Repeat, null, Modifier.size(24.dp))
        Icon(
            Icons.Rounded.Add,
            null,
            Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(14.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, androidx.compose.foundation.shape.CircleShape),
        )
    }
}


/**
 * The "+" of Taken, Routines and Tijd: an extended FAB with its [label] while [expanded], only its
 * icon otherwise. The icon carries the name only while the label is hidden, so TalkBack says it once.
 */
@Composable
private fun TabFab(label: String, onClick: () -> Unit, icon: @Composable (String?) -> Unit) {
    IconTooltip(label) { FloatingActionButton(onClick = onClick) { icon(label) } }
}

/**
 * "+", the one way to make something new: Afspraak / Tijdslot / Taak / Timer (with time tracking).
 * Material 3 Expressive's FAB menu (2026-12-05): the "+" grows into a close, the choices rise above
 * it, and Back closes the menu.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FabMenu(open: Boolean, setOpen: (Boolean) -> Unit, kinds: List<NewKind>, onNew: (NewKind) -> Unit) {
    BackHandler(open) { setOpen(false) }
    FloatingActionButtonMenu(
        expanded = open,
        // The menu keeps room around its button: "+" moves back to where a plain FAB stands.
        modifier = Modifier.offset(FabPlacement.MENU_INSET.dp, FabPlacement.MENU_INSET.dp),
        button = {
            ToggleFloatingActionButton(checked = open, onCheckedChange = { setOpen(!open) }) {
                Icon(
                    if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add,
                    stringResource(if (open) R.string.action_close else R.string.action_new),
                    Modifier.animateIcon({ checkedProgress }),
                )
            }
        },
    ) {
        kinds.forEach { kind ->
            val (label, icon) = kindLook(kind)
            FloatingActionButtonMenuItem(
                onClick = { onNew(kind) },
                // Material hides the label from screen readers, so the icon carries the name.
                icon = { Icon(icon, stringResource(label)) },
                text = { Text(stringResource(label)) },
            )
        }
    }
}

/**
 * The running timer: project colour, description, live counter and stop; tapping the bar edits it.
 * [folded] (a phone, [TimerFold]): a pill at the bar's end beside "+", with only the colour and the
 * counter; a tap on it opens the bar ([onUnfold]).
 */
@Composable
private fun TimerBar(
    model: CalendarModel,
    vm: PlannerViewModel,
    onOpen: (TimeEntry) -> Unit,
    besideFab: Boolean,
    folded: Boolean = false,
    onUnfold: () -> Unit = {},
) {
    // Planner's own running timer, else a running Toggl timer (from the Tijd tab's entries).
    val board by vm.timeBoard.collectAsState()
    val run = Toggl.barTimer(model.data.running, board.entries) ?: return
    val tick by vm.now.collectAsState()
    val project = model.settings.project(run.projectId)
    val name = run.description.ifBlank { project?.name.orEmpty() }
    val corner by animateDpAsState(if (folded) FabPlacement.PILL_HEIGHT.dp / 2 else BAR_CORNER, Motion.enter(), label = "timer-corner")
    // Room at the right end for "+" (56dp and 16dp on either side) on the same line; level with it, so
    // their bottoms line up (Wim, 2026-12-16).
    Box(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = if (besideFab) FAB_SPACE else 16.dp, top = 8.dp, bottom = FabPlacement.barBottom(besideFab).dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        // A card of its own above the navigation bar, in the accent colour: it is the one thing running.
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(corner),
            // The same shadow as "+" beside it (a FAB's 6dp), so the two read as one line (Wim, 2026-12-16).
            shadowElevation = 6.dp,
        ) {
            AnimatedContent(
                folded,
                transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) using SizeTransform { _, _ -> Motion.enter() } },
                contentAlignment = Alignment.BottomEnd,
                label = "timer-bar",
            ) { pill ->
                val clock = TimeTracking.clock(tick - run.start)
                if (pill) {
                    val label = listOf(stringResource(R.string.channel_timer), name, clock).joinToString(", ")
                    Row(
                        Modifier.height(FabPlacement.PILL_HEIGHT.dp)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.timer_expand), onClick = onUnfold)
                            .semantics { contentDescription = label }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ColorDot(hexColor(project?.color), size = 12)
                        Spacer(Modifier.width(8.dp))
                        Text(clock, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
                    }
                } else {
                    // As high as "+", so their tops line up too.
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = FabPlacement.BAR_HEIGHT.dp).clickable(onClickLabel = stringResource(R.string.action_edit)) { onOpen(run) }.padding(start = 20.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ColorDot(hexColor(project?.color), size = 12)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            // Tabular figures, so the running clock does not jitter.
                            Text(
                                clock,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        FilledIconButton(onClick = { if (Toggl.togglId(run.id) != null) vm.stopTogglTimer(run) else vm.stopTimer(run) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop)) }
                    }
                }
            }
        }
    }
}

/** One line per source that failed to load; the rest keeps working. */
@Composable
private fun Errors(model: CalendarModel, onSignIn: (Service) -> Unit, onRetry: () -> Unit) {
    val res = LocalResources.current
    val list = model.state.errors.values.toList() + listOfNotNull(model.state.syncError)
    if (list.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.take(3).forEach { Text(Format.loadError(res, it), style = MaterialTheme.typography.bodySmall) }
                if (list.size > 3) Text(pluralStringResource(R.plurals.errors_more, list.size - 3, list.size - 3), style = MaterialTheme.typography.bodySmall)
                // Signing in again mends a missing permission; anything else is worth another try.
                val colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
                if (list.any { it.detail == PlannerRepository.GOOGLE_SCOPE }) {
                    TextButton(onClick = { onSignIn(Service.GOOGLE) }, shapes = ButtonDefaults.shapes(), colors = colors) { Text(stringResource(R.string.action_sign_in_again)) }
                } else {
                    TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes(), colors = colors) { Text(stringResource(R.string.action_retry)) }
                }
            }
        }
    }
}

/**
 * A sideways swipe over the month goes to the previous or next month: the content follows the
 * finger, and past a quarter of the width (or with a fling) it slides out and the new period slides
 * in. Vertical scrolling and long-press drags keep working: they consume the pointer first.
 */
@Composable
private fun PeriodSwipe(
    enabled: Boolean,
    onStep: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val fling = with(LocalDensity.current) { 600.dp.toPx() }
    Box(
        modifier
            .clipToBounds()
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val tracker = VelocityTracker()
                // The finger's own total: the offset moves a frame later (see the time grid's swipe).
                var total = 0f
                var moved = 0f
                var startMs = -1L
                var endMs = 0L
                detectSidewaysDrag(
                    onDragStart = {
                        tracker.resetTracking()
                        total = offset.value
                        moved = 0f
                        startMs = -1L
                    },
                    onDrag = { change, amount ->
                        tracker.addPointerInputChange(change)
                        if (startMs < 0L) startMs = change.previousUptimeMillis
                        endMs = change.uptimeMillis
                        moved += amount
                        total += amount
                        scope.launch { offset.snapTo(offset.value + amount) }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    onDragEnd = {
                        val width = size.width.toFloat()
                        val v = CalendarRange.flickVelocity(tracker.calculateVelocity().x, moved, endMs - startMs)
                        val go = abs(total) > width * 0.25f || (abs(v) > fling && sign(v) == sign(total))
                        scope.launch {
                            try {
                                if (!go) {
                                    offset.animateTo(0f)
                                    return@launch
                                }
                                // The new month counts at once and slides in from the side the finger
                                // pushed it to: a next swipe while it slides builds on it, none is lost.
                                val next = total < 0
                                onStep(next)
                                if (reduced) {
                                    offset.snapTo(0f)
                                } else {
                                    offset.snapTo(offset.value + if (next) width else -width)
                                    offset.animateTo(0f, Motion.enter())
                                }
                            } catch (_: kotlinx.coroutines.CancellationException) {
                                // A new swipe took the month over where it was.
                            }
                        }
                    },
                )
            },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = offset.value }) { content() }
    }
}

/**
 * Offline, or changes made offline still waiting: a cloud with the number of waiting changes.
 * Tapping it refreshes, which sends them first, and shows what it means. Shown only then, so the top bar stays as it is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineIndicator(offline: Boolean, waiting: Int, updatedAt: Long?, onRefresh: () -> Unit) {
    val res = LocalResources.current
    val description = if (offline) {
        val status = updatedAt?.let { res.getString(R.string.offline_status, Format.time(it)) } ?: res.getString(R.string.offline_status_never)
        if (waiting > 0) status + " " + res.getQuantityString(R.plurals.offline_waiting, waiting, waiting) else status
    } else {
        res.getQuantityString(R.plurals.offline_sending, waiting, waiting)
    }
    val tip = rememberTooltipState()
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(description) } },
        state = tip,
    ) {
        // A tap also says what the cloud means, not only a long press (AI testers didn't know, 2026-12-10).
        IconButton(onClick = {
            onRefresh()
            scope.launch { tip.show() }
        }) {
            BadgedBox(
                badge = {
                    if (waiting > 0) {
                        Badge(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                            Text(if (waiting > 99) "99+" else waiting.toString())
                        }
                    }
                },
            ) {
                Icon(Icons.Rounded.CloudOff, description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Two screens that both stay built: only the [showFirst] one is measured, placed and drawn, the
 * other keeps its state and its work (the calendar's week, a list's scroll) for when it comes back.
 */
@Composable
private fun KeepTabs(showFirst: Boolean, modifier: Modifier, first: @Composable () -> Unit, second: @Composable () -> Unit) {
    // Each is built the first time it shows, not at the start (the app opens quicker).
    val seen = remember { booleanArrayOf(false, false) }
    seen[if (showFirst) 0 else 1] = true
    val firstSeen = seen[0]
    val secondSeen = seen[1]
    Layout(contents = listOf({ if (firstSeen) first() }, { if (secondSeen) second() }), modifier = modifier) { (a, b), constraints ->
        val shown = (if (showFirst) a else b).map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) { shown.forEach { it.place(0, 0) } }
    }
}

/** Back folds the half open drawer shut first; reads the sheet's state here only, not in the whole screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetBack(state: SheetState, onBack: () -> Unit) {
    BackHandler(state.targetValue == SheetValue.Expanded, onBack)
}
