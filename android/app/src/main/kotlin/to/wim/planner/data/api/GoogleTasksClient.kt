package to.wim.planner.data.api

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.model.GTaskList
import to.wim.planner.data.model.a
import to.wim.planner.data.model.s
import java.net.URLEncoder

/** Google Tasks v1 with the Google sign-in's token (spec section 2). */
class GoogleTasksClient(private val caller: ServiceCaller, private val base: String = BASE) {
    /** The same client for another account of the service (null = the default account). */
    fun account(acct: String?): GoogleTasksClient = GoogleTasksClient(caller.forAccount(acct), base)

    suspend fun lists(): List<GTaskList> {
        val out = mutableListOf<GTaskList>()
        var page: String? = null
        var n = 0
        do {
            val r = caller.obj("GET", "$base/users/@me/lists?maxResults=100" + (page?.let { "&pageToken=${enc(it)}" } ?: ""))
            r.a("items").forEach { i ->
                val o = i as? JsonObject ?: return@forEach
                out += GTaskList(o.s("id") ?: return@forEach, o.s("title").orEmpty())
            }
            page = r.s("nextPageToken")
        } while (page != null && ++n < 5)
        return out
    }

    /** The tasks of a list completed since [since] (ms), all pages (at most 20): the summary on top of Taken ([Stats]). */
    suspend fun doneTasks(listId: String, since: Long): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var page: String? = null
        var n = 0
        val min = java.time.Instant.ofEpochMilli(since).toString()
        do {
            val url = "$base/lists/${enc(listId)}/tasks?showCompleted=true&showHidden=true&maxResults=100&completedMin=${enc(min)}" +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val r = caller.obj("GET", url)
            r.a("items").forEach { (it as? JsonObject)?.let(out::add) }
            page = r.s("nextPageToken")
        } while (page != null && ++n < 20)
        return out
    }

    /** The tasks of a list, all pages (at most 20): open ones only, or ([openOnly] false) completed ones too. */
    suspend fun tasks(listId: String, openOnly: Boolean = true): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var page: String? = null
        var n = 0
        do {
            val url = "$base/lists/${enc(listId)}/tasks?showCompleted=${!openOnly}&showHidden=${!openOnly}&maxResults=100" +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val r = caller.obj("GET", url)
            r.a("items").forEach { (it as? JsonObject)?.let(out::add) }
            page = r.s("nextPageToken")
        } while (page != null && ++n < 20)
        return out
    }

    suspend fun create(listId: String, title: String, notes: String? = null, due: JsonElement? = null): JsonObject {
        val body = LinkedHashMap<String, JsonElement>()
        body["title"] = JsonPrimitive(title)
        if (!notes.isNullOrBlank()) body["notes"] = JsonPrimitive(notes)
        if (due != null && due != JsonNull) body["due"] = due
        return caller.obj("POST", "$base/lists/${enc(listId)}/tasks", JsonObject(body))
    }

    /** Patches title, notes, due (JSON null clears) and/or status (completed or needsAction). */
    suspend fun patch(listId: String, taskId: String, fields: JsonObject): JsonObject =
        caller.obj("PATCH", "$base/lists/${enc(listId)}/tasks/${enc(taskId)}", fields)

    suspend fun delete(listId: String, taskId: String) {
        try {
            caller.call("DELETE", "$base/lists/${enc(listId)}/tasks/${enc(taskId)}")
        } catch (e: ApiException) {
            if (!e.notFound) throw e
        }
    }

    companion object {
        const val BASE = "https://www.googleapis.com/tasks/v1"

        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    }
}
