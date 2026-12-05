package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The simple Notion properties the task dialog edits, read from a page and written back.
 * Values: String? for status, select, rich_text, url, number and date (the start); Boolean for
 * checkbox; List<String> for multi_select (names) and people (ids). Plain, so it is unit tested.
 */
object TaskProps {
    val EDITABLE = setOf("status", "select", "multi_select", "checkbox", "number", "rich_text", "url", "date", "people")

    fun read(type: String, prop: JsonObject?): Any? = when (type) {
        "status", "select" -> prop.o(type).s("name")
        "multi_select" -> prop.a(type).mapNotNull { (it as? JsonObject).s("name") }
        "people" -> prop.a(type).mapNotNull { (it as? JsonObject).s("id") }
        "checkbox" -> (prop?.get("checkbox") as? JsonPrimitive)?.booleanOrNull ?: false
        "number" -> (prop?.get("number") as? JsonPrimitive)?.doubleOrNull?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
        "rich_text" -> NotionProps.plainText(prop)
        "url" -> prop.s("url")
        "date" -> prop.o("date").s("start")
        else -> null
    }

    fun encode(type: String, value: Any?): JsonObject {
        val v: JsonElement = when (type) {
            "status", "select" -> (value as? String)?.takeIf { it.isNotBlank() }?.let { jsonOf("name" to it) } ?: JsonNull
            "multi_select" -> JsonArray((value as? List<*>).orEmpty().map { jsonOf("name" to it.toString()) })
            "people" -> JsonArray((value as? List<*>).orEmpty().map { jsonOf("object" to "user", "id" to it.toString()) })
            "checkbox" -> JsonPrimitive(value == true)
            "number" -> (value as? String)?.replace(',', '.')?.toDoubleOrNull()?.let(::JsonPrimitive) ?: JsonNull
            "rich_text" -> JsonArray(listOf(jsonOf("type" to "text", "text" to mapOf("content" to (value as? String).orEmpty()))))
            "url" -> (value as? String)?.takeIf { it.isNotBlank() }?.let(::JsonPrimitive) ?: JsonNull
            "date" -> return NotionClientDates.value(value as? String)
            else -> JsonNull
        }
        return JsonObject(mapOf(type to v))
    }

    /** A Notion title property's value: the page's title as one plain text run. */
    fun title(text: String): JsonObject =
        JsonObject(mapOf("title" to JsonArray(listOf(jsonOf("type" to "text", "text" to mapOf("content" to text))))))

    /** The properties whose value changed, with their old values as the undo. */
    fun diff(types: Map<String, String>, before: Map<String, Any?>, after: Map<String, Any?>): Pair<JsonObject, JsonObject> {
        val fwd = LinkedHashMap<String, JsonElement>()
        val back = LinkedHashMap<String, JsonElement>()
        for ((name, type) in types) {
            val a = before[name]
            val b = after[name]
            if (a == b) continue
            fwd[name] = encode(type, b)
            back[name] = encode(type, a)
        }
        return JsonObject(fwd) to JsonObject(back)
    }
}

private object NotionClientDates {
    fun value(start: String?): JsonObject =
        JsonObject(mapOf("date" to if (start.isNullOrBlank()) JsonNull else jsonOf("start" to start)))
}
