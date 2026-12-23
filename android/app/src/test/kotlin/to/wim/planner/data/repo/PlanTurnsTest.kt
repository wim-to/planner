package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.HttpTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import to.wim.planner.data.api.ClickUpClient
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
import to.wim.planner.data.auth.save
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskDates
import java.time.LocalDateTime
import java.time.ZoneId

/** A task planned twice in a row: its writes go one after the other (audit 2026-12-23, round 3). */
class PlanTurnsTest {
    private val zone = ZoneId.of("Europe/Brussels")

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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    /** What each write of the planning did: the first one is slow. */
    private val sent = mutableListOf<String>()
    private var running = 0
    private var together = 0
    private var refuse: (Int) -> Boolean = { false }

    private val http = object : HttpTransport {
        override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            if (method != "PATCH" || "/pages/" !in url) return HttpResponse(200, "{}")
            val n = sent.size + 1
            sent += Regex("2026-12-\\d\\dT\\d\\d").find(body!!)!!.value
            running++
            together = maxOf(together, running)
            delay(if (n == 1) 80 else 10)
            running--
            return if (refuse(n)) HttpResponse(400, """{"code":"validation_error","message":"no"}""") else HttpResponse(200, "{}")
        }
    }

    private val task = Task("t1", SourceKind.NOTION, "https://www.notion.so/t1", "p", "notion:db", "Bellen", planWhere = TaskDates.NOTION, planProp = "Gepland", ps = "2026-12-05T10:00:00+01:00", pe = "2026-12-05T11:00:00+01:00")

    @Suppress("UNCHECKED_CAST")
    private fun repo(): PlannerRepository {
        val store = MemoryTokenStore().apply { save(Service.NOTION, StoredAccount("n", "r", null)) }
        val accounts = Accounts(store, FakeAuthApi())
        val google = ServiceCaller(http, accounts, Service.GOOGLE)
        val repo = PlannerRepository(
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
        )
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(tasks = listOf(task)))
        return repo
    }

    private fun plan(day: Int) = LocalDateTime.of(2026, 12, day, 14, 0).atZone(zone).toInstant().toEpochMilli().let { Plan(it, it + 3_600_000, false) }
    private fun day(repo: PlannerRepository) = repo.state.value.data.tasks.single().ps?.take(10)

    @Test
    fun `moved twice quickly the last day stays, here and in Notion`() = runBlocking {
        val repo = repo()
        val first = launch { assertTrue(repo.planTask(task, plan(6), quiet = true)) }
        delay(20)
        assertTrue(repo.planTask(repo.state.value.data.tasks.single(), plan(7), quiet = true))
        first.join()
        assertEquals(listOf("2026-12-06T14", "2026-12-07T14"), sent)
        assertEquals(1, together)
        assertEquals("2026-12-07", day(repo))
        scope.cancel()
    }

    @Test
    fun `a refused day goes back to what Notion has, not over a newer one`() = runBlocking {
        refuse = { it == 1 }
        val repo = repo()
        val first = launch { assertFalse(repo.planTask(task, plan(6), quiet = true)) }
        delay(20)
        assertTrue(repo.planTask(repo.state.value.data.tasks.single(), plan(7), quiet = true))
        first.join()
        assertEquals("2026-12-07", day(repo))
        refuse = { it >= 3 }
        val third = launch { assertFalse(repo.planTask(repo.state.value.data.tasks.single(), plan(8), quiet = true)) }
        delay(2)
        assertFalse(repo.planTask(repo.state.value.data.tasks.single(), plan(9), quiet = true))
        third.join()
        assertEquals("both refused", "2026-12-07", day(repo))
        scope.cancel()
    }
}
