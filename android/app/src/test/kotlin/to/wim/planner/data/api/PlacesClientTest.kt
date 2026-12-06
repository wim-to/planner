package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.s

class PlacesClientTest {
    @Test
    fun `posts to the server with the Google token and answers errors as a status`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val answers = mutableListOf(
            HttpResponse(200, """{"suggestions":[]}"""),
            HttpResponse(503, """{"error":"not_configured"}"""),
        )
        val http = FakeHttp { _, _, _, _ -> answers.removeAt(0) }
        val c = PlacesClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE))
        assertEquals(200, c.post("autocomplete", jsonOf("input" to "café", "session" to "s1")).first)
        val (status, body) = c.post("pick", jsonOf("id" to "p1", "session" to "s1"))
        assertEquals(503, status)
        assertEquals("not_configured", body.s("error"))
        assertEquals(
            listOf("POST https://planner.wim.to/places/autocomplete Bearer g", "POST https://planner.wim.to/places/pick Bearer g"),
            http.requests,
        )
    }
}
