package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.auth.ServerResult
import to.wim.planner.data.auth.ServerToken
import to.wim.planner.data.auth.ServerTokens
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.PlannerJson

class TokensClientTest {
    @Test
    fun `the list is read with the Google token and never needs a refresh token`() = runBlocking {
        val http = FakeHttp { _, _, _, _ ->
            HttpResponse(200, """{"notion":{"access_token":"n1","expires_at":5000,"workspace_name":"Werk","workspace_id":"w"},"clickup":null,"expired":["clickup"]}""")
        }
        val r = TokensClient(http).list("g")
        assertEquals(ServerResult.Ok(ServerTokens(mapOf(Service.NOTION to ServerToken("n1", 5000, "Werk")), setOf(Service.CLICKUP))), r)
        assertEquals("GET https://planner.wim.to/tokens Bearer g", http.requests.single())
    }

    @Test
    fun `an upload sends the token answer's shape`() = runBlocking {
        var sent: String? = null
        val http = FakeHttp { method, url, _, body ->
            assertEquals("PUT", method)
            assertEquals("https://planner.wim.to/tokens/notion", url)
            sent = body
            HttpResponse(200, """{"access_token":"n1","expires_at":61000}""")
        }
        val r = TokensClient(http).upload("g", Service.NOTION, StoredAccount("n1", "nr", 61_000, "Werk"), 1000)
        assertEquals(ServerResult.Ok(ServerToken("n1", 61_000)), r)
        val o = PlannerJson.parseToJsonElement(sent!!).jsonObject
        assertEquals("nr", o["refresh_token"].toString().trim('"'))
        assertEquals("60", o["expires_in"].toString())
        assertEquals("\"Werk\"", o["workspace_name"].toString())
        // The ClickUp label is a user name, not a workspace.
        val cu = TokensClient.uploadBody(Service.CLICKUP, StoredAccount("cu", null, null, "Wim"), 0)
        assertEquals("null", cu["workspace_name"].toString())
        assertEquals("null", cu["expires_in"].toString())
    }

    @Test
    fun `status codes map to results`() = runBlocking {
        val codes = ArrayDeque(listOf(401, 410, 502))
        val http = FakeHttp { _, _, _, _ -> HttpResponse(codes.removeFirst(), "{}") }
        val client = TokensClient(http)
        assertEquals(ServerResult.Unauthorized, client.refresh("g", Service.NOTION, "n1"))
        assertEquals(ServerResult.Gone, client.refresh("g", Service.NOTION, "n1"))
        assertTrue(client.delete("g", Service.CLICKUP) is ServerResult.Failed)
        assertTrue(http.requests[0].startsWith("POST https://planner.wim.to/tokens/notion/refresh"))
        assertTrue(http.requests[2].startsWith("DELETE https://planner.wim.to/tokens/clickup"))
        val offline = TokensClient(object : HttpTransport {
            override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse =
                throw java.io.IOException("offline")
        })
        assertTrue(offline.list("g") is ServerResult.Failed)
    }
}
