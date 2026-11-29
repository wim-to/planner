package to.wim.planner.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.auth.ServerResult
import to.wim.planner.data.auth.ServerToken
import to.wim.planner.data.auth.ServerTokens
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.auth.TokenServer
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.l
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.io.IOException

/**
 * `https://planner.wim.to/tokens` (spec section 3, "Connections"): the Notion, ClickUp and Toggl sign-ins
 * per Google account, with the Google access token as bearer. The server never hands out a
 * refresh token.
 */
class TokensClient(private val http: HttpTransport, private val base: String = AuthServer.URL) : TokenServer {
    override suspend fun list(google: String): ServerResult<ServerTokens> =
        call("GET", "/tokens", google, null) { parseList(it) }

    override suspend fun upload(google: String, service: Service, account: StoredAccount, now: Long): ServerResult<ServerToken> =
        call("PUT", "/tokens/${service.id}", google, uploadBody(service, account, now)) { parseToken(it) }

    override suspend fun refresh(google: String, service: Service, failedToken: String?): ServerResult<ServerToken> =
        call("POST", "/tokens/${service.id}/refresh", google, jsonOf("access_token" to failedToken)) { parseToken(it) }

    override suspend fun delete(google: String, service: Service): ServerResult<Unit> =
        call("DELETE", "/tokens/${service.id}", google, null) { }

    private suspend fun <T> call(method: String, path: String, google: String, body: JsonObject?, parse: (JsonObject) -> T?): ServerResult<T> {
        val headers = buildMap {
            put("Authorization", "Bearer $google")
            put("Accept", "application/json")
            if (body != null) put("Content-Type", "application/json")
        }
        val r = try {
            http.send(method, "$base$path", headers, body?.toString())
        } catch (e: IOException) {
            return ServerResult.Failed(e.message ?: "network")
        }
        return when (r.code) {
            200 -> {
                val o = runCatching { PlannerJson.parseToJsonElement(r.body) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
                parse(o)?.let { ServerResult.Ok(it) } ?: ServerResult.Failed("invalid answer")
            }
            401 -> ServerResult.Unauthorized
            410 -> ServerResult.Gone
            else -> ServerResult.Failed("HTTP ${r.code}")
        }
    }

    companion object {
        /** What PUT /tokens/<service> gets: the shape of the token answer from /auth/<service>/token. */
        fun uploadBody(service: Service, account: StoredAccount, now: Long): JsonObject = jsonOf(
            "access_token" to account.accessToken,
            "refresh_token" to account.refreshToken,
            "expires_in" to account.expiresAt?.let { maxOf(1L, (it - now + 500) / 1000) },
            // The ClickUp label is the user's name, not a workspace; Toggl's is the e-mail (and its token is the API token).
            "workspace_name" to if (service == Service.NOTION || service == Service.TOGGL) account.label else null,
        )

        fun parseToken(o: JsonObject?): ServerToken? {
            val access = o.s("access_token")
            if (access.isNullOrBlank()) return null
            return ServerToken(access, o.l("expires_at"), o.s("workspace_name"))
        }

        fun parseList(o: JsonObject): ServerTokens {
            val tokens = buildMap {
                for (service in Accounts.LINKED) parseToken(o.o(service.id))?.let { put(service, it) }
            }
            val expired = (o["expired"] as? JsonArray).orEmpty()
                .mapNotNull { Service.of((it as? JsonPrimitive)?.contentOrNull) }
                .toSet()
            return ServerTokens(tokens, expired)
        }
    }
}
