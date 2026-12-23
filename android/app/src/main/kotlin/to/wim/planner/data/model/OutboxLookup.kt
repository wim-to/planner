package to.wim.planner.data.model

import java.net.URLEncoder
import java.time.Instant
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Finds the item of a create whose answer was lost: Notion, ClickUp and Google Tasks give no way
 * to send a create twice safely, so [Outbox] looks for the item before it makes it again. The same
 * rules as windows/src/lib/outbox.js (lookupRequest, isMadeFrom, isLikelyFrom).
 */
object OutboxLookup {
    /** The item is looked for among those made this much before the try (this phone's clock may be ahead) ... */
    private const val BEFORE_MS = 2 * 60_000L

    /** ... and after it (the clock is behind, or the service was slow). */
    private const val AFTER_MS = 5 * 60_000L

    /** A request is given up after 30 seconds; one that arrived did so within this time. */
    const val TRY_MS = 35_000L

    /** Lists longer than this many pages are not read to the end. */
    const val PAGES = 5

    private const val DAY_MS = 24 * 3_600_000L
    private const val MINUTE_MS = 60_000L

    /** The request that lists the items made around [at], where the create [req] may have landed; null when there is no such list. */
    fun request(service: String, req: OutboxRequest, at: Long): OutboxRequest? {
        val from = at - BEFORE_MS
        val to = at + AFTER_MS
        return when (service) {
            "notion" -> {
                val db = (req.body as? JsonObject).o("parent").s("database_id") ?: return null
                fun created(op: String, ms: Long) = JsonObject(
                    mapOf("timestamp" to JsonPrimitive("created_time"), "created_time" to JsonObject(mapOf(op to JsonPrimitive(Instant.ofEpochMilli(ms).toString())))),
                )
                val filter = JsonObject(mapOf("and" to JsonArray(listOf(created("on_or_after", from), created("on_or_before", to)))))
                OutboxRequest("POST", "databases/$db/query", body = JsonObject(mapOf("filter" to filter, "page_size" to JsonPrimitive(100))), acct = req.acct)
            }
            "clickup" -> OutboxRequest(
                "GET",
                req.path,
                mapOf("include_closed" to "true", "subtasks" to "true", "date_created_gt" to "$from", "date_created_lt" to "$to", "page" to "0"),
                acct = req.acct,
            )
            "gtasks" -> OutboxRequest(
                "GET",
                req.path,
                mapOf("updatedMin" to Instant.ofEpochMilli(from).toString(), "showCompleted" to "true", "showHidden" to "true", "maxResults" to "100"),
                acct = req.acct,
            )
            else -> null
        }
    }

    /** The next page after the answer [data] to [req], or null after the last one. */
    fun next(service: String, req: OutboxRequest, data: JsonObject?): OutboxRequest? = when (service) {
        "notion" -> data.s("next_cursor")?.takeIf { data?.get("has_more") == JsonPrimitive(true) }
            ?.let { req.copy(body = JsonObject((req.body as JsonObject) + ("start_cursor" to JsonPrimitive(it)))) }
        "clickup" -> if (data?.get("last_page") == JsonPrimitive(false)) req.copy(query = req.query + ("page" to "${(req.query["page"]?.toIntOrNull() ?: 0) + 1}")) else null
        else -> data.s("nextPageToken")?.let { req.copy(query = req.query + ("pageToken" to it)) }
    }

    /** The items in an answer. */
    fun items(service: String, data: JsonObject?): List<JsonObject> =
        data.a(when (service) { "notion" -> "results"; "clickup" -> "tasks"; else -> "items" }).mapNotNull { it as? JsonObject }

    /**
     * True when [item] (as the service lists it) is what the create [body] made: everything written
     * that reads back the same way must match. Too strict only means an item is made again; too
     * loose would hand a new item's changes to another one.
     */
    fun isMadeFrom(service: String, body: JsonObject?, item: JsonObject): Boolean {
        if (item.s("id") == null) return false
        return when (service) {
            "notion" -> item["archived"] != JsonPrimitive(true) && item["in_trash"] != JsonPrimitive(true) &&
                body.o("properties").orEmpty().all { (k, v) -> OutboxFields.sameProperty(v, item.o("properties")?.get(k)) != false }
            "clickup" -> {
                val status = body.s("status")
                body.s("name").orEmpty().trim() == item.s("name").orEmpty().trim() && near(body, item, "due_date") && near(body, item, "start_date") &&
                    (status.isNullOrEmpty() || status.equals(item.o("status").s("status"), ignoreCase = true))
            }
            "gtasks" -> body.s("title").orEmpty().trim() == item.s("title").orEmpty().trim() &&
                body.s("due").orEmpty().take(DATE_LENGTH) == item.s("due").orEmpty().take(DATE_LENGTH) &&
                body.s("notes").orEmpty() == item.s("notes").orEmpty() &&
                (body.s("status") ?: "needsAction") == item.s("status")
            else -> false
        }
    }

    private const val DATE_LENGTH = 10

    private fun text(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotEmpty() }

    /** ClickUp moves a date without a time to an hour of its own on that day. */
    private fun near(body: JsonObject?, item: JsonObject, key: String): Boolean {
        val want = text(body?.get(key))
        val got = text(item[key])
        if (want == null || got == null) return want == got
        val room = if (body?.get("${key}_time") == JsonPrimitive(true)) MINUTE_MS else DAY_MS
        return abs((want.toLongOrNull() ?: return false) - (got.toLongOrNull() ?: return false)) < room
    }

    /**
     * True when [item] is most likely what the create [body] made and somebody changed it since: it
     * was made around that try ([request]) and still has its title, or the moment it started at. By its
     * title alone only when somebody did change it: else it is another item with the same name.
     */
    fun isLikelyFrom(service: String, body: JsonObject?, item: JsonObject): Boolean {
        if (item.s("id") == null) return false
        if (service == "notion") {
            if (item["archived"] == JsonPrimitive(true) || item["in_trash"] == JsonPrimitive(true)) return false
            val props = body.o("properties").orEmpty()
            val read = item.o("properties")
            // Two entries of the same work, one after the other, have the same title: the start tells them apart.
            val starts = props.mapNotNull { (k, v) -> (v as? JsonObject).o("date").s("start")?.takeIf { 'T' in it }?.let { k to it } }
            val title = props.entries.firstOrNull { (_, v) -> (v as? JsonObject).a("title").any { !(it as? JsonObject).o("text").s("content").isNullOrEmpty() } }
            // Another title and never changed: another item at the same moment, and ours was never made (audit 2026-12-23, round 8).
            val sameTitle = title != null && OutboxFields.sameProperty(title.value, read?.get(title.key)) == true
            val changed = Outbox.stampMs(item["created_time"])?.let { Outbox.changedAfter(service, Outbox.stampMs(item["last_edited_time"]), it) } == true
            if (starts.isNotEmpty()) return starts.any { (k, at) -> OutboxFields.sameMoment(at, read.o(k).o("date").s("start")) } && (title == null || sameTitle || changed)
            return sameTitle && changed
        }
        val name = if (service == "clickup") "name" else "title"
        if (body.s(name).isNullOrBlank() || OutboxFields.same(service, listOf(name), body, item) != true) return false
        // Google Tasks lists what was changed around that time, older tasks too: one more thing must match.
        if (service == "clickup") return (Outbox.stampMs(item["date_updated"]) ?: return false) - (Outbox.stampMs(item["date_created"]) ?: return false) > TRY_MS
        return OutboxFields.same(service, listOf("due"), body, item) == true || (!body.s("notes").isNullOrEmpty() && body.s("notes") == item.s("notes"))
    }

    /** [body] as a change of the item [id] that a create [req] made. */
    fun change(service: String, req: OutboxRequest, body: JsonObject, id: String): OutboxRequest = when (service) {
        "notion" -> OutboxRequest("PATCH", "pages/$id", body = body, acct = req.acct)
        "clickup" -> OutboxRequest("PUT", "task/$id", body = body, acct = req.acct)
        else -> req.copy(method = "PATCH", path = "${req.path.trimEnd('/')}/${URLEncoder.encode(id, "UTF-8")}", body = body)
    }

    /** The fields of a create that a change can write too. */
    fun changeable(service: String, body: JsonElement?): JsonObject {
        val o = (body as? JsonObject).orEmpty()
        return if (service == "notion") JsonObject(mapOf("properties" to JsonObject((o["properties"] as? JsonObject).orEmpty()))) else JsonObject(o - "id")
    }

    /** The delete of the item [id] that the create [req] made after all. */
    fun deletion(service: String, req: OutboxRequest, id: String): OutboxRequest =
        if (service == "notion") OutboxRequest("PATCH", "pages/$id", body = JsonObject(mapOf("archived" to JsonPrimitive(true))), acct = req.acct)
        else OutboxRequest("DELETE", "${req.path}/${URLEncoder.encode(id, "UTF-8")}", acct = req.acct)
}
