package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.DateFields
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.PlanValues
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.SourceKind
import java.time.LocalDate
import java.time.ZoneId

class FakeHttp(private val answer: (String, String, Map<String, String>, String?) -> HttpResponse) : HttpTransport {
    val requests = mutableListOf<String>()

    override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
        requests += "$method $url ${headers["Authorization"]}"
        return answer(method, url, headers, body)
    }
}

class ApiClientsTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    @Test
    fun `a 401 renews the token and retries once`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("old", "r", null)) }
        val accounts = Accounts(store, FakeAuthApi())
        val http = FakeHttp { _, _, h, _ -> if (h["Authorization"] == "Bearer old") HttpResponse(401, "") else HttpResponse(200, """{"items":[]}""") }
        GoogleCalendarClient(ServiceCaller(http, accounts, Service.GOOGLE)).calendars()
        assertEquals(listOf("Bearer old", "Bearer renewed"), http.requests.map { it.substringAfterLast(' ').let { t -> "Bearer $t" } })
    }

    @Test
    fun `clickup gets the token without Bearer`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.CLICKUP, StoredAccount("pk", null, null)) }
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, """{"teams":[{"id":"9","name":"Werk"}]}""") }
        val teams = ClickUpClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.CLICKUP, authHeader = { "Authorization" to it })).teams()
        assertEquals("GET https://api.clickup.com/api/v2/team pk", http.requests.single())
        assertEquals(CuNode("9", "Werk", "workspace", "9"), teams.single())
    }

    @Test
    fun `clickup sources chosen on the PC have no workspace and still load`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.CLICKUP, StoredAccount("pk", null, null)) }
        val api = "https://api.clickup.com/api/v2"
        var limit = false
        var down = false
        val http = FakeHttp { _, url, _, _ ->
            when {
                url == "$api/team" -> HttpResponse(200, """{"teams":[{"id":"8","name":"Ander"},{"id":"9","name":"Werk"}]}""")
                "/team/8/" in url -> HttpResponse(if (limit) 429 else if (down) 503 else 404, "{}")
                else -> HttpResponse(200, """{"tasks":[{"id":"t"}],"last_page":true}""")
            }
        }
        val client = ClickUpClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.CLICKUP, authHeader = { "Authorization" to it }))
        fun asked() = http.requests.map { it.removePrefix("GET $api/").removeSuffix(" pk") }.also { http.requests.clear() }

        assertEquals(1, client.tasks(ClickUpSource("list", "11", "L"), null).size)
        assertEquals(listOf("list/11/task?include_closed=false&subtasks=true&page=0"), asked())
        assertEquals(1, client.doneTasks(ClickUpSource("list", "11", "L", mine = true), "7", 1000).size)
        assertEquals(listOf("list/11/task?include_closed=true&subtasks=true&assignees%5B%5D=7&date_updated_gt=1000&page=0"), asked())
        // A space is in one of the workspaces: the one that refuses is skipped.
        assertEquals(1, client.tasks(ClickUpSource("space", "5", "S"), null).size)
        assertEquals("team/9/task?include_closed=false&subtasks=true&space_ids%5B%5D=5&page=0", asked().last())
        // Known: asked there, as before.
        client.tasks(ClickUpSource("list", "11", "L", team = "9"), null)
        assertEquals(listOf("team/9/task?include_closed=false&subtasks=true&list_ids%5B%5D=11&page=0"), asked())
        // Too many requests or ClickUp itself down is not "no tasks".
        down = true
        assertEquals(503, (runCatching { client.tasks(ClickUpSource("space", "5", "S"), null) }.exceptionOrNull() as ApiException).code)
        limit = true
        assertEquals(429, (runCatching { client.tasks(ClickUpSource("space", "5", "S"), null) }.exceptionOrNull() as ApiException).code)
    }

    @Test
    fun `a clickup task is deleted with DELETE on the task`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.CLICKUP, StoredAccount("pk", null, null)) }
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, "{}") }
        ClickUpClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.CLICKUP, authHeader = { "Authorization" to it })).deleteTask("86abc")
        assertEquals("DELETE https://api.clickup.com/api/v2/task/86abc pk", http.requests.single())
    }

    @Test
    fun `sync put returns the remote document on 409`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val http = FakeHttp { _, _, _, _ -> HttpResponse(409, """{"updatedAt":5,"data":{"theme":"dark"}}""") }
        val r = SyncClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE)).put("settings", JsonObject(emptyMap()), 1)
        assertEquals(PutResult.Conflict(SyncedDoc(5, json("""{"theme":"dark"}"""))), r)
        assertTrue(http.requests.single().startsWith("PUT https://planner.wim.to/sync/settings"))
    }

    @Test
    fun `deleting the data on the server is one call, and a failure is not swallowed`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val answers = mutableListOf(HttpResponse(200, "{}"), HttpResponse(503, "{}"))
        val http = FakeHttp { _, _, _, _ -> answers.removeAt(0) }
        val client = SyncClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE))
        client.deleteAll()
        assertTrue(http.requests.single().startsWith("DELETE https://planner.wim.to/sync/all"))
        assertTrue(runCatching { client.deleteAll() }.isFailure)
    }

    @Test
    fun `google events are parsed, cancelled ones skipped`() {
        val e = GoogleCalendarClient.parseEvent(
            "work",
            json(
                """{"id":"e1","summary":"Overleg","start":{"dateTime":"2026-11-28T10:00:00+01:00"},"end":{"dateTime":"2026-11-28T11:00:00+01:00"},
                "transparency":"transparent","organizer":{"email":"boss@x"},
                "attendees":[{"email":"me@x","self":true,"responseStatus":"declined"},{"email":"boss@x","organizer":true}]}""",
            ),
            zone,
        )!!
        assertEquals(Dates.HOUR, e.end - e.start)
        assertTrue(e.free && e.declined && !e.organizerSelf)
        assertEquals(1, e.guests.size)
        val allDay = GoogleCalendarClient.parseEvent("work", json("""{"id":"e2","start":{"date":"2026-11-28"},"end":{"date":"2026-11-29"}}"""), zone)!!
        assertTrue(allDay.allDay)
        assertNull(GoogleCalendarClient.parseEvent("work", json("""{"id":"e3","status":"cancelled"}"""), zone))
    }

    @Test
    fun `all-day event times use exclusive end dates`() {
        val start = Dates.startOfDay(LocalDate.parse("2026-11-28"), zone)
        val t = GoogleCalendarClient.times(start, start + Dates.DAY, true, zone)
        assertEquals("""{"date":"2026-11-28"}""", t["start"].toString())
        assertEquals("""{"date":"2026-11-29"}""", t["end"].toString())
    }

    private val database = json(
        """{"id":"11111111-2222-3333-4444-555555555555","title":[{"plain_text":"Taken"}],"properties":{
          "Naam":{"type":"title"},
          "Status":{"type":"status","status":{"options":[{"id":"o1","name":"Te doen","color":"gray"},{"id":"o2","name":"Bezig"},{"id":"o3","name":"Klaar","color":"green"}],
            "groups":[{"name":"To-do","option_ids":["o1"]},{"name":"In progress","option_ids":["o2"]},{"name":"Complete","option_ids":["o3"]}]}},
          "Gepland":{"type":"date"},"Deadline":{"type":"date"},"Wie":{"type":"people"},
          "Klant":{"type":"relation","relation":{"database_id":"abc"}}}}""",
    )

    @Test
    fun `notion schema guesses planning and deadline and knows done options`() {
        val sc = NotionClient.parseSchema(database)
        assertEquals("Naam", sc.titleProp)
        // A source from before the explicit choice gets the guess; a chosen one exactly what it chose.
        assertEquals(DateFields("Gepland", "Deadline"), sc.fields(NotionSource("db", "Taken")))
        assertEquals(DateFields(null, "Deadline"), sc.fields(NotionSource("db", "Taken", deadline = "Deadline", manual = true)))
        assertEquals(listOf("Wie"), sc.people)
        assertEquals(setOf("Klaar"), sc.doneOptions)
        assertEquals("""{"property":"Status","status":{"does_not_equal":"Klaar"}}""", NotionClient.openFilter(sc).toString())
        assertEquals("abc", sc.prop("Klant")!!.relationDb)
        // Renamed groups: the last of the three is done, and "Incomplete" is not.
        val renamed = json(database.toString().replace("\"To-do\"", "\"Incomplete\"").replace("\"Complete\"", "\"Fertig\""))
        assertEquals(setOf("Klaar"), NotionClient.parseSchema(renamed).doneOptions)
        assertTrue(ApiException(Service.NOTION, 400, "Databases with multiple data sources are not supported in this API version.").multiSource)
    }

    private fun notionWithViews(viewAnswer: (String) -> HttpResponse, clock: () -> Long = { 0L }): Pair<NotionClient, FakeHttp> {
        val store = MemoryTokenStore().apply { save(Service.NOTION, StoredAccount("nt", null, null)) }
        val http = FakeHttp { _, url, _, _ ->
            if ("/views" in url) viewAnswer(url) else HttpResponse(200, database.toString())
        }
        val caller = ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.NOTION, extraHeaders = mapOf("Notion-Version" to NotionClient.VERSION))
        return NotionClient(caller, clock = clock) to http
    }

    @Test
    fun `notion properties follow the database's first view`() = runBlocking {
        var now = 0L
        val (client, http) = notionWithViews({ url ->
            if ("views?" in url) {
                HttpResponse(200, """{"results":[{"object":"view","id":"v1"},{"object":"view","id":"v2"}]}""")
            } else {
                HttpResponse(200, """{"object":"view","id":"v1","configuration":{"type":"table","properties":[
                  {"property_name":"Naam","visible":true},{"property_name":"Deadline","visible":true},
                  {"property_name":"Klant","visible":false},{"property_name":"Status","visible":true}]}}""")
            }
        }, clock = { now })
        val sc = client.schema("11111111-2222-3333-4444-555555555555")
        assertEquals(listOf("Naam", "Deadline", "Klant", "Status", "Gepland", "Wie"), sc.props.map { it.name })
        assertTrue(http.requests[1].startsWith("GET https://api.notion.com/v1/views?database_id=11111111222233334444555555555555"))
        assertTrue(http.requests[2].startsWith("GET https://api.notion.com/v1/views/v1 "))
        // Read again within half an hour: the view order is remembered, only the database is asked.
        now = NotionClient.VIEW_TTL_MS - 1
        client.account(null).schema("11111111-2222-3333-4444-555555555555")
        assertEquals(4, http.requests.size)
        now = NotionClient.VIEW_TTL_MS
        client.schema("11111111-2222-3333-4444-555555555555")
        assertEquals(7, http.requests.size)
    }

    @Test
    fun `views use the newer notion version and a refused view keeps notion's own order`() = runBlocking {
        val seen = mutableListOf<String>()
        val store = MemoryTokenStore().apply { save(Service.NOTION, StoredAccount("nt", null, null)) }
        val http = FakeHttp { _, url, h, _ ->
            seen += "${url.substringAfter("/v1/").substringBefore('?')} ${h["Notion-Version"]}"
            if ("/views" in url) HttpResponse(404, """{"object":"error","code":"object_not_found"}""") else HttpResponse(200, database.toString())
        }
        val caller = ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.NOTION, extraHeaders = mapOf("Notion-Version" to NotionClient.VERSION))
        val sc = NotionClient(caller).schema("11111111-2222-3333-4444-555555555555")
        assertEquals(NotionClient.parseSchema(database).props, sc.props)
        assertEquals(listOf("databases/11111111222233334444555555555555 2022-06-28", "views 2026-03-11"), seen)
    }

    @Test
    fun `a new task is assigned to the signed-in person`() {
        val sc = NotionClient.parseSchema(database)
        val title = mapOf("Naam" to JsonObject(emptyMap()))
        val src = NotionSource("db", "Taken")
        assertEquals("""{"people":[{"id":"me1"}]}""", NotionClient.withMeAssigned(title, src, sc, "me1")["Wie"].toString())
        assertEquals(title, NotionClient.withMeAssigned(title, src, sc, null))
        val given = mapOf("Wie" to JsonObject(emptyMap()))
        assertEquals(given, NotionClient.withMeAssigned(given, src, sc, "me1"))
        assertEquals("""{"assignees":[42]}""", JsonObject(ClickUpClient.assigneeFields("42")).toString())
        assertTrue(ClickUpClient.assigneeFields(null).isEmpty())
    }

    @Test
    fun `notion done tasks for the summary - done by deadline from the day, without deadline by last edit`() {
        val sc = NotionClient.parseSchema(database)
        val since = java.time.Instant.parse("2026-12-07T00:00:00Z").toEpochMilli()
        val done = """{"property":"Status","status":{"equals":"Klaar"}}"""
        assertEquals(
            """{"or":[{"and":[$done,{"property":"Deadline","date":{"on_or_after":"2026-12-07"}}]},""" +
                """{"and":[$done,{"property":"Deadline","date":{"is_empty":true}},{"timestamp":"last_edited_time","last_edited_time":{"on_or_after":"2026-12-07T00:00:00Z"}}]}]}""",
            NotionClient.doneFilter(NotionSource("db", "Taken"), sc, null, since, "Deadline").toString(),
        )
        assertEquals(
            """{"and":[$done,{"timestamp":"last_edited_time","last_edited_time":{"on_or_after":"2026-12-07T00:00:00Z"}},{"property":"Wie","people":{"contains":"me1"}}]}""",
            NotionClient.doneFilter(NotionSource("db", "Taken", mine = true), sc, "me1", since, null).toString(),
        )
    }

    @Test
    fun `notion task filter adds assigned to me only with mine and a known user`() {
        val sc = NotionClient.parseSchema(database)
        val open = """{"property":"Status","status":{"does_not_equal":"Klaar"}}"""
        assertEquals(open, NotionClient.taskFilter(NotionSource("db", "Taken"), sc, "me1").toString())
        assertEquals(open, NotionClient.taskFilter(NotionSource("db", "Taken", mine = true), sc, null).toString())
        assertEquals(
            """{"and":[$open,{"property":"Wie","people":{"contains":"me1"}}]}""",
            NotionClient.taskFilter(NotionSource("db", "Taken", mine = true), sc, "me1").toString(),
        )
        // "Alleen onvoltooide taken" off: complete pages too, only the ones changed in the last 90 days.
        val now = java.time.Instant.parse("2026-12-03T12:00:00Z").toEpochMilli()
        assertEquals(
            """{"or":[$open,{"timestamp":"last_edited_time","last_edited_time":{"on_or_after":"2026-09-04T12:00:00Z"}}]}""",
            NotionClient.taskFilter(NotionSource("db", "Taken", openOnly = false), sc, null, now).toString(),
        )
        // With "assigned to me" too: the person goes into each branch, as Notion nests two levels at most.
        val me = """{"property":"Wie","people":{"contains":"me1"}}"""
        assertEquals(
            """{"or":[{"and":[$open,$me]},{"and":[{"timestamp":"last_edited_time","last_edited_time":{"on_or_after":"2026-09-04T12:00:00Z"}},$me]}]}""",
            NotionClient.taskFilter(NotionSource("db", "Taken", openOnly = false, mine = true), sc, "me1", now).toString(),
        )
        // A chosen people property that no longer exists falls back to the first one.
        assertEquals("Wie", NotionClient.assigneeProp(NotionSource("db", "Taken", assignee = "Weg"), sc))
    }

    @Test
    fun `a page with a complete status is complete`() {
        val sc = NotionClient.parseSchema(database)
        fun page(status: String) = json("""{"id":"p","properties":{"Status":{"type":"status","status":{"name":"$status"}}}}""")
        assertTrue(NotionClient.isComplete(page("Klaar"), sc))
        assertEquals(false, NotionClient.isComplete(page("Bezig"), sc))
    }

    @Test
    fun `notion rows become tasks`() {
        val sc = NotionClient.parseSchema(database)
        val page = json(
            """{"id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","url":"https://www.notion.so/Offerte-aaaaaaaabbbbccccddddeeeeeeeeeeee","properties":{
              "Naam":{"type":"title","title":[{"plain_text":"Offerte"}]},
              "Status":{"type":"status","status":{"name":"Bezig"}},
              "Gepland":{"type":"date","date":{"start":"2026-11-28T10:00:00.000+01:00","end":"2026-11-28T11:00:00.000+01:00"}},
              "Deadline":{"type":"date","date":{"start":"2026-11-30"}},
              "Wie":{"type":"people","people":[{"id":"u1","name":"Wim"}]}}}""",
        )
        val t = NotionClient.parseTask(page, sc, NotionSource("db", "Taken"), "p1")!!
        assertEquals("aaaaaaaabbbbccccddddeeeeeeeeeeee", t.id)
        assertEquals("in_progress", t.statusGroup)
        assertEquals("Gepland", t.planProp)
        assertEquals("2026-11-30", t.deadline)
        assertEquals("Wim", t.people.single().name)
        assertEquals("notion:aaaaaaaabbbbccccddddeeeeeeeeeeee", t.meetingKey)
    }

    @Test
    fun `clickup tasks take their planning from the planning document`() {
        val src = ClickUpSource("list", "901", "Lijst", mine = true, team = "t1")
        assertEquals("include_closed=false&subtasks=true&list_ids%5B%5D=901&assignees%5B%5D=42", ClickUpClient.query(src, "42"))
        val ny = ZoneId.of("America/New_York")
        val due = LocalDate.parse("2026-11-30").atTime(4, 0).atZone(ny).toInstant().toEpochMilli()
        val o = json("""{"id":"86x","name":"Kostenraming","url":"https://app.clickup.com/t/86x","status":{"status":"in review","type":"custom"},"due_date":"$due","list":{"id":"901","name":"Sprint"}}""")
        val t = ClickUpClient.parseTask(o, src, "p1", PlanValues("2026-11-28", null), ny)!!
        assertEquals("cu:86x", t.id)
        assertEquals(SourceKind.CLICKUP, t.kind)
        assertEquals("2026-11-30", t.deadline)
        assertEquals("2026-11-28", t.ps)
        assertEquals("clickup:86x", t.meetingKey)
        // Its list stands beside the project's name, once when they are the same.
        assertEquals("Sprint", t.listName)
        assertEquals("Website · Sprint", t.placeName("Website"))
        assertEquals("Sprint", t.placeName("Sprint"))
        assertEquals("Sprint", t.placeName(null))
        assertEquals("Website", t.copy(kind = SourceKind.NOTION).placeName("Website"))
        assertNull(ClickUpClient.parseTask(json("""{"id":"1","status":{"type":"closed"}}"""), src, "p1", null, ny))
        // "Alleen onvoltooide taken" off: closed tasks load too, and read as done.
        val all = src.copy(openOnly = false)
        assertEquals("include_closed=true&subtasks=true&list_ids%5B%5D=901&assignees%5B%5D=42", ClickUpClient.query(all, "42"))
        assertTrue(ClickUpClient.parseTask(json("""{"id":"1","status":{"type":"closed"}}"""), all, "p1", null, ny)!!.done)
        assertTrue(ClickUpClient.parseTask(json("""{"id":"2","status":{"type":"done"}}"""), all, "p1", null, ny)!!.done)
        assertEquals("""{"due_date":$due,"due_date_time":false}""", ClickUpClient.dateFields(null, "2026-11-30", ny).toString())
        // With a time: that moment, and due_date_time true.
        val at = LocalDate.parse("2026-11-30").atTime(14, 30).atZone(ny).toInstant().toEpochMilli()
        assertEquals("""{"due_date":$at,"due_date_time":true}""", ClickUpClient.dateFields("due_date", Dates.offsetIso(at, ny), ny).toString())
        // The start date the same way, and cleared.
        assertEquals("""{"start_date":$at,"start_date_time":true}""", ClickUpClient.dateFields("start_date", Dates.offsetIso(at, ny), ny).toString())
        assertEquals("""{"start_date":null,"start_date_time":false}""", ClickUpClient.dateFields("start_date", null, ny).toString())
        assertEquals("2026-11-30T14:30:00-05:00", ClickUpClient.parseTask(json("""{"id":"3","start_date":"$at"}"""), src, "p1", null, ny)!!.startDate)
    }

    @Test
    fun `routines - pages to hold databases leave rows out, a new database goes under the page`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.NOTION, StoredAccount("nt", null, null)) }
        val bodies = mutableListOf<String?>()
        val http = FakeHttp { _, url, _, body ->
            bodies += body
            if (url.endsWith("/search")) {
                HttpResponse(200, """{"results":[
                  {"object":"page","id":"p1","parent":{"type":"workspace"},"properties":{"title":{"type":"title","title":[{"plain_text":"Thuis"}]}}},
                  {"object":"page","id":"p2","parent":{"type":"database_id"},"properties":{}},
                  {"object":"page","id":"p3","archived":true,"parent":{"type":"page_id"},"properties":{}}]}""")
            } else {
                HttpResponse(200, """{"object":"database","id":"db1"}""")
            }
        }
        val client = NotionClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.NOTION))
        assertEquals(listOf(DatabaseHit("p1", "Thuis")), client.searchPages("th"))
        assertTrue(bodies[0]!!.contains("\"value\":\"page\""))
        assertEquals(DatabaseHit("db1", "Routines"), client.createDatabase("aa-bb", "Routines", JsonObject(emptyMap())))
        assertTrue(http.requests[1].startsWith("POST https://api.notion.com/v1/databases "))
        assertTrue(bodies[1]!!.contains("\"page_id\":\"aabb\""))
    }

    @Test
    fun `a ClickUp due date with a time keeps it, though ClickUp's answer doesn't say it has one`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        fun due(h: Int, m: Int) = LocalDate.parse("2026-12-24").atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        assertEquals("2026-12-24T14:30:00+01:00", ClickUpClient.dueMoment(due(14, 30), zone))
        assertNull(ClickUpClient.dueMoment(due(4, 0), zone))
        assertNull(ClickUpClient.dueMoment(due(0, 0), zone))
        assertNull(ClickUpClient.dueMoment(null, zone))
        val o = kotlinx.serialization.json.Json.parseToJsonElement("""{"id":"x","name":"n","status":{"status":"open","type":"open"},"due_date":"${due(14, 30)}"}""") as kotlinx.serialization.json.JsonObject
        val task = ClickUpClient.parseTask(o, to.wim.planner.data.model.ClickUpSource("1", "list", "2"), "p", null, zone)!!
        assertEquals("2026-12-24", task.deadline)
        assertEquals("2026-12-24T14:30:00+01:00", task.deadlineFull)
    }
}
