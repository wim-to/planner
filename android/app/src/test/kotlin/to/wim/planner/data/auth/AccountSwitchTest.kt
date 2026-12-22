package to.wim.planner.data.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.HttpResponse
import to.wim.planner.data.api.HttpTransport
import to.wim.planner.data.api.ServiceCaller

/** Another person signs in while something of the one before is still under way. */
class AccountSwitchTest {
    private var now = 1_000_000L
    private val store = MemoryTokenStore().apply {
        save(Service.GOOGLE, StoredAccount("ga", "gra", null, "a@x.nl"))
        save(Service.NOTION, StoredAccount("notion-a", null, null, "A", server = true))
    }
    private val api = FakeAuthApi()

    /** Account B, whose Google token is "gb", on the server with its own Notion "0". */
    private val serverB = FakeTokenServer().apply { put(Service.NOTION, ServerToken("notion-b", null, "B")) }

    private suspend fun switchToB(accounts: Accounts) {
        accounts.disconnect(Service.GOOGLE)
        api.exchangeResult = AuthResult.Success(Tokens("gb", "grb", null, "b@x.nl"))
        accounts.completeNativeSignIn("code")
    }

    @Test
    fun `a disconnect that fails after a switch does not disconnect the next account`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val srv = object : TokenServer by serverB {
            override suspend fun delete(google: String, service: Service, acct: String): ServerResult<Unit> {
                if (google == "ga") {
                    gate.await()
                    return ServerResult.Failed("timeout")
                }
                return serverB.delete(google, service, acct)
            }
        }
        val accounts = Accounts(store, api, srv) { now }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { accounts.disconnect(Service.NOTION) }
        switchToB(accounts)
        accounts.syncServer()
        gate.complete(Unit)
        job.join()
        accounts.syncServer()
        assertNotNull("B's Notion is gone from the server: ${serverB.calls}", serverB.entries[Service.NOTION to "0"])
    }

    @Test
    fun `a disconnect refused after a switch is not repeated as the next account`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val srv = object : TokenServer by serverB {
            override suspend fun delete(google: String, service: Service, acct: String): ServerResult<Unit> {
                if (google == "ga") {
                    gate.await()
                    return ServerResult.Unauthorized
                }
                return serverB.delete(google, service, acct)
            }
        }
        val accounts = Accounts(store, api, srv) { now }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { accounts.disconnect(Service.NOTION) }
        switchToB(accounts)
        gate.complete(Unit)
        job.join()
        assertNotNull("B's Notion is gone from the server: ${serverB.calls}", serverB.entries[Service.NOTION to "0"])
    }

    @Test
    fun `a renewal answered after a switch is not kept for the next account`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val srv = object : TokenServer by serverB {
            override suspend fun refresh(google: String, service: Service, acct: String, failedToken: String?): ServerResult<ServerToken> {
                gate.await()
                return ServerResult.Ok(ServerToken("notion-a2", null, "A"))
            }
        }
        val accounts = Accounts(store, api, srv) { now }
        val job = async(start = CoroutineStart.UNDISPATCHED) { accounts.refresh(Service.NOTION, "notion-a") }
        switchToB(accounts)
        accounts.syncServer()
        assertEquals("notion-b", store.load(Service.NOTION, "0")!!.accessToken)
        gate.complete(Unit)
        job.await()
        assertEquals("notion-b", store.load(Service.NOTION, "0")!!.accessToken)
    }

    @Test
    fun `a write refused after a switch is not sent again as the next account`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val http = object : HttpTransport {
            override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
                sent += headers["Authorization"]!!
                if (headers["Authorization"] == "Bearer ga") {
                    gate.await()
                    return HttpResponse(401, "{}")
                }
                return HttpResponse(200, "{}")
            }
        }
        val accounts = Accounts(store, api, serverB) { now }
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            runCatching { ServiceCaller(http, accounts, Service.GOOGLE).call("POST", "https://x/events", JsonObject(emptyMap())) }
        }
        switchToB(accounts)
        gate.complete(Unit)
        job.join()
        assertEquals(listOf("Bearer ga"), sent)
    }

    @Test
    fun `a write that waits for a renewal is not sent as the next account`() = runBlocking {
        store.save(Service.GOOGLE, StoredAccount("ga", "gra", now, "a@x.nl"))
        val gate = CompletableDeferred<Unit>()
        val slow = object : AuthApi by api {
            override suspend fun refresh(service: Service, refreshToken: String): AuthResult {
                    gate.await()
                    return AuthResult.Failed("timeout")
                }
        }
        val sent = mutableListOf<String>()
        val http = object : HttpTransport {
            override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
                sent += "$method ${headers["Authorization"]}"
                return HttpResponse(200, "{}")
            }
        }
        val accounts = Accounts(store, slow, serverB) { now }
        val caller = ServiceCaller(http, accounts, Service.GOOGLE)
        // The app's load renews the token; the write waits for that same renewal.
        val load = launch(start = CoroutineStart.UNDISPATCHED) { runCatching { caller.call("GET", "https://x/list") } }
        val write = launch(start = CoroutineStart.UNDISPATCHED) { runCatching { caller.call("POST", "https://x/events", JsonObject(emptyMap())) } }
        switchToB(accounts)
        gate.complete(Unit)
        load.join()
        write.join()
        assertTrue("sent: $sent", sent.isEmpty())
    }
}
