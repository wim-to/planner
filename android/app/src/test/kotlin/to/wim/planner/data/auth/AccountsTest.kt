package to.wim.planner.data.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTokenStore : TokenStore {
    /** Per service, per account id, in the order they were added. */
    val accounts = HashMap<Service, LinkedHashMap<String, StoredAccount>>()
    val verifiers = HashMap<Service, String>()
    val unlinks = HashMap<Service, Set<String>>()

    override fun load(service: Service, acct: String) = accounts[service]?.get(acct)

    override fun save(service: Service, acct: String, account: StoredAccount?) {
        val map = accounts.getOrPut(service) { LinkedHashMap() }
        if (account == null) map.remove(acct) else map[acct] = account
    }

    /** The default account; a member, so it is found inside `apply { }` as well. */
    fun save(service: Service, account: StoredAccount?) = save(service, Accounts.defaultAcct(service), account)

    override fun accts(service: Service): List<String> {
        val keys = accounts[service]?.keys.orEmpty().toList()
        val default = Accounts.defaultAcct(service)
        return keys.filter { it == default } + keys.filter { it != default }
    }

    override fun loadVerifier(service: Service) = verifiers[service]

    override fun saveVerifier(service: Service, verifier: String?) {
        if (verifier == null) verifiers.remove(service) else verifiers[service] = verifier
    }

    override fun loadUnlinks(service: Service) = unlinks[service].orEmpty()

    override fun saveUnlinks(service: Service, accts: Set<String>) {
        unlinks[service] = accts
    }
}

/**
 * The Planner server's /tokens, in memory. [offline] makes every call fail. Like the worker, an
 * added account with the account key of an existing one replaces it, and a new one gets an id.
 */
class FakeTokenServer : TokenServer {
    val entries = LinkedHashMap<Pair<Service, String>, ServerToken>()
    private val keys = HashMap<Pair<Service, String>, String>()
    var expired = emptySet<Pair<Service, String>>()
    var refreshResult: ServerResult<ServerToken> = ServerResult.Gone
    var addConflict: String? = null
    var placedAs: String? = null
    var offline = false
    val calls = mutableListOf<String>()
    val uploads = mutableListOf<StoredAccount>()
    val added = mutableListOf<NewAccount>()
    private var next = 0

    fun put(service: Service, token: ServerToken) {
        entries[service to token.acct] = token
    }

    private fun <T> answer(call: String, google: String, result: () -> ServerResult<T>): ServerResult<T> {
        calls += "$call $google"
        return if (offline) ServerResult.Failed("offline") else result()
    }

    override suspend fun list(google: String) = answer("list", google) {
        val map = Service.entries.associateWith { s -> entries.filterKeys { it.first == s }.values.toList() }
        ServerResult.Ok(ServerTokens(map, expired))
    }

    override suspend fun add(google: String, service: Service, account: NewAccount, now: Long) = answer("add ${service.id}", google) {
        addConflict?.let { return@answer ServerResult.Conflict(it) }
        added += account
        val existing = account.accountKey?.let { k -> keys.entries.firstOrNull { it.key.first == service && it.value == k }?.key?.second }
        val acct = existing ?: if (entries.keys.none { it.first == service }) Accounts.FIRST else "a" + "%010d".format(++next)
        account.accountKey?.let { keys[service to acct] = it }
        val t = ServerToken(account.tokens.accessToken, account.tokens.expiresAt, account.label, acct)
        entries[service to acct] = t
        ServerResult.Ok(t)
    }

    override suspend fun upload(google: String, service: Service, acct: String, account: StoredAccount, now: Long) =
        answer("upload ${service.id}/$acct", google) {
            uploads += account
            val t = ServerToken(account.accessToken, account.expiresAt, account.label, placedAs ?: acct)
            entries[service to t.acct] = t
            ServerResult.Ok(t)
        }

    override suspend fun refresh(google: String, service: Service, acct: String, failedToken: String?) =
        answer("refresh ${service.id}/$acct", google) { refreshResult }

    override suspend fun delete(google: String, service: Service, acct: String) = answer("delete ${service.id}/$acct", google) {
        entries.remove(service to acct)
        ServerResult.Ok(Unit)
    }
}

/** A state as the Planner server signs it: `base64url(json).signature`, the json's `c` the sign-in's challenge. */
fun signedState(challenge: String) =
    java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("""{"s":"google","p":"android","c":"$challenge","exp":1}""".toByteArray()) + ".sig"

/** The state of the sign-in that waits for [service] (none waits: any state). */
fun TokenStore.stateFor(service: Service) =
    loadVerifier(service)?.let { signedState(Pkce.challengeFor(it.removePrefix(Accounts.EXTRA_MARK))) } ?: "s"

class ServerAccountsTest {
    private var now = 1_000_000L
    private val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "gr", null)) }
    private val api = FakeAuthApi()
    private val server = FakeTokenServer()
    private val identity = AccountIdentity { service, token -> if (service == Service.CLICKUP) Identity("u-$token", "wim@x.nl") else null }
    private val accounts = Accounts(store, api, server, identity) { now }

    private fun mine(service: Service) = store.stateFor(service)

    @Test
    fun `a new phone takes every account from the server`() = runBlocking {
        server.put(Service.NOTION, ServerToken("n1", null, "Werk"))
        server.put(Service.NOTION, ServerToken("n2", null, "Thuis", "a0000000001"))
        server.put(Service.CLICKUP, ServerToken("cu", null))
        server.put(Service.GOOGLE, ServerToken("g2", now + 3_600_000, "extra@x.nl", "a0000000002"))
        assertTrue(accounts.syncServer())
        assertEquals(AccountState(AccountStatus.CONNECTED, "Werk"), accounts.state(Service.NOTION))
        assertEquals(listOf("0", "a0000000001"), accounts.accounts(Service.NOTION).map { it.acct })
        assertEquals("n1", accounts.token(Service.NOTION))
        assertEquals("n2", accounts.token(Service.NOTION, "a0000000001"))
        assertEquals("cu", accounts.token(Service.CLICKUP))
        // The main Google account stays first and is still the one without a server id.
        assertEquals(listOf(Accounts.MAIN, "a0000000002"), accounts.accounts(Service.GOOGLE).map { it.acct })
        assertEquals("g", accounts.token(Service.GOOGLE))
        assertEquals("g2", accounts.token(Service.GOOGLE, "a0000000002"))
        assertNull("no refresh token on the phone", store.load(Service.NOTION)!!.refreshToken)
        assertEquals("list g", server.calls.single())
    }

    @Test
    fun `a sign-in is added on the server and needs Google first`() = runBlocking {
        accounts.beginSignIn(Service.NOTION, "android")
        accounts.completeSignIn("notion", "c1", mine(Service.NOTION), null)
        assertEquals("r1", server.added.single().tokens.refreshToken)
        assertEquals("Werk", server.added.single().label)
        assertEquals(true, store.load(Service.NOTION)!!.server)
        assertNull(store.load(Service.NOTION)!!.refreshToken)

        // A second Notion workspace is a second account.
        accounts.beginSignIn(Service.NOTION, "android")
        accounts.completeSignIn("notion", "c2", mine(Service.NOTION), null)
        assertEquals(2, accounts.accounts(Service.NOTION).size)

        store.save(Service.GOOGLE, null)
        val noGoogle = Accounts(store, api, server) { now }
        noGoogle.beginSignIn(Service.CLICKUP, "android")
        noGoogle.completeSignIn("clickup", "c3", mine(Service.CLICKUP), null)
        assertTrue(api.calls.none { it.startsWith("exchange clickup") })
        assertEquals(AccountStatus.DISCONNECTED, noGoogle.state(Service.CLICKUP).status)
    }

    @Test
    fun `ClickUp is added with its user id and e-mail and the same Toggl user replaces its account`() = runBlocking {
        api.exchangeResult = AuthResult.Success(Tokens("cu1", null, null))
        accounts.beginSignIn(Service.CLICKUP, "android")
        accounts.completeSignIn("clickup", "c", mine(Service.CLICKUP), null)
        assertEquals("u-cu1", server.added.single().accountKey)
        assertEquals(AccountState(AccountStatus.CONNECTED, "wim@x.nl"), accounts.state(Service.CLICKUP))
        assertEquals(AddResult.Added("0"), accounts.addKey(Service.TOGGL, "tk", "42", "wim@x.nl"))
        assertEquals(AddResult.Added("0"), accounts.addKey(Service.TOGGL, "tk2", "42", "wim@x.nl"))
        assertEquals(1, accounts.accounts(Service.TOGGL).size)
        assertEquals("tk2", accounts.token(Service.TOGGL))
    }

    @Test
    fun `an extra Google account is added on the server and the main one is refused`() = runBlocking {
        api.exchangeResult = AuthResult.Success(Tokens("g2", "gr2", now + 3_600_000, "extra@x.nl"))
        val events = mutableListOf<AccountEvent>()
        val job = CoroutineScope(Dispatchers.Unconfined).launch { accounts.events.collect { events += it } }
        accounts.beginSignIn(Service.GOOGLE, "android", extra = true)
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
        assertEquals("gr2", server.added.single().tokens.refreshToken)
        val extra = accounts.accounts(Service.GOOGLE).single { it.acct != Accounts.MAIN }
        assertEquals("extra@x.nl", extra.label)
        assertNull(store.load(Service.GOOGLE, extra.acct)!!.refreshToken)
        assertEquals("g", accounts.token(Service.GOOGLE))

        server.addConflict = Accounts.MAIN_ACCOUNT
        accounts.beginSignIn(Service.GOOGLE, "android", extra = true)
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
        assertEquals(AccountEvent.SignInFailed(Service.GOOGLE, Accounts.MAIN_ACCOUNT), events.last())
        assertEquals(2, accounts.accounts(Service.GOOGLE).size)
        job.cancel()
    }

    @Test
    fun `another Google account never replaces the main one`() = runBlocking {
        store.save(Service.GOOGLE, StoredAccount("g", "gr", null, "wim@x.nl", expired = true))
        val events = mutableListOf<AccountEvent>()
        val job = CoroutineScope(Dispatchers.Unconfined).launch { accounts.events.collect { events += it } }
        val taken = mutableListOf<MainSignIn>()
        accounts.beforeMainSignIn = { kind, _ -> taken += kind }
        api.exchangeResult = AuthResult.Success(Tokens("g2", "gr2", now + 3_600_000, "Savoie@X.nl"))
        accounts.beginSignIn(Service.GOOGLE, "android")
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
        assertEquals(AccountEvent.SignInFailed(Service.GOOGLE, "${Accounts.OTHER_MAIN} wim@x.nl"), events.last())
        assertEquals("gr", store.load(Service.GOOGLE)!!.refreshToken)
        assertEquals("wim@x.nl", store.load(Service.GOOGLE)!!.label)

        // The same account (other capitals) signs in again and keeps its place.
        api.exchangeResult = AuthResult.Success(Tokens("g3", "gr3", now + 3_600_000, "WIM@x.nl"))
        accounts.beginSignIn(Service.GOOGLE, "android")
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
        assertEquals(AccountEvent.SignedIn(Service.GOOGLE), events.last())
        assertEquals("g3", accounts.token(Service.GOOGLE))
        // The same account: what this phone holds stays.
        assertTrue(taken.isEmpty())

        // After signing out, any account may be the main one, and it starts on an empty phone.
        accounts.disconnect(Service.GOOGLE)
        api.exchangeResult = AuthResult.Success(Tokens("g4", "gr4", now + 3_600_000, "savoie@x.nl"))
        accounts.beginSignIn(Service.GOOGLE, "android")
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
        assertEquals(AccountEvent.SignedIn(Service.GOOGLE), events.last())
        assertEquals("savoie@x.nl", accounts.state(Service.GOOGLE).label)
        assertEquals(listOf(MainSignIn.NEW), taken)
        job.cancel()
    }

    @Test
    fun `a renewed sign-in that can't be told from another account starts on an empty phone`() = runBlocking {
        // The sign-in expired before this phone knew its address.
        store.save(Service.GOOGLE, StoredAccount("g", "gr", null, null, expired = true))
        val taken = mutableListOf<MainSignIn>()
        accounts.beforeMainSignIn = { kind, _ -> taken += kind }
        api.exchangeResult = AuthResult.Success(Tokens("g2", "gr2", now + 3_600_000, "savoie@x.nl"))
        accounts.beginSignIn(Service.GOOGLE, "android")
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
        assertEquals(listOf(MainSignIn.UNKNOWN), taken)
        assertEquals("g2", accounts.token(Service.GOOGLE))
    }

    @Test
    fun `an answer that comes after signing out brings no sign-in back`() = runBlocking {
        store.save(Service.GOOGLE, StoredAccount("g", "gr", null, "wim@x.nl"))
        server.put(Service.NOTION, ServerToken("n1", null, "Werk"))
        // The list of accounts arrives while the main account signs out.
        val late = object : TokenServer by server {
            var before: suspend () -> Unit = {}

            override suspend fun list(google: String) = server.list(google).also { before() }

            override suspend fun refresh(google: String, service: Service, acct: String, failedToken: String?) =
                ServerResult.Ok(ServerToken("n2", null, "Werk")).also { before() }
        }
        val slow = Accounts(store, api, late, identity) { now }
        late.before = { slow.disconnect(Service.GOOGLE) }
        slow.syncServer()
        assertNull(store.load(Service.NOTION))
        assertEquals(AccountStatus.DISCONNECTED, slow.state(Service.NOTION).status)

        // The same for the renewal of one account that was disconnected meanwhile.
        store.save(Service.GOOGLE, StoredAccount("g", "gr", null, "wim@x.nl"))
        store.save(Service.NOTION, StoredAccount("n1", null, null, "Werk", server = true))
        late.before = { slow.disconnect(Service.NOTION) }
        assertNull(slow.refresh(Service.NOTION, "n1"))
        assertNull(store.load(Service.NOTION))

        // A list that still has an account disconnected while it was under way.
        store.save(Service.NOTION, StoredAccount("n1", null, null, "Werk", server = true))
        server.put(Service.NOTION, ServerToken("n1", null, "Werk"))
        slow.syncServer()
        assertNull(store.load(Service.NOTION))
    }

    @Test
    fun `a list asked for while an account is being disconnected doesn't bring it back`() = runBlocking {
        store.save(Service.GOOGLE, StoredAccount("g", "gr", null, "wim@x.nl"))
        store.save(Service.NOTION, StoredAccount("n1", null, null, "Werk", server = true))
        server.put(Service.NOTION, ServerToken("n1", null, "Werk"))
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var disconnecting: kotlinx.coroutines.Job? = null
        val late = object : TokenServer by server {
            override suspend fun delete(google: String, service: Service, acct: String): ServerResult<Unit> {
                gate.await()
                return server.delete(google, service, acct)
            }

            override suspend fun list(google: String) = server.list(google).also {
                gate.complete(Unit)
                disconnecting?.join()
            }
        }
        val slow = Accounts(store, api, late, identity) { now }
        disconnecting = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { slow.disconnect(Service.NOTION) }
        slow.syncServer()
        assertNull(store.load(Service.NOTION))

        // Connected again on another device: the next list brings it here.
        server.put(Service.NOTION, ServerToken("n2", null, "Werk"))
        slow.syncServer()
        assertEquals("n2", store.load(Service.NOTION)?.accessToken)
    }

    @Test
    fun `signing out of the main Google account also drops sign-ins the server never got and disconnects that waited`() = runBlocking {
        // A Notion sign-in from before the server kept them, and a disconnect that could not be sent.
        store.save(Service.NOTION, StoredAccount("old", "nr", null, "Werk"))
        store.saveUnlinks(Service.CLICKUP, setOf("0"))
        accounts.disconnect(Service.GOOGLE)
        assertNull(store.load(Service.NOTION))
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.NOTION).status)
        assertTrue(store.loadUnlinks(Service.CLICKUP).isEmpty())
        assertTrue(server.calls.none { it.startsWith("upload") || it.startsWith("delete") })
    }

    @Test
    fun `otherMain only refuses a different Google address`() {
        assertEquals("a@x.nl", Accounts.otherMain(Service.GOOGLE, "a@x.nl", "b@x.nl"))
        assertNull(Accounts.otherMain(Service.GOOGLE, "a@x.nl", " A@X.nl"))
        assertNull(Accounts.otherMain(Service.GOOGLE, null, "b@x.nl"))
        assertNull(Accounts.otherMain(Service.GOOGLE, "a@x.nl", null))
        assertNull(Accounts.otherMain(Service.NOTION, "Werk", "Thuis"))
    }

    @Test
    fun `an older sign-in on this phone is uploaded once with its refresh token`() = runBlocking {
        store.save(Service.NOTION, StoredAccount("old", "nr", now + 60_000, "Werk"))
        accounts.syncServer()
        accounts.syncServer()
        assertEquals(listOf("upload notion/0 g"), server.calls.filter { it.startsWith("upload") })
        assertEquals("nr", server.uploads.single().refreshToken)
        assertNull(store.load(Service.NOTION)!!.refreshToken)
    }

    @Test
    fun `an older sign-in handed over gets the id the server gives it, not another account's 0`() = runBlocking {
        store.save(Service.NOTION, StoredAccount("old", "nr", now + 60_000, "Werk"))
        server.placedAs = "a0000000009"
        accounts.syncServer()
        accounts.syncServer()
        assertEquals(listOf("a0000000009"), accounts.accounts(Service.NOTION).map { it.acct })
        assertEquals("old", accounts.token(Service.NOTION, "a0000000009"))
        assertEquals(1, server.uploads.size)
    }

    @Test
    fun `disconnecting deletes one account on the server, later if it is unreachable, and other phones drop it`() = runBlocking {
        server.put(Service.CLICKUP, ServerToken("cu", null))
        server.put(Service.CLICKUP, ServerToken("cu2", null, null, "a0000000001"))
        accounts.syncServer()
        server.offline = true
        accounts.disconnect(Service.CLICKUP, "a0000000001")
        assertEquals(listOf("0"), accounts.accounts(Service.CLICKUP).map { it.acct })
        server.offline = false
        accounts.syncServer()
        assertTrue(server.calls.contains("delete clickup/a0000000001 g"))
        assertEquals(listOf("0"), accounts.accounts(Service.CLICKUP).map { it.acct })
        assertEquals(AccountStatus.CONNECTED, accounts.state(Service.CLICKUP).status)

        // Disconnected elsewhere: dropped here once two lists in a row leave it out, never uploaded back.
        server.put(Service.NOTION, ServerToken("n1", null))
        accounts.syncServer()
        server.entries.remove(Service.NOTION to "0")
        accounts.syncServer()
        assertEquals("one list without it keeps it", AccountStatus.CONNECTED, accounts.state(Service.NOTION).status)
        accounts.syncServer()
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.NOTION).status)
        assertTrue(server.calls.none { it.startsWith("upload") })
    }

    @Test
    fun `one list that leaves accounts out keeps them, and a failed list says why`() = runBlocking {
        server.put(Service.NOTION, ServerToken("n1", null))
        server.put(Service.TOGGL, ServerToken("t1", null, "Goed", "a0000000001"))
        assertTrue(accounts.syncServer())
        assertNull(accounts.serverProblem.value)
        val all = HashMap(server.entries)
        server.entries.clear()
        accounts.syncServer()
        server.entries.putAll(all)
        accounts.syncServer()
        assertEquals(AccountStatus.CONNECTED, accounts.status(Service.NOTION, null))
        assertEquals(AccountStatus.CONNECTED, accounts.status(Service.TOGGL, "a0000000001"))

        server.offline = true
        assertTrue(!accounts.syncServer())
        assertEquals("offline", accounts.serverProblem.value)
        assertEquals("still here", AccountStatus.CONNECTED, accounts.status(Service.NOTION, null))
        server.offline = false
        assertTrue(accounts.syncServer())
        assertNull(accounts.serverProblem.value)
        assertEquals(AccountStatus.DISCONNECTED, accounts.status(Service.CLICKUP, null))
    }

    @Test
    fun `many new accounts at once never block the sync, even when a screen syncs again on each one`() = runBlocking {
        repeat(12) { i -> server.put(Service.NOTION, ServerToken("n$i", null, null, if (i == 0) "0" else "a%010d".format(i))) }
        val screen = launch(Dispatchers.Default) { accounts.events.collect { accounts.syncServer() } }
        kotlinx.coroutines.delay(50)
        kotlinx.coroutines.withTimeout(5_000) { assertTrue(accounts.syncServer()) }
        assertEquals(12, accounts.accounts(Service.NOTION).size)
        screen.cancel()
    }

    @Test
    fun `a list answer without accounts is no list`() {
        assertNull(to.wim.planner.data.api.TokensClient.parseList(kotlinx.serialization.json.JsonObject(emptyMap())))
        val ok = to.wim.planner.data.api.TokensClient.parseList(
            to.wim.planner.data.model.PlannerJson.parseToJsonElement("""{"accounts":{"toggl":[{"acct":"a0000000001","access_token":"t"}]}}""") as kotlinx.serialization.json.JsonObject,
        )
        assertEquals("a0000000001", ok!!.accounts[Service.TOGGL]!!.single().acct)
    }

    @Test
    fun `a Notion 401 is renewed by the server and gone means sign in again`() = runBlocking {
        server.put(Service.NOTION, ServerToken("n1", null))
        accounts.syncServer()
        server.refreshResult = ServerResult.Ok(ServerToken("n2", null))
        assertEquals("n2", accounts.refresh(Service.NOTION, "n1"))
        server.refreshResult = ServerResult.Gone
        assertNull(accounts.refresh(Service.NOTION, "n2"))
        assertEquals(AccountStatus.EXPIRED, accounts.state(Service.NOTION).status)
        assertTrue(api.calls.none { it.startsWith("refresh notion") })
        assertTrue(server.calls.contains("refresh notion/0 g"))
    }

    @Test
    fun `an extra Google account is renewed by the server, the main one here`() = runBlocking {
        server.put(Service.GOOGLE, ServerToken("g2", now + 3_600_000, "extra@x.nl", "a0000000001"))
        accounts.syncServer()
        server.refreshResult = ServerResult.Ok(ServerToken("g3", now + 3_600_000, null, "a0000000001"))
        assertEquals("g3", accounts.refresh(Service.GOOGLE, "g2", "a0000000001"))
        assertTrue(api.calls.none { it.startsWith("refresh google") })
        assertEquals("renewed", accounts.refresh(Service.GOOGLE, "g"))
        assertTrue(api.calls.contains("refresh google gr"))
    }

    @Test
    fun `a Notion token close to expiry is fetched again from the server`() = runBlocking {
        server.put(Service.NOTION, ServerToken("n1", now + 60_000))
        accounts.syncServer()
        server.put(Service.NOTION, ServerToken("n2", now + 3_600_000))
        assertEquals("n2", accounts.token(Service.NOTION))
    }

    @Test
    fun `the server reporting an expired account marks only that one expired here`() = runBlocking {
        store.save(Service.NOTION, Accounts.FIRST, StoredAccount("n1", null, null, server = true))
        store.save(Service.NOTION, "a0000000001", StoredAccount("n2", null, null, server = true))
        server.put(Service.NOTION, ServerToken("n1", null))
        server.expired = setOf(Service.NOTION to "a0000000001")
        accounts.syncServer()
        val list = Accounts(store, api, server) { now }.accounts(Service.NOTION)
        assertEquals(listOf(AccountStatus.CONNECTED, AccountStatus.EXPIRED), list.map { it.status })
    }

    @Test
    fun `ClickUp is never renewed and a 401 only picks up a newer token`() = runBlocking {
        server.put(Service.CLICKUP, ServerToken("cu1", null))
        accounts.syncServer()
        assertNull(accounts.refresh(Service.CLICKUP, "cu1"))
        assertEquals(AccountStatus.CONNECTED, accounts.state(Service.CLICKUP).status)
        server.put(Service.CLICKUP, ServerToken("cu2", null))
        assertEquals("cu2", accounts.refresh(Service.CLICKUP, "cu1"))
        assertTrue(server.calls.none { it.startsWith("refresh") })
    }

    @Test
    fun `signing out of the main Google account drops the server's accounts here only`() = runBlocking {
        server.put(Service.NOTION, ServerToken("n1", null))
        server.put(Service.GOOGLE, ServerToken("g2", null, null, "a0000000001"))
        accounts.syncServer()
        accounts.disconnect(Service.GOOGLE)
        assertEquals(AccountStatus.DISCONNECTED, accounts.state(Service.NOTION).status)
        assertTrue(accounts.accounts(Service.GOOGLE).isEmpty())
        assertTrue(server.calls.none { it.startsWith("delete") })
        assertTrue(server.entries.containsKey(Service.NOTION to "0"))
    }

    @Test
    fun `a Toggl key is kept by the server and used on another phone`() = runBlocking {
        assertEquals(AddResult.Added("0"), accounts.addKey(Service.TOGGL, "tk", "42", "wim@x.nl"))
        assertEquals("tk", server.added.single().tokens.accessToken)
        assertEquals("42", server.added.single().accountKey)
        assertEquals("wim@x.nl", server.added.single().label)
        assertEquals(true, store.load(Service.TOGGL)!!.server)
        assertEquals(AccountState(AccountStatus.CONNECTED, "wim@x.nl"), accounts.state(Service.TOGGL))

        val other = Accounts(MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "gr", null)) }, FakeAuthApi(), server) { now }
        other.syncServer()
        assertEquals("tk", other.token(Service.TOGGL))
    }

    @Test
    fun `adding needs the server and the main Google sign-in`() = runBlocking {
        server.offline = true
        assertTrue(accounts.addKey(Service.TOGGL, "tk", "42", "wim@x.nl") is AddResult.Failed)
        assertTrue(accounts.accounts(Service.TOGGL).isEmpty())
        server.offline = false
        server.addConflict = Accounts.TOO_MANY_ACCOUNTS
        assertEquals(AddResult.Refused(Accounts.TOO_MANY_ACCOUNTS), accounts.addKey(Service.TOGGL, "tk", "42", null))
        store.save(Service.GOOGLE, null)
        val noGoogle = Accounts(store, api, server) { now }
        assertEquals(AddResult.Refused(Accounts.GOOGLE_REQUIRED), noGoogle.addKey(Service.TOGGL, "tk", "42", null))
    }

    @Test
    fun `Toggl is disconnected on the server and never renewed`() = runBlocking {
        accounts.addKey(Service.TOGGL, "tk", "42", "wim@x.nl")
        // Nothing newer on the server: the key stays, no renewal call.
        assertNull(accounts.refresh(Service.TOGGL, "tk"))
        assertEquals(AccountStatus.CONNECTED, accounts.state(Service.TOGGL).status)
        assertTrue(server.calls.none { it.startsWith("refresh") })
        // Connected again with a new key on another phone.
        server.put(Service.TOGGL, ServerToken("tk2", null, "wim@x.nl"))
        assertEquals("tk2", accounts.refresh(Service.TOGGL, "tk"))
        accounts.disconnect(Service.TOGGL)
        assertTrue(server.calls.contains("delete toggl/0 g"))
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

    override suspend fun exchangeNative(code: String): AuthResult {
        calls += "native $code"
        return exchangeResult
    }
}

class AccountsTest {
    private var now = 1_000_000L
    private val store = MemoryTokenStore()
    private val api = FakeAuthApi()
    private val accounts = Accounts(store, api) { now }

    @Test
    fun `a renewal that answers after signing out does not sign in again`() = runBlocking {
        store.save(Service.GOOGLE, StoredAccount("g", "gr", null, "wim@x.nl"))
        lateinit var slow: Accounts
        slow = Accounts(store, object : AuthApi by api {
            override suspend fun refresh(service: Service, refreshToken: String) = api.refresh(service, refreshToken).also { slow.disconnect(Service.GOOGLE) }
        }) { now }
        assertNull(slow.refresh(Service.GOOGLE, "g"))
        assertNull(store.load(Service.GOOGLE))
        assertFalse(slow.isConnected(Service.GOOGLE))
    }

    private fun stateOf(challenge: String) = signedState(challenge)

    private fun mine(service: Service) = store.stateFor(service)

    @Test
    fun `an answer that is not of this sign-in doesn't end it`() = runBlocking {
        val events = mutableListOf<AccountEvent>()
        val job = CoroutineScope(Dispatchers.Unconfined).launch { accounts.events.collect { events += it } }
        api.exchangeResult = AuthResult.Success(Tokens("g", "gr", now + 3_600_000, "wim@x.nl"))
        accounts.beginSignIn(Service.GOOGLE, "android")
        val mine = stateOf(Pkce.challengeFor(store.loadVerifier(Service.GOOGLE)!!))
        // Any app can open planner://auth: a made-up "cancelled", without a state or with another sign-in's.
        accounts.completeSignIn("google", null, null, "access_denied")
        accounts.completeSignIn("google", null, stateOf("someone-elses"), "access_denied")
        accounts.completeSignIn("google", "code", stateOf("someone-elses"), null)
        accounts.completeSignIn("google", null, "not-a-state", "server_error")
        accounts.completeSignIn("google", "code", null, null)
        accounts.completeSignIn("google", "code", "not-a-state", null)
        assertTrue("the sign-in still waits for its own answer", store.loadVerifier(Service.GOOGLE) != null)
        assertTrue(events.isEmpty())
        accounts.completeSignIn("google", "code", mine, null)
        assertEquals(AccountEvent.SignedIn(Service.GOOGLE), events.single())
        assertTrue(accounts.isConnected(Service.GOOGLE))
        assertNull(store.loadVerifier(Service.GOOGLE))
        job.cancel()
    }

    @Test
    fun `cancelling in the browser ends this sign-in without a message`() = runBlocking {
        val events = mutableListOf<AccountEvent>()
        val job = CoroutineScope(Dispatchers.Unconfined).launch { accounts.events.collect { events += it } }
        accounts.beginSignIn(Service.GOOGLE, "android")
        val mine = stateOf(Pkce.challengeFor(store.loadVerifier(Service.GOOGLE)!!))
        accounts.completeSignIn("google", null, mine, "access_denied")
        assertNull(store.loadVerifier(Service.GOOGLE))
        assertTrue(events.isEmpty())
        // The same link once more (the browser's back button) is nothing.
        accounts.completeSignIn("google", "code", mine, null)
        assertFalse(accounts.isConnected(Service.GOOGLE))
        job.cancel()
    }

    @Test
    fun `a sign-in from Google Play services is kept as the main account without a verifier`() = runBlocking {
        val events = mutableListOf<AccountEvent>()
        val job = CoroutineScope(Dispatchers.Unconfined).launch { accounts.events.collect { events += it } }
        val taken = mutableListOf<MainSignIn>()
        accounts.beforeMainSignIn = { kind, _ -> taken += kind }
        api.exchangeResult = AuthResult.Success(Tokens("g", "gr", now + 3_600_000, "an@x.be"))
        assertTrue(accounts.completeNativeSignIn("4/code"))
        assertEquals("native 4/code", api.calls.single())
        assertEquals(AccountState(AccountStatus.CONNECTED, "an@x.be"), accounts.state(Service.GOOGLE))
        assertEquals("gr", store.load(Service.GOOGLE)!!.refreshToken)
        assertEquals(listOf(MainSignIn.NEW), taken)
        assertEquals(AccountEvent.SignedIn(Service.GOOGLE), events.last())
        // A refused code leaves nothing behind and hands over to the browser sign-in, without an error.
        api.exchangeResult = AuthResult.Refused("invalid_grant")
        assertFalse(accounts.completeNativeSignIn("used"))
        assertEquals(AccountEvent.SignedIn(Service.GOOGLE), events.last())
        assertEquals("gr", store.load(Service.GOOGLE)!!.refreshToken)
        // No network: the browser can't help either, so the error shows.
        api.exchangeResult = AuthResult.Failed("offline")
        assertTrue(accounts.completeNativeSignIn("later"))
        assertEquals(AccountEvent.SignInFailed(Service.GOOGLE, "offline"), events.last())
        job.cancel()
    }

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
        // An extra Google account asks the server for fewer scopes; other services have no such sign-in.
        assertEquals(
            "https://planner.wim.to/auth/google/start?platform=android&challenge=abc&extra=1",
            AuthServer.startUrl(Service.GOOGLE, "android", "abc", extra = true),
        )
        assertEquals(
            "https://planner.wim.to/auth/notion/start?platform=android&challenge=abc",
            AuthServer.startUrl(Service.NOTION, "android", "abc", extra = true),
        )
    }

    @Test
    fun `sign-in exchanges the code with the stored verifier`() = runBlocking {
        accounts.beginSignIn(Service.NOTION, "android")
        val verifier = store.verifiers[Service.NOTION]!!
        val state = mine(Service.NOTION)
        accounts.completeSignIn("notion", "c1", state, null)
        assertEquals(listOf("exchange notion c1 $state $verifier"), api.calls)
        assertEquals(AccountState(AccountStatus.CONNECTED, "Werk"), accounts.state(Service.NOTION))
        assertNull(store.verifiers[Service.NOTION])
    }

    @Test
    fun `a callback without a pending sign-in or cancelled is ignored`() = runBlocking {
        accounts.completeSignIn("google", "c", mine(Service.GOOGLE), null)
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
        // Google's answer names the account by its e-mail.
        val google = AuthClient.parse(200, """{"access_token":"a","expires_in":3600,"email":"wim@x.nl"}""", 0)
        assertEquals("wim@x.nl", (google as AuthResult.Success).tokens.workspaceName)
        assertTrue(AuthClient.parse(400, """{"error":"invalid_grant"}""", 0) is AuthResult.Refused)
        assertTrue(AuthClient.parse(502, "oops", 0) is AuthResult.Failed)
    }

    @Test
    fun `only a 400 is a refusal, a rate limit or another error keeps the sign-in`() = runBlocking {
        assertEquals(AuthResult.Failed("rate_limited"), AuthClient.parse(429, """{"error":"rate_limited"}""", 0))
        for (code in listOf(401, 403, 404, 408, 500, 503)) assertTrue("$code", AuthClient.parse(code, "", 0) is AuthResult.Failed)

        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("old", "r", null)) }
        val api = FakeAuthApi().apply { refreshResult = AuthClient.parse(429, """{"error":"rate_limited"}""", 0) }
        val accounts = Accounts(store, api)
        val thrown = runCatching { accounts.refresh(Service.GOOGLE, "old") }.exceptionOrNull()
        assertTrue(thrown is java.io.IOException)
        assertEquals(false, store.load(Service.GOOGLE, Accounts.MAIN)!!.expired)
        assertTrue(accounts.isConnected(Service.GOOGLE))

        api.refreshResult = AuthClient.parse(400, """{"error":"invalid_grant"}""", 0)
        assertNull(accounts.refresh(Service.GOOGLE, "old"))
        assertEquals(true, store.load(Service.GOOGLE, Accounts.MAIN)!!.expired)
    }
}
