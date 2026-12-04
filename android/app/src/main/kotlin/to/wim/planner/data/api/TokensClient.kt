package to.wim.planner.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.auth.NewAccount
import to.wim.planner.data.auth.ServerResult
import to.wim.planner.data.auth.ServerToken
import to.wim.planner.data.auth.ServerTokens
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.auth.TokenServer
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.l
import to.wim.planner.data.model.s
import java.io.IOException

/**
 * `https://planner.wim.to/tokens` (spec section 3, "Connections"): the extra Google accounts and
 * the Notion, ClickUp and Toggl accounts per main Google account, with its access token as
 * bearer. The server never hands out a refresh token.
 */
class TokensClient(private val http: HttpTransport, private val base: String = AuthServer.URL) : TokenServer {
    override suspend fun list(google: String): ServerResult<ServerTokens> =
        call("GET", "/tokens", google, null) { parseList(it) }

    override suspend fun add(google: String, service: Service, account: NewAccount, now: Long): ServerResult<ServerToken> =
        call("POST", "/tokens/${service.id}", google, addBody(account, now)) { parseToken(it, null) }

    override suspend fun upload(google: String, service: Service, acct: String, account: StoredAccount, now: Long): ServerResult<ServerToken> =
        call("PUT", path(service, acct), google, uploadBody(service, account, now)) { parseToken(it, acct) }

    override suspend fun refresh(google: String, service: Service, acct: String, failedToken: String?): ServerResult<ServerToken> =
        call("POST", path(service, acct) + "/refresh", google, jsonOf("access_token" to failedToken)) { parseToken(it, acct) }

    override suspend fun delete(google: String, service: Service, acct: String): ServerResult<Unit> =
        call("DELETE", path(service, acct), google, null) { }

    private fun path(service: Service, acct: String) = "/tokens/${service.id}/$acct"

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
        val o = runCatching { PlannerJson.parseToJsonElement(r.body) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
        return when (r.code) {
            200 -> parse(o)?.let { ServerResult.Ok(it) } ?: ServerResult.Failed("invalid answer")
            401 -> ServerResult.Unauthorized
            409 -> ServerResult.Conflict(o.s("error") ?: "conflict")
            410 -> ServerResult.Gone
            else -> ServerResult.Failed("HTTP ${r.code}")
        }
    }

    companion object {
        private fun expiresIn(expiresAt: Long?, now: Long) = expiresAt?.let { maxOf(1L, (it - now + 500) / 1000) }

        /** What POST /tokens/<service> gets: the token answer from /auth/<service>/token, who it is and its label. */
        fun addBody(account: NewAccount, now: Long): JsonObject = jsonOf(
            "access_token" to account.tokens.accessToken,
            "refresh_token" to account.tokens.refreshToken,
            "expires_in" to expiresIn(account.tokens.expiresAt, now),
            "workspace_id" to account.tokens.workspaceId,
            "bot_id" to account.tokens.botId,
            "workspace_name" to account.label,
            "account_key" to account.accountKey,
        )

        /** What PUT /tokens/<service>[/<acct>] gets for an older sign-in of this phone. */
        fun uploadBody(service: Service, account: StoredAccount, now: Long): JsonObject = jsonOf(
            "access_token" to account.accessToken,
            "refresh_token" to account.refreshToken,
            "expires_in" to expiresIn(account.expiresAt, now),
            // The older ClickUp label is the user's name, not a workspace; Toggl's is the e-mail (and its token is the API token).
            "workspace_name" to if (service == Service.NOTION || service == Service.TOGGL) account.label else null,
        )

        /** One account; [acct] is the id the call was for when the answer leaves it out. */
        fun parseToken(o: JsonObject?, acct: String?): ServerToken? {
            val access = o.s("access_token")
            if (access.isNullOrBlank()) return null
            val id = o.s("acct")?.takeIf(Accounts::isAcct) ?: acct ?: Accounts.FIRST
            return ServerToken(access, o.l("expires_at"), o.s("workspace_name"), id)
        }

        /** The server's list, or null for an answer without one (which must not empty this phone's accounts). */
        fun parseList(o: JsonObject): ServerTokens? {
            val lists = o["accounts"] as? JsonObject ?: return null
            val accounts = Service.entries.associateWith { service ->
                (lists[service.id] as? JsonArray).orEmpty()
                    .mapNotNull { e -> (e as? JsonObject)?.takeIf { Accounts.isAcct(it.s("acct")) && it.s("acct") != Accounts.MAIN } }
                    .mapNotNull { parseToken(it, null) }
                    .distinctBy { it.acct }
            }
            val expired = (o["expiredAccounts"] as? JsonArray).orEmpty().mapNotNull { e ->
                val x = e as? JsonObject ?: return@mapNotNull null
                val service = Service.of(x.s("service")) ?: return@mapNotNull null
                val acct = x.s("acct")?.takeIf(Accounts::isAcct) ?: return@mapNotNull null
                service to acct
            }.toSet()
            return ServerTokens(accounts, expired)
        }
    }
}
