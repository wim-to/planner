package to.wim.planner.data.auth

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import to.wim.planner.data.api.HttpTransport
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.a
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.l
import to.wim.planner.data.model.s
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * The accounts Planner signs in to. Google is required, Notion and ClickUp are optional, and so is
 * Toggl Track, which is connected with the user's own API token instead of a browser sign-in.
 */
enum class Service(val id: String) {
    GOOGLE("google"),
    NOTION("notion"),
    CLICKUP("clickup"),
    TOGGL("toggl");

    /** ClickUp and Toggl tokens don't expire and can't be renewed. */
    val refreshes: Boolean get() = this == GOOGLE || this == NOTION

    /** Notion, ClickUp and Toggl are kept by the Planner server per main Google account ([TokenServer]). */
    val linked: Boolean get() = this != GOOGLE

    companion object {
        fun of(id: String?): Service? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The sign-in server (`worker/`, https://planner.wim.to) holds the client secrets, which can't
 * be kept inside an app. Flow (spec section 1):
 *  1. Make a random verifier and open [startUrl] with sha256(verifier) in the browser.
 *  2. The service comes back to the app as `planner://auth?service=…&code=…&state=…`
 *     (`planner-debug://` for the Dev build).
 *  3. POST code, state and verifier to `/auth/<service>/token`. Another app that catches the
 *     link can't do this: it doesn't have the verifier.
 *  4. Renew the main Google account's tokens with `/auth/google/refresh`. Extra Google accounts and
 *     the Notion, ClickUp and Toggl accounts are handed to the server (`/tokens`, [TokenServer]),
 *     which renews Google and Notion itself.
 */
object AuthServer {
    const val URL = "https://planner.wim.to"

    /** Which app link the server sends the browser back to: the Dev build has its own. */
    fun platform(packageName: String): String = if (packageName.endsWith(".debug")) "android-debug" else "android"

    /** [extra]: an extra Google account; the server asks for fewer scopes, so it can't act as a Planner account. */
    fun startUrl(service: Service, platform: String, challenge: String, base: String = URL, extra: Boolean = false): String =
        "$base/auth/${service.id}/start?platform=${enc(platform)}&challenge=${enc(challenge)}" + if (extra && service == Service.GOOGLE) "&extra=1" else ""

    /**
     * The challenge of the sign-in that the `state` of an answer belongs to: the server's state is
     * `base64url(json).signature` and the json's `c` is the challenge it was started with
     * (worker/src/oauth.js, `signState`). Null when [state] can't be read that way.
     */
    fun challengeOf(state: String?): String? = runCatching {
        val json = String(Base64.getUrlDecoder().decode(state!!.substringBefore('.')), Charsets.UTF_8)
        PlannerJson.parseToJsonElement(json).jsonObject.s("c")
    }.getOrNull()

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
}

/** A random verifier (43 chars) and its sha256 challenge, both base64url without padding. */
data class Pkce(val verifier: String, val challenge: String) {
    companion object {
        private val random = SecureRandom()
        private val encoder = Base64.getUrlEncoder().withoutPadding()

        fun create(): Pkce {
            val verifier = encoder.encodeToString(ByteArray(32).also(random::nextBytes))
            return Pkce(verifier, challengeFor(verifier))
        }

        fun challengeFor(verifier: String): String =
            encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    }
}

/** What a sign-in or renewal gave. [expiresAt] is epoch ms, null when the token doesn't expire. */
data class Tokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAt: Long?,
    val workspaceName: String? = null,
    /** Notion: the workspace and bot of the connection (the server's account key is the workspace). */
    val workspaceId: String? = null,
    val botId: String? = null,
)

sealed interface AuthResult {
    data class Success(val tokens: Tokens) : AuthResult

    /** The service refused (code used, refresh token revoked; the server answers 400): sign in again. */
    data class Refused(val error: String) : AuthResult

    /** The server, the service's rate limit (429) or the network had trouble: keep what we have and try later. */
    data class Failed(val message: String) : AuthResult
}

interface AuthApi {
    suspend fun exchange(service: Service, code: String, state: String, verifier: String): AuthResult

    suspend fun refresh(service: Service, refreshToken: String): AuthResult

    /** Android's own Google sign-in: the web client id and scopes to ask Google Play services for; null when the server can't say. */
    suspend fun nativeConfig(): NativeSignIn? = null

    /** Swaps the one-time code Google Play services gave for the main account's tokens (`/auth/google/native`). */
    suspend fun exchangeNative(code: String): AuthResult = AuthResult.Failed("unsupported")
}

/** What the phone asks Google Play services for in a sign-in without the browser ([AuthApi.nativeConfig]). */
data class NativeSignIn(val clientId: String, val scopes: List<String>)

class AuthClient(private val http: HttpTransport, private val baseUrl: String = AuthServer.URL, private val clock: () -> Long = System::currentTimeMillis) : AuthApi {
    override suspend fun exchange(service: Service, code: String, state: String, verifier: String): AuthResult =
        post("/auth/${service.id}/token", jsonOf("code" to code, "state" to state, "verifier" to verifier))

    override suspend fun refresh(service: Service, refreshToken: String): AuthResult =
        post("/auth/${service.id}/refresh", jsonOf("refresh_token" to refreshToken))

    override suspend fun nativeConfig(): NativeSignIn? = try {
        val r = http.send("GET", "$baseUrl/auth/google/native", emptyMap(), null)
        val data = runCatching { PlannerJson.parseToJsonElement(r.body).jsonObject }.getOrNull()
        val id = data.s("client_id")
        val scopes = data.a("scopes").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        if (r.code == 200 && !id.isNullOrBlank() && scopes.isNotEmpty()) NativeSignIn(id, scopes) else null
    } catch (e: java.io.IOException) {
        null
    }

    override suspend fun exchangeNative(code: String): AuthResult = post("/auth/google/native", jsonOf("code" to code))

    private suspend fun post(path: String, body: JsonObject): AuthResult = try {
        val r = http.send("POST", "$baseUrl$path", mapOf("Content-Type" to "application/json"), body.toString())
        parse(r.code, r.body, clock())
    } catch (e: java.io.IOException) {
        AuthResult.Failed(e.message ?: "network")
    }

    companion object {
        /** Turns the server's answer into an [AuthResult]: only a 400 is a refusal, every other error is temporary. */
        fun parse(status: Int, body: String, now: Long): AuthResult {
            val data = runCatching { PlannerJson.parseToJsonElement(body).jsonObject }.getOrNull()
            val access = data.s("access_token")
            if (status == 200 && !access.isNullOrBlank()) {
                val expires = data.l("expires_in")?.takeIf { it > 0 }
                return AuthResult.Success(
                    Tokens(
                        access,
                        data.s("refresh_token"),
                        expires?.let { now + it * 1000 },
                        // Google's answer names the account by its e-mail; Notion's by the workspace.
                        data.s("workspace_name") ?: data.s("email"),
                        data.s("workspace_id"),
                        data.s("bot_id"),
                    ),
                )
            }
            val error = data.s("error_description") ?: data.s("error") ?: "HTTP $status"
            return if (status == 400) AuthResult.Refused(error) else AuthResult.Failed(error)
        }
    }
}
