package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Merging a synced document (spec section 3): take the remote document and re-apply what this
 * device changed since the last successful sync. "Changed" = differs from [base], the document as
 * it was at that sync. The merge goes as deep as it can: objects per key, lists of items with an
 * `id` (projects) per item; where both sides changed the same value, this device's value wins (it is
 * the last one to save). Windows and the website: windows/src/lib/merge3.js, the same rules.
 */
object SyncMerge {
    fun mergeSettings(remote: JsonObject, local: JsonObject, base: JsonObject?): JsonObject =
        merge3(remote, local, base ?: JsonObject(emptyMap())) as? JsonObject ?: JsonObject(emptyMap())

    fun mergePlanning(remote: JsonObject, local: JsonObject, base: JsonObject?): JsonObject =
        merge3(remote, local, base ?: JsonObject(emptyMap())) as? JsonObject ?: JsonObject(emptyMap())

    /** Keys of [local] that differ from [base] (added, changed or removed). */
    fun changedKeys(local: JsonObject, base: JsonObject): Set<String> =
        (local.keys + base.keys).filter { local[it] != base[it] }.toSet()

    /** [remote] with this device's changes since [base] put on top; null is a missing (removed) value. */
    fun merge3(remote: JsonElement?, local: JsonElement?, base: JsonElement?): JsonElement? = when {
        local == base -> remote
        remote == base || remote == local -> local
        remote is JsonObject && local is JsonObject && (base == null || base is JsonObject) ->
            mergeObjects(remote, local, base as JsonObject? ?: JsonObject(emptyMap()))
        remote is JsonArray && local is JsonArray && isIdList(remote) && isIdList(local) && (base == null || (base is JsonArray && isIdList(base))) ->
            mergeLists(remote, local, base as JsonArray? ?: JsonArray(emptyList()))
        else -> local
    }

    private fun mergeObjects(r: JsonObject, l: JsonObject, b: JsonObject): JsonObject {
        val out = LinkedHashMap<String, JsonElement>()
        for (k in LinkedHashSet(r.keys + l.keys + b.keys)) merge3(r[k], l[k], b[k])?.let { out[k] = it }
        return JsonObject(out)
    }

    private fun idOf(e: JsonElement): String? {
        val id = (e as? JsonObject)?.get("id") as? JsonPrimitive ?: return null
        return if (id is kotlinx.serialization.json.JsonNull) null else id.content
    }

    /** A list whose items all have their own id (projects): merged per item. */
    private fun isIdList(a: JsonArray): Boolean {
        val ids = a.map(::idOf)
        return ids.all { it != null } && ids.toSet().size == ids.size
    }

    private fun mergeLists(r: JsonArray, l: JsonArray, b: JsonArray): JsonArray {
        val rm = r.associateBy { idOf(it)!! }
        val lm = l.associateBy { idOf(it)!! }
        val bm = b.associateBy { idOf(it)!! }
        val lIds = l.map { idOf(it)!! }
        val bIds = b.map { idOf(it)!! }
        // The order this device gave the list wins when it reordered; else the server's order.
        val reordered = lIds.filter { it in bm } != bIds.filter { it in lm }
        val (first, second) = if (reordered) lIds to r.map { idOf(it)!! } else r.map { idOf(it)!! } to lIds
        return JsonArray(LinkedHashSet(first + second).mapNotNull { merge3(rm[it], lm[it], bm[it]) })
    }
}
