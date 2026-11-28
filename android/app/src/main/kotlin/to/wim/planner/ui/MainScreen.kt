package to.wim.planner.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.CalendarViewDay
import androidx.compose.material.icons.outlined.CalendarViewMonth
import androidx.compose.material.icons.outlined.CalendarViewWeek
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.R
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.repo.Notice
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.calendar.MonthView
import to.wim.planner.ui.calendar.TimeGrid
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.dialogs.EventDialog
import to.wim.planner.ui.dialogs.EventTarget
import to.wim.planner.ui.dialogs.NewTimerDialog
import to.wim.planner.ui.dialogs.QuickAdd
import to.wim.planner.ui.dialogs.QuickAddDialog
import to.wim.planner.ui.dialogs.TaskDialog
import to.wim.planner.ui.dialogs.TimeEntryDialog
import to.wim.planner.ui.dialogs.TimerPromptDialog
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.settings.SettingsScreen
import to.wim.planner.ui.tasks.TasksPanel
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import to.wim.planner.viewmodel.PlannerViewModel
import java.time.ZoneId
import to.wim.planner.data.auth.Service

/** The planner: drawer, top bar, calendar, Taken (sheet on a phone, pane on a tablet), FAB, timer bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: PlannerViewModel, onSignIn: (Service) -> Unit) {
    val res = LocalResources.current
    val settings by vm.settings.collectAsState()
    val state by vm.state.collectAsState()
    val view by vm.view.collectAsState()
    val now by vm.now.collectAsState()
    val accounts by vm.accountStates.collectAsState()
    val prompt by vm.prompt.collectAsState()
    val target by vm.openTarget.collectAsState()
    val shared by vm.shared.collectAsState()
    val zone = ZoneId.systemDefault()
    val model = CalendarModel(state, settings, now, zone)
    val days = CalendarRange.days(view.view, view.anchor, settings.weekStart)
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(androidx.compose.material3.DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    val drag = remember { DragController() }
    val root = remember { arrayOfNulls<LayoutCoordinates>(1) }

    var eventTarget by remember { mutableStateOf<EventTarget?>(null) }
    var taskOpen by remember { mutableStateOf<Task?>(null) }
    var entryOpen by remember { mutableStateOf<TimeEntry?>(null) }
    var newTimer by remember { mutableStateOf(false) }
    var quickAdd by remember { mutableStateOf<QuickAdd?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var fullTasks by remember { mutableStateOf(false) }
    var fabOpen by remember { mutableStateOf(false) }
    var moveAsk by remember { mutableStateOf<Pair<CalEvent, Long>?>(null) }

    // Notifications, widgets and the share sheet open a panel here.
    LaunchedEffect(target, state.data) {
        val t = target ?: return@LaunchedEffect
        val (kind, id) = t.substringBefore(':') to t.substringAfter(':', "")
        when (kind) {
            "event" -> state.data.events.firstOrNull { it.key == id }?.let { eventTarget = EventTarget.Existing(it) }
            "task" -> state.data.tasks.firstOrNull { it.id == id }?.let { taskOpen = it }
            "time" -> state.data.entries.firstOrNull { it.id == id }?.let { entryOpen = it }
            "play" -> state.data.tasks.firstOrNull { it.id == id }?.let { vm.startTimer(it.projectId, it.title, it) }
            "day" -> runCatching { java.time.LocalDate.parse(id) }.getOrNull()?.let { vm.openDay(it) }
            "new" -> when (id) {
                "event" -> eventTarget = EventTarget.New(Dates.at(Dates.dayOf(now, zone), Dates.minuteOfDay(now, zone) / 60 * 60 + 60, zone), false)
                "timer" -> newTimer = true
                "task" -> quickAdd = QuickAdd()
            }
        }
        if (kind == "new" || kind == "day" || state.data.updatedAt != null) vm.consumeTarget()
    }
    LaunchedEffect(shared) {
        shared?.let { quickAdd = QuickAdd(it.first, it.second) }
        vm.consumeShared()
    }
    LaunchedEffect(Unit) {
        vm.notices.collect { n ->
            val text = Format.notice(res, n) ?: return@collect
            val undo: (suspend () -> Unit)? = when (n) {
                is Notice.Planned -> ({ vm.repo.planTask(n.task, n.previous, quiet = true); Unit })
                is Notice.Unplanned -> ({ vm.repo.planTask(n.task, n.previous, quiet = true); Unit })
                is Notice.EventMoved -> n.undo
                is Notice.EventDeleted -> n.undo
                is Notice.TaskSaved -> n.undo
                else -> null
            }
            snackbar.currentSnackbarData?.dismiss()
            scope.launch {
                if (undo == null) {
                    snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
                } else {
                    // "Ongedaan maken" stays 6 seconds.
                    val r = withTimeoutOrNull(6000) { snackbar.showSnackbar(text, res.getString(R.string.action_undo), duration = SnackbarDuration.Indefinite) }
                    if (r == null) snackbar.currentSnackbarData?.dismiss()
                    if (r == SnackbarResult.ActionPerformed) vm.undo(undo)
                }
            }
        }
    }

    drag.onDrop = { item, hit ->
        when (item) {
            is DragItem.TaskItem -> when (hit) {
                is DropHit.Time -> vm.dropTask(item.task, hit.start, hit.hostKey, hit.index)
                is DropHit.AllDay -> vm.planAllDay(item.task, hit.day)
                DropHit.Taken -> if (item.task.ps != null) vm.unplan(item.task)
                null -> {}
            }
            is DragItem.EventItem -> if (hit is DropHit.Time && hit.start != item.event.start) {
                if (item.event.guests.isNotEmpty()) moveAsk = item.event to hit.start else vm.moveEvent(item.event, hit.start, false)
            }
        }
    }

    val openEvent = { e: CalEvent -> eventTarget = EventTarget.Existing(e) }
    val openTask = { t: Task -> taskOpen = t }
    val openEntry = { e: TimeEntry -> entryOpen = e }
    val play = { t: Task -> vm.startTimer(t.projectId, t.title, t) }
    val lastDay = days.last()

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !drag.dragging,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
                    listOf(
                        CalView.DAY to (R.string.view_day to Icons.Outlined.CalendarViewDay),
                        CalView.THREE_DAYS to (R.string.view_3day to Icons.Outlined.ViewWeek),
                        CalView.WEEK to (R.string.view_week to Icons.Outlined.CalendarViewWeek),
                        CalView.MONTH to (R.string.view_month to Icons.Outlined.CalendarViewMonth),
                    ).forEach { (v, p) ->
                        NavigationDrawerItem(
                            label = { Text(stringResource(p.first)) },
                            icon = { Icon(p.second, null) },
                            selected = view.view == v,
                            onClick = { vm.setView(v); scope.launch { drawer.close() } },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 28.dp))
                    Text(stringResource(R.string.show), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
                    state.data.calendars.forEach { c ->
                        val pref = settings.cal[c.id] ?: CalendarPref()
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(pref.on, { on -> vm.updateSettings { s -> s.copy(cal = s.cal + (c.id to pref.copy(on = on))) } })
                            ColorDot(hexColor(pref.color ?: c.color))
                            Text(c.name, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    settings.projects.forEach { p ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(!p.hidden, { on -> vm.updateSettings { s -> s.copy(projects = s.projects.map { if (it.id == p.id) it.copy(hidden = !on) else it }) } })
                            ColorDot(hexColor(p.color))
                            Text(p.name, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 28.dp))
                    NavigationDrawerItem(
                        label = { Text(stringResource(R.string.settings)) },
                        icon = { Icon(Icons.Outlined.Settings, null) },
                        selected = false,
                        onClick = { showSettings = true; scope.launch { drawer.close() } },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { root[0] = it }) {
            val wide = maxWidth >= 840.dp
            val topBar: @Composable () -> Unit = {
                TopAppBar(
                    title = { Text(Format.monthYear(view.anchor), maxLines = 1) },
                    navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Rounded.Menu, stringResource(R.string.menu)) } },
                    actions = {
                        IconButton(onClick = { search = true }) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                        IconButton(onClick = vm::today) { Icon(Icons.Rounded.Today, stringResource(R.string.today)) }
                        IconButton(onClick = { vm.step(false) }) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.previous)) }
                        IconButton(onClick = { vm.step(true) }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.next)) }
                    },
                )
            }
            val calendar: @Composable (Modifier) -> Unit = { mod ->
                Column(mod) {
                    Errors(model)
                    PullToRefreshBox(isRefreshing = state.loading && !state.initial, onRefresh = vm::pullToRefresh, modifier = Modifier.weight(1f)) {
                        if (view.view == CalView.MONTH) {
                            MonthView(days, view.anchor, view.anchor, model, onSelect = vm::setAnchor, onOpenDay = vm::openDay, onOpenEvent = openEvent, onOpenTask = openTask, modifier = Modifier.fillMaxSize())
                        } else {
                            TimeGrid(days, model, drag, openEvent, openTask, openEntry, onCreateAt = { eventTarget = EventTarget.New(it, false) }, onOpenDay = vm::openDay, modifier = Modifier.fillMaxSize())
                        }
                    }
                    TimerBar(model, vm, onOpen = openEntry)
                }
            }
            val tasks: @Composable (Modifier, Boolean) -> Unit = { mod, inSheet ->
                TasksPanel(model, lastDay, drag, openTask, play, onQuickAdd = { quickAdd = QuickAdd() }, modifier = mod) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.tasks), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (inSheet) IconButton(onClick = { fullTasks = true }) { Icon(Icons.Outlined.OpenInFull, stringResource(R.string.tasks_full_screen)) }
                    }
                }
            }

            if (wide) {
                Scaffold(topBar = topBar, snackbarHost = { SnackbarHost(snackbar) }, floatingActionButton = { Fab(fabOpen, { fabOpen = it }, onNew = { kind -> fabOpen = false; newItem(kind, now, zone, { eventTarget = it }, { newTimer = true }) }) }) { pad ->
                    Row(Modifier.padding(pad).fillMaxSize()) {
                        calendar(Modifier.weight(1f).fillMaxHeight())
                        VerticalDivider()
                        tasks(Modifier.width(360.dp).fillMaxHeight(), false)
                    }
                }
            } else {
                val sheet = rememberBottomSheetScaffoldState(rememberStandardBottomSheetState(skipHiddenState = true))
                LaunchedEffect(drag.dragging) {
                    // While dragging from the sheet, fold it down so the calendar is free; it is the drop zone again.
                    if (drag.dragging && sheet.bottomSheetState.currentValue == SheetValue.Expanded) sheet.bottomSheetState.partialExpand()
                }
                BottomSheetScaffold(
                    scaffoldState = sheet,
                    topBar = topBar,
                    snackbarHost = { SnackbarHost(snackbar) },
                    sheetPeekHeight = 128.dp,
                    sheetContent = { tasks(Modifier.fillMaxWidth().heightIn(min = 300.dp).fillMaxHeight(0.85f), true) },
                ) { pad ->
                    calendar(Modifier.padding(pad).padding(bottom = 128.dp).fillMaxSize())
                }
                AnimatedVisibility(sheet.bottomSheetState.targetValue != SheetValue.Expanded && !drag.dragging, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 144.dp)) {
                    Fab(fabOpen, { fabOpen = it }, onNew = { kind -> fabOpen = false; newItem(kind, now, zone, { eventTarget = it }, { newTimer = true }) })
                }
            }

            // The lifted item follows the finger.
            drag.item?.let { item ->
                val local = root[0]?.takeIf { it.isAttached }?.windowToLocal(drag.position) ?: drag.position
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.offset { IntOffset(local.x.toInt() - 40, local.y.toInt() - 80) }.widthIn(max = 220.dp).shadow(6.dp, RoundedCornerShape(8.dp)),
                ) {
                    Text(item.title, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }

    eventTarget?.let { EventDialog(it, model, vm, onOpenTask = { t -> taskOpen = t }, onDismiss = { eventTarget = null }) }
    taskOpen?.let { t ->
        val live = state.data.tasks.firstOrNull { it.id == t.id } ?: t
        TaskDialog(live, model, vm, onOpenEntry = openEntry, onDismiss = { taskOpen = null })
    }
    entryOpen?.let { e ->
        val live = state.data.entries.firstOrNull { it.id == e.id } ?: e
        TimeEntryDialog(live, model, vm, onDismiss = { entryOpen = null })
    }
    if (newTimer) NewTimerDialog(model, vm, onDismiss = { newTimer = false })
    quickAdd?.let { QuickAddDialog(it, model, vm, onDismiss = { quickAdd = null }) }
    prompt?.let { TimerPromptDialog(it, vm) }
    if (search) SearchScreen(model, onOpenTask = { taskOpen = it; search = false }, onOpenEvent = { eventTarget = EventTarget.Existing(it); search = false }, onDismiss = { search = false })
    if (fullTasks) {
        to.wim.planner.ui.components.FullScreenDialog(title = stringResource(R.string.tasks), confirm = null, onDismiss = { fullTasks = false }, onConfirm = {}) {
            Box(Modifier.fillMaxWidth().heightIn(min = 400.dp, max = 2000.dp)) {
                TasksPanel(model, lastDay, drag, { taskOpen = it }, play, onQuickAdd = { quickAdd = QuickAdd() }, modifier = Modifier.fillMaxWidth().heightIn(max = 2000.dp))
            }
        }
    }
    if (showSettings) SettingsScreen(vm, settings, state.data.calendars, accounts, onSignIn, onDismiss = { showSettings = false })
    moveAsk?.let { (e, start) ->
        AlertDialog(
            onDismissRequest = { moveAsk = null },
            title = { Text(stringResource(R.string.notify_guests_title)) },
            text = { Text(stringResource(R.string.notify_guests_body)) },
            confirmButton = { Button(onClick = { moveAsk = null; vm.moveEvent(e, start, false) }) { Text(stringResource(R.string.notify_guests_no)) } },
            dismissButton = { TextButton(onClick = { moveAsk = null; vm.moveEvent(e, start, true) }) { Text(stringResource(R.string.notify_guests_yes)) } },
        )
    }
}

private enum class NewKind { EVENT, SLOT, TIME }

private fun newItem(kind: NewKind, now: Long, zone: ZoneId, open: (EventTarget) -> Unit, timer: () -> Unit) {
    val start = Dates.at(Dates.dayOf(now, zone), (Dates.minuteOfDay(now, zone) / 60 + 1) * 60 % (24 * 60), zone)
    when (kind) {
        NewKind.EVENT -> open(EventTarget.New(start, false))
        NewKind.SLOT -> open(EventTarget.New(start, true))
        NewKind.TIME -> timer()
    }
}

/** "+" opens Afspraak / Tijdslot / Tijd. */
@Composable
private fun Fab(open: Boolean, setOpen: (Boolean) -> Unit, onNew: (NewKind) -> Unit) {
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (open) {
            ExtendedFloatingActionButton(onClick = { onNew(NewKind.EVENT) }, icon = { Icon(Icons.Outlined.Event, null) }, text = { Text(stringResource(R.string.kind_event)) })
            ExtendedFloatingActionButton(onClick = { onNew(NewKind.SLOT) }, icon = { Icon(Icons.AutoMirrored.Outlined.ListAlt, null) }, text = { Text(stringResource(R.string.kind_slot)) })
            ExtendedFloatingActionButton(onClick = { onNew(NewKind.TIME) }, icon = { Icon(Icons.Outlined.Timer, null) }, text = { Text(stringResource(R.string.time)) })
        }
        FloatingActionButton(onClick = { setOpen(!open) }) {
            Icon(if (open) Icons.Rounded.Close else Icons.Rounded.Add, stringResource(if (open) R.string.action_close else R.string.action_new))
        }
    }
}

/** The running timer: description, live counter, stop. */
@Composable
private fun TimerBar(model: CalendarModel, vm: PlannerViewModel, onOpen: (TimeEntry) -> Unit) {
    val run = TimeTracking.current(model.data.entries) ?: return
    val project = model.settings.project(run.projectId)
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorDot(hexColor(project?.color), size = 10)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(run.description.ifBlank { project?.name.orEmpty() }, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(TimeTracking.clock(model.now - run.start), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            TextButton(onClick = { onOpen(run) }) { Text(stringResource(R.string.action_edit)) }
            IconButton(onClick = { vm.stopTimer(run) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop)) }
        }
    }
}

/** One line per source that failed to load; the rest keeps working. */
@Composable
private fun Errors(model: CalendarModel) {
    val res = LocalResources.current
    val list = model.state.errors.values.toList() + listOfNotNull(model.state.syncError)
    if (list.isEmpty()) return
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp, vertical = 6.dp)) {
        list.take(3).forEach { Text(Format.loadError(res, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer) }
        if (list.size > 3) Text(pluralStringResource(R.plurals.errors_more, list.size - 3, list.size - 3), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}
