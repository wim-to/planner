package to.wim.planner

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.api.OkHttpTransport
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.ServiceCaller
import to.wim.planner.data.api.SyncClient
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AuthClient
import to.wim.planner.data.auth.Service
import to.wim.planner.data.repo.CacheFile
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.data.repo.DevicePrefs
import to.wim.planner.data.repo.DocApi
import to.wim.planner.data.repo.DocSyncer
import to.wim.planner.data.repo.EncryptedTokenStore
import to.wim.planner.data.repo.PlannerRepository
import kotlinx.serialization.json.JsonObject

/** Builds the app's single instances; the activity and the view model take them from here. */
class PlannerApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var accounts: Accounts
        private set
    lateinit var repository: PlannerRepository
        private set
    lateinit var device: DevicePrefs
        private set

    override fun onCreate() {
        super.onCreate()
        val http = OkHttpTransport()
        accounts = Accounts(EncryptedTokenStore(this), AuthClient(http))
        val googleCaller = ServiceCaller(http, accounts, Service.GOOGLE)
        val notionCaller = ServiceCaller(http, accounts, Service.NOTION, extraHeaders = mapOf("Notion-Version" to NotionClient.VERSION))
        val clickupCaller = ServiceCaller(http, accounts, Service.CLICKUP, authHeader = { "Authorization" to it })
        val sync = SyncClient(googleCaller)
        fun api(doc: String) = object : DocApi {
            override suspend fun get(): SyncedDoc? = sync.get(doc)

            override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult = sync.put(doc, data, baseUpdatedAt)
        }
        device = DevicePrefs(this)
        repository = PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(googleCaller),
            notion = NotionClient(notionCaller),
            clickup = ClickUpClient(clickupCaller),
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
        )
    }
}
