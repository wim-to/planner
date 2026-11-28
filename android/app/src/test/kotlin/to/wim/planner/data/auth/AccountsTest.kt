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
