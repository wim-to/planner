package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Text as Notion takes it in a request. Windows/web: lib/notionText.js. */
object NotionText {
    /** Notion takes at most this many characters in one piece of text. */
    const val MAX = 2000

    /** Text pieces as Notion takes them: at most [MAX] characters each, without the fields it only gives. */
    private fun sentRuns(runs: JsonArray): JsonArray = JsonArray(
        runs.flatMap { el ->
            val run = (el as? JsonObject)?.let { JsonObject(it - "plain_text" - "href") } ?: return@flatMap listOf(el)
            val s = run.o("text").s("content")
            if (s == null || s.length <= MAX) return@flatMap listOf(run)
            val parts = mutableListOf<JsonElement>()
            var i = 0
            while (i < s.length) {
                var end = minOf(s.length, i + MAX)
                // Never between the two halves of an emoji.
                if (end < s.length && s[end - 1].isHighSurrogate()) end--
                parts += JsonObject(run + ("text" to JsonObject(run.o("text")!! + ("content" to JsonPrimitive(s.substring(i, end))))))
                i = end
            }
            parts
        },
    )

    /** Every property as it is sent to Notion. */
    fun sent(props: JsonObject): JsonObject = JsonObject(
        props.mapValues { (_, v) ->
            val type = listOf("title", "rich_text").firstOrNull { v.obj()?.get(it) is JsonArray } ?: return@mapValues v
            JsonObject(v.obj()!! + (type to sentRuns(v.obj()!!.getValue(type) as JsonArray)))
        },
    )
}
