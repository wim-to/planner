package to.wim.planner.data.repo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient
import to.wim.planner.data.api.FakeHttp
import to.wim.planner.data.api.GoogleCalendarClient
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.GtaskTimesClient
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
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.GoogleTasksSource
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.PlanValues
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskDates
import java.time.LocalDateTime
import java.time.ZoneId

/** Google Tasks times in the repository: reading, and writing a planning or deadline's time to Google. */
class GtaskTimesRepoTest {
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

    /** The calls made: "METHOD path body" for the Planner server's times and Google Tasks. */
    private class Setup(val tasksAnswer: () -> HttpResponse, val timeAnswer: () -> HttpResponse, val doneAnswer: () -> HttpResponse = { HttpResponse(200, "{}") }) {
        val calls = mutableListOf<String>()
        val notices = mutableListOf<Notice>()

        /** What the Tasks API gives for a list. */
        var items = "{}"
        var deadlineAnswer = HttpResponse(200, "{}")

        /** What the Tasks API answers for a task just made. */
        var made = "{}"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val http = FakeHttp { method, url, _, body ->
            when {
                url.endsWith("/gtasktimes/tasks") -> tasksAnswer()
                url.endsWith("/gtasktimes/time") -> {
                    calls += "$method time $body"
                    timeAnswer()
                }
                url.endsWith("/gtasktimes/deadline") -> {
                    calls += "$method deadline $body"
                    deadlineAnswer
                }
                url.endsWith("/gtasktimes/done") -> {
                    calls += "$method done $body"
                    doneAnswer()
                }
                url.startsWith(GoogleTasksClient.BASE) -> {
                    calls += "$method gtasks $body"
                    HttpResponse(200, if (method == "GET") items else if (method == "POST") made else "{}")
                }
                else -> HttpResponse(200, "{}")
            }
        }
        val repo: PlannerRepository

        init {
            val store = MemoryTokenStore().apply { save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }
            val accounts = Accounts(store, FakeAuthApi())
            val google = ServiceCaller(http, accounts, Service.GOOGLE)
            repo = PlannerRepository(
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
                zone = { ZoneId.of("Europe/Brussels") },
                gtaskTimesClient = GtaskTimesClient(google),
            )
            scope.launch { repo.notices.collect { notices += it } }
        }
    }

    private val connected = """{"connected":true,"email":"me@gmail.com","tasks":{"t1":{"title":"Bellen","date":"2026-12-05","time":null,"at":null}}}"""

    private fun ms(d: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, d, h, m).atZone(zone).toInstant().toEpochMilli()

    private val service = Task(
        id = "gtasks:t1", kind = SourceKind.GTASKS, url = "", projectId = "p", sourceKey = "gtasks:L", title = "Bellen",
        listId = "L", planWhere = TaskDates.SERVICE, calendarOnly = true, ps = "2026-12-05", serviceDate = "2026-12-05",
    )

    private val deadline = Task(
        id = "gtasks:t1", kind = SourceKind.GTASKS, url = "", projectId = "p", sourceKey = "gtasks:L", title = "Bellen",
        listId = "L", planWhere = TaskDates.PLANNER, deadline = "2026-12-05", deadlineFull = "2026-12-05",
    )

    private val made = """{"id":"new1","title":"Winkel","status":"needsAction"}"""

    @Test
    fun `a new task gets its deadline and time through Google Tasks times`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(200, "{}") }).apply { made = this@GtaskTimesRepoTest.made }
        withSource(s)
        s.repo.loadGtaskTimes(force = true)
        assertEquals(GtaskTimes.Access.DAY, s.repo.newTaskDates("p", "gtasks:L").deadline)
        val t = s.repo.createTask("p", "gtasks:L", "Winkel", null, java.time.LocalDate.of(2026, 12, 30), Plan(ms(24, 10, 0), ms(24, 11, 0), false))
        assertEquals(
            listOf(
                """PUT time {"id":"new1","date":"2026-12-24","time":"10:00","tz":"Europe/Brussels","email":"me@gmail.com"}""",
                """PUT deadline {"id":"new1","date":"2026-12-30","tz":"Europe/Brussels","email":"me@gmail.com"}""",
            ),
            s.calls.drop(1),
        )
        assertEquals("2026-12-30", t?.deadline)
        assertTrue(s.notices.single() is Notice.TaskCreated)
        s.scope.cancel()
    }

    @Test
    fun `a new task's deadline Google refused is told, the task stays`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(200, "{}") }).apply {
            made = this@GtaskTimesRepoTest.made
            deadlineAnswer = HttpResponse(502, """{"error":"unknown_outcome"}""")
        }
        withSource(s)
        s.repo.loadGtaskTimes(force = true)
        val t = s.repo.createTask("p", "gtasks:L", "Winkel", null, java.time.LocalDate.of(2026, 12, 30), null)
        assertEquals("gtasks:new1", t?.id)
        assertNull(t?.deadline)
        assertEquals(Notice.GoogleDeadlineFailed(GttError.UNKNOWN), s.notices.first())
        s.scope.cancel()
    }

    @Test
    fun `without Google Tasks times a new task has no deadline`() = runBlocking {
        val s = Setup({ HttpResponse(200, """{"connected":false}""") }, { HttpResponse(200, "{}") })
        withSource(s)
        s.repo.loadGtaskTimes(force = true)
        assertEquals(GtaskTimes.Access.NONE, s.repo.newTaskDates("p", "gtasks:L").deadline)
        s.scope.cancel()
    }

    @Test
    fun `a deadline Planner keeps goes into the planning document, nothing of it to Google, and undo takes it out`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(200, "{}") })
        val own = deadline.copy(planWhere = TaskDates.SERVICE, dueWhere = TaskDates.PLANNER, deadline = null, deadlineFull = null)
        val value = "2026-12-08T17:00:00+01:00"
        assertTrue(s.repo.updateGoogleTask(own, JsonObject(emptyMap()), TaskDates.dueOn(own, value), JsonObject(emptyMap()), writeDeadline = true, deadline = value))
        assertEquals(emptyList<String>(), s.calls)
        assertEquals(mapOf("t1" to value), s.repo.planning.value.deadlines)
        (s.notices.single() as Notice.TaskSaved).undo!!.invoke()
        assertEquals(emptyMap<String, String>(), s.repo.planning.value.deadlines)
        s.scope.cancel()
    }

    @Test
    fun `Google's date as the deadline - the day through the Tasks API, a time through Google Tasks times`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(200, "{}") })
        val t = deadline.copy(dueWhere = TaskDates.SERVICE, dueField = TaskDates.DATE, serviceDate = "2026-12-05")
        assertTrue(s.repo.updateGoogleTask(t, JsonObject(emptyMap()), t, JsonObject(emptyMap()), writeDeadline = true, deadline = "2026-12-08"))
        assertEquals(listOf("""PATCH gtasks {"due":"2026-12-08T00:00:00.000Z"}"""), s.calls)
        s.calls.clear()
        s.repo.loadGtaskTimes(force = true)
        assertTrue(s.repo.updateGoogleTask(t, JsonObject(emptyMap()), t, JsonObject(emptyMap()), writeDeadline = true, deadline = "2026-12-08T17:00:00+01:00"))
        assertEquals(listOf("""PUT time {"id":"t1","date":"2026-12-08","time":"17:00","tz":"Europe/Brussels"}"""), s.calls)
        s.scope.cancel()
    }

    @Test
    fun `a new task keeps in Planner what its source keeps there`() = runBlocking {
        val s = Setup({ HttpResponse(200, """{"connected":false}""") }, { HttpResponse(200, "{}") }).apply { made = this@GtaskTimesRepoTest.made }
        withSource(s)
        s.repo.updateSettings { st -> st.copy(projects = st.projects.map { p -> p.copy(sources = p.sources.map { TaskDates.withChoices(it, TaskDates.PLANNER, TaskDates.PLANNER) }) }) }
        val t = s.repo.createTask("p", "gtasks:L", "Winkel", null, java.time.LocalDate.of(2026, 12, 30), Plan(ms(24, 10, 0), ms(24, 11, 0), false), deadlineMinute = 17 * 60)
        assertEquals(listOf("""POST gtasks {"title":"Winkel"}"""), s.calls)
        assertEquals("2026-12-30T17:00:00+01:00", s.repo.planning.value.deadlines["new1"])
        assertEquals("2026-12-24T10:00:00+01:00", s.repo.planning.value.plans["new1"]?.ps)
        assertEquals(listOf("2026-12-30", "2026-12-24T10:00:00+01:00"), listOf(t?.deadline, t?.ps))
        s.scope.cancel()
    }

    @Test
    fun `a planned time goes to Google, nothing stays in Planner`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(200, "{}") })
        s.repo.loadGtaskTimes(force = true)
        assertTrue(s.repo.planTask(service, Plan(ms(6, 14, 0), ms(6, 14, 45), false), quiet = true))
        // Google Tasks times writes the day and the time together.
        assertEquals(listOf("""PUT time {"id":"t1","date":"2026-12-06","time":"14:00","tz":"Europe/Brussels"}"""), s.calls)
        assertNull(s.repo.planning.value.plans["t1"])
        assertEquals("14:00", s.repo.gtaskTimes.value?.tasks?.get("t1")?.time)
        assertEquals("2026-12-06", s.repo.gtaskTimes.value?.tasks?.get("t1")?.date)
        assertTrue(s.notices.isEmpty())
        s.scope.cancel()
    }

    @Test
    fun `without the option only the day goes to Google, a repeating task is read-only`() = runBlocking {
        // Wim, 2026-12-04: what can't be written to the service is read-only, nothing is kept in Planner.
        val s = Setup({ HttpResponse(200, """{"connected":false}""") }, { HttpResponse(200, "{}") })
        s.repo.loadGtaskTimes(force = true)
        assertTrue(s.repo.planTask(service, Plan(ms(6, 14, 0), ms(6, 15, 0), false), quiet = true))
        assertEquals(listOf("""PATCH gtasks {"due":"2026-12-06T00:00:00.000Z"}"""), s.calls)
        assertNull(s.repo.planning.value.plans["t1"])
        assertFalse(s.repo.planTask(service.copy(gRecurring = true), Plan(ms(7, 14, 0), ms(7, 15, 0), false), quiet = true))
        assertEquals(1, s.calls.size)
        assertEquals(listOf<Notice>(Notice.ReadOnlyPlanning), s.notices)
        s.scope.cancel()
    }

    @Test
    fun `a failed write is shown and nothing is kept in Planner`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(502, """{"error":"unknown_outcome"}""") })
        s.repo.loadGtaskTimes(force = true)
        assertFalse(s.repo.planTask(service, Plan(ms(6, 14, 0), ms(6, 15, 0), false), quiet = true))
        assertEquals(listOf<Notice>(Notice.GoogleTimeFailed(GttError.UNKNOWN)), s.notices)
        assertNull(s.repo.planning.value.plans["t1"])
        assertTrue(s.calls.none { it.startsWith("PATCH") })
        s.scope.cancel()
    }

    @Test
    fun `Google's deadline is never written, the title is`() = runBlocking {
        val s = Setup({ HttpResponse(200, connected) }, { HttpResponse(200, "{}") })
        s.repo.loadGtaskTimes(force = true)
        val t = deadline
        val fields = JsonObject(mapOf("title" to JsonPrimitive("Nieuw"), "due" to JsonPrimitive("2026-12-07T00:00:00.000Z")))
        assertTrue(s.repo.updateGoogleTask(t, fields, t.copy(title = "Nieuw", deadline = "2026-12-07", deadlineFull = "2026-12-07")))
        assertTrue(s.calls.none { it.startsWith("PUT time") })
        assertTrue(s.calls.last().startsWith("PATCH") && "\"due\"" !in s.calls.last() && "Nieuw" in s.calls.last())
        s.scope.cancel()
    }

    @Test
    fun `an expired sign-in is forgotten`() = runBlocking {
        val s = Setup({ HttpResponse(410, """{"error":"expired"}""") }, { HttpResponse(200, "{}") })
        val st = s.repo.loadGtaskTimes(force = true)
        assertEquals(true, st?.expired)
        assertEquals(false, st?.connected)
        s.scope.cancel()
    }

    @Test
    fun `the manual refresh reads Google's times again, the automatic one at most every 5 minutes`() = runBlocking {
        var reads = 0
        val s = Setup({ reads++; HttpResponse(200, connected) }, { HttpResponse(200, "{}") })
        s.repo.updateSettings { PlannerSettings(projects = listOf(Project("p", "Thuis", "#3366ff", sources = listOf(GoogleTasksSource("L", "Lijst"))))) }
        val from = ms(1, 0, 0)
        val to = ms(31, 0, 0)
        s.repo.refresh(from, to)
        s.repo.refresh(from, to)
        assertEquals(1, reads)
        // A deadline just set in Google shows after a pull-to-refresh, not five minutes later.
        s.repo.refresh(from, to, manual = true)
        assertEquals(2, reads)
        s.scope.cancel()
    }

    private val repeating get() = """{"connected":true,"email":"me@gmail.com","tasks":{""" +
        """"a1":{"title":"Afval","list":"L","date":"2026-12-13","time":"20:00","recurring":true,"series":"S"},""" +
        """"a2":{"title":"Afval","list":"L","date":"2026-12-06","time":"20:00","at":${ms(6, 20, 0) / 1000},"recurring":true,"series":"S"}}}"""

    @Test
    fun `google-only tasks appear after Google's times are read`() = runBlocking {
        val s = Setup({ HttpResponse(200, repeating) }, { HttpResponse(200, "{}") })
        s.repo.updateSettings { PlannerSettings(projects = listOf(Project("p", "Thuis", "#3366ff", sources = listOf(GoogleTasksSource("L", "Lijst"))))) }
        assertTrue(s.repo.state.value.data.tasks.isEmpty())
        s.repo.loadGtaskTimes(force = true)
        val t = s.repo.state.value.data.tasks.single()
        assertEquals("gtasks:a2", t.id)
        assertEquals("Afval", t.title)
        assertTrue(t.gOnly)
        assertEquals("p", t.projectId)
        assertEquals("gtasks:L", t.sourceKey)
        // Google's time is on it, and the times are kept for the next start.
        assertEquals("20:00", t.gTime)
        assertEquals("me@gmail.com", s.repo.state.value.data.gtt?.email)
        // Read again: replaced, not added twice.
        s.repo.loadGtaskTimes(force = true)
        assertEquals(1, s.repo.state.value.data.tasks.size)
        s.scope.cancel()
    }

    private fun withSource(s: Setup) = s.repo.updateSettings { PlannerSettings(projects = listOf(Project("p", "Thuis", "#3366ff", sources = listOf(GoogleTasksSource("L", "Lijst"))))) }

    @Test
    fun `an occurrence is ticked off through the server, the next one shows, and undo opens it again`() = runBlocking {
        val s = Setup({ HttpResponse(200, repeating) }, { HttpResponse(200, "{}") }, { HttpResponse(200, """{"id":"a2","done":true,"version":5}""") })
        withSource(s)
        s.repo.loadGtaskTimes(force = true)
        val t = s.repo.state.value.data.tasks.single()
        assertTrue(s.repo.canComplete(t))
        assertTrue(s.repo.completeTask(t))
        assertEquals(listOf("""PUT done {"id":"a2","done":true}"""), s.calls)
        // The next one stands there at once, without reading Google again.
        assertEquals(listOf("gtasks:a1"), s.repo.state.value.data.tasks.map { it.id })
        (s.notices.last() as Notice.TaskCompleted).undo!!.invoke()
        assertEquals("""PUT done {"id":"a2","done":false,"version":5}""", s.calls.last())
        assertEquals(listOf(t.id), s.repo.state.value.data.tasks.map { it.id })
        s.scope.cancel()
    }

    @Test
    fun `an occurrence Google didn't tick off comes back with the reason`() = runBlocking {
        val s = Setup({ HttpResponse(200, repeating) }, { HttpResponse(200, "{}") }, { HttpResponse(502, """{"error":"series_changed"}""") })
        withSource(s)
        s.repo.loadGtaskTimes(force = true)
        val t = s.repo.state.value.data.tasks.single()
        assertFalse(s.repo.completeTask(t))
        assertEquals(listOf(t.id), s.repo.state.value.data.tasks.map { it.id })
        assertEquals(listOf<Notice>(Notice.GoogleDoneFailed(GttError.SERIES)), s.notices)
        s.scope.cancel()
    }

    @Test
    fun `a google-only task is never deleted or changed through the Tasks API`() = runBlocking {
        val s = Setup({ HttpResponse(200, repeating) }, { HttpResponse(200, "{}") })
        val t = deadline.copy(id = "gtasks:a2", title = "Afval", gOnly = true, gRecurring = true)
        assertFalse(s.repo.deleteTask(t))
        assertFalse(s.repo.updateGoogleTask(t, JsonObject(mapOf("title" to JsonPrimitive("X"))), t.copy(title = "X")))
        // Its planning in Google's date is read-only too (Wim, 2026-12-04).
        assertFalse(s.repo.planTask(t.copy(planWhere = TaskDates.SERVICE, serviceDate = "2026-12-06"), Plan(ms(6, 14, 0), ms(6, 15, 0), false), quiet = true))
        assertTrue(s.calls.none { it.contains("gtasks") || it.startsWith("PUT") })
        s.scope.cancel()
    }

    @Test
    fun `a repeating task made in Google after its times were read shows with its time in the first load`() = runBlocking {
        var reads = 0
        var times = """{"connected":true,"email":"me@gmail.com","tasks":{}}"""
        val s = Setup({ reads++; HttpResponse(200, times) }, { HttpResponse(200, "{}") })
        withSource(s)
        s.repo.loadGtaskTimes(force = true)
        times = repeating
        s.items = """{"items":[{"id":"new1","title":"Afval","due":"2026-12-06T00:00:00.000Z","status":"needsAction"}]}"""
        Thread.sleep(5)
        // Every state the screen gets: never the task without its time.
        val seen = mutableListOf<String?>()
        val watch = s.scope.launch { s.repo.state.collect { st -> seen += st.data.tasks.filter { it.rawId == "new1" }.map { it.gTime } } }
        s.repo.refresh(ms(1, 0, 0), ms(31, 0, 0))
        watch.cancel()
        assertTrue(seen.toString(), seen.isNotEmpty() && seen.all { it == "20:00" })
        assertEquals(2, reads)
        // Known now: not read again for it.
        Thread.sleep(5)
        s.repo.refresh(ms(1, 0, 0), ms(31, 0, 0))
        assertEquals(2, reads)
        s.scope.cancel()
    }

    @Test
    fun `the Tasks API's own occurrence ticked off - the next one shows at once, undo leaves only the first`() = runBlocking {
        val s = Setup({ HttpResponse(200, repeating) }, { HttpResponse(200, "{}") })
        withSource(s)
        s.items = """{"items":[{"id":"api1","title":"Afval","due":"2026-12-06T00:00:00.000Z","status":"needsAction"}]}"""
        s.repo.refresh(ms(1, 0, 0), ms(31, 0, 0))
        val t = s.repo.state.value.data.tasks.single()
        assertEquals("gtasks:api1", t.id)
        assertTrue(s.repo.completeTask(t))
        assertEquals(listOf("gtasks:a1"), s.repo.state.value.data.tasks.map { it.id })
        (s.notices.last() as Notice.TaskCompleted).undo!!.invoke()
        assertEquals(listOf("gtasks:api1"), s.repo.state.value.data.tasks.map { it.id })
        s.scope.cancel()
    }
}
