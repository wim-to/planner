package to.wim.planner.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.AuthServer
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.l
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s

/** A synced document as the server holds it. */
data class SyncedDoc(val updatedAt: Long, val data: JsonObject)

sealed interface PutResult {
    data class Saved(val updatedAt: Long) : PutResult

    /** Another device saved since our base: merge with [remote] and try again. */
    data class Conflict(val remote: SyncedDoc) : PutResult

    /** The server no longer has the document this phone synced ([error]: its answer). */
    data class Gone(val error: ApiException) : PutResult
}

/**
 * `https://planner.wim.to/sync/<settings|planning>` (spec section 3), with the Google access
 * token as bearer. Max 256 KB per document.
 */
class SyncClient(private val caller: ServiceCaller, private val base: String = AuthServer.URL) {
    suspend fun get(doc: String): SyncedDoc? = try {
        val r = caller.obj("GET", "$base/sync/$doc")
        SyncedDoc(r.l("updatedAt") ?: 0, r.o("data") ?: JsonObject(emptyMap()))
    } catch (e: ApiException) {
        if (e.code == 404) null else throw e
    }

    suspend fun put(doc: String, data: JsonObject, baseUpdatedAt: Long): PutResult = try {
        val body = JsonObject(mapOf("data" to data, "baseUpdatedAt" to JsonPrimitive(baseUpdatedAt)))
        PutResult.Saved(caller.obj("PUT", "$base/sync/$doc", body).l("updatedAt") ?: 0)
    } catch (e: ApiException) {
        val r = runCatching { PlannerJson.parseToJsonElement(e.body) as? JsonObject }.getOrNull()
        when {
            e.code == 409 -> PutResult.Conflict(SyncedDoc(r.l("updatedAt") ?: 0, r.o("data") ?: JsonObject(emptyMap())))
            e.code == 503 && r.s("error") == "no_document" -> PutResult.Gone(e)
            else -> throw e
        }
    }

    /** Deletes everything Planner's server keeps for this account (`worker/src/forget.js`). */
    suspend fun deleteAll() {
        caller.obj("DELETE", "$base/sync/all")
    }

    companion object {
        const val SETTINGS = "settings"
        const val PLANNING = "planning"
        const val MAX_BYTES = 256 * 1024
    }
}
