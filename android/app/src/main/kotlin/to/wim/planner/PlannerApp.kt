package to.wim.planner

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import to.wim.planner.widget.WidgetWake
import to.wim.planner.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import androidx.glance.appwidget.updateAll
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.widget.TasksWidget
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.model.ServiceHooks
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.data.api.ClickUpIdentity
import to.wim.planner.data.api.TogglClient
import to.wim.planner.data.api.DrivePicker
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.GoogleContactsClient
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.GtaskTimesClient
import to.wim.planner.data.api.PlacesClient
import to.wim.planner.data.api.PhotoClient
import to.wim.planner.data.model.Profile
import to.wim.planner.data.repo.ProfileFileStore
import to.wim.planner.data.repo.ProfileStore
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.api.OkHttpTransport
import to.wim.planner.data.api.CalendarWatchApi
import to.wim.planner.data.api.PushClient
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.ServiceCaller
import to.wim.planner.data.api.SyncClient
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.api.TokensClient
import to.wim.planner.data.auth.AccountEvent
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AuthClient
import to.wim.planner.data.auth.MainSignIn
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.TokenFile
import to.wim.planner.data.repo.CacheFile
import to.wim.planner.data.repo.CalendarWatcher
import to.wim.planner.data.repo.DeviceWatchStore
import to.wim.planner.data.repo.DeviceHookStore
import to.wim.planner.data.repo.HookWatcher
import to.wim.planner.data.api.ServiceHookApi
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.data.repo.DeviceCalendarStore
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.data.repo.DevicePrefs
import to.wim.planner.data.repo.DocApi
import to.wim.planner.data.repo.DocSyncer
import to.wim.planner.data.repo.EncryptedTokenStore
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.data.repo.NotionRoutines
import to.wim.planner.data.repo.RoutineStore
import to.wim.planner.demo.DemoSetup
import to.wim.planner.data.repo.OutboxFile
import to.wim.planner.data.repo.PushRegistrar
import to.wim.planner.data.model.Outbox
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import to.wim.planner.ui.Format
import to.wim.planner.notify.Alarms
import to.wim.planner.notify.Background
import to.wim.planner.notify.DeviceRegisteredPushToken
import to.wim.planner.notify.FirebasePushTokens
import to.wim.planner.notify.Notifications

/** Builds the app's single instances; the activity and the view model take them from here. */
class PlannerApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var accounts: Accounts
        private set
    lateinit var drivePicker: DrivePicker
        private set
    lateinit var repository: PlannerRepository

    /** Routines in the person's own Notion (docs/planner-spec.md, "Routines"). */
    lateinit var routines: RoutineStore
        private set

    private val routinesCache by lazy { CacheFile(this, to.wim.planner.data.repo.DataFiles.ROUTINES) }
    lateinit var device: DevicePrefs
    private lateinit var syncClient: SyncClient

    /** The main Google account's name and photo for the account button. */
    lateinit var profile: ProfileStore
        private set
    lateinit var deviceCalendars: DeviceCalendarStore
        private set

    /** Timer notifications pushed from Windows and the website (notify/TimerPushService.kt). */
    lateinit var pushRegistrar: PushRegistrar
        private set

    /** Push channels on the shown Google calendars (null in demo mode: no real account). */
    var calendarWatcher: CalendarWatcher? = null
        private set

    /** Webhooks at ClickUp and Toggl on the projects' sources (null in demo mode). */
    var hookWatcher: HookWatcher? = null
        private set

    /**
     * Something changed elsewhere while the app is in front: the open screen loads again
     * (PlannerViewModel). True when Toggl time changed, so Toggl is asked at once.
     */
    val refreshRequests = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    /** True while an activity is in front: the background refresh then leaves the loaded range alone. */
    @Volatile var foreground = false

    private val hooksMs = 8_000L
    private var demoMode = false
    private val startLock = Mutex()
    private var started = false

    /** Loads the local documents and the cache once per process (activity, widgets, receivers). */
    suspend fun ensureStarted() = startLock.withLock {
        if (!started) {
            repository.start()
            profile.start()
            // The routines as loaded last, for the databases chosen in the settings just read.
            routines.restore(routinesCache.read())
            started = true
            // A sign-out that Android ended halfway is finished first; without a Google account nothing
            // that was loaded may stay for the next one. Not when the sign-ins could not be read ([TokenFile.atStart]).
            val step = TokenFile.atStart(
                storeOpen = accounts.storeOpen,
                signingOut = device.get(DeviceKeys.SIGNING_OUT) == "1",
                mainConnected = demoMode || accounts.status(Service.GOOGLE, Accounts.MAIN) != AccountStatus.DISCONNECTED,
                nothingLoaded = repository.nothingLoaded(),
                lost = accounts.signInsLost,
            )
            when (step) {
                TokenFile.Start.FINISH_SIGN_OUT -> finishSignOut()
                TokenFile.Start.FORGET_LOADED -> repository.forgetLoaded()
                TokenFile.Start.NOTHING -> Unit
            }
        }
    }

    /**
     * Signs this phone out of the main Google account and leaves nothing of it behind: the phone
     * leaves the account's list for timer notifications while the sign-in still works, then every
     * sign-in goes, both documents, what was loaded, the waiting writes and the choices that named
     * the account's projects.
     */
    suspend fun signOutMain() {
        device.set(DeviceKeys.SIGNING_OUT, "1")
        runCatching { pushRegistrar.remove() }
        finishSignOut()
    }

    /**
     * Deletes what Planner's server keeps for the main account, then signs this phone out. Throws
     * when the server didn't do it: nothing changes here then.
     */
    suspend fun deleteServerData() {
        // The change messages of ClickUp and Toggl stop too, while their sign-ins still work.
        runCatching { withTimeoutOrNull(hooksMs) { hookWatcher?.forget() } }
        syncClient.deleteAll()
        signOutMain()
    }

    /** Disconnects another account than the main one, its change messages first. */
    suspend fun disconnect(service: Service, acct: String) {
        val hooks = if (service == Service.CLICKUP) ServiceHooks.CLICKUP else if (service == Service.TOGGL) ServiceHooks.TOGGL else null
        if (hooks != null) runCatching { withTimeoutOrNull(hooksMs) { hookWatcher?.forget(hooks, acct) } }
        accounts.disconnect(service, acct)
    }

    private suspend fun finishSignOut() {
        accounts.disconnect(Service.GOOGLE, Accounts.MAIN)
        repository.clear()
        routines.clear()
        routinesCache.write("")
        device.clearAccountKeys()
        profile.clear()
        // Its reminders too: those that show, the snoozed ones and the alarms that were set.
        runCatching { Notifications.forget(this) }
        // Not awaited: it draws the widgets, which wait for [ensureStarted].
        appScope.launch { runCatching { Background.update(this@PlannerApp) } }
        device.set(DeviceKeys.SIGNING_OUT, null)
    }

    override fun onCreate() {
        super.onCreate()
        // Demo mode for the emulator tests: never in a release build (docs/testing.md).
        val demo = if (BuildConfig.DEBUG) DemoSetup.load(this) else null
        demoMode = demo != null
        val http = demo?.http ?: OkHttpTransport()
        drivePicker = DrivePicker(http)
        accounts = Accounts(
            demo?.tokens ?: EncryptedTokenStore(this),
            AuthClient(http),
            if (demo == null) TokensClient(http) else null,
            ClickUpIdentity(http),
        )
        // Writes made offline wait here and are sent again before every refresh (data/model/Outbox.kt),
        // each with the account it was made with.
        lateinit var callers: Map<String, ServiceCaller>
        val bases = mapOf(
            "google" to GoogleCalendarClient.BASE,
            "gtasks" to GoogleTasksClient.BASE,
            "notion" to NotionClient.BASE,
            "clickup" to ClickUpClient.BASE,
        )
        val outbox = Outbox(
            storage = OutboxFile(this),
            send = { service, req -> callers.getValue(service).forAccount(req.acct).raw(req.method, Outbox.urlOf(bases.getValue(service), req), req.body) },
            bases = bases,
        )
        val googleCaller = ServiceCaller(http, accounts, Service.GOOGLE, outbox = outbox)
        val notionCaller = ServiceCaller(http, accounts, Service.NOTION, extraHeaders = mapOf("Notion-Version" to NotionClient.VERSION), outbox = outbox)
        val clickupCaller = ServiceCaller(http, accounts, Service.CLICKUP, authHeader = { "Authorization" to it }, outbox = outbox)
        callers = mapOf("google" to googleCaller, "gtasks" to googleCaller, "notion" to notionCaller, "clickup" to clickupCaller)
        val togglCaller = ServiceCaller(http, accounts, Service.TOGGL, authHeader = TogglClient::authHeader, refusedCodes = setOf(401, 403))
        val sync = SyncClient(googleCaller)
        syncClient = sync
        fun api(doc: String) = demo?.docs?.invoke(doc) ?: object : DocApi {
            override suspend fun get(): SyncedDoc? = sync.get(doc)

            override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult = sync.put(doc, data, baseUpdatedAt)
        }
        device = DevicePrefs(this)
        val contactsClient = GoogleContactsClient(googleCaller)
        val photos = PhotoClient()
        profile = ProfileStore(
            ProfileFileStore(this),
            me = { if (demo == null) contactsClient.me() else Profile.Me() },
            photo = { url -> if (demo == null) photos.get(url) else null },
        )
        deviceCalendars = DeviceCalendarStore(this, device)
        repository = PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(googleCaller),
            notion = NotionClient(notionCaller),
            clickup = ClickUpClient(clickupCaller),
            gtasks = GoogleTasksClient(googleCaller),
            toggl = TogglClient(http, togglCaller),
            settingsSync = DocSyncer(
                api(SyncClient.SETTINGS),
                DataStoreSyncState.settings(this),
                PlannerRepository::settingsMerge,
                PlannerRepository::settingsNormalize,
                PlannerRepository.settingsDefaults,
            ),
            planningSync = DocSyncer(
                api(SyncClient.PLANNING),
                DataStoreSyncState.planning(this),
                PlannerRepository::planningMerge,
                PlannerRepository::planningNormalize,
                PlannerRepository.planningNormalize(JsonObject(emptyMap())),
            ),
            cache = CacheFile(this),
            scope = appScope,
            device = deviceCalendars,
            busyTitle = { getString(R.string.availability_busy) },
            birthdaysName = { getString(R.string.calendar_birthdays) },
            outbox = outbox,
            demo = demo?.server,
            contactsClient = contactsClient,
            gtaskTimesClient = if (demo == null) GtaskTimesClient(googleCaller) else null,
            placesClient = if (demo == null) PlacesClient(googleCaller) else null,
        )
        routines = RoutineStore(
            backend = demo?.server?.routines ?: NotionRoutines(NotionClient(notionCaller)),
            settings = { repository.settings.value },
            updateSettings = repository::updateSettings,
            // An expired sign-in is still the user's: what was loaded with it stays, with the reason above it.
            connected = { acct -> accounts.status(Service.NOTION, acct) != AccountStatus.DISCONNECTED },
            // Planned moments are events in the category's Google Calendar ([RoutineEvents]).
            calendar = object : to.wim.planner.data.repo.RoutineCalendar {
                override suspend fun insert(cal: String, body: kotlinx.serialization.json.JsonObject, series: Boolean, keep: Boolean, edited: String) = repository.putRoutineEvent(cal, body, series, keep, edited)

                override suspend fun patch(cal: String, id: String, body: kotlinx.serialization.json.JsonObject) = repository.patchRoutineEvent(cal, id, body)

                override suspend fun delete(cal: String, id: String) = repository.deleteRoutineEvent(cal, id)

                override suspend fun history(cal: String, id: String, until: Long, strict: Boolean) = repository.routineHistory(cal, id, until, strict)

                override fun emails() = accounts.accounts(Service.GOOGLE).mapNotNull { it.label }.toSet()

                override suspend fun pull() = repository.pullDocs()

                override suspend fun changedAt(cal: String, id: String) = repository.eventChangedAt(cal, id)

                override suspend fun reload() = repository.routineReload()
            },
            waits = { id -> Outbox.isTempId(id) && outbox.targets("notion").containsKey(id) },
            unsent = { id -> Outbox.isTempId(id) || outbox.targets("notion").let { id in it || id.replace("-", "") in it } },
            queued = { outbox.targets("notion") },
        )
        repository.onRemap = routines::remap
        repository.onSlotCal = { project, cal -> appScope.launch { routines.setProjectSlot(project, cal) } }
        // The offline copy of the routines, saved a second after they change ([RoutineStore.snapshot]).
        appScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            // Months of log as JSON: not on the thread that draws the screen.
            routines.state.debounce(1000).collect { kotlinx.coroutines.withContext(Dispatchers.Default) { routines.snapshot() }?.let { routinesCache.write(it) } }
        }
        // The routines see the planned moments the calendar loaded, write missing series once and turn old pages Ingepland into events.
        appScope.launch {
            // Also in another time zone: a planned moment's day and time are the phone's own.
            kotlinx.coroutines.flow.combine(repository.state, repository.zoneId) { st, zone -> zone to st.data.eventsAhead.filter { it.routineId != null } }
                .distinctUntilChanged()
                // Going through every event on each change of the state: off the thread that draws the screen.
                .flowOn(Dispatchers.Default)
                .collect { (_, evs) ->
                    routines.setEvents(evs)
                    routines.ensureSeries()
                    runCatching { routines.migratePlanned() }
                }
        }
        val watchApi = CalendarWatchApi(googleCaller, GoogleCalendarClient(googleCaller))
        calendarWatcher = if (demo == null) CalendarWatcher(watchApi, DeviceWatchStore(device)) else null
        // Its own ClickUp caller: webhook calls never go through the outbox.
        val hookClickUp = ClickUpClient(ServiceCaller(http, accounts, Service.CLICKUP, authHeader = { "Authorization" to it }))
        hookWatcher = if (demo == null) HookWatcher(ServiceHookApi(watchApi, hookClickUp, TogglClient(http, togglCaller)), DeviceHookStore(device)) else null
        pushRegistrar = PushRegistrar(
            wanted = { accounts.isConnected(Service.GOOGLE) },
            tokens = FirebasePushTokens(),
            api = PushClient(googleCaller),
            registered = DeviceRegisteredPushToken(device),
        )
        // Another Google account than this phone had (or one it can't tell): it starts empty.
        accounts.beforeMainSignIn = { kind, email ->
            ensureStarted()
            // An account that left while the phone was offline may still have this phone's address.
            if (kind == MainSignIn.NEW) runCatching { pushRegistrar.remove() }
            if (kind == MainSignIn.UNKNOWN) {
                repository.clear()
                routines.clear()
                routinesCache.write("")
                accounts.forgetLinked()
            }
            // Signing in again after a start that could not read the sign-ins: the same account keeps what it had.
            val lost = accounts.signInsLost
            val same = repository.claim(email, sameAccountKeeps = lost)
            // Somebody else after sign-ins that went missing: no sign-out took the first one's things away.
            val other = lost && !same
            if (other && kind != MainSignIn.UNKNOWN) {
                routines.clear()
                routinesCache.write("")
            }
            if (kind == MainSignIn.UNKNOWN || other) {
                device.clearAccountKeys()
                profile.clear()
                runCatching { Notifications.forget(this) }
            }
        }
        // Registered while signed in with Google (settings sync); again after every Google sign-in.
        // Demo mode has no real account to register with the Planner server.
        if (demo == null) {
            appScope.launch {
                // Not while nobody knows whether the phone is signed in: it would leave the list for timer notifications.
                if (!accounts.signInUnknown) runCatching { pushRegistrar.update() }
                // The calendars' push channels, made or renewed now and at every background refresh.
                Background.watchCalendars(this@PlannerApp)
            }
            appScope.launch {
                accounts.events.collect { e ->
                    if (e is AccountEvent.SignedIn && e.service == Service.GOOGLE) runCatching { pushRegistrar.update() }
                }
            }
        }
        // The notification and widgets show clock times in the synced time format too.
        appScope.launch {
            repository.settings.collect {
                Format.timeFormat = it.timeFormat
                Format.dateFormat = it.dateFormat
            }
        }
        // The Taken widget follows Taken's filters: redraw it when one changes in the app.
        appScope.launch {
            device.values.map { PanelFilter.tasks(it::get) }.distinctUntilChanged().drop(1).collect { TasksWidget().updateAll(this@PlannerApp) }
        }
        Notifications.createChannels(this)
        Background.watch(this)
        Alarms.scheduleRefresh(this)
        watchScreen()
    }

    /**
     * Unlocked: the list widgets are drawn again from what is loaded ([WidgetWake]). Android sends
     * this only to a receiver registered while the app runs, not to one in the manifest.
     */
    private fun watchScreen() {
        val wake = WidgetWake()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!wake.due(SystemClock.elapsedRealtime())) return
                appScope.launch {
                    runCatching {
                        ensureStarted()
                        Widgets.drawLists(this@PlannerApp)
                    }
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
