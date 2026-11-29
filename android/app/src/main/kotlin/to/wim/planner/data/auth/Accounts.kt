package to.wim.planner.data.auth

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A sign-in as stored on this device (encrypted, never backed up). */
data class StoredAccount(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAt: Long?,
    /** Google e-mail, Notion workspace or ClickUp user name, for Settings. */
    val label: String? = null,
    /** True after the service refused the renewal: show "Opnieuw aanmelden". */
    val expired: Boolean = false,
    /** Notion and ClickUp: this copy came from the Planner server, which owns the sign-in. */
    val server: Boolean = false,
)

/** Where sign-ins are kept. The Android implementation uses EncryptedSharedPreferences. */
interface TokenStore {
    fun load(service: Service): StoredAccount?

    fun save(service: Service, account: StoredAccount?)

    /** The verifier of a sign-in waiting for the browser, kept in case Android ends the app meanwhile. */
    fun loadVerifier(service: Service): String?

    fun saveVerifier(service: Service, verifier: String?)

    /** A disconnect the server hasn't heard of yet (it was unreachable): sent on the next sync. */
    fun loadUnlink(service: Service): Boolean

    fun saveUnlink(service: Service, pending: Boolean)
}

enum class AccountStatus { DISCONNECTED, CONNECTED, EXPIRED }

/** What the screens may know about an account: not its token. */
data class AccountState(val status: AccountStatus = AccountStatus.DISCONNECTED, val label: String? = null)

sealed interface AccountEvent {
    data class SignedIn(val service: Service) : AccountEvent

    data class SignInFailed(val service: Service, val message: String) : AccountEvent

    data class Expired(val service: Service) : AccountEvent
}

/** Thrown when a call needs an account that isn't connected (or has to sign in again). */
class NotSignedInException(val service: Service) : Exception("Not signed in to ${service.id}")

/**
 * Sign-in and keeping tokens fresh for Google, Notion and ClickUp (spec sections 1 and 3). Plain
 * Kotlin: the browser is opened by the screen and storage and the servers are passed in, so it is
 * tested on the JVM. Google is renewed 5 minutes before it expires and after any 401.
 *
 * Notion and ClickUp follow the Google account: after a sign-in the token answer goes to the
 * Planner [server]; on start, on resume and after a 401 this device takes them from there. Only
 * the access token stays on the phone; the server renews Notion. A sign-in from before that is
 * uploaded once. Without a [server] (tests) Notion and ClickUp behave as plain local sign-ins.
 */
class Accounts(
    private val store: TokenStore,
    private val api: AuthApi,
    private val server: TokenServer? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _states = MutableStateFlow(Service.entries.associateWith { stateOf(store.load(it)) })
    val states: StateFlow<Map<Service, AccountState>> = _states.asStateFlow()

    private val _events = MutableSharedFlow<AccountEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<AccountEvent> = _events.asSharedFlow()

    /** One renewal at a time per service; Notion's renewal may need Google's, so not one lock for all. */
    private val locks = Service.entries.associateWith { Mutex() }
    private val syncLock = Mutex()

    fun state(service: Service): AccountState = _states.value[service] ?: AccountState()

    fun isConnected(service: Service): Boolean = state(service).status == AccountStatus.CONNECTED

    /** Starts a sign-in: remembers a new verifier and returns the page to open in the browser. */
    fun beginSignIn(service: Service, platform: String, base: String = AuthServer.URL): String {
        val pkce = Pkce.create()
        store.saveVerifier(service, pkce.verifier)
        return AuthServer.startUrl(service, platform, pkce.challenge, base)
    }

    /** Finishes a sign-in with what the browser sent to the app link. */
    suspend fun completeSignIn(serviceId: String?, code: String?, state: String?, error: String?) {
        val service = Service.of(serviceId) ?: return
        val verifier = store.loadVerifier(service)
        store.saveVerifier(service, null)
        when {
            error == "access_denied" -> return
            verifier == null -> return // Not started here, or already handled.
            error != null || code.isNullOrBlank() || state.isNullOrBlank() -> {
                _events.emit(AccountEvent.SignInFailed(service, error ?: "invalid_callback"))
                return
            }
            // Notion and ClickUp are kept per Google account, so Google comes first.
            server != null && service.linked && !isConnected(Service.GOOGLE) -> {
                _events.emit(AccountEvent.SignInFailed(service, "google_required"))
                return
            }
        }
        when (val r = api.exchange(service, code!!, state!!, verifier!!)) {
            is AuthResult.Success -> {
                val acc = save(service, r.tokens, previous = null)
                val srv = server
                if (srv != null && service.linked) {
                    store.saveUnlink(service, false)
                    // Until the server has it, the sign-in keeps its refresh token; a sync uploads it later.
                    runCatching { upload(srv, service, acc) }
                }
                _events.emit(AccountEvent.SignedIn(service))
            }
            is AuthResult.Refused -> _events.emit(AccountEvent.SignInFailed(service, r.error))
            is AuthResult.Failed -> _events.emit(AccountEvent.SignInFailed(service, r.message))
        }
    }

    /**
     * Connects Toggl Track with the user's API token ([token], already checked with `GET me`;
     * [label] is the Toggl e-mail): the server keeps it per Google account like the other sign-ins.
     * When the server can't be reached the token stays on this phone and a sync hands it over later.
     */
    suspend fun connectKey(service: Service, token: String, label: String?) {
        check(service.linked && !service.refreshes) { "${service.id} has no API key" }
        val acc = StoredAccount(accessToken = token, refreshToken = null, expiresAt = null, label = label)
        store.saveUnlink(service, false)
        val previous = store.load(service)
        val srv = server
        val handedOver = srv != null && runCatching { upload(srv, service, acc) }.getOrDefault(false)
        if (handedOver) {
            setLabel(service, label)
        } else {
            store.save(service, acc)
            publish(service, acc)
        }
        // Adopting the server's copy already announced a first sign-in.
        val announced = handedOver && (previous == null || previous.expired)
        if (!announced) _events.emit(AccountEvent.SignedIn(service))
    }

    /**
     * Disconnects [service]. Notion, ClickUp and Toggl are deleted on the server, so every device loses
     * them; if the server can't be reached, that happens on the next sync. Signing out of Google
     * drops the server's Notion and ClickUp copies here only: they come back with the next Google sign-in.
     */
    suspend fun disconnect(service: Service) {
        val srv = server
        if (srv != null && service.linked) {
            val done = runCatching { withGoogle { srv.delete(it, service) } }.getOrNull() is ServerResult.Ok
            store.saveUnlink(service, !done)
        } else if (service == Service.GOOGLE) {
            for (s in LINKED) if (store.load(s)?.server == true) remove(s)
        }
        remove(service)
    }

    fun setLabel(service: Service, label: String?) {
        val current = store.load(service) ?: return
        if (current.label == label) return
        val updated = current.copy(label = label)
        store.save(service, updated)
        publish(service, updated)
    }

    /** A token to use now: Google is renewed first when it expires within 5 minutes, Notion fetched again. */
    suspend fun token(service: Service): String {
        val acc = store.load(service)
        if (acc == null || acc.expired) throw NotSignedInException(service)
        val exp = acc.expiresAt
        val soon = exp != null && exp - clock() < RENEW_BEFORE_MS
        if (soon && server != null && service.linked) {
            // The server renews Notion when it hands it out.
            runCatching { syncServer() }
            val now = store.load(service)
            if (now == null || now.expired) throw NotSignedInException(service)
            return now.accessToken
        }
        if (service.refreshes && soon) {
            return refresh(service, acc.accessToken) ?: throw NotSignedInException(service)
        }
        return acc.accessToken
    }

    /**
     * A new token after the service refused [failedToken] (401), or null when the user has to sign
     * in again (or, for ClickUp, when the server has no newer token). Calls at the same time share one renewal.
     */
    suspend fun refresh(service: Service, failedToken: String): String? = locks.getValue(service).withLock {
        val current = store.load(service) ?: return@withLock null
        if (current.expired) return@withLock null
        val fresh = current.expiresAt?.let { it - clock() >= RENEW_BEFORE_MS } ?: true
        if (current.accessToken != failedToken && fresh) return@withLock current.accessToken
        val srv = server
        if (srv != null && service.linked) return@withLock refreshLinked(srv, service, current, failedToken)
        val rt = current.refreshToken
        if (!service.refreshes || rt.isNullOrBlank()) {
            expire(service, current)
            return@withLock null
        }
        when (val r = api.refresh(service, rt)) {
            is AuthResult.Success -> {
                save(service, r.tokens, previous = current)
                r.tokens.accessToken
            }
            is AuthResult.Refused -> {
                expire(service, current)
                null
            }
            is AuthResult.Failed -> throw java.io.IOException("Could not renew the ${service.id} sign-in (${r.message})")
        }
    }

    /** Takes the Notion and ClickUp sign-ins of this Google account from the server. Returns false when it couldn't. */
    suspend fun syncServer(): Boolean {
        val srv = server ?: return false
        return syncLock.withLock { doSync(srv) }
    }

    private suspend fun doSync(srv: TokenServer): Boolean {
        val google = store.load(Service.GOOGLE)
        if (google == null || google.expired) return false
        for (s in LINKED) {
            if (!store.loadUnlink(s)) continue
            if (withGoogle { srv.delete(it, s) } !is ServerResult.Ok) return false
            store.saveUnlink(s, false)
        }
        val answer = (withGoogle { srv.list(it) } as? ServerResult.Ok)?.value ?: return false
        for (s in LINKED) {
            val entry = answer.tokens[s]
            val local = store.load(s)
            when {
                entry != null -> {
                    val same = local != null && local.server && !local.expired &&
                        local.accessToken == entry.accessToken && local.expiresAt == entry.expiresAt
                    if (!same) adopt(s, entry)
                }
                s in answer.expired -> if (local != null && !local.expired) expire(s, local)
                // Signed in on this phone before the server kept sign-ins: hand it over once.
                local != null && !local.server && !local.expired -> upload(srv, s, local)
                // Disconnected on another device.
                local != null && local.server && !local.expired -> remove(s)
            }
        }
        return true
    }

    private suspend fun refreshLinked(srv: TokenServer, service: Service, current: StoredAccount, failedToken: String): String? {
        if (!current.server && !upload(srv, service, current)) {
            throw java.io.IOException("Could not hand the ${service.id} sign-in to the server")
        }
        if (!service.refreshes) {
            // ClickUp and Toggl tokens don't expire; another device may have connected again with a new one.
            syncServer()
            val latest = store.load(service)
            return latest?.takeIf { !it.expired && it.accessToken != failedToken }?.accessToken
        }
        return when (val r = withGoogle { srv.refresh(it, service, failedToken) }) {
            is ServerResult.Ok -> adopt(service, r.value)
            ServerResult.Gone -> {
                store.load(service)?.let { expire(service, it) }
                null
            }
            ServerResult.Unauthorized -> null
            is ServerResult.Failed -> throw java.io.IOException("Could not renew the ${service.id} sign-in (${r.message})")
        }
    }

    /** A server call with the Google token, renewed and retried once when the server refuses it. */
    private suspend fun <T> withGoogle(call: suspend (String) -> ServerResult<T>): ServerResult<T> {
        val google = runCatching { token(Service.GOOGLE) }.getOrNull() ?: return ServerResult.Unauthorized
        val first = call(google)
        if (first !is ServerResult.Unauthorized) return first
        val fresh = runCatching { refresh(Service.GOOGLE, google) }.getOrNull() ?: return first
        return call(fresh)
    }

    private suspend fun upload(srv: TokenServer, service: Service, account: StoredAccount): Boolean {
        val r = withGoogle { srv.upload(it, service, account, clock()) }
        if (r is ServerResult.Ok) adopt(service, r.value)
        return r is ServerResult.Ok
    }

    private suspend fun adopt(service: Service, entry: ServerToken): String {
        val previous = store.load(service)
        val acc = StoredAccount(
            accessToken = entry.accessToken,
            refreshToken = null,
            expiresAt = entry.expiresAt,
            label = entry.workspaceName ?: previous?.label,
            server = true,
        )
        store.save(service, acc)
        publish(service, acc)
        if (previous == null || previous.expired) _events.emit(AccountEvent.SignedIn(service))
        return acc.accessToken
    }

    private fun remove(service: Service) {
        store.save(service, null)
        publish(service, null)
    }

    private suspend fun expire(service: Service, current: StoredAccount) {
        val updated = current.copy(expired = true)
        store.save(service, updated)
        publish(service, updated)
        _events.emit(AccountEvent.Expired(service))
    }

    private fun save(service: Service, tokens: Tokens, previous: StoredAccount?): StoredAccount {
        val acc = StoredAccount(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken ?: previous?.refreshToken,
            expiresAt = tokens.expiresAt,
            label = tokens.workspaceName ?: previous?.label,
        )
        store.save(service, acc)
        publish(service, acc)
        return acc
    }

    private fun publish(service: Service, acc: StoredAccount?) {
        _states.update { it + (service to stateOf(acc)) }
    }

    private fun stateOf(acc: StoredAccount?) = when {
        acc == null -> AccountState()
        acc.expired -> AccountState(AccountStatus.EXPIRED, acc.label)
        else -> AccountState(AccountStatus.CONNECTED, acc.label)
    }

    companion object {
        const val RENEW_BEFORE_MS = 5 * 60_000L
        val LINKED = listOf(Service.NOTION, Service.CLICKUP, Service.TOGGL)
    }
}
