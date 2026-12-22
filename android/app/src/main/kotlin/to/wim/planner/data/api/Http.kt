package to.wim.planner.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxResponse
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.s
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [retryAfter]: the Retry-After header, when the service sent one. */
data class HttpResponse(val code: Int, val body: String, val retryAfter: String? = null)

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
            b.method(method, if (reqBody != null && makes(method, url)) OneShot(reqBody) else reqBody)
            val response = client.newCall(b.build()).await()
            response.use { HttpResponse(it.code, it.body.string(), it.header("Retry-After")) }
        }
}

/** Whether a call makes something new: a POST, except Notion's and Google's searches. */
internal fun makes(method: String, url: String) = method == "POST" && url.substringBefore('?').substringAfterLast('/') !in setOf("query", "search")

/**
 * A body OkHttp never sends again by itself. When a connection drops after the call was sent, the
 * service may have done it: sent again silently, a task or a timer would be there twice (audit
 * 2026-12-22, round 9). It is "no answer" instead, and the offline queue looks for the item first.
 */
private class OneShot(private val body: RequestBody) : RequestBody() {
    override fun contentType() = body.contentType()

    override fun contentLength() = body.contentLength()

    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)

    override fun isOneShot() = true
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

    /** Notion refused a database with several data sources, which its API version here can't read. */
    val multiSource: Boolean get() = service == Service.NOTION && (body.contains("multiple_data_sources_for_database") || message.orEmpty().contains("multiple data sources", ignoreCase = true))

    /** Toggl: 402 or 429, too many calls (the free plan allows about 30 an hour). */
    val rateLimited: Boolean get() = service == Service.TOGGL && (code == 402 || code == 429)
}

/**
 * Calls one service with the bearer token of one of its accounts ([acct], null = the default one:
 * the main Google account, or account "0"): renews the token and retries once after a 401
 * (spec section 1). Answers are parsed as JSON. With an [outbox], a write to an item that gets no
 * answer is queued with its account and answered at once (data/model/Outbox.kt), and every call
 * tells the outbox whether the service answered (offline or online).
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
    private val outbox: Outbox? = null,
) {
    /** The account these calls go to (null: the default one). */
    val account: String? get() = acct

    /** The same calls with another account of the service. */
    fun forAccount(acct: String?): ServiceCaller =
        if (acct == this.acct) this else ServiceCaller(http, accounts, service, authHeader, extraHeaders, refusedCodes, acct, outbox)

    /** The same calls with [headers] added to (or replacing) the fixed ones. */
    fun withHeaders(headers: Map<String, String>): ServiceCaller =
        ServiceCaller(http, accounts, service, authHeader, extraHeaders + headers, refusedCodes, acct, outbox)

    /**
     * One call. When the main account changed while it ran, its answer (or its failure) belongs to
     * no one here any more: what asked for it stops, instead of going on in the next account's data.
     */
    suspend fun call(method: String, url: String, body: JsonElement? = null): JsonElement? {
        val at = accounts.session
        val result = runCatching { answer(method, url, body) }
        if (at != accounts.session) throw kotlinx.coroutines.CancellationException("signed out")
        return result.getOrThrow()
    }

    private suspend fun answer(method: String, url: String, body: JsonElement?): JsonElement? {
        val ob = outbox
        val routed = ob?.route(method, url, body)
        if (ob != null && routed != null) {
            val res = ob.request(routed.first, routed.second.copy(acct = acct))
            if (res.status == 0) throw ApiException(service, 0, res.text.ifBlank { "network" })
            if (res.status !in 200..299) throw ApiException(service, res.status, errorText(HttpResponse(res.status, res.text)), res.text)
            return res.data
        }
        val r = exchange(method, url, body)
        if (r.code == 0) throw ApiException(service, 0, r.body.ifBlank { "network" })
        if (r.code !in 200..299) throw ApiException(service, r.code, errorText(r), r.body)
        return parse(r.body)
    }

    suspend fun obj(method: String, url: String, body: JsonElement? = null): JsonObject =
        call(method, url, body) as? JsonObject ?: JsonObject(emptyMap())

    /** One call as the outbox sends it: no answer is status 0, an error answer is returned, not thrown. */
    suspend fun raw(method: String, url: String, body: JsonElement? = null): OutboxResponse {
        val r = exchange(method, url, body)
        return OutboxResponse(r.code, parse(r.body), r.body)
    }

    /** The call with the token, renewed once when refused; code 0 when there was no answer. */
    private suspend fun exchange(method: String, url: String, body: JsonElement?): HttpResponse {
        val at = accounts.session
        // Another main account signed in meanwhile: never sent with that one's token.
        val sendHere: suspend (String) -> HttpResponse = { if (at == accounts.session) send(method, url, body, it) else HttpResponse(0, "") }
        val r = try {
            val token = accounts.token(service, acct)
            val first = sendHere(token)
            if (first.code in refusedCodes) {
                accounts.refresh(service, token, acct)?.let { sendHere(it) } ?: first
            } else {
                first
            }
        } catch (e: IOException) {
            HttpResponse(0, e.message ?: "network")
        }
        outbox?.answered(r.code != 0)
        return r
    }

    /** A long answer (a page of events or tasks) is read off the thread that draws the screen. */
    private suspend fun parse(text: String): JsonElement? = when {
        text.isBlank() -> null
        text.length < OFF_MAIN_CHARS -> runCatching { PlannerJson.parseToJsonElement(text) }.getOrNull()
        else -> withContext(Dispatchers.Default) { runCatching { PlannerJson.parseToJsonElement(text) }.getOrNull() }
    }

    private companion object {
        const val OFF_MAIN_CHARS = 4096
    }

    /** One call, again when the service says it is too busy ([Retry]). */
    private suspend fun send(method: String, url: String, body: JsonElement?, token: String): HttpResponse {
        var attempt = 0
        while (true) {
            val r = http.send(method, url, extraHeaders + authHeader(token) + ("Accept" to "application/json"), body?.toString())
            delay(Retry.waitMs(service, r, attempt++) ?: return r)
        }
    }

    private fun errorText(r: HttpResponse): String {
        val o = runCatching { PlannerJson.parseToJsonElement(r.body) as? JsonObject }.getOrNull()
        return o.s("message") ?: o.s("err") ?: (o?.get("error") as? JsonObject).s("message") ?: o.s("error") ?: "HTTP ${r.code}"
    }
}
