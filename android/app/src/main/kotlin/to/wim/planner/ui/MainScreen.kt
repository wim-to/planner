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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.CalendarViewDay
import androidx.compose.material.icons.outlined.CalendarViewMonth
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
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
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.repo.Notice
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.calendar.DayDots
import to.wim.planner.ui.calendar.GridZoom
import to.wim.planner.ui.calendar.LocalRoutineMoment
import to.wim.planner.ui.calendar.MiniMonth
import to.wim.planner.ui.calendar.MiniMonthLayout
import to.wim.planner.ui.calendar.MonthView
import to.wim.planner.ui.calendar.ScheduleView
import to.wim.planner.ui.calendar.TimeGrid
import to.wim.planner.ui.calendar.detectSidewaysDrag
import to.wim.planner.ui.components.BaseSnackbarHost
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.FilterSection
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.LabelOrIconChoice
import to.wim.planner.ui.components.LocalSnackbars
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.ScrollAwayHeader
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.dialogs.AsSlotSheet
import to.wim.planner.ui.dialogs.EventDialog
import to.wim.planner.ui.dialogs.EventTarget
import to.wim.planner.ui.dialogs.ImportSheet
import to.wim.planner.ui.dialogs.NewTimerSheet
import to.wim.planner.ui.dialogs.QuickAdd
import to.wim.planner.ui.dialogs.TaskDialog
import to.wim.planner.ui.dialogs.TaskSheet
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
import to.wim.planner.ui.tasks.TasksGroupChoice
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
import to.wim.planner.data.model.Navigation
import androidx.compose.foundation.layout.statusBars
import to.wim.planner.data.model.Place
import to.wim.planner.data.model.PlacePage
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.ViewState
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sign

/** The four peer views, in order, with their outlined and selected (Rounded, filled) icons. */
private data class ViewOption(val view: CalView, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val VIEWS = listOf(
    ViewOption(CalView.DAY, R.string.view_day, Icons.Outlined.CalendarViewDay, Icons.Rounded.CalendarViewDay),
    ViewOption(CalView.THREE_DAYS, R.string.view_3day, Icons.Outlined.ViewWeek, Icons.Rounded.ViewWeek),
    ViewOption(CalView.WEEK, R.string.view_week, Icons.Outlined.CalendarViewWeek, Icons.Rounded.CalendarViewWeek),
    ViewOption(CalView.MONTH, R.string.view_month, Icons.Outlined.CalendarViewMonth, Icons.Rounded.CalendarViewMonth),
    ViewOption(CalView.SCHEDULE, R.string.view_schedule, Icons.Outlined.ViewAgenda, Icons.Rounded.ViewAgenda),
)

/** Room under a list's last row for "+" (56dp and its 16dp margins). */
private val FAB_SPACE = 88.dp

/**
 * How much of Te plannen shows on a phone at its peek: its handle (about 48dp) and its title row
 * with the count (56dp), nothing of the list itself.
 */
private val SHEET_PEEK = 104.dp

/** How much of the screen's height Te plannen takes half open (it never goes full screen). */
private const val SHEET_HALF = 0.55f

/**
 * The planner in three places (docs/redesign/step4-6.md, redesign step 4): Vandaag, Plannen (the
 * calendar with Te plannen under it on a phone, beside it on a tablet) and Overzicht, chosen in the
 * navigation bar (phone) or rail (tablet); a page (Overzicht's Alle pages, a project's page) opens
 * over a place with Back.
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
    val model = remember(state, settings, now, zone, view.calHidden, routineList, routinesNow.all) {
        CalendarModel(state, settings, now, zone, view.calHidden, routineList, routinesNow.all)
    }
    val days = CalendarRange.days(view.view, view.anchor, settings.weekStart, view.scheduleWeeks)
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
    // Opened with a row's calendar button: the task's planning picker opens at once.
    var taskPlan by remember { mutableStateOf(false) }
    // Several events from a calendar file, to pick from.
    var importList by rememberKept { mutableStateOf<List<ImportedEvent>?>(null) }
    var entryOpen by rememberKept { mutableStateOf<TimeEntry?>(null) }
    // "+" → Timer (start now), a time picked in the calendar (the "+" choice at that time) and Timer at that time.
    var newTimer by rememberSaveable { mutableStateOf(false) }
    // The task the new-timer form is filled in with (the play button in a task's panel).
    var newTimerTask by rememberKept { mutableStateOf<Task?>(null) }
    // A timer from an event's "Timer starten": its project, title and task (EventTimer).
    var newTimerEvent by rememberKept { mutableStateOf<EventTimer.Start?>(null) }
    var newAt by rememberSaveable { mutableStateOf<Long?>(null) }
    // From the block menu: the event to make a time slot of, and whether it is converted (else cloned).
    var asSlot by rememberKept { mutableStateOf<CalEvent?>(null) }
    // The end of a stretch marked in the calendar (long press and drag); null after a tap.
    var newEnd by rememberSaveable { mutableStateOf<Long?>(null) }
    // A tap on the all-day row: [newAt] is that day's midnight and the new item is for the whole day.
    var newAllDay by rememberSaveable { mutableStateOf(false) }
    var timerAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var pageGone by rememberSaveable { mutableStateOf(false) }
    var quickAdd by rememberKept { mutableStateOf<QuickAdd?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // A project page's ✎: that project's settings page (redesign step 4).
    var projectSettings by rememberSaveable { mutableStateOf<String?>(null) }
    // The page Settings opens on (the Routines tab's setup opens Routines).
    var settingsStart by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    // The routine whose form is open: its id, or "" for a new one.
    var routineOpen by rememberSaveable { mutableStateOf<String?>(null) }
    // A new routine made at a time picked in the calendar is planned there ("yyyy-MM-dd" + " HH:mm", or the day alone).
    var routineNewAt by rememberSaveable { mutableStateOf<String?>(null) }
    // A routine moment's menu, and Inplannen… for a routine (and the moment it moves).
    // A routine opened from its moment in the calendar, or with a row's calendar button.
    var routineMoment by remember { mutableStateOf<CalMoment?>(null) }
    var routinePlan by remember { mutableStateOf(false) }
    // The place (Vandaag, Plannen, Overzicht) and the page over it (redesign step 4).
    val place = view.place
    val page = view.page
    var search by rememberSaveable { mutableStateOf(false) }
    // The filter sheet open for Taken (0), Tijd (1), the calendar (2), Routines (3) or Te plannen (4), or none.
    var panelFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    var fabOpen by rememberSaveable { mutableStateOf(false) }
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
            BlockMenu.Action.CLONE -> asSlot = e
        }
    }
    var moveAsk by rememberKept { mutableStateOf<Triple<CalEvent, Long, Long>?>(null) }

    // Notifications, widgets, launcher shortcuts and the share sheet open a panel here.
    LaunchedEffect(target, state.data, routinesNow.loaded) {
        val t = target ?: return@LaunchedEffect
        val (kind, id) = t.substringBefore(':') to t.substringAfter(':', "")
        // Places, Overzicht's pages, a project, a day and the old list links (docs/redesign/step4-6.md section 2).
        Navigation.target(t)?.let { nav ->
            vm.setPlace(nav.place)
            nav.page?.let { vm.openPage(it) }
            nav.day?.let { vm.openDay(it) }
            vm.consumeTarget()
            return@LaunchedEffect
        }
        when (kind) {
            "event" -> state.data.events.firstOrNull { it.key == id }?.let { eventTarget = EventTarget.Existing(it) }
            "task" -> state.data.tasks.firstOrNull { it.id == id }?.let { taskOpen = it }
            // A routine row of a widget opens the routine, as a task row opens the task.
            "routine" -> if (routinesNow.loaded) {
                Routines.fromTarget(id, routinesNow.list, routinesNow.all, vm.routineNow())?.let { (r, m) ->
                    routinePlan = false
                    routineMoment = m
                    routineOpen = r.id
                }
            }
            "time" -> state.data.entries.firstOrNull { it.id == id }?.let { entryOpen = it }
            "play" -> state.data.tasks.firstOrNull { it.id == id }?.let { vm.startTimer(it.projectId, it.title, it) }
            "timer" -> if (id == "stop") state.data.running?.let { run -> if (Toggl.togglId(run.id) != null) vm.stopTogglTimer(run) else vm.stopTimer(run) }
            // A widget's "+" asks first what to make, as "+" in the app.
            // "new:<kind>:<project>": the Project widget's Blok plannen and ▶ fill in its project.
            "new" -> if (id == NewKinds.CHOOSE) chooseNew = true else when (NewKinds.ofTarget(id.substringBefore(':'))) {
                NewKind.EVENT -> eventTarget = EventTarget.New(
                    Dates.at(Dates.dayOf(now, zone), Dates.minuteOfDay(now, zone) / 60 * 60 + 60, zone),
                    project = NewKinds.targetProject(id)?.takeIf { p -> settings.projects.any { it.id == p } },
                )
                NewKind.TIMER -> {
                    NewKinds.targetProject(id)?.let { p -> newTimerEvent = EventTimer.Start(p, "", null) }
                    newTimer = true
                }
                NewKind.TASK -> quickAdd = QuickAdd()
                NewKind.ROUTINE -> routineOpen = ""
                null -> Unit
            }
        }
        if (kind == "routine") { if (routinesNow.loaded || !vm.routinesReady()) vm.consumeTarget() } else if (kind == "new" || state.data.updatedAt != null) vm.consumeTarget()
    }
    LaunchedEffect(shared) {
        shared?.let { quickAdd = QuickAdd(it.first, it.second) }
        vm.consumeShared()
    }
    // A calendar file or link opened with or shared to Planner.
    LaunchedEffect(calendarOpen) {
        when (val o = calendarOpen ?: return@LaunchedEffect) {
            is CalendarOpen.New -> {
                val one = o.events.singleOrNull()
                if (one != null) eventTarget = EventTarget.New(one.start, one.end, imported = one) else importList = o.events
            }
            is CalendarOpen.Event -> eventTarget = EventTarget.Existing(o.event)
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
                if (r == SnackbarResult.ActionPerformed) n.retry()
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
                is Notice.NoteChanged -> n.undo
                is Notice.TimerSaved -> n.undo
                is Notice.TaskCompleted -> n.undo
                is Notice.RoutineTicked -> n.undo
                is Notice.RoutineAutoTicked -> n.undo
                is Notice.RoutinePlanned -> n.undo
                is Notice.RoutineReopened -> n.undo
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
                    vm.dropRoutine(item.routine, item.moment, at.toLocalDate(), "%02d:%02d".format(at.hour, at.minute))
                }
                is DropHit.AllDay -> vm.dropRoutine(item.routine, item.moment, hit.day, null)
                is DropHit.Day -> vm.dropRoutine(item.routine, item.moment, hit.day, item.moment?.time)
                DropHit.Routines -> item.moment?.let { vm.unplanRoutine(it) }
                DropHit.Taken, DropHit.Cancel, null -> {}
            }
            // A project from Tijd's list: a new time slot of that project.
            is DragItem.ProjectItem -> {
                val nextHour = { day: LocalDate -> Dates.at(day, (Dates.minuteOfDay(now, zone) / 60 + 1) * 60 % (24 * 60), zone) }
                when (hit) {
                    is DropHit.Time -> vm.dropProject(item.project.id, hit.start, item.minutes)
                    // A day without an hour: the form, on that day.
                    is DropHit.AllDay -> eventTarget = EventTarget.New(nextHour(hit.day), project = item.project.id)
                    is DropHit.Day -> eventTarget = EventTarget.New(nextHour(hit.day), project = item.project.id)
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
                    if (e.guests.isNotEmpty()) moveAsk = Triple(e, times.first, times.second) else vm.moveEvent(e, times.first, false, times.second)
                }
            }
        }
    }

    val openEvent = { e: CalEvent -> eventTarget = EventTarget.Existing(e) }
    val openTask = { t: Task -> taskPlan = false; taskOpen = t }
    val openEntry = { e: TimeEntry -> entryOpen = e }
    // A timer that started opens its own screen, also after a single tap on ▶ (Wim, 2026-12-11).
    LaunchedEffect(Unit) { vm.started.collect { e -> taskOpen = null; entryOpen = e } }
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
        val start = at ?: Dates.at(day ?: Dates.dayOf(now, zone), (Dates.minuteOfDay(now, zone) / 60 + 1) * 60 % (24 * 60), zone)
        // "+" on another day than today: a new task is planned for that day (the whole day).
        val otherDay = day?.takeIf { at == null && it != Dates.dayOf(now, zone) }
        when (kind) {
            NewKind.EVENT -> eventTarget = EventTarget.New(start, end, allDay = allDay)
            // A time picked in the calendar is the new task's planning, as on the PC.
            // A tap (no drag) picks a moment: the task has only a start (Wim, 2026-12-04).
            NewKind.TASK -> quickAdd = when {
                at != null -> QuickAdd(start = at, end = end, allDay = allDay)
                otherDay != null -> QuickAdd(start = Dates.startOfDay(otherDay, zone), end = Dates.startOfDay(otherDay.plusDays(1), zone), allDay = true)
                else -> QuickAdd()
            }
            NewKind.TIMER -> if (NewKinds.timerStartsNow(at)) newTimer = true else timerAt = at
            NewKind.ROUTINE -> if (vm.routinesReady()) {
                routineNewAt = at?.let { a -> Dates.dayOf(a, zone).toString() + if (allDay) "" else " " + Dates.minuteOfDay(a, zone).let { m -> "%02d:%02d".format(m / 60, m % 60) } }
                routineOpen = ""
            } else {
                settingsStart = SettingsPage.ROUTINES
                showSettings = true
            }
        }
    }
    run {
        // Te plannen at its peek or half open is remembered on this device (Wim, 2026-12-15).
        val sheet = rememberBottomSheetScaffoldState(
            rememberStandardBottomSheetState(initialValue = if (view.sheetOpen) SheetValue.Expanded else SheetValue.PartiallyExpanded, skipHiddenState = true),
        )
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { root[0] = it }) {
            val wide = maxWidth >= 840.dp
            val narrow = maxWidth < 400.dp
            val onCalendar = place == Place.PLAN && page == null
            // The running timer: a bar above the navigation on Plannen and Overzicht, inside the Nu card on Vandaag.
            val barShown = Navigation.timerBar(place, page)
            // "+" sits on the timer bar's line at its right end (Wim, 2026-12-08); on a tablet's Plannen over Te plannen.
            val fabBesideBar = FabPlacement.besideTimerBar(wide, onCalendar)
            val offlineShown = offline || waiting > 0
            // One top bar per place (docs/redesign/step4-6.md section 2): its title, its own action, then search and Instellingen.
            val placeBar: @Composable (String, String?, @Composable () -> Unit) -> Unit = { title, sub, action ->
                TopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    actions = {
                        action()
                        if (offlineShown) OfflineIndicator(offline, waiting, state.data.onlineAt ?: state.data.updatedAt, vm::pullToRefresh)
                        IconTooltip(stringResource(R.string.search)) { IconButton(onClick = { search = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search)) } }
                        SettingsButton { showSettings = true }
                    },
                )
            }
            // A page over a place: Back, its title (a project with its colour), and ✎ for a project.
            val pageBar: @Composable () -> Unit = {
                val pg = page
                val project = (pg as? PlacePage.ProjectPage)?.let { settings.project(it.id) }
                TopAppBar(
                    navigationIcon = {
                        IconTooltip(stringResource(R.string.action_back)) { IconButton(onClick = vm::closePage, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back)) } }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (project != null) {
                                ColorDot(hexColor(project.color), size = 12)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                when (pg) {
                                    is PlacePage.ProjectPage -> project?.name.orEmpty()
                                    is PlacePage.All -> stringResource(allTitle(pg.kind))
                                    null -> ""
                                },
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    actions = {
                        when (pg) {
                            is PlacePage.All -> when (pg.kind) {
                                PlacePage.Kind.TASKS -> FilterButton(false, view, settings) { panelFilter = 0 }
                                PlacePage.Kind.TIME -> FilterButton(true, view, settings) { panelFilter = 1 }
                                PlacePage.Kind.ROUTINES -> if (routinesReady) to.wim.planner.ui.routines.RoutinesFilterButton(view.routinesFilter, { panelFilter = 3 }, view.routinesUnplanned)
                            }
                            is PlacePage.ProjectPage -> if (project != null) {
                                IconTooltip(stringResource(R.string.project_settings_open)) {
                                    IconButton(onClick = { projectSettings = project.id }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.project_settings_open)) }
                                }
                            }
                            null -> {}
                        }
                    },
                )
            }
            // The month is cut short when the buttons beside it leave no room for it in full
            // (a phone shows four, five with the offline sign; a wide window has its own layout).
            val barIcons = if (offline || waiting > 0) 5 else 4
            val shortTitle = narrow || (!wide && Format.titleNeedsShort(Format.monthTitle(view.anchor, today), maxWidth.value, barIcons))
            // Reset zoom shows only while Dag, 3 dagen or Week is pinched away from the normal height.
            val zoomed = view.view in TIMED_VIEWS && GridZoom.isZoomed(view.gridZoom)
            val resetZoom = { vm.setGridZoom(1f) }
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
                        if (wide) {
                            ViewSwitch(view.view, vm::setView, Modifier.padding(end = 8.dp))
                            if (zoomed) IconTooltip(stringResource(R.string.reset_zoom)) { IconButton(onClick = resetZoom, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.FitScreen, contentDescription = stringResource(R.string.reset_zoom)) } }
                        }
                        CalendarFilterButton(state.data.calendars, settings, view.calHidden) { panelFilter = 2 }
                        if (offline || waiting > 0) OfflineIndicator(offline, waiting, state.data.onlineAt ?: state.data.updatedAt, vm::pullToRefresh)
                        // "Naar vandaag": an icon button, only while today is out of view (Vandaag is a place now).
                        if (!todayShown) IconTooltip(stringResource(R.string.to_today)) { IconButton(onClick = vm::today, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Today, contentDescription = stringResource(R.string.to_today)) } }
                        // On a phone a sideways swipe on the calendar goes to the previous or next period.
                        if (wide) {
                            IconTooltip(stringResource(R.string.previous)) { IconButton(onClick = { vm.step(false) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.ChevronLeft, contentDescription = stringResource(R.string.previous)) } }
                            IconTooltip(stringResource(R.string.next)) { IconButton(onClick = { vm.step(true) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.ChevronRight, contentDescription = stringResource(R.string.next)) } }
                        }
                        IconTooltip(stringResource(R.string.search)) { IconButton(onClick = { search = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search)) } }
                        SettingsButton { showSettings = true }
                    },
                )
            }
            // On a phone the views are a row of buttons under the bar (Wim, 2026-12-14). It stays while the
            // list under the calendar is half open: the calendar above it is still the one being planned in.
            val calendarTop: @Composable () -> Unit = {
                Column {
                    calendarBar()
                    if (!wide) {
                        run {
                            Row(Modifier.padding(start = 16.dp, end = if (zoomed) 4.dp else 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                LabelOrIconChoice(
                                    options = VIEWS,
                                    selected = VIEWS.firstOrNull { it.view == view.view } ?: VIEWS[2],
                                    optionLabel = { stringResource(it.label) },
                                    optionIcon = { o, on -> if (on) o.selectedIcon else o.icon },
                                    onChoose = { vm.setView(it.view) },
                                    groupLabel = stringResource(R.string.view_label),
                                    modifier = Modifier.weight(1f),
                                )
                                if (zoomed) IconTooltip(stringResource(R.string.reset_zoom)) { IconButton(onClick = resetZoom, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.FitScreen, contentDescription = stringResource(R.string.reset_zoom)) } }
                            }
                        }
                    }
                }
            }
            val dateLine = Format.dayLong(today)
            val topBar: @Composable () -> Unit = {
                when {
                    page != null -> pageBar()
                    place == Place.PLAN -> calendarTop()
                    place == Place.TODAY -> placeBar(stringResource(R.string.place_today), dateLine) {}
                    else -> placeBar(stringResource(R.string.place_overview), null) {}
                }
            }
            // monthMax: the room the folded-out month may take. On a phone that is the space above the
            // Taken sheet's peek, so the sheet never covers its last week; on a very short screen it scrolls.
            val calendar: @Composable (Modifier, Dp) -> Unit = { mod, monthMax ->
                // Tijd blokkeren in the calendar's menu of a planned task or routine moment (redesign step 3).
                val blockTime = to.wim.planner.ui.calendar.BlockTimeActions(
                    task = { t ->
                        if (!to.wim.planner.data.model.TimeBlock.offerTask(t, model.state.membership.hostOf[t.id], settings.projects, zone)) null else ({ vm.blockTask(t) })
                    },
                    moment = { m ->
                        val start = model.momentStart(m)
                        val inBlock = start == null || m.id in model.routineHosts(java.time.LocalDate.parse(m.day))
                        if (start == null || !to.wim.planner.data.model.TimeBlock.offerRoutine(m.routine, m.time, settings.projects, inBlock)) {
                            null
                        } else {
                            val minutes = m.log?.minutes ?: to.wim.planner.data.model.Routines.minutesOf(m.routine, settings.projects)
                            ({ vm.blockRoutine(m.routine, start, start + minutes * to.wim.planner.data.model.Dates.MINUTE) })
                        }
                    },
                )
                CompositionLocalProvider(LocalRoutineMoment provides { m: CalMoment -> routinePlan = false; routineMoment = m; routineOpen = m.routine.id }, to.wim.planner.ui.calendar.LocalBlockTime provides blockTime) {
                Column(mod) {
                    AnimatedVisibility(monthOpen, enter = expandVertically(), exit = shrinkVertically()) {
                        // A dot per colour of what is on a day: the shown events and planned tasks.
                        val dotItems = remember(model.data.events, model.data.tasks, model.viewSettings) {
                            model.data.events.filter(model::visible).map { Triple(it.start, it.end, model.eventColor(it)) } +
                                model.data.tasks.filter(model::taskVisible).mapNotNull { t -> Planning.planOf(t, zone)?.let { p -> Triple(p.start, p.end, model.taskColor(t)) } }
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
                                onResizeEvent = { e, end -> if (e.guests.isNotEmpty()) moveAsk = Triple(e, e.start, end) else vm.resizeEvent(e, end, false) },
                                onStep = vm::step,
                                onShift = vm::shiftDays,
                                byDay = view.view == CalView.THREE_DAYS,
                                modifier = Modifier.fillMaxSize(),
                                zoom = view.gridZoom,
                                onZoom = vm::setGridZoom,
                            )
                        }
                    }
                }
                }
            }
            // Te plannen (docs/redesign/step4-6.md section 3): under the calendar on a phone (peek and half,
            // never full), beside it on a tablet. A planned task or routine dragged back onto it leaves the calendar.
            val sheetOpen = !wide && sheet.bottomSheetState.targetValue == SheetValue.Expanded
            val toggleSheet: () -> Unit = {
                if (!wide) scope.launch { if (sheet.bottomSheetState.currentValue == SheetValue.Expanded) sheet.bottomSheetState.partialExpand() else sheet.bottomSheetState.expand() }
            }
            val nextHourOn = { day: LocalDate -> Dates.at(day, (Dates.minuteOfDay(now, zone) / 60 + 1) * 60 % (24 * 60), zone) }
            val planGroups = to.wim.planner.ui.places.rememberPlanGroups(model, vm, view, days)
            val lists: @Composable (Modifier) -> Unit = { mod ->
                to.wim.planner.ui.places.PlanSheet(
                    model, vm, planGroups, drag,
                    onOpenTask = openTask,
                    onPlanTask = { t -> taskPlan = true; taskOpen = t },
                    onPlay = play,
                    onOpenRoutine = { r -> routineMoment = null; routinePlan = false; routineOpen = r.id },
                    onPlanRoutine = { r -> routineMoment = null; routinePlan = true; routineOpen = r.id },
                    onPlanProject = { p -> eventTarget = EventTarget.New(nextHourOn(NewKinds.plusDay(days, view.anchor, today)), project = p.id) },
                    header = {
                        to.wim.planner.ui.places.PlanSheetHead(
                            to.wim.planner.ui.places.planCount(planGroups), view.planFilter.on || view.planShowPlanned,
                            onToggle = toggleSheet, onFilter = { panelFilter = 4 },
                        )
                    },
                    modifier = mod,
                )
            }
            // Overzicht › Alle taken: the Taken board, with its own filter (in the top bar).
            val tasksTab: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    RefreshBox(isRefreshing = refreshShown && !state.initial, onRefresh = vm::pullToRefresh, modifier = Modifier.weight(1f)) {
                        // The tab's top (the period, the summary and the list's row) slides away with the list
                        // and comes back on the first scroll up, the same on Taken, Routines and Tijd.
                        ScrollAwayHeader(
                            header = {
                                // The same top on every list (Wim, 2026-12-15): the period with the filter at its end, then the summary.
                                to.wim.planner.ui.tasks.TabTop(
                                    view.tasksDates.range.kind,
                                    { k -> vm.setTasksDates(view.tasksDates.copy(range = to.wim.planner.data.model.TaskDateRange.of(k), from = null, to = null)) },
                                    strip = {},
                                    filter = { FilterButton(false, view, settings) { panelFilter = 0 } },
                                )
                            },
                            // A readable column on a tablet.
                            modifier = Modifier.fillMaxHeight().readableWidth(),
                        ) {
                            TasksPanel(
                                model, drag, openTask, play, onSetup = { showSettings = true }, onRetry = vm::reload,
                                filter = view.tasksPanelFilter, group = view.tasksGroup,
                                // The last rows scroll clear of "+".
                                modifier = Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.surface,
                                tileColor = MaterialTheme.colorScheme.surfaceContainer, draggable = false,
                                bottomSpace = FAB_SPACE,
                                onComplete = { t, status -> vm.completeTask(t, status) }, canComplete = vm::canComplete, completeChoices = vm::completeChoices,
                                folded = view.tasksCollapsed, onFold = { k, shut -> vm.setFolded(to.wim.planner.data.model.FoldList.TASKS, k, shut) },
                                listState = tasksList,
                            )
                        }
                    }
                }
            }
            // Overzicht › Alle registraties: the Tijd board (Lopende timers, Recent, the invoiced filter).
            val timeTab: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    val board by vm.timeBoard.collectAsState()
                    RefreshBox(
                        isRefreshing = refreshShown,
                        onRefresh = { vm.pullToRefresh(); vm.loadTimeBoard(force = true, pulled = true) },
                        modifier = Modifier.weight(1f),
                    ) {
                        TimeBoard(model, vm, view, onOpenEntry = openEntry, onSetup = { showSettings = true }, onFilter = { panelFilter = 1 }, modifier = Modifier.fillMaxHeight().readableWidth(), listState = timeList)
                    }
                }
            }
            // Overzicht › Alle routines: the Routines board with its filters and the paused routines.
            val routinesTab: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    val routinesState by vm.routines.collectAsState()
                    RefreshBox(isRefreshing = routinesState.loading && routinesState.loaded, onRefresh = vm::loadRoutines, modifier = Modifier.weight(1f)) {
                        RoutinesBoard(
                            vm, settings,
                            onSetup = { settingsStart = SettingsPage.ROUTINES; showSettings = true },
                            onOpen = { r -> routineOpen = r.id },
                            onNew = { routineOpen = "" },
                            onFilter = { panelFilter = 3 },
                            modifier = Modifier.fillMaxSize().readableWidth(),
                            listState = routinesList,
                        )
                    }
                }
            }
            // Back: a page closes (to the page under it, else the place); a day opened from the week or
            // month returns there (as Google Calendar); Te plannen half open folds to its peek first;
            // another place goes back to the start place (as a navigation bar does).
            BackHandler(page != null) { vm.closePage() }
            BackHandler(onCalendar && view.backTo != null) { vm.back() }
            BackHandler(!wide && onCalendar && sheetOpen) { scope.launch { sheet.bottomSheetState.partialExpand() } }
            val home = Place.home(settings)
            BackHandler(page == null && place != home && !(onCalendar && (view.backTo != null || sheetOpen))) { vm.setPlace(home) }
            var sheetAreaHeight by remember { mutableIntStateOf(0) }
            val projectOpen = (page as? PlacePage.ProjectPage)?.let { settings.project(it.id) }
            // A project page whose project is gone (deleted elsewhere) closes.
            LaunchedEffect(page, projectOpen == null) { if (page is PlacePage.ProjectPage && projectOpen == null) vm.closePage() }
            val openRoutine = { r: to.wim.planner.data.model.Routine -> routineMoment = null; routinePlan = false; routineOpen = r.id }
            // A place without the calendar, or a page over it.
            val body: @Composable (Modifier) -> Unit = { mod ->
                when (val pg = page) {
                    is PlacePage.All -> when (pg.kind) {
                        PlacePage.Kind.TASKS -> tasksTab(mod)
                        PlacePage.Kind.ROUTINES -> routinesTab(mod)
                        PlacePage.Kind.TIME -> timeTab(mod)
                    }
                    is PlacePage.ProjectPage -> if (projectOpen != null) {
                        to.wim.planner.ui.places.ProjectScreen(
                            projectOpen, model, vm, view, drag, openTask, play, openEntry, openRoutine,
                            onNewRoutine = { routineMoment = null; routinePlan = false; routineOpen = "" },
                            onPlanBlock = { eventTarget = EventTarget.New(nextHourOn(today), project = projectOpen.id) },
                            onStartTimer = { newTimerEvent = EventTimer.Start(projectOpen.id, "", null); newTimer = true },
                            onSetup = { projectSettings = projectOpen.id },
                            modifier = mod.readableWidth(),
                        )
                    }
                    null -> RefreshBox(isRefreshing = refreshShown && !state.initial, onRefresh = vm::pullToRefresh, modifier = mod) {
                        CompositionLocalProvider(LocalRoutineMoment provides { m: CalMoment -> routinePlan = false; routineMoment = m; routineOpen = m.routine.id }) {
                            if (place == Place.OVERVIEW) {
                                to.wim.planner.ui.places.OverviewScreen(model, vm, view, onOpen = { vm.openPage(it) }, modifier = Modifier.fillMaxSize().readableWidth())
                            } else {
                                to.wim.planner.ui.places.TodayScreen(
                                    model, vm, drag, openEvent, openTask, openEntry, openRoutine, play,
                                    onRunning = { vm.openPage(PlacePage.All(PlacePage.Kind.TIME), Place.OVERVIEW) },
                                    modifier = Modifier.fillMaxSize().readableWidth(),
                                )
                            }
                        }
                    }
                }
            }
            // The running timer above the navigation, on Plannen and Overzicht (on Vandaag it is in the Nu card).
            val timerBoardNow by vm.timeBoard.collectAsState()
            val timerShown = barShown && Toggl.barTimer(running, timerBoardNow.entries) != null
            val choosePlace = { p: Place -> if (p == place && page == null && p == Place.PLAN) vm.today() else vm.setPlace(p) }

            if (wide) {
                // A tablet: a navigation rail on the left; Plannen has Te plannen beside the calendar.
                Row(Modifier.fillMaxSize()) {
                    PlacesRail(place, choosePlace)
                    Scaffold(topBar = topBar, snackbarHost = { BaseSnackbarHost(Modifier.padding(bottom = maxOf(80, snackLift).dp)) }, modifier = Modifier.weight(1f)) { pad ->
                        Column(Modifier.padding(pad).fillMaxSize()) {
                            if (onCalendar) {
                                Row(Modifier.weight(1f).fillMaxWidth()) {
                                    calendar(Modifier.weight(1f).fillMaxHeight(), Dp.Unspecified)
                                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    lists(Modifier.width(360.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow))
                                }
                            } else {
                                body(Modifier.weight(1f).fillMaxWidth())
                            }
                            if (barShown) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                        }
                    }
                }
            } else if (onCalendar) {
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
                // Shut or half open is kept for the next time, once the sheet has settled.
                val settled = sheet.bottomSheetState.currentValue
                LaunchedEffect(settled, drag.dragging, foldedForDrag) {
                    if (!drag.dragging && !foldedForDrag) vm.setSheetOpen(settled == SheetValue.Expanded)
                }
                // The month folded out under the title and the half open list don't fit together:
                // opening the month folds the list shut, opening the list folds the month back.
                LaunchedEffect(monthOpen) {
                    if (monthOpen && sheet.bottomSheetState.currentValue == SheetValue.Expanded) sheet.bottomSheetState.partialExpand()
                }
                LaunchedEffect(sheet.bottomSheetState.targetValue) {
                    if (sheet.bottomSheetState.targetValue == SheetValue.Expanded) monthOpen = false
                }
                Column(Modifier.fillMaxSize()) {
                    BottomSheetScaffold(
                        scaffoldState = sheet,
                        topBar = topBar,
                        snackbarHost = { BaseSnackbarHost(Modifier.padding(bottom = FabPlacement.overSheet(snackLift, SHEET_PEEK.value.toInt()).dp)) },
                        sheetPeekHeight = SHEET_PEEK,
                        sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        sheetContent = { lists(Modifier.fillMaxWidth().heightIn(min = 300.dp).fillMaxHeight(SHEET_HALF)) },
                        modifier = Modifier.weight(1f).onSizeChanged { sheetAreaHeight = it.height },
                    ) { pad ->
                        BoxWithConstraints(Modifier.padding(pad).fillMaxSize()) {
                            calendar(Modifier.fillMaxSize(), (maxHeight - SHEET_PEEK).coerceAtLeast(96.dp))
                        }
                    }
                    if (timerShown) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                    PlacesBar(place, choosePlace)
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Scaffold(
                        topBar = topBar, snackbarHost = { BaseSnackbarHost(Modifier.padding(bottom = snackLift.dp)) },
                        contentWindowInsets = WindowInsets.statusBars, modifier = Modifier.weight(1f),
                    ) { pad ->
                        body(Modifier.padding(pad).fillMaxSize())
                    }
                    if (timerShown) TimerBar(model, vm, onOpen = openEntry, besideFab = fabBesideBar)
                    PlacesBar(place, choosePlace)
                }
            }

            // "+" and its menu, over a scrim while open, in every place: the four kinds, the one that fits
            // the place highlighted (Vandaag → Taak, Plannen → Afspraak, Overzicht → Timer). Hidden while
            // dragging and while a panel covers the screen; on Plannen it rides on Te plannen's top edge.
            val panelOpen = eventTarget != null || taskOpen != null || entryOpen != null || newTimer || newAt != null || chooseNew || timerAt != null || quickAdd != null || showSettings || search || routineOpen != null || projectSettings != null
            val fabVisible = !drag.dragging && !panelOpen
            LaunchedEffect(fabVisible, place, page) { if (!fabVisible) fabOpen = false }
            val fitKind = when (val pg = page) {
                is PlacePage.All -> when (pg.kind) {
                    PlacePage.Kind.TASKS -> NewKind.TASK
                    PlacePage.Kind.ROUTINES -> NewKind.ROUTINE
                    PlacePage.Kind.TIME -> if (canTime) NewKind.TIMER else NewKind.EVENT
                }
                is PlacePage.ProjectPage -> NewKind.TASK
                null -> Navigation.plusKind(place, canTime)
            }
            // Above the navigation bar on a phone, and above Te plannen's peek on Plannen; while a timer runs
            // on the timer bar's line, at its right end.
            val navBase = if (wide) 0 else NAV_HEIGHT
            val fabBase = navBase + if (!wide && onCalendar && !timerShown) SHEET_PEEK.value.toInt() else 0
            val fabBottom = FabPlacement.bottom(fabBase, timerShown, fabBesideBar).dp
            // The snackbar keeps clear of "+" where "+" stands over the place's own area.
            val outside = navBase + if (timerShown) FabPlacement.BAR_HEIGHT + FabPlacement.BAR_MARGIN * 2 else 0
            SideEffect {
                val fabTop = fabBottom.value.toInt() + FabPlacement.FAB
                snackLift = if (fabVisible && fabTop > outside) fabTop - outside + FabPlacement.BAR_MARGIN else 0
            }
            FabScrim(fabOpen && fabVisible) { fabOpen = false }
            // On a phone "+" rides on Te plannen's top edge while it is pulled up, so the sheet never slides under it.
            val peekPx = with(LocalDensity.current) { SHEET_PEEK.roundToPx() }
            val sheetRise: Density.() -> IntOffset = {
                val top = if (wide || !onCalendar || timerShown) null else runCatching { sheet.bottomSheetState.requireOffset() }.getOrNull()
                IntOffset(0, if (top == null) 0 else FabPlacement.rise(sheetAreaHeight, peekPx, top))
            }
            AnimatedVisibility(
                fabVisible,
                enter = fadeIn(Motion.enter()) + scaleIn(Motion.enter(), initialScale = 0.8f),
                exit = fadeOut(Motion.exit()) + scaleOut(Motion.exit(), targetScale = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(sheetRise)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = fabBottom),
            ) {
                FabMenu(fabOpen, { fabOpen = it }, kinds, fitKind) { k ->
                    if (onCalendar) onNew(k, null, NewKinds.plusDay(days, view.anchor, today)) else onNew(k, null, null)
                }
            }

            // While something is dragged, a cancel zone: drop it there to change nothing. For an item lifted
            // from Te plannen it lies on that sheet's peek and the navigation, where the finger started
            // (Wim, 2026-12-15); for one from the calendar, or beside it on a tablet, over the top bar.
            if (drag.dragging) {
                if (!wide && drag.item?.fromList == true) CancelZone(drag, Modifier.align(Alignment.BottomCenter), onSheet = true, extra = (outside).dp)
                else CancelZone(drag, Modifier.align(Alignment.TopCenter))
            }

            // The lifted item follows the finger, a little above and beside it so the finger does not cover it.
            val lift = with(LocalDensity.current) { IntOffset(16.dp.roundToPx(), 32.dp.roundToPx()) }
            drag.item?.let { item ->
                val local = root[0]?.takeIf { it.isAttached }?.windowToLocal(drag.position) ?: drag.position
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
                    modifier = Modifier.offset { IntOffset(local.x.toInt() - lift.x, local.y.toInt() - lift.y) }.widthIn(max = 220.dp),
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
        ImportSheet(
            events = list,
            calendars = to.wim.planner.data.model.CalendarOrder.sort(state.data.calendars.filter { it.writable }, settings),
            colorOf = { settings.cal[it.id]?.color ?: it.color },
            zone = zone,
            onOpen = { e -> importList = null; eventTarget = EventTarget.New(e.start, e.end, imported = e) },
            onAdd = { calId, chosen -> vm.addImported(calId, chosen) { importList = null } },
            onDismiss = { importList = null },
        )
    }
    eventTarget?.let { EventDialog(it, model, vm, onOpenTask = { t -> taskOpen = t }, onAction = blockAction, onDismiss = { eventTarget = null }, onStartTimer = { s -> eventTarget = null; newTimerEvent = s; newTimer = true }) }
    taskOpen?.let { t ->
        val live = state.data.tasks.firstOrNull { it.id == t.id } ?: t
        TaskDialog(live, model, vm, onOpenEntry = openEntry, onStartTimer = { t -> taskOpen = null; newTimerTask = t; newTimer = true }, onDismiss = { taskOpen = null; taskPlan = false }, planFirst = taskPlan)
    }
    entryOpen?.let { e ->
        if (e.readOnly) {
            // Toggl Track: shown, never edited.
            TogglEntryDialog(state.toggl.firstOrNull { it.id == e.id } ?: e, model, vm, onDismiss = { entryOpen = null })
        } else {
            // A running or visible entry, or one of "Recent".
            val live = state.data.entries.firstOrNull { it.id == e.id } ?: state.data.recent.firstOrNull { it.id == e.id } ?: e
            TimeEntryDialog(live, model, vm, onOpenTask = { t -> entryOpen = null; taskOpen = t }, onDismiss = { entryOpen = null })
        }
    }
    if (newTimer) NewTimerSheet(model, vm, task = newTimerTask, event = newTimerEvent, onDismiss = { newTimer = false; newTimerTask = null; newTimerEvent = null })
    newAt?.let { at ->
        NewAtSheet(at, newEnd, newAllDay, if (newAllDay) NewKinds.offered(canTime, allDay = true) else kindsAt, zone, onPick = { onNew(it, at, null) }, onDismiss = { newAt = null; newEnd = null; newAllDay = false })
    }
    if (chooseNew) NewAtSheet(null, null, false, kinds, zone, onPick = { onNew(it, null, null) }, onDismiss = { chooseNew = false })
    timerAt?.let { at -> NewTimerSheet(model, vm, onDismiss = { timerAt = null }, range = NewKinds.pickedRange(at)) }
    if (pageGone) {
        // As Time Tracker: the time entry's page was deleted in Notion (or is no longer shared).
        AlertDialog(
            onDismissRequest = { pageGone = false },
            title = { Text(stringResource(R.string.page_gone_title)) },
            text = { Text(stringResource(R.string.page_gone_body) + " " + stringResource(R.string.page_gone_hint)) },
            confirmButton = { TextButton(onClick = { pageGone = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_close)) } },
        )
    }
    quickAdd?.let { TaskSheet(it, model, vm, onDismiss = { quickAdd = null }) }
    panelFilter?.let { tab ->
        // Every Notion status, not only the ones the loaded tasks have (Wim, 2026-12-05).
        val statuses = remember(settings.projects, state.data.schemas) {
            Facets.notionStatuses(
                settings.projects.flatMap { it.sources }.filterIsInstance<NotionSource>().mapNotNull { src ->
                    state.data.schemas[src.db]?.let { sc -> Facets.StatusList(sc.statusOptions.map { it.name }, sc.doneOptions, src.openOnly) }
                },
            )
        }
        if (tab == 4) {
            // Te plannen's own filter (this device): the projects and "Ook ingeplande tonen".
            PanelFilterSheet(
                stringResource(R.string.plan_filter), settings.projects, view.planFilter.hidden, { vm.setPlanFilter(to.wim.planner.data.model.PlaceViews.PlanFilter(it)) }, onDismiss = { panelFilter = null },
                changed = view.planFilter.on || view.planShowPlanned,
                onReset = { vm.setPlanFilter(to.wim.planner.data.model.PlaceViews.PlanFilter()); vm.setPlanShowPlanned(false) },
                extra = {
                    to.wim.planner.ui.components.SwitchRow(stringResource(R.string.plan_show_planned), view.planShowPlanned, vm::setPlanShowPlanned)
                },
            )
        } else if (tab == 3) {
            to.wim.planner.ui.routines.RoutinesFilterSheet(vm, onDismiss = { panelFilter = null })
        } else if (tab == 2) {
            CalendarFilterSheet(state.data.calendars, settings, view.calHidden, vm, onDismiss = { panelFilter = null })
        } else if (tab == 1) {
            // Tijd lists the projects that record time (a Notion time database or Toggl Track).
            val board by vm.timeBoard.collectAsState()
            val linked = remember(state.data.tasks, board.linked) { Facets.linkedMap(state.data.tasks, board.linked) }
            PanelFilterSheet(
                stringResource(R.string.filter_time), settings.projects.filter(TimePeriods::tracks), view.timeHidden, vm::setTimeHidden, onDismiss = { panelFilter = null },
                changed = PanelFilter.timeChanged(view.timeHidden, view.timeFilter, view.timePeriod) || PanelFilter.invoiceScopeOn(view.timeInvoiced, settings.projects), onReset = vm::resetTimeFilters,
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
                changed = PanelFilter.tasksChanged(view.tasksHidden, view.tasksFilter, view.tasksDates) || view.tasksUnplanned, onReset = vm::resetTasksFilters,
                extra = {
                    TaskScopeChoice(view.tasksUnplanned, vm::setTasksUnplanned)
                    TasksGroupChoice(view.tasksGroup, vm::setTasksGroup)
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
    // The one-time move of routine categories into projects asks once where routines without a
    // category go (docs/redesign/step3.md, section 2, point 2); "Later" asks again on the next start.
    val moveAsks by vm.routineMoveAsk.collectAsState()
    var moveLater by rememberSaveable { mutableStateOf(false) }
    if (moveAsks && !moveLater) {
        to.wim.planner.ui.routines.RoutineMoveDialog(vm, settings, onAnswer = { vm.answerRoutineMove(it) }, onLater = { moveLater = true })
    }
    asSlot?.let { e ->
        AsSlotSheet(
            e, settings.projects, state.data.calendars,
            onDone = { id ->
                asSlot = null
                vm.cloneAsSlot(e, id)
            },
            onDismiss = { asSlot = null },
        )
    }
    if (search) SearchScreen(
        model, routineList,
        onOpenTask = { taskOpen = it; search = false },
        onOpenEvent = { eventTarget = EventTarget.Existing(it); search = false },
        onOpenProject = { p -> search = false; vm.openPage(PlacePage.ProjectPage(p.id)) },
        onOpenRoutine = { r -> search = false; routineMoment = null; routinePlan = false; routineOpen = r.id },
        onDismiss = { search = false },
    )
    if (showSettings) SettingsScreen(vm, settings, state.data.calendars, accounts, onSignIn, onDismiss = { showSettings = false; settingsStart = null }, statusCals = remember(state.data.events) { DayLabels.typeCalendars(state.data.events) }, start = settingsStart)
    projectSettings?.let { id ->
        SettingsScreen(vm, settings, state.data.calendars, accounts, onSignIn, onDismiss = { projectSettings = null }, statusCals = remember(state.data.events) { DayLabels.typeCalendars(state.data.events) }, startProject = id)
    }
    routineOpen?.let { id ->
        RoutineDialog(
            vm, settings, id.ifEmpty { null },
            onDismiss = { routineOpen = null; routineMoment = null; routinePlan = false; routineNewAt = null },
            moment = routineMoment?.takeIf { it.routine.id == id },
            planFirst = routinePlan,
            newAt = routineNewAt.takeIf { id.isEmpty() },
        )
    }
    moveAsk?.let { (e, start, end) ->
        // A move keeps the length; a resize keeps the start.
        val save = { notify: Boolean -> if (start == e.start) vm.resizeEvent(e, end, notify) else vm.moveEvent(e, start, notify, end) }
        AlertDialog(
            onDismissRequest = { moveAsk = null },
            title = { Text(stringResource(R.string.notify_guests_title)) },
            text = { Text(stringResource(R.string.notify_guests_body)) },
            confirmButton = { TextButton(onClick = { moveAsk = null; save(false) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_no)) } },
            dismissButton = { TextButton(onClick = { moveAsk = null; save(true) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.notify_guests_yes)) } },
        )
    }
}

/** Taken's or Tijd's own filter ([time]), with a dot while it leaves anything out (or Taken shows complete tasks). */
@Composable
internal fun FilterButton(time: Boolean, view: ViewState, settings: to.wim.planner.data.model.PlannerSettings, onClick: () -> Unit) {
    val ids = settings.projects.map { it.id }
    // Niet gefactureerd and Niet ingepland are filters too (Wim, 2026-12-15: they left the list's top).
    val active = if (time) {
        PanelFilter.timeChanged(view.timeHidden.filter { it in ids }.toSet(), view.timeFilter, view.timePeriod) || PanelFilter.invoiceScopeOn(view.timeInvoiced, settings.projects)
    } else {
        view.tasksHidden.any { it in ids } || Facets.on(view.tasksFilter) || PanelFilter.datesChanged(view.tasksDates) || view.tasksUnplanned
    }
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
private fun CancelZone(drag: DragController, modifier: Modifier = Modifier, onSheet: Boolean = false, extra: Dp = 0.dp) {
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
            (if (onSheet) Modifier.navigationBarsPadding().height(SHEET_PEEK + extra) else Modifier.statusBarsPadding().heightIn(min = 64.dp)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Close, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.drop_to_cancel), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Instellingen, at the end of the top bar (the PC has it in the same place). */
@Composable
private fun SettingsButton(onClick: () -> Unit) {
    IconTooltip(stringResource(R.string.settings)) { IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings)) } }
}

/** The views with an hour grid, which a pinch zooms. */
private val TIMED_VIEWS = setOf(CalView.DAY, CalView.THREE_DAYS, CalView.WEEK)

/** Which calendars and projects the calendar shows, with a dot while some are hidden (as Taken's and Tijd's filter). */
@Composable
private fun CalendarFilterButton(calendars: List<to.wim.planner.data.model.CalendarInfo>, settings: to.wim.planner.data.model.PlannerSettings, hidden: Set<String>, onClick: () -> Unit) {
    val active = PanelFilter.calendarChanged(settings, calendars.map { it.id }, hidden)
    val label = stringResource(R.string.filter_calendar)
    val activeLabel = stringResource(R.string.filter_active)
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (active) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Icon(Icons.Outlined.FilterList, if (active) "$label, $activeLabel" else label)
        }
    }
}

/**
 * The calendar's filter: the calendars switched on in Settings and the projects' time slot
 * calendars (this device's own choice, #171). No projects since 2026-12-08 (Wim): time slots are
 * filtered by their calendar.
 */
@Composable
private fun CalendarFilterSheet(all: List<to.wim.planner.data.model.CalendarInfo>, settings: to.wim.planner.data.model.PlannerSettings, hidden: Set<String>, vm: PlannerViewModel, onDismiss: () -> Unit) {
    val calendars = to.wim.planner.data.model.CalendarOrder.sort(PanelFilter.filterCalendars(all, settings) { it.id }, settings)
    InputSheet(
        title = stringResource(R.string.filter_calendar),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_done), onClick = onDismiss),
        // Every calendar shown again, only while one is left out (Wim, 2026-12-05).
        secondary = PanelAction(stringResource(R.string.action_clear), enabled = PanelFilter.calendarChanged(settings, calendars.map { it.id }, hidden)) { vm.resetCalendarFilter() },
    ) {
        if (calendars.isNotEmpty()) FilterSection(stringResource(R.string.settings_calendars), list = true) {
            calendars.forEach { c ->
                val pref = settings.cal[c.id] ?: CalendarPref()
                CheckRow(
                    title = c.name,
                    checked = c.id !in hidden,
                    onChange = { on -> vm.setCalHidden(PanelFilter.toggle(hidden, c.id, on)) },
                    color = hexColor(pref.color ?: c.color),
                    padding = PaddingValues(),
                )
            }
        }
    }
}

/** Dag / 3 dagen / Week / Maand as a connected button group, in the app bar of a wide window. */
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
 * "+", the one way to make something new: Afspraak / Taak / Routine / Timer (with time tracking).
 * Material 3 Expressive's FAB menu (2026-12-05): the "+" grows into a close, the choices rise above
 * it, and Back closes the menu.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FabMenu(open: Boolean, setOpen: (Boolean) -> Unit, kinds: List<NewKind>, fit: NewKind?, onNew: (NewKind) -> Unit) {
    BackHandler(open) { setOpen(false) }
    FloatingActionButtonMenu(
        expanded = open,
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
            // The kind that fits the place (Vandaag → Taak, Plannen → Afspraak, Overzicht → Timer) stands out.
            val fits = kind == fit
            FloatingActionButtonMenuItem(
                onClick = { onNew(kind) },
                // Material hides the label from screen readers, so the icon carries the name.
                icon = { Icon(icon, stringResource(label)) },
                text = { Text(stringResource(label)) },
                containerColor = if (fits) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (fits) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** A place's name and its icons (outlined, and filled when chosen): Vandaag, Plannen, Overzicht. */
private fun placeLook(p: Place): Triple<Int, ImageVector, ImageVector> = when (p) {
    Place.TODAY -> Triple(R.string.place_today, Icons.Outlined.Today, Icons.Rounded.Today)
    Place.PLAN -> Triple(R.string.place_plan, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth)
    Place.OVERVIEW -> Triple(R.string.place_overview, Icons.Outlined.Insights, Icons.Rounded.Insights)
}

/** The phone's navigation bar: the three places (docs/redesign/step4-6.md section 2). */
@Composable
private fun PlacesBar(place: Place, onChoose: (Place) -> Unit) {
    NavigationBar {
        Place.entries.forEach { p ->
            val (label, icon, on) = placeLook(p)
            NavigationBarItem(
                selected = p == place,
                onClick = { onChoose(p) },
                icon = { Icon(if (p == place) on else icon, null) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

/** A tablet's navigation rail on the left: the three places. */
@Composable
private fun PlacesRail(place: Place, onChoose: (Place) -> Unit) {
    NavigationRail(Modifier.fillMaxHeight()) {
        Spacer(Modifier.weight(1f))
        Place.entries.forEach { p ->
            val (label, icon, on) = placeLook(p)
            NavigationRailItem(
                selected = p == place,
                onClick = { onChoose(p) },
                icon = { Icon(if (p == place) on else icon, null) },
                label = { Text(stringResource(label)) },
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/** The title of an Overzicht page: Alle taken, Alle routines, Alle registraties. */
private fun allTitle(k: PlacePage.Kind): Int = when (k) {
    PlacePage.Kind.TASKS -> R.string.all_tasks
    PlacePage.Kind.ROUTINES -> R.string.all_routines
    PlacePage.Kind.TIME -> R.string.all_time
}

/** The navigation bar's height on a phone (Material 3), above the system's navigation area. */
private const val NAV_HEIGHT = 80

/** The running timer: project colour, description, live counter and stop; tapping the bar edits it. */
@Composable
private fun TimerBar(model: CalendarModel, vm: PlannerViewModel, onOpen: (TimeEntry) -> Unit, besideFab: Boolean) {
    // Planner's own running timer, else a running Toggl timer (from the Tijd tab's entries).
    val board by vm.timeBoard.collectAsState()
    val run = Toggl.barTimer(model.data.running, board.entries) ?: return
    val tick by vm.now.collectAsState()
    val project = model.settings.project(run.projectId)
    // A card of its own above the navigation bar, in the accent colour: it is the one thing running.
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = AppShapes.Group,
        // Room at the right end for "+" (56dp and 16dp on either side) on the same line.
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = if (besideFab) FAB_SPACE else 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClickLabel = stringResource(R.string.action_edit)) { onOpen(run) }.padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorDot(hexColor(project?.color), size = 12)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(run.description.ifBlank { project?.name.orEmpty() }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Tabular figures, so the running clock does not jitter.
                Text(
                    TimeTracking.clock(tick - run.start),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                )
            }
            FilledIconButton(onClick = { if (Toggl.togglId(run.id) != null) vm.stopTogglTimer(run) else vm.stopTimer(run) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop)) }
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
