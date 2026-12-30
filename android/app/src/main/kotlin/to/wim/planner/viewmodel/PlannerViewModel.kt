package to.wim.planner.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import to.wim.planner.health.HealthSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import to.wim.planner.PlannerApp
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.DrivePick
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GtaskTimesException
import to.wim.planner.data.model.runSuspendCatching
import to.wim.planner.data.auth.AccountEvent
import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.AccountState
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.SlotDone
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Stats
import to.wim.planner.data.model.CalendarImport
import to.wim.planner.data.model.CalendarLink
import to.wim.planner.data.model.ImportedEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.LoadedSpan
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlanForm
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.PlanningDoc
import to.wim.planner.data.model.SeriesScope
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.ExtraDef
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglChoice
import to.wim.planner.data.model.TogglEdit
import to.wim.planner.data.model.TogglProject
import to.wim.planner.data.model.TogglTask
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.TaskDateFilter
import to.wim.planner.data.model.TaskRange
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.FirstRun
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.data.repo.LoadError
import to.wim.planner.data.repo.LoadPart
import to.wim.planner.data.repo.Notice
import to.wim.planner.data.repo.PeriodLoad
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.data.repo.RoutineWriteException
import to.wim.planner.data.repo.ProfileStore
import to.wim.planner.data.repo.RoutinesState
import to.wim.planner.ui.Buzz
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.CalMoment
import java.time.LocalDate
import java.time.ZoneId

/** Device-only view state (spec: not in the synced document). */
data class ViewState(
    val view: CalView = CalView.THREE_DAYS,
    val anchor: LocalDate = LocalDate.now(),
    val onboarded: Boolean = false,
    /**
     * The setup screen ("Planner klaarzetten", or "Welkom terug" for an account that used Planner
     * before) shows over the app until the first load on this phone is in ([FirstRun]).
     */
    val setup: Boolean = false,
    val returning: Boolean = false,
    val ready: Boolean = false,
    /** Material You colours from the wallpaper (Android 12+, this device only, off by default as Time Tracker). */
    val dynamicColor: Boolean = false,
    /** The view and day a tapped day was opened from, for Back; null when Back has nothing to return to. */
    val backTo: Pair<CalView, LocalDate>? = null,
    /** Counts the taps on Vandaag, so Maand scrolls back to today even when it is already on its month. */
    val todayRequest: Int = 0,
    /** Counts the days asked for (Vandaag, the arrows, the fold-out month), so Planning goes to that day, also when it already starts there. */
    val dayRequest: Int = 0,
    /** What the Planning list holds; it grows as the list is scrolled ([PlanWeeks]). */
    val plan: PlanWeeks = PlanWeeks(),
    /** Projects left out of Taken and of Tijd by their own filters (this device only; the menu filters the calendar). */
    val tasksHidden: Set<String> = emptySet(),
    val timeHidden: Set<String> = emptySet(),
    /** What the calendar's filter leaves out on this device until Clear ([PanelFilter.calendarHidden]); null: the synced default. */
    val calFilter: Set<String>? = null,
    /** What the drawer's one list shows (Wim, 2026-12-15): tasks, routines or both; never neither. */
    val listTasks: Boolean = true,
    val listRoutines: Boolean = true,
    /**
     * Kalender, or one of the lists (Taken, Tijd, Routines) opened over the whole screen (Wim,
     * 2026-12-15: no main tabs). The app always starts on Kalender.
     */
    val main: MainTab = MainTab.CALENDAR,
    /** The list under (phone) or beside (tablet) the calendar: Taken, Tijd or Routines (this device, remembered). */
    val side: MainTab = MainTab.TASKS,
    /** On a phone the list under the calendar is half open (else folded down to its buttons; this device, remembered). */
    val sheetOpen: Boolean = false,
    /** The period Tijd's list shows (this device only; only in Tijd's filter, Alle unless chosen; Wim, 2026-12-16). */
    val timePeriod: TimePeriod = TimePeriod(TimePeriod.Kind.ALL),
    /** The period of the summary on top of Tijd ([TimePeriods.STATS], this device only): only what it counts. */
    val timeStatsPeriod: TimePeriod = TimePeriod(),
    /** The period of the summary on top of Taken ([TimePeriods.STATS], this device only): only what it counts. */
    val tasksStatsPeriod: TimePeriod = TimePeriod(),
    /** The rest of each summary's own filter (Wim, 2026-12-17; [to.wim.planner.data.model.StatsFilter], this device only). */
    val tasksStats: to.wim.planner.data.model.StatsFilter = to.wim.planner.data.model.StatsFilter(),
    val timeStats: to.wim.planner.data.model.StatsFilter = to.wim.planner.data.model.StatsFilter(),
    val routinesStats: to.wim.planner.data.model.StatsFilter = to.wim.planner.data.model.StatsFilter(),
    /** Taken's and Tijd's property filters ([to.wim.planner.data.model.Facets], this device only). */
    val tasksFilter: Map<String, List<String>> = emptyMap(),
    val timeFilter: Map<String, List<String>> = emptyMap(),
    /** Tijd shows invoiced entries (this device; off leaves them out, Wim 2026-12-08). */
    val timeInvoiced: Boolean = true,
    /** How Taken groups its tasks: by deadline or per project (this device only). */
    val tasksGroup: TasksGroup = TasksGroup.DEADLINE,
    /** Tijd's grouping: per project or by date (this device, #170). */
    val timeGroup: to.wim.planner.data.model.TimeGrouping = to.wim.planner.data.model.TimeGrouping.DATE,
    /** Tijd's blocks folded shut on this device ([to.wim.planner.data.model.TimeColumn.key], #170). */
    val timeCollapsed: Set<String> = emptySet(),
    /** Taken's project groups and Routines' category groups folded shut on this device ([to.wim.planner.data.model.Fold]). */
    val tasksCollapsed: Set<String> = emptySet(),
    val routinesCollapsed: Set<String> = emptySet(),
    /** Taken's date filter ([to.wim.planner.data.model.TaskRange], this device only). */
    val tasksDates: TaskDateFilter = TaskDateFilter(),
    /** Taken's Niet ingepland / Alle toggle (this device only; [PanelTaskFilter.unplanned]). */
    val tasksUnplanned: Boolean = false,
    /** The Routines filter (this device only): categories left out, paused routines shown. */
    val routinesFilter: to.wim.planner.data.model.RoutinesFilter = to.wim.planner.data.model.RoutinesFilter(),
    /** The Routines tab by period (false) or by category (this device only). */
    val routinesByCategory: Boolean = false,
    /** The period of the summary on top of Routines: this week, this month or two days (this device only, [Stats]). */
    val routinesPeriod: TimePeriod = TimePeriod(),
    /** Niet ingepland beside the calendar: only routines not planned yet in their current period. */
    val routinesUnplanned: Boolean = false,
    /** The hour grid's vertical zoom in Dag, 3 dagen and Week ([to.wim.planner.ui.calendar.GridZoom], this device only). */
    val gridZoom: Float = 1f,
    /** Taken shows complete tasks too (of sources that load them; this device only, off by default). */
) {
    /** Every filter of Taken together. */
    val tasksPanelFilter: PanelTaskFilter get() = PanelTaskFilter(tasksHidden, tasksFilter, tasksDates, tasksUnplanned)
}

/** The done tasks of the summary on top of Taken: from [since] (ms) on; [justDone]: when (ms) a task was ticked off here. */
data class DoneTasks(val since: Long = 0, val list: List<Task> = emptyList(), val loading: Boolean = false, val loaded: Boolean = false, val justDone: Map<String, Long> = emptyMap()) {
    /** [task] was ticked off here [now]: it counts at once. */
    fun with(task: Task, now: Long) = copy(list = list.filter { it.id != task.id } + task, justDone = justDone + (task.id to now))

    /** Without [ids]: tasks that are open again (an undo, a status put back). */
    fun without(ids: Set<String>) = if (list.none { it.id in ids } && justDone.keys.none { it in ids }) this else copy(list = list.filter { it.id !in ids }, justDone = justDone - ids)

    /** Another start of the summary's window: only what was ticked off here stays until it is read. */
    fun startingAt(at: Long) = copy(since = at, loading = true, list = if (since == at) list else list.filter { it.id in justDone })

    /** [read] from the services: what was ticked off here in the last [JUST_DONE_MS] stays when they don't have it yet. */
    fun read(read: List<Task>, now: Long): DoneTasks {
        val recent = justDone.filterValues { now - it < JUST_DONE_MS }
        return copy(list = read + list.filter { it.id in recent && read.none { x -> x.id == it.id } }, loading = false, loaded = true, justDone = recent)
    }

    companion object {
        /** How long a task ticked off here is counted without its service saying so (as the PC). */
        const val JUST_DONE_MS = 10 * 60_000L
    }
}

/** Taken's grouping; [id] is what this device stores (as Windows' `tasksGroup`). */
enum class TasksGroup(val id: String) {
    DEADLINE("deadline"),
    PROJECT("project");

    companion object {
        fun of(id: String?): TasksGroup = if (id == PROJECT.id) PROJECT else DEADLINE
    }
}

/**
 * The calendar, the two lists that open under, beside or over it (Taken, Routines) and Tijd, a page
 * of its own opened from the calendar's top bar (Wim, 2026-12-15: the calendar brings everything
 * together, tasks and routines are its inbox). [id] is what this device stores and what widgets,
 * shortcuts and notifications open ("tab:<id>").
 */
enum class MainTab(val id: String) {
    CALENDAR("calendar"),
    TASKS("tasks"),
    TIME("time"),
    ROUTINES("routines");

    companion object {
        /** The lists in the drawer, in their order; Tijd is a page of its own. */
        val LISTS: List<MainTab> = listOf(TASKS, ROUTINES)

        /** A stored list choice; anything else is Taken. */
        fun list(id: String?): MainTab = LISTS.firstOrNull { it.id == id } ?: TASKS
    }
}

/** The Tijd tab's entries of its period ([from], [to]), loaded apart from the calendar's range. */
data class TimeBoard(
    val from: Long = 0,
    val to: Long = 0,
    val entries: List<TimeEntry> = emptyList(),
    val loading: Boolean = false,
    val errors: Map<String, LoadError> = emptyMap(),
    /** Notion task pages Tijd's filter loaded itself (tasks not in Taken, e.g. complete ones): page key -> facets. */
    val linked: Map<String, List<to.wim.planner.data.model.Facet>> = emptyMap(),
)

/** A timer that waits for the user: switch from the running one, or a description or opdracht at Stop. */
sealed interface TimerPrompt {
    data class Switch(val running: TimeEntry, val projectId: String, val description: String, val task: Task?, val start: Long? = null, val extraValues: Map<String, String> = emptyMap(), val restart: TimeTracking.Restart? = null, val opdrachtId: String? = null, val open: Boolean = true, /** Starts the Toggl timer asked for, instead of a Notion one; [left]: another one could not be stopped. */ val toggl: ((left: Boolean) -> Unit)? = null) : TimerPrompt

    /** Stop needs an opdracht; [description] is one typed at Stop, still to be written; [end] a chosen "Stoppen om". */
    data class PickOpdracht(val entry: TimeEntry, val options: List<Pair<String, String>>, val then: (() -> Unit)?, val description: String? = null, val end: Long? = null) : TimerPrompt

    /** Stop needs a description (the project requires one); [end] is a chosen "Stoppen om". */
    data class NeedDescription(val entry: TimeEntry, val then: (() -> Unit)?, val end: Long? = null) : TimerPrompt

    /**
     * Stop needs the required extra fields [missing] (marked in [defs], which carry their
     * options); [description] and [opdracht] are what was already settled at Stop.
     */
    data class NeedExtras(
        val entry: TimeEntry,
        val defs: List<ExtraDef>,
        val missing: List<String>,
        val then: (() -> Unit)?,
        val description: String? = null,
        val opdracht: String? = null,
        val end: Long? = null,
    ) : TimerPrompt
}

class PlannerViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as PlannerApp
    val repo = container.repository
    private val accounts = container.accounts
    private val device = container.device
    private val zone: ZoneId get() = ZoneId.systemDefault()

    val settings: StateFlow<PlannerSettings> = repo.settings
    val planning: StateFlow<PlanningDoc> = repo.planning
    val state: StateFlow<PlannerState> = repo.state
    val accountStates: StateFlow<Map<Service, AccountState>> = accounts.states

    /** The main Google account's name and photo for the account button (data/repo/ProfileStore.kt). */
    val avatar: StateFlow<ProfileStore.Avatar> = container.profile.state

    /** Every account per service (Settings › Accounts, the pickers); Google's main account first. */
    val accountLists: StateFlow<Map<Service, List<AccountInfo>>> = accounts.lists

    /** Why this phone's accounts could not be fetched from the Planner server last time; null when they could. */
    val accountsProblem: StateFlow<String?> = accounts.serverProblem

    /** No answer from Google, Notion, ClickUp or the Planner server (the offline indicator). */
    val offline: StateFlow<Boolean> = repo.offline

    /** Changes made offline that wait to be sent. */
    val waiting: StateFlow<Int> = repo.waiting

    private val _unsent = MutableStateFlow(0)

    /** What a sign-out would lose besides [waiting]: settings and planning the server doesn't have yet ([sendWaiting]). */
    val unsent: StateFlow<Int> = _unsent.asStateFlow()

    private val _view = MutableStateFlow(ViewState())
    val view: StateFlow<ViewState> = _view.asStateFlow()

    /** The clock of a running timer: every second while one runs. Everything else reads [minute]. */
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    /** The clock for the calendar and the lists: it only changes when the minute does. */
    private val _minute = MutableStateFlow(minuteOf(_now.value))
    val minute: StateFlow<Long> = _minute.asStateFlow()

    /** What the open forms hold, so a rotation keeps them (see [FormStore]). */
    val forms = FormStore()

    private val _prompt = MutableStateFlow<TimerPrompt?>(null)
    val prompt: StateFlow<TimerPrompt?> = _prompt.asStateFlow()

    private val _notices = MutableSharedFlow<Notice>(extraBufferCapacity = 16)
    val notices: SharedFlow<Notice> = _notices.asSharedFlow()

    /** What the phone lets feel for a task, routine or timer, at the tap itself ([Buzz]). */
    private val _felt = MutableSharedFlow<Buzz>(extraBufferCapacity = 4)
    val felt: SharedFlow<Buzz> = _felt.asSharedFlow()

    /** A timer that just started: its screen opens (TimeTracking.openAfterStart). */
    private val _started = MutableSharedFlow<TimeEntry>(extraBufferCapacity = 4)
    val started: SharedFlow<TimeEntry> = _started.asSharedFlow()

    /** A panel to open, from a notification or a widget: "event:<key>", "task:<id>", "time:<id>", "new:event|timer|task". */
    private val _openTarget = MutableStateFlow<String?>(null)
    val openTarget: StateFlow<String?> = _openTarget.asStateFlow()

    /** Text shared to Planner (title, link): opens the new task dialog. */
    private val _shared = MutableStateFlow<Pair<String, String?>?>(null)
    val shared: StateFlow<Pair<String, String?>?> = _shared.asStateFlow()

    /** A calendar file or link opened with or shared to Planner, waiting for the screen to show it. */
    private val _calendarOpen = MutableStateFlow<CalendarOpen?>(null)
    val calendarOpen: StateFlow<CalendarOpen?> = _calendarOpen.asStateFlow()

    private var pollJob: Job? = null
    /** The app is in front ([setForeground]); the clock above only ticks then. */
    private val inFront = MutableStateFlow(false)
    private var pausedAt: Long? = null
    private var refreshJob: Job? = null
    private val refreshCount = RefreshShown()
    private val _refreshShown = MutableStateFlow(false)

    /** The pull-to-refresh indicator: only for a pull and the load when the app opens (#174). */
    val refreshShown: StateFlow<Boolean> = _refreshShown.asStateFlow()

    /** Runs [block] with the refresh indicator shown. */
    private suspend fun <T> shown(block: suspend () -> T): T {
        refreshCount.start()
        _refreshShown.value = true
        try {
            return block()
        } finally {
            _refreshShown.value = refreshCount.end()
        }
    }

    init {
        viewModelScope.launch {
            container.ensureStarted()
            val v = CalView.of(device.get(KEY_VIEW) ?: repo.settings.value.view)
            // Always Kalender on today (Wim, 2026-12-03), whatever was shown when the app closed.
            val anchor = StartView.anchor(device.get(KEY_OPEN_ON), LocalDate.now())
            device.set(KEY_ANCHOR, anchor.toString())
            // The summary's period left the list (Wim, 2026-12-16): a device from before keeps it for the summary.
            val periods = Stats.periodsOf(
                device.get(KEY_TIME_PERIOD), device.get(KEY_TIME_STATS_PERIOD), device.get(KEY_TASKS_DATES), device.get(KEY_TASKS_STATS_PERIOD),
            )
            if (device.get(KEY_TIME_STATS_PERIOD) == null) {
                device.set(KEY_TIME_STATS_PERIOD, TimePeriods.encode(periods.timeStats))
                device.set(KEY_TASKS_STATS_PERIOD, TimePeriods.encode(periods.tasksStats))
                device.set(KEY_TIME_PERIOD, TimePeriods.encode(periods.time))
                device.set(KEY_TASKS_DATES, TaskRange.encode(periods.tasksDates))
            }
            _view.value = ViewState(
                v, anchor, device.get(KEY_ONBOARDED) == "1", ready = true, dynamicColor = device.get(DeviceKeys.DYNAMIC_COLOR) == "1",
                tasksHidden = PanelFilter.decode(device.get(KEY_TASKS_HIDDEN)),
                timeHidden = PanelFilter.decode(device.get(KEY_TIME_HIDDEN)),
                calFilter = PanelFilter.decodeChoice(device.get(DeviceKeys.CAL_HIDDEN)),
                listTasks = device.get(KEY_LIST_TASKS) != "0",
                listRoutines = device.get(KEY_LIST_ROUTINES) != "0" || device.get(KEY_LIST_TASKS) == "0",
                main = MainTab.CALENDAR,
                side = MainTab.list(device.get(KEY_SIDE)),
                sheetOpen = device.get(KEY_SHEET_OPEN) == "1",
                tasksFilter = Facets.decode(device.get(KEY_TASKS_FILTER)),
                timeFilter = Facets.decode(device.get(KEY_TIME_FILTER)),
                timeInvoiced = device.get(DeviceKeys.TIME_INVOICED) != "0",
                tasksGroup = TasksGroup.of(device.get(KEY_TASKS_GROUP)),
                timeGroup = to.wim.planner.data.model.TimeGrouping.of(device.get(KEY_TIME_GROUP)),
                timeCollapsed = PanelFilter.decode(device.get(KEY_TIME_COLLAPSED)),
                tasksCollapsed = PanelFilter.decode(device.get(KEY_TASKS_COLLAPSED)),
                routinesCollapsed = PanelFilter.decode(device.get(KEY_ROUTINES_COLLAPSED)),
                tasksDates = periods.tasksDates,
                tasksStatsPeriod = periods.tasksStats,
                timePeriod = periods.time,
                timeStatsPeriod = periods.timeStats,
                tasksUnplanned = PanelFilter.scopeUnplanned(device.get(DeviceKeys.TASKS_SCOPE)),
                routinesFilter = to.wim.planner.data.model.RoutinesFilter.decode(device.get(KEY_ROUTINES_FILTER)),
                routinesByCategory = device.get(KEY_ROUTINES_GROUP) == "category",
                routinesPeriod = TimePeriods.decodeStats(device.get(KEY_ROUTINES_PERIOD)),
                tasksStats = to.wim.planner.data.model.StatsFilter.decode(device.get(KEY_TASKS_STATS_FILTER)),
                timeStats = to.wim.planner.data.model.StatsFilter.decode(device.get(KEY_TIME_STATS_FILTER)),
                routinesStats = to.wim.planner.data.model.StatsFilter.decode(device.get(KEY_ROUTINES_STATS_FILTER)),
                routinesUnplanned = device.get(KEY_ROUTINES_SCOPE) == "unplanned",
                gridZoom = to.wim.planner.ui.calendar.GridZoom.decode(device.get(KEY_GRID_ZOOM)),
            )
            if (accounts.isConnected(Service.GOOGLE)) {
                viewModelScope.launch { container.profile.refresh() }
                repo.syncDocs()
                if (repo.settings.value.projects.isNotEmpty()) markOnboarded(returning = true)
                // The first load when the app opens shows the refresh indicator (#174).
                refreshJob?.cancel()
                refreshJob = viewModelScope.launch { shown { reloadNow(fresh = true) } }
            }
        }
        // A task that is open again (Ongedaan maken, its status put back) is not counted as done any more.
        viewModelScope.launch {
            var open: Set<String>? = null
            repo.state.map { it.data.tasks }.distinctUntilChanged { a, b -> a === b }.collect { tasks ->
                val now = tasks.filterNot { it.done }.mapTo(HashSet()) { it.id }
                open?.let { was -> _doneTasks.update { it.without(now - was) } }
                open = now
            }
        }
        // While several tasks are ticked off at once ([completeTasks]) their messages wait for one together.
        viewModelScope.launch { repo.notices.collect { n -> batch?.add(n) ?: _notices.emit(n) } }
        viewModelScope.launch {
            HealthSync.ticks.collect { t ->
                val count = t.routine.isCount
                _notices.emit(Notice.RoutineAutoTicked(t.routine.name, t.label, count, { routineWrite { t.undo() } }))
            }
        }
        viewModelScope.launch {
            accounts.events.collect { e ->
                when (e) {
                    is AccountEvent.SignedIn -> {
                        _notices.emit(Notice.SignedIn(e.service))
                        if (e.service == Service.GOOGLE) {
                            if (e.acct == Accounts.MAIN) viewModelScope.launch { container.profile.refresh() }
                            repo.syncDocs()
                            if (repo.settings.value.projects.isNotEmpty()) markOnboarded(returning = true)
                        }
                        reload(fresh = true)
                    }
                    is AccountEvent.SignInFailed -> _notices.emit(Notice.SignInFailed(e.service, e.message))
                    is AccountEvent.Expired -> _notices.emit(Notice.SignInExpired(e.service))
                }
            }
        }
        viewModelScope.launch {
            var zoneId = zone.id
            while (isActive) {
                // Only while the app is in front: in the background nothing shows this clock, and
                // ticking every second there with a running timer kept the phone busy all day.
                inFront.first { it }
                // Travelling: all-day events follow the new time zone at once (ClockReceiver does the rest).
                if (zone.id != zoneId) {
                    zoneId = zone.id
                    repo.followZone()
                }
                _now.value = System.currentTimeMillis()
                _minute.value = minuteOf(_now.value)
                // Every second while a timer runs, in Notion or Toggl; one that starts wakes the clock at once.
                if (repo.timerRuns()) delay(1000) else withTimeoutOrNull(30_000) { repo.state.first { repo.timerRuns() } }
            }
        }
    }


    /** Poll every [POLL_MS] while the app is in front (spec section 3 and 5); push brings changes at once. */
    fun setForeground(foreground: Boolean) {
        container.foreground = foreground
        inFront.value = foreground
        pollJob?.cancel()
        if (!foreground) {
            pausedAt = System.currentTimeMillis()
            return
        }
        // Back after a while away: Kalender on today again, as on a fresh start.
        if (_view.value.ready && StartView.backToToday(pausedAt, System.currentTimeMillis())) {
            setMain(MainTab.CALENDAR)
            today()
        }
        pausedAt = null
        pollJob = viewModelScope.launch {
            // Something changed elsewhere (push from the Planner server): load at once; Toggl
            // too when its time changed.
            launch {
                container.refreshRequests.collect { toggl ->
                    if (_view.value.ready && accounts.isConnected(Service.GOOGLE)) {
                        repo.staleEvents()
                        reloadNow(manual = toggl, fresh = false)
                    }
                    if (_view.value.ready && routineStore.ready()) loadRoutines()
                }
            }
            while (isActive) {
                // On resume and then every few minutes; the first load after start is done by init.
                // Changes made elsewhere come in at once through the Planner server's push (above):
                // reading everything every minute only made the screen stutter (Wim, 2026-12-16).
                if (_view.value.ready && accounts.isConnected(Service.GOOGLE)) {
                    repo.syncDocs()
                    reloadNow()
                }
                // The routines with it, so a tick-off on the PC or a new day shows without a pull.
                if (_view.value.ready && routineStore.ready()) refreshRoutines()
                delay(POLL_MS)
            }
        }
    }

    /** The day on top of the Planning list; null before it is on screen. */
    private val _planTop = MutableStateFlow<LocalDate?>(null)
    val planTop: StateFlow<LocalDate?> = _planTop

    fun planScrolled(day: LocalDate) {
        _planTop.value = day
    }

    /** The day the calendar is on ([CalendarRange.shownDay]). */
    fun shownDay(): LocalDate = _view.value.let { CalendarRange.shownDay(it.view, it.anchor, _planTop.value) }

    /**
     * The days on screen. Planning: the weeks around the day on top, not its whole list, which has its further
     * weeks from [growPlan].
     */
    fun visibleDays(): List<LocalDate> {
        val v = _view.value
        return CalendarRange.days(v.view, shownDay(), settings.value.weekStart)
    }

    /**
     * Reloads the visible range; [fresh]: drops the other weeks
     * kept from before (start, sign-in, other calendars or projects), so none shows old data.
     */
    fun reload(fresh: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch { reloadNow(fresh = fresh) }
    }

    /**
     * The stretch to load around what is shown (see [CalendarRange.loadWindow]), as times; [ahead]
     * reaches [AHEAD_WEEKS] further either way, for the weeks the next swipes go to.
     */
    private fun window(ahead: Boolean = false): Pair<Long, Long> {
        val days = visibleDays()
        val top = CalendarRange.firstOnScreen(_view.value.view, days)
        val around = if (ahead) listOf(top.minusWeeks(AHEAD_WEEKS), days.last().plusWeeks(AHEAD_WEEKS)) else listOf(top, days.last())
        val (first, end) = CalendarRange.loadWindow(around, settings.value.weekStart)
        return Dates.startOfDay(first, zone) to Dates.startOfDay(end, zone)
    }

    /** The window that is being loaded now, so a view change inside it does not start it again. */
    @Volatile private var loading: Pair<Long, Long>? = null

    /** Loads the events on screen after a scroll; [landing] is the window it asked for. */
    private var scrollJob: Job? = null
    private var landing: Pair<Long, Long>? = null

    /** Loads what lies around the screen, for the next scrolls. */
    private var aroundJob: Job? = null

    /**
     * The calendar was scrolled to the shown days. Their events come first and on their own, beside a
     * refresh that may be running: a refresh also waits for Notion, ClickUp and Toggl, so items took
     * seconds to appear (Wim, 2026-12-30). [orRefresh]: when that can't be done now, a whole refresh
     * says why or tries again.
     */
    private fun loadScrolled(orRefresh: Boolean = true) {
        val (from, to) = window()
        if (scrollJob?.isActive == true && landing == from to to) return
        val loaded = repo.state.value.data
        // The screen goes before the weeks around where it was.
        if (from < loaded.rangeFrom || to > loaded.rangeTo) aroundJob?.cancel()
        scrollJob?.cancel()
        landing = from to to
        scrollJob = viewModelScope.launch {
            val ok = repo.loadStretch(from, to, renew = POLL_MS, keepAll = _view.value.view == CalView.SCHEDULE)
            val data = repo.state.value.data
            if (ok) loadAround() else if (orRefresh && (from < data.rangeFrom || to > data.rangeTo)) reload()
        }
    }

    /** The tracked time of the shown weeks, and the events of the months around them ([LoadedSpan.around]). */
    private fun loadAround() {
        if (aroundJob?.isActive == true) return
        aroundJob = viewModelScope.launch {
            do {
                val shown = window()
                // Planning fetches its further weeks itself ([growPlan]).
                if (_view.value.view != CalView.SCHEDULE) {
                    val data = repo.state.value.data
                    for ((a, b) in LoadedSpan.around(data.rangeFrom, data.rangeTo, shown.first, shown.second)) repo.loadStretch(a, b, keepAll = false)
                }
                val days = visibleDays()
                val first = Dates.startOfDay(days.first(), zone)
                val end = Dates.startOfDay(days.last().plusDays(1), zone)
                val data = repo.state.value.data
                if (first < data.entriesFrom || end > data.entriesTo || LoadedSpan.nearEdge(first, end, data.entriesFrom, data.entriesTo)) {
                    window(ahead = true).let { (a, b) -> repo.loadTime(a, b) }
                }
                // Scrolled on meanwhile: around the new place too.
            } while (window() != shown)
        }
    }

    /** Loads only when the shown days are outside what is loaded (or being loaded). */
    private fun reloadIfNeeded() {
        val days = visibleDays()
        // Routine moments on days before the recent log need the whole log, else they show as missed.
        if (routineStore.beforeLog(days.first())) needRoutineHistory()
        val data = repo.state.value.data
        // Scrolling never waits for a refresh: only the very first load, which also reads the calendars.
        if (data.rangeTo > data.rangeFrom && data.calendars.isNotEmpty()) return loadScrolled()
        val to = Dates.startOfDay(days.last().plusDays(1), zone)
        val top = Dates.startOfDay(CalendarRange.firstOnScreen(_view.value.view, days), zone)
        val inside = { a: Long, b: Long -> b > a && top >= a && to <= b }
        val busy = loading
        if (busy != null && inside(busy.first, busy.second)) return
        reload()
    }

    private suspend fun reloadNow(manual: Boolean = false, fresh: Boolean = manual) {
        val (from, to) = window()
        loading = from to to
        try {
            repo.refresh(from, to, manual, keepRest = !fresh, keepAll = _view.value.view == CalView.SCHEDULE)
        } finally {
            if (loading == from to to) loading = null
        }
        // Scrolled on while it ran: the weeks shown now, and those around them.
        if (scrollJob?.isActive != true) loadScrolled(orRefresh = false)
        // Tasks another device finished since count in the summary too.
        if (fresh) _doneTasks.value.let { if (it.loaded && !it.loading) loadDoneTasks(it.since, force = true) }
        // The widgets' coming days, at most every few minutes (a no-op when the range above covers them).
        repo.refreshAhead(AHEAD_MAX_AGE_MS)
    }

    fun pullToRefresh() {
        viewModelScope.launch {
            shown {
                if (accounts.isConnected(Service.GOOGLE)) viewModelScope.launch { container.profile.refresh() }
                repo.syncDocs()
                // Vernieuwen also asks Toggl at once (not twice within a minute).
                reloadNow(manual = true)
                // Also on Kalender: planned routine moments are in the calendar.
                if (routineStore.ready()) routineStore.load(full = true)
            }
        }
    }


    /** Another view, on [day] ([CalendarRange.shownDay]). */
    fun setView(v: CalView, day: LocalDate = shownDay()) {
        _planTop.value = null
        // A view chosen with its button: Back no longer returns.
        val now = _view.value.copy(anchor = day)
        if (day != _view.value.anchor) viewModelScope.launch { device.set(KEY_ANCHOR, day.toString()) }
        val toToday = CalendarRange.opensOnToday(now.view, v, now.anchor, LocalDate.now())
        _view.value = now.copy(
            view = v, plan = PlanWeeks(), backTo = null,
            todayRequest = if (toToday) now.todayRequest + 1 else now.todayRequest,
        )
        viewModelScope.launch { device.set(KEY_VIEW, v.id) }
        reloadIfNeeded()
    }

    fun step(forward: Boolean, from: LocalDate = shownDay()) = setAnchor(CalendarRange.step(_view.value.view, from, forward))

    /** Moves the 3-day view [days] days back or forward (a swipe moves it day by day). */
    fun shiftDays(days: Int) = setAnchor(_view.value.anchor.plusDays(days.toLong()))

    /**
     * Vandaag: today in every view. Maand is scrolled, not stepped, so one that already is on today's
     * month would not move: [ViewState.todayRequest] tells it to scroll back.
     */
    fun today() {
        setAnchor(LocalDate.now())
        _view.value = _view.value.copy(todayRequest = _view.value.todayRequest + 1)
    }

    /** Taken's own project filter (this device). */
    fun setTasksHidden(ids: Set<String>) {
        _view.value = _view.value.copy(tasksHidden = ids)
        viewModelScope.launch { device.set(KEY_TASKS_HIDDEN, PanelFilter.encode(ids)) }
    }

    /** Tijd's own project filter (this device). */
    fun setTimeHidden(ids: Set<String>) {
        _view.value = _view.value.copy(timeHidden = ids)
        viewModelScope.launch { device.set(KEY_TIME_HIDDEN, PanelFilter.encode(ids)) }
    }

    /** Taken's property filter (this device). */
    fun setTasksFilter(filter: Map<String, List<String>>) {
        _view.value = _view.value.copy(tasksFilter = filter)
        viewModelScope.launch { device.set(KEY_TASKS_FILTER, Facets.encode(filter)) }
    }

    /** Tijd's property filter (this device). */
    fun setTimeFilter(filter: Map<String, List<String>>) {
        _view.value = _view.value.copy(timeFilter = filter)
        viewModelScope.launch { device.set(KEY_TIME_FILTER, Facets.encode(filter)) }
    }

    /** Tijd's "show invoiced entries" (this device). */
    fun setTimeInvoiced(show: Boolean) {
        _view.value = _view.value.copy(timeInvoiced = show)
        viewModelScope.launch { device.set(DeviceKeys.TIME_INVOICED, if (show) null else "0") }
    }

    /** The hour grid's zoom, set by a pinch or Reset zoom (this device; one level for Dag, 3 dagen and Week). */
    fun setGridZoom(zoom: Float) {
        val z = to.wim.planner.ui.calendar.GridZoom.clamp(zoom)
        _view.value = _view.value.copy(gridZoom = z)
        viewModelScope.launch { device.set(KEY_GRID_ZOOM, to.wim.planner.ui.calendar.GridZoom.encode(z)) }
    }

    /** Taken by deadline or per project (this device). */
    fun setTasksGroup(group: TasksGroup) {
        _view.value = _view.value.copy(tasksGroup = group)
        viewModelScope.launch { device.set(KEY_TASKS_GROUP, group.id) }
    }

    /** The Routines filter (this device). */
    fun setRoutinesFilter(f: to.wim.planner.data.model.RoutinesFilter) {
        _view.value = _view.value.copy(routinesFilter = f)
        viewModelScope.launch { device.set(KEY_ROUTINES_FILTER, f.encode()) }
    }

    /** The Routines tab by period or by category (this device). */
    fun setRoutinesByCategory(on: Boolean) {
        _view.value = _view.value.copy(routinesByCategory = on)
        viewModelScope.launch { device.set(KEY_ROUTINES_GROUP, if (on) "category" else null) }
    }

    /** The period of the summary on top of Routines (this device; [TimePeriods.STATS]). */
    fun setRoutinesPeriod(p: TimePeriod) {
        val n = TimePeriods.decodeStats(p.kind.id)
        _view.value = _view.value.copy(routinesPeriod = n)
        viewModelScope.launch { device.set(KEY_ROUTINES_PERIOD, TimePeriods.encode(n)) }
    }

    /** Niet ingepland / Alle on the Routines tab, also applied beside the calendar (this device). */
    fun setRoutinesUnplanned(on: Boolean) {
        _view.value = _view.value.copy(routinesUnplanned = on)
        viewModelScope.launch { device.set(KEY_ROUTINES_SCOPE, if (on) "unplanned" else null) }
    }

    /** Tijd per project or by date (this device, #170). */
    fun setTimeGroup(group: to.wim.planner.data.model.TimeGrouping) {
        _view.value = _view.value.copy(timeGroup = group)
        viewModelScope.launch { device.set(KEY_TIME_GROUP, group.id) }
    }

    /** Folds a block of Tijd shut ([collapsed]) or open again (this device, #170). */
    fun setTimeCollapsed(key: String, collapsed: Boolean) = setFolded(to.wim.planner.data.model.FoldList.TIME, key, collapsed)

    /** Folds a project group of Taken, a category of Routines or a block of Tijd shut ([shut]) or open (this device). */
    fun setFolded(list: to.wim.planner.data.model.FoldList, key: String, shut: Boolean) {
        val v = _view.value
        val fold = to.wim.planner.data.model.Fold
        when (list) {
            to.wim.planner.data.model.FoldList.TASKS -> {
                val ids = fold.set(v.tasksCollapsed, key, shut)
                _view.value = v.copy(tasksCollapsed = ids)
                viewModelScope.launch { device.set(KEY_TASKS_COLLAPSED, PanelFilter.encode(ids)) }
            }
            to.wim.planner.data.model.FoldList.ROUTINES -> {
                val ids = fold.set(v.routinesCollapsed, key, shut)
                _view.value = v.copy(routinesCollapsed = ids)
                viewModelScope.launch { device.set(KEY_ROUTINES_COLLAPSED, PanelFilter.encode(ids)) }
            }
            to.wim.planner.data.model.FoldList.TIME -> {
                val ids = fold.set(v.timeCollapsed, key, shut)
                _view.value = v.copy(timeCollapsed = ids)
                viewModelScope.launch { device.set(KEY_TIME_COLLAPSED, PanelFilter.encode(ids)) }
            }
        }
    }

    /** Taken's date filter (this device). */
    fun setTasksDates(dates: TaskDateFilter) {
        _view.value = _view.value.copy(tasksDates = dates)
        viewModelScope.launch { device.set(KEY_TASKS_DATES, TaskRange.encode(dates)) }
    }

    /** Taken's Niet ingepland / Alle (this device), on Taken's bar and in its filter. */
    fun setTasksUnplanned(unplanned: Boolean) {
        _view.value = _view.value.copy(tasksUnplanned = unplanned)
        viewModelScope.launch { device.set(DeviceKeys.TASKS_SCOPE, PanelFilter.encodeScope(unplanned)) }
    }

    /** Taken's Wissen: every filter back at its start (projects, dates, properties, Niet ingepland); the grouping stays. */
    fun resetTasksFilters() {
        setTasksHidden(emptySet())
        setTasksFilter(emptyMap())
        setTasksDates(PanelFilter.resetDates(_view.value.tasksDates))
        setTasksUnplanned(false)
    }

    /** Tijd's Wissen: projects, properties and a period beyond the bar's buttons back at their start; the bar's buttons stay. */
    fun resetTimeFilters() {
        setTimeHidden(emptySet())
        setTimeFilter(emptyMap())
        if (TimePeriods.changed(_view.value.timePeriod)) setTimePeriod(TimePeriod())
        setTimeInvoiced(true)
    }

    /** Clear on the calendar's filter ([drawer] false) or the drawer's: that one back to its default ([PanelFilter.clear]). */
    fun resetCalendarFilter(calendarIds: List<String>, hidden: Set<String>, drawer: Boolean = false) {
        setCalHidden(PanelFilter.clear(repo.settings.value, calendarIds, hidden, drawer))
    }

    /** Save as default on Tasks, Routines or Time: what [tab] shows now becomes every device's default ([ListDefaults]). */
    fun saveListDefault(tab: MainTab) {
        val snap = ListDefaults.snapshot(tab, _view.value)
        updateSettings { it.copy(listDefaults = it.listDefaults + (tab.id to snap)) }
    }

    /** Reset on Tasks, Routines or Time: back to the tab's default (saved, else the factory choice). */
    fun resetList(tab: MainTab) {
        val n = ListDefaults.apply(tab, _view.value, ListDefaults.default(tab, repo.settings.value))
        when (tab) {
            MainTab.TASKS -> {
                setTasksHidden(n.tasksHidden); setTasksFilter(n.tasksFilter); setTasksDates(n.tasksDates)
                setTasksGroup(n.tasksGroup); setTasksUnplanned(n.tasksUnplanned)
            }
            MainTab.ROUTINES -> {
                setRoutinesFilter(n.routinesFilter)
                setRoutinesByCategory(n.routinesByCategory); setRoutinesUnplanned(n.routinesUnplanned)
            }
            MainTab.TIME -> {
                setTimeHidden(n.timeHidden); setTimeFilter(n.timeFilter); setTimePeriod(n.timePeriod)
                setTimeGroup(n.timeGroup); setTimeInvoiced(n.timeInvoiced)
            }
            MainTab.CALENDAR -> Unit
        }
    }

    /** The calendar filter's choice saved as the default for every device ([PanelFilter.saveCalendarDefault]). */
    fun saveCalendarDefault(calendarIds: List<String>, hidden: Set<String>, drawer: Boolean = false) {
        val next = if (drawer) PanelFilter.saveDrawerDefault(repo.settings.value, hidden) else PanelFilter.saveCalendarDefault(repo.settings.value, calendarIds, hidden)
        updateSettings { if (drawer) PanelFilter.saveDrawerDefault(it, hidden) else PanelFilter.saveCalendarDefault(it, calendarIds, hidden) }
        // The other filter's own choice on this device stays.
        setCalHidden(hidden.takeUnless { it == PanelFilter.calendarDefault(next, calendarIds) })
    }

    /** What the drawer's one list shows: tasks, routines or both (one stays on). */
    fun setListKinds(tasks: Boolean, routines: Boolean) {
        val t = tasks || !routines
        if (routines) loadRoutines()
        _view.value = _view.value.copy(listTasks = t, listRoutines = routines)
        viewModelScope.launch {
            device.set(KEY_LIST_TASKS, if (t) "1" else "0")
            device.set(KEY_LIST_ROUTINES, if (routines) "1" else "0")
        }
    }


    /** The calendar's own filter of calendars (this device, #171). */
    fun setCalHidden(ids: Set<String>?) {
        _view.value = _view.value.copy(calFilter = ids)
        viewModelScope.launch { device.set(DeviceKeys.CAL_HIDDEN, PanelFilter.encodeChoice(ids)) }
    }

    /**
     * Kalender, or a list over the whole screen; that list is then also the one under or beside the
     * calendar ([setSide]). Tijd loads its period when it shows ([loadTimeBoard]).
     */
    fun setMain(tab: MainTab) {
        _view.value = _view.value.copy(main = tab)
        if (tab != MainTab.CALENDAR) setSide(tab)
    }

    /** The list under or beside the calendar: Taken or Routines (this device, remembered). */
    fun setSide(tab: MainTab) {
        val list = if (tab in MainTab.LISTS) tab else MainTab.TASKS
        if (list == MainTab.ROUTINES) refreshRoutines()
        if (_view.value.side == list) return
        _view.value = _view.value.copy(side = list)
        viewModelScope.launch { device.set(KEY_SIDE, list.id) }
    }

    /** The phone's list under the calendar half open or folded down (this device, remembered). */
    // Only kept for the next start: the sheet itself holds whether it is open, so settling it doesn't
    // rebuild every screen that reads the view (a stutter at the end of each drawer drag).
    private var sheetOpenKept: Boolean? = null

    fun setSheetOpen(open: Boolean) {
        if ((sheetOpenKept ?: _view.value.sheetOpen) == open) return
        sheetOpenKept = open
        viewModelScope.launch { device.set(KEY_SHEET_OPEN, if (open) "1" else null) }
    }

    // Routines (docs/planner-spec.md, "Routines"): kept in the person's own Notion ([RoutineStore]).
    private val routineStore = container.routines
    val routines: StateFlow<RoutinesState> = routineStore.state

    /** Both routines databases are chosen and their Notion account is signed in. */
    fun routinesReady(): Boolean = routineStore.ready()

    /** Now, in the time zone routines use. */
    fun routineNow() = routineStore.now()

    /** Whether any Notion account is signed in (otherwise the setup asks to connect Notion first). */
    fun routinesNotionConnected(): Boolean = accounts.isConnected(Service.NOTION)

    /**
     * Opening Routines again reloads them only when the last load is a while ago ([RoutineReload]):
     * every tab switch used to ask Notion again and spin the refresh sign (Wim, 2026-12-16: slow).
     * Pull to refresh still always reloads.
     */
    /** A routine's stats (streak, 30 days, 4 weeks) or days far back are shown: the whole routine log loads. */
    fun needRoutineHistory() {
        viewModelScope.launch { routineStore.needHistory() }
    }

    fun refreshRoutines() {
        if (RoutineReload.due(lastRoutinesLoad, System.currentTimeMillis())) loadRoutines()
    }

    /**
     * Runs a change to its end, also when Planner is closed meanwhile: [viewModelScope] stops with the
     * screen, and a write it cut off was lost without a word, or done by half.
     */
    private fun write(block: suspend CoroutineScope.() -> Unit): Job = container.appScope.launch(block = block)

    /** [done] for a [write]: the screen's own callback, called only while that screen is still there. */
    private fun <T> whenOpen(done: (T) -> Unit): (T) -> Unit = { if (viewModelScope.isActive) done(it) }

    private fun whenOpen(done: () -> Unit): () -> Unit = { if (viewModelScope.isActive) done() }

    private var lastRoutinesLoad = 0L

    fun loadRoutines() {
        lastRoutinesLoad = System.currentTimeMillis()
        write {
            routineStore.load()
            runCatching { routineStore.ensureSeries() }
            runCatching { routineStore.migratePlanned() }
            syncHealth()
        }
    }

    /** Ticks linked routines off for what Health Connect logged (health/HealthSync.kt). */
    fun syncHealth() {
        write {
            HealthSync.run(container)
            HealthSync.backfill(container)
        }
    }

    /** Geschiedenis ophalen: ticks off what Health Connect logged before yesterday; [done] gets the number of ticks (null: not read). */
    fun fetchHealthHistory(done: (Int?) -> Unit) {
        write { whenOpen(done)(HealthSync.backfill(container, force = true)) }
    }

    /** How many writes of a routine failed and said so ([undo]). */
    private var routineFailures = 0

    /** Runs a routine write; a failure shows the app's "not saved" message (the change was put back). */
    private suspend fun <T> routineWrite(block: suspend () -> T): T? = try {
        block()
    } catch (e: RoutineWriteException) {
        routineFailures++
        _notices.emit(Notice.WriteFailed(Service.NOTION, e.offline, e.message))
        null
    }

    /** Saves a new or changed routine ([base]: as the form opened it); [done] gets it as saved (null when it failed). */
    fun saveRoutine(r: Routine, base: Routine? = null, done: (Routine?) -> Unit = {}) {
        write { saveRoutineNow(r, base, done = done) }
    }

    /** A new routine, made at a time picked in the calendar: made and planned there, with one Ongedaan maken for both (as the PC). */
    fun createRoutineAt(r: Routine, day: LocalDate, time: String?, done: (Routine?) -> Unit) {
        write { undoTogether { tell -> saveRoutineNow(r, null, tell, done)?.let { planRoutineNow(it, day, time, null, null, tell) } } }
    }

    /** Runs [block], a Save in steps, with the `tell` its steps report to: one Ongedaan maken takes every step back, the last one first. */
    private suspend fun undoTogether(block: suspend (tell: suspend (Notice) -> Unit) -> Unit) {
        val said = mutableListOf<Notice>()
        // What can't be taken back (why something wasn't planned) comes last, so it is seen.
        val rest = mutableListOf<Notice>()
        block { if (it.takeBack == null) rest += it else said += it }
        val undos = said.mapNotNull { it.takeBack }
        val all: suspend () -> Unit = { undos.asReversed().forEach { runCatching { it() } } }
        val last = said.lastOrNull()
        when {
            last == null -> Unit
            said.size == 1 -> _notices.emit(last)
            last is Notice.RoutinePlanned && !last.unplanned && (said.first() as? Notice.RoutineSaved)?.created == true -> _notices.emit(last.copy(undo = all))
            else -> _notices.emit(Notice.RoutineSaved("", created = false, undo = all))
        }
        rest.forEach { _notices.emit(it) }
    }

    /** [saveRoutine], waited for: the routine as saved, null when it failed ([done] hears it first). */
    private suspend fun saveRoutineNow(r: Routine, base: Routine? = null, tell: suspend (Notice) -> Unit = _notices::emit, done: (Routine?) -> Unit = {}): Routine? {
        val before = r.id?.let { id -> routineStore.state.value.list.firstOrNull { it.id == id } }
        val saved = routineWrite { routineStore.save(r, base) }
        whenOpen(done)(saved)
        // Saved or made, with Ongedaan maken (spec 4.4, as the PC): the fields go back, a new one goes.
        if (saved != null) {
            tell(
                Notice.RoutineSaved(saved.name, created = before == null) {
                    if (before != null) routineWrite { // Only what was changed here goes back, not what another device wrote since.
                        routineStore.save(base ?: before, if (base != null) r else saved) } else routineWrite { routineStore.delete(saved) }
                },
            )
        }
        if (saved?.hc != null) {
            HealthSync.run(container)
            HealthSync.backfill(container)
        }
        return saved
    }

    /**
     * Opslaan on a routine's screen: the name and each moment of the Planning card one
     * after the other, stopping at the first that fails, as the PC (audit B4).
     */
    fun saveRoutineSteps(steps: List<to.wim.planner.data.model.RoutineSave.Step>) {
        write {
            undoTogether { tell -> to.wim.planner.data.model.RoutineSave.inOrder(steps) { step ->
                when (step) {
                    is to.wim.planner.data.model.RoutineSave.Step.Rename -> saveRoutineNow(step.routine, step.base, tell) != null
                    is to.wim.planner.data.model.RoutineSave.Step.Unplan -> unplanRoutineNow(step.moment, tell)
                    is to.wim.planner.data.model.RoutineSave.Step.Move -> dropRoutineNow(step.routine, step.moment, step.day, step.time, step.minutes, step.free, tell)
                    is to.wim.planner.data.model.RoutineSave.Step.Plan -> planRoutineNow(step.routine, step.day, step.time, step.minutes, step.free, tell)
                }
            } }
        }
    }

    /** Pauses or resumes a routine; its history stays. */
    fun setRoutinePaused(r: Routine, paused: Boolean) {
        write {
            if (routineWrite { routineStore.save(r.copy(paused = paused), r) } != null) _notices.emit(Notice.RoutinePaused(r.name, paused))
        }
    }

    /** Aangevuld: one pack more in [r]'s supply, with Ongedaan maken. */
    fun restockRoutine(r: Routine, amount: Double? = null) {
        write {
            val undo = routineWrite { routineStore.restock(r, amount) } ?: return@write
            _notices.emit(Notice.RoutineRestocked(r.name, undo = { routineWrite { undo() } }))
        }
    }

    /** Deletes a routine and its whole history (the form asks first). */
    fun deleteRoutine(r: Routine) {
        write {
            if (routineWrite { routineStore.delete(r) } != null) _notices.emit(Notice.RoutineDeleted(r.name))
        }
    }

    /** Gedaan ([state] "done") or Overslaan ("skipped") for the next moment of today, or the one at [time] when [pick]; [moment]: the one the screen was opened from. */
    fun tickRoutine(r: Routine, state: String = "done", time: String? = null, pick: Boolean = false, moment: CalMoment? = null) {
        val key = "routine:" + (r.id ?: r.name)
        if (!oneAtATime.take(key)) return
        _felt.tryEmit(Buzz.DONE)
        write {
            try {
                // Which moment it is about, before it is ticked: the message names it.
                val at = if (pick) time else Routines.nextToday(r, routineStore.state.value.all, routineStore.now())?.time
                val undo = routineWrite { routineStore.tick(r, state, time, pick, moment) } ?: return@write
                _notices.emit(Notice.RoutineTicked(Routines.momentName(r, at), state == "skipped", { routineWrite { undo() } }))
            } finally {
                oneAtATime.release(key)
            }
        }
    }

    /** Taps that must not run twice at once (▶, +1). */
    private val oneAtATime = OneAtATime()
    private val startKey = "timer-start"

    /** Where and how [r] is planned: its category's calendar, busy or free and length. */
    fun routinePlace(r: Routine) = routineStore.place(r)

    /** A failed write of a planned moment: Google's message when it was Google, else Notion's. */
    private suspend fun <T> routineCalWrite(block: suspend () -> T): T? = try {
        block()
    } catch (e: RoutineWriteException) {
        routineFailures++
        if (e.message == GoogleCalendarClient.GONE) viewModelScope.launch { repo.reloadRange() }
        _notices.emit(if (e.message == GoogleCalendarClient.GONE) Notice.EventGone else Notice.WriteFailed(if (e.google) Service.GOOGLE else Service.NOTION, e.offline, e.message))
        null
    }

    /**
     * Inplannen: [r] in the calendar on [day] at [time] ("HH:MM", null: the whole day), an event in
     * its category's calendar for [minutes] (null: its length), busy or [free]. Without a calendar
     * nothing is planned and the person is told where to choose one.
     */
    fun planRoutine(r: Routine, day: LocalDate, time: String?, minutes: Int? = null, free: Boolean? = null) {
        write { planRoutineNow(r, day, time, minutes, free) }
    }

    /** [planRoutine], waited for: whether it was planned. */
    private suspend fun planRoutineNow(r: Routine, day: LocalDate, time: String?, minutes: Int?, free: Boolean?, tell: suspend (Notice) -> Unit = _notices::emit): Boolean {
        if (routineStore.place(r).cal == null) {
            tell(Notice.NoRoutineCalendar)
            return false
        }
        val undo = routineCalWrite { routineStore.plan(r, day, time, minutes, free) } ?: return false
        tell(Notice.RoutinePlanned(r.name, undo = { routineCalWrite { undo() } }))
        return true
    }

    /** A routine dropped on the calendar: [m] (a moment already there) moves, else [r] is planned. */
    fun dropRoutine(r: Routine, m: CalMoment?, day: LocalDate, time: String?, minutes: Int? = null, free: Boolean? = null) {
        if (m == null) return planRoutine(r, day, time, minutes, free)
        write { dropRoutineNow(r, m, day, time, minutes, free) }
    }

    /** [dropRoutine] of a moment already there, waited for: whether it moved. */
    private suspend fun dropRoutineNow(r: Routine, m: CalMoment, day: LocalDate, time: String?, minutes: Int?, free: Boolean?, tell: suspend (Notice) -> Unit = _notices::emit): Boolean {
        if (m.log?.event == null && routineStore.place(r).cal == null) {
            tell(Notice.NoRoutineCalendar)
            return false
        }
        val undo = routineCalWrite { routineStore.move(m, day, time, minutes, free) } ?: return false
        tell(Notice.RoutinePlanned(r.name, undo = { routineCalWrite { undo() } }))
        return true
    }

    /** Uit de kalender: a planned moment leaves the calendar (its event is deleted). */
    fun unplanRoutine(m: CalMoment) {
        write { unplanRoutineNow(m) }
    }

    private suspend fun unplanRoutineNow(m: CalMoment, tell: suspend (Notice) -> Unit = _notices::emit): Boolean {
        val undo = routineCalWrite { routineStore.unplan(m) } ?: return false
        tell(Notice.RoutinePlanned(m.routine.name, unplanned = true, undo = { routineCalWrite { undo() } }))
        return true
    }

    /** Gedaan or Overslaan ([state] "skipped") on a calendar moment. */
    fun tickMoment(m: CalMoment, state: String) {
        write {
            val undo = routineWrite { routineStore.tickMoment(m, state) } ?: return@write
            _notices.emit(Notice.RoutineTicked(Routines.momentName(m.routine, m.time), state == "skipped", { routineWrite { undo() } }))
        }
    }

    /**
     * The routine screen's status (as a task's): Gedaan, Overgeslagen or Nog te doen ("open") for
     * moment [m]; without a moment, the moment now.
     */
    fun setRoutineState(r: Routine, m: CalMoment?, state: String) {
        _felt.tryEmit(if (state == "open") Buzz.UNDONE else Buzz.DONE)
        write { setRoutineStateNow(r, m, state) }
    }

    /**
     * Another status for a past occurrence in the history: Gedaan, Overgeslagen, or Gemist, which is no entry
     * at all. With Ongedaan maken.
     */
    fun changeRoutineEntry(m: CalMoment, state: String) {
        write {
            val r = m.routine
            val undo = routineWrite { if (state == "missed") m.log?.let { routineStore.deleteEntry(r, it) } else routineStore.setState(r, m, state) } ?: return@write
            _notices.emit(Notice.RoutineEntryChanged { routineWrite { undo() } })
        }
    }

    /** The first day whose ticks are loaded, for a routine's history. */
    fun routineHistoryFrom(): LocalDate = routineStore.now().toLocalDate().let { if (routineStore.historyLoaded()) it.minusDays(Routines.LOG_DAYS.toLong()) else Routines.recentFrom(it) }

    /** Deletes one entry of counted routine [r]'s history, with Ongedaan maken. */
    fun deleteRoutineEntry(r: Routine, log: to.wim.planner.data.model.RoutineLog) {
        write {
            val undo = routineWrite { routineStore.deleteEntry(r, log) } ?: return@write
            _notices.emit(Notice.RoutineEntryDeleted { routineWrite { undo() } })
        }
    }

    private suspend fun setRoutineStateNow(r: Routine, m: CalMoment?, state: String, tell: suspend (Notice) -> Unit = _notices::emit): Boolean {
        val undo = routineWrite { routineStore.setState(r, m, state) } ?: return false
        val wrapped: suspend () -> Unit = { routineWrite { undo() } }
        val name = Routines.momentName(r, m?.time)
        tell(if (state == "open") Notice.RoutineReopened(name, wrapped) else Notice.RoutineTicked(name, state == "skipped", wrapped))
        return true
    }

    /** A routine category's calendar, busy or free, colour and length ("" = Geen categorie). */
    /** Puts routine category [name] in project [projectId] (null: none), out of every other project (Wim, 2026-12-15). */
    fun setCategoryProject(name: String, projectId: String?) {
        write { routineCalWrite { routineStore.setCategoryProject(name, projectId) } }
    }

    /** Project [projectId]'s Projecttijd calendar or busy/free; its always planned routines move along. */
    fun setProjectSlot(projectId: String, cal: String? = null, free: Boolean? = null) {
        write {
            routineCalWrite { routineStore.setProjectSlot(projectId, cal, free) }
            reload(fresh = true)
        }
    }

    fun setRoutineCat(name: String, cat: to.wim.planner.data.model.RoutineCat) {
        write { routineCalWrite { routineStore.setCat(name, cat) } }
    }

    /** Notion pages of account [acct] to hold new routines databases. */
    suspend fun routinePages(acct: String, query: String) = runCatching { routineStore.pages(acct, query) }.getOrDefault(emptyList())

    /** Notion databases of account [acct] to pick for routines. */
    suspend fun routineDatabases(acct: String, query: String) = runCatching { routineStore.databases(acct, query) }.getOrDefault(emptyList())

    /** What database [db] lacks to be the log ([log]) or routines database; null when it could not be read. */
    suspend fun routineMissing(acct: String, db: String, log: Boolean) = runCatching { routineStore.missing(acct, db, log) }.getOrNull()

    /** Links routines database [db] and log [log] of account [acct] to project [projectId]. */
    fun linkRoutineDbs(projectId: String, acct: String, db: to.wim.planner.data.api.DatabaseHit, log: to.wim.planner.data.api.DatabaseHit) {
        write { routineWrite { routineStore.link(projectId, acct, db, log) } }
    }

    /** Project [projectId]'s routine source [from] moved to place [to]. */
    fun moveRoutineSource(projectId: String, from: Int, to: Int) {
        write { routineCalWrite { routineStore.move(projectId, from, to) } }
    }

    /** Project [projectId] without its routine source [index]. */
    fun removeRoutineSource(projectId: String, index: Int) {
        write { routineCalWrite { routineStore.remove(projectId, index) } }
    }

    /** A new task database in Notion from Planner's template under page [parent]; [done] gets its source, or null when it failed. */
    fun createTaskDb(acct: String, parent: String, title: String, names: to.wim.planner.data.model.TaskTemplate.Names, done: (to.wim.planner.data.model.NotionSource?) -> Unit) {
        write {
            val src = runCatching { repo.createTaskDatabase(acct.takeIf { it != to.wim.planner.data.auth.Accounts.FIRST }, parent, title, names) }.getOrNull()
            if (src == null) _notices.emit(Notice.WriteFailed(Service.NOTION, false, null))
            whenOpen(done)(src)
        }
    }

    /** New routines databases in Notion for project [projectId]; [done] gets whether it worked. */
    fun createRoutineDbs(projectId: String, acct: String, parent: String, title: String, logTitle: String, done: (Boolean) -> Unit = {}) {
        write { whenOpen(done)(routineWrite { routineStore.createDatabases(projectId, acct, parent, title, logTitle) } != null) }
    }

    /** The period Tijd's list shows (Tijd's filter; Alle unless chosen); the tab loads it. */
    fun setTimePeriod(period: TimePeriod) {
        val p = TimePeriods.normalize(period)
        _view.value = _view.value.copy(timePeriod = p)
        viewModelScope.launch { device.set(KEY_TIME_PERIOD, TimePeriods.encode(p)) }
    }

    /** The period of the summary on top of Taken (this device; [TimePeriods.STATS]): only what the summary counts. */
    fun setTasksStatsPeriod(kind: TimePeriod.Kind) {
        val p = TimePeriods.decodeStats(kind.id)
        _view.value = _view.value.copy(tasksStatsPeriod = p)
        viewModelScope.launch { device.set(KEY_TASKS_STATS_PERIOD, TimePeriods.encode(p)) }
    }

    /** The period of the summary on top of Tijd (this device; [TimePeriods.STATS]); Tijd loads the entries it needs. */
    fun setTimeStatsPeriod(kind: TimePeriod.Kind) {
        val p = TimePeriods.decodeStats(kind.id)
        _view.value = _view.value.copy(timeStatsPeriod = p)
        viewModelScope.launch { device.set(KEY_TIME_STATS_PERIOD, TimePeriods.encode(p)) }
        loadTimeBoard()
    }

    /** The summary's own filter on [tab] (Wim, 2026-12-17; this device): the list's filter no longer reaches it. */
    fun setStatsFilter(tab: MainTab, f: to.wim.planner.data.model.StatsFilter) {
        val v = _view.value
        val key = when (tab) {
            MainTab.TASKS -> { _view.value = v.copy(tasksStats = f); KEY_TASKS_STATS_FILTER }
            MainTab.TIME -> { _view.value = v.copy(timeStats = f); KEY_TIME_STATS_FILTER }
            MainTab.ROUTINES -> { _view.value = v.copy(routinesStats = f); KEY_ROUTINES_STATS_FILTER }
            MainTab.CALENDAR -> return
        }
        viewModelScope.launch { device.set(key, f.encode()) }
    }

    /** The summary's period on [tab] (this device; [TimePeriods.STATS]). */
    fun setStatsPeriod(tab: MainTab, kind: TimePeriod.Kind) {
        when (tab) {
            MainTab.TASKS -> setTasksStatsPeriod(kind)
            MainTab.TIME -> setTimeStatsPeriod(kind)
            MainTab.ROUTINES -> setRoutinesPeriod(TimePeriod(kind))
            MainTab.CALENDAR -> Unit
        }
    }

    /** Wissen in a summary's filter: Deze week and everything counted. */
    fun resetStats(tab: MainTab) {
        setStatsFilter(tab, to.wim.planner.data.model.StatsFilter())
        setStatsPeriod(tab, TimePeriod.Kind.WEEK)
    }

    private val _timeBoard = MutableStateFlow(TimeBoard())
    val timeBoard: StateFlow<TimeBoard> = _timeBoard.asStateFlow()
    private var timeBoardJob: Job? = null

    /** The Tijd tab's period as times: its first day and the day after its last. */
    fun timeRange(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val (first, end) = TimePeriods.range(_view.value.timePeriod, Dates.dayOf(now, zone), settings.value.weekStart)
        return Dates.startOfDay(first, zone) to Dates.startOfDay(end, zone)
    }

    /**
     * Loads the Tijd tab's entries: every Notion time database and Toggl Track account, for the
     * chosen period. A failed project keeps what it showed; Toggl's limits are respected.
     */
    fun loadTimeBoard(force: Boolean = false, pulled: Boolean = false) {
        val (from, to) = timeRange()
        val old = _timeBoard.value
        val same = old.from == from && old.to == to
        val fetched = if (force) emptyMap() else old.linked
        _timeBoard.value = if (same) old.copy(loading = true, linked = fetched) else TimeBoard(from, to, loading = true, linked = fetched)
        timeBoardJob?.cancel()
        timeBoardJob = viewModelScope.launch {
            // The list's period and the summary's, from the stretch before it on: the summary compares with it ([Stats]); Tijd's blocks show only the list's period.
            val win = Stats.window(_view.value.timeStatsPeriod, java.time.LocalDateTime.now(zone), settings.value.weekStart)
            // Alle loads only the last months; older ones come with "Oudere laden" ([loadOlderTime]).
            val shownFrom = Dates.startOfDay(TimePeriods.loadRange(_view.value.timePeriod, Dates.dayOf(System.currentTimeMillis(), zone), settings.value.weekStart, timeBack.value).first, zone)
            val loadFrom = minOf(maxOf(from, shownFrom), Dates.startOfDay(Stats.since(win).toLocalDate(), zone))
            val loadTo = maxOf(to, Dates.startOfDay(win.to.toLocalDate(), zone))
            val load: suspend () -> PeriodLoad = { repo.loadPeriod(loadFrom, loadTo, if (same) old.entries else emptyList(), force) }
            val r = if (pulled) shown(load) else load()
            _timeBoard.value = TimeBoard(from, to, r.entries, false, r.errors, fetched)
            // The tasks these entries are logged on that Taken has not loaded, for Tijd's filter.
            val more = repo.linkedTaskFacets(r.entries + state.value.data.entries, Facets.linkedMap(state.value.data.tasks, fetched))
            if (more.isNotEmpty()) _timeBoard.value = _timeBoard.value.let { b -> b.copy(linked = b.linked + more) }
        }
    }

    /** Months before this one that Tijd has loaded for Alle ([TimePeriods.loadRange]). */
    val timeBack = MutableStateFlow(TimePeriods.BACK_STEP)

    /** Tijd on Alle: load the next months further back. */
    fun loadOlderTime() {
        timeBack.value += TimePeriods.BACK_STEP
        loadTimeBoard()
    }

    private val _pageTitles = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Titles of related Notion pages (the relation filters and the task screen): page key to title. */
    val pageTitles: StateFlow<Map<String, String>> = _pageTitles.asStateFlow()
    private val titlesAsked = HashSet<String>()

    /**
     * Reads the titles of related pages ([keys]: page key to the Notion account to read it with)
     * that are not known yet: at most 60 pages a time, 4 at once. One that fails stays unnamed ("…")
     * and is asked again next time.
     */
    fun loadPageTitles(keys: Map<String, String?>) {
        val missing = Facets.missingTitles(keys, _pageTitles.value.keys, titlesAsked)
        if (missing.isEmpty()) return
        titlesAsked += missing.keys
        viewModelScope.launch {
            val found = repo.pageTitles(missing)
            titlesAsked -= (missing.keys - found.keys)
            if (found.isNotEmpty()) _pageTitles.update { it + found }
        }
    }

    private fun dropFromBoard(entry: TimeEntry) {
        _timeBoard.value = _timeBoard.value.let { b -> b.copy(entries = b.entries.filter { it.id != entry.id }) }
    }

    private var planJob: Deferred<Boolean>? = null

    /**
     * More weeks for the Planning list, below ([later]) or above it: their events first, then the days, so
     * the list never ends at days that still have to come. False when they couldn't be loaded now.
     */
    suspend fun growPlan(later: Boolean): Boolean {
        planJob?.takeIf { it.isActive }?.let { return it.await() }
        val v = _view.value
        if (v.view != CalView.SCHEDULE) return true
        val data = state.value.data
        val end = { days: List<LocalDate> -> Dates.startOfDay(days.last().plusDays(1), zone) }
        val held = v.plan.days(v.anchor)
        // After a fresh load the list can hold more days than are loaded: those first.
        val gap = if (later) end(held) > data.rangeTo else Dates.startOfDay(held.first(), zone) < data.rangeFrom
        val next = if (gap) v.plan else v.plan.grown(later) ?: return true
        val days = next.days(v.anchor)
        return viewModelScope.async {
            val ok = if (later) repo.loadStretch(data.rangeFrom, end(days)) else repo.loadStretch(Dates.startOfDay(days.first(), zone), data.rangeTo)
            if (ok) _view.update { now ->
                if (now.view != CalView.SCHEDULE || now.anchor != v.anchor) now
                else now.copy(plan = now.plan.copy(before = maxOf(now.plan.before, next.before), after = maxOf(now.plan.after, next.after)))
            }
            if (ok && routineStore.beforeLog(days.first())) needRoutineHistory()
            ok
        }.also { planJob = it }.await()
    }

    fun setAnchor(day: LocalDate) {
        val v = _view.value
        // A day the Planning list holds already: it only scrolls there.
        if (v.view == CalView.SCHEDULE && day in v.plan.days(v.anchor)) {
            _planTop.value = day
            _view.value = v.copy(plan = v.plan.copy(day = day), dayRequest = v.dayRequest + 1)
            // A refresh may have let go of its weeks since.
            reloadIfNeeded()
            return
        }
        _view.update { it.copy(dayRequest = it.dayRequest + 1) }
        if (day == v.anchor) return
        val before = visibleDays()
        _planTop.value = null
        _view.value = _view.value.copy(anchor = day, plan = PlanWeeks())
        viewModelScope.launch { device.set(KEY_ANCHOR, day.toString()) }
        if (visibleDays() != before) reloadIfNeeded()
    }

    private var monthLoad: Job? = null

    /**
     * Maand scrolled to another month ([day] in it): the title follows at once, its items load once the
     * scrolling rests there a moment, so a long fling doesn't start a load for every month it passes.
     */
    fun monthScrolled(day: LocalDate) {
        _view.value = _view.value.copy(anchor = day)
        monthLoad?.cancel()
        monthLoad = viewModelScope.launch {
            delay(MONTH_REST_MS)
            // Another day opened or chosen meanwhile has done its own loading.
            if (_view.value.anchor != day) return@launch
            device.set(KEY_ANCHOR, day.toString())
            reloadIfNeeded()
        }
    }

    fun open(target: String?) {
        if (target != null) _openTarget.value = target
    }

    fun consumeTarget() {
        _openTarget.value = null
    }

    /**
     * "Delen naar Planner": a calendar link opens that event or a new one filled in; otherwise the
     * first link in [text] becomes the task's link, the rest its title.
     */
    fun share(text: String?, subject: String?) {
        val t = text?.trim().orEmpty()
        if (t.isEmpty() && subject.isNullOrBlank()) return
        CalendarImport.findLink(t, zone)?.let {
            openCalendarLink(it)
            return
        }
        val link = Regex("https?://\\S+").find(t)?.value
        val rest = (link?.let { t.replace(it, "") } ?: t).trim()
        _shared.value = (subject?.takeIf { it.isNotBlank() } ?: rest.ifEmpty { link.orEmpty() }).take(200) to link
    }

    fun consumeShared() {
        _shared.value = null
    }

    /** An .ics file opened with or shared to Planner: one event opens the new-event form, several the list to add. */
    private suspend fun importIcs(text: String?) {
        // A file of a whole calendar takes a while to read: never on the main thread.
        // One more than the list holds tells that the file has more.
        val found = withContext(Dispatchers.Default) { runCatching { CalendarImport.parseIcs(text, zone, CalendarImport.MAX_EVENTS + 1) }.getOrDefault(emptyList()) }
        val events = found.take(CalendarImport.MAX_EVENTS)
        if (found.size > events.size) _notices.tryEmit(Notice.ImportMore(events.size))
        if (events.isEmpty()) {
            _notices.tryEmit(Notice.ImportNone)
            return
        }
        _calendarOpen.value = CalendarOpen.New(events)
    }

    /** Reads an opened or shared calendar file (at most 1 MB) off the main thread, then [importIcs]. */
    fun importIcsFile(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (out.size() <= CalendarImport.MAX_BYTES) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        if (out.size() > CalendarImport.MAX_BYTES) null else out.toString(Charsets.UTF_8.name())
                    }
                }.getOrNull()
            }
            importIcs(text)
        }
    }

    /** A webcal, Google Calendar or Outlook link opened with or shared to Planner. */
    fun openCalendarLink(url: String?) {
        when (val link = CalendarImport.parseLink(url, zone)) {
            is CalendarLink.Events -> _calendarOpen.value = CalendarOpen.New(link.events)
            is CalendarLink.Subscribe -> _calendarOpen.value = CalendarOpen.Subscribe(link.url)
            is CalendarLink.Existing -> readEvent(link.eventId, link.calendarId)
            null -> Unit
        }
    }

    /** A reminder's or widget's event ([CalEvent.key]) that is not in the loaded weeks. */
    fun openEvent(key: String) = readEvent(key.substringAfter('|'), key.substringBefore('|'))

    private fun readEvent(eventId: String, calendarId: String?) {
        viewModelScope.launch {
            // The calendars may still be loading when Planner was started by the link.
            withTimeoutOrNull(15_000) { repo.state.first { it.data.calendars.isNotEmpty() } }
            val ev = repo.findEvent(eventId, calendarId)
            if (ev == null) _notices.emit(Notice.EventNotFound) else _calendarOpen.value = CalendarOpen.Event(ev)
        }
    }

    fun consumeCalendarOpen() {
        _calendarOpen.value = null
    }

    /**
     * Adds the chosen events of a calendar file to [calendarId], without guests. [done] gets the ones
     * that could not be added, so trying again doesn't add the others twice.
     */
    fun addImported(calendarId: String, events: List<ImportedEvent>, done: (List<ImportedEvent>) -> Unit) {
        write {
            val left = mutableListOf<ImportedEvent>()
            for (e in events) {
                val draft = EventDraft(
                    title = e.title, start = e.start, end = e.end, allDay = e.allDay,
                    description = e.description.ifBlank { null }, location = e.location.ifBlank { null }, recurrence = e.recurrence, timeZone = e.timeZone,
                )
                if (repo.createEvent(calendarId, draft, quiet = true) == null) left += e
            }
            val made = events.size - left.size
            if (made > 0) _notices.emit(Notice.EventsAdded(made))
            whenOpen(done)(left)
            if (made > 0 && events.any { it.recurrence.isNotEmpty() }) repo.reloadRange()
        }
    }

    /** Runs an "Ongedaan maken" and confirms it ("Ongedaan gemaakt", as on Windows). */
    fun undo(action: suspend () -> Unit) {
        write {
            // An undo that was refused has said so.
            val failed = repo.failures + routineFailures
            action()
            if (repo.failures + routineFailures == failed) _notices.emit(Notice.Undone)
        }
    }

    /**
     * Undoes a stop: another timer started since makes way first, as everywhere (web `resumeTimer`).
     * What that one still needs is asked, and the old timer runs on once it is stopped.
     */
    fun undoStop(resume: suspend () -> Boolean, toggl: String? = null) {
        write {
            // In the same Toggl account ([toggl]) Toggl stops the other one itself, once this one runs.
            // Toggl can't be reached or refuses: the old timer runs on all the same, and that one is named (as a start).
            val (stopped, left) = runningToggl(toggl).partition { repo.stopTogglTimer(it, quiet = true) != null }
            val other = repo.runningEntry()
            val madeWay = other ?: stopped.firstOrNull()
            val back: () -> Unit = {
                write {
                    val failed = repo.failures + routineFailures
                    val runs = resume()
                    when {
                        // It runs again, but not everything went well: that was said already.
                        runs && repo.failures + routineFailures != failed -> Unit
                        runs -> _notices.emit(if (left.isEmpty()) Notice.Undone else Notice.TimerTogglRuns)
                        // Refused: the timer that made way can run on.
                        madeWay != null -> _notices.emit(stoppedNotice(madeWay))
                    }
                }
            }
            if (other == null) back() else stopTimer(other, then = back)
        }
    }

    /** "Timer gestopt" of [entry] (as it ran), which can run on. */
    private fun stoppedNotice(entry: TimeEntry): Notice =
        if (Toggl.togglId(entry.id) == null) Notice.TimerStopped({ repo.resumeEntry(entry) })
        else Notice.TimerStopped({ repo.resumeTogglEntry(entry) }, entry.togglAcct ?: Accounts.FIRST)

    /** "Opnieuw" on a stop that failed. */
    fun retry(action: suspend () -> Unit) {
        write { action() }
    }

    /** "Calendars on this phone": on only while the setting is on and reading them is allowed. */
    private val _deviceCalendars = MutableStateFlow(false)
    val deviceCalendars: StateFlow<Boolean> = _deviceCalendars.asStateFlow()

    fun checkDeviceCalendars() {
        viewModelScope.launch { _deviceCalendars.value = container.deviceCalendars.on() }
    }

    fun deviceCalendarsAllowed(): Boolean = container.deviceCalendars.allowed()

    /** Turns the phone's calendars on or off and loads again (also the widgets' coming days). */
    fun setDeviceCalendars(on: Boolean) {
        write {
            container.deviceCalendars.setOn(on)
            _deviceCalendars.value = container.deviceCalendars.on()
            refreshJob?.cancel()
            refreshJob = viewModelScope.launch {
                reloadNow()
                repo.refreshAhead()
            }
        }
    }

    fun exactAlarmsAllowed(): Boolean = to.wim.planner.notify.Alarms.exactAllowed(getApplication())

    suspend fun notificationsAsked(): Boolean = device.get(KEY_NOTIFY_ASKED) == "1"

    /** This phone's own notification switches (Settings › Meldingen, Wim 2026-12-18): saved JSON, null before the first change. */
    val deviceNotify: StateFlow<String?> = device.values.map { it[DeviceKeys.NOTIFY] }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** One change of this phone's notification switches at a time: two quick taps both read the old ones. */
    private val deviceNotifyLock = kotlinx.coroutines.sync.Mutex()

    /** Changes this phone's notification switches; the reminders follow ([to.wim.planner.notify.Background.watch]). */
    fun setDeviceNotify(change: (to.wim.planner.data.model.DeviceNotify) -> to.wim.planner.data.model.DeviceNotify) {
        write {
            deviceNotifyLock.withLock {
                val now = to.wim.planner.data.model.DeviceNotify.of(device.get(DeviceKeys.NOTIFY), repo.settings.value)
                device.set(DeviceKeys.NOTIFY, change(now).encode())
            }
        }
    }

    fun setDynamicColor(on: Boolean) {
        _view.value = _view.value.copy(dynamicColor = on)
        viewModelScope.launch { device.set(DeviceKeys.DYNAMIC_COLOR, if (on) "1" else null) }
    }

    fun markNotificationsAsked() {
        viewModelScope.launch { device.set(KEY_NOTIFY_ASKED, "1") }
    }

    /** A day tapped in another view: it opens in Dag ([DayOpen]); Back returns to that view ([back], Wim, 2026-12-17). */
    fun openDay(day: LocalDate) {
        val v = _view.value
        val target = DayOpen.target(v.view)
        val back = DayOpen.backTo(v.view, v.anchor, v.backTo, day)
        _planTop.value = null
        _view.value = v.copy(anchor = day, view = target, backTo = back, plan = PlanWeeks())
        viewModelScope.launch {
            device.set(KEY_ANCHOR, day.toString())
            device.set(KEY_VIEW, target.id)
        }
        // Only when the day isn't loaded yet, as every other move and the PC (loadShown): a full
        // reload on every tapped day made the day blink and wait for the network (2026-12-10).
        reloadIfNeeded()
    }

    /** Back after a tapped day: the view and day it was opened from. */
    fun back() {
        val v = _view.value
        val (view, anchor) = v.backTo ?: return
        _planTop.value = null
        _view.value = v.copy(view = view, anchor = anchor, backTo = null, plan = PlanWeeks())
        viewModelScope.launch {
            device.set(KEY_ANCHOR, anchor.toString())
            device.set(KEY_VIEW, view.id)
        }
        reloadIfNeeded()
    }


    // ------------------------------------------------------------ accounts and onboarding

    /** The sign-in page for [service]; [extra] adds an extra Google account instead of the main one. */
    fun signInUrl(service: Service, extra: Boolean = false): String =
        accounts.beginSignIn(service, AuthServer.platform(getApplication<Application>().packageName), extra = extra)

    fun completeSignIn(service: String?, code: String?, state: String?, error: String?) {
        container.appScope.launch { accounts.completeSignIn(service, code, state, error) }
    }

    private val _drivePick = MutableStateFlow<DrivePick?>(null)
    /** Files chosen in Google's picker, until the open event form takes them ([takeDrivePick]). */
    val drivePick: StateFlow<DrivePick?> = _drivePick.asStateFlow()

    /** Google's file picker, to open in the browser. */
    fun drivePickUrl(): String {
        _drivePick.value = null
        return container.drivePicker.begin(AuthServer.platform(getApplication<Application>().packageName))
    }

    fun completeDrivePick(code: String?, state: String?, picked: String?, error: String?) {
        viewModelScope.launch { container.drivePicker.finish(code, state, picked, error)?.let { _drivePick.value = it } }
    }

    fun takeDrivePick() {
        _drivePick.value = null
    }

    /** Sends the changes made offline now, before the question to sign out, and the settings and planning. */
    fun sendWaiting() {
        viewModelScope.launch { repo.flushOutbox() }
        viewModelScope.launch {
            _unsent.value = repo.unsentDocs()
            if (_unsent.value > 0) repo.syncDocs()
            _unsent.value = repo.unsentDocs()
        }
    }

    /**
     * Disconnects one account ([acct], null = the default one). Signing out of the main Google
     * account ([Accounts.MAIN]) signs this phone out of everything; another account is
     * disconnected on every device.
     */
    fun disconnect(service: Service, acct: String? = null) {
        val main = service == Service.GOOGLE && (acct == null || acct == Accounts.MAIN)
        write {
            if (main) {
                // Changes of the last seconds still go to the account they were made with.
                if (repo.unsentDocs() > 0) kotlinx.coroutines.withTimeoutOrNull(5_000) { repo.syncDocs() }
                container.signOutMain()
                forgetAccountView()
            } else {
                container.disconnect(service, acct ?: Accounts.defaultAcct(service))
                reload(fresh = true)
            }
        }
    }

    private fun forgetAccountView() {
        doneJob?.cancel()
        _doneTasks.value = DoneTasks()
        timeBoardJob?.cancel()
        _timeBoard.value = TimeBoard()
        // The filters named projects of the account that left.
        _view.value = _view.value.copy(tasksHidden = emptySet(), timeHidden = emptySet(), calFilter = null, tasksFilter = emptyMap(), timeFilter = emptyMap(),
            routinesFilter = to.wim.planner.data.model.RoutinesFilter(), tasksStats = to.wim.planner.data.model.StatsFilter(), timeStats = to.wim.planner.data.model.StatsFilter(),
            routinesStats = to.wim.planner.data.model.StatsFilter(), tasksCollapsed = emptySet(), timeCollapsed = emptySet(), routinesCollapsed = emptySet())
    }

    /** Deletes the account's data from Planner's server and signs this phone out ([then]: it ended, either way). */
    fun deleteServerData(then: () -> Unit) {
        write {
            val done = runSuspendCatching { container.deleteServerData() }.isSuccess
            if (done) forgetAccountView()
            if (viewModelScope.isActive) then()
            emit(Notice.ServerDataDeleted(done))
        }
    }

    /** Google Tasks times: what the server said (null until read). */
    val gtaskTimes = repo.gtaskTimes

    /** Reads Google's times now (the Settings screen) or when 5 minutes passed. */
    fun loadGtaskTimes(force: Boolean = false) {
        viewModelScope.launch { runSuspendCatching { repo.loadGtaskTimes(force) } }
    }

    /** Connects Google Tasks times of one Google account ([acct]); the error when it failed, null when connected. */
    suspend fun connectGtaskTimes(email: String, token: String, acct: String): GtaskTimesException? = try {
        val r = repo.connectGtaskTimes(email, token, acct)
        emit(Notice.GtaskTimesConnected(r.tasks, r.timed))
        gtaskTimesChanged()
        null
    } catch (e: GtaskTimesException) {
        e
    }

    /** Disconnects one Google account's Google Tasks times; the error when it failed. */
    suspend fun disconnectGtaskTimes(email: String): GtaskTimesException? = try {
        repo.disconnectGtaskTimes(email)
        gtaskTimesChanged()
        null
    } catch (e: GtaskTimesException) {
        e
    }

    /** After connecting or disconnecting: read again and reload the tasks so no old time stays. */
    private suspend fun gtaskTimesChanged() {
        runSuspendCatching { repo.loadGtaskTimes(force = true) }
        reload(fresh = true)
    }

    /**
     * The setup is done. Nothing loaded on this phone yet (a new phone, or right after signing in):
     * the setup screen follows the first load. [returning]: the account used Planner before.
     */
    fun markOnboarded(returning: Boolean = false) {
        if (_view.value.onboarded) return
        _view.value = _view.value.copy(onboarded = true, setup = repo.state.value.initial, returning = returning)
        viewModelScope.launch { device.set(KEY_ONBOARDED, "1") }
    }

    /** The setup screen made way for the app (all loaded, or Doorgaan). */
    fun endSetup() {
        _view.value = _view.value.copy(setup = false)
    }

    /** The web client id and scopes for a sign-in through Google Play services; null: use the browser. */
    suspend fun nativeSignIn(): to.wim.planner.data.auth.NativeSignIn? = accounts.nativeConfig()

    /**
     * Finishes a sign-in through Google Play services with the code it gave, then calls [done];
     * when the server or Google refused the code, [otherwise] (the browser sign-in).
     */
    fun completeNativeSignIn(code: String, otherwise: () -> Unit, done: () -> Unit) {
        container.appScope.launch {
            val ok = accounts.completeNativeSignIn(code)
            done()
            if (!ok) otherwise()
        }
    }

    /** What the setup screen shows ([FirstRun.rows]). */
    fun setupRows(
        settings: PlannerSettings,
        lists: Map<Service, List<AccountInfo>>,
        state: to.wim.planner.data.repo.PlannerState,
        routines: RoutinesState,
    ): List<FirstRun.Row> {
        val parts = state.loadedParts
        val errorFor = { prefixes: List<String> -> state.errors.keys.any { k -> prefixes.any { k.startsWith(it) } } }
        fun part(needed: Boolean, done: Boolean, failed: Boolean) = when {
            !needed -> FirstRun.Part.NONE
            !done -> FirstRun.Part.BUSY
            failed -> FirstRun.Part.FAILED
            else -> FirstRun.Part.DONE
        }
        val projects = settings.projects
        val timeNeeded = projects.any { it.time != null || it.toggl != null }
        val routinesNeeded = routineStore.ready()
        return FirstRun.rows(
            FirstRun.Input(
                projects = projects.size,
                google = lists[Service.GOOGLE].orEmpty().map { it.status },
                notion = lists[Service.NOTION].orEmpty().map { it.status },
                clickup = lists[Service.CLICKUP].orEmpty().map { it.status },
                toggl = lists[Service.TOGGL].orEmpty().map { it.status },
                calendar = part(true, LoadPart.CALENDAR in parts, errorFor(listOf("cal:", "calendars:"))),
                tasks = part(projects.any { it.sources.isNotEmpty() }, LoadPart.TASKS in parts, errorFor(listOf("src:"))),
                routines = part(routinesNeeded, routines.loaded || routines.error != null, routines.error != null),
                time = part(timeNeeded, LoadPart.TIME in parts && LoadPart.TOGGL in parts, errorFor(listOf("time:", "toggl:"))),
            ),
        )
    }

    /** A calendar's colour: written to Google where Google holds it. */
    fun setCalendarColor(calendarId: String, color: String) {
        write { repo.setCalendarColor(calendarId, color) }
    }

    fun updateSettings(transform: (PlannerSettings) -> PlannerSettings) {
        val before = settings.value
        if (repo.strandsTimer(transform(before).projects)) {
            emit(Notice.TimerProjectRuns)
            return
        }
        repo.updateSettings(transform)
        val after = settings.value
        if (before.projects != after.projects || before.cal != after.cal ) reload(fresh = true)
    }

    fun planTask(task: Task, plan: Plan?, hostKey: String? = null, index: Int? = null, leave: Boolean = false, onDone: () -> Unit = {}) {
        write {
            repo.planTask(task, plan, hostKey, index, leave = leave)
            onDone()
        }
    }

    /** Plans a task by dropping it at [start] (snapped); a slot or meeting under the finger takes it in. */
    // The block menu (long-press and let go): a slot split or fitted.
    fun splitSlot(e: CalEvent) {
        write { repo.splitSlot(e) }
    }

    fun fitSlot(e: CalEvent) {
        write { repo.fitSlot(e) }
    }

    fun dropTask(task: Task, start: Long, hostKey: String?, index: Int?, snapKey: String? = null) {
        val host = hostKey?.let { k -> state.value.data.events.firstOrNull { it.key == k } }
        // Its own length (in a slot: the one its line keeps), as the preview showed it.
        val length = repo.ownMinutes(task) * Dates.MINUTE
        // Dropped on or against a planned task or slot of its own project: snapped into a time slot.
        if (host == null && snapKey != null) {
            write { repo.snapIntoSlot(task, start, length, snapKey) }
            return
        }
        // A task with only a start keeps having no end where it lands on its own.
        val plan = if (host != null) Plan(host.start, host.end, false) else Plan(start, start + length, false, noEnd = Planning.noEnd(task))
        planTask(task, plan, host?.key, index)
    }

    /** A project's card dropped on an hour: a new time slot of that project ([PlannerRepository.dropProject]). */
    /** A project's time slot calendar is saved on it once a slot is made there ([to.wim.planner.data.model.SlotCalendar]). */
    /** A project's first slot: [calendarId] (the one picked, else the default) becomes the project's slot calendar. */
    fun keepSlotCalendar(projectId: String?, calendarId: String? = null) {
        repo.slotCalFor(settings.value.project(projectId), calendarId?.ifEmpty { null })
    }

    fun dropProject(projectId: String, start: Long, minutes: Int) {
        write { repo.dropProject(projectId, start, minutes) }
    }

    /** Whole days keep how many they are, as an all-day event does. */
    fun planAllDay(task: Task, day: LocalDate) {
        val days = PlanForm.wholeDays(Planning.planOf(task, zone), zone).toLong()
        planTask(task, Plan(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(days), zone), true))
    }

    fun unplan(task: Task) = planTask(task, null)

    fun leaveMeeting(task: Task) {
        write { repo.leaveMeeting(task) }
    }

    /** Links a meeting note to [e], or unlinks it (null); [done] runs when the write is over. */
    fun setMeetingNote(e: CalEvent, note: Pair<String, String>?, done: () -> Unit = {}) {
        write {
            repo.setMeetingNote(e, note)
            whenOpen(done)()
        }
    }

    /** A new meeting note for [e] in its project's database, linked to it; [done] runs when it is over. */
    fun createMeetingNote(e: CalEvent, untitled: String, eventLabel: String, guestsLabel: String, done: () -> Unit = {}) {
        write {
            repo.createMeetingNote(e, e.projectId, untitled, eventLabel, guestsLabel)
            whenOpen(done)()
        }
    }

    fun reorderSlot(slotKey: String, ids: List<String>) {
        write { repo.reorderSlot(slotKey, ids) }
    }

    /** [end]: by default it keeps its length; an all-day event moved over a clock change passes its own. */
    fun moveEvent(e: CalEvent, start: Long, notify: Boolean, end: Long = start + (e.end - e.start), scope: SeriesScope = SeriesScope.THIS) {
        write { repo.moveEvent(e, start, end, notify, scope = scope) }
    }

    fun saveEvent(
        existing: CalEvent?,
        calendarId: String,
        draft: EventDraft,
        notify: Boolean,
        slotProject: String? = null,
        slotTasks: List<Task>? = null,
        scope: SeriesScope = SeriesScope.THIS,
        slotDone: List<SlotDone>? = null,
        onDone: (Boolean) -> Unit,
    ) {
        write {
            val ok = if (existing == null) {
                if (slotTasks != null) repo.createSlot(slotProject, draft.start, draft.end, slotTasks, free = draft.free, calendarId = calendarId.ifEmpty { null }) != null
                else repo.createEvent(calendarId, draft, notify) != null
            } else {
                repo.updateEvent(existing, draft, notify, slotProject, slotTasks, scope, slotDone = slotDone)
            }
            whenOpen(onDone)(ok)
        }
    }

    fun deleteEvent(e: CalEvent, notify: Boolean, scope: SeriesScope, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.deleteEvent(e, notify, scope)) }
    }

    fun respond(e: CalEvent, response: String, onDone: (Boolean) -> Unit = {}) {
        write { whenOpen(onDone)(repo.respond(e, response)) }
    }

    /** Makes a task; with [slotKey] it then goes into that time slot (at [plan], the slot's times). */
    fun createTask(projectId: String, sourceKey: String, title: String, link: String?, deadline: LocalDate?, plan: Plan?, fields: List<ExtraDef> = emptyList(), values: Map<String, String> = emptyMap(), deadlineMinute: Int? = null, slotKey: String? = null, notes: String = "", onDone: (Boolean) -> Unit) {
        write {
            val task = repo.createTask(projectId, sourceKey, title, link, deadline, plan, fields, values, deadlineMinute, notes)
            if (task != null && slotKey != null) repo.planTask(task, plan, slotKey, null)
            whenOpen(onDone)(task != null)
        }
    }

    /** The other properties of a Notion task database for the new-task form. */
    suspend fun newTaskFields(projectId: String, sourceKey: String) = repo.newTaskFields(projectId, sourceKey)

    fun saveNotionTask(task: Task, props: JsonObject, updated: Task, revert: JsonObject?, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.updateNotionTask(task, props, updated, revert).also { if (it) countDone(task, updated) }) }
    }

    fun saveClickUpTask(task: Task, fields: JsonObject, updated: Task, revert: JsonObject?, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.updateClickUpTask(task, fields, updated, revert).also { if (it) countDone(task, updated) }) }
    }

    /** [writeDeadline]: [deadline] (a day or null) goes to Google too, through Google Tasks times. */
    fun saveGoogleTask(task: Task, fields: JsonObject, updated: Task, revert: JsonObject?, writeDeadline: Boolean = false, deadline: String? = null, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.updateGoogleTask(task, fields, updated, revert, writeDeadline, deadline)) }
    }

    /** Ticks [task] off in its service, after the confirmation the caller showed ([PlannerRepository.completeTask]). */
    fun completeTask(task: Task, status: String? = null, onDone: (Boolean) -> Unit = {}) {
        _felt.tryEmit(Buzz.DONE)
        write {
            val ok = repo.completeTask(task, status)
            if (ok) countDone(task)
            whenOpen(onDone)(ok)
        }
    }

    /** [task] saved as [updated] with a done status: counted as one that was ticked off. */
    private fun countDone(task: Task, updated: Task) {
        if (updated.done && !task.done) countDone(updated)
    }

    /** The summary on top of Taken counts a ticked-off task right away (Notion: at its deadline, as always). */
    private fun countDone(task: Task) {
        val now = System.currentTimeMillis()
        val done = task.copy(statusGroup = "complete", doneAt = if (task.kind == SourceKind.NOTION) null else now, edited = java.time.Instant.ofEpochMilli(now).toString())
        _doneTasks.update { it.with(done, now) }
    }

    /** The messages of the tasks [completeTasks] ticks off now; null when it runs not. */
    @Volatile private var batch: MutableList<Notice>? = null

    /**
     * Alles voltooien on a reminder (after "N taken voltooien?"): each of [tasks] as [completeTask],
     * with one "N taken voltooid" whose Ongedaan maken takes them all back.
     */
    fun completeTasks(tasks: List<Task>) {
        _felt.tryEmit(Buzz.DONE)
        write {
            val caught = java.util.Collections.synchronizedList(ArrayList<Notice>())
            batch = caught
            var count = 0
            try {
                for (t in tasks) if (repo.canComplete(t) && repo.completeTask(t)) {
                    count++
                    countDone(t)
                }
            } finally {
                // The messages are sent inside the calls; let the relay above take them.
                kotlinx.coroutines.delay(50)
                batch = null
            }
            val list = synchronized(caught) { caught.toList() }
            val undos = list.filterIsInstance<Notice.TaskCompleted>().mapNotNull { it.undo }
            // Anything else (a write that failed) shows as it would have.
            list.filter { it !is Notice.TaskCompleted }.forEach { _notices.emit(it) }
            if (count > 0) _notices.emit(Notice.TasksCompleted(count, if (undos.isEmpty()) null else ({ undos.asReversed().forEach { runCatching { it() } } })))
        }
    }

    private val _doneTasks = MutableStateFlow(DoneTasks())

    /** The done tasks of the summary on top of Taken ([Stats]), from [DoneTasks.since] on. */
    val doneTasks: StateFlow<DoneTasks> = _doneTasks.asStateFlow()
    private var doneJob: Job? = null

    /** Loads the done tasks from [since] (ms) on, once per start of the summary's window, unless [force]. */
    fun loadDoneTasks(since: Long, force: Boolean = false) {
        val cur = _doneTasks.value
        if (!force && cur.since == since && (cur.loading || cur.loaded)) return
        _doneTasks.value = cur.startingAt(since)
        doneJob?.cancel()
        doneJob = viewModelScope.launch {
            val list = repo.loadDoneTasks(since, _doneTasks.value.list)
            _doneTasks.update { it.read(list, System.currentTimeMillis()) }
        }
    }

    fun canComplete(task: Task): Boolean = repo.canComplete(task)

    /** The statuses "Taak voltooien?" asks to choose from ([PlannerRepository.completeChoices]). */
    fun completeChoices(task: Task): List<String> = repo.completeChoices(task)

    /** Deletes a task in its service (Notion: to the trash), with its planning. */
    fun deleteTask(task: Task, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.deleteTask(task)) }
    }

    fun running(): TimeEntry? = state.value.data.running

    /** The Toggl timers that run; one of the account [acct] is stopped by Toggl itself when another starts there. */
    private fun runningToggl(acct: String? = null): List<TimeEntry> = state.value.toggl.filter { it.running && (acct == null || (it.togglAcct ?: Accounts.FIRST) != acct) }

    /**
     * Starts a timer, now or at [start] ("Starttijd"); asks "Timer wisselen?" when another one runs.
     * [open]: its screen opens once it runs (not from the new-timer form, TimeTracking.openAfterStart).
     */
    fun startTimer(projectId: String, description: String, task: Task?, start: Long? = null, extraValues: Map<String, String> = emptyMap(), opdrachtId: String? = null, open: Boolean = true) {
        val run = running()
        if (run != null && TimeTracking.sameTimer(run, projectId, task?.id, start)) {
            // ▶ on the task whose timer runs: no "Timer wisselen?" that swaps it for itself.
            viewModelScope.launch { _notices.emit(Notice.TimerAlreadyRunning) }
            return
        }
        // A Toggl timer stops for it too: time is never counted twice.
        val other = run ?: runningToggl().firstOrNull()
        if (other != null) {
            _prompt.value = TimerPrompt.Switch(other, projectId, description, task, start, extraValues, opdrachtId = opdrachtId, open = open)
            return
        }
        if (!oneAtATime.take(startKey)) return
        _felt.tryEmit(Buzz.TIMER_ON)
        write {
            try {
                startNow(projectId, description, task, start, extraValues, opdrachtId, open)
            } finally {
                oneAtATime.release(startKey)
            }
        }
    }

    /** The opdracht choices of a project for the new-timer form (empty without an opdracht relation). */
    suspend fun opdrachtChoices(projectId: String): List<Pair<String, String>> = repo.opdrachtOptions(projectId, null)

    /** The new-timer form with an end: saves that time in Notion instead of starting a timer. */
    fun createEntry(projectId: String, description: String, start: Long, end: Long, task: Task? = null, opdrachtId: String? = null, extraValues: Map<String, String> = emptyMap(), onDone: (Boolean) -> Unit = {}) {
        write {
            val ok = repo.createEntry(projectId, description, start, end, task, opdrachtId, extraValues)
            if (ok) device.set(KEY_LAST_PROJECT, projectId)
            whenOpen(onDone)(ok)
        }
    }

    /** ▶ on a stopped entry: a new timer with the same description, task, opdracht and extra fields. */
    fun restartEntry(entry: TimeEntry) {
        val d = TimeTracking.restartDetails(entry)
        val run = running() ?: runningToggl().firstOrNull()
        if (run != null) {
            _prompt.value = TimerPrompt.Switch(run, d.projectId, d.description, null, null, d.extraValues, restart = d)
            return
        }
        // A second tap before the first timer shows would start two.
        if (!oneAtATime.take(startKey)) return
        _felt.tryEmit(Buzz.TIMER_ON)
        write {
            try {
                restartNow(d)
            } finally {
                oneAtATime.release(startKey)
            }
        }
    }

    /** True when the timer started. */
    private suspend fun restartNow(d: TimeTracking.Restart): Boolean {
        val cfg = settings.value.project(d.projectId)?.time
        if (cfg?.descriptionRequired == true && d.description.isBlank()) {
            _notices.emit(Notice.DescriptionRequired)
            return false
        }
        if (TimeTracking.taskMissing(cfg, d.taskId)) {
            _notices.emit(Notice.TaskRequired)
            return false
        }
        val entry = repo.startTimer(d.projectId, d.description, null, d.opdrachtId, null, d.extraValues, taskPageId = d.taskId) ?: return false
        device.set(KEY_LAST_PROJECT, d.projectId)
        TimeTracking.openAfterStart(entry)?.let { _started.emit(it) }
        return true
    }

    /** "Hier verder": this device follows [entry] when more than one timer runs. */
    fun continueHere(entry: TimeEntry) = repo.continueHere(entry)

    /** True when the timer started. */
    private suspend fun startNow(projectId: String, description: String, task: Task?, start: Long? = null, extraValues: Map<String, String> = emptyMap(), opdrachtId: String? = null, open: Boolean = true): Boolean {
        val cfg = settings.value.project(projectId)?.time
        if (cfg?.descriptionRequired == true && description.isBlank()) {
            _notices.emit(Notice.DescriptionRequired)
            return false
        }
        if (TimeTracking.taskMissing(cfg, task?.takeIf { it.kind == SourceKind.NOTION }?.id)) {
            _notices.emit(Notice.TaskRequired)
            return false
        }
        val remembered = task?.let { device.get(KEY_OPDRACHT + it.id) }
        val opdracht = opdrachtId ?: if (cfg?.opdracht != null && task != null) {
            TimeTracking.pickOpdracht(repo.opdrachtOptions(projectId, task).map { it.first }, remembered)
        } else null
        // A timer started from a task (no form) still gets the fields' default values.
        val values = extraValues.ifEmpty { if (cfg?.extraProps?.any { it.defaultValue != null } == true) ExtraFields.initialValues(repo.extraDefs(projectId)) else emptyMap() }
        val entry = repo.startTimer(projectId, description, task, opdracht, start, values) ?: return false
        device.set(KEY_LAST_PROJECT, projectId)
        TimeTracking.openAfterStart(entry, open)?.let { _started.emit(it) }
        return true
    }

    /** The project of the last timer started on this device (device-only), for a new timer. */
    suspend fun lastTimeProject(): String? = device.get(KEY_LAST_PROJECT)

    /** A project's extra fields with their options, for the timer forms. */
    suspend fun extraInfo(projectId: String) = repo.extraInfo(projectId)

    /** Saves part of a running timer while it is edited (description, start, extra fields, opdracht). */
    fun autoSave(entry: TimeEntry, description: String? = null, start: Long? = null, extraValues: Map<String, String>? = null, opdrachtId: String? = null, onDone: (Boolean) -> Unit = {}) {
        write { whenOpen(onDone)(repo.autoSave(entry, description, start, extraValues, opdrachtId)) }
    }

    /** The timers that run now, Notion's and Toggl's. */
    private fun runningIds(): Set<String> = state.value.let { s -> (s.data.entries + s.toggl).filter { it.running }.mapTo(HashSet()) { it.id } }

    fun confirmSwitch() {
        val p = _prompt.value as? TimerPrompt.Switch ?: return
        _prompt.value = null
        // A second switch confirmed while the first still runs would start a second timer.
        val before = runningIds()
        // The stop is quiet; one "Timer gewisseld" says both (or "Timer gestopt" when the new one did not start).
        val start: () -> Unit = start@{
            if ((runningIds() - before).isNotEmpty() || !oneAtATime.take(startKey)) {
                viewModelScope.launch { _notices.emit(Notice.TimerAlreadyRunning) }
                return@start
            }
            if (p.toggl == null) _felt.tryEmit(Buzz.TIMER_ON)
            var held = true
            fun release() { if (held) oneAtATime.release(startKey).also { held = false } }
            write { try {
                var left = false
                for (t in if (p.toggl != null) runningToggl(p.projectId.let { settings.value.project(it)?.toggl?.acct ?: Accounts.FIRST }) else runningToggl()) {
                    // Toggl can't be reached or refuses: the new timer starts all the same, and that one is named.
                    val stopped = repo.stopTogglTimer(t, quiet = true, at = TimeTracking.handoverEnd(t.start, p.start, System.currentTimeMillis()))
                    if (stopped != null) showStopped(stopped) else left = true
                }
                // Toggl's start takes the turn itself.
                if (p.toggl != null) return@write release().also { p.toggl.invoke(left) }
                val started = if (p.restart != null) restartNow(p.restart) else startNow(p.projectId, p.description, p.task, p.start, p.extraValues, p.opdrachtId, p.open)
                val notion = Toggl.togglId(p.running.id) == null
                if (left) { if (started) _notices.emit(Notice.TimerTogglRuns) } else _notices.emit(if (started) Notice.TimerSwitched else Notice.TimerStopped(if (notion) ({ repo.resumeEntry(p.running) }) else null))
            } finally {
                release()
            } }
        }
        if (Toggl.togglId(p.running.id) != null) start() else stopTimer(p.running, TimeTracking.handoverEnd(p.running.start, p.start, System.currentTimeMillis()), then = start)
    }

    fun dismissPrompt() {
        _prompt.value = null
    }

    /**
     * Stops [entry]. What the project requires and is missing is asked first (spec section 5): a
     * description, then an opdracht that cannot be chosen alone, then required extra fields. [end]
     * is a chosen "Stoppen om" (null: now); it is kept through those questions.
     */
    fun stopTimer(entry: TimeEntry, end: Long? = null, then: (() -> Unit)? = null) {
        // What Stop still asks for takes time: the timer ends when Stop was pressed (Windows too). Before
        // another timer ([then]) it ends when that one starts, so no minutes fall in between.
        val at = end ?: if (then == null) System.currentTimeMillis() else null
        // Tapped twice: one stop, so its "Ongedaan maken" stays.
        val key = "stop:" + entry.id
        if (then == null && !oneAtATime.take(key)) return
        if (then == null) _felt.tryEmit(Buzz.TIMER_OFF)
        write { try { stopFlow(entry, null, then, at) } finally { if (then == null) oneAtATime.release(key) } }
    }

    private suspend fun stopFlow(entry: TimeEntry, description: String?, then: (() -> Unit)?, end: Long? = null, chosenOpdracht: String? = null, extraValues: Map<String, String>? = null) {
        val cfg = settings.value.project(entry.projectId)?.time
        val desc = description ?: entry.description
        val task = entry.taskIds.firstOrNull()?.let { id -> state.value.data.tasks.firstOrNull { it.id == id } }
        var opdracht = chosenOpdracht ?: entry.opdrachtIds.firstOrNull()
        var options = emptyList<Pair<String, String>>()
        if (cfg?.opdracht != null && opdracht == null) {
            options = repo.opdrachtOptions(entry.projectId, task)
            opdracht = TimeTracking.pickOpdracht(options.map { it.first }, task?.let { device.get(KEY_OPDRACHT + it.id) })
        }
        val defs = if (cfg?.extraProps.isNullOrEmpty()) emptyList() else repo.extraDefs(entry.projectId)
        var extras = extraValues
        var values = entry.extraValues + extraValues.orEmpty()
        // A required relation (an opdracht) with one active page is filled in without asking.
        if (defs.any { it.type == "relation" && it.required && ExtraFields.isEmpty(it.type, values[it.name]) }) {
            val filled = ExtraFields.autoFillRelations(repo.extraInfo(entry.projectId).defs, values)
            val added = filled.filter { (k, v) -> values[k] != v }
            if (added.isNotEmpty()) {
                extras = extras.orEmpty() + added
                values = filled
            }
        }
        val missing = ExtraFields.missingRequired(defs, values)
        when (TimeTracking.stopBlocker(cfg, desc, opdracht, options.isNotEmpty(), missing)) {
            TimeTracking.StopBlocker.DESCRIPTION -> _prompt.value = TimerPrompt.NeedDescription(entry, then, end)
            TimeTracking.StopBlocker.OPDRACHT -> _prompt.value = TimerPrompt.PickOpdracht(entry, options, then, description, end)
            TimeTracking.StopBlocker.EXTRA -> _prompt.value = TimerPrompt.NeedExtras(entry, repo.extraInfo(entry.projectId).defs, missing, then, description, opdracht, end)
            // A switch ([then]) says "Timer gewisseld" once the new timer runs, not "Timer gestopt" first.
            null -> if (repo.stopTimer(entry, opdracht, description, end, extras, quiet = then != null)) then?.invoke()
        }
    }

    fun stopWithOpdracht(opdrachtId: String) {
        val p = _prompt.value as? TimerPrompt.PickOpdracht ?: return
        _prompt.value = null
        write {
            p.entry.taskIds.firstOrNull()?.let { device.set(KEY_OPDRACHT + it, opdrachtId) }
            stopFlow(p.entry, p.description, p.then, p.end, chosenOpdracht = opdrachtId)
        }
    }

    /** The description asked for at Stop; an opdracht or extra fields may still be asked next. */
    fun stopWithDescription(description: String) {
        val p = _prompt.value as? TimerPrompt.NeedDescription ?: return
        if (description.isBlank()) return
        _prompt.value = null
        write { stopFlow(p.entry, description.trim(), p.then, p.end) }
    }

    /** The required extra fields filled in at Stop. */
    fun stopWithExtras(values: Map<String, String>) {
        val p = _prompt.value as? TimerPrompt.NeedExtras ?: return
        if (ExtraFields.missingRequired(p.defs, p.entry.extraValues + values).isNotEmpty()) return
        _prompt.value = null
        write { stopFlow(p.entry, p.description, p.then, p.end, chosenOpdracht = p.opdracht, extraValues = values) }
    }

    /** Throws a running timer away (the Notion page goes to the trash), whatever it misses. */
    fun discardTimer(entry: TimeEntry, onDone: (Boolean) -> Unit = {}) {
        _prompt.value = null
        write { whenOpen(onDone)(repo.deleteEntry(entry)) }
    }

    /** Saves an edited entry; [opdrachtId] null leaves the opdracht as it is, "" clears it. */
    fun saveEntry(entry: TimeEntry, start: Long, end: Long?, description: String, opdrachtId: String?, extraValues: Map<String, String>? = null, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.saveEntry(entry, start, end, description, opdrachtId, extraValues = extraValues)) }
    }

    /**
     * "Stoppen" in the Tijd dialog of a running timer: the edits are saved first, then it stops,
     * at [end] ("Stoppen om") or now.
     */
    fun saveAndStop(entry: TimeEntry, start: Long, description: String, opdrachtId: String?, end: Long?, extraValues: Map<String, String>? = null, onDone: (Boolean) -> Unit) {
        write {
            val extrasChanged = extraValues != null && extraValues.any { (k, v) -> entry.extraValues[k] != v }
            val changed = start != entry.start || description != entry.description || opdrachtId != null || extrasChanged
            if (changed && !repo.saveEntry(entry, start, null, description, opdrachtId, quiet = true, extraValues = extraValues?.takeIf { extrasChanged })) {
                whenOpen(onDone)(false)
                return@write
            }
            val now = state.value.data.entries.firstOrNull { it.id == entry.id } ?: entry
            // Stopped elsewhere meanwhile: that stop stays, nothing is asked for it.
            if (entry.running && !now.running) repo.stopTimer(now, null) else stopTimer(now, end = end)
            whenOpen(onDone)(true)
        }
    }

    /** The opdracht choices of [entry]'s project, narrowed to its task's own (empty without an opdracht relation). */
    suspend fun opdrachtOptions(entry: TimeEntry): List<Pair<String, String>> {
        val task = entry.taskIds.firstOrNull()?.let { id -> state.value.data.tasks.firstOrNull { it.id == id } }
        return repo.opdrachtOptions(entry.projectId, task)
    }

    fun deleteEntry(entry: TimeEntry, onDone: (Boolean) -> Unit) {
        write {
            val ok = repo.deleteEntry(entry)
            if (ok) dropFromBoard(entry)
            whenOpen(onDone)(ok)
        }
    }

    /** Opslaan on a Toggl entry: written to Toggl, the answer replaces the shown entry. */
    fun saveTogglEntry(entry: TimeEntry, edit: TogglEdit, onDone: (Boolean) -> Unit) {
        write { whenOpen(onDone)(repo.saveTogglEntry(entry, edit)) }
    }

    fun deleteTogglEntry(entry: TimeEntry, onDone: (Boolean) -> Unit) {
        write {
            val ok = repo.deleteTogglEntry(entry)
            if (ok) dropFromBoard(entry)
            whenOpen(onDone)(ok)
        }
    }

    /**
     * Starts a Toggl timer for [projectId] (a project with Toggl Track), now or at [start]; [from]
     * is the entry restarted (its Toggl project). The Tijd tab shows it at once.
     */
    fun startTogglTimer(projectId: String, description: String, start: Long? = null, from: TimeEntry? = null, choice: TogglChoice? = null, stop: Long? = null, open: Boolean = true, onDone: (Boolean) -> Unit = {}) {
        // A second tap before the first timer shows would start two. Saving past time ([stop]) starts none.
        val starts = stop == null
        val other = if (starts) running() ?: runningToggl(settings.value.project(projectId)?.toggl?.acct ?: Accounts.FIRST).firstOrNull() else null
        if (other != null) {
            _prompt.value = TimerPrompt.Switch(other, projectId, description, null, start, toggl = { left -> startToggl(projectId, description, start, from, choice, null, open, stopped = other, left, onDone) })
            return
        }
        startToggl(projectId, description, start, from, choice, stop, open, stopped = null, left = false, onDone)
    }

    private fun startToggl(projectId: String, description: String, start: Long?, from: TimeEntry?, choice: TogglChoice?, stop: Long?, open: Boolean, stopped: TimeEntry?, left: Boolean, onDone: (Boolean) -> Unit) {
        val starts = stop == null
        if (starts && !oneAtATime.take(startKey)) return onDone(false)
        if (starts) _felt.tryEmit(Buzz.TIMER_ON)
        write {
            try {
                // Toggl stops this account's own running timer now; with an earlier start the time in between would count twice.
                val own = if (!starts) null else state.value.toggl.firstOrNull { it.running && (it.togglAcct ?: Accounts.FIRST) == (settings.value.project(projectId)?.toggl?.acct ?: Accounts.FIRST) }
                val ownEnd = own?.let { TimeTracking.handoverEnd(it.start, start, System.currentTimeMillis()) }
                val ownStopped = if (own != null && ownEnd != null) repo.stopTogglTimer(own, quiet = true, at = ownEnd)?.also { showStopped(it) } else null
                val started = repo.startTogglTimer(projectId, description, start, from, choice, stop, from?.tags.orEmpty())
                if (started == null && own != null && ownStopped != null && stopped == null) _notices.emit(stoppedNotice(own))
                if (stopped != null) {
                    // Toggl refused: the Notion timer that made way can run on.
                    val notion = Toggl.togglId(stopped.id) == null
                    when {
                        started != null -> _notices.emit(if (left) Notice.TimerTogglRuns else Notice.TimerSwitched)
                        notion || !left -> _notices.emit(Notice.TimerStopped(if (notion) ({ repo.resumeEntry(stopped) }) else null))
                    }
                }
                if (started != null) {
                    _timeBoard.value = _timeBoard.value.let { b -> b.copy(entries = Toggl.shownAfterStart(b.entries, started)) }
                    device.set(KEY_LAST_PROJECT, projectId)
                    TimeTracking.openAfterStart(started, open)?.let { _started.emit(it) }
                }
                whenOpen(onDone)(started != null)
            } finally {
                if (starts) oneAtATime.release(startKey)
            }
        }
    }

    /** Stops a running Toggl timer now. */
    /** [edit]: what was changed in the timer's form, saved first; when that fails the timer runs on. */
    fun stopTogglTimer(entry: TimeEntry, edit: TogglEdit? = null, onDone: (Boolean) -> Unit = {}) {
        val key = "stop:" + entry.id
        if (!oneAtATime.take(key)) return onDone(false)
        _felt.tryEmit(Buzz.TIMER_OFF)
        write {
            try {
                val stopped = repo.stopTogglTimer(entry, edit)
                if (stopped != null) showStopped(stopped)
                whenOpen(onDone)(stopped != null)
            } finally {
                oneAtATime.release(key)
            }
        }
    }

    private fun showStopped(entry: TimeEntry) {
        _timeBoard.value = _timeBoard.value.let { b -> b.copy(entries = b.entries.map { if (it.id == entry.id) entry else it }) }
    }

    /** The active tasks of a Toggl project (none when the plan has no tasks or Toggl can't be reached). */
    suspend fun togglTasks(workspace: Long, project: Long, acct: String?): List<TogglTask> = repo.togglTasks(workspace, project, acct)

    /** The Toggl projects of a workspace, or null when Toggl can't be reached. */
    suspend fun togglWorkspaceProjects(workspace: Long, acct: String?): List<TogglProject>? =
        try { repo.togglProjects(workspace, acct) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }

    fun emit(n: Notice) {
        viewModelScope.launch { _notices.emit(n) }
    }

    suspend fun lastOpdracht(taskId: String): String? = device.get(KEY_OPDRACHT + taskId)

    suspend fun storedLanguage(): String = repo.settings.first().lang

    companion object {
        const val KEY_VIEW = "view"
        private const val KEY_TASKS_HIDDEN = DeviceKeys.TASKS_HIDDEN
        private const val KEY_TIME_HIDDEN = DeviceKeys.TIME_HIDDEN
        private const val KEY_TIME_PERIOD = "time_period"
        private const val KEY_TIME_STATS_PERIOD = "time_stats_period"
        private const val KEY_TASKS_STATS_PERIOD = "tasks_stats_period"
        private const val KEY_TASKS_FILTER = DeviceKeys.TASKS_FILTER
        private const val KEY_TIME_FILTER = DeviceKeys.TIME_FILTER
        private const val KEY_TASKS_GROUP = "tasks_group"
        private const val KEY_TIME_GROUP = "time_group"
        private const val KEY_ROUTINES_FILTER = DeviceKeys.ROUTINES_FILTER
        private const val KEY_ROUTINES_GROUP = "routines_group"
        private const val KEY_ROUTINES_PERIOD = "routines_period"
        private const val KEY_TASKS_STATS_FILTER = DeviceKeys.TASKS_STATS_FILTER
        private const val KEY_TIME_STATS_FILTER = DeviceKeys.TIME_STATS_FILTER
        private const val KEY_ROUTINES_STATS_FILTER = DeviceKeys.ROUTINES_STATS_FILTER
        private const val KEY_ROUTINES_SCOPE = "routines_scope"
        const val KEY_SIDE = "side_list"
        const val KEY_LIST_TASKS = "list_tasks"
        const val KEY_LIST_ROUTINES = "list_routines"
        const val KEY_SHEET_OPEN = "sheet_open"
        private const val KEY_GRID_ZOOM = "grid_zoom"
        private const val KEY_TIME_COLLAPSED = DeviceKeys.TIME_COLLAPSED
        private const val KEY_TASKS_COLLAPSED = DeviceKeys.TASKS_COLLAPSED
        private const val KEY_ROUTINES_COLLAPSED = DeviceKeys.ROUTINES_COLLAPSED
        private const val KEY_TASKS_DATES = DeviceKeys.TASKS_DATES
        const val KEY_ANCHOR = "anchor"

        /** How long Maand rests on a month before it loads. */
        const val MONTH_REST_MS = 100L

        /** Debug builds' demo mode only: the day the app opens on instead of today (docs/testing.md). */
        const val KEY_OPEN_ON = "open_on"
        const val KEY_ONBOARDED = "onboarded"
        private const val KEY_OPDRACHT = DeviceKeys.OPDRACHT
        private const val KEY_LAST_PROJECT = DeviceKeys.LAST_PROJECT
        const val KEY_NOTIFY_ASKED = "notify_asked"
        private const val AHEAD_MAX_AGE_MS = 10 * 60_000L

        /** How often the app reads everything again while it is in front (push brings the rest). */
        const val POLL_MS = 5 * 60_000L

        /** Weeks loaded beyond what is shown when a swipe comes close to the edge of what is loaded. */
        private const val AHEAD_WEEKS = 2L
    }
}

/** What a calendar file or link opens on the screen. */
sealed interface CalendarOpen {
    /** New events, filled in: one opens the event form, several the list to add. */
    data class New(val events: List<ImportedEvent>) : CalendarOpen

    /** An existing Google Calendar event. */
    data class Event(val event: CalEvent) : CalendarOpen

    /** Google Calendar's page to subscribe to a webcal feed, opened in the browser. */
    data class Subscribe(val url: String) : CalendarOpen
}
