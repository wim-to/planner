package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Small, forgiving readers for API answers and the synced documents. */
val PlannerJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

fun JsonElement?.obj(): JsonObject? = this as? JsonObject

fun JsonElement?.arr(): JsonArray? = this as? JsonArray

fun JsonObject?.o(key: String): JsonObject? = this?.get(key) as? JsonObject

fun JsonObject?.a(key: String): List<JsonElement> = (this?.get(key) as? JsonArray).orEmpty()

fun JsonObject?.s(key: String): String? {
    val p = this?.get(key) as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.contentOrNull
}

fun JsonObject?.b(key: String): Boolean? = (this?.get(key) as? JsonPrimitive)?.let {
    it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull()
}

fun JsonObject?.l(key: String): Long? = (this?.get(key) as? JsonPrimitive)?.let {
    it.longOrNull ?: it.doubleOrNull?.toLong() ?: it.contentOrNull?.toLongOrNull()
}

fun JsonObject?.i(key: String): Int? = l(key)?.toInt()

fun jsonOf(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to v.toJson() })

/** Turns plain Kotlin values (String, Number, Boolean, null, Map, List, JsonElement) into JSON. */
fun Any?.toJson(): JsonElement = when (this) {
    null -> JsonNull
    is JsonElement -> this
    is String -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    is Boolean -> JsonPrimitive(this)
    is Map<*, *> -> JsonObject(entries.associate { (k, v) -> k.toString() to v.toJson() })
    is List<*> -> JsonArray(map { it.toJson() })
    else -> JsonPrimitive(toString())
}

/** [base] with [known] written over it: keeps keys another app added that this one doesn't know. */
fun overlay(base: JsonObject, known: Map<String, JsonElement?>): JsonObject {
    val out = LinkedHashMap<String, JsonElement>(base)
    for ((k, v) in known) if (v == null) out.remove(k) else out[k] = v
    return JsonObject(out)
}
