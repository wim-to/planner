package to.wim.planner.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Merging after a 409 (spec section 3): take the remote document and re-apply what this device
 * changed since the last successful sync. "Changed" = differs from [base], the document as it
 * was at that sync. Settings merge per top-level key; the planning document merges `plans` and
 * `meetings` per task key (a removed key stays removed).
 */
object SyncMerge {
    fun mergeSettings(remote: JsonObject, local: JsonObject, base: JsonObject?): JsonObject =
        mergeKeys(remote, local, base ?: JsonObject(emptyMap()))

    fun mergePlanning(remote: JsonObject, local: JsonObject, base: JsonObject?): JsonObject {
        val b = base ?: JsonObject(emptyMap())
        val nested = setOf("plans", "meetings")
        val top = mergeKeys(JsonObject(remote - nested), JsonObject(local - nested), JsonObject(b - nested))
        val out = LinkedHashMap<String, JsonElement>(top)
        for (k in nested) {
            out[k] = mergeKeys(remote.o(k) ?: JsonObject(emptyMap()), local.o(k) ?: JsonObject(emptyMap()), b.o(k) ?: JsonObject(emptyMap()))
        }
        return JsonObject(out)
    }

    /** Keys of [local] that differ from [base] (added, changed or removed). */
    fun changedKeys(local: JsonObject, base: JsonObject): Set<String> =
        (local.keys + base.keys).filter { local[it] != base[it] }.toSet()

    private fun mergeKeys(remote: JsonObject, local: JsonObject, base: JsonObject): JsonObject {
        val out = LinkedHashMap<String, JsonElement>(remote)
        for (k in changedKeys(local, base)) {
            val v = local[k]
            if (v == null) out.remove(k) else out[k] = v
        }
        return JsonObject(out)
    }
}
