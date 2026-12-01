package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.auth.NewAccount
import to.wim.planner.data.auth.ServerResult
import to.wim.planner.data.auth.ServerToken
import to.wim.planner.data.auth.ServerTokens
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.auth.Tokens
import to.wim.planner.data.model.PlannerJson

class TokensClientTest {
    @Test
    fun `the list holds every account per service and the expired ones`() = runBlocking {
        val http = FakeHttp { _, _, _, _ ->
            HttpResponse(
                200,
                """{"accounts":{
                    "google":[{"acct":"a0123456789","access_token":"g2","expires_at":9000,"workspace_name":"extra@x.nl"}],
                    "notion":[{"acct":"0","access_token":"n1","expires_at":5000,"workspace_name":"Werk"},{"acct":"abcdefghij0","access_token":"n2","expires_at":null},{"acct":"bad","access_token":"x"}],
                    "clickup":[],"toggl":[{"acct":"0","access_token":"tk","expires_at":null,"workspace_name":"wim@x.nl"}]},
                   "expiredAccounts":[{"service":"clickup","acct":"0"},{"service":"nope","acct":"0"}]}""",
            )
        }
        val r = TokensClient(http).list("g")
        val expected = ServerTokens(
            mapOf(
                Service.GOOGLE to listOf(ServerToken("g2", 9000, "extra@x.nl", "a0123456789")),
                Service.NOTION to listOf(ServerToken("n1", 5000, "Werk", "0"), ServerToken("n2", null, null, "abcdefghij0")),
                Service.CLICKUP to emptyList(),
                Service.TOGGL to listOf(ServerToken("tk", null, "wim@x.nl", "0")),
            ),
            setOf(Service.CLICKUP to "0"),
        )
        assertEquals(ServerResult.Ok(expected), r)
        assertEquals("GET https://planner.wim.to/tokens Bearer g", http.requests.single())
    }

    @Test
    fun `adding posts the token answer with the account key and reads the new id`() = runBlocking {
        var sent: String? = null
        val http = FakeHttp { method, url, _, body ->
            assertEquals("POST", method)
            assertEquals("https://planner.wim.to/tokens/toggl", url)
            sent = body
            HttpResponse(200, """{"acct":"a0123456789","access_token":"tk","expires_at":null,"workspace_name":"wim@x.nl"}""")
        }
        val r = TokensClient(http).add("g", Service.TOGGL, NewAccount(Tokens("tk", null, null), "42", "wim@x.nl"), 0)
        assertEquals(ServerResult.Ok(ServerToken("tk", null, "wim@x.nl", "a0123456789")), r)
        val o = PlannerJson.parseToJsonElement(sent!!).jsonObject
        assertEquals("\"42\"", o["account_key"].toString())
        assertEquals("\"wim@x.nl\"", o["workspace_name"].toString())
        assertEquals("null", o["refresh_token"].toString())

        val notion = TokensClient.addBody(NewAccount(Tokens("n", "nr", 61_000, "Werk", workspaceId = "w1", botId = "b1"), null, "Werk"), 1000)
        assertEquals("\"w1\"", notion["workspace_id"].toString())
        assertEquals("\"b1\"", notion["bot_id"].toString())
        assertEquals("60", notion["expires_in"].toString())
    }

    @Test
    fun `a refused add is a conflict with the server's reason`() = runBlocking {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(409, """{"error":"main_account"}""") }
        val r = TokensClient(http).add("g", Service.GOOGLE, NewAccount(Tokens("g2", "r", null)), 0)
        assertEquals(ServerResult.Conflict("main_account"), r)
    }

    @Test
    fun `an upload sends the token answer's shape to the account's path`() = runBlocking {
        var sent: String? = null
        val http = FakeHttp { method, url, _, body ->
            assertEquals("PUT", method)
            assertEquals("https://planner.wim.to/tokens/notion/0", url)
            sent = body
            HttpResponse(200, """{"access_token":"n1","expires_at":61000}""")
        }
        val r = TokensClient(http).upload("g", Service.NOTION, "0", StoredAccount("n1", "nr", 61_000, "Werk"), 1000)
        assertEquals(ServerResult.Ok(ServerToken("n1", 61_000)), r)
        val o = PlannerJson.parseToJsonElement(sent!!).jsonObject
        assertEquals("nr", o["refresh_token"].toString().trim('"'))
        assertEquals("60", o["expires_in"].toString())
        assertEquals("\"Werk\"", o["workspace_name"].toString())
        // The ClickUp label is a user name, not a workspace.
        val cu = TokensClient.uploadBody(Service.CLICKUP, StoredAccount("cu", null, null, "Wim"), 0)
        assertEquals("null", cu["workspace_name"].toString())
        assertEquals("null", cu["expires_in"].toString())
        val toggl = TokensClient.uploadBody(Service.TOGGL, StoredAccount("tk", null, null, "wim@x.nl"), 0)
        assertEquals("\"wim@x.nl\"", toggl["workspace_name"].toString())
    }

    @Test
    fun `status codes map to results and calls go to the account's path`() = runBlocking {
        val codes = ArrayDeque(listOf(401, 410, 502, 200))
        val http = FakeHttp { _, _, _, _ -> HttpResponse(codes.removeFirst(), "{}") }
        val client = TokensClient(http)
        assertEquals(ServerResult.Unauthorized, client.refresh("g", Service.NOTION, "0", "n1"))
        assertEquals(ServerResult.Gone, client.refresh("g", Service.GOOGLE, "a0123456789", "g2"))
        assertTrue(client.delete("g", Service.CLICKUP, "0") is ServerResult.Failed)
        assertEquals(ServerResult.Ok(Unit), client.delete("g", Service.TOGGL, "a0123456789"))
        assertTrue(http.requests[0].startsWith("POST https://planner.wim.to/tokens/notion/0/refresh"))
        assertTrue(http.requests[1].startsWith("POST https://planner.wim.to/tokens/google/a0123456789/refresh"))
        assertTrue(http.requests[2].startsWith("DELETE https://planner.wim.to/tokens/clickup/0"))
        assertTrue(http.requests[3].startsWith("DELETE https://planner.wim.to/tokens/toggl/a0123456789"))
        val offline = TokensClient(object : HttpTransport {
            override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse =
                throw java.io.IOException("offline")
        })
        assertTrue(offline.list("g") is ServerResult.Failed)
    }
}
