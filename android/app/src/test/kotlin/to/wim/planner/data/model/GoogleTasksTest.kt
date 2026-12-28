package to.wim.planner.data.model

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.api.FakeHttp
import to.wim.planner.data.api.GoogleScope
import to.wim.planner.data.api.GoogleTasksClient
import to.wim.planner.data.api.HttpResponse
import to.wim.planner.data.api.ServiceCaller
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import java.time.LocalDate
import java.time.ZoneId

class GoogleTasksTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private val source = GoogleTasksSource("L1", "Mijn taken")

    @Test
    fun `a new task's notes hold what was typed and then the shared link`() {
        assertNull(GoogleTasks.newNotes("", null))
        assertNull(GoogleTasks.newNotes("  \n", null))
        assertEquals("Melk\nBrood", GoogleTasks.newNotes("Melk\nBrood\n", null))
        assertEquals("https://x.example", GoogleTasks.newNotes("", "https://x.example"))
        assertEquals("Lezen\nhttps://x.example", GoogleTasks.newNotes("Lezen", "https://x.example"))
    }

    @Test
    fun `a gtasks source survives the settings round trip and keeps unknown keys`() {
        val doc = json(
            """{"v":1,"projects":[{"id":"p1","name":"A","color":"#3949AB",
               "sources":[{"type":"gtasks","id":"L1","title":"Mijn taken","extra":5}]}]}""",
        )
        val s = SettingsCodec.decode(doc)
        val src = s.projects.single().sources.single()
        assertEquals(GoogleTasksSource("L1", "Mijn taken", src.raw), src)
        assertEquals("gtasks:L1", src.key)
        val out = SettingsCodec.encode(s)
        val sourceOut = (out.a("projects")[0] as JsonObject).a("sources")[0] as JsonObject
        assertEquals(JsonPrimitive("gtasks"), sourceOut["type"])
        assertEquals(JsonPrimitive("L1"), sourceOut["id"])
        assertEquals(JsonPrimitive("Mijn taken"), sourceOut["title"])
        assertEquals(JsonPrimitive(5), sourceOut["extra"])
    }

    @Test
    fun `a task is mapped with its due day, notes, list and the plan of the plans document`() {
        val o = json("""{"id":"T1","title":"Bellen","notes":"Na 14u","status":"needsAction","due":"2026-12-01T00:00:00.000Z","webViewLink":"https://tasks.google.com/task/T1?x=1"}""")
        val t = GoogleTasks.parseTask(o, "L1", source, "p1", PlanValues("2026-12-01T09:00:00+01:00", "2026-12-01T10:00:00+01:00"))!!
        assertEquals("gtasks:T1", t.id)
        assertEquals(SourceKind.GTASKS, t.kind)
        assertEquals("T1", t.rawId)
        assertEquals("gtasks:T1", t.meetingKey)
        assertEquals("https://tasks.google.com/task/T1?x=1", t.url)
        assertEquals("2026-12-01", t.deadline)
        assertEquals("L1", t.listId)
        assertEquals("Na 14u", t.notes)
        assertEquals("gtasks:L1", t.sourceKey)
        assertEquals("2026-12-01T09:00:00+01:00", t.ps)
        assertFalse(t.done)
    }

    @Test
    fun `Google's own deadline comes from the Tasks API next to the date, and stays after Google's times`() {
        // As the Tasks API answered on 2026-12-06 (date 9 Dec, deadline 18 Dec).
        val o = json("""{"id":"T9","title":"Rapport","due":"2026-12-09T00:00:00.000Z","deadline":{"date":{"year":2026,"month":12,"day":18}}}""")
        val parsed = GoogleTasks.parseTask(o, "L1", source, "p1", null)!!
        assertEquals("2026-12-18", parsed.gDeadline)
        val t = TaskDates.withModel(parsed, DateModel(TaskDates.SERVICE, "date", TaskDates.SERVICE, "deadline"), PlanningDoc())
        assertEquals("2026-12-09", t.ps)
        assertEquals("2026-12-09", t.serviceDate)
        assertEquals("2026-12-18", t.deadline)
        // Google's times without an entry for it, or none at all: the deadline stays.
        val zone = ZoneId.of("Europe/Brussels")
        assertEquals("2026-12-18", GtaskTimes.reapply(t, null, zone).deadline)
        assertNull(GoogleTasks.deadlineDay(json("""{"date":{"year":2026,"month":13,"day":1}}""")))
        assertNull(GoogleTasks.parseTask(json("""{"id":"T8","due":"2026-12-09T00:00:00.000Z"}"""), "L1", source, "p1", null)!!.gDeadline)
    }

    @Test
    fun `without a link the url falls back and without a due date there is no deadline`() {
        val t = GoogleTasks.parseTask(json("""{"id":"T2","title":"X"}"""), "L1", source, "p1", null)!!
        assertEquals("https://tasks.google.com/task/T2", t.url)
        assertNull(t.deadline)
        assertNull(t.ps)
        assertEquals("", t.notes)
    }

    @Test
    fun `completed tasks are left out`() {
        assertNull(GoogleTasks.parseTask(json("""{"id":"T3","title":"Klaar","status":"completed"}"""), "L1", source, "p1", null))
    }

    @Test
    fun `completed tasks are kept, as done, when the source loads them`() {
        val all = source.copy(openOnly = false)
        assertTrue(GoogleTasks.parseTask(json("""{"id":"T3","title":"Klaar","status":"completed"}"""), "L1", all, "p1", null)!!.done)
        assertFalse(GoogleTasks.parseTask(json("""{"id":"T4","title":"Open","status":"needsAction"}"""), "L1", all, "p1", null)!!.done)
    }

    @Test
    fun `due is written as midnight UTC of the day and null clears it`() {
        assertEquals(JsonPrimitive("2026-12-24T00:00:00.000Z"), GoogleTasks.dueFor(LocalDate.of(2026, 12, 24)))
        assertEquals(JsonNull, GoogleTasks.dueFor(null as LocalDate?))
        val z = ZoneId.of("Europe/Brussels")
        assertEquals(JsonPrimitive("2026-12-24T00:00:00.000Z"), GoogleTasks.dueFor("2026-12-24", z))
        // A date-time deadline counts as its local day: 00:30 on the 25th in Brussels is the 25th, although it is the 24th in UTC.
        assertEquals(JsonPrimitive("2026-12-25T00:00:00.000Z"), GoogleTasks.dueFor("2026-12-25T00:30:00+01:00", z))
        assertEquals(JsonNull, GoogleTasks.dueFor(null as String?, z))
    }

    @Test
    fun `a google tasks url in a slot description is read as gtasks id`() {
        val settings = PlannerSettings(projects = listOf(Project("p1", "Algemeen", "#3949AB")))
        // Google's own link holds the web id; Planner's fallback link the API id: both read as the API id.
        val text = Slots.format(
            "Algemeen",
            listOf(
                "Bellen" to "https://tasks.google.com/task/Xk7_qR2mVb9cT4Lw?sa=6",
                "Offerte" to "https://app.clickup.com/t/86abc",
                "Mailen" to "https://tasks.google.com/task/bkludnJmdjZIZWVFejBnYg",
            ),
        )
        assertEquals(listOf("gtasks:WGs3X3FSMm1WYjljVDRMdw", "cu:86abc", "gtasks:bkludnJmdjZIZWVFejBnYg"), Slots.parse(text, "x", settings).taskIds)
    }

    @Test
    fun `the id in a google tasks link becomes the api id`() {
        assertEquals("WGs3X3FSMm1WYjljVDRMdw", GoogleTasks.apiId("Xk7_qR2mVb9cT4Lw"))
        assertEquals("bkludnJmdjZIZWVFejBnYg", GoogleTasks.apiId("nInvrfv6HeeEz0gb"))
        assertEquals("WGs3X3FSMm1WYjljVDRMdw", GoogleTasks.apiId("WGs3X3FSMm1WYjljVDRMdw"))
        assertEquals("bkludnJmdjZIZWVFejBnYg", GoogleTasks.apiId("bkludnJmdjZIZWVFejBnYg"))
    }

    @Test
    fun `the scope error is a 403 about insufficient scopes, in any case`() {
        assertTrue(GoogleScope.isScopeError(403, """{"error":{"details":[{"reason":"ACCESS_TOKEN_SCOPE_INSUFFICIENT"}]}}"""))
        assertTrue(GoogleScope.isScopeError(403, "Request had Insufficient Authentication Scopes."))
        assertFalse(GoogleScope.isScopeError(401, "ACCESS_TOKEN_SCOPE_INSUFFICIENT"))
        assertFalse(GoogleScope.isScopeError(403, """{"error":{"message":"Rate Limit Exceeded"}}"""))
        assertFalse(GoogleScope.isScopeError(403, null))
        assertTrue(GoogleScope.isScopeError(ApiException(Service.GOOGLE, 403, "x", "insufficient authentication scopes")))
        assertFalse(GoogleScope.isScopeError(ApiException(Service.GOOGLE, 500, "x", "insufficient authentication scopes")))
    }

    @Test
    fun `new tasks can go to notion databases, clickup lists and google tasks lists only`() {
        val p1 = Project(
            "p1", "A", "#3949AB",
            sources = listOf(
                NotionSource("db1", "Taken"),
                ClickUpSource("space", "s1", "Space"),
                ClickUpSource("list", "l1", "Lijst"),
                GoogleTasksSource("L1", "Mijn taken"),
            ),
        )
        val p2 = Project("p2", "B", "#B5531C", sources = listOf(GoogleTasksSource("L2", "Boodschappen")))
        val targets = NewKinds.taskTargets(listOf(p1, p2))
        assertEquals(listOf("p1" to "notion:db1", "p1" to "clickup:list:l1", "p1" to "gtasks:L1", "p2" to "gtasks:L2"), targets.map { it.first.id to it.second.key })
    }

    @Test
    fun `the client calls the tasks api with the google token and pages through the lists`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val http = FakeHttp { m, url, _, body ->
            when {
                m == "GET" && "pageToken=P2" in url -> HttpResponse(200, """{"items":[{"id":"b"}]}""")
                m == "GET" -> HttpResponse(200, """{"items":[{"id":"a"}],"nextPageToken":"P2"}""")
                m == "PATCH" -> HttpResponse(200, body ?: "{}")
                else -> HttpResponse(204, "")
            }
        }
        val c = GoogleTasksClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE))
        assertEquals(listOf("a", "b"), c.tasks("L1").map { (it["id"] as JsonPrimitive).content })
        c.tasks("L1", openOnly = false)
        c.patch("L1", "a", JsonObject(mapOf("status" to JsonPrimitive("completed"))))
        c.delete("L1", "a")
        assertEquals(
            listOf(
                "GET https://www.googleapis.com/tasks/v1/lists/L1/tasks?showCompleted=false&showHidden=false&maxResults=100 Bearer g",
                "GET https://www.googleapis.com/tasks/v1/lists/L1/tasks?showCompleted=false&showHidden=false&maxResults=100&pageToken=P2 Bearer g",
                "GET https://www.googleapis.com/tasks/v1/lists/L1/tasks?showCompleted=true&showHidden=true&maxResults=100 Bearer g",
                "GET https://www.googleapis.com/tasks/v1/lists/L1/tasks?showCompleted=true&showHidden=true&maxResults=100&pageToken=P2 Bearer g",
                "PATCH https://www.googleapis.com/tasks/v1/lists/L1/tasks/a Bearer g",
                "DELETE https://www.googleapis.com/tasks/v1/lists/L1/tasks/a Bearer g",
            ),
            http.requests,
        )
    }

    @Test
    fun `a repeating task only the sync service shows opens Google Tasks itself`() {
        val g = GoogleTasks.parseTask(json("""{"id":"abc","title":"Afval","gOnly":true}"""), "L1", source, "p1", null)!!
        assertEquals("https://tasks.google.com/", g.url)
        val a = GoogleTasks.parseTask(json("""{"id":"T9","title":"X"}"""), "L1", source, "p1", null)!!
        assertEquals("https://tasks.google.com/task/T9", a.url)
    }
}
