package to.wim.planner.data.repo

import to.wim.planner.data.model.ClickUpDetails
import to.wim.planner.data.model.NotionBlocks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.GoogleScope
import to.wim.planner.data.api.GoogleContactsClient
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.GtaskTimesClient
import to.wim.planner.data.api.PlacesClient
import to.wim.planner.data.api.GtaskTimesException
import to.wim.planner.data.api.CuUser
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.TogglClient
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AddResult
import to.wim.planner.data.auth.NotSignedInException
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SlotCalendar
import to.wim.planner.data.model.AccountGroups
import to.wim.planner.data.model.EventExtras
import to.wim.planner.data.model.EventReminders
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.data.model.People
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.Birthdays
import to.wim.planner.data.model.BlockMenu
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.Contacts
import to.wim.planner.data.model.ListEdits
import to.wim.planner.data.model.LoadedSpan
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.GTaskList
import to.wim.planner.data.model.GoogleTasks
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.EventEdits
import to.wim.planner.data.model.TaskEdits
import to.wim.planner.data.model.EventStyle
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.GttAccount
import to.wim.planner.data.model.GttCache
import to.wim.planner.data.model.GttEntry
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.GttIndex
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.GttState
import to.wim.planner.data.model.PlaceSearch
import to.wim.planner.data.model.WeatherSearch
import to.wim.planner.data.model.Places
import to.wim.planner.data.model.DateModel
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Facet
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.DeviceCalendar
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.DeviceCalendars
import to.wim.planner.data.model.WatchTarget
import to.wim.planner.data.model.Guests
import to.wim.planner.data.model.MeetingLink
import to.wim.planner.data.model.MeetingOrder
import to.wim.planner.data.model.MeetingNotes
import to.wim.planner.data.model.NoteChoice
import to.wim.planner.data.model.Membership
import to.wim.planner.data.model.MembershipRules
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxRequest
import to.wim.planner.data.model.OutboxWrite
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlanValues
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.PlanningDoc
import to.wim.planner.data.model.Recurrence
import to.wim.planner.data.model.RemoteTimer
import to.wim.planner.data.model.RemoteTimerEvent
import to.wim.planner.data.model.SeriesScope
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.SharedCalendars
import to.wim.planner.data.model.SlotSnap
import to.wim.planner.data.model.SlotDone
import to.wim.planner.data.model.SlotLine
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.StatusEvents
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.SyncMerge
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskSource
import to.wim.planner.data.model.TaskCompletion
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.ExtraDef
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.NotionProps
import to.wim.planner.data.model.KeepRest
import to.wim.planner.data.model.ExtraFields
import to.wim.planner.data.model.AllDayZone
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.UndoEdits
import to.wim.planner.data.model.TimeFields
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglChoice
import to.wim.planner.data.model.TogglClientRef
import to.wim.planner.data.model.TogglEdit
import to.wim.planner.data.model.TogglMe
import to.wim.planner.data.model.TogglProject
import to.wim.planner.data.model.TogglProjectsCache
import to.wim.planner.data.model.TogglRawEntry
import to.wim.planner.data.model.TogglTask
import to.wim.planner.data.model.TogglThrottle
import to.wim.planner.data.model.TogglWorkspace
import to.wim.planner.data.model.a
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.b
import to.wim.planner.data.model.o
import to.wim.planner.data.model.runSuspendCatching
import to.wim.planner.data.model.s
import to.wim.planner.data.model.toJson
import java.time.Instant
import java.time.ZoneId

/** Everything loaded from Google, Notion and ClickUp for the visible range. */
@Serializable
data class PlannerData(
    val calendars: List<CalendarInfo> = emptyList(),
    val events: List<CalEvent> = emptyList(),
    val rangeFrom: Long = 0,
    val rangeTo: Long = 0,
    /** The stretch [entries] and [togglRaw] are loaded for: Planning's further weeks bring events only, so [rangeFrom] to [rangeTo] can be longer. */
    val entriesFrom: Long = rangeFrom,
    val entriesTo: Long = rangeTo,
    val tasks: List<Task> = emptyList(),
    val entries: List<TimeEntry> = emptyList(),
    val schemas: Map<String, NotionSchema> = emptyMap(),
    val email: String? = null,
    /** The ClickUp user of each ClickUp account ("mine" and the account's time zone). */
    val clickupUsers: Map<String, CuUser> = emptyMap(),
    val updatedAt: Long? = null,
    /** The coming days, loaded apart from the app's range, for the widgets and the reminders. */
    val ahead: List<CalEvent> = emptyList(),
    val aheadAt: Long = 0,
    /** "Recent": the last 15 stopped entries over all time projects. */
    val recent: List<TimeEntry> = emptyList(),
    /** The running timer chosen with "Hier verdergaan" when several run (device-only, in the cache). */
    val activeTimerId: String? = null,
    /**
     * Toggl Track, kept apart from [entries] so the timers never see it: my entries as each Toggl
     * account gave them, per account the range and when Toggl was last asked ([togglStamps]) and
     * the projects of each workspace (read at most every 6 hours). The matching with Planner's
     * projects is done when shown ([PlannerState.toggl]).
     */
    val togglRaw: List<TogglRawEntry> = emptyList(),
    val togglStamps: Map<String, TogglStamp> = emptyMap(),
    val togglProjects: Map<Long, TogglProjectsCache> = emptyMap(),
    /** When a refresh last reached every service (the offline indicator's "Last updated at"). */
    val onlineAt: Long? = null,
    /** Google Tasks times as read last while connected, so the next start has Google's times at once. */
    val gtt: GttCache? = null,
    /** The time zone the all-day events were placed in ([AllDayZone]); null in a copy from before. */
    val zone: String? = null,
    /**
     * The option lists that loaded last (opdrachten, people, related pages) by key, used when there
     * is no connection, so a timer can be stopped offline (Windows: `planner.options`).
     */
    val options: Map<String, List<Pair<String, String>>> = emptyMap(),
) {
    /** The app's events plus the coming days outside its range (widgets, reminders). */
    val eventsAhead: List<CalEvent> get() = Agenda.withAhead(events, rangeFrom, rangeTo, ahead)

    /**
     * This data with event [key] gone and [put] (its new version, or a new event) there instead, in
     * the app's events and in the coming days outside them ([ahead]) alike.
     */
    fun withEvent(key: String, put: CalEvent?): PlannerData = copy(
        events = events.filter { it.key != key } + listOfNotNull(put),
        ahead = ahead.filter { it.key != key } + listOfNotNull(put),
    )

    /** The timer this device shows (notification, timer bar, widgets): the chosen one, else the newest running. */
    val running: TimeEntry? get() = TimeTracking.current(entries, activeTimerId)

    /**
     * This data with every list and map that equals [old]'s replaced by [old]'s own instance, so
     * whatever was worked out from it can see in one step that nothing changed.
     */
    fun reusing(old: PlannerData): PlannerData {
        fun <T> same(a: T, b: T): T = if (a == b) b else a
        return copy(
            calendars = same(calendars, old.calendars),
            events = same(events, old.events),
            tasks = same(tasks, old.tasks),
            entries = same(entries, old.entries),
            schemas = same(schemas, old.schemas),
            clickupUsers = same(clickupUsers, old.clickupUsers),
            ahead = same(ahead, old.ahead),
            recent = same(recent, old.recent),
            togglRaw = same(togglRaw, old.togglRaw),
            togglStamps = same(togglStamps, old.togglStamps),
            togglProjects = same(togglProjects, old.togglProjects),
            options = same(options, old.options),
        )
    }
}

/** When a Toggl account was last asked for its entries ([at], 0 = never) and for which range. */
@Serializable
data class TogglStamp(val at: Long = 0, val from: Long = 0, val to: Long = 0)

/** The Tijd tab's entries of its period and what could not be loaded (per "time:<project>" / "toggl:<project>"). */
data class PeriodLoad(val entries: List<TimeEntry>, val errors: Map<String, LoadError>)

/** What connecting Toggl Track with an API key came to. */
sealed interface TogglConnect {
    data object Connected : TogglConnect

    /** Toggl refuses this key (401/403). */
    data object Refused : TogglConnect

    /** The Planner server did not keep it (needs the Google sign-in, or 10 accounts already). */
    data object NotKept : TogglConnect

    data object RateLimited : TogglConnect

    data class Failed(val offline: Boolean) : TogglConnect
}

/**
 * The phone's own calendars (Android's Calendar Provider), read only. Empty when the user has
 * not turned them on or has not allowed Planner to read them.
 */
interface DeviceCalendarSource {
    suspend fun calendars(): List<DeviceCalendar>

    /** Event instances of [calendar] in [from, to), as events of [asCalendarId]. */
    suspend fun events(calendar: DeviceCalendar, asCalendarId: String, from: Long, to: Long, zone: ZoneId): List<CalEvent>
}

/** What the screens observe: the data plus per-source errors and loading flags. */
data class PlannerState(
    val data: PlannerData = PlannerData(),
    val membership: Membership = Membership(emptyMap(), emptyMap(), emptyList(), emptyMap(), emptyList()),
    val errors: Map<String, LoadError> = emptyMap(),
    val loading: Boolean = false,
    /** True until the first load (or the cache) has data. */
    val initial: Boolean = true,
    val syncError: LoadError? = null,
    /** "Recent" could not be loaded (the list keeps what it had). */
    val recentError: Boolean = false,
    /** Toggl Track entries of the Planner projects that use it: not part of the timers ([PlannerData.entries]). */
    val toggl: List<TimeEntry> = emptyList(),
    /** The parts of the first load that came in so far, for the setup screen ([to.wim.planner.data.model.FirstRun]). */
    val loadedParts: Set<LoadPart> = emptySet(),
)

/** A part of a load ([PlannerState.loadedParts]): the calendar's events, the tasks, Notion's and Toggl's time. */
enum class LoadPart { CALENDAR, TASKS, TIME, TOGGL }

/**
 * The one place that reads and writes Google Calendar, Notion, ClickUp and the synced documents.
 * Writes are optimistic: the screen changes at once, and a failed write is undone and reported
 * (spec: never lose a user edit silently).
 */
class PlannerRepository(
    private val accounts: Accounts,
    private val google: GoogleCalendarClient,
    private val notion: NotionClient,
    private val clickup: ClickUpClient,
    private val gtasks: GoogleTasksClient,
    private val toggl: TogglClient,
    private val settingsSync: DocSyncer,
    private val planningSync: DocSyncer,
    private val cache: CacheFile?,
    private val scope: CoroutineScope,
    private val device: DeviceCalendarSource? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** The translated "Bezet" for events of a calendar that shares only free/busy. */
    private val busyTitle: () -> String = { "" },
    /** The translated "Verjaardagen", the name of Google's birthdays calendar. */
    private val birthdaysName: () -> String = { "" },
    /** Writes made offline, sent again before every refresh (data/model/Outbox.kt). */
    private val outbox: Outbox? = null,
    /** Demo mode (debug builds, emulator tests): loads come from here instead of the network. */
    private val demo: DemoServer? = null,
    /** Google Contacts for the guest field (read only). */
    private val contactsClient: GoogleContactsClient? = null,
    /** Google Tasks times through the Planner server (null: not used, as in demo mode). */
    private val gtaskTimesClient: GtaskTimesClient? = null,
    /** Google Maps places for an event's location through the Planner server (null: none, as in demo mode). */
    private val placesClient: PlacesClient? = null,
) {
    /** Place suggestions for an event's location (data/model/Places.kt); null when not used. */
    val places: PlaceSearch? = placesClient?.let { client ->
        PlaceSearch(
            call = client::post,
            where = ::placesLocale,
        )
    }

    /** The weather of an opened item (data/model/Weather.kt); null when not used. */
    val weather: WeatherSearch? = placesClient?.let { client -> WeatherSearch(call = client::post, where = ::placesLocale) }

    private fun placesLocale() = Places.locale(AppLanguage.resolve(_settings.value.lang, java.util.Locale.getDefault()), java.util.Locale.getDefault().toLanguageTag())

    private val _settings = MutableStateFlow(PlannerSettings())
    val settings: StateFlow<PlannerSettings> = _settings.asStateFlow()

    private val _planning = MutableStateFlow(PlanningDoc())
    val planning: StateFlow<PlanningDoc> = _planning.asStateFlow()

    private val _state = MutableStateFlow(PlannerState())
    val state: StateFlow<PlannerState> = _state.asStateFlow()

    // Google Tasks times (data/model/GtaskTimes.kt): what the server said, null until read; Google's
    // tasks indexed for matching, and when they were read. The last connected answer is also kept in
    // the data cache ([PlannerData.gtt]) and restored on start, without counting as a read.
    private val _gtaskTimes = MutableStateFlow<GttState?>(null)
    val gtaskTimes: StateFlow<GttState?> = _gtaskTimes.asStateFlow()
    @Volatile private var gttIndex: GttIndex? = null
    @Volatile private var gttAt = 0L

    /** Tasks Google's times didn't know, and how often they were read again for it ([GtaskTimes.askAgain]). */
    private val gttAsked = java.util.concurrent.ConcurrentHashMap<String, Int>()

    // Google Contacts as guest suggestions, every Google account together. Memory only (never in
    // the cache file); see loadContacts.
    private val _contacts = MutableStateFlow(Contacts.State())
    val contacts: StateFlow<Contacts.State> = _contacts.asStateFlow()
    private val contactsLock = Mutex()
    private var contactsKey: String? = null
    private var contactsAt = 0L

    /**
     * Loads the Google Contacts of every Google account for the guest field, at most every half
     * hour, sooner after the Google accounts changed or while the main sign-in lacks the scopes.
     */
    suspend fun loadContacts() {
        val client = contactsClient ?: return
        if (demo != null) return
        val accts = listOf(Accounts.MAIN) + accounts.connected(Service.GOOGLE).filter { it != Accounts.MAIN }
        if (!accounts.isConnected(Service.GOOGLE)) return
        if (!contactsLock.tryLock()) return
        try {
            val key = accts.joinToString(",")
            val now = clock()
            if (key == contactsKey && !_contacts.value.reauth && now - contactsAt < Contacts.TTL_MS) return
            val session = sessions
            val results = coroutineScope { accts.map { acct -> async { acct to runCatching { client.account(acct).load() }.getOrDefault(Contacts.State()) } }.awaitAll() }
            if (session != sessions) return
            contactsKey = key
            contactsAt = now
            _contacts.value = Contacts.State(
                list = Contacts.merge(*results.map { it.second.list }.toTypedArray()),
                reauth = results.any { (acct, r) -> acct == Accounts.MAIN && r.reauth },
            )
        } finally {
            contactsLock.unlock()
        }
    }

    // The year of birth of each birthday's contact, per Google account ([Birthdays]). Memory only.
    private val birthYears = java.util.concurrent.ConcurrentHashMap<String, Pair<Int?, Long>>()

    /**
     * [events] of the birthdays calendar [calendarId] with the age in their title where the
     * contact's year of birth is known. A failed read leaves the titles as Google has them.
     */
    private suspend fun withBirthdayAges(calendarId: String, events: List<CalEvent>, calendars: List<CalendarInfo> = _state.value.data.calendars): List<CalEvent> {
        val client = contactsClient ?: return events
        if (!GoogleCalendarClient.isBirthdays(calendarId)) return events
        val acct = calendars.firstOrNull { it.id == calendarId }?.acct
        val keyOf = { c: String -> "${acct ?: Accounts.MAIN}|$c" }
        val contacts = events.mapNotNull { it.birthdayContact }.distinct()
        if (contacts.isEmpty()) return events
        val now = clock()
        val missing = contacts.filter { c -> birthYears[keyOf(c)]?.let { now - it.second > Birthdays.YEARS_TTL_MS } ?: true }
        if (missing.isNotEmpty()) {
            runCatching { client.account(acct).birthYears(missing) }.getOrNull()?.forEach { (c, y) -> birthYears[keyOf(c)] = y to now }
        }
        val years = contacts.mapNotNull { c -> birthYears[keyOf(c)]?.let { c to it.first } }.toMap()
        return Birthdays.withAges(events, years, zone())
    }

    private val _notices = MutableSharedFlow<Notice>(extraBufferCapacity = 16)
    val notices: SharedFlow<Notice> = _notices.asSharedFlow()

    private val loadMutex = Mutex()
    /** The events of a stretch load beside a refresh, which also waits for the tasks and the time ([loadStretch]). */
    private val stretchMutex = Mutex()
    /** Which stretches of events were read when, newest last ([loadStretch]); [staleEvents] forgets them. */
    private val eventReads = java.util.concurrent.ConcurrentLinkedDeque<Triple<Long, Long, Long>>()
    /** Counts the sign-outs ([clear]): a sync that began before one does not bring its documents back. */
    @Volatile private var sessions = 0
    private var settingsJob: Job? = null
    private var planningJob: Job? = null
    /** Where each task was last moved along to with its slot or meeting this session: not twice to the same time in a row (no loops). */
    private val followed = HashMap<String, Pair<Long, Long>>()
    /** Writes under way: a load that finishes meanwhile must not overwrite their optimistic state. */
    private var writes = 0
    /** A load finished while something was being written and was not shown: it is done again after the write ([wrote]). */
    private var missedLoad = false
    /** Event changes made here, applied again to a load that was under way when they were made. */
    private val eventEdits = EventEdits()
    private val taskEdits = TaskEdits()
    /** Counts the sign-outs: a save that was still running then has nothing to keep for the next account. */
    @Volatile private var signOuts = 0
    /** The same for the time entries: Notion's and Toggl's. */
    private val entryEdits = ListEdits<TimeEntry>(merge = TimeTracking::overOld) { it.id }
    private val togglEdits = ListEdits<TogglRawEntry> { "${it.acct}:${it.id}" }
    /** Timers started or stopped here, against Notion's query lag (TimeTracking.reconcile). */
    private val recentlyStarted = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val recentlyStopped = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, TimeEntry>>()
    /** Options of extra fields (people, related pages), fetched at most once per 5 minutes. */
    private val optionCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Pair<String, String>>>>()

    /** True when the last call to Google, Notion, ClickUp or the Planner server got no answer. */
    val offline: StateFlow<Boolean> = outbox?.offline ?: MutableStateFlow(false).asStateFlow()

    /** Also told when an item made offline got its real id: the routines keep their own log. */
    var onRemap: (temp: String, real: String) -> Unit = { _, _ -> }

    /** Changes made offline that wait to be sent. */
    val waiting: StateFlow<Int> = outbox?.waiting ?: MutableStateFlow(0).asStateFlow()

    init {
        outbox?.let { ob ->
            ob.current = ::currentOf
            ob.seen = ::seenOf
            ob.label = ::labelOf
            ob.onRemap = { temp, real, service, _ ->
                remap(temp, real, service)
                onRemap(temp, real)
            }
            ob.accountExists = ::accountExists
            ob.accountWho = { service, acct -> if (service == "clickup") labelOf(Service.CLICKUP, acct) else null }
            // Back online (any answer after none): send what waits at once.
            scope.launch {
                var was = ob.offline.value
                ob.offline.collect { off ->
                    if (was && !off && ob.count() > 0) flushOutbox()
                    was = off
                }
            }
        }
    }

    // ---------------------------------------------------------------- offline changes

    /** The server listed this account's Notion and ClickUp sign-ins in this run ([Accounts.syncServer]). */
    @Volatile private var linkedKnown = false

    /** Sends the changes made offline and tells what came of them (snackbars). */
    suspend fun flushOutbox() {
        val ob = outbox ?: return
        if (ob.count() == 0) return
        // The sign-ins could not be read at this start and the server hasn't listed them since: a
        // Notion or ClickUp account that seems gone may only be unknown, and its changes must wait.
        if (accounts.signInsLost && !linkedKnown) return
        val r = try {
            ob.flush()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        // Sent in the background without a screen: what was lost is told the next time the app opens ([untold]).
        if (_notices.subscriptionCount.value == 0) ob.keepUntold(r)
        if (r.sent > 0) _notices.emit(Notice.OfflineSent(r.sent))
        r.conflicts.forEach { _notices.emit(Notice.OfflineConflict(it.label)) }
        r.gone.forEach { _notices.emit(Notice.OfflineGone(it.label)) }
        r.failed.forEach { _notices.emit(Notice.OfflineRefused(it.label, it.error)) }
        if (r.failed.isNotEmpty() || r.gone.isNotEmpty()) {
            // A task made here that no service took: the loads don't add it any more.
            val queued = listOf("notion", "clickup", "gtasks").flatMap { ob.targets(it).keys }
            taskEdits.forgetIf { id -> Outbox.TEMP in id && queued.none { it in id } }
        }
    }

    /** The offline changes that were lost while no screen was open, once. */
    fun untold(): List<Notice> = outbox?.takeUntold().orEmpty().map {
        when (it.kind) {
            "conflict" -> Notice.OfflineConflict(it.label)
            "gone" -> Notice.OfflineGone(it.label)
            else -> Notice.OfflineRefused(it.label, it.error)
        }
    }

    /** Whether the account a queued write was made with ([acct], null = the default one) is still on this phone, connected or expired. */
    private fun accountExists(service: String, acct: String?, who: String?): Boolean {
        val s = when (service) {
            "google", "gtasks" -> Service.GOOGLE
            "notion" -> Service.NOTION
            "clickup" -> Service.CLICKUP
            else -> return true
        }
        // [who]: the person it was made as. Another one can have got the same id since.
        return accounts.accounts(s).any { it.acct == (acct ?: Accounts.defaultAcct(s)) && (who == null || it.label == null || it.label == who) }
    }

    private fun labelOf(service: Service, acct: String?): String? =
        accounts.accounts(service).firstOrNull { it.acct == (acct ?: Accounts.defaultAcct(service)) }?.label

    /** Events that already show a change that is still being sent, as they were before it. */
    private val beforeEdit = java.util.concurrent.ConcurrentHashMap<String, CalEvent>()

    /** What the service said about a task or time entry when it was last read, before any change made here. */
    private fun seenOf(service: String, d: OutboxWrite): JsonObject? {
        val id = d.target ?: return null
        val data = _state.value.data
        return when (service) {
            "gtasks" -> data.tasks.firstOrNull { it.kind == SourceKind.GTASKS && it.rawId == id }?.seen
            "clickup" -> data.tasks.firstOrNull { it.kind == SourceKind.CLICKUP && it.rawId == id }?.seen
            "notion" -> (Slots.notionId(id) ?: id).let { page ->
                data.tasks.firstOrNull { it.kind == SourceKind.NOTION && it.id == page }?.seen
                    ?: (data.entries + data.recent).firstOrNull { it.id == page }?.seen
            }
            else -> null
        }
    }

    /** A Google event as this phone has it, raw, for the answer to a change made offline. */
    private fun currentOf(service: String, d: OutboxWrite): JsonObject? {
        if (service != "google") return null
        val cal = Outbox.calendarOf(d)
        beforeEdit.entries.firstOrNull { (k, e) -> e.id == d.target && (cal == null || e.calendarId == cal) && k == e.key }?.let { return GoogleCalendarClient.rawEvent(it.value, zone()) }
        val ev = _state.value.data.eventsAhead.firstOrNull { it.id == d.target && (cal == null || it.calendarId == cal) } ?: return null
        return GoogleCalendarClient.rawEvent(ev, zone())
    }

    /** The name of the item a queued write is for (event title, task title, time entry description). */
    private fun labelOf(service: String, req: OutboxRequest, d: OutboxWrite): String {
        val data = _state.value.data
        val body = req.body as? JsonObject
        val id = d.target
        val name = when (service) {
            "google" -> data.eventsAhead.firstOrNull { it.id == id }?.title ?: body.s("summary")
            "gtasks" -> data.tasks.firstOrNull { it.kind == SourceKind.GTASKS && it.rawId == id }?.title ?: body.s("title")
            "clickup" -> data.tasks.firstOrNull { it.kind == SourceKind.CLICKUP && it.rawId == id }?.title ?: body.s("name")
            "notion" -> {
                val page = id?.let { Slots.notionId(it) ?: it }
                data.tasks.firstOrNull { it.kind == SourceKind.NOTION && it.id == page }?.title
                    ?: data.entries.firstOrNull { it.id == page }?.description
                    ?: Outbox.notionTitle(body)
            }
            else -> null
        }
        return name.orEmpty()
    }

    /** An item made offline got its real id: it replaces the temporary one everywhere in the app's data. */
    private fun remap(temp: String, real: String, service: String) {
        val id = if (service == "notion") Slots.notionId(real) ?: real else real
        val was = _state.value.data.tasks.map { it.id }.filterTo(HashSet()) { temp in it }
        val names = was.mapTo(HashSet()) { it.replace(temp, id) }
        _state.update { st ->
            val text = PlannerJson.encodeToString(PlannerData.serializer(), st.data)
            if (!Outbox.names(text, temp)) return@update st
            val d = PlannerJson.decodeFromString(PlannerData.serializer(), Outbox.replaceId(text, temp, id))
            st.copy(data = d, membership = membershipOf(d))
        }
        // A task made offline exists at its service from now: the loads that can't list it yet keep it.
        taskEdits.forget(was)
        _state.value.data.tasks.filter { it.id in names }.forEach { taskEdits.record(clock(), it.id, it, made = true) }
        updatePlanning { doc ->
            val text = PlanningDoc.encode(doc).toString()
            if (!Outbox.names(text, temp)) doc else PlanningDoc.decode(PlannerJson.parseToJsonElement(Outbox.replaceId(text, temp, id)) as JsonObject)
        }
        recentlyStarted.remove(temp)
        recentlyStopped.remove(temp)
        // A time entry too: Notion knows it from this moment on, not from when it was made here offline.
        _state.value.data.entries.firstOrNull { it.id == id }?.let { e ->
            val at = clock()
            if (e.running) recentlyStarted[id] = at else recentlyStopped[id] = at to e
            entryEdits.sent(at, temp, e, until = at + TimeTracking.RECENT_MS)
        }
        recompute()
        scope.launch { saveCache() }
    }

    /** Events, tasks and time entries just loaded, with the ones that have a queued write as this phone has them. */
    private fun keepQueued(events: List<CalEvent>, tasks: List<Task>, entries: List<TimeEntry>): Triple<List<CalEvent>, List<Task>, List<TimeEntry>> {
        val ob = outbox ?: return Triple(events, tasks, entries)
        if (ob.count() == 0) return Triple(events, tasks, entries)
        val local = _state.value.data
        val notionTargets = ob.targets("notion").mapKeys { (k, _) -> Slots.notionId(k) ?: k }
        val ev = Outbox.keepLocal(events, local.events, ob.eventTargets()) { if (it.onDevice) null else it.key }
        var t = Outbox.keepLocal(tasks, local.tasks, notionTargets) { if (it.kind == SourceKind.NOTION) it.id else null }
        t = Outbox.keepLocal(t, local.tasks, ob.targets("clickup")) { if (it.kind == SourceKind.CLICKUP) it.rawId else null }
        t = Outbox.keepLocal(t, local.tasks, ob.targets("gtasks")) { if (it.kind == SourceKind.GTASKS) it.rawId else null }
        val en = Outbox.keepLocal(entries, local.entries, notionTargets) { it.id }
        return Triple(ev, t, en)
    }

    // ---------------------------------------------------------------- start, cache, sync

    suspend fun start() {
        _settings.value = SettingsCodec.decode(settingsSync.current())
        _planning.value = PlanningDoc.decode(planningSync.current())
        cache?.read()?.let { text ->
            withContext(Dispatchers.Default) { runCatching { PlannerJson.decodeFromString(PlannerData.serializer(), text) }.getOrNull() }?.let { d ->
                // A copy saved in another time zone: all-day events back on their own dates.
                setData(placedIn(d, zone()), initial = false)
                // Google's times as read last: the first frames show Google tasks with their time;
                // gttAt stays 0, so the first refresh reads them again.
                d.gtt?.let { c -> setGtaskTimes(GttState(connected = true, email = c.email, tasks = c.tasks, accounts = c.accounts.ifEmpty { listOfNotNull(c.email) }.map { GttAccount(it) })) }
            }
        }
        if (cache == null) return
        // Every change here reaches the offline copy a moment later, not only the next load's: when Android
        // stops the app in between, a timer just started is still known to its notification's Stop and a
        // waiting write is still built on (audit 2026-12-22, round 18).
        savedData = _state.value.data
        scope.launch {
            _state.map { it.data }.distinctUntilChanged { a, b -> a === b }.collectLatest {
                delay(SAVE_AFTER_MS)
                withContext(NonCancellable) { saveCache() }
            }
        }
    }

    /**
     * Pulls both synced documents and the Notion and ClickUp sign-ins this Google account has on
     * the server (on start, after the Google sign-in, on resume and every 60 s).
     */
    suspend fun syncDocs() {
        if (!accounts.isConnected(Service.GOOGLE)) return
        val session = sessions
        if (runSuspendCatching { accounts.syncServer() }.getOrNull() == true) linkedKnown = true
        try {
            // A change made here while the sync ran stays on screen: its own sync follows (updateSettings).
            val settingsWas = _settings.value
            val settingsDoc = settingsSync.sync()
            if (session == sessions) _settings.compareAndSet(settingsWas, SettingsCodec.decode(settingsDoc))
            val planningWas = _planning.value
            val planningDoc = planningSync.sync()
            if (session == sessions) _planning.compareAndSet(planningWas, PlanningDoc.decode(planningDoc))
            _state.update { it.copy(syncError = null) }
            recompute()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(syncError = errorOf(e, Service.GOOGLE, SYNC_LABEL)) }
        }
    }

    fun updateSettings(transform: (PlannerSettings) -> PlannerSettings) {
        val was = _settings.value
        val next = transform(was)
        if (next == was) return
        _settings.value = next
        recompute()
        settingsJob?.cancel()
        // Started at once and never cut off: a quicker next change cancels only the wait and the sync,
        // so every change reaches the stored copy, in order.
        settingsJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) { settingsSync.update(SettingsCodec.encode(next), from = SettingsCodec.encode(was)) }
            delay(DEBOUNCE_MS)
            runCatching { settingsSync.sync() }.onSuccess { _settings.value = SettingsCodec.decode(it) }
                .onFailure { e -> if (e !is kotlinx.coroutines.CancellationException) _state.update { it.copy(syncError = errorOf(e, Service.GOOGLE, SYNC_LABEL)) } }
        }
    }

    /** Replaces the settings with an exported file (Importeren), of this app or the PC ([exportSettings]). Null: refused and said, a timer runs. */
    fun importSettings(json: String): Boolean? {
        val file = runCatching { PlannerJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return false
        val doc = (if (file.s("planner") == "settings") file.o("data") else file) ?: return false
        if (doc["v"].let { it != null && it != JsonPrimitive(1) }) return false
        if (doc.o("hours") == null && doc["projects"] == null) return false
        val next = SettingsCodec.decode(doc)
        if (strandsTimer(next.projects)) {
            _notices.tryEmit(Notice.TimerProjectRuns)
            return null
        }
        updateSettings { next }
        return true
    }

    /** Whether the projects [after] leave a running timer behind that can still be stopped now ([TimeTracking.losesTimer]). */
    fun strandsTimer(after: List<Project>): Boolean {
        val st = _state.value
        val before = _settings.value.projects
        // Without its account Planner can't stop it anyway.
        val entries = (st.data.entries + st.toggl).filter { e ->
            val p = before.firstOrNull { it.id == e.projectId }
            if (e.readOnly) accounts.isConnected(Service.TOGGL, p?.toggl?.acct) else accounts.isConnected(Service.NOTION, p?.time?.acct)
        }
        return TimeTracking.losesTimer(before, after, entries)
    }

    /** The settings as a file, in the form of the PC (lib/settings.js exportSettings). */
    fun exportSettings(): String = JsonObject(mapOf("planner" to JsonPrimitive("settings"), "exportedAt" to JsonPrimitive(java.time.Instant.ofEpochMilli(clock()).toString()), "data" to SettingsCodec.encode(_settings.value))).toString()

    /** How many of the two synced documents hold changes the server doesn't have yet. */
    suspend fun unsentDocs(): Int = listOf(settingsSync, planningSync).count { it.dirty() }

    private fun updatePlanning(transform: (PlanningDoc) -> PlanningDoc) {
        // Signed out: what an action was still doing for that account is not the next one's planning.
        if (demo == null && accounts.status(Service.GOOGLE, Accounts.MAIN) == AccountStatus.DISCONNECTED) return
        val was = _planning.value
        val next = transform(was)
        if (next == was) return
        _planning.value = next
        planningJob?.cancel()
        // Started at once and never cut off: a quicker next change cancels only the wait and the sync,
        // so every change reaches the stored copy, in order.
        planningJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) { planningSync.update(PlanningDoc.encode(next), from = PlanningDoc.encode(was)) }
            delay(DEBOUNCE_MS)
            runCatching { planningSync.sync() }.onSuccess { _planning.value = PlanningDoc.decode(it) }
                .onFailure { e -> if (e !is kotlinx.coroutines.CancellationException) _state.update { it.copy(syncError = errorOf(e, Service.GOOGLE, SYNC_LABEL)) } }
        }
    }

    // ---------------------------------------------------------------- loading

    /** The stretch the last [refresh] asked for (the rest of what is loaded was kept from before). */
    @Volatile private var lastWindow: Pair<Long, Long>? = null

    /** Whether that load kept everything from before (Planning): one that repeats it does too. */
    @Volatile private var lastKeepAll = false

    /**
     * Loads calendars, events of [from, to), tasks and time entries; each source fails on its own.
     * [manual] (pull to refresh) loads Toggl at once instead of waiting for its 5 minutes.
     * [keepRest]: what was loaded before next to [from, to) stays (see [LoadedSpan]), all of it with [keepAll]
     * (Planning's long list); false keeps only the new load.
     */
    suspend fun refresh(from: Long, to: Long, manual: Boolean = false, keepRest: Boolean = true, keepAll: Boolean = false) = loadMutex.withLock {
        val most = if (keepAll) Long.MAX_VALUE else LoadedSpan.EVENT_DAYS * Dates.DAY
        if (demo != null) {
            lastKeepAll = keepAll
            return@withLock demoRefresh(demo, from, to, keepRest, most)
        }
        if (!accounts.isConnected(Service.GOOGLE)) return@withLock
        // A sign-out while this load runs: what it read belongs to the account that left.
        val session = sessions
        lastWindow = from to to
        lastKeepAll = keepAll
        // Other calendars, or Vernieuwen: nothing read before counts as read just now.
        if (!keepRest) staleEvents()
        val editSeq = eventEdits.seq
        val startedAt = clock()
        // The setup screen follows the first load part by part; later loads leave the parts alone.
        _state.update { it.copy(loading = true, loadedParts = if (it.initial) emptySet() else it.loadedParts) }
        val loaded = { part: LoadPart -> _state.update { it.copy(loadedParts = it.loadedParts + part) } }
        // Changes made offline first, so what is loaded has them.
        flushOutbox()
        val errors = HashMap<String, LoadError>()
        val z = zone()
        // What stays from before (outside this range) placed in the same zone as what is loaded.
        val old = placedIn(_state.value.data, z)
        val (calendars, phone) = loadCalendars(old, errors)
        val email = calendars.firstOrNull { it.primary && it.acct == Accounts.MAIN }?.id ?: old.email
        // Not after a sign-out: the address is the old account's, the sign-in may be the next one's.
        if (session == sessions && email != null) {
            accounts.setLabel(Service.GOOGLE, email)
            // From now on a restored copy of these documents is known to be this account's ([DocSyncer.claim]).
            if ("calendars" !in errors) DocSyncer.ownerOf(email)?.let { who ->
                settingsSync.own(who)
                planningSync.own(who)
            }
        }

        val s = _settings.value
        val (timeFrom, timeTo) = timeWindow(from, to)
        coroutineScope {
            // Google's real times first (at most every 5 minutes), so a Google task never shows without its time first.
            val since = clock()
            val gttReady = if (s.projects.any { p -> p.sources.any { it is GoogleTasksSource } }) async { runSuspendCatching { loadGtaskTimes(force = manual) } } else null
            val evJob = async { loadEvents(calendars, phone, s, from, to, old, errors).also { loaded(LoadPart.CALENDAR) } }
            val taskJob = async { loadTasks(s, old, errors, gttReady, since).also { loaded(LoadPart.TASKS) } }
            val timeJob = async { loadEntries(s, timeFrom, timeTo, old, errors).also { loaded(LoadPart.TIME) } }
            val recentJob = async { loadRecentEntries(s, old.recent) }
            val togglJob = async { loadToggl(s, timeFrom, timeTo, old, errors, manual).also { loaded(LoadPart.TOGGL) } }
            val (events, tasks, entries) = keepQueued(evJob.await(), taskJob.await().tasks, timeJob.await().first)
            val (_, schemas, cuUsers) = taskJob.await()
            // What was loaded before stays next to the new stretch (LoadedSpan), up to a year.
            val time = mergeTime(old, entries, timeFrom, timeTo, keepRest)
            val (_, timeSchemas) = timeJob.await()
            // A load that covers the coming days also renews them for the widgets.
            val (aFrom, aTo) = aheadWindow()
            val covers = from <= aFrom && to >= aTo
            val (recent, recentFailed) = recentJob.await()
            val togglLoad = togglJob.await()
            val togglRaw = mergeToggl(old, togglLoad, timeFrom, timeTo, time.entriesFrom to time.entriesTo)
            val data = PlannerData(
                calendars = calendars,
                entriesFrom = time.entriesFrom,
                entriesTo = time.entriesTo,
                tasks = tasks,
                entries = time.entries,
                schemas = schemas + timeSchemas,
                email = email,
                clickupUsers = cuUsers,
                updatedAt = clock(),
                ahead = if (covers) events.filter { it.end > aFrom && it.start < aTo } else old.ahead,
                aheadAt = if (covers) clock() else old.aheadAt,
                recent = recent,
                activeTimerId = old.activeTimerId,
                togglRaw = togglRaw,
                togglStamps = togglLoad.stamps,
                togglProjects = togglLoad.projects,
                onlineAt = if (errors.values.none { it.offline }) clock() else old.onlineAt,
                gtt = _state.value.data.gtt,
                options = _state.value.data.options,
                zone = z.id,
            )
            if (session == sessions) {
                // Weeks that were scrolled to while this ran ([loadStretch]) stay too.
                val shown = { withEdits(withEvents(data, placedIn(_state.value.data, z), old, events, from, to, keepRest, most), editSeq, startedAt) }
                if (writes == 0) {
                    setLoaded(shown(), shown)
                    if (errors.keys.none { it.startsWith("cal:") }) readEvents(from, to, startedAt)
                } else {
                    missedLoad = true
                }
                _state.update { it.copy(errors = errors, loading = false, recentError = recentFailed, loadedParts = LoadPart.entries.toSet()) }
                saveCache()
                // Plannings and deadlines Planner keeps for tasks that are done or gone and long past, only after every source loaded.
                if (errors.keys.none { it.startsWith("src:") }) {
                    val was = _planning.value
                    val ids = tasks.map { it.rawId }
                    val today = Dates.dayOf(clock(), z)
                    val plans = Planning.prunePlans(was.plans, ids, today)
                    val deadlines = Planning.pruneDeadlines(was.deadlines, ids, today)
                    if (plans !== was.plans || deadlines !== was.deadlines) updatePlanning { it.copy(plans = plans, deadlines = deadlines) }
                }
            }
        }
        if (session != sessions) return@withLock
        followMovedHosts(from, to)
    }

    /**
     * Only the events of what is missing of [from, to) beside the loaded stretch, for a calendar that
     * scrolls on: no tasks, time or calendars again, and no loading sign. Doesn't wait for a refresh.
     * [renew]: asks for all of it when it was last read longer ago than that. [keepAll]: nothing loaded
     * is let go of (Planning's long list). False when it can't now.
     */
    suspend fun loadStretch(from: Long, to: Long, renew: Long? = null, keepAll: Boolean = true): Boolean = stretchMutex.withLock {
        val z = zone()
        val old = placedIn(_state.value.data, z)
        // Without the calendars nothing can be asked: a refresh reads them first.
        if (old.rangeTo <= old.rangeFrom || old.calendars.isEmpty()) return@withLock false
        val (start, end) = LoadedSpan.toLoad(old.rangeFrom, old.rangeTo, from, to)
            ?: (from to to).takeIf { renew != null && !readSince(from, to, clock() - renew) }
            ?: return@withLock true
        val session = sessions
        val editSeq = eventEdits.seq
        val startedAt = clock()
        var failed: Set<String> = emptySet()
        val events = if (demo != null) {
            delay(demo.loadMs)
            if (demo.offline) return@withLock false
            demo.load(start, end).first
        } else {
            if (!accounts.isConnected(Service.GOOGLE)) return@withLock false
            val phone = device?.let { d -> runCatching { d.calendars() }.getOrNull() }.orEmpty()
            val errors = java.util.concurrent.ConcurrentHashMap<String, LoadError>()
            val found = loadEvents(old.calendars, phone, _settings.value, start, end, old, errors)
            // Without network nothing came: the list ends here for now instead of showing empty weeks.
            if (errors.isNotEmpty() && errors.size >= old.calendars.count { !DeviceCalendars.isDevice(it.id) }) return@withLock false
            failed = errors.keys
            // One calendar that failed is told, as after a refresh: its weeks here are not simply empty.
            if (errors.isNotEmpty() && session == sessions) _state.update { it.copy(errors = it.errors + errors) }
            found
        }
        if (session != sessions || writes > 0) return@withLock false
        val most = if (keepAll) Long.MAX_VALUE else LoadedSpan.EVENT_DAYS * Dates.DAY
        val grown = {
            val now = placedIn(_state.value.data, z)
            val span = LoadedSpan.span(now.rangeFrom, now.rangeTo, start, end, most)
            val kept = keepQueued(events, now.tasks, now.entries).first
            withEdits(now.copy(events = LoadedSpan.merge(now.events, kept, start, end, span, { it.start }, { it.end }, { it.key }), rangeFrom = span.first, rangeTo = span.second), editSeq, startedAt)
        }
        setLoaded(grown(), grown)
        if (failed.isEmpty()) readEvents(start, end, startedAt)
        true
    }

    /** The tracked time of [first, end) next to what is loaded, for weeks that were scrolled to: only that, without a loading sign. */
    suspend fun loadTime(first: Long, end: Long) = loadMutex.withLock {
        if (demo != null || !accounts.isConnected(Service.GOOGLE)) return@withLock
        val session = sessions
        val old = _state.value.data
        // This week always comes along; for weeks too far from it only this week is kept, which is there already.
        val (from, to) = timeWindow(first, end)
        if (from >= old.entriesFrom && to <= old.entriesTo) return@withLock
        val startedAt = clock()
        val s = _settings.value
        val errors = java.util.concurrent.ConcurrentHashMap<String, LoadError>()
        val (entries, toggl) = coroutineScope {
            val notion = async { loadEntries(s, from, to, old, errors).first }
            val toggl = async { loadToggl(s, from, to, old, errors, manual = false) }
            keepQueued(emptyList(), emptyList(), notion.await()).third to toggl.await()
        }
        // A failed one is said by the next refresh; the weeks count as not loaded until then.
        if (session != sessions || writes > 0 || errors.isNotEmpty()) return@withLock
        val time = mergeTime(old, entries, from, to, keepRest = true)
        val togglRaw = mergeToggl(old, toggl, from, to, time.entriesFrom to time.entriesTo)
        val shown = {
            withEdits(
                _state.value.data.copy(
                    entries = time.entries, entriesFrom = time.entriesFrom, entriesTo = time.entriesTo,
                    togglRaw = togglRaw, togglStamps = toggl.stamps, togglProjects = toggl.projects,
                ),
                eventEdits.seq, startedAt,
            )
        }
        setLoaded(shown(), shown)
    }

    /** [data] of a refresh of [from, to) with its [events] laid over those shown [now]; [old]: what was shown when it began. */
    private fun withEvents(data: PlannerData, now: PlannerData, old: PlannerData, events: List<CalEvent>, from: Long, to: Long, keepRest: Boolean, most: Long): PlannerData {
        val scrolled = now.rangeFrom != old.rangeFrom || now.rangeTo != old.rangeTo
        val apart = now.rangeTo < from || now.rangeFrom > to
        // Scrolled far away meanwhile: these weeks are no longer the ones on screen.
        if (scrolled && apart) return data.copy(events = now.events, rangeFrom = now.rangeFrom, rangeTo = now.rangeTo)
        val span = when {
            scrolled -> LoadedSpan.span(now.rangeFrom, now.rangeTo, from, to, Long.MAX_VALUE)
            keepRest -> LoadedSpan.span(now.rangeFrom, now.rangeTo, from, to, most)
            else -> from to to
        }
        val known = data.calendars.mapTo(HashSet()) { it.id }
        val before = if (keepRest) now.events else now.events.filter { it.calendarId in known }
        return data.copy(events = LoadedSpan.merge(before, events, from, to, span, { it.start }, { it.end }, { it.key }), rangeFrom = span.first, rangeTo = span.second)
    }

    /** [old] with the time entries a load gave for [from, to). */
    private fun mergeTime(old: PlannerData, entries: List<TimeEntry>, from: Long, to: Long, keepRest: Boolean): PlannerData {
        val span = if (keepRest) LoadedSpan.span(old.entriesFrom, old.entriesTo, from, to) else from to to
        return old.copy(
            entries = LoadedSpan.merge(old.entries, entries, from, to, span, { it.start }, { it.start }, { it.id }, keep = { !it.running }),
            entriesFrom = span.first, entriesTo = span.second,
        )
    }

    /** The Toggl entries of [old] with what [load] gave for [from, to). */
    private fun mergeToggl(old: PlannerData, load: TogglLoad, from: Long, to: Long, span: Pair<Long, Long>): List<TogglRawEntry> = LoadedSpan.merge(
        old.togglRaw, load.raw, from - Dates.DAY, to + Dates.DAY, span, { it.start }, { it.start }, { "${it.acct}:${it.id}" },
        keep = { !it.running && it.acct in load.stamps },
        // Toggl runs one timer at a time: another one running means the one shown was stopped.
        always = { e -> e.running && e.acct in load.stamps && load.raw.none { it.running && it.acct == e.acct } },
    )

    private fun readEvents(from: Long, to: Long, at: Long) {
        eventReads += Triple(from, to, at)
        while (eventReads.size > READS_KEPT) eventReads.pollFirst()
    }

    /** Whether the events of [from, to) were read in one go at or after [since]. */
    private fun readSince(from: Long, to: Long, since: Long): Boolean = eventReads.any { (a, b, at) -> a <= from && b >= to && at >= since }

    /** Something changed elsewhere: loaded weeks still show at once, and are read again when they are scrolled to. */
    fun staleEvents() = eventReads.clear()

    /** [refresh] in demo mode: the same keeping of what was loaded and of queued writes, from [DemoServer]. */
    private suspend fun demoRefresh(server: DemoServer, from: Long, to: Long, keepRest: Boolean, most: Long) {
        lastWindow = from to to
        val editSeq = eventEdits.seq
        val startedAt = clock()
        val before = _state.value.data
        _state.update { it.copy(loading = true) }
        delay(server.loadMs)
        if (server.offline) {
            // As a real load without network: nothing changes, what was kept (the cache) stays.
            outbox?.answered(false)
            _state.update { it.copy(errors = mapOf("cal:demo" to LoadError(Service.GOOGLE, "Google Agenda", true, "demo: no network")), loading = false) }
            return
        }
        outbox?.answered(true)
        val old = _state.value.data
        val src = server.data
        val loaded = server.load(from, to)
        val (timeFrom, timeTo) = timeWindow(from, to)
        val (events, tasks, entries) = keepQueued(loaded.first, loaded.second, server.load(timeFrom, timeTo).third)
        val time = mergeTime(old, entries, timeFrom, timeTo, keepRest)
        val (aFrom, aTo) = aheadWindow()
        val data = old.copy(
            calendars = src.calendars,
            entriesFrom = time.entriesFrom,
            entriesTo = time.entriesTo,
            tasks = tasks,
            entries = time.entries,
            schemas = src.schemas,
            email = src.email,
            clickupUsers = src.clickupUsers,
            updatedAt = clock(),
            ahead = server.ahead(aFrom, aTo),
            aheadAt = clock(),
            recent = old.recent.ifEmpty { src.recent },
            onlineAt = clock(),
        )
        val shown = withEdits(withEvents(data, old, before, events, from, to, keepRest, most), editSeq, startedAt)
        if (writes == 0) {
            setData(shown, initial = false)
            readEvents(from, to, startedAt)
        } else {
            missedLoad = true
        }
        _state.update { it.copy(errors = emptyMap(), loading = false, recentError = false, loadedParts = LoadPart.entries.toSet()) }
        saveCache()
    }

    /** The Google calendars the app shows (and the projects' slot calendars), each with its account: what [CalendarWatcher] keeps a push channel on. */
    fun watchTargets(): List<WatchTarget> {
        val s = _settings.value
        return _state.value.data.calendars
            .filter { !DeviceCalendars.isDevice(it.id) && !it.birthdays }
            .map { WatchTarget(it.id, it.acct.takeIf { a -> a != Accounts.MAIN }) }
    }

    /** [data] from a load with the event changes made here since it started ([editSeq]) and the task changes it can't know about ([TaskEdits]). */
    private fun withEdits(data: PlannerData, editSeq: Long, startedAt: Long): PlannerData {
        val tasks = taskEdits.apply(data.tasks, startedAt, clock())
        val entries = entryEdits.apply(data.entries, startedAt, clock())
        // Stopped or saved meanwhile: also in Recent; deleted meanwhile: gone there too.
        val gone = data.entries.mapTo(HashSet()) { it.id } - entries.mapTo(HashSet()) { it.id }
        val recent = entryEdits.since(startedAt).let { since ->
            // Just stopped or saved: Notion's own list of recent ones may not have it yet.
            val just = since + entries.filter { e -> entryEdits.covers(e.id, startedAt) && since.none { it.id == e.id } }
            val listed = entryEdits.overOld(data.recent, startedAt)
            if (just.isEmpty() && gone.isEmpty()) listed
            else TimeTracking.mergeRecent(listOf(just.filter { !it.running }, listed.filter { r -> r.id !in gone && just.none { it.id == r.id } }))
        }
        val edits = eventEdits.since(editSeq)
        return data.copy(
            events = if (edits.isEmpty()) data.events else EventEdits.apply(data.events, edits),
            ahead = if (edits.isEmpty()) data.ahead else EventEdits.apply(data.ahead, edits),
            tasks = tasks,
            entries = entries,
            recent = recent,
            togglRaw = togglEdits.apply(data.togglRaw, startedAt, clock()),
            // "Hier verdergaan" or a timer started while this load ran.
            activeTimerId = _state.value.data.activeTimerId,
        )
    }

    /** The stretch time is loaded for with the events of [from, to): this week always comes along ([LoadedSpan.withNow]). */
    private fun timeWindow(from: Long, to: Long): Pair<Long, Long> {
        // A whole reload of the events ([reloadRange]) can span a year: the time stays with its own weeks.
        val now = _state.value.data
        if (to - from > LoadedSpan.MAX_DAYS * Dates.DAY && now.entriesTo > now.entriesFrom) return now.entriesFrom to now.entriesTo
        val z = zone()
        val week = Dates.weekStartOf(Dates.dayOf(clock(), z), _settings.value.weekStart)
        return LoadedSpan.withNow(from, to, Dates.startOfDay(week, z), Dates.startOfDay(week.plusDays(7), z))
    }

    /** Today and the next [AHEAD_DAYS] days: what the widgets and the reminders need. */
    fun aheadWindow(): Pair<Long, Long> {
        val z = zone()
        val today = Dates.dayOf(clock(), z)
        return Dates.startOfDay(today, z) to Dates.startOfDay(today.plusDays(AHEAD_DAYS), z)
    }

    /**
     * Loads the events of the coming days on their own (not the tasks or the app's range), when
     * they are older than [maxAgeMs]. The widgets then show the coming days whatever the app shows.
     */
    suspend fun refreshAhead(maxAgeMs: Long = 0) = loadMutex.withLock {
        if (demo != null) return@withLock
        if (!accounts.isConnected(Service.GOOGLE)) return@withLock
        val session = sessions
        flushOutbox()
        followZone()
        val old = _state.value.data
        if (maxAgeMs > 0 && clock() - old.aheadAt < maxAgeMs) return@withLock
        val editSeq = eventEdits.seq
        val (from, to) = aheadWindow()
        val errors = HashMap<String, LoadError>()
        val (calendars, phone) = loadCalendars(old, errors)
        val loaded = loadEvents(calendars, phone, _settings.value, from, to, old.copy(events = old.eventsAhead, rangeFrom = from, rangeTo = to), errors)
        val events = outbox?.takeIf { it.count() > 0 }?.let { ob ->
            Outbox.keepLocal(loaded, old.eventsAhead, ob.eventTargets()) { if (it.onDevice) null else it.key }
        } ?: loaded
        if (session != sessions) return@withLock
        val edits = eventEdits.since(editSeq)
        _state.update { st -> st.copy(data = st.data.copy(ahead = EventEdits.apply(events, edits), aheadAt = clock())) }
        saveCache()
    }

    /**
     * The calendars of every Google account (the main one first; a calendar belongs to the account
     * that owns it, else the first account that lists it) plus the phone calendars that Google does not already have (read only).
     */
    private suspend fun loadCalendars(old: PlannerData, errors: MutableMap<String, LoadError>): Pair<List<CalendarInfo>, List<DeviceCalendar>> = coroutineScope {
        val phone = device?.let { d -> runCatching { d.calendars() }.getOrNull() }.orEmpty()
        val accts = listOf(Accounts.MAIN) + accounts.connected(Service.GOOGLE).filter { it != Accounts.MAIN }
        val lists = accts.map { acct ->
            async {
                val key = if (acct == Accounts.MAIN) "calendars" else "calendars:$acct"
                acct to try {
                    google.account(acct).calendars().also { errors.remove(key) }
                } catch (e: Exception) {
                    val label = accounts.accounts(Service.GOOGLE).firstOrNull { it.acct == acct }?.label
                    errors[key] = errorOf(e, Service.GOOGLE, if (acct == Accounts.MAIN || label == null) "Google Agenda" else "Google Agenda: $label")
                    old.calendars.filter { !DeviceCalendars.isDevice(it.id) && it.acct == acct }
                }
            }
        }.awaitAll()
        val google = AccountGroups.mergeCalendars(lists).map { c -> if (c.birthdays) c.copy(name = birthdaysName().ifEmpty { c.name }) else c }
        (google + DeviceCalendars.extra(phone, google).map(DeviceCalendars::info)) to phone
    }

    /**
     * Gives a calendar a new colour. A Google calendar gets it in the account's calendar list, so
     * Google Calendar shows it too, and Planner's own override is dropped. Birthdays and phone
     * calendars have no colour at Google, so theirs stays a Planner setting.
     */
    suspend fun setCalendarColor(calendarId: String, color: String) {
        val info = _state.value.data.calendars.firstOrNull { it.id == calendarId }
        if (info == null || info.birthdays || DeviceCalendars.isDevice(calendarId)) {
            updateSettings { s -> s.copy(cal = s.cal + (calendarId to (s.cal[calendarId] ?: CalendarPref()).copy(color = color))) }
            return
        }
        val old = info.color
        fun put(c: String?) = _state.update { st ->
            st.copy(data = st.data.copy(calendars = st.data.calendars.map { if (it.id == calendarId) it.copy(color = c) else it }))
        }
        put(color)
        try {
            val saved = cal(calendarId).setCalendarColor(calendarId, color)
            put(saved?.color ?: color)
            if (_settings.value.cal[calendarId]?.color != null) {
                updateSettings { s -> s.cal[calendarId]?.let { p -> s.copy(cal = s.cal + (calendarId to p.copy(color = null))) } ?: s }
            }
            saveCache()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            put(old)
            report(e, Service.GOOGLE)
        }
    }

    /** The calendar client of the Google account [calendarId] belongs to (the main one when unknown). */
    private fun cal(calendarId: String, calendars: List<CalendarInfo> = _state.value.data.calendars): GoogleCalendarClient =
        google.account(calendars.firstOrNull { it.id == calendarId }?.acct)

    /**
     * Events of [from, to) of every calendar. A Google calendar that cannot be loaded
     * keeps what was loaded before, or else the phone's copy of it. Phone calendars come last,
     * without the events Google already gave.
     */
    private suspend fun loadEvents(
        calendars: List<CalendarInfo>,
        phone: List<DeviceCalendar>,
        s: PlannerSettings,
        from: Long,
        to: Long,
        old: PlannerData,
        errors: MutableMap<String, LoadError>,
    ): List<CalEvent> = coroutineScope {
        val z = zone()
        // Every calendar of every account loads; the calendar's filter decides what shows (Wim, 2026-12-16).
        val on = calendars.map { it.id }
        val googleEvents = on.filterNot { DeviceCalendars.isDevice(it) }.map { id ->
            async {
                try {
                    withBirthdayAges(id, cal(id, calendars).events(id, from, to, z), calendars)
                } catch (e: Exception) {
                    errors["cal:$id"] = errorOf(e, Service.GOOGLE, calendars.firstOrNull { it.id == id }?.name ?: id)
                    val mirror = DeviceCalendars.mirror(phone, id)
                    // What this phone had of the calendar (the app's range and the coming days).
                    val kept = LoadedSpan.keptOnError(old.eventsAhead.filter { it.calendarId == id }, from, to, { it.start }, { it.end }, { it.key })
                    if (old.rangeFrom <= from && old.rangeTo >= to || mirror == null || device == null) {
                        kept
                    } else {
                        runCatching { device.events(mirror, id, from, to, z) }.getOrNull() ?: kept
                    }
                }
            }
        }.awaitAll().flatten()
        val phoneEvents = if (device == null) emptyList() else on.mapNotNull { id -> phone.firstOrNull { it.id == id } }.map { c ->
            async { runCatching { device.events(c, c.id, from, to, z) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
        SharedCalendars.withBusyTitles(googleEvents, calendars, busyTitle()) + DeviceCalendars.withoutDuplicates(phoneEvents, googleEvents)
    }

    private data class TogglLoad(
        val raw: List<TogglRawEntry>,
        val stamps: Map<String, TogglStamp>,
        val projects: Map<Long, TogglProjectsCache>,
    )

    /**
     * My Toggl entries for [from, to) (a day more on each side), one `me/time_entries` call per
     * Toggl account the Planner projects use, with the projects of their workspaces. Toggl allows
     * few calls: see [TogglThrottle] (per account) and [Toggl.PROJECTS_MAX_AGE_MS]. A refused or
     * failed call keeps what was shown and reports an error per Toggl project of that account.
     */
    private suspend fun loadToggl(
        s: PlannerSettings,
        from: Long,
        to: Long,
        old: PlannerData,
        errors: MutableMap<String, LoadError>,
        manual: Boolean,
    ): TogglLoad = coroutineScope {
        val configs = Toggl.configs(s.projects)
        if (configs.isEmpty()) return@coroutineScope TogglLoad(emptyList(), emptyMap(), emptyMap())
        val now = clock()
        val stale = Toggl.staleWorkspaces(Toggl.workspaces(s.projects), old.togglProjects, now)
        val projects = java.util.concurrent.ConcurrentHashMap(old.togglProjects)
        val loads = Toggl.accounts(s.projects).map { acct ->
            async {
                val mine = configs.filter { (it.second.acct ?: Accounts.FIRST) == acct }
                val oldRaw = old.togglRaw.filter { it.acct == acct }
                val stamp = old.togglStamps[acct] ?: TogglStamp()
                if (!accounts.isConnected(Service.TOGGL, acct)) {
                    for ((p, _) in mine) errors["toggl:${p.id}"] = errorOf(NotSignedInException(Service.TOGGL, acct), Service.TOGGL, p.name)
                    return@async Triple(acct, emptyList<TogglRawEntry>(), null)
                }
                val myStale = stale.filter { Toggl.accountOf(s.projects, it) == acct }
                val due = TogglThrottle.shouldLoad(stamp.at, stamp.from, stamp.to, from, to, now, manual)
                if (!TogglThrottle.mayLoad(stamp.at, now) || (!due && myStale.isEmpty())) {
                    // Nothing asked: what failed last time is still the state of things.
                    for ((p, _) in mine) _state.value.errors["toggl:${p.id}"]?.let { errors["toggl:${p.id}"] = it }
                    return@async Triple(acct, oldRaw, stamp)
                }
                val client = toggl.account(acct)
                try {
                    for (w in myStale) projects[w] = TogglProjectsCache(now, client.projects(w))
                    if (due) {
                        // Toggl answers no more than three months back.
                        val start = TimePeriods.togglFrom(from - Dates.DAY, Dates.startOfDay(Dates.dayOf(now, zone()), zone()))
                        val end = to + Dates.DAY
                        Triple(acct, if (start >= end) emptyList() else client.timeEntries(start, end, acct), TogglStamp(now, from, to))
                    } else {
                        Triple(acct, oldRaw, stamp.copy(at = now))
                    }
                } catch (e: Exception) {
                    for ((p, _) in mine) errors["toggl:${p.id}"] = errorOf(e, Service.TOGGL, p.name)
                    // The attempt counts, so a refused call is not repeated every minute.
                    Triple(acct, oldRaw, TogglStamp(now, from, to))
                }
            }
        }.awaitAll()
        TogglLoad(
            raw = loads.flatMap { it.second },
            stamps = loads.mapNotNull { (acct, _, stamp) -> stamp?.let { acct to it } }.toMap(),
            projects = projects.toMap(),
        )
    }

    private data class TaskLoad(val tasks: List<Task>, val schemas: Map<String, NotionSchema>, val users: Map<String, CuUser>)

    /** The signed-in person of each Notion account (for "assigned to me"), asked once per account and run; the key has the label, because another workspace can get the same id. */
    private val notionMeCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private suspend fun notionMe(acct: String?): String? {
        val id = acct ?: Accounts.FIRST
        val key = "$id|${accounts.accounts(Service.NOTION).firstOrNull { it.acct == id }?.label}"
        notionMeCache[key]?.let { return it }
        return runCatching { notion.account(acct).me() }.getOrNull()?.also { notionMeCache[key] = it }
    }

    private val onlyTeams = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The workspace of a ClickUp account that has just one, null with several. Asked once per account. */
    suspend fun onlyClickUpTeam(acct: String?): String? {
        val key = "${acct ?: Accounts.FIRST}|${labelOf(Service.CLICKUP, acct)}"
        return onlyTeams[key] ?: clickup.account(acct).teams().singleOrNull()?.id?.also { onlyTeams[key] = it }
    }

    /** The person of a ClickUp account: as loaded last, unless another one is connected under that id now. */
    private suspend fun clickUpUser(acct: String?): CuUser? {
        val name = labelOf(Service.CLICKUP, acct)
        val known = _state.value.data.clickupUsers[acct ?: Accounts.FIRST]
        if (known != null && (name == null || name == known.email || name == known.name)) return known
        return runSuspendCatching { clickup.account(acct).user() }.getOrNull()
    }

    private suspend fun loadTasks(s: PlannerSettings, old: PlannerData, errors: MutableMap<String, LoadError>, gttReady: Deferred<*>? = null, since: Long = 0): TaskLoad = coroutineScope {
        // One more read of Google's times for every source together (a task made in Google since the last).
        val timesTurn = Mutex()
        val schemas = java.util.concurrent.ConcurrentHashMap<String, NotionSchema>()
        // The user of each ClickUp account in use ("mine", its time zone), asked once per load.
        val cuAccts = s.projects.flatMap { it.sources }.filterIsInstance<ClickUpSource>().map { it.acct ?: Accounts.FIRST }.distinct()
        val cuUsers = cuAccts.filter { accounts.isConnected(Service.CLICKUP, it) }.map { acct ->
            async { acct to (runCatching { clickup.account(acct).user() }.getOrNull() ?: old.clickupUsers[acct]) }
        }.awaitAll().mapNotNull { (acct, user) -> user?.let { acct to it } }.toMap()
        for ((acct, user) in cuUsers) {
            // Accounts from before the server kept the e-mail are labelled with the user.
            if (accounts.accounts(Service.CLICKUP).firstOrNull { it.acct == acct }?.label == null) accounts.setLabel(Service.CLICKUP, user.email ?: user.name, acct)
        }
        // Read when a source answered, not before: another device's plan can arrive meanwhile.
        fun planning() = _planning.value
        val jobs = s.projects.flatMap { p ->
            p.sources.map { src ->
                async {
                    try {
                        when (src) {
                            is NotionSource -> {
                                if (!accounts.isConnected(Service.NOTION, src.acct)) throw NotSignedInException(Service.NOTION, src.acct)
                                val client = notion.account(src.acct)
                                val sc = client.schema(src.db)
                                schemas[sc.id] = sc
                                TaskDates.missingDateProp(src, sc.dates)?.let { name ->
                                    errors["prop:${p.id}:${src.key}"] = LoadError(Service.NOTION, src.title.ifEmpty { p.name }, false, PROP_MISSING + name)
                                }
                                val meId = if (src.mine) notionMe(src.acct) else null
                                val model = TaskDates.model(src, sc.fields(src))
                                val pages = client.query(src.db, NotionClient.taskFilter(src, sc, meId))
                                // Hundreds of pages: read off the thread that draws the screen.
                                withContext(Dispatchers.Default) {
                                    pages.mapNotNull { page ->
                                        NotionClient.parseTask(page, sc, src, p.id)?.takeIf { !it.done || !src.openOnly }?.let { TaskDates.withModel(it, model, planning()) }
                                    }
                                }
                            }
                            is ClickUpSource -> {
                                if (!accounts.isConnected(Service.CLICKUP, src.acct)) throw NotSignedInException(Service.CLICKUP, src.acct)
                                // "Only mine" without knowing who that is would show everyone's: asked again, or an error.
                                val user = cuUsers[src.acct ?: Accounts.FIRST] ?: if (src.mine) clickup.account(src.acct).user() else null
                                val cuZone = zoneOf(user)
                                val raw = clickup.account(src.acct).tasks(src, user?.id)
                                withContext(Dispatchers.Default) {
                                    raw.mapNotNull { o ->
                                        ClickUpClient.parseTask(o, src, p.id, null, cuZone)?.let { TaskDates.withModel(it, TaskDates.model(src), planning()) }
                                    }
                                }
                            }
                            is GoogleTasksSource -> {
                                if (!accounts.isConnected(Service.GOOGLE, src.acct)) throw NotSignedInException(Service.GOOGLE, src.acct)
                                val raw = gtasks.account(src.acct).tasks(src.id, src.openOnly)
                                // Google's times are read first (errors don't matter here), so gttIndex is set.
                                gttReady?.await()
                                timesTurn.withLock {
                                    // A task those don't know is new in Google: it must not show without its time first.
                                    val fresh = GtaskTimes.withoutTimes(raw.mapNotNull { o -> gtaskOf(o, src, p.id, planning()) }, gttIndex)
                                    if (gttAt < since && GtaskTimes.askAgain(fresh, gttAsked)) runSuspendCatching { loadGtaskTimes(force = true) }
                                }
                                val list = raw.mapNotNull { o -> gtaskOf(o, src, p.id, planning()) }
                                list + googleOnlyOf(list, src, p.id, planning())
                            }
                        }
                    } catch (e: Exception) {
                        val service = when (src) {
                            is NotionSource -> Service.NOTION
                            is ClickUpSource -> Service.CLICKUP
                            is GoogleTasksSource -> Service.GOOGLE
                        }
                        errors["src:${p.id}:${src.key}"] = errorOf(e, service, "${p.name}: ${src.title}")
                        // Of an account that was disconnected nothing stays; one that has to sign in again keeps what was loaded.
                        val gone = e is NotSignedInException && accounts.status(e.service, e.acct) == AccountStatus.DISCONNECTED
                        if (gone) emptyList() else old.tasks.filter { it.sourceKey == src.key && it.projectId == p.id }
                    }
                }
            }
        }
        val all = jobs.awaitAll().flatten()
        val seen = HashSet<String>()
        TaskLoad(all.filter { seen.add(it.id) }, old.schemas + schemas, cuUsers)
    }

    /**
     * The done tasks of every source since [since] (ms), for the summary on top of Taken ([Stats]):
     * Notion's done pages with a deadline from that day on or changed since then, ClickUp's closed
     * tasks changed since then and Google's tasks completed since then. A source that fails gives
     * nothing: the summary is left as it was ([old] for that source).
     */
    suspend fun loadDoneTasks(since: Long, old: List<Task>): List<Task> = coroutineScope {
        val s = _settings.value
        val planning = _planning.value
        // Only the deadline follows the source's choice: the summary counts by it.
        fun withDeadline(t: Task, model: DateModel): Task = TaskDates.withModel(t, model, planning).let { t.copy(deadline = it.deadline, deadlineFull = it.deadlineFull) }
        val jobs = s.projects.flatMap { p ->
            p.sources.map { src ->
                async {
                    runCatching {
                        when (src) {
                            is NotionSource -> {
                                if (!accounts.isConnected(Service.NOTION, src.acct)) return@runCatching emptyList()
                                val client = notion.account(src.acct)
                                val sc = client.schema(src.db)
                                val meId = if (src.mine) notionMe(src.acct) else null
                                val filter = NotionClient.doneFilter(src, sc, meId, since, sc.fields(src).deadline) ?: return@runCatching emptyList()
                                client.query(src.db, filter).mapNotNull { page -> NotionClient.parseTask(page, sc, src.copy(openOnly = false), p.id)?.takeIf { it.done }?.let { withDeadline(it, TaskDates.model(src, sc.fields(src))) } }
                            }
                            is ClickUpSource -> {
                                if (!accounts.isConnected(Service.CLICKUP, src.acct)) return@runCatching emptyList()
                                val client = clickup.account(src.acct)
                                val user = if (src.mine) client.user() else runCatching { client.user() }.getOrNull()
                                client.doneTasks(src, user?.id, since).mapNotNull { o ->
                                    ClickUpClient.parseTask(o, src.copy(openOnly = false), p.id, null, zoneOf(user))?.takeIf { it.done }?.let { withDeadline(it, TaskDates.model(src)) }
                                }
                            }
                            is GoogleTasksSource -> {
                                if (!accounts.isConnected(Service.GOOGLE, src.acct)) return@runCatching emptyList()
                                val model = TaskDates.model(src)
                                gtasks.account(src.acct).doneTasks(src.id, since).mapNotNull { o ->
                                    GoogleTasks.parseTask(o, src.id, src.copy(openOnly = false), p.id, null)?.takeIf { it.done && it.doneAt != null }
                                        // Google's own deadline is not in this list: its date stands in for it.
                                        ?.let { if (model.dueField == TaskDates.DEADLINE_FIELD) it else withDeadline(it, model) }
                                }
                            }
                        }
                    }.getOrElse { old.filter { it.sourceKey == src.key && it.projectId == p.id } }
                }
            }
        }
        val seen = HashSet<String>()
        jobs.awaitAll().flatten().filter { seen.add(it.id) }
    }

    private suspend fun loadEntries(
        s: PlannerSettings,
        from: Long,
        to: Long,
        old: PlannerData,
        errors: MutableMap<String, LoadError>,
    ): Pair<List<TimeEntry>, Map<String, NotionSchema>> = coroutineScope {
        val timeProjects = s.projects.filter { it.time?.ready == true }
        val gone = goneTimeProjects(timeProjects)
        val kept = old.entries.filterNot { it.projectId in gone }
        if (!accounts.isConnected(Service.NOTION)) return@coroutineScope kept to emptyMap()
        val schemas = java.util.concurrent.ConcurrentHashMap<String, NotionSchema>()
        val z = zone()
        val failed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val jobs = timeProjects.map { p ->
            async {
                val cfg = p.time!!
                try {
                    if (!accounts.isConnected(Service.NOTION, cfg.acct)) throw NotSignedInException(Service.NOTION, cfg.acct)
                    val client = notion.account(cfg.acct)
                    val sc = client.schema(cfg.db)
                    schemas[sc.id] = sc
                    val statusType = sc.prop(cfg.status)?.type ?: "status"
                    val inRange = jsonOf(
                        "and" to listOf(
                            jsonOf("property" to cfg.date, "date" to mapOf("on_or_after" to Dates.offsetIso(from, z))),
                            jsonOf("property" to cfg.date, "date" to mapOf("before" to Dates.offsetIso(to, z))),
                        ),
                    )
                    val running = jsonOf("property" to cfg.status, statusType to mapOf("equals" to cfg.running))
                    TimeTracking.parseEntries(client.query(cfg.db, jsonOf("or" to listOf(inRange, running)), TimeTracking.recentSorts(cfg), maxPages = TimePeriods.PAGES), cfg, p.id, z, _state.value.data.activeTimerId)
                } catch (e: Exception) {
                    errors["time:${p.id}"] = errorOf(e, Service.NOTION, p.name)
                    failed += p.id
                    emptyList()
                }
            }
        }
        val loaded = jobs.awaitAll().flatten().distinctBy { it.id }
        // A failed query never clears entries or the running timer; a start or stop made here is
        // covered for a minute while Notion's query catches up.
        val r = TimeTracking.reconcile(loaded, kept, failed, recentlyStarted, recentlyStopped, clock(), old.activeTimerId)
        if (r.stoppedElsewhere != null && timeProjects.any { it.id == r.stoppedElsewhere.projectId }) _notices.emit(Notice.TimerStoppedElsewhere)
        r.entries to schemas
    }

    /**
     * The [projects] whose time account was disconnected: nothing of it stays, also not a running timer nobody
     * could stop here. One that has to sign in again, or sign-ins that can't be read now, keep what was loaded.
     */
    private fun goneTimeProjects(projects: List<Project>): Set<String> =
        if (demo != null || !accounts.storeOpen) emptySet()
        else projects.filter { accounts.status(Service.NOTION, it.time?.acct) == AccountStatus.DISCONNECTED }.mapTo(HashSet()) { it.id }

    /**
     * The last 15 stopped entries over all time projects (Time Tracker's "Recent"): per project the
     * done ones, newest first. A project that fails keeps what [old] had for it; the flag says so.
     */
    private suspend fun loadRecentEntries(s: PlannerSettings, before: List<TimeEntry>): Pair<List<TimeEntry>, Boolean> = coroutineScope {
        val gone = goneTimeProjects(s.projects.filter { it.time?.ready == true })
        val old = before.filterNot { it.projectId in gone }
        if (!accounts.isConnected(Service.NOTION)) return@coroutineScope old to false
        val z = zone()
        var failed = false
        val lists = s.projects.filter { it.time?.ready == true }.map { p ->
            async {
                val cfg = p.time!!
                try {
                    if (!accounts.isConnected(Service.NOTION, cfg.acct)) throw NotSignedInException(Service.NOTION, cfg.acct)
                    val type = statusType(cfg)
                    TimeTracking.parseEntries(notion.account(cfg.acct).query(cfg.db, TimeTracking.recentFilter(cfg, type), TimeTracking.recentSorts(cfg), maxPages = 1), cfg, p.id, z, _state.value.data.activeTimerId)
                } catch (e: Exception) {
                    failed = true
                    old.filter { it.projectId == p.id }
                }
            }
        }.awaitAll()
        TimeTracking.mergeRecent(lists) to failed
    }

    /** When the Tijd tab last asked each Toggl account for its period (see [loadPeriod]). */
    private val togglPeriodStamps = java.util.concurrent.ConcurrentHashMap<String, TogglStamp>()

    /**
     * The Tijd tab's entries (spec section 6, "Tijd"): every Notion time database queried for
     * [from, to) on its date property, newest first, and Toggl Track per account for that range
     * (at most once a minute per account and once in 5 minutes for the same range, unless
     * [force]). A project that fails keeps what [previous] had for it and reports an error.
     */
    suspend fun loadPeriod(from: Long, to: Long, previous: List<TimeEntry>, force: Boolean = false): PeriodLoad = coroutineScope {
        val s = _settings.value
        if (demo != null) {
            val st = _state.value
            return@coroutineScope PeriodLoad((st.data.entries + st.toggl).filter { it.start in from until to || it.running }, emptyMap())
        }
        val z = zone()
        val startedAt = clock()
        val errors = java.util.concurrent.ConcurrentHashMap<String, LoadError>()
        val firstDay = Dates.dayOf(from, z)
        val endDay = Dates.dayOf(to, z)
        // Without Notion at all nothing is asked (as the calendar's own load); one account missing is reported.
        val notionOn = accounts.isConnected(Service.NOTION)
        val notionJobs = s.projects.filter { notionOn && it.time?.ready == true }.map { p ->
            async {
                val cfg = p.time!!
                try {
                    if (!accounts.isConnected(Service.NOTION, cfg.acct)) throw NotSignedInException(Service.NOTION, cfg.acct)
                    TimeTracking.parseEntries(notion.account(cfg.acct).query(cfg.db, TimePeriods.filter(cfg, firstDay, endDay), TimePeriods.sorts(cfg), maxPages = TimePeriods.PAGES), cfg, p.id, z, _state.value.data.activeTimerId)
                } catch (e: Exception) {
                    errors["time:${p.id}"] = errorOf(e, Service.NOTION, p.name)
                    previous.filter { it.projectId == p.id && !it.readOnly }
                }
            }
        }
        val configs = Toggl.configs(s.projects)
        val catalog = Toggl.catalog(_state.value.data.togglProjects)
        val now = clock()
        val togglJobs = Toggl.accounts(s.projects).map { acct ->
            async {
                val mine = configs.filter { (it.second.acct ?: Accounts.FIRST) == acct }.map { it.first }
                val kept = { previous.filter { e -> e.readOnly && mine.any { it.id == e.projectId } } }
                val stamp = togglPeriodStamps[acct] ?: TogglStamp()
                // Toggl answers no more than three months back (Altijd, a long Aangepast): loading
                // older months for Notion asks Toggl nothing new.
                val start = TimePeriods.togglFrom(from, Dates.startOfDay(Dates.dayOf(now, z), z))
                if (!TogglThrottle.shouldLoad(stamp.at, stamp.from, stamp.to, start, to, now, force)) return@async kept()
                try {
                    if (!accounts.isConnected(Service.TOGGL, acct)) throw NotSignedInException(Service.TOGGL, acct)
                    val raw = if (start >= to) emptyList() else toggl.account(acct).timeEntries(start, to, acct)
                    togglPeriodStamps[acct] = TogglStamp(now, start, to)
                    Toggl.entries(raw, s.projects, catalog).filter { e -> mine.any { it.id == e.projectId } }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The attempt counts, so a refused call is not repeated at once.
                    togglPeriodStamps[acct] = TogglStamp(now, start, to)
                    for (p in mine) errors["toggl:${p.id}"] = errorOf(e, Service.TOGGL, p.name)
                    kept()
                }
            }
        }
        // What was saved, made or deleted here just before or during this load.
        val timed = notionJobs.awaitAll().flatten()
        val ids = timed.mapTo(HashSet()) { it.id }
        val shown = entryEdits.apply(timed, startedAt, clock()).filter { it.id in ids || it.start in from until to }
        PeriodLoad((shown + togglJobs.awaitAll().flatten()).distinctBy { it.id }, errors.toMap())
    }

    /**
     * The Notion tasks the Tijd tab's [entries] are logged on that [known] lacks (complete ones,
     * other people's): their filter values, read with the time database's account. At most 60
     * pages a time; one that fails gets no values and is not asked again until a refresh.
     */
    suspend fun linkedTaskFacets(entries: List<TimeEntry>, known: Map<String, List<Facet>>): Map<String, List<Facet>> = coroutineScope {
        if (demo != null) return@coroutineScope emptyMap()
        val s = _settings.value
        val missing = Facets.missingLinked(entries, known).take(60)
        val out = java.util.concurrent.ConcurrentHashMap<String, List<Facet>>()
        for (chunk in missing.chunked(4)) {
            chunk.map { id ->
                async {
                    val acct = entries.firstOrNull { id in it.taskIds }?.let { s.project(it.projectId)?.time?.acct }
                    out[Facets.pageKey(id)] = try {
                        val page = notion.account(acct).page(id)
                        if (page.b("archived") == true) emptyList() else Facets.notionFacets(page.o("properties"))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        out.toMap()
    }

    /** "Opnieuw proberen" under Recent. */
    suspend fun loadRecent() {
        if (demo != null) return
        val session = sessions
        val startedAt = clock()
        val (recent, failed) = loadRecentEntries(_settings.value, _state.value.data.recent)
        if (session != sessions) return
        // With what was stopped, changed or deleted here since: Notion's list may still have it as it was.
        val shown = TimeTracking.mergeRecent(listOf(entryEdits.apply(recent, startedAt, clock())))
        _state.update { st -> st.copy(data = st.data.copy(recent = shown), recentError = failed) }
    }

    /** "Hier verdergaan": with several running timers, this device shows and stops [entry]. */
    fun continueHere(entry: TimeEntry) {
        _state.update { st -> st.copy(data = st.data.copy(activeTimerId = entry.id)) }
    }

    private val _zoneId = MutableStateFlow(zone().id)

    /** The phone's time zone as last followed: what is kept in local times is worked out again when it changes. */
    val zoneId: StateFlow<String> = _zoneId.asStateFlow()

    /**
     * The phone's time zone changed (travelling): all-day events move to midnight of their own
     * dates in the new zone. Timed events need nothing: they are moments, shown in the phone's zone.
     */
    fun followZone() {
        _zoneId.value = zone().id
        _state.update { st ->
            val data = placedIn(st.data, zone())
            if (data === st.data) st else st.copy(data = data, membership = membershipOf(data))
        }
    }

    private val cacheLock = Mutex()
    /** What the offline copy holds, so the same data is not written twice. */
    private var savedData: PlannerData? = null

    /**
     * Saves what is shown now as the offline copy. Turning months of events, tasks and time into JSON
     * takes a while: it is done off the thread that draws the screen. One at a time, so an older copy
     * never lands over a newer one, and nothing of an account that signed out meanwhile.
     */
    private suspend fun saveCache() = cacheLock.withLock {
        val c = cache ?: return@withLock
        val session = sessions
        val data = _state.value.data
        if (data === savedData) return@withLock
        val text = withContext(Dispatchers.Default) { PlannerJson.encodeToString(PlannerData.serializer(), data) }
        if (session != sessions) return@withLock
        c.write(text)
        savedData = data
    }

    /**
     * A load's [data] shown: the lists that came back the same keep the instances shown before
     * ([PlannerData.reusing]), and the membership is worked out again only when it changed, both
     * off the drawing thread. The calendar then sees nothing new and is not worked out again: a
     * load every minute that changed nothing no longer makes the screen stutter. [again] gives the load
     * with the changes made here until now.
     */
    private suspend fun setLoaded(data: PlannerData, again: () -> PlannerData) {
        val before = _state.value
        val (d, membership, toggl) = withContext(Dispatchers.Default) {
            val d = data.reusing(before.data)
            val m = membershipOf(d).let { if (it == before.membership) before.membership else it }
            val t = togglOf(d).let { if (it == before.toggl) before.toggl else it }
            Triple(d, m, t)
        }
        _state.update {
            // A change made here meanwhile: laid over the load too, and worked out again with it.
            if (it.data !== before.data) again().let { n -> it.copy(data = n, initial = false, membership = membershipOf(n), toggl = togglOf(n)) }
            else it.copy(data = d, initial = false, membership = membership, toggl = toggl)
        }
    }

    /** A write is over. What a load brought meanwhile was not shown: loaded once more. */
    private fun wrote() {
        writes--
        if (writes > 0 || !missedLoad) return
        missedLoad = false
        lastWindow?.let { (from, to) -> scope.launch { refresh(from, to, keepAll = lastKeepAll) } }
    }

    private fun setData(data: PlannerData, initial: Boolean) {
        // Loads are placed in the phone's zone of now; a copy from the cache was placed before (start).
        if (data.zone == null) return setData(data.copy(zone = zone().id), initial)
        _state.update { it.copy(data = data, initial = initial && it.initial, membership = membershipOf(data), toggl = togglOf(data)) }
    }

    private fun recompute() {
        _state.update { it.copy(membership = membershipOf(it.data), toggl = togglOf(it.data)) }
    }

    private fun togglOf(d: PlannerData): List<TimeEntry> =
        Toggl.entries(d.togglRaw, _settings.value.projects, Toggl.catalog(d.togglProjects))

    /**
     * [st] with the coming days added to its events (and the slots and meetings among them
     * filled), for the widgets and the reminders: they show today and the next days, whatever
     * range the app has loaded.
     */
    fun withAhead(st: PlannerState): PlannerState {
        val events = st.data.eventsAhead
        if (events.size == st.data.events.size) return st
        val data = st.data.copy(events = events, ahead = emptyList())
        return st.copy(data = data, membership = membershipOf(data))
    }

    private fun membershipOf(d: PlannerData): Membership = MembershipRules.compute(
        d.events, d.tasks, _settings.value, _planning.value.meetings, zone(),
    )

    /**
     * Tasks follow a meeting that moved (also when it was moved in Google Calendar itself); links to
     * meetings that are gone are dropped (spec section 4). A slot's tasks keep their own time: one
     * planned outside its slot is no longer in it, and nothing plans it back (Wim, 2026-12-19).
     */
    private suspend fun followMovedHosts(from: Long, to: Long) {
        // Taken out of the meeting, or put in another one, on another device? Without an answer nothing is
        // moved or unlinked: the task's new time or link would be lost (audit 2026-12-22, round 12).
        val shown = _state.value.membership
        val sure = (shown.corrections.isEmpty() && shown.missing.isEmpty() && shown.drop.isEmpty()) || freshLinks()
        val m = _state.value.membership
        val z = zone()
        if (!sure) return
        m.drop.forEach { key -> _planning.value.meetings[key]?.let { dropLink(key, it) } }
        for ((key, link) in MembershipRules.checkable(m.missing, _state.value.data.calendars.map { it.id })) {
            val t = _state.value.data.tasks.firstOrNull { it.meetingKey == key } ?: continue
            val p = Planning.planOf(t, z)
            if (p != null && (p.end <= from || p.start >= to)) continue
            val ev = try {
                cal(link.cal).event(link.cal, link.ev, z)
            } catch (e: Exception) {
                continue
            }
            when {
                ev == null || ev.declined || ev.allDay -> dropLink(key, link)
                // Without a planning it is out of the meeting (MembershipRules): not planned back.
                p == null -> Unit
                !Slots.inWindow(p, Planning.noEnd(t), ev.start, ev.end) -> planTask(t, Plan(ev.start, ev.end, false), keepHosts = true, quiet = true)
            }
        }
        var moved = 0
        for ((t, p) in _state.value.membership.corrections) {
            currentCoroutineContext().ensureActive()
            if (followed.put(t.id, p.start to p.end) == p.start to p.end) continue
            // Written to the end, also when another load takes over: it would count as moved along without being it.
            if (withContext(NonCancellable) { planTask(t, p, keepHosts = true, quiet = true) }) moved++
        }
        if (moved > 0) _notices.emit(Notice.FollowedHost(moved))
    }

    /** The planning document as the server has it now; false when that can't be told. */
    private suspend fun freshLinks(): Boolean {
        val session = sessions
        val was = _planning.value
        val doc = runSuspendCatching { planningSync.sync() }.getOrNull() ?: return false
        if (session != sessions) return false
        if (_planning.compareAndSet(was, PlanningDoc.decode(doc))) recompute()
        return true
    }

    /** Takes [key] out of its meeting; with [link] not when it was put in another one meanwhile. */
    private fun dropLink(key: String, link: MeetingLink? = null) =
        updatePlanning { if (link == null || it.meetings[key] == link) it.copy(meetings = it.meetings - key) else it }

    // ---------------------------------------------------------------- planning tasks

    /** Takes [t] out of the lists: deleted, or ticked off. Loads don't bring it back ([TaskEdits]). */
    private fun removeTask(t: Task) {
        taskEdits.record(clock(), t.id)
        _state.update { st ->
            val d = st.data.copy(tasks = st.data.tasks.filter { it.id != t.id })
            st.copy(data = d, membership = membershipOf(d))
        }
    }

    /** Shows [t] as changed here; loads that can't know about the change yet keep it ([TaskEdits]). */
    private fun replaceTask(t: Task) {
        taskEdits.record(clock(), t.id, t)
        _state.update { st ->
            val d = st.data.copy(tasks = st.data.tasks.map { if (it.id == t.id) t else it })
            st.copy(data = d, membership = membershipOf(d))
        }
    }

    private fun event(key: String?): CalEvent? = key?.let { k -> _state.value.data.events.firstOrNull { it.key == k } }

    private fun isSlot(e: CalEvent?): Boolean = Slots.isSlot(e, _settings.value)

    /**
     * Plans [task] at [plan] (null = back to Taken). [hostKey]: the slot or meeting it was dropped
     * into, [index]: its place in a slot or meeting (rows as drawn). [keepHosts]: only move the planning (a task following
     * its slot or meeting), leave slot lists and meeting links alone. [leave]: out of its slot also
     * when [asked] still lies inside it ("None" picked as its time slot).
     */
    suspend fun planTask(task: Task, asked: Plan?, hostKey: String? = null, index: Int? = null, keepHosts: Boolean = false, quiet: Boolean = false, leave: Boolean = false): Boolean {
        val z = zone()
        // Into a slot or an event: a task whose own time lies inside it keeps it, else it gets the
        // host's times (Wim, 2026-12-19 and 2026-12-20; Windows/web: slotJoinPlan, linkMeeting). Also
        // when it moves within its own host.
        val into = if (keepHosts || asked == null) null else event(hostKey)?.takeIf { !it.allDay }
        val planned = into?.let { Slots.joinPlan(task, it.start, it.end, z) } ?: asked
        if (task.planIn == TaskDates.NOTION && task.planProp == null) {
            refuse(Notice.NoPlanningProperty)
            return false
        }
        // What the service can't hold is read-only (Wim, 2026-12-04): a read-only planning stays as
        // it is, and where only a day can be written a time is left off.
        val access = planAccess(task)
        if (access == GtaskTimes.Access.NONE || (access == GtaskTimes.Access.DAY && hostKey != null && planned != null)) {
            refuse(if (access == GtaskTimes.Access.NONE) Notice.ReadOnlyPlanning else Notice.GoogleDayOnly)
            return false
        }
        val plan = if (access == GtaskTimes.Access.DAY && planned != null && !planned.allDay) {
            val day = Dates.dayOf(planned.start, z).atStartOfDay(z).toInstant().toEpochMilli()
            Plan(day, day + 24 * 60 * Dates.MINUTE, true)
        } else planned
        val previous = Planning.planOf(task, z)
        val oldHostKey = _state.value.membership.hostOf[task.id]
        val oldMembers = oldHostKey?.let { _state.value.membership.members[it] }.orEmpty()
        // For undo: the slots it touches as they are now; and the length it brings into a slot.
        val snapshot = if (quiet || keepHosts) null else capture(listOf(task), listOfNotNull(event(hostKey)))
        val bring = ownMinutes(task)
        val values = Planning.values(plan, z)
        val updated = task.copy(ps = values.ps, pe = values.pe)
        // Taken off the calendar: out of its meeting first, so nothing plans it back at the
        // meeting's time while the service is written (issue #244; Windows' unplan does the same).
        val leftMeeting = if (plan == null && !keepHosts) _planning.value.meetings[task.meetingKey] else null
        if (leftMeeting != null) dropLink(task.meetingKey)
        writes++
        val turn = synchronized(planTurns) { planTurns.getOrPut(task.id) { PlanTurn(currentTask(task)) }.also { it.waiting++ } }
        replaceTask(updated)
        try {
            // The turn ends with the write: what follows (its slot) doesn't hold up what a later write shows.
            val taken = try { writePlan(task, values, updated, turn, z) } finally { endTurn(task.id, turn) }
            if (!taken) {
                planBack(updated, turn)
                leftMeeting?.let { link -> updatePlanning { it.copy(meetings = it.meetings + (task.meetingKey to link)) } }
                return false
            }
            if (!keepHosts) {
                val newHost = event(hostKey)
                val oldHost = event(oldHostKey)
                // Planned at another time inside its slot's or event's window it stays in it (Wim, 2026-12-19 and 2026-12-20).
                if (newHost != null && isSlot(newHost)) {
                    // [index] counts the rows as drawn: in its own slot the dragged row counts too (reorder).
                    val joining = oldHost?.key != newHost.key
                    // Into a slot: the slot keeps its length (Wim, 2026-12-08); the task's own length stays on its line.
                    val joined = changeSlot(event(newHost.key) ?: newHost, listOf(task.id)) { _, now ->
                        val was = now.firstOrNull { it.id == task.id }
                        val line = SlotLine(task.id, updated.title, updated.url, if (joining) bring else was?.minutes)
                        val open = now.filter { it.open || it.id == task.id }
                        Slots.dropInto(open, line, index) { it.id } + (now - open.toSet())
                    }
                    if (!joined) {
                        // Refused, or deleted on another device: it stays where it was (audit 2026-12-22, round 15).
                        if (previous != plan) planTask(currentTask(updated), previous, keepHosts = true, quiet = true)
                        return false
                    }
                }
                val staysIn = !(leave && oldHost != null && isSlot(oldHost)) && newHost == null && oldHost != null && !oldHost.allDay && Slots.inWindow(plan, Planning.noEnd(task), oldHost.start, oldHost.end)
                // Meeting links: set when dropped on a meeting, dropped when it leaves one.
                if (newHost != null && !isSlot(newHost) && plan != null) {
                    if (index == null) {
                        updatePlanning { it.copy(meetings = it.meetings + (task.meetingKey to MeetingLink(newHost.calendarId, newHost.id))) }
                    } else {
                        // Dropped at the insertion line: every task of the meeting gets its order number.
                        val current = (if (oldHost?.key == newHost.key) oldMembers else _state.value.membership.members[newHost.key].orEmpty()).map { it.meetingKey }.distinct()
                        updatePlanning { it.copy(meetings = MeetingOrder.place(it.meetings, newHost.calendarId, newHost.id, current, task.meetingKey, index)) }
                    }
                } else if (_planning.value.meetings.containsKey(task.meetingKey) && !(staysIn && oldHost != null && !isSlot(oldHost))) {
                    dropLink(task.meetingKey)
                }
                if (oldHost != null && isSlot(oldHost) && oldHost.key != newHost?.key && !staysIn) {
                    // Out of its slot: the slot keeps its length, or turns back into a task with one left.
                    leaveSlot(oldHost, task, oldMembers)
                }
            }
            val undo: (suspend () -> Unit)? = snapshot?.let { snap -> { restore(snap) } }
            if (!quiet) _notices.emit(if (plan == null) Notice.Unplanned(updated, previous, undo) else Notice.Planned(updated, plan.start, previous, undo, allDay = plan.allDay, end = if (plan.noEnd) null else plan.end))
            return true
        } catch (e: kotlinx.coroutines.CancellationException) {
            planBack(updated, turn)
            throw e
        } catch (e: Exception) {
            planBack(updated, turn)
            leftMeeting?.let { link -> updatePlanning { it.copy(meetings = it.meetings + (task.meetingKey to link)) } }
            report(e, if (task.kind == SourceKind.NOTION) Service.NOTION else null)
            return false
        } finally {
            wrote()
            recompute()
        }
    }

    /** The planning of a task that is being written: [saved], the task as its service has it, and how many writes of it run or wait. */
    private class PlanTurn(@Volatile var saved: Task, @Volatile var waiting: Int = 0)

    private val planTurns = java.util.concurrent.ConcurrentHashMap<String, PlanTurn>()

    private fun endTurn(id: String, turn: PlanTurn) = synchronized(planTurns) { if (--turn.waiting == 0) planTurns.remove(id, turn) }

    /** The task turn ([inTurn]) of what is written of [task]'s planning and deadline. */
    private fun planKeyOf(task: Task) = "plan:${task.id}"

    /** Refused: back to what the service has, unless the task was planned again since. */
    private fun planBack(asked: Task, turn: PlanTurn) {
        val shown = _state.value.data.tasks.firstOrNull { it.id == asked.id } ?: return
        if (shown.ps == asked.ps && shown.pe == asked.pe) replaceTask(shown.copy(ps = turn.saved.ps, pe = turn.saved.pe, serviceDate = turn.saved.serviceDate, gDeadline = turn.saved.gDeadline, gTime = turn.saved.gTime))
    }

    /**
     * Writes [values] as [task]'s planning, one write of a task at a time: moved twice quickly, the
     * second day is written after the first, not over it or before it (audit 2026-12-23, round 3).
     * [updated] is the task as shown now. False when Google didn't take its time.
     */
    private suspend fun writePlan(task: Task, values: PlanValues, updated: Task, turn: PlanTurn, z: ZoneId): Boolean = inTurn(planKeyOf(task)) {
        var saved = updated
        when (task.planIn) {
            TaskDates.NOTION -> notionFor(task).updatePage(task.id, JsonObject(mapOf(task.planProp!! to NotionClient.dateValue(values.ps, values.pe))))
            // A date field of the service is the planning: a day, or the start moment.
            TaskDates.SERVICE -> when (task.kind) {
                SourceKind.GTASKS -> if (task.planField == TaskDates.DEADLINE_FIELD) {
                    // Google's own deadline goes only through Google Tasks times: the Tasks API ignores it.
                    if (!writeGoogleDeadline(task, values.ps)) return@inTurn false
                    saved = updated.copy(gDeadline = values.ps)
                    if (turn.waiting == 1) replaceTask(saved)
                } else {
                    // Google's API keeps the day; the time goes to Google through Google Tasks
                    // times (planAccess ALL), which writes day and time together (also a day that
                    // drops a time), or not at all. A plan left from before goes.
                    val timed = values.ps != null && !Dates.isDateOnly(values.ps)
                    if (values.ps != null && (timed || turn.saved.gTime != null)) {
                        if (!writeGoogleTime(task, values.ps)) return@inTurn false
                    } else task.listId?.let { gtasksFor(task).patch(it, task.rawId, JsonObject(mapOf("due" to GoogleTasks.dueFor(values.ps, z)))) }
                    val id = TaskDates.planKey(task)
                    if (_planning.value.plans.containsKey(id)) updatePlanning { doc -> doc.copy(plans = doc.plans - id) }
                    val dayTime = values.ps?.let { GtaskTimes.dayAndTime(it, z) }
                    saved = updated.copy(serviceDate = dayTime?.first, gTime = dayTime?.second, pe = if (timed) values.ps?.let { Dates.parse(it, z) }?.let { Dates.offsetIso(it + 60 * Dates.MINUTE, z) } else null)
                    // Planned again since: that newer day stays in view.
                    if (turn.waiting == 1) replaceTask(saved)
                    if (timed && turn.waiting == 1) applyGoogleTimes()
                }
                else -> clickupFor(task).updateTask(task.rawId, ClickUpClient.dateFields(task.planField, values.ps, clickUpZone(task)))
            }
            else -> updatePlanning { doc ->
                val id = TaskDates.planKey(task)
                val rest = doc.plans - id - task.rawId
                doc.copy(plans = if (values.ps == null) rest else rest + (id to values))
            }
        }
        turn.saved = saved
        true
    }

    /** One read, check and write of a slot or a time entry at a time ([inTurn]). */
    private val turns = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /**
     * Runs [run] once what was started before for [id] (a slot's event, a time entry) is done: an
     * edit that still checks the page would otherwise land after a Stop pressed later and take its
     * end away (audit 2026-12-22, round 8). Not reentrant: [run] calls no other function in turn.
     */
    private suspend fun <T> inTurn(id: String, run: suspend () -> T): T = turns.getOrPut(id) { Mutex() }.withLock { run() }

    /** [slot] as Google has it now; as it is known here when that can't be told within 4 s or a change of it waits here. */
    private suspend fun freshSlot(slot: CalEvent): CalEvent = slotNow(slot) ?: slot

    /** [freshSlot], or null when Google says the event is deleted. */
    private suspend fun slotNow(slot: CalEvent): CalEvent? {
        if (demo != null || Outbox.isTempId(slot.id) || slot.id in outbox?.targets("google").orEmpty()) return slot
        var now: CalEvent? = slot
        withTimeoutOrNull(FRESH_MS) {
            try {
                now = cal(slot.calendarId).event(slot.calendarId, slot.id, zone())
            } catch (e: ApiException) {
                now = slot
            } catch (e: NotSignedInException) {
                now = slot
            }
        }
        return now
    }

    /**
     * The tasks in the slot [now] as Google has it, read after [known], the copy shown here. A line
     * whose task was planned elsewhere since goes, as in the list shown; one that [known] doesn't
     * have was added on another device and stays. [also]: tasks that count as in it.
     */
    private fun slotLines(known: CalEvent, now: CalEvent, also: Collection<String> = emptyList()): List<SlotLine> {
        val st = _state.value
        val here = (st.membership.members[known.key].orEmpty().map { it.id } + doneOf(known, emptyList()).map { it.id } + also).toSet()
        val had = Slots.parse(known, _settings.value).taskIds.toSet()
        val info = Slots.parse(now, _settings.value)
        val tasks = st.data.tasks.associateBy { it.id }
        return info.taskIds.filter { it in here || it !in had }.map { id ->
            val t = tasks[id]
            SlotLine(id, t?.title ?: info.titles[id].orEmpty(), t?.url ?: info.urls[id].orEmpty(), info.minutes[id], open = if (t != null) !t.done else id !in had)
        }
    }

    /**
     * Writes the list [change] makes of [slot]'s tasks as Google has them now, so what another device
     * added or took out meanwhile stays (audit 2026-12-22, round 8). [also]: see [slotLines]. With
     * [end] the slot gets that end.
     */
    private suspend fun changeSlot(slot: CalEvent, also: Collection<String> = emptyList(), end: Long? = null, change: (CalEvent, List<SlotLine>) -> List<SlotLine>): Boolean =
        inTurn(slot.id) {
            val now = slotNow(slot)
            if (now == null) {
                // Deleted on another device: Google would answer a write of it as if it went well.
                eventEdits.record(clock(), removeKey = slot.key)
                _state.update { st ->
                    val d = st.data.copy(events = st.data.events.filter { it.key != slot.key }, ahead = st.data.ahead.filter { it.key != slot.key })
                    st.copy(data = d, membership = membershipOf(d))
                }
                refuse(Notice.WriteFailed(Service.GOOGLE, false, null))
                return@inTurn false
            }
            putSlot(now, change(now, slotLines(slot, now, also)), end)
        }

    /**
     * Writes a slot's description with [lines] (only slot events without guests), the open tasks
     * first and its completed ones after them (Wim, 2026-12-11), in the project's nearest Google
     * colour. With [end] the slot gets that end. Only in its turn ([changeSlot]). False when Google refused it.
     */
    private suspend fun putSlot(slot: CalEvent, lines: List<SlotLine>, end: Long? = null): Boolean {
        if (slot.guests.isNotEmpty()) return false
        val project = Slots.parse(slot, _settings.value).projectId?.let { _settings.value.project(it) }
        val desc = Slots.withNotes(slot.description, Slots.formatLines(project?.name, lines))
        val color = GoogleCalendarClient.nearestColor(project?.color)
        val fields = LinkedHashMap<String, JsonElement>()
        fields["description"] = JsonPrimitive(desc)
        if (color != null && color != slot.colorId) fields["colorId"] = JsonPrimitive(color)
        // The project's id on the event itself, so a renamed project keeps its slots ([Slots.projectProp]).
        if (project != null && project.id != slot.projectId) fields.putAll(Slots.projectProp(project.id))
        if (end != null) fields.putAll(GoogleCalendarClient.times(slot.start, end, false, zone()))
        beforeEdit[slot.key] = slot
        replaceEvent(slot.copy(description = desc, end = end ?: slot.end))
        return try {
            cal(slot.calendarId).patch(slot.calendarId, slot.id, JsonObject(fields), zone()).also { beforeEdit.remove(slot.key, slot) }?.let(::replaceEvent)
            true
        } catch (e: Exception) {
            replaceEvent(slot)
            report(e, Service.GOOGLE)
            false
        } finally {
            beforeEdit.remove(slot.key, slot)
        }
    }

    /**
     * A slot moved or changed length from [fromStart]..[fromEnd] to [toStart]..[toEnd]: [tasks] (the
     * ones it held) move along and stay inside it ([Slots.follow]; Windows/web: planSlotTasks).
     * Answers what it did per task id; an undo gives that back as [went] ([Slots.followBack]).
     */
    private suspend fun followSlot(tasks: List<Task>, fromStart: Long, fromEnd: Long, toStart: Long, toEnd: Long, went: Map<String, Slots.Went> = emptyMap()): Map<String, Slots.Went> {
        val z = zone()
        val moved = LinkedHashMap<String, Slots.Went>()
        for (t in tasks) {
            val cur = currentTask(t)
            if (cur.done || !Slots.inWindow(cur, fromStart, fromEnd, z)) continue
            val p = Slots.followBack(cur, fromStart, fromEnd, toStart, toEnd, z, went[cur.id]) ?: continue
            val was = Planning.planOf(cur, z)?.copy(noEnd = Planning.noEnd(cur))
            // Also one that stays as it is: it may fill the shorter slot, and growing would stretch it.
            if (was != null) moved[cur.id] = Slots.Went(was, p)
            if (p != was) planTask(cur, p, keepHosts = true, quiet = true)
        }
        return moved
    }

    /**
     * [task] leaves [slot] ([members]: its tasks as they were): the slot shrinks by the task's own
     * length; with one task left it turns back into that planned task (the event is deleted), unless
     * the event holds text somebody wrote in it: that would go with it, so then the slot stays.
     */
    private suspend fun leaveSlot(slot: CalEvent, task: Task, members: List<Task>) {
        val last = inTurn(slot.id) {
            val known = event(slot.key) ?: return@inTurn null
            // As it is now: with a task added on another device it isn't down to one.
            val cur = freshSlot(known)
            // Its completed tasks count too: a slot that still holds them stays (as on Windows and the web).
            val lines = slotLines(known, cur, members.map { it.id })
            val r = Slots.afterLeave(cur.start, cur.end, lines.map { it.id }, lines.mapNotNull { l -> l.minutes?.let { l.id to it } }.toMap(), task.id, lines.filterNot { it.open }.map { it.id }.toSet())
            val dissolve = r.dissolve
            if (dissolve != null && Slots.withNotes(cur.description.orEmpty(), "").isEmpty()) {
                deleteEvent(cur, notify = false, quiet = true)
                return@inTurn cur to dissolve
            }
            if (task.id in lines.map { it.id }) putSlot(cur, lines.filter { it.id != task.id }) else replaceEvent(cur)
            null
        } ?: return
        val (cur, dissolve) = last
        val rest = _state.value.data.tasks.firstOrNull { it.id == dissolve.first && !it.done } ?: return
        // A task with a time of its own in the slot keeps it; else it starts at the slot's start for its own length.
        val own = Slots.inWindow(rest, cur.start, cur.end, zone()) && Slots.ownTime(rest, cur.start, cur.end, zone()) != null
        if (!own) planTask(rest, Plan(cur.start, cur.start + dissolve.second * Dates.MINUTE, false), keepHosts = true, quiet = true)
    }

    /** The completed tasks of [slot] ([Membership.done]) other than [except], in their order. */
    private fun doneOf(slot: CalEvent, except: Collection<String>): List<SlotDone> =
        _state.value.membership.done[slot.key].orEmpty().filter { it.id !in except }

    /** The length [task] brings into a slot: its own length in the slot it is in now, else its planned length (an hour when none). */
    fun ownMinutes(task: Task): Int {
        for (e in _state.value.data.events) {
            if (!isSlot(e)) continue
            val info = Slots.parse(e, _settings.value)
            if (task.id in info.taskIds) return info.minutes[task.id] ?: plannedMinutes(task)
        }
        return plannedMinutes(task)
    }

    private fun plannedMinutes(task: Task): Int =
        Planning.planOf(task, zone())?.takeIf { !it.allDay }?.let { ((it.end - it.start) / Dates.MINUTE).toInt().coerceAtLeast(15) } ?: 60

    /** What an undo needs: the slots holding [tasks] (plus [slots]) as they are now, every task in them with its planning, and their meeting links. */
    class Snapshot(val slots: List<CalEvent>, val plans: List<Pair<Task, Plan?>>, val links: Map<String, MeetingLink?>, /** The tasks the change was about. */ val asked: List<String> = emptyList())

    fun capture(tasks: List<Task>, slots: List<CalEvent> = emptyList()): Snapshot {
        val m = _state.value.membership
        val hosts = (tasks.mapNotNull { m.hostOf[it.id] }.mapNotNull { event(it) } + slots).filter { isSlot(it) }.distinctBy { it.key }
        val all = (tasks + hosts.flatMap { m.members[it.key].orEmpty() }).distinctBy { it.id }
        val z = zone()
        return Snapshot(hosts, all.map { it to Planning.planOf(it, z) }, all.associate { it.meetingKey to _planning.value.meetings[it.meetingKey] }, tasks.map { it.id })
    }

    /** Puts back what [capture] saw; [made]: slots made since, which are deleted. */
    suspend fun restore(snap: Snapshot, made: List<CalEvent> = emptyList()) {
        val z = zone()
        for (e in made) event(e.key)?.let { deleteEvent(it, notify = false, quiet = true) }
        for (e in snap.slots) {
            val cur = event(e.key)
            if (cur != null) {
                inTurn(e.id) {
                    // A task another device added since stays.
                    val now = freshSlot(cur)
                    val mine = Slots.parse(e, _settings.value).taskIds + snap.asked
                    val added = if (now === cur) emptyList() else slotLines(cur, now).filter { it.id !in mine }
                    val description = if (added.isEmpty()) {
                        e.description
                    } else {
                        val project = Slots.parse(e, _settings.value).projectId?.let { _settings.value.project(it) }
                        Slots.withNotes(e.description, Slots.formatLines(project?.name, slotLines(e, e, mine) + added))
                    }
                    val fields = GoogleCalendarClient.times(e.start, e.end, false, z) + ("description" to JsonPrimitive(description))
                    try {
                        cal(e.calendarId).patch(e.calendarId, e.id, JsonObject(fields), z)?.let(::replaceEvent)
                    } catch (ex: Exception) {
                        report(ex, Service.GOOGLE)
                    }
                }
            } else {
                reviveEvent(e, fields = GoogleCalendarClient.times(e.start, e.end, false, z) + ("description" to JsonPrimitive(e.description)))
            }
        }
        for ((t, plan) in snap.plans) {
            val now = currentTask(t)
            if (Planning.planOf(now, z) != plan) planTask(now, plan, keepHosts = true, quiet = true)
        }
        updatePlanning { doc ->
            var meetings = doc.meetings
            for ((k, link) in snap.links) meetings = if (link == null) meetings - k else meetings + (k to link)
            doc.copy(meetings = meetings)
        }
        recompute()
    }

    /** Reorders the tasks inside a slot. */
    suspend fun reorderSlot(slotKey: String, taskIds: List<String>) {
        val slot = event(slotKey) ?: return
        changeSlot(slot) { _, now ->
            val byId = now.associateBy { it.id }
            taskIds.mapNotNull { byId[it] } + now.filter { it.id !in taskIds }
        }
    }

    /** Removes a task from its meeting: drops the link, the planning stays; Ongedaan maken links it again (spec 4.4). */
    suspend fun leaveMeeting(task: Task) {
        val link = _planning.value.meetings[task.meetingKey] ?: return
        dropLink(task.meetingKey)
        recompute()
        _notices.emit(
            Notice.Unplanned(task, Planning.planOf(task, zone())) {
                updatePlanning { it.copy(meetings = it.meetings + (task.meetingKey to link)) }
                recompute()
            },
        )
    }

    // ---------------------------------------------------------------- events

    private fun replaceEvent(e: CalEvent) {
        eventEdits.record(clock(), removeKey = e.key, put = e)
        _state.update { st ->
            // The widgets' coming days too: the event may lie outside what the app loaded.
            val d = st.data.copy(events = st.data.events.map { if (it.key == e.key) e else it }, ahead = st.data.ahead.map { if (it.key == e.key) e else it })
            st.copy(data = d, membership = membershipOf(d))
        }
    }

    private fun canWrite(calendarId: String) = _state.value.data.calendars.firstOrNull { it.id == calendarId }?.writable == true

    /** Moves an event (drag), or with [scope] more of its series; its slot tasks or linked meeting tasks move along. */
    suspend fun moveEvent(e: CalEvent, start: Long, end: Long, notify: Boolean = false, quiet: Boolean = false, scope: SeriesScope = SeriesScope.THIS, went: Map<String, Slots.Went> = emptyMap()): Boolean {
        if (!canWrite(e.calendarId)) return false.also { refuse(Notice.ReadOnlyCalendar) }
        if (!e.organizerSelf) return false.also { refuse(Notice.OrganizerOnly) }
        if (scope != SeriesScope.THIS && e.recurringEventId != null) return updateEvent(e, EventDraft(e.title, start, end, e.allDay, free = e.free), notify, scope = scope, quiet = quiet)
        val z = zone()
        val kids = _state.value.membership.members[e.key].orEmpty()
        writes++
        // Its old Google dates go: an all-day event shows on its new days until Google answers.
        beforeEdit[e.key] = e
        replaceEvent(e.copy(start = start, end = end, startDate = null, endDate = null))
        try {
            cal(e.calendarId).patch(e.calendarId, e.id, JsonObject(GoogleCalendarClient.asDates(e).let { days -> GoogleCalendarClient.times(start, end, days, if (days) z else EventExtras.zoneOf(e, z)) + waitingRepeat(e, start, days) }), z, if (notify) "all" else "none").also { beforeEdit.remove(e.key, e) }?.let(::replaceEvent)
            // A slot's or event's tasks move along, each keeping its own time in it (Wim, 2026-12-20).
            val moves = if (e.allDay) emptyMap() else followSlot(kids, e.start, e.end, start, end, went)
            val moved = event(e.key) ?: e.copy(start = start, end = end)
            if (!quiet) _notices.emit(Notice.EventMoved(kids.size) { moveEvent(moved, e.start, e.end, notify, went = moves) })
            return true
        } catch (ex: Exception) {
            replaceEvent(e)
            report(ex, Service.GOOGLE)
            return false
        } finally {
            beforeEdit.remove(e.key, e)
            wrote()
        }
    }

    /** A new event; with guests, Google emails them an invitation only when [notify] is true. */
    /**
     * A Google Calendar event by its id (a link to it was opened): the loaded one, or read from
     * [calendarId] or else from each primary calendar. Null when none of them has it.
     */
    suspend fun findEvent(eventId: String, calendarId: String?): CalEvent? {
        val data = _state.value.data
        (data.events.firstOrNull { it.id == eventId && (calendarId == null || it.calendarId == calendarId) } ?: data.events.firstOrNull { it.id == eventId })?.let { return it }
        val tries = (listOf(calendarId) + data.calendars.filter { it.primary }.map { it.id }).filterNotNull().distinct().filter { id -> data.calendars.any { it.id == id } }
        for (id in tries) {
            val ev = runCatching { cal(id).event(id, eventId, zone()) }.getOrNull()
            if (ev != null) return withBirthdayAges(id, listOf(ev)).first()
        }
        return null
    }

    /**
     * Writes a planned routine's event ([RoutineEvents]): one with a fixed id (an "Altijd inplannen"
     * series) that exists already, also deleted before, is brought back and updated. A series is not
     * shown until the calendar is read again ([routineReload]). With [keep] one that is still there
     * stays as it is, and so does one deleted since [edited] (null then, [RoutineEvents.staysDeleted]).
     * Throws when Google refuses it.
     */
    suspend fun putRoutineEvent(calendarId: String, body: JsonObject, series: Boolean = false, keep: Boolean = false, edited: String = ""): CalEvent? {
        val id = body.s("id")
        // Asked before writing: a write that has to wait would come back as a change of the whole series.
        if (keep && id != null) {
            val there = try {
                cal(calendarId).raw(calendarId, id)
            } catch (e: ApiException) {
                if (e.notFound) null else throw e
            }
            if (there != null && there.s("status") != "cancelled") return GoogleCalendarClient.parseEvent(calendarId, there, zone())
            if (there != null && to.wim.planner.data.model.RoutineEvents.staysDeleted(there.s("updated"), edited)) return null
        }
        val ev = try {
            cal(calendarId).insertRaw(calendarId, body, zone())
        } catch (e: ApiException) {
            if (e.code != 409 || id == null) throw e
            cal(calendarId).patch(calendarId, id, JsonObject(body - "id" + ("status" to JsonPrimitive("confirmed"))), zone())
        }
        if (ev != null && !series) putRoutineEvents(ev, null)
        return ev
    }

    /** What an "Altijd inplannen" series held up to [until]; null when nothing, or without a connection to read it ([strict]: that fails). */
    suspend fun routineHistory(calendarId: String, id: String, until: Long, strict: Boolean): to.wim.planner.data.model.SeriesHistory? = try {
        cal(calendarId).history(calendarId, id, until, zone())
    } catch (e: ApiException) {
        if (e.offline && !strict) null else throw e
    }

    /** When Google last changed event [id] (epoch ms); null when it is gone. */
    suspend fun eventChangedAt(calendarId: String, id: String): Long? {
        val o = try {
            cal(calendarId).raw(calendarId, id)
        } catch (e: ApiException) {
            if (e.notFound) return null
            throw e
        }
        if (o.s("status") == "cancelled") return null
        return runCatching { java.time.OffsetDateTime.parse(o.s("updated")).toInstant().toEpochMilli() }.getOrNull()
    }

    /** [syncDocs], and whether the server answered. */
    suspend fun pullDocs(): Boolean {
        if (!accounts.isConnected(Service.GOOGLE)) return false
        syncDocs()
        return _state.value.syncError == null
    }

    /** Changes fields of a planned routine's event. Throws when Google refuses it. */
    suspend fun patchRoutineEvent(calendarId: String, eventId: String, fields: JsonObject): CalEvent? =
        cal(calendarId).patch(calendarId, eventId, fields, zone())?.also { putRoutineEvents(it, null) }

    /**
     * Deletes a planned routine's event (one already gone is fine). Throws when Google refuses it;
     * then the event is shown again.
     */
    suspend fun deleteRoutineEvent(calendarId: String, eventId: String) {
        val key = "$calendarId|$eventId"
        val before = _state.value.data.let { d -> d.events.firstOrNull { it.key == key } ?: d.ahead.firstOrNull { it.key == key } }
        putRoutineEvents(null, key)
        try {
            cal(calendarId).delete(calendarId, eventId)
        } catch (e: Exception) {
            before?.let { putRoutineEvents(it, null) }
            throw e
        }
    }

    /**
     * A planned routine's event written ([put]) or deleted ([gone], its key), as an event of the
     * event dialog: in the app's events and in the coming days outside them ([PlannerData.ahead],
     * which the routines read too), and kept so by a load already under way ([EventEdits]).
     * Without this, a moment deleted or moved outside the days the app loaded came back at its old
     * place (Wim, 2026-12-18).
     */
    private fun putRoutineEvents(put: CalEvent?, gone: String?) {
        val key = gone ?: put?.key ?: return
        eventEdits.record(clock(), removeKey = key, put = put)
        _state.update { st ->
            val d = st.data.withEvent(key, put)
            st.copy(data = d, membership = membershipOf(d))
        }
    }

    /** Reads the calendars of the range the app shows again (a series written or deleted). */
    suspend fun routineReload() = reloadRange()

    /** Loads the range the app shows again, for the occurrences of a series that was just made. */
    suspend fun reloadRange() {
        val d = _state.value.data
        if (d.rangeTo > d.rangeFrom) refresh(d.rangeFrom, d.rangeTo)
    }

    /** A Planner project's colour by its id, or null. */
    private fun projectColor(id: String): String? = _settings.value.project(id)?.color

    suspend fun createEvent(calendarId: String, draft: EventDraft, notify: Boolean = false, quiet: Boolean = false, created: Notice = Notice.EventCreated(), extra: Map<String, JsonElement> = emptyMap()): CalEvent? = try {
        val style = draft.style?.let { EventStyle.newFields(it, ::projectColor) }.orEmpty() + extra
        cal(calendarId).insert(calendarId, draft, zone(), if (notify) "all" else "none", style)?.also { ev ->
            eventEdits.record(clock(), put = ev)
            _state.update { st ->
                val d = st.data.copy(events = st.data.events + ev)
                st.copy(data = d, membership = membershipOf(d))
            }
            // Every save can be undone (spec 4.4): a new event's Ongedaan maken deletes it again, telling
            // the guests only when they were invited.
            if (!quiet) _notices.emit(if (created is Notice.EventCreated) Notice.EventCreated {
                // A repeating event goes with every occurrence: Google answered the series itself.
                if (draft.recurrence.isEmpty()) deleteEvent(ev, notify, quiet = true) else deleteEvent(ev.copy(recurringEventId = ev.id), notify, SeriesScope.ALL, quiet = true)
            } else created)
            // Its other occurrences come from Google (several imported ones load once, after the last).
            if (!quiet && draft.recurrence.isNotEmpty()) scope.launch { reloadRange() }
        }
    } catch (e: Exception) {
        report(e, Service.GOOGLE)
        null
    }

    /** Saves a project's first time slot calendar, and moves its routines' series there ([RoutineStore.setProjectSlot]). */
    @Volatile var onSlotCal: ((String, String) -> Unit)? = null

    /**
     * The calendar [project] keeps its time slots in ([SlotCalendar]). A project that never chose
     * one gets [first] (the calendar picked for its first slot) or the main account's own calendar,
     * saved on the project now that a slot is made there.
     */
    fun slotCalFor(project: Project?, first: String? = null): String? {
        val id = project?.slotCal ?: first ?: SlotCalendar.of(project, _state.value.data.calendars)
        // Its routines' series move along with their past, which can't be read offline: then at the next slot.
        if (project != null && id != null && project.slotCal == null && !offline.value) {
            onSlotCal?.invoke(project.id, id)
                ?: updateSettings { s -> s.copy(projects = s.projects.map { if (it.id == project.id && it.slotCal == null) it.copy(slotCal = id) else it }) }
        }
        return id
    }

    /**
     * A new time slot of [projectId] in [calendarId] or that project's time slot calendar, busy or free as the
     * project says (unless [free] is given), optionally holding [tasks].
     */
    suspend fun createSlot(projectId: String?, start: Long, end: Long, tasks: List<Task> = emptyList(), quiet: Boolean = false, minutes: List<Int?> = emptyList(), free: Boolean? = null, calendarId: String? = null): CalEvent? {
        val project = _settings.value.project(projectId)
        // The calendar picked in the new slot's form (Wim, 2026-12-17), else the project's.
        val cal = calendarId ?: slotCalFor(project) ?: return null.also { _notices.emit(Notice.NoSlotCalendar) }
        project ?: return null
        val desc = Slots.format(project.name, tasks.map { it.title to it.url }, minutes)
        val snap = capture(tasks)
        val ev = createEvent(cal, EventDraft(project.name, start, end, false, desc, free = free ?: project.slotFree, colorId = GoogleCalendarClient.nearestColor(project.color)), quiet = true, extra = Slots.projectProp(project.id)) ?: return null
        // Each keeps its own time where that lies inside the new slot, else it gets the slot's times.
        for (t in tasks) {
            val p = Slots.joinPlan(t, start, end, zone())
            if (p != Planning.planOf(t, zone())?.copy(noEnd = Planning.noEnd(t))) planTask(t, p, keepHosts = true, quiet = true)
        }
        // Ongedaan maken takes the slot away and gives its tasks their planning back (spec 4.4, as the PC).
        if (!quiet) _notices.emit(Notice.SlotCreated { restore(snap, listOf(ev)) })
        return ev
    }

    /**
     * A project's card dropped on an hour (Tijd beside the calendar): a new, empty time slot of
     * that project, [minutes] long. Its Ongedaan maken deletes it again (spec 4.4).
     */
    suspend fun dropProject(projectId: String, start: Long, minutes: Int): CalEvent? {
        val ev = createSlot(projectId, start, start + minutes * Dates.MINUTE, quiet = true) ?: return null
        _notices.emit(Notice.SlotMade { deleteEvent(ev, notify = false, quiet = true) })
        return ev
    }

    /**
     * A task dropped at [start] (lasting [length]) on or against [targetKey], a planned task or a
     * slot of its own project (desktop: mergeIntoSlot / snapIntoSlot). A task: the two become one
     * new slot of that project, from the earlier start for both lengths together. A slot: the task
     * joins it at the end. Undo puts everything back as it was.
     */
    suspend fun snapIntoSlot(task: Task, start: Long, length: Long, targetKey: String) {
        // A slot gives the task its time: only where Planner can write it (Wim, 2026-12-04).
        if (planAccess(task) != GtaskTimes.Access.ALL) {
            refuse(if (planAccess(task) == GtaskTimes.Access.NONE) Notice.ReadOnlyPlanning else Notice.GoogleDayOnly)
            return
        }
        val slot = event(targetKey)
        if (slot != null) {
            // Joins the slot at the end; the slot keeps its length.
            val snap = capture(listOf(task), listOf(slot))
            if (!planTask(task, Slots.joinPlan(task, slot.start, slot.end, zone()), slot.key, null, quiet = true)) return
            _notices.emit(Notice.Merged { restore(snap) })
            return
        }
        val other = _state.value.data.tasks.firstOrNull { "task:${it.id}" == targetKey } ?: return
        val otherPlan = Planning.planOf(other, zone())?.takeIf { !it.allDay } ?: return
        // A new slot needs the project's time slot calendar; without one nothing moves.
        if (slotCalFor(_settings.value.project(task.projectId)) == null) {
            _notices.emit(Notice.NoSlotCalendar)
            return
        }
        val snap = capture(listOf(task, other))
        val mine = (length / Dates.MINUTE).toInt()
        val theirs = ((otherPlan.end - otherPlan.start) / Dates.MINUTE).toInt()
        val (s0, e0) = SlotSnap.merged(start to length, otherPlan.start to (otherPlan.end - otherPlan.start))
        // Out of its meeting first, so nothing plans it back at the meeting's time; out of its slot only
        // once the new one is there: refused, all is as it was (audit 2026-12-22, round 16).
        val oldSlot = event(_state.value.membership.hostOf[task.id])?.takeIf { isSlot(it) }
        val oldMembers = oldSlot?.let { _state.value.membership.members[it.key] }.orEmpty()
        val link = _planning.value.meetings[task.meetingKey]
        if (link != null) dropLink(task.meetingKey)
        val first = start <= otherPlan.start
        val ordered = if (first) listOf(currentTask(task), other) else listOf(other, currentTask(task))
        val lengths = if (first) listOf(mine, theirs) else listOf(theirs, mine)
        val ev = createSlot(task.projectId, s0, e0, ordered, quiet = true, minutes = lengths)
        if (ev == null) {
            if (link != null) updatePlanning { it.copy(meetings = mapOf(task.meetingKey to link) + it.meetings) }
            return
        }
        if (oldSlot != null) leaveSlot(oldSlot, currentTask(task), oldMembers)
        _notices.emit(Notice.Merged { restore(snap, listOf(ev)) })
    }

    // ---------------------------------------------------------------- the block menu

    /** A slot goes away; its tasks are planned one after another from its start, each for its own length. */
    suspend fun splitSlot(slot: CalEvent) {
        val (kids, plan, snap) = inTurn(slot.id) {
            // As it is now: a task or note another device added since would go with it (audit 2026-12-22, round 13).
            val cur = freshSlot(event(slot.key) ?: slot)
            val lines = slotLines(slot, cur).filter { it.open }.map { it.id }
            val tasks = _state.value.data.tasks.associateBy { it.id }
            val kids = lines.mapNotNull { tasks[it] }
            val snap = capture(kids, listOf(slot)).let { s -> Snapshot(s.slots.map { if (it.key == cur.key) cur else it }, s.plans, s.links, s.asked) }
            // A task with a time of its own in the slot keeps it; the others follow one another from its start.
            val own = kids.filter { Slots.inWindow(it, cur.start, cur.end, zone()) && Slots.ownTime(it, cur.start, cur.end, zone()) != null }.map { it.id }.toSet()
            val plan = BlockMenu.sequence(cur.start, kids.map { it.id }.filter { it !in own }, Slots.parse(cur, _settings.value).minutes, ((cur.end - cur.start) / Dates.MINUTE).toInt())
            // Text somebody wrote in it stays, in a slot without tasks.
            val ok = if (Slots.withNotes(cur.description.orEmpty(), "").isEmpty()) deleteEvent(cur, notify = false, quiet = true) else putSlot(cur, emptyList())
            if (ok) Triple(kids, plan, snap) else null
        } ?: return
        for ((id, s, en) in plan) kids.firstOrNull { it.id == id }?.let { planTask(currentTask(it), Plan(s, en, false), keepHosts = true, quiet = true) }
        _notices.emit(Notice.SlotAction("split") { restore(snap) })
    }

    /** A slot's length becomes the total of its tasks' own lengths (a task without one keeps its equal share). */
    suspend fun fitSlot(slot: CalEvent) {
        val kids = _state.value.membership.members[slot.key].orEmpty()
        val info = Slots.parse(slot, _settings.value)
        val plan = BlockMenu.sequence(slot.start, kids.map { it.id }, info.minutes, ((slot.end - slot.start) / Dates.MINUTE).toInt())
        val end = plan.lastOrNull()?.third ?: return
        if (end == slot.end) return
        val snap = capture(kids, listOf(slot))
        // Its tasks move along and stay inside it, each keeping its own time where it can ([Slots.follow]).
        if (!changeSlot(slot, end = end) { _, now -> now }) return
        followSlot(kids, slot.start, slot.end, slot.start, end)
        _notices.emit(Notice.SlotAction("fit") { restore(snap) })
    }

    private fun currentTask(t: Task): Task = _state.value.data.tasks.firstOrNull { it.id == t.id } ?: t

    /** The series [e] belongs to, or null when it can't be read now (its form then shows no repeat). */
    suspend fun seriesOf(e: CalEvent): JsonObject? {
        val id = e.recurringEventId ?: return null
        return runSuspendCatching { cal(e.calendarId).raw(e.calendarId, id) }.getOrNull()?.takeIf { EventRepeat.linesOf(it).isNotEmpty() }
    }

    /**
     * Google names occurrences after their moment, so a changed series renames them ([change]): the
     * tasks linked to them go to the new names, those of [e], the open one, to [open]. A meeting note
     * of that one alone was on the occurrence Google drops with the old name, so it is linked again.
     */
    private suspend fun renameOccurrences(e: CalEvent, master: JsonObject, change: EventRepeat.Change, open: String, stops: Boolean) {
        val series = master.s("id") ?: e.recurringEventId ?: return
        val z = zone()
        val next = { id: String -> if (id == e.id) open else EventRepeat.renamed(id, series, change, z) }
        if (_planning.value.meetings.values.any { it.cal == e.calendarId && next(it.ev).let { to -> to != null && to != it.ev } }) {
            updatePlanning { p -> p.copy(meetings = p.meetings.mapValues { (_, l) -> if (l.cal == e.calendarId) l.copy(ev = next(l.ev) ?: l.ev) else l }) }
        }
        if (!stops && open != e.id && e.noteId != null && e.noteId != MeetingNotes.noteIdOf(master)) {
            runSuspendCatching { cal(e.calendarId).patch(e.calendarId, open, MeetingNotes.fields(e.noteId to e.noteTitle.orEmpty()), z, "none") }
        }
    }

    /** The repeat of [e] when it is a repeating event that still waits here (made offline) and goes to [start]: its days move along. */
    private fun waitingRepeat(e: CalEvent, start: Long, asDates: Boolean, to: ZoneId? = null): Map<String, JsonElement> {
        if (e.recurrence.isEmpty() || e.recurringEventId != null) return emptyMap()
        val z = zone()
        val own = EventExtras.zoneOf(e, z)
        val at = if (to != null) EventExtras.rezone(start, to, own) else start
        val lines = Recurrence.move(e.recurrence, e.start, at, asDates, own, z)
        val body = JsonObject(GoogleCalendarClient.times(at, at, asDates, own) + ("recurrence" to lines.toJson()))
        return mapOf("recurrence" to (if (to != null) EventExtras.inZone(body, own, to) else body).getValue("recurrence"))
    }

    /** Tasks linked to event [from] of [calendarId] (or to [also]) go to [to]: it got another id with another repeat. */
    private fun moveLinks(calendarId: String, from: String, to: String, also: String = from) {
        if (_planning.value.meetings.values.none { it.cal == calendarId && (it.ev == from || it.ev == also) }) return
        updatePlanning { p -> p.copy(meetings = p.meetings.mapValues { (_, l) -> if (l.cal == calendarId && (l.ev == from || l.ev == also)) l.copy(ev = to) else l }) }
    }

    /** Saves changes from the Afspraak or Tijdslot dialog. Tasks inside follow a new time. */
    suspend fun updateEvent(
        e: CalEvent,
        draft: EventDraft,
        notify: Boolean,
        slotProjectId: String? = null,
        slotTasks: List<Task>? = null,
        scope: SeriesScope = SeriesScope.THIS,
        quiet: Boolean = false,
        /** The slot's completed tasks as the dialog keeps them (null: as they are now). */
        slotDone: List<SlotDone>? = null,
        /** The tasks the slot had where [slotTasks] and [slotDone] come from; another one in it now was added elsewhere and stays. */
        slotKnown: Collection<String>? = null,
        /** For an undo: what the change that is taken back did to its tasks ([Slots.followBack]). */
        went: Map<String, Slots.Went> = emptyMap(),
    ): Boolean = if (slotTasks != null && isSlot(e)) {
        inTurn(e.id) { updateEventNow(e, draft, notify, slotProjectId, slotTasks, scope, quiet, slotDone, slotKnown, went) }
    } else {
        updateEventNow(e, draft, notify, slotProjectId, slotTasks, scope, quiet, slotDone, slotKnown, went)
    }

    private suspend fun updateEventNow(e: CalEvent, draft: EventDraft, notify: Boolean, slotProjectId: String?, slotTasks: List<Task>?, scope: SeriesScope, quiet: Boolean, slotDone: List<SlotDone>?, slotKnown: Collection<String>?, went: Map<String, Slots.Went>): Boolean {
        val z = zone()
        val before = _state.value.membership.members[e.key].orEmpty()
        val beforeDone = _state.value.membership.done[e.key].orEmpty()
        val send = if (notify) "all" else "none"
        val series = e.recurringEventId
        var seriesNow: JsonObject? = null
        // Another time zone for a series: worked out at the same clock times in the series' own (d),
        // then written in the new one ([EventExtras.inZone]).
        val newZone = EventExtras.zone(draft.timeZone)?.takeIf { !draft.allDay }
        var d = draft
        var was: ZoneId? = null
        if (newZone != null && series != null && scope != SeriesScope.THIS) {
            val master = try {
                cal(e.calendarId).raw(e.calendarId, series)
            } catch (ex: Exception) {
                report(ex, Service.GOOGLE)
                return false
            }
            seriesNow = master
            val own = Recurrence.zoneOf(master) ?: z
            if (own != newZone) {
                was = own
                d = draft.copy(start = EventExtras.rezone(draft.start, newZone, own), end = EventExtras.rezone(draft.end, newZone, own), timeZone = own.id)
            }
        }
        // Only what the dialog changed: a change made elsewhere since loading stays.
        val fields = GoogleCalendarClient.changedFields(e, d, z)
        // The event's project and own colour live on the Google event ([EventStyle]).
        draft.style?.let { fields.putAll(EventStyle.fields(e, it, ::projectColor)) }
        if (isSlot(e) && e.guests.isEmpty() && slotTasks != null) {
            val project = _settings.value.project(slotProjectId)
            if (project != null && project.id != e.projectId) fields.putAll(Slots.projectProp(project.id))
            // The completed tasks stay after the open ones; every task keeps its own length.
            val rest = (slotDone ?: doneOf(e, emptyList())).filter { d -> slotTasks.none { it.id == d.id } }
            val had = Slots.parse(e, _settings.value)
            // Another list or project only: the slot's text may have changed elsewhere since.
            if (project?.id != had.projectId || slotTasks.map { it.id } + rest.map { it.id } != had.taskIds) {
                val now = freshSlot(e)
                val info = Slots.parse(now, _settings.value)
                fun line(id: String, title: String, url: String, open: Boolean) = SlotLine(id, title, url, info.minutes[id] ?: had.minutes[id], open)
                val wanted = slotTasks.map { line(it.id, it.title, it.url, true) } + rest.map { line(it.id, it.title, it.url, false) }
                val known = slotKnown ?: had.taskIds
                fields["description"] = JsonPrimitive(Slots.withNotes(now.description, Slots.formatLines(project?.name, Slots.rebase(known, wanted, slotLines(e, now, info.taskIds)))))
            }
        }
        // As they are planned now: an undo brings the tasks of before the change it takes back.
        val kids = (slotTasks ?: _state.value.membership.members[e.key].orEmpty()).map(::currentTask)
        // An event that starts repeating, as Google answered it: the undo goes to it.
        var remade: CalEvent? = null
        val repeat = draft.repeat
        return try {
            // A changed guest list: kept attendees exactly as Google has them, new ones added.
            draft.guests?.let { g ->
                val source = if (series == null || scope == SeriesScope.THIS || repeat?.kind == EventRepeat.NONE) e.id else series
                // While a change of it waits here, the copy shown is the newest (audit 2026-12-22, round 17).
                val shown = _state.value.data.events.firstOrNull { it.key == e.key } ?: e
                fun here() = GoogleCalendarClient.rawEvent(shown, z).a("attendees")
                val now = if (source in outbox?.targets("google").orEmpty()) here() else try {
                    cal(e.calendarId).raw(e.calendarId, source).a("attendees")
                } catch (ex: ApiException) {
                    // Offline: from the list shown, as on the PC; the change waits in the queue. A series is never changed offline.
                    if (!ex.offline || source != e.id) throw ex
                    here()
                }
                fields["attendees"] = Guests.merge(now, g, Guests.of(e.attendees))
            }
            // The files too: one attached elsewhere since loading is kept (audit 2026-12-22, round 12).
            if (draft.attachments != null && fields.containsKey("attachments")) {
                val source = if (series == null || scope == SeriesScope.THIS || repeat?.kind == EventRepeat.NONE) e.id else series
                // While a change of it waits here, the copy shown is the newest (audit 2026-12-22, round 13).
                val waits = source in outbox?.targets("google").orEmpty()
                val now = (if (waits) null else runSuspendCatching { EventExtras.attachments(cal(e.calendarId).raw(e.calendarId, source)) }.getOrNull()) ?: e.attachments
                fields["attachments"] = EventExtras.attachmentsBody(EventExtras.rebase(e.attachments, draft.attachments, now))
            }
            // Own reminders keep the e-mail reminders Google has on the event ([EventReminders.others]).
            if (draft.reminders?.minutes != null && fields.containsKey("reminders")) {
                val source = if (series == null || scope == SeriesScope.THIS || repeat?.kind == EventRepeat.NONE) e.id else series
                fields["reminders"] = EventReminders.body(draft.reminders.minutes, EventReminders.others(cal(e.calendarId).raw(e.calendarId, source)))
            }
            // The times the event gets: a status event keeps those Google takes for it.
            fun time(key: String) = fields[key]?.let { o -> (o as? JsonObject).let { Dates.parse(it.s("dateTime") ?: it.s("date"), z) } }
            val start = time("start") ?: e.start
            val end = time("end") ?: e.end
            val asDates = (fields["start"] as? JsonObject)?.let { it.s("date") != null } ?: GoogleCalendarClient.asDates(e)
            when {
                series == null && repeat != null -> {
                    // Google asks the times and their time zone beside a rule.
                    val zone = if (asDates) z else newZone ?: runSuspendCatching { Recurrence.zoneOf(cal(e.calendarId).raw(e.calendarId, e.id)) }.getOrNull() ?: z
                    val at = EventRepeat.apply(repeat, start, end, start, asDates, zone)
                    fields.putAll(GoogleCalendarClient.times(at.start, at.end, asDates, zone))
                    fields["recurrence"] = at.lines.toJson()
                    remade = cal(e.calendarId).patch(e.calendarId, e.id, JsonObject(fields), z, send)
                    remade?.let(::replaceEvent)
                    // Its occurrences come from Google, each with its own id: the linked tasks go to the first, and back on undo.
                    val first = EventRepeat.instanceId(e.id, at.start, asDates, z)
                    if (at.lines != null) moveLinks(e.calendarId, e.id, first) else moveLinks(e.calendarId, EventRepeat.instanceId(e.id, e.start, GoogleCalendarClient.asDates(e), z), e.id)
                }
                series == null || scope == SeriesScope.THIS -> {
                    if (fields.containsKey("start")) fields.putAll(waitingRepeat(e, start, asDates, newZone))
                    cal(e.calendarId).patch(e.calendarId, e.id, JsonObject(fields), z, send)?.let(::replaceEvent)
                }
                scope == SeriesScope.ALL || Recurrence.isFirst(e, seriesNow ?: cal(e.calendarId).raw(e.calendarId, series).also { seriesNow = it }, z) -> {
                    // Keep the series' own first date: shift its master by as much as this instance moved.
                    val client = cal(e.calendarId)
                    val master = seriesNow ?: client.raw(e.calendarId, series)
                    val ms = Dates.parse(master.o("start").s("dateTime") ?: master.o("start").s("date"), z) ?: e.start
                    val stops = repeat?.kind == EventRepeat.NONE
                    val timed = fields.containsKey("start")
                    val wasDays = master.o("start").s("date") != null
                    val days = if (timed || stops) asDates else wasDays
                    // On the clock of the series' own time zone, which it keeps; days are this phone's.
                    val sz = Recurrence.zoneOf(master) ?: z
                    val clock = if (days) z else sz
                    val rules = EventRepeat.linesOf(master)
                    // This occurrence's place in the series, before and after.
                    val place = e.originalStart ?: e.start
                    val goes = EventRepeat.occurrenceAt(e, start, days, clock)
                    val own = if (timed) Recurrence.movedStart(rules, ms, place, goes, days, sz, z) else ms
                    val ownEnd = if (timed) {
                        Dates.shiftOnClock(own, start, end, clock)
                    } else {
                        Dates.parse(master.o("end").s("dateTime") ?: master.o("end").s("date"), z) ?: Dates.shiftOnClock(own, start, end, clock)
                    }
                    val skipped = if (!stops && (was != null || own != ms || days != wasDays)) client.skipped(e.calendarId, series, z) else emptyList()
                    // The days in the repeat rule, and those left out, move along with the first date.
                    val moved = Recurrence.move(Recurrence.withSkipped(rules, skipped, wasDays, z), place, goes, days, sz, z)
                    var open = goes
                    val all = LinkedHashMap(fields)
                    if (timed) all.putAll(GoogleCalendarClient.times(own, ownEnd, days, clock))
                    if (timed && moved != rules || skipped.isNotEmpty()) all["recurrence"] = moved.toJson()
                    if (repeat != null) {
                        // Another rule for the whole series. One that stops repeating stays as the event that was open.
                        val at = EventRepeat.apply(repeat, if (stops) start else own, if (stops) end else ownEnd, open, days, clock, moved)
                        if (stops) all.putAll(GoogleCalendarClient.occurrenceBody(master, client.raw(e.calendarId, e.id), JsonObject(fields)))
                        all.putAll(GoogleCalendarClient.times(at.start, at.end, days, clock))
                        all["recurrence"] = at.lines.toJson()
                        // Its first day under the new rule may be a later one.
                        open = EventRepeat.apply(repeat, open, open, open, days, clock).start
                    }
                    val body = was?.let { from ->
                        // The same clock times: only the zone changes, so the series' own times and rule are written again.
                        val base = listOf("start", "end", "recurrence").mapNotNull { k -> master[k]?.let { k to it } }.toMap()
                        EventExtras.inZone(JsonObject(base + all), from, newZone!!)
                    } ?: JsonObject(all)
                    client.patch(e.calendarId, series, body, z, send)
                    val change = EventRepeat.Change(series, place, goes, days, clock, was?.let { newZone }, lines = rules, zone = sz)
                    val openId = if (stops) series else EventRepeat.instanceId(series, if (was != null && !days) EventExtras.rezone(open, clock, newZone!!) else open, days, z)
                    renameOccurrences(e, master, change, openId, stops)
                }
                else -> splitSeries(e, seriesNow ?: cal(e.calendarId).raw(e.calendarId, series), JsonObject(fields), send, repeat, newZone.takeIf { was != null })
            }
            var moves = emptyMap<String, Slots.Went>()
            if (!draft.allDay && (isSlot(e) || !e.allDay)) {
                // A slot's or event's tasks: one it held moves along with it; one added in the dialog
                // joins it at its own time when that lies inside, else at its times ([Slots.joinPlan]).
                val held = kids.filter { Slots.inWindow(it, e.start, e.end, z) }
                moves = followSlot(held, e.start, e.end, draft.start, draft.end, went)
                for (t in kids - held.toSet()) {
                    val p = Slots.joinPlan(t, draft.start, draft.end, z)
                    if (p != Planning.planOf(t, z)?.copy(noEnd = Planning.noEnd(t))) planTask(currentTask(t), p, keepHosts = true, quiet = true)
                }
            } else if (!draft.allDay) for (t in kids) {
                val p = Planning.planOf(t, z)
                if (p == null || p.start != draft.start || p.end != draft.end) planTask(t, Plan(draft.start, draft.end, false), keepHosts = true, quiet = true)
            }
            // Google makes the occurrences of another rule or time; the ones shown here still have the old one.
            // Not waited for: the change is saved.
            if (repeat != null || (series != null && scope != SeriesScope.THIS)) this.scope.launch { reloadRange() }
            if (!quiet) {
                // Undo writes the old values back, for one event (not a series) whose guest list stayed.
                val back = if (series == null || scope == SeriesScope.THIS) UndoEdits.eventDraft(e, draft) else null
                val undo: (suspend () -> Unit)? = if (back == null) {
                    null
                } else {
                    {
                        val now = _state.value.data.events.firstOrNull { it.key == e.key } ?: remade ?: e
                        // Takes back what was added or taken out here only.
                        val files = draft.attachments?.let { EventExtras.rebase(it, e.attachments, now.attachments) }
                        val oldProject = if (slotTasks != null) Slots.parse(e, _settings.value).projectId else null
                        updateEvent(now, if (files == null) back else back.copy(attachments = files), notify, oldProject, before.takeIf { slotTasks != null }, quiet = true, slotDone = beforeDone, slotKnown = slotTasks?.let { l -> l.map { it.id } + (slotDone ?: beforeDone).map { it.id } }, went = moves)
                        Unit
                    }
                }
                _notices.emit(Notice.EventSaved(undo))
            }
            true
        } catch (ex: Exception) {
            report(ex, Service.GOOGLE)
            false
        }
    }

    /** The meeting notes [e] can link: from the database of project [projectId], that day first ([MeetingNotes]). */
    suspend fun meetingNoteChoices(e: CalEvent, projectId: String?): List<NoteChoice> {
        val cfg = MeetingNotes.ofProject(_settings.value.projects, projectId) ?: return emptyList()
        if (demo != null) return emptyList()
        val z = zone()
        return MeetingNotes.rank(notion.account(cfg.acct).query(cfg.db, null, MeetingNotes.sorts(cfg), maxPages = 1), cfg, Dates.dayOf(e.start, z), z)
    }

    /**
     * Links [note] (id to title) to [e], or unlinks it (null). It lives on your own copy of the
     * event, so the guests are never told; "Ongedaan maken" puts the old link back.
     */
    suspend fun setMeetingNote(e: CalEvent, note: Pair<String, String>?, quiet: Boolean = false): Boolean {
        val before = e.noteId?.let { it to e.noteTitle.orEmpty() }
        return try {
            cal(e.calendarId).patch(e.calendarId, e.id, MeetingNotes.fields(note), zone(), "none")?.let(::replaceEvent)
            if (!quiet) {
                _notices.emit(
                    Notice.NoteChanged(if (note != null) "linked" else "unlinked") {
                        setMeetingNote(currentEvent(e), before, quiet = true)
                        Unit
                    },
                )
            }
            true
        } catch (ex: Exception) {
            report(ex, Service.GOOGLE)
            false
        }
    }

    /**
     * A new meeting note for [e] in the database of project [projectId]: title, date, the guests
     * who are Notion people, and in the body a link to the event and the guest list. Then linked
     * to the event. "Ongedaan maken" archives the note and puts the old link back.
     */
    suspend fun createMeetingNote(e: CalEvent, projectId: String?, untitled: String, eventLabel: String, guestsLabel: String): Boolean {
        val cfg = MeetingNotes.ofProject(_settings.value.projects, projectId) ?: return false
        if (demo != null) return false
        val before = e.noteId?.let { it to e.noteTitle.orEmpty() }
        val client = notion.account(cfg.acct)
        val z = zone()
        val page = try {
            val guests = MeetingNotes.guests(e)
            val people = if (cfg.people != null && guests.isNotEmpty()) MeetingNotes.peopleFor(guests, runCatching { client.users() }.getOrDefault(emptyList())) else emptyList()
            client.createPage(cfg.db, MeetingNotes.properties(cfg, e, people, untitled, z), children = MeetingNotes.body(e, eventLabel, guestsLabel))
        } catch (ex: Exception) {
            report(ex, Service.NOTION)
            return false
        }
        val id = page.s("id") ?: return false
        return try {
            cal(e.calendarId).patch(e.calendarId, e.id, MeetingNotes.fields(id to e.title.ifEmpty { untitled }), z, "none")?.let(::replaceEvent)
            _notices.emit(
                Notice.NoteChanged("created") {
                    runSuspendCatching { client.archivePage(id) }.onFailure { report(it as? Exception ?: throw it, Service.NOTION) }
                    setMeetingNote(currentEvent(e), before, quiet = true)
                    Unit
                },
            )
            true
        } catch (ex: Exception) {
            // Not linked: a note nobody can reach stays behind otherwise, one more at every try.
            withContext(NonCancellable) { runCatching { client.archivePage(id) } }
            report(ex, Service.GOOGLE)
            false
        }
    }

    private fun currentEvent(e: CalEvent): CalEvent = _state.value.data.events.firstOrNull { it.key == e.key } ?: e

    /**
     * "Deze en volgende": a new series starts at [e] with [fields] applied, for the occurrences the
     * old one had left, then the old series ends before [e]. The new one is made first, so a
     * failure never leaves the series cut short without its second half. It keeps the series' time
     * zone. Without a new time it starts where the series had [e] and is as long as the series: an
     * occurrence moved on its own before stays the exception it was. [repeat]: the rule it goes on with. [to]: another
     * time zone for the new series, at the same clock times.
     */
    private suspend fun splitSeries(e: CalEvent, master: JsonObject, fields: JsonObject, send: String, repeat: EventRepeat.Rule? = null, to: ZoneId? = null) {
        val masterId = e.recurringEventId ?: return
        val z = zone()
        val client = cal(e.calendarId)
        val rules = master.a("recurrence").mapNotNull { (it as? JsonPrimitive)?.content }
        // A series that ends after a number of times: how many came before, else when the last one is.
        val starts = if (Recurrence.hasCount(rules)) client.instanceStarts(e.calendarId, masterId, z) else null
        // Where the occurrence stands in the series, also when it was moved on its own before.
        val at = e.originalStart ?: e.start
        // One that stops repeating is the occurrence that was open, with its own text, guests and time.
        val stops = repeat?.kind == EventRepeat.NONE
        val asDates = master.o("start").s("date") != null
        val before = starts?.takeIf { !Recurrence.hasExtraDates(rules) }?.let { Recurrence.occurrencesBefore(it, at) }
        val last = starts?.maxOrNull()?.let { Recurrence.until(it, asDates, z) }
        val sz = Recurrence.zoneOf(master) ?: z
        fun time(o: JsonObject?) = Dates.parse(o.s("dateTime") ?: o.s("date"), z)
        val edited = fields.o("start")
        val start = (if (edited != null) time(edited) else if (stops) e.start else at) ?: e.start
        val end = if (edited != null) {
            time(fields.o("end")) ?: e.end
        } else if (stops) {
            e.end
        } else {
            Dates.shiftOnClock(at, time(master.o("start")) ?: at, time(master.o("end")) ?: at, sz)
        }
        val days = if (edited != null) edited.s("date") != null else if (stops) GoogleCalendarClient.asDates(e) else asDates
        val clock = if (days) z else sz
        val skipped = if (stops) emptyList() else client.skipped(e.calendarId, masterId, z)
        val rest = Recurrence.continueFrom(Recurrence.withSkipped(rules, skipped, asDates, z), before, last, at, asDates, if (asDates) z else sz)
        val moved = Recurrence.move(rest, at, start, days, sz, z)
        val next = if (repeat != null) {
            val rule = EventRepeat.following(repeat, rules, rest, Instant.ofEpochMilli(at).atZone(if (asDates) z else sz).toLocalDateTime(), if (asDates) z else sz)
            EventRepeat.apply(rule, start, end, start, days, clock, moved)
        } else {
            EventRepeat.Applied(start, end, moved)
        }
        val times = GoogleCalendarClient.times(next.start, next.end, days, clock)
        val source = if (stops) client.raw(e.calendarId, e.id) else master
        val whole = GoogleCalendarClient.followingBody(source, times, JsonObject(fields - "start" - "end"), next.lines.orEmpty())
        val body = (if (next.lines == null) JsonObject(whole - "recurrence") else whole).let { if (to != null) EventExtras.inZone(it, sz, to) else it }
        val made = client.insertRaw(e.calendarId, body, z, send)
        try {
            client.patch(e.calendarId, masterId, jsonOf("recurrence" to Recurrence.endBefore(rules, at, asDates, z)), z, send)
        } catch (ex: Exception) {
            if (made != null) runSuspendCatching { client.delete(e.calendarId, made.id, send) }
            throw ex
        }
        if (made == null) return
        val open = if (next.lines == null) made.id else EventRepeat.instanceId(made.id, if (to != null && !days) EventExtras.rezone(next.start, sz, to) else next.start, days, z)
        renameOccurrences(e, master, EventRepeat.Change(made.id, at, start, days, clock, to, after = at, lines = rules, zone = sz), open, stops)
    }

    /**
     * A deleted event comes back as it was, with everything Google knows about it and under its own
     * id, so the task [links] to it still fit. Only when Google has really lost it a new copy is made,
     * and the links go to that one. [fields]: changes to write with it. When the change has to wait
     * (offline), the whole event waits under its own id: Google may never have had it (made and
     * deleted offline), and the outbox writes it over the one that is there otherwise. Windows: reviveEvent.
     */
    private suspend fun reviveEvent(e: CalEvent, links: Map<String, MeetingLink> = emptyMap(), fields: Map<String, JsonElement> = emptyMap()) {
        try {
            val back = try {
                val patched = cal(e.calendarId).patch(e.calendarId, e.id, JsonObject(mapOf("status" to JsonPrimitive("confirmed")) + fields), zone())
                if (outbox?.targets("google")?.containsKey(e.id) == true) {
                    val z = zone()
                    val days = GoogleCalendarClient.asDates(e)
                    val times = GoogleCalendarClient.times(e.start, e.end, days, if (days) z else EventExtras.zoneOf(e, z))
                    val whole = GoogleCalendarClient.followingBody(GoogleCalendarClient.rawEvent(e, z), times, JsonObject(fields), e.recurrence).let { if (e.recurrence.isEmpty()) it - "recurrence" else it }
                    cal(e.calendarId).insertRaw(e.calendarId, JsonObject(whole + mapOf("id" to JsonPrimitive(e.id), "status" to JsonPrimitive("confirmed"))), z)
                } else {
                    patched
                }
            } catch (ex: ApiException) {
                if (!ex.notFound) throw ex
                val draft = EventDraft(
                    e.title, e.start, e.end, GoogleCalendarClient.asDates(e), e.description.ifEmpty { null }, e.location.ifEmpty { null }, e.free,
                    colorId = e.colorId,
                    timeZone = EventExtras.zone(e.timeZone)?.id,
                    recurrence = e.recurrence,
                    visibility = e.visibility,
                    conference = e.conference,
                    rights = e.rights,
                    attachments = e.attachments,
                    statusType = e.eventType.takeIf { StatusEvents.isStatus(e) },
                    status = StatusEvents.of(e),
                )
                cal(e.calendarId).insert(e.calendarId, draft, zone(), extra = fields)
            } ?: return
            eventEdits.record(clock(), removeKey = e.key, put = back)
            if (links.isNotEmpty()) updatePlanning { it.copy(meetings = it.meetings + links.mapValues { (_, l) -> l.copy(cal = back.calendarId, ev = back.id) }) }
            _state.update { st ->
                val d = st.data.copy(events = st.data.events.filterNot { it.key == back.key } + back)
                st.copy(data = d, membership = membershipOf(d))
            }
        } catch (ex: Exception) {
            report(ex, Service.GOOGLE)
        }
    }

    suspend fun deleteEvent(e: CalEvent, notify: Boolean, scope: SeriesScope = SeriesScope.THIS, quiet: Boolean = false): Boolean = try {
        val send = if (notify) "all" else "none"
        val series = e.recurringEventId
        val links = _planning.value.meetings.filterValues { it.cal == e.calendarId && it.ev == e.id }
        when {
            series == null || scope == SeriesScope.THIS -> cal(e.calendarId).delete(e.calendarId, e.id, send)
            scope == SeriesScope.ALL -> cal(e.calendarId).delete(e.calendarId, series, send)
            else -> {
                // A series deleted elsewhere (404/410) only leaves the view, as on the PC.
                val master = try {
                    cal(e.calendarId).raw(e.calendarId, series)
                } catch (ex: ApiException) {
                    if (!ex.notFound) throw ex
                    null
                }
                // From the first occurrence on is the whole series: a rule can't end before it starts.
                if (master != null && Recurrence.isFirst(e, master, zone())) {
                    cal(e.calendarId).delete(e.calendarId, series, send)
                } else if (master != null) {
                    val rules = master.a("recurrence").mapNotNull { (it as? JsonPrimitive)?.content }
                    cal(e.calendarId).patch(e.calendarId, series, jsonOf("recurrence" to Recurrence.endBefore(rules, e.originalStart ?: e.start, master.o("start").s("date") != null, zone())), zone(), send)
                }
            }
        }
        eventEdits.record(
            clock(),
            removeKey = e.key,
            series = series?.takeIf { scope != SeriesScope.THIS }?.let { e.calendarId to it },
            seriesFrom = (e.originalStart ?: e.start).takeIf { scope == SeriesScope.FOLLOWING },
        )
        _state.update { st ->
            val gone = { x: CalEvent ->
                x.key == e.key || (
                    series != null && x.calendarId == e.calendarId && x.recurringEventId == series &&
                        (scope == SeriesScope.ALL || (scope == SeriesScope.FOLLOWING && (x.originalStart ?: x.start) >= (e.originalStart ?: e.start)))
                    )
            }
            val d = st.data.copy(events = st.data.events.filterNot(gone), ahead = st.data.ahead.filterNot(gone))
            st.copy(data = d, membership = membershipOf(d))
        }
        // Undo only puts back a single event without guests.
        val undo: (suspend () -> Unit)? = if (series == null && e.guests.isEmpty()) {
            { reviveEvent(e, links) }
        } else {
            null
        }
        if (!quiet) _notices.emit(Notice.EventDeleted(undo))
        true
    } catch (ex: Exception) {
        report(ex, Service.GOOGLE)
        false
    }

    /** Answers an invitation (Ja / Nee / Misschien): accepted, declined or tentative. */
    suspend fun respond(e: CalEvent, response: String): Boolean = try {
        val shown = _state.value.data.events.firstOrNull { it.key == e.key } ?: e
        val waits = e.id in outbox?.targets("google").orEmpty()
        cal(e.calendarId).respond(e.calendarId, e.id, response, zone(), GoogleCalendarClient.rawEvent(shown, zone()).a("attendees"), waits)?.let(::replaceEvent)
        _notices.emit(Notice.Responded)
        true
    } catch (ex: Exception) {
        report(ex, Service.GOOGLE)
        false
    }

    // ---------------------------------------------------------------- quick add

    /**
     * A new task in a project's Notion database or ClickUp list (quick add, share target).
     * [link] goes in the page body (Notion), the description (ClickUp) or under the [notes] (Google Tasks,
     * the only service that takes notes here). [deadlineMinute] is the
     * deadline's time of day, where it can have one ([newTaskDates]).
     */
    suspend fun createTask(projectId: String, sourceKey: String, title: String, link: String?, deadline: java.time.LocalDate?, plan: Plan?, fields: List<ExtraDef> = emptyList(), fieldValues: Map<String, String> = emptyMap(), deadlineMinute: Int? = null, notes: String = ""): Task? {
        val p = _settings.value.project(projectId) ?: return null
        val src = p.sources.firstOrNull { it.key == sourceKey } ?: return null
        val z = zone()
        return try {
            val values = Planning.values(plan, z)
            fun due(zone: ZoneId) = NewKinds.deadlineValue(deadline, deadlineMinute, zone)
            // What Planner keeps itself of a new task's dates (TaskDates).
            fun keepOwn(made: Task, model: DateModel) {
                if (plan != null && model.planWhere == TaskDates.PLANNER) updatePlanning { it.copy(plans = it.plans + (TaskDates.planKey(made) to values)) }
                if (deadline != null && model.dueWhere == TaskDates.PLANNER) updatePlanning { TaskDates.withDeadline(it, made, due(z)) }
            }
            val task = when (src) {
                is NotionSource -> {
                    val client = notion.account(src.acct)
                    // Offline: the schema as last loaded, so the new page can wait in the outbox.
                    val sc = try {
                        client.schema(src.db)
                    } catch (e: ApiException) {
                        if (e.offline) _state.value.data.schemas[NotionClient.dashless(src.db)] ?: throw e else throw e
                    }
                    val dates = sc.fields(src)
                    val planProp = dates.planning
                    val dlProp = dates.deadline
                    // The maker is the assignee (Wim, 2026-12-12), as for ClickUp below.
                    val props = LinkedHashMap<String, JsonElement>(NotionClient.withMeAssigned(ExtraFields.properties(fields, fieldValues, z), src, sc, notionMe(src.acct)))
                    props[sc.titleProp] = NotionClient.titleValue(title)
                    if (deadline != null && dlProp != null) props[dlProp] = NotionClient.dateValue(NewKinds.deadlineValue(deadline, deadlineMinute, z), null)
                    if (plan != null && planProp != null) props[planProp] = NotionClient.dateValue(values.ps, values.pe)
                    val page = client.createPage(src.db, JsonObject(props), link)
                    val model = TaskDates.model(src, dates)
                    NotionClient.parseTask(page, sc, src, p.id)
                        ?.also { keepOwn(it, model) }
                        ?.let { TaskDates.withModel(it, model, _planning.value) }
                }
                is ClickUpSource -> {
                    if (src.level != "list") return null
                    val fields = LinkedHashMap<String, JsonElement>()
                    fields["name"] = JsonPrimitive(title)
                    link?.let { fields["description"] = JsonPrimitive(it) }
                    val cuUser = clickUpUser(src.acct)
                    fields.putAll(ClickUpClient.assigneeFields(cuUser?.id))
                    val cuZone = zoneOf(cuUser)
                    val model = TaskDates.model(src)
                    if (plan != null && model.planField != null) fields.putAll(ClickUpClient.dateFields(model.planField, values.ps, cuZone))
                    if (due(cuZone) != null && model.dueField != null) fields.putAll(ClickUpClient.dateFields(model.dueField, due(cuZone), cuZone))
                    val created = clickup.account(src.acct).createTask(src.id, JsonObject(fields))
                    ClickUpClient.parseTask(created, src, p.id, null, cuZone)
                        ?.let { if (it.listId == null) it.copy(listId = src.id) else it }
                        ?.also { keepOwn(it, model) }
                        ?.let { TaskDates.withModel(it, model, _planning.value) }
                }
                is GoogleTasksSource -> {
                    // Google's date is the planning or the deadline. A time and Google's own deadline
                    // follow through Google Tasks times.
                    val model = TaskDates.model(src)
                    val date = if (model.planField == TaskDates.DATE) values.ps else if (model.dueField == TaskDates.DATE) due(z) else null
                    val ownDeadline = if (model.planField == TaskDates.DEADLINE_FIELD) values.ps?.let { GtaskTimes.dayAndTime(it, z)?.first } else deadline?.toString()?.takeIf { model.dueField == TaskDates.DEADLINE_FIELD }
                    val created = gtasks.account(src.acct).create(src.id, title, GoogleTasks.newNotes(notes, link), GoogleTasks.dueFor(date, z))
                    val id = created.s("id").orEmpty()
                    // What the Tasks API can't hold goes to Google through Google Tasks times, never into Planner's plans.
                    val timed = date?.takeIf { !Dates.isDateOnly(it) }?.let { GtaskTimes.dayAndTime(it, z) }
                    var savedDeadline: String? = null
                    if ((timed != null || ownDeadline != null) && id.isNotEmpty()) {
                        val client = gtaskTimesClient
                        val email = googleTimesEmail(src.acct)
                        // Made offline: the task waits here with its day; its time and deadline can't wait along.
                        if (client != null && email != null && !Outbox.isTempId(id)) {
                            // One after the other: each write goes on from the task's last version in Google.
                            if (timed != null) toGoogle(Notice::GoogleTimeFailed) { client.setTime(id, timed.first, timed.second, z.id, email) }
                            if (ownDeadline != null && toGoogle(Notice::GoogleDeadlineFailed) { client.setDeadline(id, ownDeadline, z.id, email) }) savedDeadline = ownDeadline
                            loadGtaskTimes(force = true)
                        } else {
                            if (timed != null) _notices.emit(Notice.GoogleDayOnly)
                            if (ownDeadline != null) _notices.emit(Notice.GoogleDeadlineFailed(GttError.OTHER))
                        }
                    }
                    GoogleTasks.parseTask(created, src.id, src, p.id, null)
                        ?.also { keepOwn(it, model) }
                        ?.let { t -> TaskDates.withModel(savedDeadline?.let { t.copy(gDeadline = it) } ?: t, model, _planning.value) }
                        ?.let { GtaskTimes.withGoogleTime(it, gttIndex, z) }
                }
            }
            if (task != null) {
                // A load under way, or one whose service doesn't list the task yet, doesn't take it away again.
                taskEdits.record(clock(), task.id, task, made = true)
                _state.update { st ->
                    val d = st.data.copy(tasks = st.data.tasks.filter { it.id != task.id } + task)
                    st.copy(data = d, membership = membershipOf(d))
                }
            }
            // Ongedaan maken takes the new task away again (spec 4.4, as the PC); one still waiting to
            // be sent (offline) has nothing to take away yet.
            _notices.emit(Notice.TaskCreated(task, if (task != null && !Outbox.isTempId(task.rawId) && canDelete(task)) ({ deleteTask(currentTask(task)); Unit }) else null))
            task
        } catch (e: Exception) {
            report(e, when (src) {
                is NotionSource -> Service.NOTION
                is ClickUpSource -> Service.CLICKUP
                is GoogleTasksSource -> Service.GOOGLE
            })
            null
        }
    }

    /** One write of a new Google task through Google Tasks times; the task itself is made, so a failure is only told ([failed]). */
    private suspend fun toGoogle(failed: (GttError) -> Notice, write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        _notices.emit(failed((e as? GtaskTimesException)?.kind ?: GttError.OTHER))
        false
    }

    /** The address Google Tasks times writes the lists of the Google account [acct] with; null when it can't. */
    fun googleTimesEmail(acct: String?): String? =
        GtaskTimes.emailOf(_gtaskTimes.value, accounts.accounts(Service.GOOGLE).associate { it.acct to it.label }, acct ?: Accounts.MAIN)

    /** What the new-task form asks for a task in this source ([NewKinds.newTaskDates]). */
    suspend fun newTaskDates(projectId: String, sourceKey: String): NewKinds.NewTaskDates {
        val src = _settings.value.project(projectId)?.sources?.firstOrNull { it.key == sourceKey } ?: return NewKinds.newTaskDates(null)
        if (src !is NotionSource) return NewKinds.newTaskDates(src, times = src is GoogleTasksSource && googleTimesEmail(src.acct) != null)
        val sc = _state.value.data.schemas[NotionClient.dashless(src.db)] ?: runCatching { notion.account(src.acct).schema(src.db) }.getOrNull()
        return NewKinds.newTaskDates(src, sc?.fields(src))
    }

    /** The other properties a new task in a Notion database can get on the new-task form (NewKinds.taskFieldDefs); none for ClickUp. */
    suspend fun newTaskFields(projectId: String, sourceKey: String): List<ExtraDef> {
        val src = _settings.value.project(projectId)?.sources?.firstOrNull { it.key == sourceKey } as? NotionSource ?: return emptyList()
        val sc = _state.value.data.schemas[NotionClient.dashless(src.db)] ?: runCatching { notion.account(src.acct).schema(src.db) }.getOrNull() ?: return emptyList()
        val dates = sc.fields(src)
        val client = notion.account(src.acct)
        // A relation field picks from the related database's open pages (Wim, 2026-12-04).
        return NewKinds.taskFieldDefs(timeProps(sc), setOf(sc.titleProp, dates.planning, dates.deadline)).map { d ->
            val db = d.relationDb
            if (d.type != "relation" || db == null) return@map d
            try {
                d.copy(options = cachedOptions("rel:${src.acct}:$db") { client.relationPages(db) })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                d
            }
        }
    }

    /**
     * The titles of related Notion pages ([keys]: page key to the Notion account to read it with),
     * for the relation filters and the task screen. At most 60 pages, 4 at a time; a page that
     * can't be read is left out (it stays unnamed).
     */
    suspend fun pageTitles(keys: Map<String, String?>): Map<String, String> = coroutineScope {
        if (demo != null) return@coroutineScope emptyMap()
        val out = java.util.concurrent.ConcurrentHashMap<String, String>()
        for (chunk in keys.entries.take(60).chunked(4)) {
            chunk.map { (key, acct) ->
                async {
                    try {
                        out[key] = NotionProps.pageTitle(notion.account(acct).page(key))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Stays unnamed.
                    }
                }
            }.awaitAll()
        }
        out.toMap()
    }

    // ---------------------------------------------------------------- task properties

    /** The source a task was loaded from (its account), or null when it left the settings. */
    private fun sourceOf(task: Task): TaskSource? = _settings.value.project(task.projectId)?.sources?.firstOrNull { it.key == task.sourceKey }

    private fun notionFor(task: Task): NotionClient = notion.account(sourceOf(task)?.acct)

    private fun clickupFor(task: Task): ClickUpClient = clickup.account(sourceOf(task)?.acct)

    private fun gtasksFor(task: Task): GoogleTasksClient = gtasks.account(sourceOf(task)?.acct)

    /** The Notion client of a project's time database account. */
    private fun notionOf(cfg: TimeConfig): NotionClient = notion.account(cfg.acct)

    suspend fun notionPage(task: Task): JsonObject? {
        if (demo != null) return schemaFor(task)?.let { demo.page(task, it) }
        return runCatching { notionFor(task).page(task.id) }.getOrNull()
    }

    /** A Notion task's page text for the task form, read-only (NotionBlocks); null when Notion can't give it. */
    suspend fun notionBody(task: Task): NotionBlocks.Body? {
        if (demo != null || task.kind != SourceKind.NOTION) return null
        return runCatching {
            val data = notionFor(task).blocks(task.id)
            NotionBlocks.body(data.a("results").mapNotNull { it as? JsonObject }, data.b("has_more") == true)
        }.getOrNull()
    }

    /** A ClickUp task's details for the task form (ClickUpDetails), or null when ClickUp can't give them. */
    suspend fun clickUpDetails(task: Task): ClickUpDetails.Details? {
        if (demo != null || task.kind != SourceKind.CLICKUP) return null
        return runCatching { ClickUpDetails.of(clickupFor(task).taskDetails(task.rawId), clickUpZone(task)) }.getOrNull()
    }

    suspend fun schemaFor(task: Task): NotionSchema? {
        val db = (task.sourceKey.removePrefix("notion:")).takeIf { task.kind == SourceKind.NOTION } ?: return null
        val known = _state.value.data.schemas[NotionClient.dashless(db)]
        return known ?: runCatching { notionFor(task).schema(db) }.getOrNull()
    }

    /** The deadline of [updated] into the planning document, where Planner keeps [task]'s and it changed. */
    private fun keepDeadline(task: Task, updated: Task) {
        if (task.dueIn == TaskDates.PLANNER && updated.deadlineFull != task.deadlineFull) updatePlanning { TaskDates.withDeadline(it, task, updated.deadlineFull) }
    }

    /** Writes Notion properties of a task and reloads it. */
    suspend fun updateNotionTask(task: Task, properties: JsonObject, updated: Task, revert: JsonObject? = null): Boolean {
        writes++
        replaceTask(updated)
        return try {
            if (properties.isNotEmpty()) notionFor(task).updatePage(task.id, properties)
            keepDeadline(task, updated)
            _notices.emit(Notice.TaskSaved(revert?.let { r -> { updateNotionTask(updated, r, task) } }))
            true
        } catch (e: Exception) {
            replaceTask(task)
            report(e, Service.NOTION)
            false
        } finally {
            wrote()
        }
    }

    suspend fun updateClickUpTask(task: Task, fields: JsonObject, updated: Task, revert: JsonObject? = null): Boolean {
        writes++
        replaceTask(updated)
        return try {
            if (fields.isNotEmpty()) clickupFor(task).updateTask(task.rawId, fields)
            keepDeadline(task, updated)
            _notices.emit(Notice.TaskSaved(revert?.let { r -> { updateClickUpTask(updated, r, task) } }))
            true
        } catch (e: Exception) {
            replaceTask(task)
            report(e, Service.CLICKUP)
            false
        } finally {
            wrote()
        }
    }

    /**
     * Saves a Google Tasks task's title and notes ([fields] as Google wants them) and, when
     * [writeDeadline], its deadline [deadline] (a day, a moment or null) where its source keeps it
     * ([TaskDates]); shows [updated] at once; [revert] undoes the title and notes from the snackbar.
     */
    suspend fun updateGoogleTask(task: Task, fields: JsonObject, updated: Task, revert: JsonObject? = null, writeDeadline: Boolean = false, deadline: String? = null): Boolean {
        val list = task.listId ?: return false
        writes++
        replaceTask(updated)
        return try {
            val own = task.dueIn == TaskDates.PLANNER
            // Nothing of a task the Tasks API can't change is written (Wim, 2026-12-04: what can't
            // be written to the service is read-only); only what Planner keeps itself.
            if (task.gOnly && (fields.isNotEmpty() || !own)) {
                replaceTask(task)
                refuse(Notice.ReadOnlyPlanning)
                return false
            }
            var shown = updated.copy(deadline = task.deadline, deadlineFull = task.deadlineFull, gDeadline = task.gDeadline)
            replaceTask(shown)
            val body = JsonObject(fields - "due")
            if (body.isNotEmpty()) gtasksFor(task).patch(list, task.rawId, body)
            if (writeDeadline && deadline != (task.deadlineFull ?: task.deadline)) {
                shown = when {
                    own -> TaskDates.dueOn(shown, deadline).also { keepDeadline(task, it) }
                    task.dueField == TaskDates.DATE -> inTurn(planKeyOf(task)) { writeDateDeadline(task, shown, list, deadline) } ?: return false
                    // Google's own deadline goes only through Google Tasks times: the Tasks API ignores it.
                    else -> if (inTurn(planKeyOf(task)) { writeGoogleDeadline(task, deadline) }) TaskDates.dueOn(shown, deadline).copy(gDeadline = deadline) else return false
                }
                replaceTask(shown)
            }
            _notices.emit(Notice.TaskSaved(revert?.let { r -> { updateGoogleTask(shown, r, task, writeDeadline = writeDeadline, deadline = task.deadlineFull ?: task.deadline) } }))
            true
        } catch (e: Exception) {
            replaceTask(task)
            report(e, Service.GOOGLE)
            false
        } finally {
            wrote()
        }
    }

    /** Google tasks completed here since the start: gone from the lists, so their hidden (snoozed) reminders find them here. */
    val doneHere = java.util.concurrent.ConcurrentHashMap<String, Task>()

    /**
     * Writes Google's date as [task]'s deadline: the day through the Tasks API, with a time (or taking
     * one off) through Google Tasks times. [shown] with it, or null when Google didn't take it.
     */
    private suspend fun writeDateDeadline(task: Task, shown: Task, list: String, deadline: String?): Task? {
        val z = zone()
        val access = deadlineAccess(task)
        if (access == GtaskTimes.Access.NONE) {
            refuse(Notice.ReadOnlyPlanning)
            return null
        }
        val dayTime = deadline?.let { GtaskTimes.dayAndTime(it, z) }
        val value = if (access == GtaskTimes.Access.DAY) dayTime?.first else deadline
        val timed = value != null && !Dates.isDateOnly(value)
        if (value != null && (timed || currentTask(task).gTime != null)) {
            if (!writeGoogleTime(task, value)) return null
        } else gtasksFor(task).patch(list, task.rawId, JsonObject(mapOf("due" to GoogleTasks.dueFor(value, z))))
        return TaskDates.dueOn(shown, value).copy(serviceDate = dayTime?.first, gTime = dayTime?.second.takeIf { timed })
    }

    /** Marks a Google Tasks task completed: it leaves the lists; "Ongedaan maken" sets it back to needsAction and reloads. */
    suspend fun completeGoogleTask(task: Task): Boolean {
        if (task.done) return false
        if (task.gOnly) return completeOccurrence(task)
        val list = task.listId ?: return false
        writes++
        removeTask(task)
        return try {
            gtasksFor(task).patch(list, task.rawId, JsonObject(mapOf("status" to JsonPrimitive("completed"))))
            doneHere[task.id] = task.copy(statusGroup = "complete")
            val gid = gttDone(task)
            _notices.emit(Notice.TaskCompleted { reopenGoogleTask(task, gid) })
            true
        } catch (e: Exception) {
            replaceOrAdd(task)
            report(e, Service.GOOGLE)
            false
        } finally {
            wrote()
        }
    }

    /**
     * Ticks off one occurrence of a repeating Google task that only Google's sync service shows,
     * through the Planner server; the rest of the series stays. "Ongedaan maken" opens it again.
     */
    private suspend fun completeOccurrence(task: Task): Boolean {
        val client = gtaskTimesClient ?: return false
        val email = gttIndex?.byId?.get(task.rawId)?.email
        writes++
        removeTask(task)
        return try {
            val version = client.setDone(task.rawId, true, email)
            gttDone(task)
            _notices.emit(Notice.TaskCompleted { reopenOccurrence(task, email, version) })
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            replaceOrAdd(task)
            refuse(Notice.GoogleDoneFailed((e as? GtaskTimesException)?.kind ?: GttError.OTHER))
            // Google may have taken it all the same: show what it holds.
            loadGtaskTimes(force = true)
            false
        } finally {
            wrote()
        }
    }

    private suspend fun reopenOccurrence(task: Task, email: String?, version: Long?) {
        try {
            gtaskTimesClient?.setDone(task.rawId, false, email, version)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            refuse(Notice.GoogleDoneFailed((e as? GtaskTimesException)?.kind ?: GttError.OTHER))
            return
        }
        gttDone(task, done = false)
        replaceOrAdd(task)
        loadGtaskTimes(force = true)
    }

    /** Whether [task] can be ticked off from Planner ([TaskCompletion.can]). */
    fun canComplete(task: Task): Boolean {
        val schema = if (task.kind == SourceKind.NOTION) _state.value.data.schemas[NotionClient.dashless(task.sourceKey.removePrefix("notion:"))] else null
        return TaskCompletion.can(task, schema)
    }

    /** The statuses to ask for before ticking [task] off: none is set for its Notion database and its Complete group has several ([TaskCompletion.askFor]). */
    fun completeChoices(task: Task): List<String> {
        if (task.kind != SourceKind.NOTION) return emptyList()
        val schema = _state.value.data.schemas[NotionClient.dashless(task.sourceKey.removePrefix("notion:"))]
        return TaskCompletion.askFor(task, schema, sourceOf(task) as? NotionSource)
    }

    /**
     * Ticks [task] off in its service (the one entry point for the task screen, Taken, the widgets
     * and the watch; the caller asks for confirmation first): Google Tasks completed, Notion the
     * status chosen for the database ([status], asked when none was set, is kept as its "Status bij
     * voltooien"), ClickUp the list's done (else closed) status. The task leaves the lists at once;
     * "Ongedaan maken" sets the old status back.
     */
    suspend fun completeTask(task: Task, status: String? = null): Boolean {
        if (task.kind == SourceKind.GTASKS) return completeGoogleTask(task)
        if (task.done) return false
        if (demo != null) {
            removeTask(task)
            _notices.emit(Notice.TaskCompleted { replaceOrAdd(task) })
            return true
        }
        writes++
        return try {
            when (task.kind) {
                SourceKind.NOTION -> {
                    val schema = schemaFor(task)
                    val source = sourceOf(task) as? NotionSource
                    val done = TaskCompletion.notionDone(schema, status ?: source?.doneStatus)
                    if (schema == null || done == null || !TaskCompletion.can(task, schema)) return false
                    // The status asked for becomes the database's choice, on every device.
                    if (status != null && source != null && source.doneStatus != done) rememberDoneStatus(task, done)
                    val (fwd, back) = TaskCompletion.notionProps(schema, task, done)
                    val opt = schema.statusOptions.firstOrNull { it.name == done }
                    val updated = task.copy(status = done, statusGroup = "complete", statusColor = opt?.color ?: task.statusColor)
                    replaceTask(updated)
                    notionFor(task).updatePage(task.id, fwd)
                    _notices.emit(Notice.TaskCompleted { replaceOrAdd(updated); updateNotionTask(updated, back, task) })
                }
                else -> {
                    val list = task.listId ?: return false
                    val done = TaskCompletion.clickUpDone(clickupFor(task).statuses(list)) ?: return false
                    val updated = task.copy(status = done.name, statusGroup = done.type, statusColor = done.color ?: task.statusColor)
                    replaceTask(updated)
                    clickupFor(task).updateTask(task.rawId, JsonObject(mapOf("status" to JsonPrimitive(done.name))))
                    val old = task.status
                    _notices.emit(Notice.TaskCompleted(old?.let { o -> { replaceOrAdd(updated); updateClickUpTask(updated, JsonObject(mapOf("status" to JsonPrimitive(o))), task) } }))
                }
            }
            true
        } catch (e: Exception) {
            replaceOrAdd(task)
            report(e, if (task.kind == SourceKind.NOTION) Service.NOTION else Service.CLICKUP)
            false
        } finally {
            wrote()
        }
    }

    /** Keeps [done] as the "Status bij voltooien" of [task]'s Notion source (synced settings). */
    private fun rememberDoneStatus(task: Task, done: String) {
        updateSettings { st ->
            st.copy(projects = st.projects.map { p ->
                if (p.id != task.projectId) p else p.copy(sources = p.sources.map { src -> if (src is NotionSource && src.key == task.sourceKey) src.copy(doneStatus = done) else src })
            })
        }
    }

    /** Puts [task] back as it was, also when it had left the lists. */
    private fun replaceOrAdd(task: Task) {
        // A load that doesn't list it yet (it was complete a moment ago) keeps it.
        if (_state.value.data.tasks.none { it.id == task.id }) taskEdits.record(clock(), task.id, task, made = true)
        taskEdits.record(clock(), task.id, task)
        _state.update { st ->
            val tasks = if (st.data.tasks.any { it.id == task.id }) st.data.tasks.map { if (it.id == task.id) task else it } else st.data.tasks + task
            val d = st.data.copy(tasks = tasks)
            st.copy(data = d, membership = membershipOf(d))
        }
    }

    private suspend fun reopenGoogleTask(task: Task, gid: String) {
        val list = task.listId ?: return
        try {
            // Google keeps the completion date; clear it with the status.
            gtasksFor(task).patch(list, task.rawId, JsonObject(mapOf("status" to JsonPrimitive("needsAction"), "completed" to JsonNull)))
        } catch (e: Exception) {
            report(e, Service.GOOGLE)
            return
        }
        // Back in the lists at once, then reloaded for the range on screen.
        doneHere.remove(task.id)
        gttDone(task, done = false, known = gid)
        replaceOrAdd(task)
        val (from, to) = lastWindow ?: _state.value.data.let { it.rangeFrom to it.rangeTo }
        refresh(from, to, manual = true, keepAll = lastKeepAll)
    }

    /**
     * Deletes a task in its service: a Notion page goes to Notion's trash, a ClickUp or Google
     * Tasks task is deleted. Its planning in Planner, its line in a time slot and its meeting link go too.
     */
    suspend fun deleteTask(task: Task): Boolean {
        if (!canDelete(task)) return false
        val hostKey = _state.value.membership.hostOf[task.id]
        val members = hostKey?.let { _state.value.membership.members[it] }.orEmpty()
        writes++
        removeTask(task)
        return try {
            when (task.kind) {
                SourceKind.NOTION -> notionFor(task).archivePage(task.id)
                SourceKind.CLICKUP -> clickupFor(task).deleteTask(task.rawId)
                SourceKind.GTASKS -> gtasksFor(task).delete(task.listId!!, task.rawId).also { gttDone(task) }
            }
            // The service first: a refused delete leaves the task in its slot (as on Windows and the web).
            event(hostKey)?.takeIf { isSlot(it) }?.let { leaveSlot(it, task, members) }
            updatePlanning { doc -> TaskDates.withoutTask(doc, task) }
            _notices.emit(Notice.TaskDeleted)
            true
        } catch (e: Exception) {
            replaceOrAdd(task)
            report(
                e,
                when (task.kind) {
                    SourceKind.NOTION -> Service.NOTION
                    SourceKind.CLICKUP -> Service.CLICKUP
                    SourceKind.GTASKS -> Service.GOOGLE
                },
            )
            false
        } finally {
            wrote()
        }
    }

    /** Whether [task] can be deleted from the task screen (a repeating task only Google's sync service shows can't). */
    fun canDelete(task: Task): Boolean = when (task.kind) {
        SourceKind.GTASKS -> !task.gOnly && task.listId != null
        else -> true
    }

    /** The lists of one Google account (the list picker in Settings; null = the main account). */
    suspend fun googleTaskLists(acct: String? = null): List<GTaskList> = gtasks.account(acct).lists()

    suspend fun clickUpStatuses(task: Task) = if (demo != null) emptyList() else task.listId?.let { runCatching { clickupFor(task).statuses(it) }.getOrNull() }.orEmpty()

    suspend fun clickUpMembers(task: Task) = if (demo != null) demo.people() else task.listId?.let { runCatching { clickupFor(task).listMembers(it) }.getOrNull() }.orEmpty()

    /** The people of the Notion workspace of [task]. */
    suspend fun notionUsers(task: Task) = if (demo != null) demo.people() else runCatching { notionFor(task).users() }.getOrDefault(emptyList())

    /** Names of people seen per service account ("notion:<acct>"), kept while the app runs. */
    private val knownPeople = java.util.concurrent.ConcurrentHashMap<String, List<Person>>()

    /**
     * Everyone the task screen can name and choose for [task]: the service's users (Notion's
     * workspace members, the ClickUp list's members), then people known only from tasks of the
     * same account (Notion guests, people who left), never an id (Wim, 2026-12-05).
     */
    suspend fun taskPeople(task: Task): List<Person> {
        val acct = sourceOf(task)?.acct
        val key = "${task.kind}:${acct ?: ""}"
        val listed = if (task.kind == SourceKind.NOTION) notionUsers(task) else clickUpMembers(task)
        val seen = _state.value.data.tasks.filter { it.kind == task.kind && sourceOf(it)?.acct == acct }.flatMap { it.people }
        val merged = People.merge(listed, task.people + seen + knownPeople[key].orEmpty())
        knownPeople[key] = merged
        return merged
    }

    /** The zone ClickUp shows date-only values of [task] in (its account's). */
    fun clickUpZone(task: Task): ZoneId = zoneOf(_state.value.data.clickupUsers[sourceOf(task)?.acct ?: Accounts.FIRST])

    private fun zoneOf(user: CuUser?): ZoneId = user?.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone()

    // ---------------------------------------------------------------- time tracking

    fun runningEntry(): TimeEntry? = _state.value.data.running

    /** Whether any timer runs, in Notion or in Toggl. */
    fun timerRuns(): Boolean = runningEntry() != null || _state.value.toggl.any { it.running }

    private val starting = Mutex()

    /**
     * Runs [start] for a ▶ outside the app (widget, watch), one at a time: a second tap while the
     * first is still being sent does nothing (null), or it would start a second timer (audit
     * 2026-12-22, round 13). The app's own buttons have their guard in the view model.
     */
    suspend fun <T : Any> startOnce(start: suspend () -> T): T? {
        if (!starting.tryLock()) return null
        return try {
            start()
        } finally {
            starting.unlock()
        }
    }

    /**
     * A timer change pushed from Windows or the website (RemoteTimer): changes the entries here
     * only, never Notion. True when something changed.
     */
    fun applyRemoteTimer(event: RemoteTimerEvent): Boolean {
        var changed = false
        replaceEntries { list ->
            val next = RemoteTimer.apply(list, event, { id -> _settings.value.project(id)?.time?.ready == true }, clock(), _state.value.data.activeTimerId)
            changed = next != null
            next ?: list
        }
        return changed
    }

    /**
     * Reads the running entry [entryId] again from Notion and keeps what it says, so its extra fields
     * are known also when the timer was started or filled in on another device (a timer push carries
     * no extra fields). Returns the entry as it is now, or the entry already known when Notion can't
     * be read or no longer calls it running (the next refresh handles a stop elsewhere); null when
     * no such timer runs here.
     */
    suspend fun reloadEntry(entryId: String): TimeEntry? {
        val known = _state.value.data.entries.firstOrNull { it.id == entryId && it.running } ?: return null
        if (demo != null || known.readOnly) return known
        val cfg = _settings.value.project(known.projectId)?.time ?: return known
        val fresh = try {
            TimeTracking.parseEntry(notionOf(cfg).page(entryId), cfg, known.projectId, zone())
        } catch (e: Exception) {
            null
        }?.takeIf { it.running } ?: return known
        replaceEntries { list -> list.map { if (it.id == entryId && it.running) fresh.copy(id = it.id, url = fresh.url ?: it.url) else it } }
        return _state.value.data.entries.firstOrNull { it.id == entryId && it.running }
    }

    /** Changes the entries; the same change reaches the copy of an entry in "Recent". */
    private fun replaceEntries(transform: (List<TimeEntry>) -> List<TimeEntry>) {
        _state.update { st ->
            val entries = transform(st.data.entries)
            // Noted before it shows: a load that lands in between lays it over what it brings ([setLoaded]).
            entryEdits.record(clock(), st.data.entries, entries)
            val byId = entries.associateBy { it.id }
            val ids = st.data.entries.map { it.id }.toSet()
            // An entry dropped from the list (deleted, gone) leaves Recent too; an edited one is updated there.
            val recent = st.data.recent.mapNotNull { r -> byId[r.id] ?: r.takeIf { it.id !in ids } }
            st.copy(data = st.data.copy(entries = entries, recent = recent))
        }
    }

    /** Changes the loaded Toggl entries and what is shown of them. */
    private fun replaceToggl(transform: (List<TogglRawEntry>) -> List<TogglRawEntry>) {
        _state.update { st ->
            val after = transform(st.data.togglRaw)
            togglEdits.record(clock(), st.data.togglRaw, after)
            val d = st.data.copy(togglRaw = after)
            st.copy(data = d, toggl = togglOf(d))
        }
    }

    private suspend fun statusType(cfg: TimeConfig): String {
        val sc = _state.value.data.schemas[NotionClient.dashless(cfg.db)] ?: runCatching { notionOf(cfg).schema(cfg.db) }.getOrNull()
        return sc?.prop(cfg.status)?.type ?: "status"
    }

    private fun timeProps(sc: NotionSchema) = sc.props.map { TimeFields.Prop(it.name, it.type, it.options.map { o -> o.name }, it.relationDb) }

    /** The extra fields of a time config with their live types (no options). */
    private suspend fun extraTypes(cfg: TimeConfig): List<ExtraDef> {
        if (cfg.extraProps.isEmpty()) return emptyList()
        val sc = _state.value.data.schemas[NotionClient.dashless(cfg.db)] ?: notionOf(cfg).schema(cfg.db)
        return ExtraFields.defs(cfg.extraProps, timeProps(sc)).first
    }

    private suspend fun cachedOptions(key: String, load: suspend () -> List<Pair<String, String>>): List<Pair<String, String>> {
        optionCache[key]?.takeIf { clock() - it.first < 5 * Dates.MINUTE }?.let { return it.second }
        return lastKnownOptions(key, load).also { optionCache[key] = clock() to it }
    }

    /** [load], kept in the offline copy; without a connection the list that loaded last ([PlannerData.options]). */
    private suspend fun lastKnownOptions(key: String, load: suspend () -> List<Pair<String, String>>): List<Pair<String, String>> {
        val kept = _state.value.data.options[key]
        val list = optionsOrKept(kept, load)
        if (list !== kept && kept != list) {
            _state.update { it.copy(data = it.data.copy(options = it.data.options + (key to list))) }
            saveCache()
        }
        return list
    }

    /** What the timer forms show for a project's extra fields. */
    data class ExtraInfo(val defs: List<ExtraDef>, val missing: Int, val optionsFailed: Boolean = false, val failed: Boolean = false)

    /** A project's extra fields with their options: select/status from the schema, people and related pages from Notion. */
    suspend fun extraInfo(projectId: String): ExtraInfo {
        val cfg = _settings.value.project(projectId)?.time ?: return ExtraInfo(emptyList(), 0)
        return extraInfo(cfg)
    }

    /** The extra fields of [cfg] with their options (also for a time database still being edited in Settings). */
    suspend fun extraInfo(cfg: TimeConfig): ExtraInfo {
        if (cfg.extraProps.isEmpty()) return ExtraInfo(emptyList(), 0)
        val client = notionOf(cfg)
        val sc = extraSchema(_state.value.data.schemas[NotionClient.dashless(cfg.db)]) { client.schema(cfg.db) }
            ?: return ExtraInfo(emptyList(), cfg.extraProps.size, failed = true)
        val (defs, missing) = ExtraFields.defs(cfg.extraProps, timeProps(sc))
        var optionsFailed = false
        val full = defs.map { d ->
            try {
                when {
                    d.type == "people" -> d.copy(options = cachedOptions("users:${cfg.acct}") { client.users().map { it.id to it.name.ifBlank { it.email ?: it.id } } })
                    d.type == "relation" && d.relationDb != null -> d.copy(options = cachedOptions("rel:${d.relationDb}") { client.relationPages(d.relationDb) })
                    else -> d
                }
            } catch (e: Exception) {
                optionsFailed = true
                d
            }
        }
        return ExtraInfo(full, missing, optionsFailed)
    }

    /** The defs of [projectId] without options (for checks at Stop); empty when Notion can't be reached. */
    suspend fun extraDefs(projectId: String): List<ExtraDef> {
        val cfg = _settings.value.project(projectId)?.time ?: return emptyList()
        return runCatching { extraTypes(cfg) }.getOrDefault(emptyList())
    }

    /**
     * Starts a timer (the running one, if any, has to be stopped first by the caller), now or at
     * [start] ("Starttijd"), with its [extraValues].
     */
    suspend fun startTimer(projectId: String, description: String, task: Task?, opdrachtId: String?, start: Long? = null, extraValues: Map<String, String> = emptyMap(), taskPageId: String? = null): TimeEntry? {
        val p = _settings.value.project(projectId)
        val cfg = p?.time?.takeIf { it.ready } ?: return null.also { _notices.emit(Notice.TimeNotSetUp) }
        val now = start ?: clock()
        val z = zone()
        val taskId = task?.takeIf { it.kind == SourceKind.NOTION }?.id ?: taskPageId
        return try {
            val extra = if (extraValues.isEmpty()) emptyMap() else ExtraFields.properties(extraTypes(cfg), extraValues, z)
            val title = TimeTracking.newEntryTitle(description, task?.title)
            val page = notionOf(cfg).createPage(cfg.db, TimeTracking.startProperties(cfg, statusType(cfg), title, now, taskId, opdrachtId, z, extra, _settings.value.dateFormat))
            val entry = TimeTracking.parseEntry(page, cfg, p.id, z)
                ?: TimeEntry(Slots.notionId(page.s("id").orEmpty()) ?: "", p.id, title, now, null, true, listOfNotNull(taskId), extraValues = extraValues)
            recentlyStarted[entry.id] = clock()
            replaceEntries { it + entry.copy(running = true, end = null) }
            justMade(entry.copy(running = true, end = null))
            // The new timer is this device's timer, also when other timers still run.
            _state.update { st -> st.copy(data = st.data.copy(activeTimerId = entry.id)) }
            entry
        } catch (e: Exception) {
            report(e, Service.NOTION)
            null
        }
    }

    /**
     * Saves time that already ended (the new-timer form with an end, Wim 2026-12-06), as the web
     * app's `createEntry`: no rounding, done at once, with the linked task, opdracht and extra fields.
     */
    suspend fun createEntry(projectId: String, description: String, start: Long, end: Long, task: Task? = null, opdrachtId: String? = null, extraValues: Map<String, String> = emptyMap()): Boolean {
        val p = _settings.value.project(projectId)
        val cfg = p?.time?.takeIf { it.ready } ?: return false.also { _notices.emit(Notice.TimeNotSetUp) }
        val z = zone()
        val taskId = task?.takeIf { it.kind == SourceKind.NOTION }?.id
        return try {
            val extra = if (extraValues.isEmpty()) emptyMap() else ExtraFields.properties(extraTypes(cfg), extraValues, z)
            val title = TimeTracking.newEntryTitle(description, task?.title)
            val page = notionOf(cfg).createPage(cfg.db, TimeTracking.entryProperties(cfg, statusType(cfg), title, start, end, z, _settings.value.dateFormat, taskId, opdrachtId, extra))
            val entry = TimeTracking.parseEntry(page, cfg, p.id, z)?.copy(running = false)
                ?: TimeEntry(Slots.notionId(page.s("id").orEmpty()) ?: "", p.id, title, start, end, false, listOfNotNull(taskId), extraValues = extraValues)
            replaceEntries { it + entry }
            justMade(entry)
            _state.update { st -> st.copy(data = st.data.copy(recent = TimeTracking.mergeRecent(listOf(listOf(entry), st.data.recent)))) }
            _notices.emit(Notice.TimerCreated)
            true
        } catch (e: Exception) {
            report(e, Service.NOTION)
            false
        }
    }

    /** Stops [entry] now or at [end] ("Stoppen om"), rounded the same way; [extraValues] are written with it. */
    suspend fun stopTimer(entry: TimeEntry, opdrachtId: String?, description: String? = null, end: Long? = null, extraValues: Map<String, String>? = null, quiet: Boolean = false): Boolean {
        val pressed = clock()
        fun listed() = _state.value.data.entries.firstOrNull { it.id == entry.id }
        val shown = listed()
        return inTurn(entry.id) {
            // A start saved while this waited for its turn is the one it ends with, unless another was typed for the stop.
            val now = listed()?.takeIf { it.running && shown?.start == entry.start }
            stopTimerNow(if (now != null) entry.copy(start = now.start) else entry, opdrachtId, description, end ?: pressed, extraValues, quiet)
        }
    }

    private suspend fun stopTimerNow(entry: TimeEntry, opdrachtId: String?, description: String?, stopEnd: Long, extraValues: Map<String, String>?, quiet: Boolean): Boolean {
        val cfg = _settings.value.project(entry.projectId)?.time ?: return false
        // Only what was changed here is written: the page may have changed on another device since the last refresh.
        val known = _state.value.data.entries.firstOrNull { it.id == entry.id } ?: entry
        val fresh = known.takeIf { it.stopped } ?: freshEntry(entry, cfg)
        if (fresh != null && !fresh.running && fresh.end != null) {
            // Stopped here or on another device already: that stop stays.
            replaceEntries { list -> list.map { if (it.id == entry.id) fresh.copy(id = it.id, url = fresh.url ?: it.url) else it } }
            recentlyStarted.remove(entry.id)
            // What was filled in here is still written, beside that stop.
            val text = description?.takeIf { it.trim() != known.description }
            val opdracht = opdrachtId?.takeIf { it !in known.opdrachtIds }
            val extra = extraValues?.filter { (k, v) -> known.extraValues[k] != v }.orEmpty()
            if (text != null || opdracht != null || extra.isNotEmpty()) {
                return saveEntryNow(fresh.copy(id = entry.id, url = fresh.url ?: entry.url), fresh.start, fresh.end, text, opdracht, quiet = quiet, givenExtra = extra)
            }
            if (!quiet) _notices.emit(Notice.TimerStopped(null))
            return true
        }
        val now = TimeTracking.atStop(known, entry, fresh)
        val (s, e) = TimeTracking.stopTimes(now.start, stopEnd, cfg.roundingMinutes)
        return saveEntryNow(
            now,
            s,
            e,
            description?.takeIf { it.trim() != known.description },
            opdrachtId?.takeIf { it !in now.opdrachtIds },
            stopping = true,
            givenExtra = extraValues?.filter { (k, v) -> known.extraValues[k] != v },
            quiet = quiet,
        )
    }

    /** [entry] was just made in Notion: the loads its query doesn't list it in yet keep it. */
    private fun justMade(entry: TimeEntry) {
        if (Outbox.isTempId(entry.id)) return
        val at = clock()
        entryEdits.sent(at, "", entry, until = at + TimeTracking.RECENT_MS)
    }

    /** Whether a change of [entry] waits here to be sent to Notion. */
    private fun waits(entry: TimeEntry): Boolean =
        Outbox.isTempId(entry.id) || outbox?.targets("notion").orEmpty().keys.any { (Slots.notionId(it) ?: it) == entry.id }

    /** What [page], Notion's answer to a write, says of the fields Planner writes; null when that write waits here. */
    private fun seenAfter(page: JsonObject, cfg: TimeConfig, entry: TimeEntry): JsonObject? {
        if (waits(entry)) return null
        return TimeTracking.parseEntry(page, cfg, entry.projectId, zone())?.seen?.takeIf { !it.o("properties").isNullOrEmpty() }
    }

    /** [props] for [entry]'s page with what its fields hold beside what the form shows ([KeepRest]); its times are written whole. */
    private fun withRest(entry: TimeEntry?, cfg: TimeConfig, props: JsonObject): JsonObject =
        KeepRest.keep(props, entry?.seen.o("properties")?.let { JsonObject(it - cfg.date) })

    /** Notion took the change of [before] into [after]: its query can still answer the old entry for a moment. */
    private fun entrySaved(before: TimeEntry, after: TimeEntry) {
        val at = clock()
        entryEdits.saved(at, after, before, until = at + TimeTracking.RECENT_MS)
    }

    private val TimeEntry.stopped: Boolean get() = !running && end != null

    /**
     * [TimeTracking.stoppedMeanwhile] for an edit of [entry], which ran when it was opened: stopped
     * here since, or on another device.
     */
    private suspend fun stoppedSince(entry: TimeEntry, start: Long, cfg: TimeConfig): Pair<TimeEntry, Long>? {
        if (!entry.running) return null
        val here = _state.value.data.entries.firstOrNull { it.id == entry.id }?.takeIf { it.stopped }
        val (now, from) = TimeTracking.stoppedMeanwhile(entry, start, here ?: freshEntry(entry, cfg)) ?: return null
        val stopped = now.copy(id = entry.id, url = now.url ?: entry.url)
        replaceEntries { list -> list.map { if (it.id == entry.id) stopped else it } }
        return stopped to from
    }

    /** A time entry as Notion has it now; null when that can't be told within 4 s or a change of it waits here. */
    private suspend fun freshEntry(entry: TimeEntry, cfg: TimeConfig): TimeEntry? {
        if (demo != null || entry.readOnly || Outbox.isTempId(entry.id)) return null
        if (outbox?.targets("notion").orEmpty().keys.any { (Slots.notionId(it) ?: it) == entry.id }) return null
        return withTimeoutOrNull(FRESH_MS) {
            try {
                TimeTracking.parseEntry(notionOf(cfg).page(entry.id), cfg, entry.projectId, zone())
            } catch (e: ApiException) {
                null
            } catch (e: NotSignedInException) {
                null
            }
        }
    }

    /**
     * Saves an edited entry (Tijd dialog, running or not) or the stop of a running one. An edit
     * writes the description, the range, the extra values and, when [opdrachtId] is not null, the
     * opdracht ("" clears it); it keeps the status. A stop also writes the done status. A page
     * that is gone in Notion is dropped here with [Notice.PageGone]; a failed stop offers a retry.
     * An edit writes only what differs from [entry], as it was opened: the rest may have changed on
     * another device since.
     */
    suspend fun saveEntry(
        entry: TimeEntry,
        start: Long,
        end: Long?,
        description: String?,
        opdrachtId: String?,
        stopping: Boolean = false,
        quiet: Boolean = false,
        extraValues: Map<String, String>? = null,
        back: JsonObject? = null,
    ): Boolean {
        val before = shownEntry(entry.id)
        // What an autosave wrote while this one waited for its turn counts as the old text.
        return inTurn(entry.id) { saveEntryNow(TimeTracking.writtenMeanwhile(entry, before, shownEntry(entry.id)), start, end, description, opdrachtId, stopping, quiet, extraValues, back) }
    }

    private fun shownEntry(id: String) = _state.value.data.let { d -> d.entries.firstOrNull { it.id == id } ?: d.recent.firstOrNull { it.id == id } }

    private suspend fun saveEntryNow(
        entry: TimeEntry,
        start: Long,
        end: Long?,
        givenDescription: String?,
        givenOpdracht: String?,
        stopping: Boolean = false,
        quiet: Boolean = false,
        givenExtra: Map<String, String>? = null,
        back: JsonObject? = null,
    ): Boolean {
        val cfg = _settings.value.project(entry.projectId)?.time ?: return false
        val description = givenDescription?.takeIf { stopping || it.trim() != entry.description }
        val opdrachtId = givenOpdracht?.takeIf { stopping || it != entry.opdrachtIds.firstOrNull().orEmpty() }
        val extraValues = givenExtra?.filter { (k, v) -> v != entry.extraValues[k].orEmpty() }?.takeIf { it.isNotEmpty() }
        if (!stopping && end == null) {
            stoppedSince(entry, start, cfg)?.let { (now, from) ->
                recentlyStarted.remove(entry.id)
                // The changes, on the entry as it was stopped.
                return writeEntry(now, cfg, from, now.end, description, opdrachtId, false, quiet, extraValues)
            }
        }
        return writeEntry(entry, cfg, start, end, description, opdrachtId, stopping, quiet, extraValues, back)
    }

    /**
     * Writes the fields given (not null) of [entry], and its range when that changed or with a stop.
     * [back] (an undo): the properties as they were, also what no form shows.
     */
    private suspend fun writeEntry(entry: TimeEntry, cfg: TimeConfig, start: Long, end: Long?, description: String?, opdrachtId: String?, stopping: Boolean, quiet: Boolean, extraValues: Map<String, String>?, back: JsonObject? = null): Boolean {
        val session = signOuts
        val times = stopping || start != entry.start || end != entry.end
        if (!times && description == null && opdrachtId == null && extraValues == null) return true
        val z = zone()
        // What was loaded since the form opened stays shown.
        val shown = _state.value.data.entries.firstOrNull { it.id == entry.id }
        val base = if (stopping || shown == null || shown.running != entry.running) entry else shown
        val updated = base.copy(
            start = if (times) start else base.start,
            end = if (times) end else base.end,
            running = if (times) end == null else base.running,
            // A stopped timer gets the database's "done" status (or "Gefactureerd"), as written below.
            status = if (stopping && end != null) cfg.stoppedStatus.ifEmpty { null } ?: base.status else base.status,
            invoiced = if (stopping && end != null) cfg.invoiced.isNotEmpty() && cfg.stoppedStatus == cfg.invoiced else base.invoiced,
            description = description?.trim() ?: base.description,
            opdrachtIds = when (opdrachtId) {
                null -> base.opdrachtIds
                "" -> emptyList()
                else -> listOf(opdrachtId)
            },
            extraValues = base.extraValues + extraValues.orEmpty(),
        )
        replaceEntries { list -> list.map { if (it.id == entry.id) updated else it } }
        return try {
            val extra = if (extraValues.isNullOrEmpty()) emptyMap() else ExtraFields.properties(extraTypes(cfg), extraValues, z, clear = true)
            val props = if (stopping && end != null) {
                TimeTracking.stopProperties(cfg, statusType(cfg), start, end, description, opdrachtId, z, extra, _settings.value.dateFormat)
            } else {
                TimeTracking.editProperties(cfg, description, updated.start, end, opdrachtId, z, extra, writeDate = times, dateFormat = _settings.value.dateFormat)
            }
            val kept = withRest(base, cfg, props)
            val all = JsonObject(kept + back.orEmpty().filterKeys { it in kept || it in extraValues.orEmpty() })
            // While an earlier change of it waits here, Notion's copy ([TimeEntry.seen]) is older than what this one replaces.
            val behind = waits(entry)
            val seen = seenAfter(notionOf(cfg).updatePage(entry.id, all), cfg, entry)
            val saved = if (seen != null) updated.copy(seen = seen) else updated
            // Signed out meanwhile: nothing to keep for the next account.
            if (session != signOuts) return true
            if (seen != null) replaceEntries { list -> list.map { if (it.id == entry.id) it.copy(seen = seen) else it } }
            // Deleted here meanwhile: nothing to keep.
            if (!entryEdits.isDeleted(entry.id)) entrySaved(base, saved)
            if (stopping) {
                recentlyStarted.remove(entry.id)
                recentlyStopped[entry.id] = clock() to saved
                // The stopped entry is the newest in Recent at once.
                _state.update { st -> st.copy(data = st.data.copy(recent = TimeTracking.mergeRecent(listOf(listOf(saved), st.data.recent)))) }
            }
            if (!quiet) {
                // A running timer's edit and a stop get no undo (the timer goes on or is stopped).
                val undo: (suspend () -> Unit)? = if (stopping || entry.running || end == null) {
                    null
                } else {
                    {
                        // Compared with what was saved, not with what is shown: a load may still have brought the old text.
                        val were = if (behind) null else KeepRest.restored(all.keys - cfg.date, base.seen.o("properties"))
                        saveEntry(saved, if (times) entry.start else saved.start, if (times) entry.end else saved.end, description?.let { entry.description }, opdrachtId?.let { entry.opdrachtIds.firstOrNull() ?: "" }, quiet = true, extraValues = extraValues?.keys?.associateWith { entry.extraValues[it] ?: "" }, back = were)
                        Unit
                    }
                }
                // "Ongedaan maken" after a stop lets the timer run on from its own start (Wim, 2026-12-19).
                _notices.emit(if (stopping) Notice.TimerStopped(if (entry.running) ({ resumeEntry(entry) }) else null) else Notice.TimerSaved(undo))
            }
            true
        } catch (e: Exception) {
            replaceEntries { list -> list.map { if (it.id == entry.id) base else it } }
            when {
                (e as? ApiException)?.notFound == true -> pageGone(entry)
                stopping -> _notices.emit(Notice.StopFailed { stopTimer(entry, opdrachtId, description, end, extraValues) })
                else -> report(e, Service.NOTION)
            }
            false
        }
    }

    /**
     * Saves part of a running timer while it is edited (description, start, extra fields and/or [opdrachtId], "" clears it),
     * without a notice: the Tijd dialog keeps what is being typed.
     */
    suspend fun autoSave(entry: TimeEntry, description: String? = null, start: Long? = null, extraValues: Map<String, String>? = null, opdrachtId: String? = null): Boolean =
        inTurn(entry.id) { autoSaveNow(entry, description, start, extraValues, opdrachtId) }

    private suspend fun autoSaveNow(entry: TimeEntry, description: String?, start: Long?, extraValues: Map<String, String>?, opdrachtId: String?): Boolean {
        val cfg = _settings.value.project(entry.projectId)?.time ?: return false
        if (start != null) {
            stoppedSince(entry, start, cfg)?.let { (now, from) ->
                recentlyStarted.remove(entry.id)
                return writeEntry(now, cfg, from, now.end, description, opdrachtId, stopping = false, quiet = true, extraValues = extraValues)
            }
        }
        val z = zone()
        return try {
            val extra = if (extraValues.isNullOrEmpty()) emptyMap() else ExtraFields.properties(extraTypes(cfg), extraValues, z, clear = true)
            // As it is shown now: an autosave just before this one changed what the page holds.
            val was = shownEntry(entry.id) ?: entry
            val page = notionOf(cfg).updatePage(entry.id, withRest(was, cfg, TimeTracking.editProperties(cfg, description, start ?: entry.start, null, opdrachtId, z, extra, writeDate = start != null, dateFormat = _settings.value.dateFormat)))
            val seen = seenAfter(page, cfg, entry)
            replaceEntries { list ->
                list.map {
                    if (it.id != entry.id) it else it.copy(
                        description = description?.trim() ?: it.description,
                        start = start ?: it.start,
                        extraValues = if (extraValues != null) it.extraValues + extraValues else it.extraValues,
                        opdrachtIds = if (opdrachtId != null) listOf(opdrachtId).filter(String::isNotEmpty) else it.opdrachtIds,
                        seen = seen ?: it.seen,
                    )
                }
            }
            shownEntry(entry.id)?.let { entrySaved(was, it) }
            true
        } catch (e: Exception) {
            if ((e as? ApiException)?.notFound == true) pageGone(entry) else report(e, Service.NOTION)
            false
        }
    }

    /** The entry's page is gone in Notion (deleted or no longer shared): forget it here and say so. */
    private suspend fun pageGone(entry: TimeEntry) {
        recentlyStarted.remove(entry.id)
        replaceEntries { list -> list.filter { it.id != entry.id } }
        refuse(Notice.PageGone)
    }

    suspend fun deleteEntry(entry: TimeEntry): Boolean = try {
        try {
            notion.account(_settings.value.project(entry.projectId)?.time?.acct).archivePage(entry.id)
        } catch (e: ApiException) {
            // Already gone in Notion: it leaves the list all the same, as on the PC.
            if (!e.notFound) throw e
        }
        replaceEntries { list -> list.filter { it.id != entry.id } }
        clock().let { at -> entryEdits.deleted(at, entry, until = at + TimeTracking.RECENT_MS) }
        _state.update { st -> st.copy(data = st.data.copy(recent = st.data.recent.filter { it.id != entry.id })) }
        _notices.emit(Notice.EntryDeleted)
        true
    } catch (e: Exception) {
        report(e, Service.NOTION)
        false
    }

    /** Active options of the project's `opdracht` relation, narrowed to the task's own when it has them. */
    suspend fun opdrachtOptions(projectId: String, task: Task?): List<Pair<String, String>> {
        val cfg = _settings.value.project(projectId)?.time ?: return emptyList()
        val rel = cfg.opdracht ?: return emptyList()
        return try {
            val client = notionOf(cfg)
            val timeSchema = client.schema(cfg.db)
            val target = timeSchema.prop(rel)?.relationDb ?: return emptyList()
            val sc = client.schema(target)
            val pages = client.query(target, NotionClient.openFilter(sc), maxPages = 3)
            var options = pages.mapNotNull { pg ->
                val id = Slots.notionId(pg.s("id").orEmpty()) ?: return@mapNotNull null
                id to to.wim.planner.data.model.NotionProps.plainText(pg.o("properties").o(sc.titleProp))
            }
            if (task != null && task.kind == SourceKind.NOTION) {
                val taskSchema = schemaFor(task)
                val page = notionFor(task).page(task.id)
                val own = taskSchema?.props?.filter { it.type == "relation" && it.relationDb?.let(NotionClient::dashless) == NotionClient.dashless(target) }
                    ?.flatMap { to.wim.planner.data.model.NotionProps.relationIds(page.o("properties").o(it.name)) }.orEmpty().toSet()
                if (own.isNotEmpty()) options = options.filter { it.first in own }.ifEmpty { options }
            }
            options
        } catch (e: Exception) {
            report(e, Service.NOTION)
            emptyList()
        }
    }

    // ---------------------------------------------------------------- settings helpers

    // The pickers in Settings ask one account at a time ([acct], null = account "0").

    suspend fun searchDatabases(query: String, acct: String?) = notion.account(acct).searchDatabases(query)

    suspend fun schema(db: String, acct: String?) = notion.account(acct).schema(db)

    /**
     * For the settings pages: the schema from Notion, else the one loaded with the tasks and time
     * (offline, or the debug build's demo), so the fields still show; null when neither has it.
     */
    suspend fun schemaOrLoaded(db: String, acct: String?): NotionSchema? =
        runCatching { schema(db, acct) }.getOrNull() ?: loadedSchema(db)

    private fun loadedSchema(db: String): NotionSchema? {
        val all = _state.value.data.schemas
        return all[db] ?: all[NotionClient.dashless(db)] ?: all.values.firstOrNull { NotionClient.dashless(it.id) == NotionClient.dashless(db) }
    }

    /** Notion pages of account [acct] that can hold a new database. */
    suspend fun notionPages(acct: String?, query: String) = notion.account(acct).searchPages(query)

    /** A new task database from Planner's template ([TaskTemplate]) under page [parent]; its task source. */
    suspend fun createTaskDatabase(acct: String?, parent: String, title: String, names: to.wim.planner.data.model.TaskTemplate.Names): to.wim.planner.data.model.NotionSource {
        val hit = notion.account(acct).createStatusDatabase(parent, title, to.wim.planner.data.model.TaskTemplate.props(names))
        return to.wim.planner.data.model.TaskTemplate.source(hit.id, hit.title, names, acct)
    }

    suspend fun clickUpTeams(acct: String?) = clickup.account(acct).teams()

    suspend fun clickUpSpaces(team: String, acct: String?) = clickup.account(acct).spaces(team)

    suspend fun clickUpFolders(team: String, space: String, acct: String?) = clickup.account(acct).folders(team, space)

    suspend fun clickUpFolderLists(team: String, folder: String, acct: String?) = clickup.account(acct).folderLists(team, folder)

    suspend fun clickUpSpaceLists(team: String, space: String, acct: String?) = clickup.account(acct).spaceLists(team, space)

    // ---------------------------------------------------------------- Toggl Track (Settings)

    /**
     * Checks the API key with Toggl (`GET me`), then lets the Planner server keep it for this
     * Google account as one more Toggl account (the same Toggl user replaces its account).
     */
    suspend fun connectToggl(token: String): TogglConnect {
        val key = token.trim()
        if (key.isEmpty()) return TogglConnect.Refused
        return try {
            val me: TogglMe = toggl.verify(key)
            when (accounts.addKey(Service.TOGGL, key, me.id?.toString(), me.email)) {
                is AddResult.Added -> TogglConnect.Connected
                is AddResult.Refused -> TogglConnect.NotKept
                is AddResult.Failed -> TogglConnect.Failed(offline = false)
            }
        } catch (e: ApiException) {
            when {
                e.code == 401 || e.code == 403 -> TogglConnect.Refused
                e.rateLimited -> TogglConnect.RateLimited
                else -> TogglConnect.Failed(e.offline)
            }
        } catch (e: Exception) {
            TogglConnect.Failed(e is java.io.IOException)
        }
    }

    suspend fun togglWorkspaces(acct: String?): List<TogglWorkspace> = toggl.account(acct).workspaces()

    suspend fun togglClients(workspace: Long, acct: String?): List<TogglClientRef> = toggl.account(acct).clients(workspace)

    /** The projects of a workspace: the list kept for 6 hours, else read again with [acct]. */
    suspend fun togglProjects(workspace: Long, acct: String?): List<TogglProject> {
        val cached = _state.value.data.togglProjects[workspace]
        if (cached != null && clock() - cached.at < Toggl.PROJECTS_MAX_AGE_MS) return cached.projects
        val list = toggl.account(acct).projects(workspace)
        _state.update { st ->
            val d = st.data.copy(togglProjects = st.data.togglProjects + (workspace to TogglProjectsCache(clock(), list)))
            st.copy(data = d, toggl = togglOf(d))
        }
        return list
    }

    // ---------------------------------------------------------------- Toggl Track (entries)

    /** The active tasks of a Toggl project; none on a free plan or when Toggl refuses. */
    suspend fun togglTasks(workspace: Long, project: Long, acct: String?): List<TogglTask> = try {
        toggl.account(acct).tasks(workspace, project)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Saves an edit of a Toggl entry (description, Toggl project, start and, when stopped, end).
     * Toggl's answer replaces the entry in the shown list: nothing is loaded again.
     */
    suspend fun saveTogglEntry(entry: TimeEntry, edit: TogglEdit, quiet: Boolean = false): Boolean {
        val id = Toggl.togglId(entry.id) ?: return false
        val workspace = entry.togglWorkspaceId ?: return false
        val acct = entry.togglAcct ?: Accounts.FIRST
        val sameTimes = edit.start == entry.start && edit.stop == (entry.end ?: entry.start)
        if (!sameTimes && !Toggl.validEdit(edit, entry.running)) return false
        return try {
            val body = Toggl.editBody(edit, entry.running, UndoEdits.togglEdit(entry))
            if (body.isNotEmpty()) {
                val updated = toggl.account(acct).updateEntry(workspace, id, body, acct)
                replaceToggl { Toggl.replace(it, updated) }
            }
            if (!quiet) {
                val undo: (suspend () -> Unit)? = if (entry.running) null else {
                    {
                        val now = _state.value.toggl.firstOrNull { it.id == entry.id } ?: entry
                        saveTogglEntry(now, UndoEdits.togglEdit(entry), quiet = true)
                        Unit
                    }
                }
                _notices.emit(Notice.TimerSaved(undo))
            }
            true
        } catch (e: Exception) {
            report(e, Service.TOGGL)
            false
        }
    }

    /**
     * Makes the Toggl entry [body]. Toggl has no offline queue: when no answer comes, its own list says
     * whether it was made, else a second try would count the time twice. Windows/web: makeTogglEntry.
     */
    private suspend fun makeTogglEntry(acct: String, workspace: Long, body: JsonObject): TogglRawEntry {
        val known = _state.value.toggl.map { it.id }.toSet()
        try {
            return toggl.account(acct).startEntry(workspace, body, acct)
        } catch (e: ApiException) {
            if (e.code !in Outbox.NO_ANSWER) throw e
            val at = Instant.parse(body.s("start")!!).toEpochMilli()
            val list = runSuspendCatching { toggl.account(acct).timeEntries(at - 60_000, maxOf(at, clock()) + 60_000, acct) }.getOrDefault(emptyList())
            return list.firstOrNull { "toggl:${it.id}" !in known && Toggl.isMadeFrom(body, it) } ?: throw e
        }
    }

    /**
     * Starts a Toggl timer for a Planner project with Toggl Track (Toggl itself stops the account's
     * other running timer): on the Toggl project of [from] (a restart), else the one the project's
     * scope gives ([Toggl.startProjectId]). Toggl's answer goes into the shown list; nothing is
     * loaded again. Answers the new entry, or null when it failed.
     */
    suspend fun startTogglTimer(projectId: String, description: String, start: Long? = null, from: TimeEntry? = null, choice: TogglChoice? = null, stop: Long? = null, tags: List<String> = emptyList()): TimeEntry? {
        val project = _settings.value.project(projectId) ?: return null
        val cfg = project.toggl ?: return null
        val acct = cfg.acct ?: Accounts.FIRST
        return try {
            val wsProjects = runCatching { togglProjects(cfg.workspaceId, acct) }.getOrDefault(emptyList())
            val chosen = choice ?: from?.let { TogglChoice(it.togglProjectId, it.togglTaskId, it.billable) }
            val pid = if (chosen != null) chosen.projectId else Toggl.startProjectId(cfg, wsProjects)
            // With [stop]: time that already ended is saved instead of a timer started.
            val body = Toggl.startBody(cfg.workspaceId, description, pid, start ?: clock(), chosen?.taskId, Toggl.startBillable(chosen?.billable, pid, wsProjects), stop, tags)
            val raw = makeTogglEntry(acct, cfg.workspaceId, body)
            replaceToggl { Toggl.afterStart(it, raw) }
            if (stop != null) _notices.emit(Notice.TimerCreated)
            Toggl.shown(raw, project, _settings.value.projects, Toggl.catalog(_state.value.data.togglProjects))
        } catch (e: Exception) {
            report(e, Service.TOGGL)
            null
        }
    }

    /**
     * Stops a running Toggl timer now, then writes [edit] on it with the end it got: written before the
     * stop it would open an entry that was stopped elsewhere again (audit 2026-12-22, round 16).
     * [at] is an earlier end ([TimeTracking.handoverEnd]), written the same way.
     * Answers the stopped entry, or null when it runs on or [edit] isn't saved. One that already ended in Toggl counts as stopped.
     */
    suspend fun stopTogglTimer(running: TimeEntry, edit: TogglEdit? = null, quiet: Boolean = false, at: Long? = null): TimeEntry? {
        val entry = running
        val id = Toggl.togglId(entry.id) ?: return null
        val workspace = entry.togglWorkspaceId ?: return null
        val acct = entry.togglAcct ?: Accounts.FIRST
        return try {
            val raw = toggl.account(acct).stopEntry(workspace, id, acct)
            val end = raw?.end ?: clock()
            replaceToggl { list -> list.map { if (it.id == id && it.acct == acct) raw ?: it.copy(running = false, end = maxOf(it.start, end)) else it } }
            val stopped = entry.copy(running = false, end = maxOf(entry.start, end))
            if (edit != null) {
                if (!saveTogglEntry(stopped, edit.copy(stop = maxOf(end, edit.start + 1000)), quiet = true)) return null
                val saved = _state.value.toggl.firstOrNull { it.id == entry.id } ?: stopped
                _notices.emit(Notice.TimerStopped({ resumeToggl(saved, id, workspace, acct) }, acct))
                return saved
            }
            // A failure is told; the entry then ends now.
            val cut = at != null && saveTogglEntry(stopped, UndoEdits.togglEdit(stopped).copy(stop = at), quiet = true)
            if (!quiet) _notices.emit(Notice.TimerStopped({ resumeToggl(entry, id, workspace, acct) }, acct))
            if (cut) stopped.copy(end = at) else stopped
        } catch (e: Exception) {
            val code = (e as? ApiException)?.code
            // Deleted (404) or stopped (409) elsewhere since it was loaded; the next load says how it ended.
            if (code == 404 || code == 409) {
                val end = maxOf(entry.start, clock())
                replaceToggl { list -> if (code == 404) Toggl.remove(list, id) else list.map { if (it.id == id && it.acct == acct) it.copy(running = false, end = end) else it } }
                if (!quiet) _notices.emit(Notice.TimerStoppedElsewhere)
                // What was typed isn't saved yet: the form stays open with it.
                if (edit != null) return null
                return entry.copy(running = false, end = end)
            }
            if (!quiet) report(e, Service.TOGGL)
            null
        }
    }

    /**
     * Undoes a Notion stop: [entry] (as it ran) gets its start back, no end and the running status,
     * and is this device's timer again. Answers false when Notion refused it.
     */
    suspend fun resumeEntry(entry: TimeEntry): Boolean = inTurn(entry.id) {
        val cfg = _settings.value.project(entry.projectId)?.time ?: return@inTurn false
        // Its text and fields as they were saved with the stop, not as they were before it.
        fun runs(e: TimeEntry) = e.copy(running = true, start = entry.start, end = null, status = entry.status, invoiced = entry.invoiced)
        try {
            val page = notionOf(cfg).updatePage(entry.id, TimeTracking.resumeProperties(cfg, statusType(cfg), entry.start, zone()))
            val seen = seenAfter(page, cfg, entry)
            val stopped = shownEntry(entry.id) ?: recentlyStopped[entry.id]?.second
            recentlyStopped.remove(entry.id)
            recentlyStarted[entry.id] = clock()
            replaceEntries { list -> list.map { if (it.id == entry.id) runs(it).copy(seen = seen ?: it.seen) else it } }
            if (stopped?.stopped == true) entrySaved(stopped, runs(stopped).copy(seen = seen ?: stopped.seen))
            _state.update { st -> st.copy(data = st.data.copy(activeTimerId = entry.id)) }
            true
        } catch (e: Exception) {
            report(e, Service.NOTION)
            false
        }
    }

    /**
     * Undoes a Toggl stop: Toggl can't run a stopped entry again, so the same timer starts anew from
     * the old start and the stopped entry goes. Answers false when the new timer did not start.
     */
    private suspend fun resumeToggl(entry: TimeEntry, id: Long, workspace: Long, acct: String): Boolean {
        startTogglTimer(entry.projectId, entry.description, start = entry.start, from = entry, tags = entry.tags) ?: return false
        val gone = runCatching { toggl.account(acct).deleteEntry(workspace, id) }.exceptionOrNull()
        // The stopped entry still counts too: said, and it stays in view.
        if (gone != null && (gone as? ApiException)?.code != 404) report(gone as? Exception ?: throw gone, Service.TOGGL)
        else replaceToggl { Toggl.remove(it, id) }
        return true
    }

    /** [resumeToggl] of an entry that made way for a timer that did not start. */
    suspend fun resumeTogglEntry(entry: TimeEntry): Boolean {
        val id = Toggl.togglId(entry.id) ?: return false
        return resumeToggl(entry, id, entry.togglWorkspaceId ?: return false, entry.togglAcct ?: Accounts.FIRST)
    }

    /** Deletes a Toggl entry in Toggl and from the shown list. */
    suspend fun deleteTogglEntry(entry: TimeEntry): Boolean {
        val id = Toggl.togglId(entry.id) ?: return false
        val workspace = entry.togglWorkspaceId ?: return false
        return try {
            toggl.account(entry.togglAcct).deleteEntry(workspace, id)
            replaceToggl { Toggl.remove(it, id) }
            _notices.emit(Notice.EntryDeleted)
            true
        } catch (e: Exception) {
            if ((e as? ApiException)?.notFound == true) {
                replaceToggl { Toggl.remove(it, id) }
                return true
            }
            report(e, Service.TOGGL)
            false
        }
    }

    /**
     * Signing out of the main Google account: forgets what was loaded, both synced documents with
     * their sync state and the changes that wait to be sent, so the next account never gets or
     * uploads anything of this one.
     */
    suspend fun clear() {
        sessions++
        settingsJob?.cancel()
        planningJob?.cancel()
        settingsSync.clear()
        planningSync.clear()
        _settings.value = PlannerSettings()
        _planning.value = PlanningDoc()
        forgetLoaded()
    }

    /**
     * The account with address [email] signs in on a phone without one: nothing loaded stays, and
     * neither do documents of another account that Android put back from a backup ([DocSyncer.claim]).
     * [sameAccountKeeps]: the phone only seemed to have no account (its sign-ins could not be read at
     * this start), so the account both documents are known to be of keeps what was loaded and what waits.
     * True when it is that same account.
     */
    suspend fun claim(email: String?, sameAccountKeeps: Boolean = false): Boolean {
        sessions++
        settingsJob?.cancel()
        planningJob?.cancel()
        val who = DocSyncer.ownerOf(email)
        val same = sameAccountKeeps && who != null && settingsSync.owner() == who && planningSync.owner() == who
        if (settingsSync.claim(who)) _settings.value = PlannerSettings()
        if (planningSync.claim(who)) _planning.value = PlanningDoc()
        if (!same) forgetLoaded()
        return same
    }

    /**
     * Forgets what was loaded with the accounts (events, tasks, time entries, contacts, the choices
     * of extra fields, Google's task times), the offline copy and the writes that wait, and keeps
     * the two documents. Also on a start without a Google account: nothing loaded can belong to
     * the account that signs in next.
     */
    suspend fun forgetLoaded() {
        sessions++
        outbox?.clear()
        followed.clear()
        recentlyStarted.clear()
        recentlyStopped.clear()
        optionCache.clear()
        notionMeCache.clear()
        knownPeople.clear()
        togglPeriodStamps.clear()
        birthYears.clear()
        contactsKey = null
        contactsAt = 0
        _contacts.value = Contacts.State()
        lastWindow = null
        eventReads.clear()
        missedLoad = false
        _gtaskTimes.value = null
        gttIndex = null
        gttAt = 0
        gttAsked.clear()
        eventEdits.clear()
        taskEdits.clear()
        entryEdits.clear()
        signOuts++
        togglEdits.clear()
        _state.value = PlannerState(initial = false)
        // After a save that was still running, so that one doesn't bring the old account's data back.
        cacheLock.withLock {
            cache?.write("")
            savedData = _state.value.data
        }
    }

    /** True when nothing loaded is kept: [forgetLoaded] would change nothing on screen. */
    fun nothingLoaded(): Boolean = _state.value.data == PlannerData() && (outbox?.count() ?: 0) == 0 && _gtaskTimes.value == null

    // ---------------------------------------------------------------- Google Tasks times

    private fun setGtaskTimes(next: GttState?) {
        _gtaskTimes.value = next
        gttIndex = next?.takeIf { it.connected }?.let { GtaskTimes.index(it.tasks) }
        // Kept with the data cache (device only), written with the next load.
        val keep = next?.takeIf { it.connected }?.let { GttCache(it.email, it.tasks, it.accounts.map { a -> a.email }) }
        _state.update { st -> if (st.data.gtt == keep) st else st.copy(data = st.data.copy(gtt = keep)) }
    }

    /** Reads Google's times (at most every 5 minutes unless [force]) and puts them on the tasks. */
    suspend fun loadGtaskTimes(force: Boolean = false): GttState? {
        val client = gtaskTimesClient ?: return null
        if (demo != null || !accounts.isConnected(Service.GOOGLE)) return null
        if (!force && clock() - gttAt < GtaskTimes.EVERY_MS) return _gtaskTimes.value
        gttAt = clock()
        val session = sessions
        val next = try {
            GtaskTimes.next(_gtaskTimes.value, GtaskTimes.stateOf(client.tasks()))
        } catch (e: GtaskTimesException) {
            // 410: Google accepts none of the sign-ins any more and the server forgot them.
            if (e.status == 410) GtaskTimes.allExpired(_gtaskTimes.value, e.expired) else (_gtaskTimes.value ?: GttState()).copy(error = e.kind, errorDetail = e.google)
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Stopped halfway (a quick step to another week): the next load asks again.
            gttAt = 0
            throw e
        } catch (e: Exception) {
            (_gtaskTimes.value ?: GttState()).copy(error = GttError.OTHER, errorDetail = null)
        }
        if (session != sessions) return null
        setGtaskTimes(next)
        applyGoogleTimes()
        applyGoogleOnly()
        return next
    }

    /**
     * Connects Google Tasks times of one Google account ([acct]) with the pasted sign-in. The server
     * checks it against that account's own task lists (else Planner's sources of that account).
     */
    suspend fun connectGtaskTimes(email: String, token: String, acct: String): to.wim.planner.data.api.GttConnected {
        val lists = runSuspendCatching { googleTaskLists(acct).map { it.id } }.getOrNull()
            ?: _settings.value.projects.flatMap { it.sources }.filterIsInstance<GoogleTasksSource>().filter { (it.acct ?: Accounts.MAIN) == acct }.map { it.id }
        return requireNotNull(gtaskTimesClient).connect(email, token, lists)
    }

    /** Forgets one Google account's Google Tasks times connection. */
    suspend fun disconnectGtaskTimes(email: String) {
        requireNotNull(gtaskTimesClient).disconnect(email)
    }

    /** Google's tasks as read last, while connected. */
    private fun gttTasks(): Map<String, GttEntry>? = _gtaskTimes.value?.takeIf { it.connected }?.tasks

    /** A task of the Tasks API's answer (or shaped as one) as Planner's task, with its date model and Google's time. */
    private fun gtaskOf(o: JsonObject, src: GoogleTasksSource, projectId: String, planning: PlanningDoc): Task? =
        GoogleTasks.parseTask(o, src.id, src, projectId, null)?.let { TaskDates.withModel(it, TaskDates.model(src), planning) }
            ?.let { GtaskTimes.withGoogleTime(it, gttIndex, zone()) }

    /** A Google Tasks source's tasks that the Tasks API leaves out (repeating ones), as Planner tasks. */
    private fun googleOnlyOf(list: List<Task>, src: GoogleTasksSource, projectId: String, planning: PlanningDoc): List<Task> {
        val times = gttTasks() ?: return emptyList()
        return GtaskTimes.googleOnlyTasks(list, times, src.id).mapNotNull { gtaskOf(it, src, projectId, planning) }
    }

    /** The Google Tasks tasks only Google's sync service shows, again after reading Google's times. */
    private fun applyGoogleOnly() {
        val planning = _planning.value
        val projects = _settings.value.projects
        _state.update { st ->
            var tasks = st.data.tasks
            for (p in projects) {
                for (src in p.sources.filterIsInstance<GoogleTasksSource>()) {
                    // A source that failed to load keeps what it had.
                    if (st.errors.containsKey("src:${p.id}:${src.key}")) continue
                    val mine: (Task) -> Boolean = { it.projectId == p.id && it.sourceKey == src.key }
                    val base = tasks.filter { mine(it) && !it.gOnly }
                    val ids = base.map { it.id }.toSet()
                    val fresh = googleOnlyOf(base, src, p.id, planning).filter { it.id !in ids }
                    tasks = tasks.filterNot { mine(it) && it.gOnly } + fresh
                }
            }
            // Google's times can be older than a delete or a tick made here.
            tasks = taskEdits.apply(tasks, clock(), clock())
            if (tasks == st.data.tasks) st else st.data.copy(tasks = tasks).let { d -> st.copy(data = d, membership = membershipOf(d)) }
        }
    }

    /**
     * [task] deleted or ticked off here: done in Google's times as read last too, so they don't
     * bring it back as a task only Google's sync service shows until they are read again ([done] false: opened again).
     * Answers Google's id for it, which opening again needs ([known]): the index keeps no done ones.
     */
    private fun gttDone(task: Task, done: Boolean = true, known: String? = null): String {
        val cur = _gtaskTimes.value?.takeIf { it.connected } ?: return task.rawId
        // The Tasks API can name an occurrence otherwise than Google's times do: then by title and day.
        val id = known ?: GtaskTimes.googleEntry(gttIndex, task, task.serviceDate)?.id ?: task.rawId
        val tasks = GtaskTimes.withDone(cur.tasks, id, done)
        if (tasks == cur.tasks) return id
        setGtaskTimes(cur.copy(tasks = tasks))
        // A repeating task's next occurrence shows at once, not with the next load.
        applyGoogleOnly()
        return id
    }

    /** Every loaded Google Tasks task again with Google's times as read last. */
    private fun applyGoogleTimes() {
        val z = zone()
        val index = gttIndex
        _state.update { st ->
            val tasks = st.data.tasks.map { GtaskTimes.reapply(it, index, z) }
            if (tasks == st.data.tasks) st else st.data.copy(tasks = tasks).let { d -> st.copy(data = d, membership = membershipOf(d)) }
        }
    }

    /** What Planner can change of [task]'s planning (GtaskTimes.planAccess). */
    fun planAccess(task: Task?): GtaskTimes.Access = GtaskTimes.planAccess(task, _gtaskTimes.value?.connected == true, gttIndex)

    /** What Planner can change of [task]'s deadline (GtaskTimes.deadlineAccess). */
    fun deadlineAccess(task: Task?): GtaskTimes.Access = GtaskTimes.deadlineAccess(task, _gtaskTimes.value?.connected == true, gttIndex)

    /**
     * Writes a Google Tasks task's own deadline ([day] `YYYY-MM-DD`, null removes it) to Google through
     * the Planner server (Google Tasks times). True when Google now holds it; a failure is shown.
     */
    private suspend fun writeGoogleDeadline(task: Task, day: String?): Boolean {
        val client = gtaskTimesClient
        if (client == null || !GtaskTimes.timeWritable(task, _gtaskTimes.value?.connected == true, gttIndex)) {
            refuse(Notice.ReadOnlyPlanning)
            return false
        }
        return try {
            client.setDeadline(task.rawId, day, zone().id, gttIndex?.byId?.get(task.rawId)?.email)
            _gtaskTimes.value?.let { setGtaskTimes(GtaskTimes.deadlineWritten(it, task, day)) }
            true
        } catch (e: GtaskTimesException) {
            refuse(Notice.GoogleDeadlineFailed(e.kind))
            false
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            refuse(Notice.GoogleDeadlineFailed(GttError.OTHER))
            false
        }
    }

    /**
     * Writes a Google Tasks task's day and time ([value]: a planning start or deadline; a whole day
     * for a date) to Google through the Planner server, when Google Tasks times is connected and the
     * task doesn't repeat. True when Google now holds it; a failure is shown, and nothing is kept in
     * Planner instead (read-only rule, Wim 2026-12-04).
     */
    private suspend fun writeGoogleTime(task: Task, value: String): Boolean {
        val client = gtaskTimesClient
        val st = _gtaskTimes.value
        if (client == null || !GtaskTimes.timeWritable(task, st?.connected == true, gttIndex)) {
            refuse(Notice.GoogleDayOnly)
            return false
        }
        val z = zone()
        val (day, time) = GtaskTimes.dayAndTime(value, z) ?: return false
        return try {
            client.setTime(task.rawId, day, time, z.id, gttIndex?.byId?.get(task.rawId)?.email)
            // What Google holds now, so the next match doesn't put the old time back.
            _gtaskTimes.value?.let { setGtaskTimes(GtaskTimes.written(it, task, day, time, if (time != null) Dates.parse(value, z) else null)) }
            true
        } catch (e: GtaskTimesException) {
            refuse(Notice.GoogleTimeFailed(e.kind))
            false
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            refuse(Notice.GoogleTimeFailed(GttError.OTHER))
            false
        }
    }

    // ---------------------------------------------------------------- errors

    /** How many writes failed and said so: an undo whose write did isn't confirmed. */
    @Volatile
    var failures = 0
        private set

    /** Says why something wasn't saved. */
    private suspend fun refuse(notice: Notice) {
        failures++
        _notices.emit(notice)
    }

    private suspend fun report(e: Exception, service: Service?) {
        failures++
        val api = e as? ApiException
        if (api?.message == GoogleCalendarClient.GONE) {
            // What is gone leaves the calendar too.
            scope.launch { reloadRange() }
            return _notices.emit(Notice.EventGone)
        }
        _notices.emit(Notice.WriteFailed(api?.service ?: service, api?.offline == true, e.message))
    }

    private fun errorOf(e: Throwable, service: Service?, label: String): LoadError = when (e) {
        is ApiException -> if (GoogleScope.isScopeError(e.code, e.body)) LoadError(Service.GOOGLE, label, false, GOOGLE_SCOPE) else LoadError(e.service ?: service, label, e.offline, if (e.rateLimited) RATE_LIMITED else if (e.multiSource) MULTI_SOURCE else e.message)
        is NotSignedInException -> LoadError(e.service, label, false, signedOutDetail(accounts.status(e.service, e.acct), accounts.serverProblem.value))
        else -> LoadError(service, label, e is java.io.IOException, e.message)
    }

    companion object {
        /** How long after a change the offline copy is written. */
        private const val SAVE_AFTER_MS = 1_000L

        /** How long Stop waits for the entry as Notion has it now. */
        private const val FRESH_MS = 4_000L

        /**
         * The time database's schema for the extra fields: a fresh one (new options, a field just added),
         * else the one read last, so the fields still show offline, as they do at Stop and on Windows.
         * Null: neither, the form says the fields could not be loaded.
         */
        /** [load]'s list; without a connection (no answer) the list [kept] from before, when there is one. */
        internal suspend fun optionsOrKept(kept: List<Pair<String, String>>?, load: suspend () -> List<Pair<String, String>>): List<Pair<String, String>> = try {
            load()
        } catch (e: Exception) {
            val offline = (e as? ApiException)?.offline == true || e is java.io.IOException
            if (offline && kept != null) kept else throw e
        }

        internal suspend fun extraSchema(cached: NotionSchema?, load: suspend () -> NotionSchema): NotionSchema? =
            runCatching { load() }.getOrNull() ?: cached

        /**
         * [d] with its all-day events placed in [to] (from the zone they were placed in), stamped
         * with [to]. A copy without a zone (from before) is taken as placed in [to].
         */
        fun placedIn(d: PlannerData, to: ZoneId): PlannerData {
            if (d.zone == to.id) return d
            val from = AllDayZone.zoneOf(d.zone) ?: return d.copy(zone = to.id)
            return d.copy(events = AllDayZone.events(d.events, from, to), ahead = AllDayZone.events(d.ahead, from, to), zone = to.id)
        }

        const val DEBOUNCE_MS = 1000L

        /** How many reads of events are remembered ([readSince]). */
        private const val READS_KEPT = 40

        /** [LoadError.detail] of an account that has to sign in again. */
        const val SIGNED_OUT = "signed_out"

        /** [LoadError.detail] of an account this phone doesn't have (any more). */
        const val NOT_CONNECTED = "not_connected"

        /** [LoadError.detail] prefix: this phone's accounts could not be fetched from the Planner server; the reason follows. */
        const val ACCOUNTS_SYNC = "accounts_sync:"

        /**
         * Why an account can't be used: it has to sign in again only when it is marked expired; one
         * this phone lacks is "not connected", or the server's list failed (v1.9.0: every connection
         * said "meld je opnieuw aan" while the phone just couldn't fetch them).
         */
        fun signedOutDetail(status: to.wim.planner.data.auth.AccountStatus, serverProblem: String?): String = when {
            status == to.wim.planner.data.auth.AccountStatus.EXPIRED -> SIGNED_OUT
            serverProblem != null -> ACCOUNTS_SYNC + serverProblem
            else -> NOT_CONNECTED
        }

        /** [LoadError.detail] of a Toggl call that was refused for too many calls. */
        const val RATE_LIMITED = "rate_limited"

        /** [LoadError.detail] of a Notion database with several data sources, which its API version here can't read. */
        const val MULTI_SOURCE = "multi_source"

        /** [LoadError.detail] of a source that loaded without a date property chosen for it: this and the property's name. */
        const val PROP_MISSING = "prop_missing:"

        /** [LoadError.label] of the settings and planning documents' sync with the Planner server. */
        const val SYNC_LABEL = "sync"

        /** A short reason for a failed sync in the error bar: the first line of the message, at most 120 characters. */
        fun syncReason(detail: String?): String = detail?.lineSequence()?.firstOrNull()?.trim()?.take(120)?.takeIf { it.isNotEmpty() } ?: "?"

        /** [LoadError.detail] of a Google call refused for a missing scope: sign in to Google again. */
        const val GOOGLE_SCOPE = "google_scope"

        /** Days ahead the widgets and the reminders look: the Planning widget shows two weeks. */
        const val AHEAD_DAYS = 15L

        fun settingsMerge(remote: JsonObject, local: JsonObject, base: JsonObject?) = SyncMerge.mergeSettings(remote, local, base)

        fun settingsNormalize(doc: JsonObject): JsonObject = SettingsCodec.encode(SettingsCodec.decode(doc))

        val settingsDefaults: JsonObject get() = SettingsCodec.encode(PlannerSettings())

        fun planningMerge(remote: JsonObject, local: JsonObject, base: JsonObject?) = SyncMerge.mergePlanning(remote, local, base)

        fun planningNormalize(doc: JsonObject): JsonObject = PlanningDoc.encode(PlanningDoc.decode(doc))
    }
}
