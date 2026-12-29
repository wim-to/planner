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
import to.wim.planner.data.model.Attendee
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.data.model.Guest
import to.wim.planner.data.model.Guests
import to.wim.planner.data.model.MeetingLink
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxResponse
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.PlanningDoc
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
    private var stamp = ""

    /** The days left out of the series by hand, and its occurrences as Google lists them. */
    private var leftOut = ""
    private var instances = ""
    private var refuseInstances = false

    private val occurrence = """{"id":"s_20261130T090000Z","summary":"Kick-off","description":"my notes","location":"Room 9","status":"confirmed","recurringEventId":"s",
        "originalStartTime":{"dateTime":"2026-11-30T10:00:00+01:00"},"start":{"dateTime":"2026-12-02T15:00:00+01:00"},"end":{"dateTime":"2026-12-02T17:00:00+01:00"}}"""

    private fun master() = """{"id":"s","summary":"Weekly","status":"confirmed","recurrence":["RRULE:FREQ=WEEKLY;BYDAY=MO"$leftOut],
        "start":{"dateTime":"2026-11-02T10:00:00+01:00","timeZone":"$zoneName"},"end":{"dateTime":"2026-11-02T11:00:00+01:00","timeZone":"$zoneName"}$stamp}"""

    private val http = FakeHttp { method, url, _, body ->
        when {
            offline -> HttpResponse(0, "")
            "/calendars/" !in url -> HttpResponse(404, "{}")
            refuseInstances && "/instances" in url -> HttpResponse(400, "{}")
            method == "GET" -> HttpResponse(
                200,
                url.substringBefore('?').let { path ->
                    when {
                        path.endsWith("/events/s") -> master()
                        path.endsWith("/events/s_20261130T090000Z") -> occurrence
                        path.endsWith("/instances") -> """{"items":[$instances]}"""
                        else -> """{"items":[]}"""
                    }
                },
            )
            else -> {
                sent += "$method ${url.substringAfter("/calendars/").substringBefore('?')}" to body?.let { PlannerJson.parseToJsonElement(it).jsonObject }
                // A new event keeps the id it was sent with.
                val id = sent.last().second.s("id") ?: "s"
                HttpResponse(if (method == "DELETE") 204 else 200, if (method == "DELETE") "" else master().replace("\"id\":\"s\"", "\"id\":\"$id\""))
            }
        }
    }

    private fun repo(links: Map<String, String> = emptyMap()): PlannerRepository {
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
            planningSync = DocSyncer(Server(), Memory(SyncState(local = PlanningDoc.encode(PlanningDoc(meetings = links.mapValues { (_, id) -> MeetingLink("work", id) })))), PlannerRepository::planningMerge, PlannerRepository::planningNormalize, PlannerRepository.planningNormalize(JsonObject(emptyMap()))),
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

    // Fourth audit round (docs/audit/2026-12-22/report.md); the same cases as store/auditSeries.test.js.

    private val open = "s_20261130T090000Z"

    @Test
    fun `a series that stops repeating leaves the open occurrence with its own text and time`() = runBlocking {
        val repo = repo()
        val e = one(moved = true).copy(id = open, title = "Kick-off", description = "my notes", location = "Room 9")
        for (way in listOf(SeriesScope.ALL, SeriesScope.FOLLOWING)) {
            sent.clear()
            assertTrue(repo.updateEvent(e, draft(EventRepeat.Rule(), e), false, scope = way))
            val body = sent.first().second
            assertEquals(listOf("Kick-off", "my notes", "Room 9"), listOf("summary", "description", "location").map { body.s(it) })
            assertEquals(listOf("2026-12-02T15:00:00+01:00", "2026-12-02T17:00:00+01:00"), listOf("start", "end").map { body.o(it).s("dateTime") })
        }
        scope.cancel()
    }

    @Test
    fun `task links and the meeting note follow the occurrences that Google renames`() = runBlocking {
        val e = one().copy(id = open, noteId = "n1")
        val later = listOf(ms(11, 30, 11), ms(11, 30, 12))
        suspend fun links(way: SeriesScope, d: EventDraft): Map<String, String> {
            sent.clear()
            val repo = repo(mapOf("notion:t0" to "s_20261109T090000Z", "notion:t1" to open, "notion:t2" to "s_20261207T090000Z"))
            repo.start()
            sent.clear()
            assertTrue(repo.updateEvent(e, d, false, scope = way))
            return repo.planning.value.meetings.mapValues { it.value.ev }
        }
        val moved = links(SeriesScope.ALL, EventDraft(e.title, later[0], later[1], false, null))
        assertEquals(mapOf("notion:t0" to "s_20261109T100000Z", "notion:t1" to "s_20261130T100000Z", "notion:t2" to "s_20261207T100000Z"), moved)
        assertTrue(sent.any { (call, body) -> call == "PATCH work/events/s_20261130T100000Z" && body.o("extendedProperties").o("private") != null })
        val zoned = links(SeriesScope.ALL, EventDraft(e.title, ms(11, 30, 16), ms(11, 30, 17), false, null, timeZone = "America/New_York"))
        assertEquals("s_20261130T150000Z", zoned["notion:t1"])
        val split = links(SeriesScope.FOLLOWING, EventDraft("New", e.start, e.end, false, null))
        val made = split.getValue("notion:t1").removeSuffix("_20261130T090000Z")
        assertTrue(made != "s")
        assertEquals(mapOf("notion:t0" to "s_20261109T090000Z", "notion:t1" to "${made}_20261130T090000Z", "notion:t2" to "${made}_20261207T090000Z"), split)
        scope.cancel()
    }

    @Test
    fun `days left out and occurrences deleted on their own stay away when the series changes`() = runBlocking {
        val repo = repo()
        leftOut = ",\"EXDATE;TZID=Europe/Brussels:20261221T100000\""
        instances = """{"status":"cancelled","originalStartTime":{"dateTime":"2026-12-14T10:00:00+01:00"}},{"status":"confirmed","originalStartTime":{"dateTime":"2026-12-07T10:00:00+01:00"}}"""
        val e = one().copy(id = open)
        assertTrue(repo.updateEvent(e, EventDraft("New", e.start, e.end, false, null), false, scope = SeriesScope.FOLLOWING))
        assertEquals("""["RRULE:FREQ=WEEKLY;BYDAY=MO","EXDATE;TZID=Europe/Brussels:20261221T100000","EXDATE:20261214T090000Z"]""", sent.first().second.a("recurrence").toString())
        sent.clear()
        assertTrue(repo.updateEvent(e, EventDraft(e.title, ms(12, 1, 11), ms(12, 1, 12), false, null), false, scope = SeriesScope.ALL))
        assertEquals("""["RRULE:FREQ=WEEKLY;BYDAY=TU","EXDATE:20261222T100000Z","EXDATE:20261215T100000Z"]""", sent.first().second.a("recurrence").toString())
        scope.cancel()
    }

    @Test
    fun `settings exported on the PC can be imported, and the phone writes the same form (audit 2026-12-23)`() {
        val repo = repo()
        val doc = """{"v":1,"theme":"dark","projects":[{"id":"p1","name":"Werk","color":"#123456"}]}"""
        assertEquals(true, repo.importSettings("""{"planner":"settings","exportedAt":"2026-12-23T10:00:00Z","data":$doc}"""))
        assertEquals(listOf("Werk"), repo.settings.value.projects.map { it.name })
        val file = repo.exportSettings()
        assertEquals("settings", PlannerJson.parseToJsonElement(file).jsonObject.s("planner"))
        assertEquals(true, repo.importSettings(doc.replace("Werk", "Thuis")))
        assertEquals(true, repo.importSettings(file))
        assertEquals(listOf("Werk"), repo.settings.value.projects.map { it.name })
        assertEquals(false, repo.importSettings(doc.replace("\"v\":1", "\"v\":2")))
        assertEquals(false, repo.importSettings("""{"planner":"settings"}"""))
        scope.cancel()
    }

    @Test
    fun `a dragged repeating event can take its whole series along (audit 2026-12-23)`() = runBlocking {
        val repo = repo()
        val f = PlannerRepository::class.java.declaredMethods.first { it.name.startsWith("setData") && !it.name.contains("default") }
        f.isAccessible = true
        f.invoke(repo, PlannerData(calendars = listOf(CalendarInfo("work", "Work", accessRole = "owner"))), false)
        val e = one().copy(id = open)
        assertTrue(repo.moveEvent(e, ms(12, 1, 11), ms(12, 1, 12), scope = SeriesScope.ALL))
        val (call, body) = sent.first { it.first.startsWith("PATCH") }
        assertEquals("PATCH work/events/s", call)
        assertEquals("""["RRULE:FREQ=WEEKLY;BYDAY=TU"]""", body.a("recurrence").toString())
        scope.cancel()
    }

    @Test
    fun `a series is left as it is when Google does not say which days were deleted`() = runBlocking {
        val repo = repo()
        refuseInstances = true
        val e = one().copy(id = open)
        assertFalse(repo.updateEvent(e, EventDraft("New", e.start, e.end, false, null), false, scope = SeriesScope.FOLLOWING))
        assertFalse(repo.updateEvent(e, EventDraft(e.title, ms(12, 1, 11), ms(12, 1, 12), false, null), false, scope = SeriesScope.ALL))
        assertEquals(emptyList<Any>(), sent)
        scope.cancel()
    }

    @Test
    fun `a repeating event made offline keeps repeating when it is moved, or deleted and put back`() = runBlocking {
        val e = CalEvent("work", "w1", "W", start = ms(12, 7, 10), end = ms(12, 7, 11), timeZone = "Europe/Brussels", recurrence = listOf("RRULE:FREQ=WEEKLY;BYDAY=MO"))
        val repo = repo()
        val notices = mutableListOf<Notice>()
        scope.launch { repo.notices.collect { notices += it } }
        assertTrue(repo.updateEvent(e, EventDraft("W", ms(12, 8, 10), ms(12, 8, 11), false, null), false))
        assertEquals("""["RRULE:FREQ=WEEKLY;BYDAY=TU"]""", sent.single().second.a("recurrence").toString())
        offline = true
        assertTrue(repo.deleteEvent(e, false))
        (notices.last() as Notice.EventDeleted).undo!!()
        offline = false
        repo.flushOutbox()
        assertEquals("""["RRULE:FREQ=WEEKLY;BYDAY=MO"]""", sent.last().second.a("recurrence").toString())
        scope.cancel()
    }

    @Test
    fun `a drag made offline stays when another device renamed the event later`() = runBlocking {
        val r = repo()
        val e = CalEvent("work", "s", "Weekly", start = ms(11, 2, 10), end = ms(11, 2, 11))
        val data = PlannerData(calendars = listOf(CalendarInfo("work", "Work", accessRole = "owner")), events = listOf(e))
        val f = PlannerRepository::class.java.declaredMethods.first { it.name.startsWith("setData") && !it.name.contains("default") }
        f.isAccessible = true
        f.invoke(r, data, false)
        val notices = mutableListOf<Notice>()
        scope.launch { r.notices.collect { notices += it } }
        offline = true
        assertTrue(r.moveEvent(e, ms(11, 2, 14), ms(11, 2, 15)))
        offline = false
        stamp = ""","updated":"2099-01-01T00:00:00Z""""
        r.flushOutbox()
        assertEquals("$notices", listOf("PATCH work/events/s"), sent.map { it.first })
    }

    @Test
    fun `a monthly series dragged from 1 May to 30 April starts on a 30th`() {
        val lines = listOf("RRULE:FREQ=MONTHLY")
        fun at(m: Int, d: Int, y: Int = 2026) = LocalDateTime.of(y, m, d, 10, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at(12, 30, 2025), to.wim.planner.data.model.Recurrence.movedStart(lines, at(1, 1), at(5, 1), at(4, 30), false, zone))
    }

    @Test
    fun `another time for the whole series or from here on loads its occurrences again (audit 2026-12-23, round 9)`() = runBlocking {
        val repo = repo()
        @Suppress("UNCHECKED_CAST")
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as kotlinx.coroutines.flow.MutableStateFlow<PlannerState>
        val later = EventDraft("Weekly", ms(11, 30, 12), ms(11, 30, 13), false, null)
        for ((way, loads) in listOf(SeriesScope.ALL to true, SeriesScope.FOLLOWING to true, SeriesScope.THIS to false)) {
            state.value = state.value.copy(data = state.value.data.copy(events = listOf(one()), rangeFrom = ms(11, 30, 0), rangeTo = ms(11, 30, 23), updatedAt = null))
            assertTrue(repo.updateEvent(one(), later, false, scope = way))
            // Loaded after the change is saved, without waiting for it.
            val loaded = kotlinx.coroutines.withTimeoutOrNull(if (loads) 5_000 else 200) { while (state.value.data.updatedAt == null) kotlinx.coroutines.delay(5) }
            assertEquals("$way", loads, loaded != null)
        }
        scope.cancel()
    }

    private fun shownEvent(r: PlannerRepository, e: CalEvent) {
        val f = PlannerRepository::class.java.declaredMethods.first { it.name.startsWith("setData") && !it.name.contains("default") }
        f.isAccessible = true
        f.invoke(r, PlannerData(calendars = listOf(CalendarInfo("work", "Work", accessRole = "owner")), events = listOf(e)), false)
    }

    @Test
    fun `an invitation is answered and a guest added offline, from the guests shown (audit 2026-12-29, round 3)`() = runBlocking {
        val people = listOf(Attendee("boss@x.be", "Boss", organizer = true, response = "accepted", comment = "Later", extra = 1), Attendee("me@x.be", self = true, response = "needsAction"))
        val e = CalEvent("work", "e5", "Review", start = ms(12, 7, 10), end = ms(12, 7, 11), attendees = people)
        val r = repo()
        shownEvent(r, e)
        offline = true
        assertTrue(r.respond(e, "accepted"))
        offline = false
        r.flushOutbox()
        val answered = sent.last { it.first == "PATCH work/events/e5" }.second.a("attendees").map { it.jsonObject }
        assertEquals(listOf("boss@x.be" to "accepted", "me@x.be" to "accepted"), answered.map { it.s("email") to it.s("responseStatus") })

        sent.clear()
        shownEvent(r, e)
        offline = true
        val draft = EventDraft("Review", e.start, e.end, false, null, guests = Guests.of(people) + Guest("new@x.be"))
        assertTrue(r.updateEvent(e, draft, false))
        offline = false
        r.flushOutbox()
        val guests = sent.last { it.first == "PATCH work/events/e5" }.second.a("attendees").map { it.jsonObject }
        assertEquals(listOf("boss@x.be", "me@x.be", "new@x.be"), guests.map { it.s("email") })
        assertEquals("their note and extra guest stay", listOf("Later", "1"), listOf(guests[0].s("comment"), guests[0].s("additionalGuests")))
        scope.cancel()
    }
}
