package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount

class PushClientTest {
    @Test
    fun `registers and unregisters with the Google token`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val bodies = mutableListOf<String?>()
        val http = FakeHttp { _, _, _, body ->
            bodies += body
            HttpResponse(200, """{"registered":true}""")
        }
        val client = PushClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE))
        client.register("push-1")
        client.unregister("push-1")
        assertEquals(
            listOf("PUT https://planner.wim.to/push/devices Bearer g", "DELETE https://planner.wim.to/push/devices Bearer g"),
            http.requests,
        )
        assertEquals(listOf("""{"token":"push-1"}""", """{"token":"push-1"}"""), bodies)
    }

    @Test(expected = ApiException::class)
    fun `a refused registration is an error`(): Unit = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val http = FakeHttp { _, _, _, _ -> HttpResponse(400, """{"error":"invalid_token"}""") }
        PushClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE)).register("bad")
    }
}
