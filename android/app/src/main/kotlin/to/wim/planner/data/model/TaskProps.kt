package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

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

    /**
     * The date [start] written over the property's date [was] (Notion's {start, end}): the end moves
     * along with the start, as the form shows and changes the start only. Windows/web: keepDateEnd.
     */
    fun keepEnd(was: JsonObject?, start: String?): JsonObject {
        val from = was.s("start")
        val to = was.s("end")
        if (start.isNullOrBlank() || from == null || to == null) return NotionClientDates.value(start)
        val end = if (from.length > 10 && to.length > 10 && start.length > 10) {
            val length = Duration.between(OffsetDateTime.parse(from), OffsetDateTime.parse(to))
            OffsetDateTime.parse(start).plus(length).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        } else {
            fun day(iso: String) = LocalDate.parse(iso.take(10))
            // Notion takes a start and an end that both have a time, or neither.
            day(to).plusDays(ChronoUnit.DAYS.between(day(from), day(start))).takeIf { it > day(start) }?.let { it.toString() + start.drop(10) }
        }
        return if (end == null) NotionClientDates.value(start) else JsonObject(mapOf("date" to jsonOf("start" to start, "end" to end)))
    }

    /** The properties whose value changed, with their old values as the undo. [dates]: the page's date values as Notion has them. */
    fun diff(types: Map<String, String>, before: Map<String, Any?>, after: Map<String, Any?>, dates: Map<String, JsonObject> = emptyMap()): Pair<JsonObject, JsonObject> {
        val fwd = LinkedHashMap<String, JsonElement>()
        val back = LinkedHashMap<String, JsonElement>()
        for ((name, type) in types) {
            val a = before[name]
            val b = after[name]
            if (a == b) continue
            val date = dates[name]?.takeIf { type == "date" }
            fwd[name] = if (date != null) keepEnd(date, b as? String) else encode(type, b)
            back[name] = if (date != null) JsonObject(mapOf("date" to date)) else encode(type, a)
        }
        return JsonObject(fwd) to JsonObject(back)
    }
}

private object NotionClientDates {
    fun value(start: String?): JsonObject =
        JsonObject(mapOf("date" to if (start.isNullOrBlank()) JsonNull else jsonOf("start" to start)))
}
