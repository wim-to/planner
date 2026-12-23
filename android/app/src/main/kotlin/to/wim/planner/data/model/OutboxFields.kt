package to.wim.planner.data.model

import java.time.OffsetDateTime
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * What a queued write says about each field of an item, and which of its fields may still be
 * written (docs/decisions.md, 2026-12-22, "The offline queue compares fields"). [Outbox] compares
 * the item as it is now with three things: what this write says, what an earlier try of it said and
 * what the item said before the change. Only when none of those match did somebody else change that
 * field, and only then the times decide. The same rules as windows/src/lib/outboxFields.js.
 */
object OutboxFields {
    private const val DAY_MS = 24 * 3_600_000L
    private const val MINUTE_MS = 60_000L
    private const val DATE_LENGTH = 10
    private val NESTED = setOf("properties", "extendedProperties")

    /** ClickUp never says whether a date has a time, so these fields follow the date they belong to. */
    private val FOLLOWERS = setOf("due_date_time", "start_date_time")

    /** Fields that only make sense together. */
    private val PAIRS = listOf(listOf("start", "end"), listOf("due_date", "due_date_time"), listOf("start_date", "start_date_time"))

    /** The fields that go along with the one at [path], itself included: a date and whether it has a time. */
    fun withPair(path: List<String>): List<List<String>> =
        (if (path.size == 1) PAIRS.firstOrNull { path[0] in it } else null)?.map { listOf(it) } ?: listOf(path)

    /** The fields of a body, as paths: Notion per property, an event's hidden properties per key. */
    fun of(body: JsonElement?): List<List<String>> = (body as? JsonObject).orEmpty().flatMap { (k, v) ->
        when (k) {
            "properties" -> (v as? JsonObject).orEmpty().keys.map { listOf(k, it) }
            "extendedProperties" -> (v as? JsonObject).orEmpty().flatMap { (scope, x) -> (x as? JsonObject).orEmpty().keys.map { listOf(k, scope, it) } }
            else -> listOf(listOf(k))
        }
    }

    fun key(path: List<String>): String = path.joinToString("\n")

    fun at(o: JsonElement?, path: List<String>): JsonElement? = path.fold(o) { x, k -> (x as? JsonObject)?.get(k) }

    /** Only the fields of [body] for which [keep] is true. */
    fun only(body: JsonElement?, keep: (List<String>) -> Boolean): JsonObject {
        val o = (body as? JsonObject).orEmpty()
        val out = LinkedHashMap<String, JsonElement>()
        for ((k, v) in o) if (k !in NESTED && keep(listOf(k))) out[k] = v
        val props = (o["properties"] as? JsonObject).orEmpty().filterKeys { keep(listOf("properties", it)) }
        if (props.isNotEmpty()) out["properties"] = JsonObject(props)
        val ext = (o["extendedProperties"] as? JsonObject).orEmpty()
            .mapValues { (scope, x) -> JsonObject((x as? JsonObject).orEmpty().filterKeys { keep(listOf("extendedProperties", scope, it)) }) }
            .filterValues { it.isNotEmpty() }
        if (ext.isNotEmpty()) out["extendedProperties"] = JsonObject(ext)
        return JsonObject(out)
    }

    /** Every field of [body] with the time it was asked for. */
    fun times(body: JsonElement?, ms: Long): Map<String, Long> = of(body).associate { key(it) to ms }

    private fun nothing(x: JsonElement?): Boolean =
        x == null || x is JsonNull || x == JsonPrimitive(false) || (x is JsonPrimitive && x.content.isEmpty()) || (x is JsonArray && x.isEmpty())

    /** Every key that [a] names has the same value in [b] (Google adds keys of its own). */
    private fun within(a: JsonElement?, b: JsonElement?): Boolean = when {
        nothing(a) && nothing(b) -> true
        a is JsonArray -> b is JsonArray && a.size == b.size && a.indices.all { within(a[it], b[it]) }
        a is JsonObject -> b is JsonObject && a.all { (k, v) -> within(v, b[k]) }
        else -> a == b
    }

    /** One moment, however it is written (Notion drops the seconds of a time); a date without a time only equals that same date. */
    fun sameMoment(a: String?, b: String?): Boolean {
        if (a == b) return true
        fun ms(x: String?) = runCatching { OffsetDateTime.parse(x).toInstant().toEpochMilli() }.getOrNull()
        return abs((ms(a) ?: return false) - (ms(b) ?: return false)) < MINUTE_MS
    }

    private fun sameTime(a: JsonElement?, b: JsonElement?, zoned: Boolean): Boolean {
        fun isTime(x: JsonElement?) = x is JsonObject && (x.s("date") != null || x.s("dateTime") != null)
        if (!isTime(a) || !isTime(b)) return a == b || (nothing(a) && nothing(b))
        val zones = setOfNotNull((a as JsonObject).s("timeZone"), (b as JsonObject).s("timeZone"))
        return a.s("date") == b.s("date") && sameMoment(a.s("dateTime"), b.s("dateTime")) && (!zoned || zones.size < 2)
    }

    private fun bare(id: String?) = id.orEmpty().replace("-", "").lowercase()

    private fun all(list: JsonElement?, of: (JsonObject) -> String): List<String> =
        (list as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(of) }.sorted()

    private fun plain(rich: JsonElement?): String =
        (rich as? JsonArray).orEmpty().joinToString("") { r -> (r as? JsonObject).let { it.s("plain_text") ?: it.o("text").s("content").orEmpty() } }

    private fun ownText(rich: JsonElement?): String =
        (rich as? JsonArray).orEmpty().joinToString("") { r -> (r as? JsonObject).o("text")?.let { it.s("content").orEmpty() } ?: "\uFFFC" }

    private fun number(x: JsonElement?) = (x as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

    /** A Notion property as [written] (or read) against the same property as read; null when that can't be told. */
    fun sameProperty(written: JsonElement?, readBack: JsonElement?): Boolean? {
        // It had nothing: is it still empty?
        if (written is JsonNull) return nothing((readBack as? JsonObject)?.let { it[it.s("type").orEmpty()] })
        val w = written as? JsonObject ?: return null
        val type = w.keys.firstOrNull { it != "type" && it != "id" } ?: return null
        val got = (readBack as? JsonObject)?.get(type) ?: return false
        val want = w.getValue(type)
        return when (type) {
            "title", "rich_text" -> {
                // A mention or formula goes to Notion without the words it shows: then both sides are read without them.
                val bare = (want as? JsonArray).orEmpty().any { r -> (r as? JsonObject).let { it.o("text") == null && it.s("plain_text") == null } }
                if (bare) ownText(want) == ownText(got) else plain(want) == plain(got)
            }
            "date" -> sameMoment((want as? JsonObject).s("start"), (got as? JsonObject).s("start")) && sameMoment((want as? JsonObject).s("end"), (got as? JsonObject).s("end"))
            "select", "status" -> {
                val a = want as? JsonObject
                val b = got as? JsonObject
                if (a == null || b == null) a == null && b == null else if (a.s("id") != null && b.s("id") != null) a.s("id") == b.s("id") else a.s("name") == b.s("name")
            }
            "multi_select" -> all(want) { it.s("name").orEmpty() } == all(got) { it.s("name").orEmpty() }
            "relation", "people" -> all(want) { bare(it.s("id")) } == all(got) { bare(it.s("id")) }
            "number" -> number(want) == number(got)
            "checkbox", "url", "email", "phone_number" -> want == got
            else -> null
        }
    }

    /** ClickUp moves a date without a time to an hour of its own on that day. */
    private fun near(body: JsonElement?, want: JsonElement?, got: JsonElement?, key: String): Boolean {
        if (nothing(want) || nothing(got)) return nothing(want) && nothing(got)
        val room = if ((body as? JsonObject)?.get("${key}_time") == JsonPrimitive(true)) MINUTE_MS else DAY_MS
        return abs((number(want) ?: return false) - (number(got) ?: return false)) < room
    }

    private fun text(x: JsonElement?) = (x as? JsonPrimitive)?.contentOrNull.orEmpty()

    /** Google fills in the calendar's own reminders for an event without any. */
    private fun noReminders(x: JsonElement?) = nothing(x) || (x is JsonObject && x["useDefault"] == JsonPrimitive(true) && nothing(x["overrides"]))

    /**
     * Whether the field at [path] of [body] (as written, or as read earlier) is what [item] says; null
     * when that can't be told. Not [zoned]: only the moment of a time counts, because what the app knows
     * of an event has one time zone and the event may have another one for its end.
     */
    fun same(service: String, path: List<String>, body: JsonElement?, item: JsonObject?, zoned: Boolean = true): Boolean? {
        val w = at(body, path)
        val g = at(item, path)
        val k = path.first()
        return when (service) {
            "notion" -> when (k) {
                "properties" -> sameProperty(w, g)
                "archived" -> (w == JsonPrimitive(true)) == (item?.get("archived") == JsonPrimitive(true) || item?.get("in_trash") == JsonPrimitive(true))
                else -> null
            }
            "google" -> when {
                k == "start" || k == "end" -> sameTime(w, g, zoned)
                k == "reminders" && nothing(w) -> noReminders(g)
                else -> within(w, g)
            }
            "gtasks" -> when (k) {
                "title" -> text(w).trim() == text(g).trim()
                "due" -> text(w).take(DATE_LENGTH) == text(g).take(DATE_LENGTH)
                else -> within(w, g)
            }
            else -> when (k) {
                "name" -> text(w).trim() == text(g).trim()
                "status" -> ((w as? JsonObject).s("status") ?: text(w)).equals((g as? JsonObject).s("status") ?: text(g), ignoreCase = true)
                "due_date", "start_date" -> near(body, w, g, k)
                "time_estimate" -> (number(w) ?: 0.0) == (number(g) ?: 0.0)
                "priority" -> ((w as? JsonObject).s("id") ?: text(w)) == ((g as? JsonObject).s("id") ?: text(g))
                else -> null
            }
        }
    }

    /** The item says everything of [body] that can be compared. */
    fun holds(service: String, body: JsonElement?, item: JsonObject?) = of(body).all { same(service, it, body, item) != false }

    /** What [item] says now about the fields of [body], null for one that it doesn't have; null when the item isn't known. */
    fun base(body: JsonElement?, item: JsonObject?): JsonObject? {
        fun fill(o: JsonObject, path: List<String>, v: JsonElement): JsonObject {
            val k = path.first()
            return JsonObject(o + (k to if (path.size == 1) v else fill((o[k] as? JsonObject) ?: JsonObject(emptyMap()), path.drop(1), v)))
        }
        return item?.let { of(body).fold(JsonObject(emptyMap())) { out, p -> fill(out, p, at(it, p) ?: JsonNull) } }
    }

    /** As [base], from what the app last read of the item ([seen]): a field it didn't keep stays unknown. */
    fun seenBase(body: JsonElement?, seen: JsonObject?): JsonObject? = seen?.let { base(only(body) { p -> at(it, p) != null }, it) }

    /** What is [left] to write; [lost]: a field was left as somebody else changed it; [written]: the item says it all already. */
    class Settled(val left: JsonObject, val lost: Boolean, val written: Boolean)

    /**
     * What is left to write of [body] now that the item is [item]. [tried] is what an earlier try
     * said, [base] what the item said before the change, and [newer] tells whether the item changed
     * elsewhere after that field was asked for (its second argument: that try is known to have
     * arrived, so its own time doesn't count). A field that nobody else touched is written; one
     * that somebody else changed later is left as it is.
     */
    fun settle(service: String, item: JsonObject?, body: JsonElement?, tried: JsonElement?, base: JsonElement?, newer: (List<String>, Boolean) -> Boolean): Settled {
        val ours = of(tried).isNotEmpty() && holds(service, tried, item)
        val lost = HashSet<List<String>>()
        var open = 0
        for (p in of(body)) {
            val same = same(service, p, body, item)
            if (same != true) open += 1
            if (same == true || p.first() in FOLLOWERS) continue
            if (at(tried, p) != null && (ours || same(service, p, tried, item) == true)) continue
            if (at(base, p) != null && same(service, p, base, item, zoned = false) == true) continue
            if (newer(p, ours)) lost += p
        }
        for (pair in PAIRS) if (pair.any { listOf(it) in lost }) for (k in pair) if ((body as? JsonObject)?.containsKey(k) == true) lost += listOf(k)
        return Settled(only(body) { it !in lost }, lost.isNotEmpty(), open == 0)
    }
}
