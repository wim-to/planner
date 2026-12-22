package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxResponse
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.SeriesScope
import to.wim.planner.data.model.a
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.time.LocalDateTime
import java.time.ZoneId

/** What an edit or an Undo of an event writes to Google. */
class EventWritesTest {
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
    private var zoneName = "Europe/Brussels"

    private fun master() = """{"id":"s","summary":"Weekly","status":"confirmed","recurrence":["RRULE:FREQ=WEEKLY;BYDAY=MO"],
        "start":{"dateTime":"2026-11-02T10:00:00+01:00","timeZone":"$zoneName"},"end":{"dateTime":"2026-11-02T11:00:00+01:00","timeZone":"$zoneName"}}"""

    private val http = FakeHttp { method, url, _, body ->
        when {
            offline -> HttpResponse(0, "")
            "/calendars/" !in url -> HttpResponse(404, "{}")
            method == "GET" -> HttpResponse(200, if (url.substringBefore('?').endsWith("/events/s")) master() else """{"items":[]}""")
            else -> {
                sent += "$method ${url.substringAfter("/calendars/").substringBefore('?')}" to body?.let { PlannerJson.parseToJsonElement(it).jsonObject }
                HttpResponse(if (method == "DELETE") 204 else 200, if (method == "DELETE") "" else master())
            }
        }
    }

    private fun repo(): PlannerRepository {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }
        val accounts = Accounts(store, FakeAuthApi())
        val direct = ServiceCaller(http, accounts, Service.GOOGLE)
        val memory = object : OutboxStorage {
            var text: String? = null

            override fun load() = text

            override fun save(text: String?) {
                this.text = text
            }
        }
        val outbox = Outbox(memory, { _, req -> direct.raw(req.method, Outbox.urlOf(GoogleCalendarClient.BASE, req), req.body) }, bases = mapOf("google" to GoogleCalendarClient.BASE))
        val google = ServiceCaller(http, accounts, Service.GOOGLE, outbox = outbox)
        return PlannerRepository(
            accounts = accounts,
            google = GoogleCalendarClient(google),
            notion = NotionClient(ServiceCaller(http, accounts, Service.NOTION)),
            clickup = ClickUpClient(ServiceCaller(http, accounts, Service.CLICKUP)),
            gtasks = GoogleTasksClient(direct),
            toggl = TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL)),
            settingsSync = DocSyncer(Server(), Memory(), PlannerRepository::settingsMerge, PlannerRepository::settingsNormalize, PlannerRepository.settingsDefaults),
            planningSync = DocSyncer(Server(), Memory(), PlannerRepository::planningMerge, PlannerRepository::planningNormalize, PlannerRepository.planningNormalize(JsonObject(emptyMap()))),
            cache = null,
            scope = scope,
            zone = { zone },
            outbox = outbox,
        )
    }

    private fun ms(month: Int, day: Int, hour: Int) = LocalDateTime.of(2026, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    /** The occurrence of 30 November, moved on its own to Wednesday 2 December 15:00 to 17:00 when [moved]. */
    private fun one(moved: Boolean = false) = CalEvent(
        "work", "s_1", "Weekly", start = if (moved) ms(12, 2, 15) else ms(11, 30, 10), end = if (moved) ms(12, 2, 17) else ms(11, 30, 11),
        recurring = true, recurringEventId = "s", originalStart = ms(11, 30, 10),
    )

    @Test
    fun `following from a moved occurrence without a new time stays on the days of the series`() = runBlocking {
        val e = one(moved = true)
        assertTrue(repo().updateEvent(e, EventDraft("New", e.start, e.end, false, null), false, scope = SeriesScope.FOLLOWING))
        val body = sent.first().second
        assertEquals("POST work/events", sent.first().first)
        assertEquals("New", body.s("summary"))
        assertEquals("2026-11-30T10:00:00+01:00", body.o("start").s("dateTime"))
        assertEquals("2026-11-30T11:00:00+01:00", body.o("end").s("dateTime"))
        assertEquals("[\"RRULE:FREQ=WEEKLY;BYDAY=MO\"]", body.a("recurrence").toString())
        scope.cancel()
    }

    @Test
    fun `a series in another time zone keeps that zone`() = runBlocking {
        zoneName = "America/New_York"
        val e = one()
        val later = EventDraft("Weekly", ms(11, 30, 12), ms(11, 30, 13), false, null)
        val repo = repo()
        for ((draft, way) in listOf(later to SeriesScope.ALL, later to SeriesScope.FOLLOWING, EventDraft("New", e.start, e.end, false, null) to SeriesScope.FOLLOWING)) {
            sent.clear()
            assertTrue(repo.updateEvent(e, draft, false, scope = way))
            assertEquals("America/New_York", sent.first().second.o("start").s("timeZone"))
            assertEquals("America/New_York", sent.first().second.o("end").s("timeZone"))
        }
        scope.cancel()
    }

    @Test
    fun `another time zone keeps the clock times of the whole series, from here on, or of one`() = runBlocking {
        val repo = repo()
        val ny = ZoneId.of("America/New_York")
        fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 11, day, hour, 0).atZone(ny).toInstant().toEpochMilli()
        val draft = EventDraft("Weekly", at(30, 10), at(30, 11), false, null, timeZone = ny.id)
        suspend fun save(way: SeriesScope): JsonObject? {
            sent.clear()
            assertTrue(repo.updateEvent(one(), draft, false, scope = way))
            return sent.first().second
        }
        val all = save(SeriesScope.ALL)
        assertEquals("2026-11-02T10:00:00-05:00", all.o("start").s("dateTime"))
        assertEquals("America/New_York", all.o("start").s("timeZone"))
        assertEquals("[\"RRULE:FREQ=WEEKLY;BYDAY=MO\"]", all.a("recurrence").toString())
        for (way in listOf(SeriesScope.FOLLOWING, SeriesScope.THIS)) {
            val body = save(way)
            assertEquals("2026-11-30T10:00:00-05:00", body.o("start").s("dateTime"))
            assertEquals("2026-11-30T11:00:00-05:00", body.o("end").s("dateTime"))
            assertEquals("America/New_York", body.o("start").s("timeZone"))
        }
        scope.cancel()
    }

    private fun draft(repeat: EventRepeat.Rule, e: CalEvent = one()) = EventDraft(e.title, e.start, e.end, false, null, repeat = repeat)

    @Test
    fun `another rule for the whole series, from here on, or none`() = runBlocking {
        val repo = repo()
        val two = EventRepeat.Rule(EventRepeat.WEEKLY, 2, listOf(1))
        assertEquals("[\"RRULE:FREQ=WEEKLY;BYDAY=MO\"]", repo.seriesOf(one()).a("recurrence").toString())
        suspend fun save(r: EventRepeat.Rule, way: SeriesScope): List<Pair<String, JsonObject?>> {
            sent.clear()
            assertTrue(repo.updateEvent(one(), draft(r), false, scope = way))
            return sent.toList()
        }

        val (call, all) = save(two, SeriesScope.ALL).single()
        assertEquals("PATCH work/events/s", call)
        assertEquals("[\"RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO\"]", all.a("recurrence").toString())
        assertEquals("2026-11-02T10:00:00+01:00", all.o("start").s("dateTime"))

        // The last Monday of the month: the first one on or after the series' start.
        val monthly = save(EventRepeat.Rule(EventRepeat.MONTHLY, by = EventRepeat.By.LAST), SeriesScope.ALL).single().second
        assertEquals("[\"RRULE:FREQ=MONTHLY;BYDAY=-1MO\"]", monthly.a("recurrence").toString())
        assertEquals(listOf("2026-11-30T10:00:00+01:00", "2026-11-30T11:00:00+01:00"), listOf("start", "end").map { monthly.o(it).s("dateTime") })

        val following = save(two.copy(end = EventRepeat.End.COUNT, count = 4), SeriesScope.FOLLOWING)
        assertEquals(listOf("POST work/events", "PATCH work/events/s"), following.map { it.first })
        assertEquals("[\"RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO;COUNT=4\"]", following[0].second.a("recurrence").toString())
        assertEquals("[\"RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261130T085959Z\"]", following[1].second.a("recurrence").toString())

        // No longer repeating: the event that was open is the one that stays.
        val once = save(EventRepeat.Rule(), SeriesScope.ALL).single().second!!
        assertEquals(JsonNull, once["recurrence"])
        assertEquals("2026-11-30T10:00:00+01:00", once.o("start").s("dateTime"))
        assertFalse(save(EventRepeat.Rule(), SeriesScope.FOLLOWING).first().second!!.containsKey("recurrence"))
        scope.cancel()
    }

    @Test
    fun `one event starts repeating, and undo makes it one event again`() = runBlocking {
        val e = CalEvent("work", "e2", "Review", start = ms(12, 6, 14), end = ms(12, 6, 15))
        val repo = repo()
        val notices = mutableListOf<Notice>()
        scope.launch { repo.notices.collect { notices += it } }
        assertTrue(repo.updateEvent(e, draft(EventRepeat.Rule(EventRepeat.DAILY, 2), e), false))
        val (call, body) = sent.single()
        assertEquals(listOf("PATCH work/events/e2", "[\"RRULE:FREQ=DAILY;INTERVAL=2\"]", "Europe/Brussels"), listOf(call, body.a("recurrence").toString(), body.o("start").s("timeZone")))
        sent.clear()
        (notices.last() as Notice.EventSaved).undo!!()
        assertEquals(JsonNull, sent.single().second!!["recurrence"])
        scope.cancel()
    }

    @Test
    fun `undo of a delete without a connection keeps the whole event`() = runBlocking {
        val e = CalEvent("work", "e9", "Review", start = ms(12, 6, 14), end = ms(12, 6, 15))
        val repo = repo()
        val notices = mutableListOf<Notice>()
        scope.launch { repo.notices.collect { notices += it } }
        offline = true
        assertTrue(repo.deleteEvent(e, false))
        (notices.last() as Notice.EventDeleted).undo!!()
        assertEquals("Review", repo.state.value.data.events.single { it.id == "e9" }.title)
        offline = false
        repo.flushOutbox()
        val (call, body) = sent.last()
        assertEquals(listOf("POST work/events", "e9", "Review", "confirmed"), listOf(call, body.s("id"), body.s("summary"), body.s("status")))
        scope.cancel()
    }
}
