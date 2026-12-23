package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
import to.wim.planner.data.model.Guest
import to.wim.planner.data.model.Guests
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxResponse
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.RemoteTimer
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.TimeConfig
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TogglConfig
import to.wim.planner.data.model.TogglEdit
import to.wim.planner.data.model.a
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.time.LocalDateTime
import java.time.ZoneId

/** Two devices change the same slot, timer or series: neither undoes what the other did (audit 2026-12-22, round 8). */
class TwoDevicesTest {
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

    /** The slot as Google has it, and the routine series. */
    private var description = list('a', 'b')
    private var slotTimes = "2026-12-22T10:00:00+01:00" to "2026-12-22T12:00:00+01:00"
    private var series: String? = null
    private var page = ""
    /** Runs once, while a page is being read. */
    private var meanwhile: (() -> Unit)? = null

    private fun slotJson() = PlannerJson.encodeToString(
        JsonObject.serializer(),
        jsonOf(
            "id" to "slot", "summary" to "Werk", "status" to "confirmed", "description" to description,
            "start" to jsonOf("dateTime" to slotTimes.first), "end" to jsonOf("dateTime" to slotTimes.second),
        ),
    )

    /** What Google answers about the event "slot2". */
    private var other = HttpResponse(404, "{}")
    private var refuseNew = false
    /** What Toggl answers about entry 7, when a test says so. */
    private var toggl: HttpResponse? = null
    private var noAnswer = false
    /** Whether a new Toggl entry whose answer gets lost was made (null: Toggl isn't asked). */
    private var togglMade: Boolean? = null
    private var togglList = "[]"
    private var togglPosts = 0

    private val http = FakeHttp { method, url, _, body ->
        val path = url.substringBefore('?')
        when {
            offline -> HttpResponse(0, "")
            path.endsWith("/events/slot2") -> other
            toggl != null && "/time_entries/7" in path -> toggl!!
            togglMade != null && path.endsWith("/workspaces/1/time_entries") -> {
                togglPosts++
                if (togglMade == true) togglList = """[{"id":8,"workspace_id":1,"description":"Mail","start":"${PlannerJson.parseToJsonElement(body!!).jsonObject.s("start")}","stop":null,"duration":-1}]"""
                HttpResponse(0, "")
            }
            togglMade != null && path.endsWith("/me/time_entries") -> HttpResponse(200, togglList)
            method == "GET" && path.endsWith("/events/lunch") -> HttpResponse(200, """{"id":"lunch","attendees":[{"email":"me@x.be","self":true},{"email":"ann@x.be"},{"email":"bob@x.be","optional":true}]}""")
            noAnswer -> HttpResponse(0, "")
            refuseNew && method == "POST" && path.endsWith("/events") -> HttpResponse(403, "{}")
            method == "GET" && path.endsWith("/events/slot") -> HttpResponse(200, slotJson())
            method == "GET" && path.endsWith("/events/rtx0800") -> series?.let { HttpResponse(200, it) } ?: HttpResponse(404, "{}")
            method == "GET" && "/pages/" in path -> {
                meanwhile.also { meanwhile = null }?.invoke()
                HttpResponse(200, page)
            }
            method == "GET" -> HttpResponse(200, """{"items":[]}""")
            else -> {
                val o = body?.takeIf { it.isNotEmpty() }?.let { PlannerJson.parseToJsonElement(it).jsonObject }
                sent += "$method ${path.substringAfterLast("/v3/").substringAfterLast("/v1/")}" to o
                o.o("properties").o("Datum").o("date")?.let { page = timer(it.s("start")!!, it.s("end")) }
                o.s("description")?.takeIf { path.endsWith("/events/slot") }?.let { description = it }
                if (path.endsWith("/events/slot")) slotTimes = (o.o("start").s("dateTime") ?: slotTimes.first) to (o.o("end").s("dateTime") ?: slotTimes.second)
                if ("/time_entries/7" in path) return@FakeHttp HttpResponse(200, """{"id":7,"workspace_id":1,"description":"${o.s("description") ?: "Old"}","start":"2026-12-22T08:00:00Z","stop":"2026-12-22T09:00:00Z","duration":3600}""")
                HttpResponse(if (method == "DELETE") 204 else 200, if (method == "DELETE") "" else if (path.endsWith("/events/slot")) slotJson() else "{}")
            }
        }
    }

    private fun repo(): PlannerRepository {
        val store = MemoryTokenStore().apply {
            save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null))
            save(Service.NOTION, StoredAccount("n", "r", null))
            save(Service.TOGGL, StoredAccount("t", null, null))
        }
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

    @Test
    fun `another order keeps a task the PC just added, its length and a note`() = runBlocking {
        val (repo, slot) = shown()
        description = "Bring the laptop\n\n" + list('a', 'b', 'c')
        repo.reorderSlot(slot.key, listOf(id('b'), id('a')))
        assertEquals(listOf(id('b'), id('a'), id('c')), tasksNow())
        assertTrue(description.startsWith("Bring the laptop\n\n"))
        assertTrue("Taak c (30 min)" in description)
        scope.cancel()
    }

    @Test
    fun `a task the PC took out does not come back`() = runBlocking {
        val (repo, slot) = shown()
        description = list('b', 'c')
        repo.reorderSlot(slot.key, listOf(id('b'), id('a')))
        assertEquals(listOf(id('b'), id('c')), tasksNow())
        scope.cancel()
    }

    /** [shown], with a second slot "slot2" (task c) that Google deleted or refuses to change. */
    private fun withOther(answer: HttpResponse): Pair<PlannerRepository, CalEvent> {
        val (repo, slot) = shown()
        other = answer
        val more = slot.copy(id = "slot2", description = list('c'), start = ms(14), end = ms(16))
        @Suppress("UNCHECKED_CAST")
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(events = listOf(slot, more), tasks = listOf(task('a'), task('b'), task('c'))))
        repo.updateSettings { it.copy(projects = it.projects.map { p -> p.copy(color = "#3366fe") }) }
        return repo to more
    }

    @Test
    fun `a task dropped on a slot that is deleted elsewhere stays in its own slot`() = runBlocking {
        val (repo, more) = withOther(HttpResponse(200, """{"id":"slot2","status":"cancelled"}"""))
        val a = repo.state.value.data.tasks.first()
        assertFalse(repo.planTask(a, Plan(ms(14), ms(15), false), hostKey = more.key))
        assertTrue(sent.toString(), sent.isEmpty())
        assertEquals(ms(10), Planning.planOf(repo.state.value.data.tasks.first { it.id == a.id }, zone)?.start)
        assertTrue(repo.state.value.data.events.none { it.id == "slot2" })
        scope.cancel()
    }

    @Test
    fun `a task dropped on a slot Google refuses stays in its own slot, with the note added there`() = runBlocking {
        val (repo, more) = withOther(HttpResponse(403, "{}"))
        description = "Door code 4412\n\n" + list('a', 'b')
        val a = repo.state.value.data.tasks.first()
        assertFalse(repo.planTask(a, Plan(ms(14), ms(15), false), hostKey = more.key))
        assertTrue(description, "Door code 4412" in description)
        assertEquals(listOf(id('a'), id('b')), tasksNow())
        assertEquals(ms(10), Planning.planOf(repo.state.value.data.tasks.first { it.id == a.id }, zone)?.start)
        scope.cancel()
    }

    @Test
    fun `no time slot picked takes a task out of it, also at a time inside it`() = runBlocking {
        val (repo, _) = withOther(HttpResponse(404, "{}"))
        description = list('a', 'b', 'c')
        val a = repo.state.value.data.tasks.first()
        assertTrue(repo.planTask(a, Plan(ms(10), ms(11), false)))
        assertEquals(listOf(id('a'), id('b'), id('c')), tasksNow())
        assertTrue(repo.planTask(repo.state.value.data.tasks.first { it.id == a.id }, Plan(ms(10), ms(11), false), leave = true))
        assertEquals(listOf(id('b'), id('c')), tasksNow())
        scope.cancel()
    }

    @Test
    fun `a deleted task leaves its time slot`() = runBlocking {
        val (repo, _) = withOther(HttpResponse(404, "{}"))
        description = list('a', 'b', 'c')
        assertTrue(repo.deleteTask(repo.state.value.data.tasks.first()))
        assertEquals(listOf(id('b'), id('c')), tasksNow())
        scope.cancel()
    }

    @Test
    fun `two tasks to a new slot that Google refuses leaves the old slot as it was`() = runBlocking {
        val (repo, _) = withOther(HttpResponse(404, "{}"))
        refuseNew = true
        // Task c stands on its own.
        @Suppress("UNCHECKED_CAST")
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(events = state.value.data.events.filter { it.id == "slot" }, tasks = listOf(task('a'), task('b'), task('c').copy(ps = "2026-12-22T14:00:00+01:00", pe = "2026-12-22T14:30:00+01:00"))))
        repo.snapIntoSlot(repo.state.value.data.tasks.first(), ms(13, 30), 30 * 60_000L, "task:" + id('c'))
        assertTrue(sent.toString(), sent.none { it.first.startsWith("DELETE") || it.first.endsWith("/events/slot") })
        assertEquals(listOf(id('a'), id('b')), tasksNow())
        assertEquals(ms(10), Planning.planOf(repo.state.value.data.tasks.first { it.id == id('a') }, zone)?.start)
        scope.cancel()
    }

    @Test
    fun `a Toggl timer is stopped first, then its edit is saved and the end Toggl gave it stays`() = runBlocking {
        val (repo, _) = shown()
        val open = TimeEntry("toggl:7", "p", "Old", ms(9), null, running = true, togglWorkspaceId = 1L, readOnly = true)
        assertTrue(repo.stopTogglTimer(open, TogglEdit("New", null, ms(9), null)) != null)
        assertEquals(listOf("PATCH", "PUT"), sent.map { it.first.substringBefore(' ') })
        // Only what was changed: the end is the one Toggl gave it.
        assertEquals(setOf("description"), sent.last().second?.keys)
        assertEquals("New", sent.last().second?.s("description"))
        scope.cancel()
    }

    @Test
    fun `a Toggl timer that makes way for one that began earlier ends at that start`() = runBlocking {
        val (repo, _) = shown()
        val open = TimeEntry("toggl:7", "p", "Old", ms(9), null, running = true, togglWorkspaceId = 1L, readOnly = true)
        assertTrue(repo.stopTogglTimer(open, quiet = true, at = ms(9, 30)) != null)
        assertEquals(listOf("PATCH", "PUT"), sent.map { it.first.substringBefore(' ') })
        assertEquals(1800L, sent.last().second?.get("duration").toString().toLong())
        scope.cancel()
    }

    @Test
    fun `a Toggl timer that ended elsewhere counts as stopped, one Toggl can't stop runs on (audit 2026-12-23)`() = runBlocking {
        val open = TimeEntry("toggl:7", "p", "Old", ms(9), null, running = true, togglWorkspaceId = 1L, readOnly = true)
        val (repo, _) = shown()
        for ((code, stops) in listOf(404 to true, 409 to true, 402 to false)) {
            toggl = HttpResponse(code, "{}")
            assertEquals("$code", stops, repo.stopTogglTimer(open, quiet = true)?.running == false)
        }
        // What was typed with the stop isn't saved: the form keeps it.
        toggl = HttpResponse(409, "{}")
        assertEquals(null, repo.stopTogglTimer(open, TogglEdit("New", null, ms(9), null)))
        scope.cancel()
    }

    @Test
    fun `another opdracht on a running timer is saved at once`() = runBlocking {
        val (repo, _) = shown()
        page = timer("2026-12-22T09:00:00.000+01:00", null)
        val open = running(repo)
        repo.updateSettings { it.copy(projects = it.projects.map { p -> p.copy(time = cfg.copy(opdracht = "Opdracht")) }) }
        assertTrue(repo.autoSave(open, opdrachtId = id('b')))
        assertTrue(sent.last().second.toString(), id('b') in sent.last().second.o("properties").o("Opdracht").toString())
        assertEquals(listOf(id('b')), repo.runningEntry()!!.opdrachtIds)
        scope.cancel()
    }

    @Test
    fun `a slot with a note of its own stays when one task is left`() = runBlocking {
        val (repo, _) = shown()
        description = "Door code 4412\n\n" + list('a', 'b')
        assertTrue(repo.planTask(repo.state.value.data.tasks.first(), Plan(ms(15), ms(16), false)))
        assertTrue(sent.none { it.first.startsWith("DELETE") })
        assertTrue(description, "Door code 4412" in description)
        assertEquals(listOf(id('b')), tasksNow())
        scope.cancel()
    }

    @Test
    fun `splitting a slot keeps a note the PC just added`() = runBlocking {
        val (repo, slot) = shown()
        description = "Door code 4412\n\n" + list('a', 'b')
        repo.splitSlot(slot)
        assertTrue(sent.none { it.first.startsWith("DELETE") })
        assertTrue(description, "Door code 4412" in description)
        assertEquals(emptyList<String>(), tasksNow())
        scope.cancel()
    }

    @Test
    fun `splitting a slot without a note deletes it`() = runBlocking {
        val (repo, slot) = shown()
        repo.splitSlot(slot)
        assertEquals(1, sent.count { it.first.startsWith("DELETE") })
        scope.cancel()
    }

    @Test
    fun `a second tap on play while the first is being sent starts nothing`() = runBlocking {
        val (repo, _) = shown()
        val second = repo.startOnce { repo.startOnce { "twice" } ?: "once" }
        assertEquals("once", second)
        assertEquals("again", repo.startOnce { "again" })
        scope.cancel()
    }

    @Test
    fun `a task leaves a slot that got a third one on the PC, the slot stays`() = runBlocking {
        val (repo, _) = shown()
        description = list('a', 'b', 'c')
        assertTrue(repo.planTask(repo.state.value.data.tasks.first(), Plan(ms(15), ms(16), false)))
        assertTrue(sent.none { it.first.startsWith("DELETE") })
        assertEquals(listOf(id('b'), id('c')), tasksNow())
        scope.cancel()
    }

    @Test
    fun `the slot's dialog writes its own change on the list Google has`() = runBlocking {
        val (repo, slot) = shown()
        description = list('a', 'b', 'c')
        val draft = EventDraft("Werk", slot.start, slot.end, false, null)
        assertTrue(repo.updateEvent(slot, draft, false, slotProjectId = "p", slotTasks = listOf(task('b')), slotDone = emptyList()))
        assertEquals(listOf(id('b'), id('c')), tasksNow())
        // Only another title: the list is left out of the write.
        sent.clear()
        assertTrue(repo.updateEvent(slot, draft.copy(title = "Werk!"), false, slotProjectId = "p", slotTasks = listOf(task('a'), task('b')), slotDone = emptyList()))
        assertEquals(null, sent.last().second?.get("description"))
        scope.cancel()
    }

    @Test
    fun `undo of a shorter slot in its dialog puts its tasks back at their own times`() = runBlocking {
        val (repo, slot) = shown()
        assertTrue(repo.planTask(repo.state.value.data.tasks.first { it.id == id('b') }, Plan(ms(11), ms(12), false), keepHosts = true))
        val notices = mutableListOf<Notice>()
        scope.launch { repo.notices.collect { notices += it } }
        fun plan(c: Char) = Planning.planOf(repo.state.value.data.tasks.first { it.id == id(c) }, zone).let { it!!.start to it.end }
        val tasks = repo.state.value.data.tasks.filter { it.id in listOf(id('a'), id('b')) }
        val before = plan('a') to plan('b')
        assertTrue(repo.updateEvent(slot, EventDraft("Werk", ms(10), ms(11), false, null), false, slotProjectId = "p", slotTasks = tasks, slotDone = emptyList()))
        assertEquals(ms(10) to ms(11), plan('b'))
        (notices.last { it is Notice.EventSaved } as Notice.EventSaved).undo!!()
        assertEquals(before, plan('a') to plan('b'))
        scope.cancel()
    }

    @Test
    fun `a guest list still waiting to be sent is the one the next change builds on`() = runBlocking {
        val (repo, slot) = shown()
        val lunch = CalEvent("slots", "lunch", "Lunch", start = ms(12), end = ms(13), organizerSelf = true, attendees = listOf(Attendee("me@x.be", self = true), Attendee("ann@x.be"), Attendee("bob@x.be", optional = true)))
        @Suppress("UNCHECKED_CAST")
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(events = listOf(slot, lunch)))
        val now = { repo.state.value.data.events.single { it.id == "lunch" } }
        suspend fun save(vararg guests: Guest) = repo.updateEvent(now(), EventDraft("Lunch", ms(12), ms(13), false, null, guests = guests.toList()), false)
        noAnswer = true
        save(Guest("ann@x.be"), Guest("bob@x.be", optional = true), Guest("carol@x.be"))
        assertEquals(listOf("ann@x.be", "bob@x.be", "carol@x.be"), Guests.of(now().attendees).map { it.email })
        noAnswer = false
        save(*(Guests.of(now().attendees) + Guest("dave@x.be")).toTypedArray())
        repo.flushOutbox()
        val last = sent.last { it.first.endsWith("/events/lunch") }.second.a("attendees").map { it.jsonObject }
        assertEquals(listOf("me@x.be", "ann@x.be", "bob@x.be", "carol@x.be", "dave@x.be"), last.map { it.s("email") })
        assertEquals("true", last[2]["optional"].toString())
        scope.cancel()
    }

    @Test
    fun `without a connection the list as shown is used`() = runBlocking {
        val (repo, slot) = shown()
        offline = true
        repo.reorderSlot(slot.key, listOf(id('b'), id('a')))
        offline = false
        repo.flushOutbox()
        assertEquals(listOf(id('b'), id('a')), tasksNow())
        scope.cancel()
    }

    private val cfg = TimeConfig("tdb", "Naam", "Datum", "Status", "Bezig", "Klaar")
    private val entryId = "11111111-1111-1111-1111-111111111111"

    private fun timer(start: String, end: String?) = """{"id":"$entryId","url":"https://www.notion.so/x","properties":{
        "Naam":{"type":"title","title":[{"plain_text":"Mail"}]},
        "Datum":{"type":"date","date":{"start":"$start","end":${end?.let { "\"$it\"" }}}},
        "Status":{"type":"status","status":{"name":"${if (end == null) "Bezig" else "Klaar"}"}}}}"""

    private fun running(repo: PlannerRepository): TimeEntry {
        val push = mapOf("type" to "timer", "event" to "active", "entryId" to entryId, "projectId" to "p", "start" to "2026-12-22T08:00:00.000Z", "description" to "Mail")
        assertTrue(repo.applyRemoteTimer(RemoteTimer.parse(push)!!))
        return repo.runningEntry()!!
    }

    private fun dates() = sent.mapNotNull { it.second.o("properties").o("Datum").o("date") }

    @Test
    fun `a new start saved after the stop does not take the end away`() = runBlocking {
        val (repo, _) = shown()
        page = timer("2026-12-22T09:00:00.000+01:00", null)
        val open = running(repo)
        assertTrue(repo.stopTimer(open, null, end = ms(11)))
        // The dialog still has the running timer.
        assertTrue(repo.saveEntry(open, ms(8), null, "Mail", null))
        assertTrue(repo.autoSave(open, start = ms(8, 30)))
        assertTrue(dates().size >= 2)
        dates().forEach { assertTrue("no end: $it", it.s("end") != null) }
        assertFalse(repo.state.value.data.entries.single().running)
        scope.cancel()
    }

    @Test
    fun `a new start still being checked when Stop is pressed goes first`() = runBlocking {
        val (repo, _) = shown()
        page = timer("2026-12-22T09:00:00.000+01:00", null)
        val open = running(repo)
        var stop: Job? = null
        meanwhile = { stop = scope.launch { repo.stopTimer(open, null, end = ms(11)) } }
        assertTrue(repo.saveEntry(open, ms(8), null, "Mail", null))
        stop!!.join()
        assertTrue(dates().last().s("end") != null)
        assertEquals(ms(8), repo.state.value.data.entries.single().start)
        scope.cancel()
    }

    @Test
    fun `an edit writes only what was changed`() = runBlocking {
        val (repo, _) = shown()
        page = timer("2026-12-22T09:00:00.000+01:00", null)
        val open = running(repo)
        assertTrue(repo.saveEntry(open, open.start, null, "Mail beantwoorden", null))
        assertEquals(setOf("Naam"), sent.last().second.o("properties")?.keys)
        sent.clear()
        assertTrue(repo.saveEntry(repo.runningEntry()!!, open.start, null, "Mail beantwoorden", ""))
        assertTrue(sent.isEmpty())
        scope.cancel()
    }

    @Test
    fun `a routine series that is there is only looked at`() = runBlocking {
        val (repo, _) = shown()
        val body = jsonOf("id" to "rtx0800", "summary" to "Pillen")
        series = """{"id":"rtx0800","status":"confirmed","summary":"Pillen","start":{"date":"2026-12-22"},"end":{"date":"2026-12-23"}}"""
        repo.putRoutineEvent("slots", body, keep = true)
        assertTrue(sent.isEmpty())
        // Not to be told: nothing is written now or later.
        offline = true
        assertTrue(runCatching { repo.putRoutineEvent("slots", body, keep = true) }.isFailure)
        offline = false
        repo.flushOutbox()
        assertTrue(sent.isEmpty())
        series = null
        repo.putRoutineEvent("slots", body, keep = true)
        assertEquals("POST", sent.single().first.substringBefore(' '))
        scope.cancel()
    }

    @Test
    fun `undo of a saved entry goes back, also when a load still brought the old text`() = runBlocking {
        val (repo, _) = shown()
        page = timer("2026-12-22T09:00:00.000+01:00", null)
        val open = running(repo)
        assertTrue(repo.stopTimer(open, null, end = ms(11)))
        val stopped = repo.state.value.data.entries.single()
        val notices = mutableListOf<Notice>()
        val job = scope.launch { repo.notices.collect { notices += it } }
        assertTrue(repo.saveEntry(stopped, stopped.start, stopped.end, "Nieuw", null))
        show(repo, stopped)
        sent.clear()
        notices.filterIsInstance<Notice.TimerSaved>().single().undo!!()
        assertEquals(setOf("Naam"), sent.single().second.o("properties")?.keys)
        assertTrue(sent.single().second.toString().contains("\"Mail\""))
        job.cancel()
        scope.cancel()
    }

    @Suppress("UNCHECKED_CAST")
    private fun show(repo: PlannerRepository, entry: TimeEntry) {
        val state = PlannerRepository::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(repo) as MutableStateFlow<PlannerState>
        state.value = state.value.copy(data = state.value.data.copy(entries = listOf(entry)))
    }

    @Test
    fun `text typed back while its autosave is being sent is saved`() = runBlocking {
        val (repo, _) = shown()
        page = timer("2026-12-22T09:00:00.000+01:00", null)
        val open = running(repo)
        var save: Job? = null
        // The start is checked first: the save is pressed during that check.
        meanwhile = { save = scope.launch { repo.saveEntry(open, open.start, null, "Mail", null) } }
        assertTrue(repo.autoSave(open, description = "typo", start = ms(8, 30)))
        save!!.join()
        assertTrue(sent.last().second.toString().contains("\"Mail\""))
        assertEquals("Mail", repo.runningEntry()!!.description)
        scope.cancel()
    }

    @Test
    fun `a Toggl timer whose answer got lost is found in Toggl's list, one that never arrived isn't started (audit 2026-12-23, round 8)`() = runBlocking {
        val (repo, _) = shown()
        repo.updateSettings { s -> s.copy(projects = s.projects + Project("t", "Toggl", "#112233", toggl = TogglConfig(1L, "W", "workspace"))) }
        togglMade = true
        repo.startTogglTimer("t", "Mail")
        assertEquals(1, togglPosts)
        assertEquals(listOf("toggl:8"), repo.state.value.toggl.map { it.id })
        assertEquals(0, repo.failures)
        togglMade = false
        togglList = "[]"
        repo.startTogglTimer("t", "Bellen")
        assertEquals(1, repo.failures)
        assertTrue(repo.state.value.toggl.none { it.description == "Bellen" })
        scope.cancel()
    }

    @Test
    fun `undo of an edit while an earlier one still waits goes back to that one (audit 2026-12-23, round 9)`() = runBlocking {
        val (repo, _) = shown()
        val seen = jsonOf("properties" to PlannerJson.parseToJsonElement("""{"Naam":{"type":"title","title":[{"type":"text","text":{"content":"nul"},"plain_text":"nul"}]}}"""))
        val entry = TimeEntry("local-1", "p", "een", ms(8), ms(9), seen = seen)
        show(repo, entry)
        val notices = mutableListOf<Notice>()
        val job = scope.launch { repo.notices.collect { notices += it } }
        assertTrue(repo.saveEntry(entry, entry.start, entry.end, "twee", null))
        sent.clear()
        notices.filterIsInstance<Notice.TimerSaved>().single().undo!!()
        assertTrue(sent.single().second.toString(), sent.single().second.toString().contains("\"een\""))
        job.cancel()
        scope.cancel()
    }
}
