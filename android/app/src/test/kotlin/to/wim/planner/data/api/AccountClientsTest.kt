package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.Identity
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglEdit

class AccountClientsTest {
    private val store = MemoryTokenStore().apply {
        save(Service.GOOGLE, StoredAccount("g", "gr", null))
        save(Service.TOGGL, StoredAccount("key1", null, null))
        save(Service.TOGGL, "a0123456789", StoredAccount("key2", null, null))
        save(Service.NOTION, StoredAccount("n1", null, null))
        save(Service.NOTION, "a0123456789", StoredAccount("n2", null, null))
    }
    private val accounts = Accounts(store, FakeAuthApi())

    private fun toggl(http: HttpTransport) =
        TogglClient(http, ServiceCaller(http, accounts, Service.TOGGL, authHeader = TogglClient::authHeader, refusedCodes = setOf(401, 403)))

    @Test
    fun `each client call uses the token of its account`() = runBlocking {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, "[]") }
        toggl(http).account("a0123456789").workspaces()
        toggl(http).account(null).workspaces()
        assertTrue(http.requests[0].endsWith(TogglClient.authHeader("key2").second))
        assertTrue(http.requests[1].endsWith(TogglClient.authHeader("key1").second))
        val notion = NotionClient(ServiceCaller(http, accounts, Service.NOTION))
        runCatching { notion.account("a0123456789").users() }
        assertTrue(http.requests.last().endsWith("Bearer n2"))
    }

    @Test
    fun `a Toggl edit is a PUT on the entry and its answer is read with the account`() = runBlocking {
        var sent: String? = null
        val http = FakeHttp { method, url, _, body ->
            assertEquals("PUT", method)
            assertEquals("https://api.track.toggl.com/api/v9/workspaces/5/time_entries/7", url)
            sent = body
            HttpResponse(200, """{"id":7,"workspace_id":5,"project_id":null,"description":"x","start":"2025-11-29T08:00:00Z","stop":"2025-11-29T09:00:00Z","duration":3600}""")
        }
        val e = toggl(http).account("a0123456789").updateEntry(5, 7, Toggl.editBody(TogglEdit("x", null, 1_764_403_200_000, 1_764_406_800_000), false), "a0123456789")
        assertEquals("a0123456789", e.acct)
        assertEquals(1_764_406_800_000, e.end)
        assertEquals("3600", PlannerJson.parseToJsonElement(sent!!).jsonObject["duration"].toString())
        val del = FakeHttp { method, url, _, _ ->
            assertEquals("DELETE", method)
            assertEquals("https://api.track.toggl.com/api/v9/workspaces/5/time_entries/7", url)
            HttpResponse(200, "")
        }
        toggl(del).deleteEntry(5, 7)
        assertEquals(1, del.requests.size)
    }

    @Test
    fun `a ClickUp sign-in is identified by its user id and e-mail`() = runBlocking {
        val http = FakeHttp { _, url, h, _ ->
            assertEquals("https://api.clickup.com/api/v2/user", url)
            assertEquals("cu", h["Authorization"])
            HttpResponse(200, """{"user":{"id":42,"username":"Wim","email":"wim@x.nl","timezone":"Europe/Brussels"}}""")
        }
        assertEquals(Identity("42", "wim@x.nl"), ClickUpIdentity(http).identify(Service.CLICKUP, "cu"))
        assertNull(ClickUpIdentity(http).identify(Service.NOTION, "n"))
        try {
            ClickUpIdentity(FakeHttp { _, _, _, _ -> HttpResponse(401, "") }).identify(Service.CLICKUP, "bad")
            fail("should fail")
        } catch (e: ApiException) {
            assertEquals(401, e.code)
        }
    }
}
