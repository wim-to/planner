package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.util.UUID

/** One Google Maps place under the location field: its name, the rest of its address, and both together. */
data class PlaceSuggestion(val id: String, val main: String, val secondary: String, val text: String)

/**
 * Place suggestions for an event's location, through the Planner server (worker/src/places.js), so
 * the app never holds the Maps key. The same rules as Windows' `lib/places.js`.
 */
object Places {
    /** Fewer characters give mostly noise: no suggestions below this. */
    const val MIN_CHARS = 3

    /** Wait this long after the last key before asking. */
    const val DEBOUNCE_MS = 250L

    /**
     * Google's language and region: the app's language and the region of the phone's own locale
     * ("nl", "en-BE" -> nl, be), which puts nearby places first without asking where the phone is.
     */
    fun locale(language: String?, systemTag: String?): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (language != null && Regex("^[a-z]{2,3}$").matches(language)) out["language"] = language
        Regex("^[a-z]{2,3}[-_]([A-Za-z]{2})\\b").find(systemTag.orEmpty())?.let { out["region"] = it.groupValues[1].lowercase() }
        return out
    }

    /** Whether the typed text is worth asking about (and isn't the place that was just picked). */
    fun shouldSearch(text: String, picked: String = ""): Boolean {
        val v = text.trim()
        return v.length in MIN_CHARS..200 && v != picked.trim()
    }

    /** The server's answer as suggestions. */
    fun suggestions(answer: JsonObject?): List<PlaceSuggestion> = answer.a("suggestions").mapNotNull {
        val o = it.obj()
        val id = o.s("id").orEmpty()
        val main = o.s("main").orEmpty()
        if (id.isEmpty() || main.isEmpty()) null else PlaceSuggestion(id, main, o.s("secondary").orEmpty(), o.s("text").orEmpty().ifEmpty { main })
    }
}

/**
 * One device's place searches. Suggestions share one session token until a pick ends it; Google
 * then bills the session as one place lookup. [call] posts to the server and answers the status
 * (0: no answer) with the body. After "not set up" (503) it stops asking until the app starts again.
 */
class PlaceSearch(
    private val call: suspend (path: String, body: JsonObject) -> Pair<Int, JsonObject?>,
    private val where: () -> Map<String, String> = { emptyMap() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    @Volatile private var session: String? = null
    @Volatile var available = true
        private set

    suspend fun suggest(text: String): List<PlaceSuggestion> {
        if (!available || !Places.shouldSearch(text)) return emptyList()
        val token = session ?: newId().also { session = it }
        val (status, body) = call("autocomplete", jsonOf("input" to text.trim(), "session" to token, *where().toList().toTypedArray()))
        if (status == 503) available = false
        return if (status == 200) Places.suggestions(body) else emptyList()
    }

    /** The location text for a chosen place: "Name, address" as Google Calendar shows it. */
    suspend fun pick(s: PlaceSuggestion): String {
        val token = session ?: newId()
        session = null
        val (status, body) = call("pick", jsonOf("id" to s.id, "session" to token, "main" to s.main, "text" to s.text, *where().toList().toTypedArray()))
        return body.s("location")?.takeIf { status == 200 && it.isNotBlank() } ?: s.text
    }

    /** Typing stopped without a pick: the next text starts a new session. */
    fun reset() {
        session = null
    }
}
