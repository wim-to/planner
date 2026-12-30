package to.wim.planner.data.repo

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient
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
import to.wim.planner.data.model.Dates
import java.net.URLDecoder
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** Items took seconds to appear while scrolling: the events of the days on screen wait for nothing else (Wim, 2026-12-30). */
class ScrollLoadTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val today = LocalDate.of(2026, 12, 16)
    private fun at(days: Long) = Dates.startOfDay(today.plusDays(days), zone)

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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private var now = at(0) + 12 * Dates.HOUR
    private var offline = false

    /** The days from [today] that have an event of an hour at 10:00. */
    private var days = listOf(0L, 40L, 80L, 300L)

    /** Holds back the list of calendars, which only a refresh reads. */
    private var gate: CompletableDeferred<Unit>? = null
    private val asked = mutableListOf<Pair<Long, Long>>()

    private val http = object : HttpTransport {
        override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            if (offline) return HttpResponse(0, "")
            if ("/calendarList" in url) {
                gate?.await()
                return HttpResponse(200, """{"items":[{"id":"work","summary":"Work","accessRole":"owner","selected":true}]}""")
            }
            if ("/calendars/work/events" !in url) return HttpResponse(200, """{"items":[]}""")
            val q = url.substringAfter('?').split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            fun ms(key: String) = OffsetDateTime.parse(q.getValue(key)).toInstant().toEpochMilli()
            val (from, to) = ms("timeMin") to ms("timeMax")
            asked += from to to
            val items = days.map { it to at(it) + 10 * Dates.HOUR }.filter { (_, s) -> s in from until to }.joinToString(",") { (d, s) ->
                """{"id":"d$d","summary":"Item","status":"confirmed","start":{"dateTime":"${Dates.offsetIso(s, zone)}"},"end":{"dateTime":"${Dates.offsetIso(s + Dates.HOUR, zone)}"}}"""
            }
            return HttpResponse(200, """{"items":[$items]}""")
        }
    }

    private val repo = run {
        val accounts = Accounts(MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }, FakeAuthApi())
        val google = ServiceCaller(http, accounts, Service.GOOGLE)
        PlannerRepository(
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
            clock = { now },
        )
    }

    private fun ids() = repo.state.value.data.events.map { it.id }.sorted()
    private fun range() = repo.state.value.data.let { it.rangeFrom to it.rangeTo }

    @After
    fun stop() = scope.cancel()

    @Test
    fun `scrolling shows its events while a refresh still waits, and the refresh leaves them there`() = runBlocking {
        for (fresh in listOf(false, true)) {
            repo.refresh(at(-20), at(20), keepRest = false)
            assertEquals(listOf("d0"), ids())
            gate = CompletableDeferred()
            val refresh = async(Dispatchers.Default) { repo.refresh(at(-20), at(20), keepRest = !fresh) }
            withTimeout(5_000) { assertTrue(repo.loadStretch(at(20), at(50), keepAll = false)) }
            assertEquals(listOf("d0", "d40"), ids())
            gate!!.complete(Unit)
            refresh.await()
            assertEquals("fresh: $fresh", listOf("d0", "d40"), ids())
            assertEquals(at(-20) to at(50), range())
            gate = null
        }
    }

    @Test
    fun `a jump far away stays on screen when the refresh of the weeks before ends`() = runBlocking {
        repo.refresh(at(-20), at(20))
        gate = CompletableDeferred()
        val refresh = async(Dispatchers.Default) { repo.refresh(at(-20), at(20)) }
        withTimeout(5_000) { assertTrue(repo.loadStretch(at(280), at(320), keepAll = false)) }
        gate!!.complete(Unit)
        refresh.await()
        assertEquals(listOf("d300"), ids())
        assertEquals(at(280) to at(320), range())
    }

    @Test
    fun `loaded weeks are asked again only when that was a while ago or something changed`() = runBlocking {
        repo.refresh(at(-20), at(20))
        repo.loadStretch(at(20), at(50))
        asked.clear()
        days = listOf(0, 41)
        assertTrue(repo.loadStretch(at(20), at(50), renew = 5 * Dates.MINUTE))
        assertEquals(emptyList<Pair<Long, Long>>(), asked)
        repo.staleEvents()
        assertTrue(repo.loadStretch(at(20), at(50), renew = 5 * Dates.MINUTE))
        assertEquals(listOf("d0", "d41"), ids())
        now += 6 * Dates.MINUTE
        asked.clear()
        assertTrue(repo.loadStretch(at(20), at(50), renew = 5 * Dates.MINUTE))
        assertEquals(listOf(at(20) to at(50)), asked)
    }

    @Test
    fun `without a connection new weeks are not known as empty`() = runBlocking {
        repo.refresh(at(-20), at(20))
        offline = true
        assertFalse(repo.loadStretch(at(20), at(50)))
        assertEquals(at(-20) to at(20), range())
        assertEquals(listOf("d0"), ids())
    }

    @Test
    fun `a year of events at most stays`() = runBlocking {
        repo.refresh(at(-20), at(20))
        for (d in 20L..500L step 60) repo.loadStretch(at(d), at(d + 60), keepAll = false)
        assertEquals(listOf("d300"), ids())
        assertTrue(range().second - range().first <= 401 * Dates.DAY)
    }
}
