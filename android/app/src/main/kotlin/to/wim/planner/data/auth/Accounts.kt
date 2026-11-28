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
)

/** Where sign-ins are kept. The Android implementation uses EncryptedSharedPreferences. */
interface TokenStore {
    fun load(service: Service): StoredAccount?

    fun save(service: Service, account: StoredAccount?)

    /** The verifier of a sign-in waiting for the browser, kept in case Android ends the app meanwhile. */
    fun loadVerifier(service: Service): String?

    fun saveVerifier(service: Service, verifier: String?)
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
 * Sign-in and keeping tokens fresh for Google, Notion and ClickUp (spec section 1). Plain Kotlin:
 * the browser is opened by the screen and storage and the server are passed in, so it is tested
 * on the JVM. Google is renewed 5 minutes before it expires and after any 401.
 */
class Accounts(
    private val store: TokenStore,
    private val api: AuthApi,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _states = MutableStateFlow(Service.entries.associateWith { stateOf(store.load(it)) })
    val states: StateFlow<Map<Service, AccountState>> = _states.asStateFlow()

    private val _events = MutableSharedFlow<AccountEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<AccountEvent> = _events.asSharedFlow()

    private val mutex = Mutex()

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
        }
        when (val r = api.exchange(service, code!!, state!!, verifier!!)) {
            is AuthResult.Success -> {
                save(service, r.tokens, previous = null)
                _events.emit(AccountEvent.SignedIn(service))
            }
            is AuthResult.Refused -> _events.emit(AccountEvent.SignInFailed(service, r.error))
            is AuthResult.Failed -> _events.emit(AccountEvent.SignInFailed(service, r.message))
        }
    }

    fun disconnect(service: Service) {
        store.save(service, null)
        publish(service, null)
    }

    fun setLabel(service: Service, label: String?) {
        val current = store.load(service) ?: return
        if (current.label == label) return
        val updated = current.copy(label = label)
        store.save(service, updated)
        publish(service, updated)
    }

    /** A token to use now: Google is renewed first when it expires within 5 minutes. */
    suspend fun token(service: Service): String {
        val acc = store.load(service)
        if (acc == null || acc.expired) throw NotSignedInException(service)
        val exp = acc.expiresAt
        if (service.refreshes && exp != null && exp - clock() < RENEW_BEFORE_MS) {
            return refresh(service, acc.accessToken) ?: throw NotSignedInException(service)
        }
        return acc.accessToken
    }

    /**
     * A new token after the service refused [failedToken] (401), or null when the user has to sign
     * in again. Calls at the same time share one renewal.
     */
    suspend fun refresh(service: Service, failedToken: String): String? = mutex.withLock {
        val current = store.load(service) ?: return@withLock null
        if (current.expired) return@withLock null
        val fresh = current.expiresAt?.let { it - clock() >= RENEW_BEFORE_MS } ?: true
        if (current.accessToken != failedToken && fresh) return@withLock current.accessToken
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

    private suspend fun expire(service: Service, current: StoredAccount) {
        val updated = current.copy(expired = true)
        store.save(service, updated)
        publish(service, updated)
        _events.emit(AccountEvent.Expired(service))
    }

    private fun save(service: Service, tokens: Tokens, previous: StoredAccount?) {
        val acc = StoredAccount(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken ?: previous?.refreshToken,
            expiresAt = tokens.expiresAt,
            label = tokens.workspaceName ?: previous?.label,
        )
        store.save(service, acc)
        publish(service, acc)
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
    }
}
