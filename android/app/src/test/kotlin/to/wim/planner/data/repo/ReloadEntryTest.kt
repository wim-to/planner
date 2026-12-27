package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.FakeHttp
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.HttpResponse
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
import to.wim.planner.data.model.ExtraProp
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.RemoteTimer
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.data.model.TimeTracking
import java.time.ZoneId

/**
 * A timer started on the PC with every field filled in reaches the phone as a push without its extra
 * fields: before a stop from the notification or the watch says a field is missing, Notion is asked
 * (2026-12-11, the watch could not stop such a timer).
 */
class ReloadEntryTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val entryId = "11111111-1111-1111-1111-111111111111"
    private val linked = "22222222-2222-2222-2222-222222222222"

    private class Server : DocApi {
        var doc: SyncedDoc? = null
        override suspend fun get() = doc
        override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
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

    private lateinit var accounts: Accounts

    private val cfg = TimeConfig(
        "tdb", "Naam", "Datum", "Status", "Bezig", "Klaar",
        extraProps = listOf(ExtraProp("Gekoppeld project", "relation", required = true)),
    )

    private fun page(status: String) = """{"id":"$entryId","url":"https://www.notion.so/x","properties":{
        "Naam":{"type":"title","title":[{"plain_text":"Mail"}]},
        "Datum":{"type":"date","date":{"start":"2026-12-11T09:00:00.000+01:00","end":null}},
        "Status":{"type":"status","status":{"name":"$status"}},
        "Gekoppeld project":{"type":"relation","relation":[{"id":"$linked"}]}}}"""

    private fun repo(scope: CoroutineScope, status: String, http: FakeHttp = FakeHttp { _, _, _, _ -> HttpResponse(200, page(status)) }): PlannerRepository {
        val store = MemoryTokenStore().apply {
            save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null))
            save(Service.NOTION, StoredAccount("n", "r", null))
        }
        val accounts = Accounts(store, FakeAuthApi()).also { this.accounts = it }
        val google = ServiceCaller(http, accounts, Service.GOOGLE)
        return PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(google),
            notion = NotionClient(ServiceCaller(http, accounts, Service.NOTION)),
            clickup = ClickUpClient(ServiceCaller(http, accounts, Service.CLICKUP)),
            gtasks = GoogleTasksClient(google),
            toggl = TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL)),
            settingsSync = DocSyncer(Server(), Memory(), PlannerRepository::settingsMerge, PlannerRepository::settingsNormalize, PlannerRepository.settingsDefaults),
            planningSync = DocSyncer(Server(), Memory(), PlannerRepository::planningMerge, PlannerRepository::planningNormalize, PlannerRepository.planningNormalize(JsonObject(emptyMap()))),
            cache = null,
            scope = scope,
            zone = { zone },
        ).apply {
            updateSettings { it.copy(projects = listOf(Project("p1", "Werk", "#3366ff", time = cfg))) }
            val push = mapOf(
                "type" to "timer", "event" to "active", "entryId" to entryId, "projectId" to "p1",
                "start" to "2026-12-11T08:00:00.000Z", "description" to "Mail",
            )
            assertTrue(applyRemoteTimer(RemoteTimer.parse(push)!!))
        }
    }

    @Test
    fun `the fields filled in on the PC are read before a stop`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = repo(scope, "Bezig")
        val pushed = repo.runningEntry()!!
        // What the push alone says: the required field looks empty.
        assertTrue(TimeTracking.stopNeedsApp(cfg, pushed))
        val fresh = repo.reloadEntry(pushed.id)!!
        assertFalse(TimeTracking.stopNeedsApp(cfg, fresh))
        assertEquals(linked.replace("-", ""), fresh.extraValues["Gekoppeld project"]?.replace("-", ""))
        assertEquals(fresh, repo.runningEntry())
        scope.cancel()
    }

    @Test
    fun `a disconnected Notion account takes its running timer along, one out of reach keeps it`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = repo(scope, "Bezig", FakeHttp { _, _, _, _ -> HttpResponse(500, "{}") })
        repo.refresh(1_000, 2_000)
        assertEquals(entryId.replace("-", ""), repo.runningEntry()?.id)
        accounts.disconnect(Service.NOTION)
        repo.refresh(1_000, 2_000)
        assertEquals("nobody could stop it here", null, repo.runningEntry())
        scope.cancel()
    }

    @Test
    fun `Notion out of reach or no longer running keeps what the phone knows`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val offline = repo(scope, "Bezig", FakeHttp { _, _, _, _ -> HttpResponse(500, "{}") })
        val pushed = offline.runningEntry()!!
        assertEquals(pushed, offline.reloadEntry(pushed.id))
        val stopped = repo(scope, "Klaar")
        val known = stopped.runningEntry()!!
        assertEquals(known, stopped.reloadEntry(known.id))
        assertTrue(stopped.runningEntry()!!.running)
        scope.cancel()
    }

    @Test
    fun `the kept option lists survive a load, so a stop without a connection still knows them (audit round 19)`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val http = FakeHttp { method, url, _, _ ->
            val p = url.substringBefore('?')
            when {
                method == "GET" && p.endsWith("/databases/tdb") -> HttpResponse(200, """{"id":"tdb","title":[],"properties":{"Naam":{"id":"a","type":"title","title":{}},"Datum":{"id":"b","type":"date","date":{}},"Status":{"id":"c","type":"status","status":{"options":[],"groups":[]}},"Gekoppeld project":{"id":"d","type":"relation","relation":{"database_id":"odb"}}}}""")
                method == "GET" && p.endsWith("/databases/odb") -> HttpResponse(200, """{"id":"odb","title":[],"properties":{"Naam":{"id":"a","type":"title","title":{}}}}""")
                p.endsWith("/databases/odb/query") -> HttpResponse(200, """{"results":[{"id":"$linked","properties":{"Naam":{"type":"title","title":[{"plain_text":"Klant A"}]}}}],"has_more":false}""")
                p.endsWith("/query") -> HttpResponse(200, """{"results":[],"has_more":false}""")
                method == "GET" && "/pages/" in p -> HttpResponse(200, page("Bezig"))
                else -> HttpResponse(200, """{"items":[]}""")
            }
        }
        val repo = repo(scope, "Bezig", http)
        repo.extraInfo("p1")
        val before = repo.state.value.data.options
        assertTrue(before.isNotEmpty())
        val now = System.currentTimeMillis()
        repo.refresh(now - 86400000L, now + 86400000L)
        assertEquals(before, repo.state.value.data.options)
        scope.cancel()
    }
}
