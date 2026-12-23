package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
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
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.data.model.a
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Android stops the app a moment after a change: what was just made is still known at the next start (audit 2026-12-22, round 18). */
class StoppedAppTest {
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
    private val sent = mutableListOf<Pair<String, JsonObject?>>()
    private var offline = false

    private fun id(c: Char) = "$c".repeat(32)
    private fun url(c: Char) = "https://www.notion.so/" + id(c)
    private fun ms(hour: Int, min: Int = 0) = LocalDateTime.of(2026, 12, 22, hour, min).atZone(zone).toInstant().toEpochMilli()

    private fun list(vararg tasks: Char) = Slots.format("Werk", tasks.map { "Taak $it" to url(it) }, tasks.map { 30 })

    /** The slot as Google has it. */
    private var description = list('a', 'b')
    private var page = ""
    /** What Google's list of the calendar gives. */
    private var calendar = ""
    /** Holds a write of the slot until it opens; [holding] tells that one waits. */
    private var hold: java.util.concurrent.CountDownLatch? = null
    private val holding = java.util.concurrent.CountDownLatch(1)

    private fun slotJson() = PlannerJson.encodeToString(
        JsonObject.serializer(),
        jsonOf(
            "id" to "slot", "summary" to "Werk", "status" to "confirmed", "description" to description,
            "start" to jsonOf("dateTime" to "2026-12-22T10:00:00+01:00"), "end" to jsonOf("dateTime" to "2026-12-22T12:00:00+01:00"),
        ),
    )


    private val http = FakeHttp { method, url, _, body ->
        val path = url.substringBefore('?')
        when {
            offline -> HttpResponse(0, "")
            method == "PATCH" && path.endsWith("/events/slot") && hold != null -> {
                holding.countDown()
                hold?.await()
                HttpResponse(200, slotJson())
            }
            method == "GET" && path.endsWith("/calendarList") && calendar.isNotEmpty() -> HttpResponse(200, """{"items":[{"id":"slots","summary":"Werk","primary":true,"accessRole":"owner"}]}""")
            method == "GET" && path.endsWith("/calendars/slots/events") -> HttpResponse(200, """{"items":[$calendar]}""")
            method == "GET" && path.endsWith("/events/slot") -> HttpResponse(200, slotJson())
            method == "GET" && "/pages/" in path -> HttpResponse(200, page)
            method == "GET" -> HttpResponse(200, """{"items":[]}""")
            else -> {
                val o = body?.takeIf { it.isNotEmpty() }?.let { PlannerJson.parseToJsonElement(it).jsonObject }
                sent += "$method ${path.substringAfterLast("/v3/").substringAfterLast("/v1/")}" to o
                o.s("description")?.takeIf { path.endsWith("/events/slot") }?.let { description = it }
                HttpResponse(if (method == "DELETE") 204 else 200, if (method == "DELETE") "" else if (path.endsWith("/events/slot")) slotJson() else if (path.endsWith("/pages")) """{"id":"11111111-1111-1111-1111-111111111111","url":"https://www.notion.so/x","properties":{}}""" else "{}")
            }
        }
    }

    private val box = object : OutboxStorage {
        var text: String? = null
        override fun load() = text
        override fun save(text: String?) { this.text = text }
    }
    private val cache = java.nio.file.Files.createTempFile("planner", ".json").toFile().apply { deleteOnExit() }
    private val setMem = Memory()
    private val planMem = Memory()
    private val setSrv = Server()
    private val planSrv = Server()

    private fun repo(): PlannerRepository {
        val store = MemoryTokenStore().apply {
            save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null))
            save(Service.NOTION, StoredAccount("n", "r", null))
            save(Service.TOGGL, StoredAccount("t", null, null))
        }
        val accounts = Accounts(store, FakeAuthApi())
        val direct = ServiceCaller(http, accounts, Service.GOOGLE)
        val nd = ServiceCaller(http, accounts, Service.NOTION)
        val bases = mapOf("google" to GoogleCalendarClient.BASE, "notion" to NotionClient.BASE)
        val outbox = Outbox(box, { sv, req -> (if (sv == "notion") nd else direct).raw(req.method, Outbox.urlOf(bases.getValue(sv), req), req.body) }, bases = bases)
        val google = ServiceCaller(http, accounts, Service.GOOGLE, outbox = outbox)
        return PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(google),
            notion = NotionClient(ServiceCaller(http, accounts, Service.NOTION, outbox = outbox)),
            clickup = ClickUpClient(ServiceCaller(http, accounts, Service.CLICKUP)),
            gtasks = GoogleTasksClient(direct),
            toggl = TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL)),
            settingsSync = DocSyncer(setSrv, setMem, PlannerRepository::settingsMerge, PlannerRepository::settingsNormalize, PlannerRepository.settingsDefaults),
            planningSync = DocSyncer(planSrv, planMem, PlannerRepository::planningMerge, PlannerRepository::planningNormalize, PlannerRepository.planningNormalize(JsonObject(emptyMap()))),
            cache = CacheFile(cache),
            scope = scope,
            zone = { zone },
            outbox = outbox,
        )
    }

    private fun task(c: Char) = Task(id(c), SourceKind.NOTION, url(c), "p", "notion:db", "Taak $c", planWhere = TaskDates.PLANNER, ps = "2026-12-22T10:00:00+01:00", pe = "2026-12-22T10:30:00+01:00")

    /** A phone that loaded the slot with tasks a and b; nobody asks Google again unless the change does. */
    @Suppress("UNCHECKED_CAST")
    private fun shown(): Pair<PlannerRepository, CalEvent> {
        val repo = repo()
        val slot = CalEvent("slots", "slot", "Werk", description = list('a', 'b'), start = ms(10), end = ms(12), projectId = "p")
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(events = listOf(slot), tasks = listOf(task('a'), task('b')), rangeFrom = ms(0), rangeTo = ms(23)))
        repo.updateSettings { it.copy(projects = listOf(Project("p", "Werk", "#3366ff", slotCal = "slots", time = cfg))) }
        assertEquals(listOf(id('a'), id('b')), repo.state.value.membership.members[slot.key]?.map { it.id })
        return repo to slot
    }

    private fun tasksNow() = Slots.parse(description, "Werk", PlannerSettings()).taskIds

    private val cfg = TimeConfig("tdb", "Naam", "Datum", "Status", "Bezig", "Klaar")
    private fun alone(c: Char, h: String) = task(c).copy(ps = "2026-12-22T$h:00:00+01:00", pe = "2026-12-22T$h:30:00+01:00")

    /** As the last load saved it: slot with a and b, tasks c and d on their own. */
    private suspend fun first(): PlannerRepository {
        val (repo, slot) = shown()
        repo.start()
        @Suppress("UNCHECKED_CAST")
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(events = listOf(slot), tasks = listOf(task('a'), task('b'), alone('c', "14"), alone('d', "16"))))
        CacheFile(cache).write(PlannerJson.encodeToString(PlannerData.serializer(), state.value.data))
        return repo
    }

    private suspend fun dropTwo() {
        var repo = first()
        offline = true
        fun t(c: Char) = repo.state.value.data.tasks.first { it.id == id(c) }
        assertTrue(repo.planTask(t('c'), Plan(ms(10), ms(12), false), hostKey = "slots|slot"))
        assertTrue(repo.waiting.value > 0)
        delay(1_500)
        repo = repo()
        repo.start()
        assertTrue(repo.planTask(t('d'), Plan(ms(10), ms(12), false), hostKey = "slots|slot"))
        offline = false
        repo.flushOutbox()
        assertEquals(setOf(id('a'), id('b'), id('c'), id('d')), tasksNow().toSet())
        scope.cancel()
    }

    @Test
    fun `two tasks dropped offline with a restart between`() = runBlocking { dropTwo() }

    @Test
    fun `a timer started offline is still known after a restart`() = runBlocking {
        var repo = first()
        offline = true
        assertTrue(repo.startTimer("p", "Mail", null, null, null, emptyMap()) != null)
        delay(1_500)
        repo = repo()
        repo.start()
        assertTrue(repo.runningEntry() != null)
        scope.cancel()
    }

    @Test
    fun `a timer started online is still known after a restart`() = runBlocking {
        var repo = first()
        page = """{"id":"11111111-1111-1111-1111-111111111111"}"""
        assertTrue(repo.startTimer("p", "Mail", null, null, null, emptyMap()) != null)
        delay(1_500)
        repo = repo()
        repo.start()
        assertTrue(repo.runningEntry() != null)
        scope.cancel()
    }

    @Test
    fun `nothing of an account that signed out is written afterwards`() = runBlocking {
        val repo = first()
        repo.forgetLoaded()
        delay(1_500)
        assertTrue("slot" !in cache.readText())
        scope.cancel()
    }

    @Test
    fun `a timer started offline and sent later stays when Notion's list doesn't have it yet (audit 2026-12-23)`() = runBlocking {
        val repo = first()
        offline = true
        assertTrue(repo.startTimer("p", "Mail", null, null, null, emptyMap()) != null)
        // Longer ago than a new timer is waited for.
        val field = PlannerRepository::class.java.getDeclaredField("recentlyStarted").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val started = field.get(repo) as MutableMap<String, Long>
        started.keys.toList().forEach { started[it] = 0L }
        offline = false
        repo.flushOutbox()
        assertEquals("11111111111111111111111111111111", repo.runningEntry()?.id?.replace("-", ""))
        val now = System.currentTimeMillis()
        repo.refresh(now - 86_400_000L, now + 86_400_000L)
        assertEquals("11111111111111111111111111111111", repo.runningEntry()?.id?.replace("-", ""))
        scope.cancel()
    }

    @Test
    fun `a load that ended during a write is shown after it (audit 2026-12-23)`() = runBlocking {
        val repo = first()
        val other = slotJson().replace("\"slot\"", "\"new\"").replace("Werk", "Nieuw")
        calendar = slotJson()
        repo.refresh(ms(0), ms(23))
        val slot = repo.state.value.data.events.first { it.id == "slot" }
        val gate = java.util.concurrent.CountDownLatch(1)
        hold = gate
        val write = scope.launch(Dispatchers.IO) { repo.moveEvent(slot, ms(11), ms(13), false) }
        assertTrue(holding.await(5, java.util.concurrent.TimeUnit.SECONDS))
        // Somebody else made an event; the poll that sees it ends while the move is on its way.
        calendar = "${slotJson()},$other"
        repo.refresh(ms(0), ms(23))
        gate.countDown()
        write.join()
        var tries = 0
        while (repo.state.value.data.events.none { it.id == "new" } && tries++ < 100) delay(20)
        assertTrue(repo.state.value.data.events.any { it.id == "new" })
        scope.cancel()
    }
}
