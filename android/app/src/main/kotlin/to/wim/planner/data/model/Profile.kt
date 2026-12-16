package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI

/**
 * The main Google account's name and profile photo for the account button at the end of the top
 * bar (Wim, 2026-12-16). Read from the People API (`people/me`, the sign-in's `profile` scope),
 * only for the main account. The photo comes from Google's image server (*.googleusercontent.com,
 * docs/decisions.md). Windows: `src/lib/profile.js`.
 */
object Profile {
    /** The People API read for the main account's own names and photos. */
    const val ME_PATH = "people/me?personFields=names%2Cphotos"

    /** The size the photo is fetched at, in pixels (the button shows it at 28dp). */
    const val PHOTO_PX = 96

    /** A photo larger than this is not kept. */
    const val MAX_BYTES = 512 * 1024

    /** The account's display name and photo address; either can be missing. */
    data class Me(val name: String? = null, val photo: String? = null)

    /** True for an https address on Google's image server; any other photo address is not used. */
    fun isGooglePhoto(url: String?): Boolean {
        if (url == null || url.length > 2000) return false
        val u = runCatching { URI(url) }.getOrNull() ?: return false
        val host = u.host?.lowercase() ?: return false
        return u.scheme == "https" && (host == "googleusercontent.com" || host.endsWith(".googleusercontent.com"))
    }

    private fun JsonObject.primary(key: String, keep: (JsonObject) -> Boolean = { true }): JsonObject? {
        val list = a(key).mapNotNull { it as? JsonObject }.filter(keep)
        return list.firstOrNull { it.o("metadata").b("primary") == true } ?: list.firstOrNull()
    }

    /** `people/me` as [Me]; Google's own placeholder photo (`default`) counts as no photo. */
    fun meOf(person: JsonObject): Me {
        val name = person.primary("names").s("displayName")?.trim()?.ifEmpty { null }
        val photo = person.primary("photos") { it.b("default") != true }.s("url")?.takeIf(::isGooglePhoto)
        return Me(name, photo)
    }

    private val SIZE = Regex("=s\\d+(-c)?$")

    /** A photo address at [px] pixels: Google's "=s100" size at the end swapped; any other address as it is. */
    fun sized(url: String?, px: Int): String? {
        if (!isGooglePhoto(url)) return null
        return if (SIZE.containsMatchIn(url!!)) url.replace(SIZE, "=s$px-c") else url
    }

    /** The first letter of the name (or e-mail address), as a capital; "" without either. */
    fun initialOf(name: String?, email: String?): String {
        val s = (name?.trim()?.ifEmpty { null } ?: email?.trim()).orEmpty()
        if (s.isEmpty()) return ""
        val end = s.offsetByCodePoints(0, 1)
        return s.substring(0, end).uppercase()
    }

    /** This phone's copy of [Me] as JSON text. */
    fun encode(me: Me): String = JsonObject(
        buildMap {
            me.name?.let { put("name", JsonPrimitive(it)) }
            me.photo?.let { put("photo", JsonPrimitive(it)) }
        },
    ).toString()

    /** This phone's copy, checked; null when there is none or it can't be read. */
    fun decode(text: String?): Me? {
        if (text.isNullOrBlank()) return null
        val o = runCatching { PlannerJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val me = Me(o.s("name")?.trim()?.ifEmpty { null }, o.s("photo")?.takeIf(::isGooglePhoto))
        return if (me.name == null && me.photo == null) null else me
    }
}
