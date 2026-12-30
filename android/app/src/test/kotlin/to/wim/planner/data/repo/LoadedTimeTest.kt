package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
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
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.TimeEntry
import java.time.LocalDate
import java.time.ZoneId

/** This week's tracked time stays known whatever stretch the calendar shows (audit 2026-12-29, round 7). */
class LoadedTimeTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val today = LocalDate.of(2026, 12, 16)
    private fun at(day: LocalDate) = Dates.startOfDay(day, zone)

    private class Server : DocApi {
        override suspend fun get(): SyncedDoc? = null
        override suspend fun put(data: JsonObject, baseUpdatedAt: Long) = PutResult.Saved(baseUpdatedAt + 1)
    }

    private class Memory(var state: SyncState = SyncState()) : SyncStateStore {
        override suspend fun load() = state
        override suspend fun save(state: SyncState) {
            this.state = state
        }
    }

    private fun repo(scope: CoroutineScope, seed: PlannerData): PlannerRepository {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(500, "{}") }
        val accounts = Accounts(MemoryTokenStore(), FakeAuthApi())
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
            clock = { at(today) + 12 * Dates.HOUR },
            demo = DemoServer(seed),
        )
    }

    @Test
    fun `another season on screen, refreshed there or not, leaves this week's time`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val far = today.plusDays(300)
        val seed = PlannerData(
            events = listOf(CalEvent("work", "far", "Later", start = at(far), end = at(far) + Dates.HOUR)),
            entries = listOf(TimeEntry("e", "p", "Mail", start = at(today) + 9 * Dates.HOUR, end = at(today) + 10 * Dates.HOUR)),
        )
        val repo = repo(scope, seed)
        val data = { repo.state.value.data }
        repo.refresh(at(today.minusDays(20)), at(today.plusDays(20)))
        for (keep in listOf(true, false)) {
            repo.refresh(at(far.minusDays(20)), at(far.plusDays(20)), keepRest = keep)
            assertEquals("$keep", listOf("far"), data().events.map { it.id })
            assertEquals("$keep", listOf("e"), data().entries.map { it.id })
            assertTrue(data().entriesFrom <= at(LocalDate.of(2026, 12, 14)) && data().entriesTo >= at(LocalDate.of(2026, 12, 21)))
        }
        scope.cancel()
    }
}
