package to.wim.planner.data.auth

/**
 * The Planner server keeps the extra Google accounts and the Notion, ClickUp and Toggl accounts per
 * main Google account (`/tokens`, spec section 3, "Connections"), so they follow it to every device.
 * Each service holds several accounts, each with an id (`acct`: "0" or `a` + 10 characters). The
 * call itself lives in data/api (TokensClient); this is what [Accounts] needs from it. Every call
 * takes the main Google access token as its key.
 */
interface TokenServer {
    suspend fun list(google: String): ServerResult<ServerTokens>

    /** POST /tokens/<service>: adds an account (or replaces the one with the same account key). */
    suspend fun add(google: String, service: Service, account: NewAccount, now: Long): ServerResult<ServerToken>

    /** PUT /tokens/<service>[/<acct>]: hands an older sign-in of this phone to the server, once. */
    suspend fun upload(google: String, service: Service, acct: String, account: StoredAccount, now: Long): ServerResult<ServerToken>

    /** Forces a renewal after [failedToken] got a 401. */
    suspend fun refresh(google: String, service: Service, acct: String, failedToken: String?): ServerResult<ServerToken>

    suspend fun delete(google: String, service: Service, acct: String): ServerResult<Unit>
}

/**
 * An account to add: the token answer of the sign-in (or Toggl's API token), who it is
 * ([accountKey]: ClickUp's user id, Toggl's `me.id`; Notion and Google need none) and its [label]
 * (the e-mail or the Notion workspace).
 */
data class NewAccount(val tokens: Tokens, val accountKey: String? = null, val label: String? = null)

/** An account as the server hands it out: never with a refresh token. */
data class ServerToken(
    val accessToken: String,
    val expiresAt: Long?,
    val workspaceName: String? = null,
    val acct: String = Accounts.FIRST,
)

/** GET /tokens: every account per service (account "0" first) and which ones the server just found expired. */
data class ServerTokens(
    val accounts: Map<Service, List<ServerToken>>,
    val expired: Set<Pair<Service, String>> = emptySet(),
)

sealed interface ServerResult<out T> {
    data class Ok<T>(val value: T) : ServerResult<T>

    /** The Google token was refused (401). */
    data object Unauthorized : ServerResult<Nothing>

    /** The sign-in is gone or can't be renewed (410): sign in again. */
    data object Gone : ServerResult<Nothing>

    /** 409: [error] is `main_account` (an extra Google account that is the main one) or `too_many_accounts`. */
    data class Conflict(val error: String) : ServerResult<Nothing>

    /** No answer or a server error: keep what we have and try later. */
    data class Failed(val message: String) : ServerResult<Nothing>
}

/** Who a freshly signed-in account is, for the server's account key (ClickUp: `GET user`). */
fun interface AccountIdentity {
    /** Null when [service] needs no lookup; throws when the service can't be asked. */
    suspend fun identify(service: Service, token: String): Identity?
}

data class Identity(val key: String, val label: String?)
