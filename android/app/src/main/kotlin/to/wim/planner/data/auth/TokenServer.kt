package to.wim.planner.data.auth

/**
 * The Planner server keeps the Notion, ClickUp and Toggl sign-ins per Google account (`/tokens`, spec
 * section 3, "Connections"), so they follow the Google account to every device. The call itself
 * lives in data/api (TokensClient); this is what [Accounts] needs from it. Every call takes the
 * Google access token as its key.
 */
interface TokenServer {
    suspend fun list(google: String): ServerResult<ServerTokens>

    /** Hands a sign-in to the server (once after signing in, or once for an older local one). */
    suspend fun upload(google: String, service: Service, account: StoredAccount, now: Long): ServerResult<ServerToken>

    /** Forces a renewal after [failedToken] got a 401. */
    suspend fun refresh(google: String, service: Service, failedToken: String?): ServerResult<ServerToken>

    suspend fun delete(google: String, service: Service): ServerResult<Unit>
}

/** A sign-in as the server hands it out: never with a refresh token. */
data class ServerToken(val accessToken: String, val expiresAt: Long?, val workspaceName: String? = null)

/** GET /tokens: what the server has, and which sign-ins it just found expired. */
data class ServerTokens(val tokens: Map<Service, ServerToken>, val expired: Set<Service> = emptySet())

sealed interface ServerResult<out T> {
    data class Ok<T>(val value: T) : ServerResult<T>

    /** The Google token was refused (401). */
    data object Unauthorized : ServerResult<Nothing>

    /** The sign-in is gone or can't be renewed (410): sign in again. */
    data object Gone : ServerResult<Nothing>

    /** No answer or a server error: keep what we have and try later. */
    data class Failed(val message: String) : ServerResult<Nothing>
}
