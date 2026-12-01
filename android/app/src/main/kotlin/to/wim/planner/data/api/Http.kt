package to.wim.planner.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.s
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HttpResponse(val code: Int, val body: String)

/** One HTTP call. An interface so the API clients are tested with a fake on the JVM. */
interface HttpTransport {
    suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse
}

class OkHttpTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) : HttpTransport {
    private val json = "application/json; charset=utf-8".toMediaType()

    override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse =
        withContext(Dispatchers.IO) {
            val b = Request.Builder().url(url)
            headers.forEach { (k, v) -> b.header(k, v) }
            val reqBody = body?.toRequestBody(json) ?: if (method in setOf("POST", "PUT", "PATCH")) "".toRequestBody(json) else null
            b.method(method, reqBody)
            val response = client.newCall(b.build()).await()
            response.use { HttpResponse(it.code, it.body.string()) }
        }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = cont.resume(response)

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}

/** A service answered with an error. [code] 0 = no answer (network). */
class ApiException(val service: Service?, val code: Int, message: String, val body: String = "") : Exception(message) {
    val offline: Boolean get() = code == 0
    val notFound: Boolean get() = code == 404 || code == 410

    /** Toggl: 402 or 429, too many calls (the free plan allows about 30 an hour). */
    val rateLimited: Boolean get() = service == Service.TOGGL && (code == 402 || code == 429)
}

/**
 * Calls one service with the bearer token of one of its accounts ([acct], null = the default one:
 * the main Google account, or account "0"): renews the token and retries once after a 401
 * (spec section 1). Answers are parsed as JSON.
 */
class ServiceCaller(
    private val http: HttpTransport,
    private val accounts: Accounts,
    private val service: Service,
    private val authHeader: (String) -> Pair<String, String> = { "Authorization" to "Bearer $it" },
    private val extraHeaders: Map<String, String> = emptyMap(),
    /** The answers that count as "the token was refused" and renew it (Toggl answers 403 as well). */
    private val refusedCodes: Set<Int> = setOf(401),
    private val acct: String? = null,
) {
    /** The same calls with another account of the service. */
    fun forAccount(acct: String?): ServiceCaller =
        if (acct == this.acct) this else ServiceCaller(http, accounts, service, authHeader, extraHeaders, refusedCodes, acct)

    suspend fun call(method: String, url: String, body: JsonElement? = null): JsonElement? {
        val token = accounts.token(service, acct)
        var r = send(method, url, body, token)
        if (r.code in refusedCodes) {
            val fresh = accounts.refresh(service, token, acct) ?: throw ApiException(service, r.code, errorText(r), r.body)
            r = send(method, url, body, fresh)
        }
        if (r.code !in 200..299) throw ApiException(service, r.code, errorText(r), r.body)
        if (r.body.isBlank()) return null
        return runCatching { PlannerJson.parseToJsonElement(r.body) }.getOrNull()
    }

    suspend fun obj(method: String, url: String, body: JsonElement? = null): JsonObject =
        call(method, url, body) as? JsonObject ?: JsonObject(emptyMap())

    private suspend fun send(method: String, url: String, body: JsonElement?, token: String): HttpResponse = try {
        http.send(method, url, extraHeaders + authHeader(token) + ("Accept" to "application/json"), body?.toString())
    } catch (e: IOException) {
        throw ApiException(service, 0, e.message ?: "network")
    }

    private fun errorText(r: HttpResponse): String {
        val o = runCatching { PlannerJson.parseToJsonElement(r.body) as? JsonObject }.getOrNull()
        return o.s("message") ?: o.s("err") ?: (o?.get("error") as? JsonObject).s("message") ?: o.s("error") ?: "HTTP ${r.code}"
    }
}
