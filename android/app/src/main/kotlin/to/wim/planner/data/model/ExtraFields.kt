package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * One extra field of a time database in the synced settings (`project.time.extraProps`, Time
 * Tracker's shape): a Notion property, whether it blocks Stop while empty, and an optional value a
 * new timer starts with. [raw] keeps keys another app added.
 */
data class ExtraProp(
    val propName: String,
    val type: String? = null,
    val required: Boolean = false,
    val defaultValue: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
)

/** A field as the timer forms show it: its live type and, for a choice, the options (id to name). */
data class ExtraDef(
    val name: String,
    val type: String,
    val required: Boolean = false,
    val defaultValue: String? = null,
    val options: List<Pair<String, String>> = emptyList(),
    val relationDb: String? = null,
)

/**
 * Extra fields (the same rules as the web app's lib/extraFields.js and Time Tracker). Values are
 * strings: a multi-select as comma-separated names, a checkbox "true"/"false", a date as
 * yyyy-MM-ddTHH:mm (local) or yyyy-MM-dd, people and relation as one id.
 */
object ExtraFields {
    const val MAX = 5

    /** Pause after the last change of an extra field of a running timer before it is saved. */
    const val AUTOSAVE_DELAY_MS = 600L

    val WRITABLE = listOf("rich_text", "number", "select", "multi_select", "status", "date", "checkbox", "url", "email", "phone_number", "people", "relation", "files")

    private val CHOICE = setOf("select", "multi_select", "status")

    fun decode(element: JsonElement?): List<ExtraProp> {
        val seen = HashSet<String>()
        return ((element as? JsonArray) ?: return emptyList()).mapNotNull { e ->
            when (e) {
                is JsonPrimitive -> e.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }?.let { ExtraProp(it) }
                is JsonObject -> e.s("propName")?.takeIf { it.isNotBlank() }?.let { ExtraProp(it, e.s("type")?.ifBlank { null }, e.b("required") == true, e.s("defaultValue"), e) }
                else -> null
            }
        }.filter { seen.add(it.propName) }.take(MAX)
    }

    fun encode(list: List<ExtraProp>): JsonArray = JsonArray(
        list.take(MAX).map { ep ->
            overlay(
                ep.raw,
                mapOf(
                    "propName" to JsonPrimitive(ep.propName),
                    "type" to (ep.type?.let(::JsonPrimitive) ?: JsonNull),
                    "required" to JsonPrimitive(ep.required),
                    "defaultValue" to (ep.defaultValue?.let(::JsonPrimitive) ?: JsonNull),
                ),
            )
        },
    )

    /** The properties a field can be: writable types the time tracking does not use itself. */
    fun choices(props: List<TimeFields.Prop>, cfg: TimeConfig): List<TimeFields.Prop> {
        val own = setOfNotNull(cfg.title, cfg.date, cfg.status, cfg.taskRelation, cfg.opdracht)
        return props.filter { it.type in WRITABLE && it.name !in own }
    }

    /** The fields that can be shown (live type from the schema) and how many configured ones can't. */
    fun defs(extraProps: List<ExtraProp>, props: List<TimeFields.Prop>): Pair<List<ExtraDef>, Int> {
        val byName = props.associateBy { it.name }
        var missing = 0
        val defs = extraProps.mapNotNull { ep ->
            val p = byName[ep.propName]
            if (p == null || p.type !in WRITABLE) {
                missing++
                null
            } else {
                ExtraDef(ep.propName, p.type, ep.required, ep.defaultValue, if (p.type in CHOICE) p.options.map { it to it } else emptyList(), p.relationDb)
            }
        }
        return defs to missing
    }

    fun emptyValue(type: String): String = if (type == "checkbox") "false" else ""

    /** The start values of a new timer's fields: the default value when set, else empty; [given] wins. */
    fun initialValues(defs: List<ExtraDef>, given: Map<String, String> = emptyMap()): Map<String, String> =
        defs.associate { d -> d.name to (given[d.name] ?: d.defaultValue ?: emptyValue(d.type)) }

    fun list(value: String?): List<String> = value.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** "Not filled in" (a required field blocks Stop); a checkbox is never empty. */
    fun isEmpty(type: String, value: String?): Boolean = when (type) {
        "checkbox" -> false
        "multi_select" -> list(value).isEmpty()
        "number" -> value?.trim()?.replace(',', '.')?.toDoubleOrNull() == null
        else -> value.isNullOrBlank()
    }

    fun missingRequired(defs: List<ExtraDef>, values: Map<String, String>): List<String> =
        defs.filter { it.required && isEmpty(it.type, values[it.name]) }.map { it.name }

    /**
     * [values] with every required, empty relation field filled in when it has exactly one option
     * (an active "opdracht", say): the stop then needs no question. [defs] carry their options.
     */
    fun autoFillRelations(defs: List<ExtraDef>, values: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap(values)
        for (d in defs) {
            if (d.type != "relation" || !d.required || !isEmpty(d.type, out[d.name])) continue
            d.options.singleOrNull()?.let { out[d.name] = it.first }
        }
        return out
    }

    /** Types whose default value is typed as text (kept as typed in Settings). */
    val TEXT_DEFAULT = setOf("rich_text", "number", "url", "email", "phone_number")

    /** The types a field's default value can be set for in Settings (not a date or a file). */
    fun hasDefault(type: String?): Boolean = type != null && type != "date" && type != "files"

    /** An input value as a stored default value (text), or null when it is empty or a checkbox is off. */
    fun defaultString(type: String, value: String?): String? = when (type) {
        "checkbox" -> if (value?.trim()?.lowercase() == "true") "true" else null
        "multi_select" -> list(value).takeIf { it.isNotEmpty() }?.joinToString(",")
        else -> value?.trim()?.ifEmpty { null }
    }

    private fun obj(vararg pairs: Pair<String, Any?>): JsonObject = jsonOf(*pairs)

    /** The Notion property value of [value], or null when it is empty. */
    fun buildValue(type: String, value: String?, zone: ZoneId): JsonElement? {
        val text = value?.trim().orEmpty()
        return when (type) {
            "rich_text" -> if (text.isEmpty()) null else obj("rich_text" to listOf(mapOf("type" to "text", "text" to mapOf("content" to text))))
            "number" -> text.replace(',', '.').toDoubleOrNull()?.let { n -> obj("number" to (if (n % 1.0 == 0.0 && kotlin.math.abs(n) < 1e15) n.toLong() else n)) }
            "select", "status" -> if (text.isEmpty()) null else obj(type to mapOf("name" to text))
            "multi_select" -> list(text).takeIf { it.isNotEmpty() }?.let { names -> obj("multi_select" to names.map { mapOf("name" to it) }) }
            "date" -> when {
                text.isEmpty() -> null
                Regex("""^\d{4}-\d{2}-\d{2}$""").matches(text) -> obj("date" to mapOf("start" to text))
                else -> runCatching { LocalDateTime.parse(text.take(16)).atZone(zone).toInstant().toEpochMilli() }.getOrNull()?.let { obj("date" to mapOf("start" to Dates.offsetIso(it, zone))) }
            }
            "checkbox" -> obj("checkbox" to (text.lowercase() == "true"))
            "url", "email", "phone_number" -> if (text.isEmpty()) null else obj(type to text)
            "people", "relation" -> list(text).firstOrNull()?.let { obj(type to listOf(mapOf("id" to it))) }
            "files" -> if (text.isEmpty()) null else obj("files" to listOf(mapOf("name" to text.take(100), "type" to "external", "external" to mapOf("url" to text))))
            else -> null
        }
    }

    /** The value that empties a property in Notion (an edit that clears a field). */
    fun emptyProperty(type: String): JsonElement? = when (type) {
        "rich_text", "multi_select", "people", "relation", "files" -> JsonObject(mapOf(type to JsonArray(emptyList())))
        "checkbox" -> obj("checkbox" to false)
        "select", "status", "url", "email", "phone_number", "number", "date" -> JsonObject(mapOf(type to JsonNull))
        else -> null
    }

    private val NOTION_FILE = Regex("[?&]X-Amz-(Signature|Expires|Credential)=", RegexOption.IGNORE_CASE)

    /** The temporary address of a file kept in Notion: written as a link it stops working within the hour (audit 2026-12-23, round 3). */
    fun isNotionFile(url: String?): Boolean = url != null && NOTION_FILE.containsMatchIn(url)

    /** Notion properties for [values]: at start empty ones are left out, an edit ([clear]) empties them. A file kept in Notion is never written. */
    fun properties(defs: List<ExtraDef>, values: Map<String, String>, zone: ZoneId, clear: Boolean = false): Map<String, JsonElement> {
        val out = LinkedHashMap<String, JsonElement>()
        for (d in defs) {
            if (d.name !in values || (d.type == "files" && isNotionFile(values[d.name]))) continue
            val v = buildValue(d.type, values[d.name], zone)
            if (v != null) out[d.name] = v else if (clear) emptyProperty(d.type)?.let { out[d.name] = it }
        }
        return out
    }

    private val LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

    /** A page's property value as a string (the reverse of [buildValue]), by the property's own type. */
    fun parseValue(prop: JsonObject?, zone: ZoneId): String? {
        if (prop == null) return null
        val type = prop.s("type") ?: return null
        return when (type) {
            "rich_text" -> NotionProps.plainText(prop)
            "number" -> (prop["number"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.let { n -> n.toDoubleOrNull()?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: n }.orEmpty()
            "select", "status" -> prop.o(type).s("name").orEmpty()
            "multi_select" -> prop.a("multi_select").mapNotNull { (it as? JsonObject).s("name") }.joinToString(",")
            "date" -> prop.o("date").s("start")?.let { start ->
                if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(start)) start
                else Dates.parse(start, zone)?.let { LOCAL.format(Instant.ofEpochMilli(it).atZone(zone)) }
            }.orEmpty()
            "checkbox" -> (prop.b("checkbox") == true).toString()
            "url", "email", "phone_number" -> prop.s(type).orEmpty()
            "people", "relation" -> (prop.a(type).firstOrNull() as? JsonObject).s("id").orEmpty()
            "files" -> (prop.a("files").firstOrNull() as? JsonObject)?.let { f -> f.o("external").s("url") ?: f.o("file").s("url") }.orEmpty()
            else -> null
        }
    }

    /** The configured fields' values on a page. */
    fun valuesFromPage(props: JsonObject?, extraProps: List<ExtraProp>, zone: ZoneId): Map<String, String> =
        extraProps.mapNotNull { ep -> props.o(ep.propName)?.takeIf { it.s("type") in WRITABLE }?.let { p -> parseValue(p, zone)?.let { ep.propName to it } } }.toMap()

    /** A date value for a date picker: the day of a yyyy-MM-dd or yyyy-MM-ddTHH:mm value. */
    fun dayOf(value: String?): LocalDate? = value?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
}
