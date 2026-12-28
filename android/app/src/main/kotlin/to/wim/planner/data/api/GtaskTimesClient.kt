package to.wim.planner.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.l
import to.wim.planner.data.model.s

/** A failed call to the Planner server's Google Tasks times: [status] 0 = no answer, [code] the server's error. */
class GtaskTimesException(val status: Int, val code: String?, val google: String?, message: String, val expired: List<String>? = null) : Exception(message) {
    val kind: GttError get() = GtaskTimes.errorKey(code, status)
}

/** What connecting came to: how many tasks Google gave and how many of them have a time. */
data class GttConnected(val tasks: Int, val timed: Int)

/**
 * `https://planner.wim.to/gtasktimes/…` (worker/src/gtasktimes.js), with the main Google access
 * token as bearer: Google Tasks times, the real day and time of Google Tasks tasks.
 */
class GtaskTimesClient(private val caller: ServiceCaller, private val base: String = AuthServer.URL) {
    /** [lists]: the Tasks API ids of Planner's Google Tasks sources, so the server can check the sign-in belongs to one of them. */
    suspend fun connect(email: String, token: String, lists: List<String>): GttConnected {
        val body = jsonOf("email" to email.trim(), "token" to GtaskTimes.cleanToken(token), "lists" to JsonArray(lists.map(::JsonPrimitive)))
        val r = call("POST", "connect", body)
        return GttConnected((r.l("tasks") ?: 0).toInt(), (r.l("timed") ?: 0).toInt())
    }

    /** Forgets one Google account's connection, by its [email]. */
    suspend fun disconnect(email: String) {
        call("DELETE", "connect?email=" + java.net.URLEncoder.encode(email, "UTF-8"), null)
    }

    /** `{connected: false}` or `{connected: true, email, tasks}`; 410 when Google no longer accepts the sign-in. */
    suspend fun tasks(): JsonObject = call("GET", "tasks", null)

    /** Sets a task's day and time in Google ([time] null: a whole day), [tz] the device's time zone. */
    suspend fun setTime(id: String, date: String, time: String?, tz: String, email: String? = null) {
        call("PUT", "time", jsonOf("id" to id, "date" to date, "time" to time, "tz" to tz, *withEmail(email)))
    }

    /** Sets a task's deadline in Google ([date] `YYYY-MM-DD`, null removes it), [tz] the device's time zone. */
    suspend fun setDeadline(id: String, date: String?, tz: String, email: String? = null) {
        call("PUT", "deadline", jsonOf("id" to id, "date" to date, "tz" to tz, *withEmail(email)))
    }

    /**
     * Ticks one occurrence of a repeating task off in Google, or opens it again ([version]: what the
     * tick answered). The rest of the series stays; the server checks that. The occurrence's version.
     */
    suspend fun setDone(id: String, done: Boolean, email: String? = null, version: Long? = null): Long? {
        val more = if (version != null) arrayOf<Pair<String, Any?>>("version" to version) else emptyArray()
        return call("PUT", "done", jsonOf("id" to id, "done" to done, *withEmail(email), *more)).l("version")
    }

    /** The Google account the task is in, so the server reads that one first. */
    private fun withEmail(email: String?): Array<Pair<String, Any?>> = if (email != null) arrayOf("email" to email) else emptyArray()

    private suspend fun call(method: String, path: String, body: JsonObject?): JsonObject = try {
        caller.obj(method, "$base/gtasktimes/$path", body)
    } catch (e: ApiException) {
        val o = runCatching { PlannerJson.parseToJsonElement(e.body) as? JsonObject }.getOrNull()
        val expired = (o?.get("expired") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        throw GtaskTimesException(e.code, o.s("error"), o.s("google"), e.message ?: "HTTP ${e.code}", expired)
    }
}
