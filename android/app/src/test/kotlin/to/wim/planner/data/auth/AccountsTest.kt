package to.wim.planner.data.auth

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTokenStore : TokenStore {
    val accounts = HashMap<Service, StoredAccount>()
    val verifiers = HashMap<Service, String>()

    override fun load(service: Service) = accounts[service]

    override fun save(service: Service, account: StoredAccount?) {
        if (account == null) accounts.remove(service) else accounts[service] = account
    }

    override fun loadVerifier(service: Service) = verifiers[service]

    override fun saveVerifier(service: Service, verifier: String?) {
        if (verifier == null) verifiers.remove(service) else verifiers[service] = verifier
    }

    val unlinks = HashSet<Service>()

    override fun loadUnlink(service: Service) = service in unlinks

    override fun saveUnlink(service: Service, pending: Boolean) {
        if (pending) unlinks += service else unlinks -= service
    }
}

/** The Planner server's /tokens, in memory. [offline] makes every call fail. */
class FakeTokenServer : TokenServer {
    val entries = HashMap<Service, ServerToken>()
    var expired = emptySet<Service>()
    var refreshResult: ServerResult<ServerToken> = ServerResult.Gone
    var offline = false
    val calls = mutableListOf<String>()
    val uploads = mutableListOf<StoredAccount>()

    private fun <T> answer(call: String, google: String, result: () -> ServerResult<T>): ServerResult<T> {
        calls += "$call $google"
        return if (offline) ServerResult.Failed("offline") else result()
    }

    override suspend fun list(google: String) = answer("list", google) { ServerResult.Ok(ServerTokens(entries.toMap(), expired)) }

    override suspend fun upload(google: String, service: Service, account: StoredAccount, now: Long) = answer("upload ${service.id}", google) {
        uploads += account
        val t = ServerToken(account.accessToken, account.expiresAt, account.label)
        entries[service] = t
        ServerResult.Ok(t)
    }

    override suspend fun refresh(google: String, service: Service, failedToken: String?) = answer("refresh ${service.id}", google) { refreshResult }

    override suspend fun delete(google: String, service: Service) = answer("delete ${service.id}", google) {
        entries.remove(service)
        ServerResult.Ok(Unit)
    }
}

class ServerAccountsTest {
    private var now = 1_000_000L
    private val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "gr", null)) }
    private val api = FakeAuthApi()
    private val server = FakeTokenServer()
    private val accounts = Accounts(store, api, server) { now }

    @Test
    fun `a new phone takes the Notion and ClickUp sign-ins from the server`() = runBlocking {
        server.entries[Service.NOTION] = ServerToken("n1", null, "Werk")
        server.entries[Service.CLICKUP] = ServerToken("cu", null)
        assertTrue(accounts.syncServer())
        assertEquals(AccountState(AccountStatus.CONNECTED, "Werk"), accounts.state(Service.NOTION))
        assertEquals("n1", accounts.token(Service.NOTION))
        assertEquals("cu", accounts.token(Service.CLICKUP))
        assertNull("no refresh token on the phone", store.load(Service.NOTION)!!.refreshToken)
        assertEquals("list g", server.calls.single())
    }

    @Test
    fun `a sign-in is handed to the server and needs Google first`() = runBlocking {
        accounts.beginSignIn(Service.NOTION, "android")
        accounts.completeSignIn("notion", "c1", "s1", null)
        assertEquals("r1", server.uploads.single().refreshToken)
        assertEquals(true, store.load(Service.NOTION)!!.server)
        assertNull(store.load(Service.NOTION)!!.refreshToken)

        store.save(Service.GOOGLE, null)
        val noGoogle = Accounts(store, api, server) { now }
        noGoogle.beginSignIn(Service.CLICKUP, "android")
        noGoogle.completeSignIn("clickup", "c2", "s2", null)
        assertTrue(api.calls.none { it.startsWith("exchange clickup") })
        assertEquals(AccountStatus.DISCONNECTED, noGoogle.state(Service.CLICKUP).status)
    }

    @Test
    fun `an older sign-in on this phone is uploaded once with its refresh token`() = runBlocking {
        store.save(Service.NOTION, StoredAccount("old", "nr", now + 60_000, "Werk"))
        accounts.syncServer()
        accounts.syncServer()
        assertEquals(1, server.calls.count { it.startsWith("upload") })
        assertEquals("nr", server.uploads.single().refreshToken)
        assertNull(store.load(Service.NOTION)!!.refreshToken)
    }

    @Test
    fun `disconnecting deletes on the server, later if it is unreachable, and other phones drop it`() = runBlocking {
        server.entries[Service.CLICKUP] = ServerToken("cu", null)
        accounts.syncServer()
        server.offline = true
        accounts.disconnect(Service.CLICKUP)
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.CLICKUP).status)
        server.offline = false
        accounts.syncServer()
        assertTrue(server.calls.contains("delete clickup g"))
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.CLICKUP).status)

        // Disconnected elsewhere: dropped here and never uploaded back.
        server.entries[Service.NOTION] = ServerToken("n1", null)
        accounts.syncServer()
        server.entries.remove(Service.NOTION)
        accounts.syncServer()
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.NOTION).status)
        assertTrue(server.calls.none { it.startsWith("upload") })
    }

    @Test
    fun `a Notion 401 is renewed by the server and gone means sign in again`() = runBlocking {
        server.entries[Service.NOTION] = ServerToken("n1", null)
        accounts.syncServer()
        server.refreshResult = ServerResult.Ok(ServerToken("n2", null))
        assertEquals("n2", accounts.refresh(Service.NOTION, "n1"))
        server.refreshResult = ServerResult.Gone
        assertNull(accounts.refresh(Service.NOTION, "n2"))
        assertEquals(AccountStatus.EXPIRED, accounts.state(Service.NOTION).status)
        assertTrue(api.calls.none { it.startsWith("refresh notion") })
    }

    @Test
    fun `a Notion token close to expiry is fetched again from the server`() = runBlocking {
        server.entries[Service.NOTION] = ServerToken("n1", now + 60_000)
        accounts.syncServer()
        server.entries[Service.NOTION] = ServerToken("n2", now + 3_600_000)
        assertEquals("n2", accounts.token(Service.NOTION))
    }

    @Test
    fun `the server reporting an expired sign-in marks it expired here`() = runBlocking {
        store.save(Service.NOTION, StoredAccount("n1", null, null, server = true))
        server.expired = setOf(Service.NOTION)
        accounts.syncServer()
        assertEquals(AccountStatus.EXPIRED, Accounts(store, api, server) { now }.state(Service.NOTION).status)
    }

    @Test
    fun `ClickUp is never renewed and a 401 only picks up a newer token`() = runBlocking {
        server.entries[Service.CLICKUP] = ServerToken("cu1", null)
        accounts.syncServer()
        assertNull(accounts.refresh(Service.CLICKUP, "cu1"))
        assertEquals(AccountStatus.CONNECTED, accounts.state(Service.CLICKUP).status)
        server.entries[Service.CLICKUP] = ServerToken("cu2", null)
        assertEquals("cu2", accounts.refresh(Service.CLICKUP, "cu1"))
        assertTrue(server.calls.none { it.startsWith("refresh") })
    }

    @Test
    fun `signing out of Google drops the server's sign-ins here only`() = runBlocking {
        server.entries[Service.NOTION] = ServerToken("n1", null)
        accounts.syncServer()
        accounts.disconnect(Service.GOOGLE)
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.NOTION).status)
        assertTrue(server.calls.none { it.startsWith("delete") })
        assertTrue(server.entries.containsKey(Service.NOTION))
    }

    @Test
    fun `an API key is kept by the server and used on another phone`() = runBlocking {
        accounts.connectKey(Service.TOGGL, "tk", "wim@x.nl")
        assertEquals("tk", server.uploads.single().accessToken)
        assertEquals("wim@x.nl", server.uploads.single().label)
        assertEquals(true, store.load(Service.TOGGL)!!.server)
        assertEquals(AccountState(AccountStatus.CONNECTED, "wim@x.nl"), accounts.state(Service.TOGGL))

        val other = Accounts(MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "gr", null)) }, FakeAuthApi(), server) { now }
        other.syncServer()
        assertEquals("tk", other.token(Service.TOGGL))
    }

    @Test
    fun `an API key stays on the phone when the server is unreachable and is uploaded later`() = runBlocking {
        server.offline = true
        accounts.connectKey(Service.TOGGL, "tk", "wim@x.nl")
        assertEquals(AccountStatus.CONNECTED, accounts.state(Service.TOGGL).status)
        assertEquals(false, store.load(Service.TOGGL)!!.server)
        server.offline = false
        accounts.syncServer()
        assertEquals("tk", server.uploads.last().accessToken)
        assertEquals(true, store.load(Service.TOGGL)!!.server)
    }

    @Test
    fun `Toggl is disconnected on the server and never renewed`() = runBlocking {
        accounts.connectKey(Service.TOGGL, "tk", "wim@x.nl")
        // Nothing newer on the server: the key stays, no renewal call.
        assertNull(accounts.refresh(Service.TOGGL, "tk"))
        assertEquals(AccountStatus.CONNECTED, accounts.state(Service.TOGGL).status)
        assertTrue(server.calls.none { it.startsWith("refresh") })
        // Connected again with a new key on another phone.
        server.entries[Service.TOGGL] = ServerToken("tk2", null, "wim@x.nl")
        assertEquals("tk2", accounts.refresh(Service.TOGGL, "tk"))
        accounts.disconnect(Service.TOGGL)
        assertTrue(server.calls.contains("delete toggl g"))
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.TOGGL).status)
    }
}

class FakeAuthApi : AuthApi {
    var exchangeResult: AuthResult = AuthResult.Success(Tokens("new", "r1", 10_000_000, "Werk"))
    var refreshResult: AuthResult = AuthResult.Success(Tokens("renewed", null, 20_000_000))
    val calls = mutableListOf<String>()

    override suspend fun exchange(service: Service, code: String, state: String, verifier: String): AuthResult {
        calls += "exchange ${service.id} $code $state $verifier"
        return exchangeResult
    }

    override suspend fun refresh(service: Service, refreshToken: String): AuthResult {
        calls += "refresh ${service.id} $refreshToken"
        return refreshResult
    }
}

class AccountsTest {
    private var now = 1_000_000L
    private val store = MemoryTokenStore()
    private val api = FakeAuthApi()
    private val accounts = Accounts(store, api) { now }

    @Test
    fun `pkce challenge is the base64url sha256 of the verifier`() {
        // RFC 7636 appendix B
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challengeFor("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        val p = Pkce.create()
        assertEquals(43, p.verifier.length)
        assertEquals(p.challenge, Pkce.challengeFor(p.verifier))
    }

    @Test
    fun `start url names service, platform and challenge`() {
        assertEquals(
            "https://planner.wim.to/auth/clickup/start?platform=android-debug&challenge=abc",
            AuthServer.startUrl(Service.CLICKUP, AuthServer.platform("to.wim.planner.debug"), "abc"),
        )
        assertEquals("android", AuthServer.platform("to.wim.planner"))
    }

    @Test
    fun `sign-in exchanges the code with the stored verifier`() = runBlocking {
        accounts.beginSignIn(Service.NOTION, "android")
        val verifier = store.verifiers[Service.NOTION]!!
        accounts.completeSignIn("notion", "c1", "s1", null)
        assertEquals(listOf("exchange notion c1 s1 $verifier"), api.calls)
        assertEquals(AccountState(AccountStatus.CONNECTED, "Werk"), accounts.state(Service.NOTION))
        assertNull(store.verifiers[Service.NOTION])
    }

    @Test
    fun `a callback without a pending sign-in or cancelled is ignored`() = runBlocking {
        accounts.completeSignIn("google", "c", "s", null)
        accounts.beginSignIn(Service.GOOGLE, "android")
        accounts.completeSignIn("google", null, null, "access_denied")
        assertTrue(api.calls.isEmpty())
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.GOOGLE).status)
    }

    @Test
    fun `google is renewed five minutes before it expires`() = runBlocking {
        store.save(Service.GOOGLE, StoredAccount("old", "r", now + 4 * 60_000))
        assertEquals("renewed", accounts.token(Service.GOOGLE))
        assertEquals("r", store.load(Service.GOOGLE)!!.refreshToken) // kept when the answer has none
        store.save(Service.GOOGLE, StoredAccount("fresh", "r", now + 50 * 60_000))
        assertEquals("fresh", accounts.token(Service.GOOGLE))
    }

    @Test
    fun `a refused renewal asks to sign in again`() = runBlocking {
        store.save(Service.NOTION, StoredAccount("old", "r", null))
        api.refreshResult = AuthResult.Refused("invalid_grant")
        assertNull(accounts.refresh(Service.NOTION, "old"))
        assertEquals(AccountStatus.EXPIRED, accounts.state(Service.NOTION).status)
    }

    @Test
    fun `clickup is never renewed and a second 401 caller gets the new token`() = runBlocking {
        store.save(Service.CLICKUP, StoredAccount("cu", null, null))
        assertNull(accounts.refresh(Service.CLICKUP, "cu"))
        store.save(Service.NOTION, StoredAccount("already-new", "r", null))
        assertEquals("already-new", accounts.refresh(Service.NOTION, "old"))
        assertTrue(api.calls.none { it.startsWith("refresh notion") })
    }

    @Test
    fun `token server answers are parsed`() {
        val ok = AuthClient.parse(200, """{"access_token":"a","refresh_token":"r","expires_in":3600,"workspace_name":"W"}""", 1000)
        assertEquals(AuthResult.Success(Tokens("a", "r", 3_601_000, "W")), ok)
        assertTrue(AuthClient.parse(400, """{"error":"invalid_grant"}""", 0) is AuthResult.Refused)
        assertTrue(AuthClient.parse(502, "oops", 0) is AuthResult.Failed)
    }
}
