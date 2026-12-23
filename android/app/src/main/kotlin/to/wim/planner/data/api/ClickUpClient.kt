package to.wim.planner.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.AccountIdentity
import to.wim.planner.data.auth.Identity
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.ClickUpSource
import to.wim.planner.data.model.CuHook
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.TaskSource
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.PlanValues
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.ServiceHooks
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.a
import to.wim.planner.data.model.b
import to.wim.planner.data.model.l
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
data class CuNode(val id: String, val name: String, val level: String, val team: String)

@Serializable
data class CuStatus(val name: String, val type: String, val color: String? = null)

@Serializable
data class CuUser(val id: String, val name: String, val timezone: String? = null, val email: String? = null)

/** ClickUp API v2 (spec section 2). Header `Authorization: <token>` (no "Bearer"). */
class ClickUpClient(private val caller: ServiceCaller, private val base: String = BASE) {
    /** The same client for another account of the service (null = the default account). */
    fun account(acct: String?): ClickUpClient = ClickUpClient(caller.forAccount(acct), base)

    suspend fun user(): CuUser {
        val u = caller.obj("GET", "$base/user").o("user")
        return parseUser(u)
    }

    suspend fun teams(): List<CuNode> = caller.obj("GET", "$base/team").a("teams").mapNotNull { node(it, "workspace", null) }

    suspend fun spaces(team: String): List<CuNode> =
        caller.obj("GET", "$base/team/$team/space?archived=false").a("spaces").mapNotNull { node(it, "space", team) }

    suspend fun folders(team: String, space: String): List<CuNode> =
        caller.obj("GET", "$base/space/$space/folder?archived=false").a("folders").mapNotNull { node(it, "folder", team) }

    suspend fun folderLists(team: String, folder: String): List<CuNode> =
        caller.obj("GET", "$base/folder/$folder/list?archived=false").a("lists").mapNotNull { node(it, "list", team) }

    suspend fun spaceLists(team: String, space: String): List<CuNode> =
        caller.obj("GET", "$base/space/$space/list?archived=false").a("lists").mapNotNull { node(it, "list", team) }

    suspend fun statuses(listId: String): List<CuStatus> =
        caller.obj("GET", "$base/list/$listId").a("statuses").mapNotNull { s ->
            val o = s as? JsonObject ?: return@mapNotNull null
            CuStatus(o.s("status") ?: return@mapNotNull null, o.s("type") ?: "custom", o.s("color"))
        }

    suspend fun listMembers(listId: String): List<Person> =
        caller.obj("GET", "$base/list/$listId/member").a("members").mapNotNull { m ->
            val o = m as? JsonObject ?: return@mapNotNull null
            Person(o.s("id") ?: o.l("id")?.toString() ?: return@mapNotNull null, o.s("username") ?: o.s("email").orEmpty(), o.s("email"))
        }

    /** The tasks of a source (subtasks=true): open ones, or with [ClickUpSource.openOnly] off closed ones too; all pages. */
    suspend fun tasks(source: ClickUpSource, me: String?): List<JsonObject> = sourceTasks(source, me, "")

    /**
     * The done (and closed) tasks of a source changed since [since] (ms), all pages, for the summary
     * on top of Taken ([Stats]); also when the source loads open tasks only.
     */
    suspend fun doneTasks(source: ClickUpSource, me: String?, since: Long): List<JsonObject> =
        sourceTasks(source.copy(openOnly = false), me, "&date_updated_gt=$since")

    /**
     * A source chosen on the PC or the website has no [ClickUpSource.team]: a list is then read by its
     * own address, a space or folder in every workspace of the account (lib/clickup.js `acrossTeams`).
     */
    private suspend fun sourceTasks(source: ClickUpSource, me: String?, more: String): List<JsonObject> {
        val team = if (source.level == "workspace") source.id else source.team
        return when {
            team != null -> pages("$base/team/$team/task?" + query(source, me) + more)
            source.level == "list" -> pages("$base/list/${enc(source.id)}/task?" + query(source.copy(level = "workspace"), me) + more)
            else -> acrossTeams(teams()) { pages("$base/team/${it.id}/task?" + query(source, me) + more) }
        }
    }

    private suspend fun pages(url: String): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var page = 0
        while (page < 20) {
            val r = caller.obj("GET", "$url&page=$page")
            r.a("tasks").forEach { (it as? JsonObject)?.let(out::add) }
            // 100 tasks a page; without last_page a full page may have more.
            if (r.b("last_page") == true || r.a("tasks").size < 100) break
            page++
        }
        return out
    }

    /**
     * What [read] gives for every workspace, together: one that refuses the space or folder is skipped.
     * Anything else (no connection, too many requests, ClickUp itself down) is thrown, as is a refusal
     * by all of them: a shorter list would look like the whole one.
     */
    private suspend fun <T> acrossTeams(teams: List<CuNode>, read: suspend (CuNode) -> List<T>): List<T> {
        val out = mutableListOf<T>()
        var refused: ApiException? = null
        var answered = false
        for (team in teams) {
            try {
                out += read(team)
                answered = true
            } catch (e: ApiException) {
                if (e.code !in REFUSED) throw e
                refused = e
            }
        }
        refused?.takeIf { !answered }?.let { throw it }
        return out
    }

    suspend fun task(id: String): JsonObject = caller.obj("GET", "$base/task/$id")

    /** One task with its description (markdown), checklists, subtasks and attachments, for the task form. */
    suspend fun taskDetails(id: String): JsonObject =
        caller.obj("GET", "$base/task/$id?include_markdown_description=true&include_subtasks=true")

    /** A new task in a list (quick add). */
    suspend fun createTask(listId: String, fields: JsonObject): JsonObject = caller.obj("POST", "$base/list/$listId/task", fields)

    suspend fun updateTask(id: String, fields: JsonObject): JsonObject = caller.obj("PUT", "$base/task/$id", fields)

    /** Deletes a task in ClickUp (the task screen's Verwijderen). */
    suspend fun deleteTask(id: String) {
        caller.call("DELETE", "$base/task/${enc(id)}")
    }

    /** The webhooks this account made in a workspace (ClickUp shows no one else's). */
    suspend fun webhooks(team: String): List<CuHook> =
        caller.obj("GET", "$base/team/$team/webhook").a("webhooks").mapNotNull { parseHook(it as? JsonObject) }

    suspend fun createWebhook(team: String, endpoint: String, location: Pair<String, String>?) {
        caller.call("POST", "$base/team/$team/webhook", hookBody(endpoint, location))
    }

    /** ClickUp suspends a hook after many failed sends; this switches it on again. */
    suspend fun reactivateWebhook(hook: CuHook) {
        caller.call("PUT", "$base/webhook/${hook.id}", hookBody(hook.endpoint, null, status = "active"))
    }

    suspend fun deleteWebhook(id: String) {
        caller.call("DELETE", "$base/webhook/$id")
    }

    companion object {
        const val BASE = "https://api.clickup.com/api/v2"

        /** What a workspace answers for a space, folder or list that is not its own. */
        private val REFUSED = setOf(400, 401, 403, 404)

        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

        fun parseHook(o: JsonObject?): CuHook? {
            val id = o.s("id") ?: return null
            val endpoint = o.s("endpoint") ?: return null
            val status = o.o("health").s("status")
            return CuHook(id, endpoint, o.s("space_id"), o.s("folder_id"), o.s("list_id"), active = status == null || status == "active")
        }

        fun hookBody(endpoint: String, location: Pair<String, String>?, status: String? = null): JsonObject {
            val m = linkedMapOf<String, JsonElement>(
                "endpoint" to JsonPrimitive(endpoint),
                "events" to JsonArray(ServiceHooks.CLICKUP_EVENTS.map(::JsonPrimitive)),
            )
            location?.let { (key, id) -> m[key] = id.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(id) }
            status?.let { m["status"] = JsonPrimitive(it) }
            return JsonObject(m)
        }

        fun parseUser(u: JsonObject?): CuUser =
            CuUser(u.s("id") ?: u.l("id")?.toString().orEmpty(), u.s("username").orEmpty(), u.s("timezone"), u.s("email"))

        fun query(source: ClickUpSource, me: String?): String {
            val parts = mutableListOf("include_closed=${!source.openOnly}", "subtasks=true")
            when (source.level) {
                "space" -> parts += "space_ids%5B%5D=${enc(source.id)}"
                "folder" -> parts += "project_ids%5B%5D=${enc(source.id)}"
                "list" -> parts += "list_ids%5B%5D=${enc(source.id)}"
            }
            if (source.mine && me != null) parts += "assignees%5B%5D=${enc(me)}"
            return parts.joinToString("&")
        }

        private fun node(e: JsonElement, level: String, team: String?): CuNode? {
            val o = e as? JsonObject ?: return null
            val id = o.s("id") ?: return null
            return CuNode(id, o.s("name").orEmpty(), level, team ?: id)
        }

        /**
         * A task's deadline as a day. ClickUp stores date-only due dates at 00:00 or 04:00 in the
         * account's time zone, so the day is read in [zone] (the account's).
         */
        fun dueDay(dueMs: Long?, zone: ZoneId): LocalDate? = dueMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

        /**
         * A due date with a time as that moment, null for a whole day. ClickUp doesn't say which it is
         * in what it answers: a whole day is 00:00 or 04:00 in the account's [zone] (as `dueFromClickUp`
         * in lib/clickup.js).
         */
        fun dueMoment(dueMs: Long?, zone: ZoneId): String? {
            val at = dueMs?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: return null
            return if (at.minute == 0 && (at.hour == 0 || at.hour == 4)) null else Dates.offsetIso(dueMs, zone)
        }

        /**
         * Fields to set the due date to a planning ([TaskSource.PLANNING] sources): a whole day, or the
         * start moment of a timed one.
         */
        /** A new task's assignee: the signed-in person, always (Wim, 2026-12-12); nothing without a known user. Same rule as lib/clickup.js. */
        fun assigneeFields(userId: String?): Map<String, JsonElement> =
            if (userId.isNullOrBlank()) emptyMap() else mapOf("assignees" to JsonArray(listOf(userId.toLongOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(userId))))

        fun planFields(ps: String?, zone: ZoneId): JsonObject {
            if (ps == null) return dueFields(null, zone)
            if (Dates.isDateOnly(ps)) return dueFields(LocalDate.parse(ps.take(10)), zone)
            val ms = Dates.parse(ps, zone) ?: return dueFields(null, zone)
            return JsonObject(mapOf("due_date" to JsonPrimitive(ms), "due_date_time" to JsonPrimitive(true)))
        }

        /**
         * Fields to set a due date in the account's zone (or clear it): a whole day, or with
         * [minuteOfDay] that moment (`due_date_time` true).
         */
        fun dueFields(day: LocalDate?, zone: ZoneId, minuteOfDay: Int? = null): JsonObject = if (day == null) {
            JsonObject(mapOf("due_date" to kotlinx.serialization.json.JsonNull, "due_date_time" to JsonPrimitive(false)))
        } else if (minuteOfDay != null) {
            JsonObject(mapOf("due_date" to JsonPrimitive(Dates.at(day, minuteOfDay, zone)), "due_date_time" to JsonPrimitive(true)))
        } else {
            val ms = day.atTime(4, 0).atZone(zone).toInstant().toEpochMilli()
            JsonObject(mapOf("due_date" to JsonPrimitive(ms), "due_date_time" to JsonPrimitive(false)))
        }

        fun parseTask(o: JsonObject, source: ClickUpSource, projectId: String, plan: PlanValues?, accountZone: ZoneId): Task? {
            val id = o.s("id") ?: return null
            val st = o.o("status")
            val type = st.s("type") ?: "open"
            // Closed tasks only from a source that loads them ("Alleen onvoltooide taken" off).
            if ((type == "closed" || type == "done") && source.openOnly) return null
            val due = o.l("due_date")
            val dueDay = dueDay(due, accountZone)
            val moment = dueMoment(due, accountZone)
            return Task(
                id = "cu:$id",
                kind = SourceKind.CLICKUP,
                url = o.s("url") ?: "https://app.clickup.com/t/$id",
                projectId = projectId,
                sourceKey = source.key,
                title = o.s("name").orEmpty(),
                status = st.s("status"),
                statusGroup = when (type) {
                    "open" -> "to_do"
                    "closed", "done" -> type
                    else -> "in_progress"
                },
                statusColor = st.s("color"),
                planProp = "planner",
                deadlineProp = "due_date",
                ps = plan?.ps,
                pe = plan?.pe,
                deadline = dueDay?.toString(),
                deadlineFull = moment ?: dueDay?.toString(),
                people = o.a("assignees").mapNotNull { a ->
                    val x = a as? JsonObject ?: return@mapNotNull null
                    Person(x.s("id") ?: x.l("id")?.toString() ?: return@mapNotNull null, x.s("username") ?: x.s("email").orEmpty(), x.s("email"))
                },
                listId = o.o("list").s("id"),
                priority = o.o("priority").s("priority"),
                tags = o.a("tags").mapNotNull { (it as? JsonObject).s("name")?.takeIf { n -> n.isNotEmpty() } },
                doneAt = o.l("date_done") ?: o.l("date_closed"),
                // The date to the minute.
                seen = jsonOf("name" to o.s("name").orEmpty(), "status" to st.s("status").orEmpty(), "due_date" to due, "due_date_time" to true),
            )
        }
    }
}

/**
 * Who a new ClickUp sign-in is (`GET user` with the fresh token): its user id is the server's
 * account key and its e-mail the label (spec "Several accounts per connection"). The other
 * services need no lookup.
 */
class ClickUpIdentity(private val http: HttpTransport, private val base: String = ClickUpClient.BASE) : AccountIdentity {
    override suspend fun identify(service: Service, token: String): Identity? {
        if (service != Service.CLICKUP) return null
        val r = try {
            http.send("GET", "$base/user", mapOf("Authorization" to token, "Accept" to "application/json"), null)
        } catch (e: java.io.IOException) {
            throw ApiException(Service.CLICKUP, 0, e.message ?: "network")
        }
        if (r.code !in 200..299) throw ApiException(Service.CLICKUP, r.code, "HTTP ${r.code}", r.body)
        val user = ClickUpClient.parseUser((runCatching { PlannerJson.parseToJsonElement(r.body) }.getOrNull() as? JsonObject).o("user"))
        if (user.id.isBlank()) throw ApiException(Service.CLICKUP, r.code, "invalid answer", r.body)
        return Identity(user.id, user.email ?: user.name.ifBlank { null })
    }
}
