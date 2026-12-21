package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.EventDraft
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
import java.time.LocalDateTime
import java.time.ZoneId

/** A new event made with "+" says "Afspraak gemaakt", as on Windows; a change to one still says "bewaard". */
class CreatedNoticeTest {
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

    private val event = """{"id":"e1","summary":"Overleg","start":{"dateTime":"2026-12-06T14:00:00+01:00"},"end":{"dateTime":"2026-12-06T15:00:00+01:00"}}"""

    private fun ms(h: Int) = LocalDateTime.of(2026, 12, 6, h, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a new event confirms with created, quiet stays silent`() = runBlocking {
        val notices = mutableListOf<Notice>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val http = FakeHttp { method, _, _, _ -> if (method == "DELETE") HttpResponse(204, "") else HttpResponse(200, event) }
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }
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
        scope.launch { repo.notices.collect { notices += it } }
        val draft = EventDraft("Overleg", ms(14), ms(15), false, null)
        assertNotNull(repo.createEvent("primary", draft))
        assertNotNull(repo.createEvent("primary", draft, quiet = true))
        assertNotNull(repo.createEvent("primary", draft, created = Notice.SlotCreated()))
        assertEquals(2, notices.size)
        assertTrue(notices[0] is Notice.EventCreated)
        assertTrue(notices[1] is Notice.SlotCreated)
        // Ongedaan maken deletes the new event again (spec 4.4: every save can be undone).
        assertNotNull((notices[0] as Notice.EventCreated).undo)
        (notices[0] as Notice.EventCreated).undo!!()
        assertTrue(http.requests.any { it.startsWith("DELETE ") && "/events/e1" in it })
        // A repeating one: Google answers the series, and undo takes its occurrences away too.
        val series = draft.copy(recurrence = listOf("RRULE:FREQ=DAILY"))
        assertNotNull(repo.createEvent("primary", series))
        http.requests.clear()
        (notices.last() as Notice.EventCreated).undo!!()
        assertEquals(1, http.requests.count { it.startsWith("DELETE ") && "/events/e1" in it })
        assertTrue(repo.state.value.data.events.none { it.id == "e1" || it.recurringEventId == "e1" })
        scope.cancel()
    }
}
