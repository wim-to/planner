package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.FakeTokenServer
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.ServerToken
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.TogglMe

class TogglClientTest {
    private val store = MemoryTokenStore().apply {
        save(Service.GOOGLE, StoredAccount("g", "gr", null))
        save(Service.TOGGL, StoredAccount("key1", null, null, "wim@x.nl", server = true))
    }

    private fun client(http: HttpTransport, server: FakeTokenServer? = null): TogglClient {
        val accounts = Accounts(store, FakeAuthApi(), server)
        return TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL, authHeader = TogglClient::authHeader, refusedCodes = setOf(401, 403)))
    }

    @Test
    fun `calls are GET with the token as basic auth`() = runBlocking {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, """[{"id":3,"name":"Werk"}]""") }
        val list = client(http).workspaces()
        assertEquals(1, list.size)
        // base64("key1:api_token")
        assertEquals("GET https://api.track.toggl.com/api/v9/me/workspaces Basic a2V5MTphcGlfdG9rZW4=", http.requests.single())
    }

    @Test
    fun `projects are read page by page until a page is short`() = runBlocking {
        val full = (1..200).joinToString(",", "[", "]") { """{"id":$it,"name":"P$it","client_id":${if (it % 2 == 0) it else "null"}}""" }
        val http = FakeHttp { _, url, _, _ ->
            when {
                url.endsWith("page=1") -> HttpResponse(200, full)
                url.endsWith("page=2") -> HttpResponse(200, """[{"id":500,"name":"Last"}]""")
                else -> HttpResponse(500, "")
            }
        }
        val projects = client(http).projects(7)
        assertEquals(201, projects.size)
        assertEquals(2L, projects[1].clientId)
        assertEquals(null, projects[0].clientId)
        assertEquals(listOf("per_page=200&page=1", "per_page=200&page=2"), http.requests.map { it.substringAfter("projects?").substringBefore(' ') })
    }

    @Test
    fun `tasks of a project are read and the inactive ones left out`() = runBlocking {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, """[{"id":1,"name":"A","active":true},{"id":2,"name":"B","active":false}]""") }
        val tasks = client(http).tasks(7, 42)
        assertEquals(listOf(1L), tasks.map { it.id })
        assertTrue(http.requests.single().startsWith("GET https://api.track.toggl.com/api/v9/workspaces/7/projects/42/tasks "))
    }

    @Test
    fun `projects stop after ten pages`() = runBlocking {
        val full = (1..200).joinToString(",", "[", "]") { """{"id":$it,"name":"P"}""" }
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, full) }
        client(http).projects(7)
        assertEquals(10, http.requests.size)
    }

    @Test
    fun `time entries are asked for the range in one call`() = runBlocking {
        val http = FakeHttp { _, _, _, _ ->
            HttpResponse(200, """[{"id":1,"workspace_id":2,"project_id":3,"description":"x","start":"2026-11-29T10:00:00+00:00","stop":"2026-11-29T11:00:00+00:00","duration":3600},{"bad":true}]""")
        }
        val entries = client(http).timeEntries(0, 86_400_000)
        assertEquals(1, entries.size)
        assertEquals(
            "GET https://api.track.toggl.com/api/v9/me/time_entries?start_date=1970-01-01T00%3A00%3A00Z&end_date=1970-01-02T00%3A00%3A00Z Basic a2V5MTphcGlfdG9rZW4=",
            http.requests.single(),
        )
    }

    @Test
    fun `a key is checked with GET me before it is kept`() = runBlocking {
        val http = FakeHttp { _, _, h, _ ->
            if (h["Authorization"] == TogglClient.authHeader("good").second) HttpResponse(200, """{"id":1,"email":"wim@x.nl","default_workspace_id":4}""") else HttpResponse(403, "Incorrect username and/or password")
        }
        val c = client(http)
        assertEquals(TogglMe("wim@x.nl", 4, 1), c.verify("good"))
        try {
            c.verify("bad")
            fail("should be refused")
        } catch (e: ApiException) {
            assertEquals(403, e.code)
            assertFalse(e.rateLimited)
        }
    }

    @Test
    fun `402 and 429 are rate limited`() = runBlocking {
        for (code in listOf(402, 429)) {
            val http = FakeHttp { _, _, _, _ -> HttpResponse(code, "") }
            try {
                client(http).timeEntries(0, 1)
                fail("should fail")
            } catch (e: ApiException) {
                assertTrue(e.rateLimited)
            }
        }
        assertFalse(ApiException(Service.NOTION, 429, "x").rateLimited)
    }

    @Test
    fun `a refused key only fetches the server's tokens again and retries with a newer one`() = runBlocking {
        val server = FakeTokenServer()
        server.put(Service.TOGGL, ServerToken("key2", null, "wim@x.nl"))
        val http = FakeHttp { _, _, h, _ ->
            if (h["Authorization"] == TogglClient.authHeader("key2").second) HttpResponse(200, "[]") else HttpResponse(403, "")
        }
        client(http, server).workspaces()
        assertEquals(2, http.requests.size)
        assertTrue(http.requests[1].endsWith(TogglClient.authHeader("key2").second))
        // Only GET /tokens, no renewal call: Toggl never renews.
        assertTrue(server.calls.none { it.startsWith("refresh") })
    }

    @Test
    fun `a refused key with nothing newer on the server fails and keeps the sign-in`() = runBlocking {
        val server = FakeTokenServer()
        server.put(Service.TOGGL, ServerToken("key1", null, "wim@x.nl"))
        val http = FakeHttp { _, _, _, _ -> HttpResponse(403, "") }
        try {
            client(http, server).workspaces()
            fail("should fail")
        } catch (e: ApiException) {
            assertEquals(403, e.code)
        }
        assertEquals(1, http.requests.size)
    }
}
