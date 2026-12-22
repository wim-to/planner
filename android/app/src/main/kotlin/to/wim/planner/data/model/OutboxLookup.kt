package to.wim.planner.data.model

import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime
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
 * rules as windows/src/lib/outbox.js (lookupRequest, isMadeFrom).
 */
object OutboxLookup {
    /** The item is looked for among those made this much before the try (this phone's clock may be ahead) ... */
    private const val BEFORE_MS = 2 * 60_000L

    /** ... and after it (the clock is behind, or the service was slow). */
    private const val AFTER_MS = 5 * 60_000L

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
                body.o("properties").orEmpty().all { (k, v) -> sameProperty(v, item.o("properties")?.get(k) as? JsonObject) }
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

    /** A Notion property as [written] against the same property as read. */
    private fun sameProperty(written: JsonElement, readBack: JsonObject?): Boolean {
        val w = written as? JsonObject ?: return true
        val type = w.keys.firstOrNull { it != "type" && it != "id" } ?: return true
        val got = readBack?.get(type) ?: return false
        val want = w.getValue(type)
        return when (type) {
            "title", "rich_text" -> plain(want) == plain(got)
            "date" -> sameMoment((want as? JsonObject).s("start"), (got as? JsonObject).s("start")) && sameMoment((want as? JsonObject).s("end"), (got as? JsonObject).s("end"))
            "select", "status" -> {
                val a = want as? JsonObject
                val b = got as? JsonObject
                if (a == null || b == null) a == null && b == null else if (a.s("id") != null) a.s("id") == b.s("id") else a.s("name") == b.s("name")
            }
            "multi_select" -> all(want) { it.s("name").orEmpty() } == all(got) { it.s("name").orEmpty() }
            "relation", "people" -> all(want) { bare(it.s("id")) } == all(got) { bare(it.s("id")) }
            "number" -> (want as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() == (got as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
            "checkbox", "url", "email", "phone_number" -> want == got
            else -> true
        }
    }

    private fun bare(id: String?) = id.orEmpty().replace("-", "").lowercase()

    private fun all(list: JsonElement, of: (JsonObject) -> String): List<String> =
        (list as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(of) }.sorted()

    private fun plain(rich: JsonElement): String =
        (rich as? JsonArray).orEmpty().joinToString("") { r -> (r as? JsonObject).let { it.s("plain_text") ?: it.o("text").s("content").orEmpty() } }

    /** One moment, however it is written (Notion drops the seconds of a time); a date without a time only equals that same date. */
    private fun sameMoment(a: String?, b: String?): Boolean {
        if (a == b) return true
        fun ms(x: String?) = runCatching { OffsetDateTime.parse(x).toInstant().toEpochMilli() }.getOrNull()
        return abs((ms(a) ?: return false) - (ms(b) ?: return false)) < 60_000L
    }

    /** What was merged into the create [req] after the try with [sent] that made the item [id], as a change of it; null when nothing. */
    fun laterChanges(service: String, req: OutboxRequest, sent: JsonObject?, id: String): OutboxRequest? {
        val body = (req.body as? JsonObject).orEmpty()
        fun diff(a: JsonObject?, b: JsonObject?) = JsonObject(a.orEmpty().filter { (k, v) -> v != b?.get(k) })
        if (service == "notion") {
            val properties = diff(body["properties"] as? JsonObject, sent.o("properties"))
            return if (properties.isEmpty()) null else OutboxRequest("PATCH", "pages/$id", body = JsonObject(mapOf("properties" to properties)), acct = req.acct)
        }
        val changed = diff(JsonObject(body), sent)
        if (changed.isEmpty()) return null
        return if (service == "clickup") OutboxRequest("PUT", "task/$id", body = changed, acct = req.acct) else OutboxRequest("PATCH", "${req.path}/${URLEncoder.encode(id, "UTF-8")}", body = changed, acct = req.acct)
    }

    /** The delete of the item [id] that the create [req] made after all. */
    fun deletion(service: String, req: OutboxRequest, id: String): OutboxRequest =
        if (service == "notion") OutboxRequest("PATCH", "pages/$id", body = JsonObject(mapOf("archived" to JsonPrimitive(true))), acct = req.acct)
        else OutboxRequest("DELETE", "${req.path}/${URLEncoder.encode(id, "UTF-8")}", acct = req.acct)
}
