package to.wim.planner

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.ClickUpIdentity
import to.wim.planner.data.api.TogglClient
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.api.OkHttpTransport
import to.wim.planner.data.api.PushClient
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.ServiceCaller
import to.wim.planner.data.api.SyncClient
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.api.TokensClient
import to.wim.planner.data.auth.AccountEvent
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AuthClient
import to.wim.planner.data.auth.Service
import to.wim.planner.data.repo.CacheFile
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.data.repo.DeviceCalendarStore
import to.wim.planner.data.repo.DevicePrefs
import to.wim.planner.data.repo.DocApi
import to.wim.planner.data.repo.DocSyncer
import to.wim.planner.data.repo.EncryptedTokenStore
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.data.repo.PushRegistrar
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
    lateinit var repository: PlannerRepository
        private set
    lateinit var device: DevicePrefs
        private set
    lateinit var deviceCalendars: DeviceCalendarStore
        private set

    /** Timer notifications pushed from Windows and the website (notify/TimerPushService.kt). */
    lateinit var pushRegistrar: PushRegistrar
        private set

    /** True while an activity is in front: the background refresh then leaves the loaded range alone. */
    @Volatile var foreground = false

    private val startLock = Mutex()
    private var started = false

    /** Loads the local documents and the cache once per process (activity, widgets, receivers). */
    suspend fun ensureStarted() = startLock.withLock {
        if (!started) {
            repository.start()
            started = true
        }
    }

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpTransport()
        accounts = Accounts(EncryptedTokenStore(this), AuthClient(http), TokensClient(http), ClickUpIdentity(http))
        val googleCaller = ServiceCaller(http, accounts, Service.GOOGLE)
        val notionCaller = ServiceCaller(http, accounts, Service.NOTION, extraHeaders = mapOf("Notion-Version" to NotionClient.VERSION))
        val clickupCaller = ServiceCaller(http, accounts, Service.CLICKUP, authHeader = { "Authorization" to it })
        val togglCaller = ServiceCaller(http, accounts, Service.TOGGL, authHeader = TogglClient::authHeader, refusedCodes = setOf(401, 403))
        val sync = SyncClient(googleCaller)
        fun api(doc: String) = object : DocApi {
            override suspend fun get(): SyncedDoc? = sync.get(doc)

            override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult = sync.put(doc, data, baseUpdatedAt)
        }
        device = DevicePrefs(this)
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
        )
        pushRegistrar = PushRegistrar(
            wanted = { accounts.isConnected(Service.GOOGLE) },
            tokens = FirebasePushTokens(),
            api = PushClient(googleCaller),
            registered = DeviceRegisteredPushToken(device),
        )
        // Registered while signed in with Google (settings sync); again after every Google sign-in.
        appScope.launch { runCatching { pushRegistrar.update() } }
        appScope.launch {
            accounts.events.collect { e ->
                if (e is AccountEvent.SignedIn && e.service == Service.GOOGLE) runCatching { pushRegistrar.update() }
            }
        }
        // The notification and widgets show clock times in the synced time format too.
        appScope.launch {
            repository.settings.collect {
                Format.timeFormat = it.timeFormat
                Format.dateFormat = it.dateFormat
            }
        }
        Notifications.createChannels(this)
        Background.watch(this)
        Alarms.scheduleRefresh(this)
    }
}
