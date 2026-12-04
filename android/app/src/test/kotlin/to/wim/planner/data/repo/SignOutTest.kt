package to.wim.planner.data.repo

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.FakeHttp
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.HttpResponse
import to.wim.planner.data.api.HttpTransport
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.ServiceCaller
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.api.TogglClient
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxRequest
import to.wim.planner.data.model.OutboxResponse
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.PlanningDoc

/** Signing out of the main Google account leaves nothing of it for the next account. */
class SignOutTest {
    private class Server(var doc: SyncedDoc?) : DocApi {
        var puts = 0

        override suspend fun get() = doc

        override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
            puts++
            val at = (doc?.updatedAt ?: 0) + 1
            doc = SyncedDoc(at, data)
            return PutResult.Saved(at)
        }
    }

    private class Memory(var state: SyncState = SyncState()) : SyncStateStore {
        override suspend fun load() = state

        override suspend fun save(state: SyncState) {
            this.state = state
        }
    }

    private class Queue : OutboxStorage {
        var text: String? = null

        override fun load(): String? = text

        override fun save(text: String?) {
            this.text = text
        }
    }

    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    @Test
    fun `the synced documents, their sync state and the waiting changes are cleared`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }
        val accounts = Accounts(store, FakeAuthApi())
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, "{}") }
        val google = ServiceCaller(http, accounts, Service.GOOGLE)
        val settingsServer = Server(SyncedDoc(4, json("""{"theme":"dark","lang":"en"}""")))
        val planningServer = Server(SyncedDoc(2, json("""{"plans":{"t1":{"ps":"2026-12-03","pe":null}}}""")))
        val settingsState = Memory()
        val planningState = Memory()
        val queue = Queue()
        val outbox = Outbox(queue, { _, _ -> OutboxResponse(0) })
        val repo = PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(google),
            notion = NotionClient(ServiceCaller(http, accounts, Service.NOTION)),
            clickup = ClickUpClient(ServiceCaller(http, accounts, Service.CLICKUP)),
            gtasks = GoogleTasksClient(google),
            toggl = TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL)),
            settingsSync = DocSyncer(settingsServer, settingsState, PlannerRepository::settingsMerge, PlannerRepository::settingsNormalize, PlannerRepository.settingsDefaults),
            planningSync = DocSyncer(planningServer, planningState, PlannerRepository::planningMerge, PlannerRepository::planningNormalize, PlannerRepository.planningNormalize(JsonObject(emptyMap()))),
            cache = null,
            scope = scope,
            outbox = outbox,
        )
        repo.start()
        repo.syncDocs()
        assertEquals("dark", repo.settings.value.theme)
        assertEquals(setOf("t1"), repo.planning.value.plans.keys)
        // A change that is not synced yet and a write that waits offline.
        repo.updateSettings { it.copy(theme = "light") }
        outbox.request("notion", OutboxRequest("PATCH", "pages/p1", body = json("""{"properties":{}}""")))
        assertEquals(1, repo.waiting.value)

        repo.clear()

        assertEquals(PlannerSettings(), repo.settings.value)
        assertEquals(PlanningDoc(), repo.planning.value)
        assertEquals(SyncState(), settingsState.state)
        assertEquals(SyncState(), planningState.state)
        assertEquals(0, repo.waiting.value)
        assertNull(queue.text)
        assertEquals(0, settingsServer.puts)

        // The next account gets its own documents and nothing of the old one is uploaded.
        settingsServer.doc = SyncedDoc(1, json("""{"theme":"system","lang":"fr"}"""))
        planningServer.doc = null
        repo.syncDocs()
        assertEquals("fr", repo.settings.value.lang)
        assertEquals("system", repo.settings.value.theme)
        assertEquals(PlanningDoc(), repo.planning.value)
        assertEquals(0, settingsServer.puts)
        assertEquals(0, planningServer.puts)
        scope.cancel()
    }

    /** Answers only after [gate] opens, so a load can be caught halfway. */
    private class SlowHttp(val gate: CompletableDeferred<Unit>) : HttpTransport {
        @Volatile var calls = 0

        override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            calls++
            gate.await()
            return HttpResponse(200, "{}")
        }
    }

    private fun repo(accounts: Accounts, http: HttpTransport, scope: CoroutineScope, outbox: Outbox? = null): PlannerRepository {
        val google = ServiceCaller(http, accounts, Service.GOOGLE)
        return PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(google),
            notion = NotionClient(ServiceCaller(http, accounts, Service.NOTION)),
            clickup = ClickUpClient(ServiceCaller(http, accounts, Service.CLICKUP)),
            gtasks = GoogleTasksClient(google),
            toggl = TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL)),
            settingsSync = DocSyncer(Server(null), Memory(), PlannerRepository::settingsMerge, PlannerRepository::settingsNormalize, PlannerRepository.settingsDefaults),
            planningSync = DocSyncer(Server(null), Memory(), PlannerRepository::planningMerge, PlannerRepository::planningNormalize, PlannerRepository.planningNormalize(JsonObject(emptyMap()))),
            cache = null,
            scope = scope,
            outbox = outbox,
        )
    }

    @Test
    fun `a load that was still running when the account signed out brings nothing back`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }
        val accounts = Accounts(store, FakeAuthApi())
        val http = SlowHttp(CompletableDeferred())
        val repo = repo(accounts, http, scope)
        repo.start()

        val load = scope.launch { repo.refresh(1_000, 2_000) }
        // The load now waits for Google's answer.
        withTimeout(10_000) { while (http.calls == 0) delay(5) }
        accounts.disconnect(Service.GOOGLE)
        repo.clear()
        http.gate.complete(Unit)
        load.join()

        assertTrue(repo.nothingLoaded())
        assertEquals(0L, repo.state.value.data.rangeTo)
        assertFalse(repo.state.value.loading)
        scope.cancel()
    }

    @Test
    fun `what was loaded is forgotten and the two documents stay`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }
        val accounts = Accounts(store, FakeAuthApi())
        val queue = Queue()
        val outbox = Outbox(queue, { _, _ -> OutboxResponse(0) })
        val repo = repo(accounts, FakeHttp { _, _, _, _ -> HttpResponse(200, "{}") }, scope, outbox)
        repo.start()
        assertTrue(repo.nothingLoaded())
        repo.updateSettings { it.copy(theme = "dark") }
        repo.refresh(1_000, 2_000)
        outbox.request("notion", OutboxRequest("PATCH", "pages/p1", body = json("""{"properties":{}}""")))
        assertFalse(repo.nothingLoaded())

        repo.forgetLoaded()

        assertTrue(repo.nothingLoaded())
        assertEquals(0, repo.waiting.value)
        assertNull(queue.text)
        assertEquals("dark", repo.settings.value.theme)
        scope.cancel()
    }
}
