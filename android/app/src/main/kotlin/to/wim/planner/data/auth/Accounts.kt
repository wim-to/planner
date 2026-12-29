package to.wim.planner.data.auth

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.planner.data.model.runSuspendCatching
import java.util.concurrent.ConcurrentHashMap

/** A sign-in as stored on this device (encrypted, never backed up). */
data class StoredAccount(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAt: Long?,
    /** Google e-mail, Notion workspace, ClickUp or Toggl e-mail, for Settings. */
    val label: String? = null,
    /** True after the service refused the renewal: show "Opnieuw aanmelden". */
    val expired: Boolean = false,
    /** This copy came from the Planner server, which owns the sign-in. */
    val server: Boolean = false,
)

/**
 * Where sign-ins are kept, per service and account id ([Accounts.MAIN] for the main Google account,
 * "0" or a server id for the others). The Android implementation uses EncryptedSharedPreferences.
 */
interface TokenStore {
    /**
     * False when the stored sign-ins could not be read this run (the Android keystore failed): what
     * [load] answers then says nothing about who is signed in, and what is saved is gone at the next start.
     */
    val open: Boolean get() = true

    /**
     * True when the sign-ins went missing without a sign-out (the last ones could only be kept in
     * memory), also in the runs after it until [settled]: what was loaded and what waits to be sent stays for the same account.
     */
    val lost: Boolean get() = false

    /** Nothing is missing any more: the server listed the other accounts, or somebody signed out. */
    fun settled() = Unit

    /** Tries once more to read the stored sign-ins ([open] false). True when they are read now. */
    fun reopen(): Boolean = open

    /** Somebody signs in while the stored sign-ins stay unreadable: they make way for new ones. */
    fun startOver() = Unit

    fun load(service: Service, acct: String = Accounts.defaultAcct(service)): StoredAccount?

    fun save(service: Service, acct: String, account: StoredAccount?)

    /** The accounts kept for [service], the default one first, then in the order they were added. */
    fun accts(service: Service): List<String>

    /** The verifier of a sign-in waiting for the browser, kept in case Android ends the app meanwhile. */
    fun loadVerifier(service: Service): String?

    fun saveVerifier(service: Service, verifier: String?)

    /** Disconnects the server hasn't heard of yet (it was unreachable): sent on the next sync. */
    fun loadUnlinks(service: Service): Set<String>

    fun saveUnlinks(service: Service, accts: Set<String>)
}

/** Saves the default account of [service] (the main Google account, or account "0"). */
fun TokenStore.save(service: Service, account: StoredAccount?) = save(service, Accounts.defaultAcct(service), account)

enum class AccountStatus { DISCONNECTED, CONNECTED, EXPIRED }

/** What the screens may know about a service: not its token. Several accounts: the first connected one. */
data class AccountState(val status: AccountStatus = AccountStatus.DISCONNECTED, val label: String? = null)

/** One account of a service, for Settings and the pickers. */
data class AccountInfo(val acct: String, val status: AccountStatus, val label: String?)

sealed interface AccountEvent {
    data class SignedIn(val service: Service, val acct: String = Accounts.defaultAcct(service)) : AccountEvent

    data class SignInFailed(val service: Service, val message: String) : AccountEvent

    data class Expired(val service: Service, val acct: String = Accounts.defaultAcct(service)) : AccountEvent
}

/** A main Google sign-in that is not known to be the account this phone had. */
enum class MainSignIn {
    /** No main account was signed in. */
    NEW,

    /** A sign-in had expired and one of the two e-mail addresses is unknown: it may be another account. */
    UNKNOWN,
}

/** What adding an account came to. */
sealed interface AddResult {
    data class Added(val acct: String) : AddResult

    /** The server refused: [error] is [Accounts.MAIN_ACCOUNT], `too_many_accounts` or the sign-in's own error. */
    data class Refused(val error: String) : AddResult

    /** No answer from the server or the service: try again later. */
    data class Failed(val message: String) : AddResult
}

/** Thrown when a call needs an account that isn't connected (or has to sign in again). */
class NotSignedInException(val service: Service, val acct: String? = null) : Exception("Not signed in to ${service.id}")

/**
 * Sign-in and keeping tokens fresh (spec sections 1 and 3, "Connections"). The main Google account
 * ([MAIN]) is signed in and renewed on this device; every other account is kept and renewed by the
 * Planner [server], and this device only holds its access token. Without a [server] (tests)
 * Notion, ClickUp and Toggl are plain local sign-ins of account "0".
 */
class Accounts(
    private val store: TokenStore,
    private val api: AuthApi,
    private val server: TokenServer? = null,
    private val identity: AccountIdentity? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * Called just before a main Google sign-in is kept, unless it is the same account signing in
     * again after its sign-in expired: what this phone still holds must not reach the new account.
     */
    var beforeMainSignIn: suspend (MainSignIn, email: String?) -> Unit = { _, _ -> }

    /** False when this run could not read the stored sign-ins ([TokenStore.open]): "not connected" then doesn't mean signed out. */
    val storeOpen: Boolean get() = store.open

    /** This phone's own sign-ins went missing without a sign-out: the same account signing in again keeps what is here. */
    val signInsLost: Boolean get() = !store.open || store.lost

    /**
     * True when nobody can say whether this phone is signed in: the stored sign-ins could not be read
     * this run and nobody signed in since. Nothing that belongs to a sign-out may happen then.
     */
    val signInUnknown: Boolean get() = !store.open && status(Service.GOOGLE, MAIN) == AccountStatus.DISCONNECTED

    /** Reads the stored sign-ins after all when that failed at the start ([signInUnknown]): the keystore may only have failed for a moment. */
    fun reopen(): Boolean {
        if (store.open || !store.reopen()) return store.open
        Service.entries.forEach(::publish)
        return true
    }

    /** Changes with every main account that leaves or comes: an answer asked for before belongs to the old one. */
    @Volatile var session = 0
        private set

    /**
     * Accounts ("service:acct") being disconnected (false) or disconnected (true): a list asked for
     * before that was done may still have them. Forgotten by the first sync that starts afterwards.
     */
    private val justGone = ConcurrentHashMap<String, Boolean>()

    private val _lists = MutableStateFlow(Service.entries.associateWith(::infosOf))
    /** Every account per service; for Google the main account ([MAIN]) first. */
    val lists: StateFlow<Map<Service, List<AccountInfo>>> = _lists.asStateFlow()

    private val _states = MutableStateFlow(_lists.value.mapValues { (s, list) -> summary(s, list) })
    /** Per service: Google's main account, for the others the first connected account. */
    val states: StateFlow<Map<Service, AccountState>> = _states.asStateFlow()

    private val _events = MutableSharedFlow<AccountEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<AccountEvent> = _events.asSharedFlow()

    /** One renewal at a time per account; Notion's renewal may need Google's, so not one lock for all. */
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val syncLock = Mutex()

    private val _serverProblem = MutableStateFlow<String?>(null)
    /**
     * Why the last fetch of the accounts from the Planner server failed (an HTTP status, "unauthorized",
     * a network error), or null when it worked: the screens say so instead of "sign in again".
     */
    val serverProblem: StateFlow<String?> = _serverProblem.asStateFlow()

    @Volatile private var syncing = false
    private val deferred = mutableListOf<AccountEvent>()

    /** Server accounts ("service:acct") the last list left out: one more list without them drops them here. */
    private val absent = HashSet<String>()

    fun state(service: Service): AccountState = _states.value[service] ?: AccountState()

    /** Google: the main account is signed in; the others: at least one account is connected. */
    fun isConnected(service: Service): Boolean = state(service).status == AccountStatus.CONNECTED

    /** Signed in, or its sign-in expired: what was loaded then stays, on the screen and for the reminders. */
    fun keepsData(service: Service): Boolean = state(service).status != AccountStatus.DISCONNECTED

    fun isConnected(service: Service, acct: String?): Boolean = status(service, acct) == AccountStatus.CONNECTED

    /** One account's status; DISCONNECTED when this phone doesn't have it (any more). */
    fun status(service: Service, acct: String?): AccountStatus =
        accounts(service).firstOrNull { it.acct == (acct ?: defaultAcct(service)) }?.status ?: AccountStatus.DISCONNECTED

    fun accounts(service: Service): List<AccountInfo> = _lists.value[service].orEmpty()

    /** The connected accounts of [service] (for Google the main one first). */
    fun connected(service: Service): List<String> = accounts(service).filter { it.status == AccountStatus.CONNECTED }.map { it.acct }

    /**
     * Starts a sign-in: remembers a new verifier and returns the page to open in the browser.
     * [extra] signs in an extra Google account instead of the main one.
     */
    fun beginSignIn(service: Service, platform: String, base: String = AuthServer.URL, extra: Boolean = false): String {
        val pkce = Pkce.create()
        // base64url never holds '+', so it marks a sign-in for an extra Google account.
        store.saveVerifier(service, if (extra && service == Service.GOOGLE) EXTRA_MARK + pkce.verifier else pkce.verifier)
        return AuthServer.startUrl(service, platform, pkce.challenge, base, extra)
    }

    /** Finishes a sign-in with what the browser sent to the app link. */
    suspend fun completeSignIn(serviceId: String?, code: String?, state: String?, error: String?) {
        val service = Service.of(serviceId) ?: return
        val pending = store.loadVerifier(service)
        // Any app can open the app link. Only the answer that names this sign-in (the server's state
        // always carries its challenge) ends the sign-in that waits here.
        val asked = AuthServer.challengeOf(state)
        val mine = pending?.let { Pkce.challengeFor(it.removePrefix(EXTRA_MARK)) }
        if (pending != null && asked != mine) return
        store.saveVerifier(service, null)
        val extra = pending?.startsWith(EXTRA_MARK) == true
        val verifier = pending?.removePrefix(EXTRA_MARK)
        val viaServer = server != null && (service.linked || extra)
        when {
            error == "access_denied" -> return
            verifier == null -> return // Not started here, or already handled.
            error != null || code.isNullOrBlank() || state.isNullOrBlank() -> {
                _events.emit(AccountEvent.SignInFailed(service, error ?: "invalid_callback"))
                return
            }
            // The other accounts are kept per main Google account, so it comes first.
            viaServer && !isConnected(Service.GOOGLE) -> {
                _events.emit(AccountEvent.SignInFailed(service, GOOGLE_REQUIRED))
                return
            }
        }
        when (val r = api.exchange(service, code!!, state!!, verifier!!)) {
            is AuthResult.Success -> if (viaServer) {
                when (val added = add(service, r.tokens)) {
                    is AddResult.Added -> Unit
                    is AddResult.Refused -> _events.emit(AccountEvent.SignInFailed(service, added.error))
                    is AddResult.Failed -> _events.emit(AccountEvent.SignInFailed(service, added.message))
                }
            } else {
                keepLocal(service, r.tokens)
            }
            is AuthResult.Refused -> _events.emit(AccountEvent.SignInFailed(service, r.error))
            is AuthResult.Failed -> _events.emit(AccountEvent.SignInFailed(service, r.message))
        }
    }

    /**
     * Finishes the main Google sign-in made with Google Play services instead of the browser
     * ([AuthApi.exchangeNative]): the same as a browser sign-in from there on. False when the server
     * or Google refused the code: then the browser sign-in should take over.
     */
    suspend fun completeNativeSignIn(code: String): Boolean = when (val r = api.exchangeNative(code)) {
        is AuthResult.Success -> {
            keepLocal(Service.GOOGLE, r.tokens)
            true
        }
        // Refused (the code, or the app not set up in Google Cloud): the browser sign-in may still work.
        is AuthResult.Refused -> false
        is AuthResult.Failed -> {
            _events.emit(AccountEvent.SignInFailed(Service.GOOGLE, r.message))
            true
        }
    }

    /** What the phone asks Google Play services for; null: the server can't say, use the browser. */
    suspend fun nativeConfig(): NativeSignIn? = api.nativeConfig()

    /** Keeps a sign-in this phone holds itself (the main Google account, or a local account without a server). */
    private suspend fun keepLocal(service: Service, tokens: Tokens) {
        val acct = defaultAcct(service)
        reopen()
        val previous = store.load(service, acct)
        val other = otherMain(service, previous?.label, tokens.workspaceName)
        if (other != null) {
            // Everything else hangs off the main Google account: another one would leave it all behind.
            _events.emit(AccountEvent.SignInFailed(service, "$OTHER_MAIN $other"))
            return
        }
        if (service == Service.GOOGLE) {
            val known = previous?.label?.contains('@') == true && tokens.workspaceName?.contains('@') == true
            val kind = if (previous == null) MainSignIn.NEW else if (!known) MainSignIn.UNKNOWN else null
            if (kind != null) {
                session++
                beforeMainSignIn(kind, tokens.workspaceName)
            }
            // Kept in memory only, this sign-in would be gone at the next start.
            if (!store.open) store.startOver()
        }
        save(service, acct, tokens, previous)
        _events.emit(AccountEvent.SignedIn(service))
    }

    /**
     * Connects a Toggl Track account with the user's API token ([token], already checked with
     * `GET me`; [accountKey] is `me.id`, [label] the Toggl e-mail): the server keeps it per main
     * Google account like the other sign-ins. A key of an account that is already connected replaces it.
     */
    suspend fun addKey(service: Service, token: String, accountKey: String?, label: String?): AddResult {
        check(service.linked && !service.refreshes) { "${service.id} has no API key" }
        val tokens = Tokens(token, null, null, label)
        if (server == null) {
            save(service, FIRST, tokens, previous = null)
            _events.emit(AccountEvent.SignedIn(service))
            return AddResult.Added(FIRST)
        }
        if (!isConnected(Service.GOOGLE)) return AddResult.Refused(GOOGLE_REQUIRED)
        return add(service, tokens, Identity(accountKey ?: "", label).takeIf { accountKey != null })
    }

    /** POST /tokens/<service> with a fresh token answer; the server's copy becomes this phone's. */
    private suspend fun add(service: Service, tokens: Tokens, known: Identity? = null): AddResult {
        val srv = server ?: return AddResult.Failed("no server")
        val who = known ?: try {
            identity?.identify(service, tokens.accessToken)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return AddResult.Failed(e.message ?: "network")
        }
        val account = NewAccount(tokens, who?.key, who?.label ?: tokens.workspaceName)
        val at = session
        return when (val r = withGoogle { srv.add(it, service, account, clock()) }) {
            is ServerResult.Ok -> {
                if (at != session) return AddResult.Refused(GOOGLE_REQUIRED)
                val acct = r.value.acct
                justGone.remove("${service.id}:$acct")
                // A disconnect of this id still waiting for the server would remove it again.
                store.loadUnlinks(service).takeIf { acct in it }?.let { store.saveUnlinks(service, it - acct) }
                adopt(service, acct, r.value, announce = false)
                _events.emit(AccountEvent.SignedIn(service, acct))
                AddResult.Added(acct)
            }
            is ServerResult.Conflict -> AddResult.Refused(r.error)
            ServerResult.Unauthorized -> AddResult.Refused(GOOGLE_REQUIRED)
            ServerResult.Gone -> AddResult.Failed("gone")
            is ServerResult.Failed -> AddResult.Failed(r.message)
        }
    }

    /**
     * Disconnects one account. Server accounts are deleted on the server, so every device loses
     * them; if the server can't be reached, that happens on the next sync. Signing out of the main
     * Google account drops every other account here only: the server's come back with the next
     * sign-in of that Google account. A sign-in the server never got and a disconnect that still
     * waited go too, so the next Google account on this phone neither gets the one nor loses an
     * account of its own to the other.
     */
    suspend fun disconnect(service: Service, acct: String = defaultAcct(service)) {
        val srv = server
        val at = session
        if (service == Service.GOOGLE && acct == MAIN) {
            session++
            forgetLinked()
        } else if (srv != null && onServer(service, acct)) {
            val key = "${service.id}:$acct"
            justGone[key] = false
            try {
                val done = runSuspendCatching { withGoogle { srv.delete(it, service, acct) } }.getOrNull() is ServerResult.Ok
                // Another main account signed in meanwhile: what is here now is its own.
                if (at != session) return
                val pending = store.loadUnlinks(service)
                store.saveUnlinks(service, if (done) pending - acct else pending + acct)
            } finally {
                justGone.replace(key, true)
            }
        }
        remove(service, acct)
    }

    /** Every account but the main one goes from this phone: they belong to the main account that leaves. */
    fun forgetLinked() {
        for (s in Service.entries) {
            for (a in store.accts(s)) if (a != MAIN) remove(s, a)
            store.saveUnlinks(s, emptySet())
        }
    }

    fun setLabel(service: Service, label: String?, acct: String = defaultAcct(service)) {
        val current = store.load(service, acct) ?: return
        if (current.label == label) return
        store.save(service, acct, current.copy(label = label))
        publish(service)
    }

    /**
     * A token to use now for account [acct] (null = the default one): the main Google account is
     * renewed first when it expires within 5 minutes, a server account fetched again.
     */
    suspend fun token(service: Service, acct: String? = null): String {
        val id = acct ?: defaultAcct(service)
        val acc = store.load(service, id)
        if (acc == null || acc.expired) throw NotSignedInException(service, id)
        val exp = acc.expiresAt
        val soon = exp != null && exp - clock() < RENEW_BEFORE_MS
        if (soon && server != null && onServer(service, id)) {
            // The server renews Google and Notion when it hands them out.
            runSuspendCatching { syncServer() }
            val now = store.load(service, id)
            if (now == null || now.expired) throw NotSignedInException(service, id)
            return now.accessToken
        }
        if (service.refreshes && soon) {
            return refresh(service, acc.accessToken, id) ?: throw NotSignedInException(service, id)
        }
        return acc.accessToken
    }

    /**
     * A new token after the service refused [failedToken] (401), or null when the user has to sign
     * in again (or, for ClickUp and Toggl, when the server has no newer token). Calls at the same
     * time share one renewal.
     */
    suspend fun refresh(service: Service, failedToken: String, acct: String? = null): String? {
        val id = acct ?: defaultAcct(service)
        return locks.getOrPut("${service.id}:$id") { Mutex() }.withLock {
            val current = store.load(service, id) ?: return@withLock null
            if (current.expired) return@withLock null
            val fresh = current.expiresAt?.let { it - clock() >= RENEW_BEFORE_MS } ?: true
            if (current.accessToken != failedToken && fresh) return@withLock current.accessToken
            val srv = server
            if (srv != null && onServer(service, id)) return@withLock refreshOnServer(srv, service, id, current, failedToken)
            val rt = current.refreshToken
            if (!service.refreshes || rt.isNullOrBlank()) {
                expire(service, id, current)
                return@withLock null
            }
            val answer = api.refresh(service, rt)
            // Signed out, or signed in again, while the answer was under way: it is not this sign-in's any more.
            if (store.load(service, id)?.let { it.refreshToken == rt && it.accessToken == current.accessToken } != true) return@withLock null
            when (val r = answer) {
                is AuthResult.Success -> {
                    save(service, id, r.tokens, previous = current)
                    r.tokens.accessToken
                }
                is AuthResult.Refused -> {
                    expire(service, id, current)
                    null
                }
                is AuthResult.Failed -> throw java.io.IOException("Could not renew the ${service.id} sign-in (${r.message})")
            }
        }
    }

    /** Takes the accounts of the main Google account from the server. Returns false when it couldn't. */
    suspend fun syncServer(): Boolean {
        val srv = server ?: return false
        val ok = syncLock.withLock {
            val google = store.load(Service.GOOGLE, MAIN)
            if (google == null || google.expired) return@withLock false
            syncing = true
            val problem = try {
                doSync(srv)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            } finally {
                syncing = false
            }
            _serverProblem.value = problem
            if (problem == null) store.settled()
            problem == null
        }
        val events = synchronized(deferred) { deferred.toList().also { deferred.clear() } }
        for (e in events) _events.emit(e)
        return ok
    }

    /** What a failed server call says in [serverProblem]. */
    private fun reason(r: ServerResult<*>): String = when (r) {
        is ServerResult.Ok -> "ok"
        ServerResult.Unauthorized -> "unauthorized"
        ServerResult.Gone -> "gone"
        is ServerResult.Conflict -> r.error
        is ServerResult.Failed -> r.message
    }

    /** One sync with the server: null when it worked, otherwise why not. */
    private suspend fun doSync(srv: TokenServer): String? {
        val at = session
        justGone.values.removeAll { it }
        for (s in Service.entries) {
            for (acct in store.loadUnlinks(s)) {
                // Connected again while the ones before it were sent.
                if (acct !in store.loadUnlinks(s)) continue
                val r = withGoogle { srv.delete(it, s, acct) }
                if (at != session) return null
                if (r !is ServerResult.Ok) return reason(r)
                store.saveUnlinks(s, store.loadUnlinks(s) - acct)
            }
        }
        val listed = withGoogle { srv.list(it) }
        val answer = (listed as? ServerResult.Ok)?.value ?: return reason(listed)
        // The list of an account that signed out meanwhile.
        if (at != session) return null
        val missing = HashSet<String>()
        for (s in Service.entries) {
            val entries = answer.accounts[s].orEmpty()
            for (entry in entries) {
                if ("${s.id}:${entry.acct}" in justGone.keys) continue
                val local = store.load(s, entry.acct)
                val same = local != null && local.server && !local.expired &&
                    local.accessToken == entry.accessToken && local.expiresAt == entry.expiresAt &&
                    (entry.workspaceName == null || local.label == entry.workspaceName)
                if (!same) adopt(s, entry.acct, entry)
            }
            for (acct in store.accts(s)) {
                if (at != session) return null
                if (acct == MAIN || entries.any { it.acct == acct }) continue
                val local = store.load(s, acct) ?: continue
                when {
                    (s to acct) in answer.expired -> if (!local.expired) expire(s, acct, local)
                    // Signed in on this phone before the server kept sign-ins: hand it over once.
                    s.linked && !local.server && !local.expired -> upload(srv, s, acct, local)
                    // Disconnected on another device: only when two lists in a row leave it out, so
                    // one answer the server got wrong doesn't sign this phone out (v1.9.0, Wim 2026-12-04).
                    local.server && !local.expired -> if ("${s.id}:$acct" in absent) remove(s, acct) else missing += "${s.id}:$acct"
                }
            }
        }
        absent.clear()
        absent += missing
        return null
    }

    private suspend fun refreshOnServer(srv: TokenServer, service: Service, acct: String, current: StoredAccount, failedToken: String): String? {
        if (!current.server) {
            val placed = upload(srv, service, acct, current)
                ?: throw java.io.IOException("Could not hand the ${service.id} sign-in to the server")
            // The server knows this account under an id of its own: this one is another account's now.
            if (placed != acct) return null
        }
        if (!service.refreshes) {
            // ClickUp and Toggl tokens don't expire; another device may have connected again with a new one.
            syncServer()
            val latest = store.load(service, acct)
            return latest?.takeIf { !it.expired && it.accessToken != failedToken }?.accessToken
        }
        val at = session
        val answer = withGoogle { srv.refresh(it, service, acct, failedToken) }
        if (at != session || store.load(service, acct) == null) return null // Disconnected meanwhile.
        return when (val r = answer) {
            is ServerResult.Ok -> adopt(service, acct, r.value)
            ServerResult.Gone -> {
                store.load(service, acct)?.let { expire(service, acct, it) }
                null
            }
            ServerResult.Unauthorized, is ServerResult.Conflict -> null
            is ServerResult.Failed -> throw java.io.IOException("Could not renew the ${service.id} sign-in (${r.message})")
        }
    }

    /**
     * A server call with the main Google token, renewed and retried once when the server refuses it.
     * Never with the token of another main account that signed in meanwhile.
     */
    private suspend fun <T> withGoogle(call: suspend (String) -> ServerResult<T>): ServerResult<T> {
        val at = session
        val google = runSuspendCatching { token(Service.GOOGLE, MAIN) }.getOrNull() ?: return ServerResult.Unauthorized
        if (at != session) return ServerResult.Unauthorized
        val first = call(google)
        if (first !is ServerResult.Unauthorized) return first
        val fresh = runSuspendCatching { refresh(Service.GOOGLE, google, MAIN) }.getOrNull() ?: return first
        return if (at == session) call(fresh) else first
    }

    /** Hands an older sign-in to the server. The id the server keeps it under, or null when that failed. */
    private suspend fun upload(srv: TokenServer, service: Service, acct: String, account: StoredAccount): String? {
        val at = session
        val r = withGoogle { srv.upload(it, service, acct, account, clock()) }
        if (at != session || store.load(service, acct) == null) return null // Disconnected meanwhile.
        val entry = (r as? ServerResult.Ok)?.value ?: return null
        if (entry.acct != acct) store.save(service, acct, null)
        adopt(service, entry.acct, entry)
        return entry.acct
    }

    private suspend fun adopt(service: Service, acct: String, entry: ServerToken, announce: Boolean = true): String {
        val previous = store.load(service, acct)
        val acc = StoredAccount(
            accessToken = entry.accessToken,
            refreshToken = null,
            expiresAt = entry.expiresAt,
            label = entry.workspaceName ?: previous?.label,
            server = true,
        )
        store.save(service, acct, acc)
        publish(service)
        if (announce && (previous == null || previous.expired)) announce(AccountEvent.SignedIn(service, acct))
        return acc.accessToken
    }

    /**
     * Tells the screens; during a server sync only after it, because what they do next (a sync of the
     * documents) waits for the same lock: with many accounts at once the events could fill up and
     * the sync would never end.
     */
    private suspend fun announce(e: AccountEvent) {
        if (syncing) synchronized(deferred) { deferred += e } else _events.emit(e)
    }

    private fun remove(service: Service, acct: String) {
        store.save(service, acct, null)
        publish(service)
    }

    private suspend fun expire(service: Service, acct: String, current: StoredAccount) {
        store.save(service, acct, current.copy(expired = true))
        publish(service)
        announce(AccountEvent.Expired(service, acct))
    }

    private fun save(service: Service, acct: String, tokens: Tokens, previous: StoredAccount?) {
        val acc = StoredAccount(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken ?: previous?.refreshToken,
            expiresAt = tokens.expiresAt,
            label = tokens.workspaceName ?: previous?.label,
        )
        store.save(service, acct, acc)
        publish(service)
    }

    private fun publish(service: Service) {
        val list = infosOf(service)
        _lists.value = _lists.value + (service to list)
        _states.value = _states.value + (service to summary(service, list))
    }

    private fun infosOf(service: Service): List<AccountInfo> = store.accts(service).mapNotNull { acct ->
        store.load(service, acct)?.let { AccountInfo(acct, statusOf(it), it.label) }
    }

    private fun summary(service: Service, list: List<AccountInfo>): AccountState {
        val pick = if (service == Service.GOOGLE) {
            list.firstOrNull { it.acct == MAIN }
        } else {
            list.firstOrNull { it.status == AccountStatus.CONNECTED } ?: list.firstOrNull()
        }
        return pick?.let { AccountState(it.status, it.label) } ?: AccountState()
    }

    private fun statusOf(acc: StoredAccount) = if (acc.expired) AccountStatus.EXPIRED else AccountStatus.CONNECTED

    /** Every account but the main Google one is kept by the server. */
    private fun onServer(service: Service, acct: String) = service.linked || acct != MAIN

    companion object {
        const val RENEW_BEFORE_MS = 5 * 60_000L

        /** The main Google account (hoofdaccount): signed in on this device. */
        const val MAIN = "main"

        /** The first account of a service on the server. */
        const val FIRST = "0"

        /** Sign-in errors the screens explain: another account needs the main Google sign-in first, or is the main one. */
        const val GOOGLE_REQUIRED = "google_required"
        const val MAIN_ACCOUNT = "main_account"
        const val TOO_MANY_ACCOUNTS = "too_many_accounts"

        /** A main Google sign-in with another account than the one already signed in; the detail adds its e-mail. */
        const val OTHER_MAIN = "other_main_account"

        /**
         * The e-mail of the main Google account when a new main sign-in is another account ([signed] is
         * the stored label, [incoming] the new sign-in's e-mail), or null when it may replace it.
         */
        fun otherMain(service: Service, signed: String?, incoming: String?): String? {
            if (service != Service.GOOGLE || signed == null || incoming == null) return null
            if (!signed.contains('@') || !incoming.contains('@')) return null
            return signed.takeUnless { it.trim().equals(incoming.trim(), ignoreCase = true) }
        }

        internal const val EXTRA_MARK = "+"

        val LINKED = listOf(Service.NOTION, Service.CLICKUP, Service.TOGGL)

        /** The account a thing without an `acct` uses: Google's main account, otherwise "0". */
        fun defaultAcct(service: Service): String = if (service == Service.GOOGLE) MAIN else FIRST

        /** A valid account id: [MAIN] (Google only), "0" or `a` + 10 lowercase letters or digits. */
        fun isAcct(value: String?): Boolean = value == MAIN || value == FIRST || (value != null && ACCT.matches(value))

        private val ACCT = Regex("^a[a-z0-9]{10}$")
    }
}
