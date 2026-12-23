package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TogglSettingsTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private fun project(toggl: String) = SettingsCodec.decode(
        json("""{"projects":[{"id":"p1","name":"A","color":"#039BE5","toggl":$toggl}]}"""),
    ).projects.single()

    @Test
    fun `the three scopes are read`() {
        val ws = project("""{"workspaceId":5,"workspaceName":"Werk","scope":"workspace","id":null,"name":null}""").toggl!!
        assertEquals(TogglConfig(5, "Werk", "workspace", null, null, ws.raw), ws)
        val client = project("""{"workspaceId":5,"workspaceName":"Werk","scope":"client","id":9,"name":"Klant"}""").toggl!!
        assertEquals(9L, client.id)
        assertEquals("Klant", client.name)
        assertEquals(12L, project("""{"workspaceId":5,"workspaceName":"W","scope":"project","id":12,"name":"P"}""").toggl!!.id)
    }

    @Test
    fun `an invalid setup is off`() {
        assertNull(project("""{"workspaceId":0,"workspaceName":"W","scope":"workspace"}""").toggl)
        assertNull(project("""{"workspaceId":5,"workspaceName":"W","scope":"team"}""").toggl)
        assertNull(project("""{"workspaceId":5,"workspaceName":"W","scope":"client"}""").toggl)
        assertNull(project("""{"workspaceName":"W","scope":"workspace"}""").toggl)
        assertNull(project("""null""").toggl)
        assertNull(project("""{"workspaceId":5,"scope":"project","id":0}""").toggl)
    }

    @Test
    fun `a workspace scope ignores a stray id`() {
        assertNull(project("""{"workspaceId":5,"workspaceName":"W","scope":"workspace","id":3}""").toggl!!.id)
    }

    @Test
    fun `unknown keys survive a round trip and nothing is added to older documents`() {
        val doc = json("""{"projects":[{"id":"p1","name":"A","color":"#039BE5","toggl":{"workspaceId":5,"workspaceName":"W","scope":"client","id":9,"name":"K","extra":1}},{"id":"p2","name":"B","color":"#039BE5"}]}""")
        val out = SettingsCodec.encode(SettingsCodec.decode(doc))
        val projects = out["projects"]!!.let { it as kotlinx.serialization.json.JsonArray }
        val first = projects[0].jsonObject["toggl"]!!.jsonObject
        assertEquals("1", first["extra"].toString())
        assertEquals("9", first["id"].toString())
        assertFalse("toggl" in projects[1].jsonObject)
    }

    @Test
    fun `an invalid setup is written as null`() {
        val doc = json("""{"projects":[{"id":"p1","name":"A","color":"#039BE5","toggl":{"workspaceId":0,"scope":"workspace"}}]}""")
        val out = SettingsCodec.encode(SettingsCodec.decode(doc))
        val p = (out["projects"] as kotlinx.serialization.json.JsonArray)[0].jsonObject
        assertEquals("null", p["toggl"].toString())
    }

    @Test
    fun `choosing Toggl clears the Notion time database and the other way round`() {
        val time = TimeConfig("db", "Naam", "Datum", "Status", "Bezig", "Klaar")
        val toggl = TogglConfig(5, "W", "workspace")
        val withTime = Project("p", "P", "#039BE5", time = time)
        val withToggl = withTime.withToggl(toggl)
        assertNull(withToggl.time)
        assertEquals(toggl, withToggl.toggl)
        val back = withToggl.withTime(time)
        assertNull(back.toggl)
        assertEquals(time, back.time)
        // Turning one off leaves the other alone.
        assertEquals(toggl, withToggl.withTime(null).toggl)
        assertEquals(time, withTime.withToggl(null).time)
    }
}

class TogglTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private fun project(id: String, toggl: TogglConfig?) = Project(id, id, "#039BE5", toggl = toggl)

    private fun entry(id: Long, ws: Long = 1, project: Long? = null, running: Boolean = false) =
        TogglRawEntry(id, ws, project, "e$id", 1000L * id, if (running) null else 1000L * id + 500, running)

    private val catalog = mapOf(
        1L to listOf(TogglProject(10, "Site", clientId = 100), TogglProject(11, "App", clientId = 100), TogglProject(12, "Intern", clientId = null)),
        2L to listOf(TogglProject(20, "Elders", clientId = 200)),
    )

    @Test
    fun `entries are read from Toggl's answer`() {
        val stopped = Toggl.parseEntry(
            json("""{"id":7,"workspace_id":1,"project_id":10,"description":"Bouwen","start":"2026-11-29T10:00:00+01:00","stop":"2026-11-29T11:30:00+01:00","duration":5400}"""),
        )!!
        assertEquals(TogglRawEntry(7, 1, 10, "Bouwen", stopped.start, stopped.start + 5_400_000, false), stopped)
        val running = Toggl.parseEntry(
            json("""{"id":8,"workspace_id":1,"project_id":null,"description":null,"start":"2026-11-29T09:00:00Z","stop":null,"duration":-1795000000}"""),
        )!!
        assertTrue(running.running)
        assertNull(running.end)
        assertNull(running.projectId)
        assertEquals("", running.description)
        assertNull(Toggl.parseEntry(json("""{"workspace_id":1,"start":"2026-11-29T09:00:00Z"}""")))
        assertNull(Toggl.parseEntry(json("""{"id":1,"workspace_id":1,"start":"nonsense"}""")))
    }

    @Test
    fun `workspace scope takes every entry of that workspace only`() {
        val p = project("a", TogglConfig(1, "W", TogglConfig.WORKSPACE))
        val out = Toggl.entries(listOf(entry(1), entry(2, project = 10), entry(3, ws = 2, project = 20)), listOf(p), catalog)
        assertEquals(listOf("toggl:1", "toggl:2"), out.map { it.id })
        assertTrue(out.all { it.readOnly && it.projectId == "a" })
    }

    @Test
    fun `client scope takes the entries on that client's projects`() {
        val p = project("a", TogglConfig(1, "W", TogglConfig.CLIENT, 100, "Klant"))
        val out = Toggl.entries(listOf(entry(1, project = 10), entry(2, project = 11), entry(3, project = 12), entry(4)), listOf(p), catalog)
        assertEquals(listOf("toggl:1", "toggl:2"), out.map { it.id })
        assertEquals("Site", out[0].togglProjectName)
    }

    @Test
    fun `project scope takes the entries on that project`() {
        val p = project("a", TogglConfig(1, "W", TogglConfig.PROJECT, 11, "App"))
        val out = Toggl.entries(listOf(entry(1, project = 10), entry(2, project = 11), entry(3, ws = 2, project = 11)), listOf(p), catalog)
        assertEquals(listOf("toggl:2"), out.map { it.id })
        assertEquals("App", out.single().togglProjectName)
    }

    @Test
    fun `an entry that matches several projects shows once, for the first`() {
        val all = project("all", TogglConfig(1, "W", TogglConfig.WORKSPACE))
        val one = project("one", TogglConfig(1, "W", TogglConfig.PROJECT, 10, "Site"))
        val out = Toggl.entries(listOf(entry(1, project = 10), entry(2, project = 11)), listOf(one, all), catalog)
        assertEquals(mapOf("toggl:1" to "one", "toggl:2" to "all"), out.associate { it.id to it.projectId })
        val swapped = Toggl.entries(listOf(entry(1, project = 10)), listOf(all, one), catalog)
        assertEquals("all", swapped.single().projectId)
    }

    @Test
    fun `a running entry has no end and projects without Toggl are skipped`() {
        val out = Toggl.entries(listOf(entry(1, running = true)), listOf(project("n", null), project("a", TogglConfig(1, "W", TogglConfig.WORKSPACE))), catalog)
        val e = out.single()
        assertTrue(e.running)
        assertNull(e.end)
        assertNull(e.togglProjectName)
        assertEquals("e1", e.description)
        assertTrue(Toggl.entries(listOf(entry(1)), listOf(project("n", null)), catalog).isEmpty())
    }

    @Test
    fun `a client scope without the projects list matches nothing`() {
        val p = project("a", TogglConfig(1, "W", TogglConfig.CLIENT, 100, "K"))
        assertTrue(Toggl.entries(listOf(entry(1, project = 10)), listOf(p), emptyMap()).isEmpty())
    }

    @Test
    fun `project lists are kept for six hours per workspace`() {
        val now = 100 * Toggl.PROJECTS_MAX_AGE_MS
        val cache = mapOf(
            1L to TogglProjectsCache(now - Toggl.PROJECTS_MAX_AGE_MS + 1, emptyList()),
            2L to TogglProjectsCache(now - Toggl.PROJECTS_MAX_AGE_MS, emptyList()),
        )
        assertEquals(listOf(2L, 3L), Toggl.staleWorkspaces(listOf(1, 2, 3), cache, now))
        val projects = listOf(project("a", TogglConfig(1, "W", TogglConfig.WORKSPACE)), project("b", TogglConfig(1, "W", TogglConfig.WORKSPACE)), project("c", TogglConfig(2, "V", TogglConfig.WORKSPACE)))
        assertEquals(listOf(1L, 2L), Toggl.workspaces(projects))
        assertNotNull(Toggl.TIMER_URL)
    }
}

class TogglThrottleTest {
    private val min = 60_000L

    @Test
    fun `the first load and a new range load at once`() {
        assertTrue(TogglThrottle.shouldLoad(0, 0, 0, 10, 20, 5 * min, manual = false))
        // A range that was not loaded yet, once the minute is over.
        assertTrue(TogglThrottle.shouldLoad(10 * min, 10, 20, 30, 40, 11 * min, manual = false))
    }

    @Test
    fun `the same range waits five minutes`() {
        assertFalse(TogglThrottle.shouldLoad(10 * min, 10, 20, 10, 20, 11 * min, manual = false))
        assertFalse(TogglThrottle.shouldLoad(10 * min, 10, 20, 10, 20, 14 * min + 59_000, manual = false))
        assertTrue(TogglThrottle.shouldLoad(10 * min, 10, 20, 10, 20, 15 * min, manual = false))
    }

    @Test
    fun `a manual refresh loads at once`() {
        assertTrue(TogglThrottle.shouldLoad(10 * min, 10, 20, 10, 20, 11 * min, manual = true))
    }

    @Test
    fun `never twice within a minute whatever the reason`() {
        assertFalse(TogglThrottle.shouldLoad(10 * min, 10, 20, 30, 40, 10 * min + 59_999, manual = false))
        assertFalse(TogglThrottle.shouldLoad(10 * min, 10, 20, 10, 20, 10 * min + 30_000, manual = true))
        assertFalse(TogglThrottle.mayLoad(10 * min, 10 * min + 59_999))
        assertTrue(TogglThrottle.mayLoad(10 * min, 11 * min))
        assertTrue(TogglThrottle.mayLoad(0, 1))
    }

    @Test
    fun `a new Toggl timer is posted with Planner as its maker and a running duration`() {
        val body = Toggl.startBody(7, " Mail ", 42, 1_764_752_400_123)
        assertEquals("""{"created_with":"Planner","workspace_id":7,"description":"Mail","project_id":42,"task_id":null,"start":"2025-12-03T09:00:00Z","duration":-1}""", body.toString())
        assertEquals("[\"invoice\"]", Toggl.startBody(7, "", null, 0, tags = listOf("invoice"))["tags"].toString())
        assertTrue("tags" !in body)
        assertEquals(null, Toggl.startBody(7, "", null, 0)["project_id"].let { if (it is kotlinx.serialization.json.JsonNull) null else it })
    }

    @Test
    fun `time that already ended is posted with its stop and duration and stops nothing`() {
        val body = Toggl.startBody(7, "Mail", 42, 1_764_752_400_000, stop = 1_764_754_200_000)
        assertEquals("2025-12-03T09:30:00Z", body["stop"]!!.toString().trim('"'))
        assertEquals("1800", body["duration"].toString())
        val running = TogglRawEntry(1, 7, null, "a", 1000, null, true, acct = "0")
        val saved = TogglRawEntry(3, 7, null, "c", 5000, 6000, false, acct = "0")
        assertTrue(Toggl.afterStart(listOf(running), saved)[0].running)
    }

    @Test
    fun `a client scope starts on the client's first active project by name`() {
        val projects = listOf(TogglProject(3, "Zeta", 9), TogglProject(2, "alfa", 9, active = false), TogglProject(4, "Beta", 9), TogglProject(5, "Aaa", 8))
        assertEquals(4L, Toggl.startProjectId(TogglConfig(1, "W", TogglConfig.CLIENT, id = 9), projects))
        assertEquals(11L, Toggl.startProjectId(TogglConfig(1, "W", TogglConfig.PROJECT, id = 11), projects))
        assertNull(Toggl.startProjectId(TogglConfig(1, "W", TogglConfig.WORKSPACE), projects))
    }

    @Test
    fun `starting stops the account's other running entry`() {
        val old = TogglRawEntry(1, 7, null, "a", 1000, null, true, acct = "0")
        val other = TogglRawEntry(2, 7, null, "b", 1000, null, true, acct = "1")
        val started = TogglRawEntry(3, 7, null, "c", 5000, null, true, acct = "0")
        val after = Toggl.afterStart(listOf(old, other), started)
        assertEquals(listOf(1L, 2L, 3L), after.map { it.id })
        assertEquals(false, after[0].running)
        assertEquals(5000L, after[0].end)
        assertTrue(after[1].running)
        val shown = Toggl.shownAfterStart(
            listOf(TimeEntry("toggl:1", "p", "a", 1000, running = true, readOnly = true, togglAcct = "0"), TimeEntry("abc", "p", "n", 1000, running = true)),
            TimeEntry("toggl:3", "p", "c", 5000, running = true, readOnly = true, togglAcct = "0"),
        )
        assertEquals(listOf(false, true, true), shown.map { it.running })
        // A stop undone goes on from before the other began: that one ends now, not at its own start.
        assertEquals(9000L, Toggl.afterStart(listOf(started), old, now = 9000)[0].end)
    }

    @Test
    fun `tags and billable are read from Toggl entries`() {
        val e = Toggl.parseEntry(
            PlannerJson.parseToJsonElement("""{"id":1,"workspace_id":7,"description":"x","start":"2026-12-03T09:00:00Z","duration":60,"tags":["klant","b"],"billable":true}""").jsonObject,
        )!!
        assertEquals(listOf("klant", "b"), e.tags)
        assertEquals(true, e.billable)
        assertNull(Toggl.parseEntry(PlannerJson.parseToJsonElement("""{"id":1,"workspace_id":7,"start":"2026-12-03T09:00:00Z","duration":60}""").jsonObject)!!.billable)
        assertEquals(false, Toggl.parseProject(PlannerJson.parseToJsonElement("""{"id":1,"name":"x","active":false}""").jsonObject)!!.active)
    }

    @Test
    fun `entries deleted in Toggl are skipped and archived clients hidden`() {
        fun obj(text: String) = PlannerJson.parseToJsonElement(text).jsonObject
        assertNull(Toggl.parseEntry(obj("""{"id":1,"workspace_id":7,"start":"2026-12-03T09:00:00Z","duration":60,"server_deleted_at":"2026-12-03T10:00:00Z"}""")))
        assertNotNull(Toggl.parseEntry(obj("""{"id":1,"workspace_id":7,"start":"2026-12-03T09:00:00Z","duration":60,"server_deleted_at":null}""")))
        assertNull(Toggl.parseClient(obj("""{"id":3,"name":"Oud","archived":true}""")))
        assertEquals(TogglClientRef(3, "Klant"), Toggl.parseClient(obj("""{"id":3,"name":"Klant","archived":false}""")))
        assertEquals(TogglClientRef(4, "Klant"), Toggl.parseClient(obj("""{"id":4,"name":"Klant"}""")))
    }

    @Test
    fun `a start body carries the task only with a project and billable only when chosen`() {
        val body = Toggl.startBody(7, "x", 42, 0, taskId = 5, billable = true)
        assertEquals("5", body["task_id"].toString())
        assertEquals("true", body["billable"].toString())
        assertEquals("null", Toggl.startBody(7, "x", null, 0, taskId = 5)["task_id"].toString())
        assertFalse("billable" in Toggl.startBody(7, "x", 42, 0, taskId = 5))
        assertEquals("false", Toggl.startBody(7, "x", 42, 0, billable = false)["billable"].toString())
    }

    @Test
    fun `an edit body carries the task and billable the same way`() {
        val edit = TogglEdit("x", 42, 0, 60_000, taskId = 5, billable = false)
        val body = Toggl.editBody(edit, running = false)
        assertEquals("5", body["task_id"].toString())
        assertEquals("false", body["billable"].toString())
        val bare = Toggl.editBody(TogglEdit("x", null, 0, 60_000, taskId = 5), running = false)
        assertEquals("null", bare["task_id"].toString())
        assertFalse("billable" in bare)
    }

    @Test
    fun `scopeProjects limits the Toggl projects to the scope and sorts them by name`() {
        val all = listOf(
            TogglProject(3, "zeta", 9, billable = true), TogglProject(2, "Alfa", 9, active = false),
            TogglProject(4, "Beta", 9), TogglProject(5, "Aaa", 8), TogglProject(6, "Loose"),
        )
        assertEquals(listOf(4L, 3L), Toggl.scopeProjects(TogglConfig(1, "W", TogglConfig.CLIENT, id = 9), all).map { it.id })
        assertEquals(listOf(5L), Toggl.scopeProjects(TogglConfig(1, "W", TogglConfig.PROJECT, id = 5), all).map { it.id })
        assertEquals(emptyList<Long>(), Toggl.scopeProjects(TogglConfig(1, "W", TogglConfig.PROJECT, id = 2), all).map { it.id })
        assertEquals(listOf(5L, 4L, 6L, 3L), Toggl.scopeProjects(TogglConfig(1, "W", TogglConfig.WORKSPACE), all).map { it.id })
        assertEquals(emptyList<TogglProject>(), Toggl.scopeProjects(null, all))
    }

    @Test
    fun `a project's billable flag and an entry's task id are read`() {
        val p = Toggl.parseProject(kotlinx.serialization.json.Json.parseToJsonElement("""{"id":3,"name":"A","billable":true}""") as kotlinx.serialization.json.JsonObject)!!
        assertTrue(p.billable)
        val e = Toggl.parseEntry(kotlinx.serialization.json.Json.parseToJsonElement("""{"id":1,"workspace_id":2,"project_id":3,"task_id":9,"start":"2026-12-03T09:00:00Z","duration":60,"stop":"2026-12-03T09:01:00Z"}""") as kotlinx.serialization.json.JsonObject)!!
        assertEquals(9L, e.taskId)
        val shown = Toggl.entries(listOf(e), listOf(Project("p", "P", "#039BE5", toggl = TogglConfig(2, "W", TogglConfig.WORKSPACE))), emptyMap())
        assertEquals(9L, shown.single().togglTaskId)
    }

    @Test
    fun `parseTask skips inactive tasks`() {
        fun task(json: String) = Toggl.parseTask(kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject)
        assertEquals(TogglTask(4, "T"), task("""{"id":4,"name":"T","active":true}"""))
        assertNull(task("""{"id":4,"name":"T","active":false}"""))
    }

    @Test
    fun startBillableTakesTheChoiceElseTheProjectDefault() {
        val projects = listOf(TogglProject(1, "A", billable = true), TogglProject(2, "B", billable = false))
        assertEquals(false, Toggl.startBillable(false, 1, projects))
        assertEquals(true, Toggl.startBillable(true, 2, projects))
        assertEquals(true, Toggl.startBillable(null, 1, projects))
        assertEquals(false, Toggl.startBillable(null, 2, projects))
        assertNull(Toggl.startBillable(null, 9, projects))
        assertNull(Toggl.startBillable(null, null, projects))
    }

    @Test
    fun `the timer bar shows Planner's own timer, else a running Toggl timer`() {
        val own = TimeEntry("abc", "p", "n", 1000, running = true)
        val toggl = TimeEntry("toggl:1", "p", "a", 1000, running = true, readOnly = true, togglAcct = "0")
        val stopped = TimeEntry("toggl:2", "p", "b", 1000, end = 2000, readOnly = true, togglAcct = "0")
        assertEquals(own, Toggl.barTimer(own, listOf(toggl)))
        assertEquals(toggl, Toggl.barTimer(null, listOf(stopped, toggl)))
        assertNull(Toggl.barTimer(null, listOf(stopped, TimeEntry("xyz", "p", "c", 1000, running = true))))
    }

    @Test
    fun `an entry of Toggl's list is recognized as what a lost try made (audit 2026-12-23, round 8)`() {
        val start = 1_764_752_400_400
        val made = TogglRawEntry(1, 7, 42, "Mail", 1_764_752_400_000, null, true)
        val body = Toggl.startBody(7, "Mail", 42, start)
        assertTrue(Toggl.isMadeFrom(body, made))
        for (other in listOf(made.copy(description = "x"), made.copy(projectId = null), made.copy(workspaceId = 8), made.copy(start = start + 60_000), made.copy(end = start + 60_000))) assertFalse(Toggl.isMadeFrom(body, other))
        assertTrue(Toggl.isMadeFrom(Toggl.startBody(7, "", null, start, stop = start + 60_000), made.copy(projectId = null, description = "", end = start + 60_000)))
    }
}
