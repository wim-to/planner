package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a form can't show of a Notion property stays when that form saves it (audit 2026-12-23,
 * round 3): the forms hold plain text, one related page, one file and a start date, while the
 * property may hold links, mentions, bold text, more pages or files, and an end.
 * Windows/web: lib/keepRest.js with the same rules.
 */
object KeepRest {
    private fun textOf(run: JsonObject): String = run.s("plain_text") ?: run.o("text").s("content").orEmpty()

    private val WEB = Regex("^(https?|mailto):", RegexOption.IGNORE_CASE)

    /** [run] (as Notion gave it) with only what Notion takes back; a kind it doesn't take becomes text with its link. */
    private fun toWrite(run: JsonObject): JsonObject {
        val rest = buildMap<String, Any?> {
            put("plain_text", textOf(run))
            run.o("annotations")?.let { put("annotations", it) }
        }
        fun of(type: String, value: Any?) = jsonOf("type" to type, type to value, *rest.toList().toTypedArray())
        val type = run.s("type") ?: "text"
        run.o("equation")?.takeIf { type == "equation" }?.let { return of(type, mapOf("expression" to it.s("expression").orEmpty())) }
        val m = run.o("mention").takeIf { type == "mention" }
        when (val kind = m.s("type")) {
            "page", "database", "user" -> m.o(kind).s("id")?.let { return of(type, mapOf("type" to kind, kind to mapOf("id" to it))) }
            "date" -> m.o(kind)?.let { return of(type, mapOf("type" to kind, kind to it)) }
        }
        // Notion refuses a link that is no web address (a link to a place in the workspace reads as "/id").
        val url = (run.o("text").o("link").s("url") ?: run.s("href"))?.takeIf { WEB.containsMatchIn(it) }
        return of("text", mapOf("content" to textOf(run)) + (if (url != null) mapOf("link" to mapOf("url" to url)) else emptyMap()))
    }

    /** Text [content] that looks (and links) as [like] does. */
    private fun text(content: String, like: JsonObject?): JsonObject = JsonObject(
        buildMap {
            put("type", JsonPrimitive("text"))
            put("text", JsonObject(like?.takeIf { it.s("type") == "text" }?.o("text").orEmpty() + ("content" to JsonPrimitive(content))))
            put("plain_text", JsonPrimitive(content))
            like?.o("annotations")?.let { put("annotations", it) }
        },
    )

    /** The part from [from] to [to] of [run]; a mention or formula that is cut becomes plain text. */
    private fun piece(run: JsonObject, from: Int, to: Int): JsonObject {
        val s = textOf(run)
        return if (from <= 0 && to >= s.length) run else text(s.substring(maxOf(0, from), minOf(s.length, to)), run)
    }

    /** Plain text without a link or a look of its own. */
    private fun bare(run: JsonObject): Boolean = run.s("type") == "text" && run.o("text").o("link") == null &&
        run.o("annotations").orEmpty().all { (k, v) -> if (k == "color") v == JsonPrimitive("default") else v == JsonPrimitive(false) }

    /** [was] (Notion's rich text) with its text changed to [next]: only the part that differs is new, the rest keeps its links and looks. */
    fun changedText(was: List<JsonElement>, next: String): JsonArray {
        if (next.isEmpty()) return JsonArray(emptyList())
        val runs = was.mapNotNull { (it as? JsonObject)?.let(::toWrite) }
        if (runs.all(::bare)) return JsonArray(listOf(text(next, null)))
        val old = runs.joinToString("", transform = ::textOf)
        var a = 0
        while (a < old.length && a < next.length && old[a] == next[a]) a++
        var z = 0
        while (z < old.length - a && z < next.length - a && old[old.length - 1 - z] == next[next.length - 1 - z]) z++
        // Never between the two halves of an emoji.
        if (a > 0 && old[a - 1].isHighSurrogate()) a--
        if (z > 0 && old[old.length - z].isLowSurrogate()) z--
        val tail = old.length - z
        fun cut(from: Int, to: Int): List<JsonObject> {
            var at = 0
            return runs.mapNotNull { r ->
                val start = at
                at += textOf(r).length
                if (at > from && start < to) piece(r, from - start, to - start) else null
            }
        }
        // Typed inside one piece (a bold word, a link's text): it looks as that piece does.
        var at = 0
        val inside = runs.firstOrNull { r ->
            val start = at
            at += textOf(r).length
            r.s("type") == "text" && start < a && tail < at
        }
        val added = next.substring(a, next.length - z)
        return JsonArray(cut(0, a) + (if (added.isEmpty()) emptyList() else listOf(text(added, inside))) + cut(tail, old.length))
    }

    private fun ids(list: List<JsonElement>): List<String> = list.mapNotNull { (it as? JsonObject).s("id") }

    private fun file(f: JsonElement): JsonElement {
        val url = (f as? JsonObject).o("external").s("url") ?: return f
        return jsonOf("name" to f.obj().s("name").orEmpty(), "type" to "external", "external" to mapOf("url" to url))
    }

    /**
     * [props] (Notion values as a form writes them) with what [was] (the page's properties as Notion
     * gave them) holds beside what the form shows. A list with more than one item is written as it
     * is: that is an undo, which has all of it.
     */
    fun keep(props: JsonObject, was: JsonObject?): JsonObject =
        JsonObject(props.mapValues { (name, v) -> was.o(name)?.let { old -> v.obj()?.let { rest(it, old) } } ?: v })

    private fun rest(v: JsonObject, old: JsonObject): JsonObject {
        for (type in listOf("title", "rich_text")) {
            val run = v.a(type).singleOrNull() as? JsonObject ?: continue
            if (old.a(type).isNotEmpty() && run.o("text") != null) return JsonObject(v + (type to changedText(old.a(type), textOf(run))))
        }
        for (type in listOf("people", "relation")) {
            if (v[type] !is JsonArray || v.a(type).size > 1 || old.a(type).size <= 1) continue
            val mine = ids(v.a(type)).map(Facets::pageKey)
            return JsonObject(v + (type to JsonArray(v.a(type) + ids(old.a(type).drop(1)).filter { Facets.pageKey(it) !in mine }.map { jsonOf("id" to it) })))
        }
        if (v["files"] is JsonArray && v.a("files").size <= 1 && old.a("files").size > 1) return JsonObject(v + ("files" to JsonArray(v.a("files") + old.a("files").drop(1).map(::file))))
        val date = v.o("date")
        if (date != null && "end" !in date) return TaskProps.keepEnd(old.o("date"), date.s("start"))
        return v
    }

    /** What puts the properties [names] back as [was] has them: all of it, also what no form shows. */
    fun restored(names: Collection<String>, was: JsonObject?): JsonObject = JsonObject(
        buildMap {
            for (name in names) {
                val old = was.o(name) ?: continue
                val back: Pair<String, JsonElement>? = when {
                    old.a("title").isNotEmpty() -> "title" to JsonArray(old.a("title").mapNotNull { (it as? JsonObject)?.let(::toWrite) })
                    old.a("rich_text").isNotEmpty() -> "rich_text" to JsonArray(old.a("rich_text").mapNotNull { (it as? JsonObject)?.let(::toWrite) })
                    old.a("people").size > 1 -> "people" to JsonArray(ids(old.a("people")).map { jsonOf("id" to it) })
                    old.a("relation").size > 1 -> "relation" to JsonArray(ids(old.a("relation")).map { jsonOf("id" to it) })
                    old.a("files").isNotEmpty() -> "files" to JsonArray(old.a("files").map(::file))
                    old.o("date") != null -> "date" to JsonObject(old.o("date")!! + ("end" to (old.o("date")!!["end"] ?: JsonNull)))
                    else -> null
                }
                if (back != null) put(name, JsonObject(mapOf(back)))
            }
        },
    )
}
