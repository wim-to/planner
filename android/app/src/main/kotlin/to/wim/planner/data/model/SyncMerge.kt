package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Merging a synced document (spec section 3): take the remote document and re-apply what this
 * device changed since the last successful sync. "Changed" = differs from [base], the document as
 * it was at that sync. The merge goes as deep as it can: objects per key, lists per
 * item, by what names the item ([idOf]); where both sides changed the same value, this device's value wins (it is
 * the last one to save). A plan's start and end, and the calendar and event of a meeting link, are
 * one value together ([UNITS]). Windows and the website: windows/src/lib/merge3.js, the same rules.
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

    /** Texts that only mean something together: a planning's start and end, the event a task is linked to. */
    private val UNITS = listOf(listOf("ps", "pe"), listOf("cal", "ev"))

    private fun mergeObjects(r: JsonObject, l: JsonObject, b: JsonObject): JsonObject {
        // Of two devices that each planned a task, one's start with the other's end is nobody's plan.
        val whole = HashMap<String, JsonObject>()
        for (unit in UNITS) {
            if (listOf(r, l, b).any { x -> unit.any { k -> x[k] != null && x[k] !is JsonPrimitive } }) continue
            val from = if (unit.all { k -> l.text(k) == b.text(k) }) r else l
            unit.forEach { whole[it] = from }
        }
        val out = LinkedHashMap<String, JsonElement>()
        for (k in LinkedHashSet(r.keys + l.keys + b.keys)) {
            val from = whole[k]
            (if (from != null) from[k] else merge3(r[k], l[k], b[k]))?.let { out[k] = it }
        }
        return JsonObject(out)
    }

    /** A missing value and null are the same: no end. */
    private fun JsonObject.text(key: String): JsonElement? = this[key]?.takeIf { it !is JsonNull }

    private fun JsonObject.named(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.ifEmpty { null }

    /**
     * What names an item of a list, on every device the same: a text itself (an order, muted
     * routines), a task source by where its tasks come from, an extra field by its property, a
     * routine source by its databases, anything else by its `id`. Null: nothing does, and the list
     * is one value. Until 2026-12-22 only an `id` counted, so of two devices that each changed the
     * sources of a project one lost.
     */
    fun idOf(e: JsonElement): String? {
        if (e is JsonPrimitive) return if (e.isString) "text|${e.content}" else null
        val x = e as? JsonObject ?: return null
        val type = x.named("type")
        val db = x.named("db")
        val id = x.named("id")
        val log = x.named("log")
        return when {
            x.named("propName") != null -> "field|${x.named("propName")}"
            type != null && (db != null || id != null) ->
                listOf("source", type, x.named("acct") ?: if (type == "gtasks") "main" else "0", x.named("level").orEmpty(), db.orEmpty(), id.orEmpty()).joinToString("|")
            id != null -> "id|$id"
            db != null || log != null -> listOf("routines", x.named("acct") ?: "0", db.orEmpty(), log.orEmpty()).joinToString("|")
            else -> null
        }
    }

    /**
     * [next] with what this version of the app doesn't know put back: [raw] is the document as it was
     * read, [normalize] brings one into the form this app writes. Only when it reads back as exactly
     * [next]: an old key that this version replaced must not come back. Web: syncDoc.js withUnknown.
     */
    fun withUnknown(raw: JsonObject, next: JsonObject, normalize: (JsonObject) -> JsonObject): JsonObject {
        if (raw.isEmpty()) return next
        val out = merge3(raw, next, normalize(raw)) as? JsonObject ?: return next
        return if (normalize(out) == normalize(next)) out else next
    }

    /** A list whose items each have a name of their own: merged per item. */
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
