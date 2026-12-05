package to.wim.planner.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.ServiceHooks
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglClientRef
import to.wim.planner.data.model.TogglEdit
import to.wim.planner.data.model.TogglHook
import to.wim.planner.data.model.TogglMe
import to.wim.planner.data.model.TogglProject
import to.wim.planner.data.model.TogglRawEntry
import to.wim.planner.data.model.TogglTask
import to.wim.planner.data.model.TogglWorkspace
import to.wim.planner.data.model.b
import to.wim.planner.data.model.l
import to.wim.planner.data.model.s
import java.io.IOException
import java.net.URLEncoder
import java.util.Base64

/**
 * Toggl Track API v9 (spec "Toggl Track"), with the user's own API token as
 * `Authorization: Basic base64("<token>:api_token")`: reading, starting and stopping a timer, and
 * editing or deleting a time entry. A 402 or 429 is [ApiException.rateLimited]. [caller] is built with
 * [TogglClient.authHeader] and renews on 401 and 403 (it only fetches the server's token again,
 * Toggl tokens don't renew).
 */
class TogglClient(
    private val http: HttpTransport,
    private val caller: ServiceCaller,
    private val base: String = BASE,
) {
    /** The same client for another Toggl account (null = account "0"). */
    fun account(acct: String?): TogglClient = TogglClient(http, caller.forAccount(acct), base)

    /** Checks a key before it is kept: the e-mail of its owner, or [ApiException] (401/403 = refused). */
    suspend fun verify(token: String): TogglMe {
        val r = try {
            http.send("GET", "${base}me", mapOf("Authorization" to authHeader(token).second, "Accept" to "application/json"), null)
        } catch (e: IOException) {
            throw ApiException(Service.TOGGL, 0, e.message ?: "network")
        }
        if (r.code !in 200..299) throw ApiException(Service.TOGGL, r.code, "HTTP ${r.code}", r.body)
        return parseMe(PlannerJson.parseToJsonElement(r.body) as? JsonObject)
            ?: throw ApiException(Service.TOGGL, r.code, "invalid answer", r.body)
    }

    suspend fun me(): TogglMe =
        parseMe(caller.obj("GET", "${base}me")) ?: throw ApiException(Service.TOGGL, 200, "invalid answer")

    suspend fun workspaces(): List<TogglWorkspace> = array("${base}me/workspaces").mapNotNull(Toggl::parseWorkspace)

    suspend fun clients(workspace: Long): List<TogglClientRef> =
        array("${base}workspaces/$workspace/clients").mapNotNull(Toggl::parseClient)

    /** All projects of a workspace: pages of 200 until a page has fewer, at most 10 pages. */
    suspend fun projects(workspace: Long): List<TogglProject> {
        val out = mutableListOf<TogglProject>()
        for (page in 1..Toggl.MAX_PAGES) {
            val items = array("${base}workspaces/$workspace/projects?per_page=${Toggl.PAGE_SIZE}&page=$page")
            items.mapNotNullTo(out, Toggl::parseProject)
            if (items.size < Toggl.PAGE_SIZE) break
        }
        return out
    }

    /** The active tasks of a Toggl project (a paid Toggl feature: the call may be refused). */
    suspend fun tasks(workspace: Long, project: Long): List<TogglTask> =
        array("${base}workspaces/$workspace/projects/$project/tasks").mapNotNull(Toggl::parseTask)

    /** My time entries of every workspace that start in [from, to) (epoch ms), marked as read with [acct]. */
    suspend fun timeEntries(from: Long, to: Long, acct: String = "0"): List<TogglRawEntry> {
        val start = enc(java.time.Instant.ofEpochMilli(from).toString())
        val end = enc(java.time.Instant.ofEpochMilli(to).toString())
        return array("${base}me/time_entries?start_date=$start&end_date=$end").mapNotNull { Toggl.parseEntry(it, acct) }
    }

    /** Saves an edit ([Toggl.editBody]); the answer is the entry as Toggl now has it. */
    suspend fun updateEntry(workspace: Long, id: Long, edit: TogglEdit, running: Boolean, acct: String = "0"): TogglRawEntry =
        Toggl.parseEntry(caller.obj("PUT", "${base}workspaces/$workspace/time_entries/$id", Toggl.editBody(edit, running)), acct)
            ?: throw ApiException(Service.TOGGL, 200, "invalid answer")

    /** Starts a timer ([Toggl.startBody]); the answer is the running entry. */
    suspend fun startEntry(workspace: Long, body: JsonObject, acct: String = "0"): TogglRawEntry =
        Toggl.parseEntry(caller.obj("POST", "${base}workspaces/$workspace/time_entries", body), acct)
            ?: throw ApiException(Service.TOGGL, 200, "invalid answer")

    /** Stops a running timer now; the answer is the stopped entry (null when Toggl sends none). */
    suspend fun stopEntry(workspace: Long, id: Long, acct: String = "0"): TogglRawEntry? =
        (caller.call("PATCH", "${base}workspaces/$workspace/time_entries/$id/stop") as? JsonObject)?.let { Toggl.parseEntry(it, acct) }

    suspend fun deleteEntry(workspace: Long, id: Long) {
        caller.call("DELETE", "${base}workspaces/$workspace/time_entries/$id")
    }

    /** Toggl's webhook subscriptions in a workspace (Webhooks API, same host). */
    suspend fun webhooks(workspace: Long): List<TogglHook> = array("${HOOKS}subscriptions/$workspace").mapNotNull(::parseHook)

    suspend fun createWebhook(workspace: Long, url: String) {
        caller.call("POST", "${HOOKS}subscriptions/$workspace", hookBody(url, enabled = true))
    }

    suspend fun enableWebhook(workspace: Long, hook: TogglHook) {
        caller.call("PUT", "${HOOKS}subscriptions/$workspace/${hook.id}", hookBody(hook.url, enabled = true))
    }

    /** Sends the hook a ping; the Planner server answers it with the validation code, which validates the hook. */
    suspend fun pingWebhook(workspace: Long, hook: TogglHook) {
        caller.call("POST", "${HOOKS}ping/$workspace/${hook.id}")
    }

    suspend fun deleteWebhook(workspace: Long, hook: TogglHook) {
        caller.call("DELETE", "${HOOKS}subscriptions/$workspace/${hook.id}")
    }

    private suspend fun array(url: String): List<JsonObject> {
        val a = caller.call("GET", url) as? JsonArray ?: return emptyList()
        return a.mapNotNull { it as? JsonObject }
    }

    companion object {
        const val BASE = "https://api.track.toggl.com/api/v9/"
        const val HOOKS = "https://api.track.toggl.com/webhooks/api/v1/"

        fun parseHook(o: JsonObject?): TogglHook? {
            val id = o.l("subscription_id") ?: return null
            val url = o.s("url_callback") ?: return null
            return TogglHook(id, url, enabled = o.b("enabled") == true, validated = o.s("validated_at") != null)
        }

        fun hookBody(url: String, enabled: Boolean): JsonObject = JsonObject(
            mapOf(
                "url_callback" to JsonPrimitive(url),
                "description" to JsonPrimitive(ServiceHooks.TOGGL_DESCRIPTION),
                "enabled" to JsonPrimitive(enabled),
                "event_filters" to JsonArray(ServiceHooks.TOGGL_EVENTS.map { JsonObject(mapOf("entity" to JsonPrimitive("time_entry"), "action" to JsonPrimitive(it))) }),
            ),
        )

        fun authHeader(token: String): Pair<String, String> =
            "Authorization" to "Basic " + Base64.getEncoder().encodeToString("$token:api_token".toByteArray(Charsets.UTF_8))

        fun parseMe(o: JsonObject?): TogglMe? {
            val email = o.s("email") ?: return null
            return TogglMe(email, o.l("default_workspace_id")?.takeIf { it > 0 }, o.l("id")?.takeIf { it > 0 })
        }

        private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    }
}
