package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.text.Normalizer

/** A guest as the event form edits it. */
data class Guest(val email: String, val name: String = "", val optional: Boolean = false)

/**
 * Guests of an event you organize: the chips in the Afspraak form, the suggestions while typing and
 * the attendees list written to Google (spec section 4, "Gasten"). Windows: `src/lib/guests.js`.
 */
object Guests {
    private val EMAIL = Regex("^[^\\s@,;<>()\"]+@[^\\s@,;<>()\"]+\\.[^\\s@,;<>()\"]{2,}$")
    private val NAMED = Regex("([^,;<>]*)<([^<>]*)>")
    private val SPLIT = Regex("[\\s,;<>]+")

    private fun key(s: String) = s.trim().lowercase()

    /** Case- and accent-insensitive text for matching. */
    private fun fold(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    /** A plausible e-mail address (something@domain.tld, no spaces). */
    fun isEmail(s: String): Boolean = EMAIL.matches(s.trim())

    /** The guests of an event: without you and rooms. */
    fun of(attendees: List<Attendee>): List<Guest> = attendees.filter { !it.self && !it.resource && it.email.isNotBlank() }.map { Guest(it.email, it.name.orEmpty(), it.optional) }

    /** May the guest list be edited: a new event, one you organize, or one without guests. */
    fun canEdit(isNew: Boolean, organizerSelf: Boolean, hasGuests: Boolean): Boolean = isNew || organizerSelf || !hasGuests

    data class Added(val list: List<Guest>, val rest: String)

    /**
     * Adds the addresses in [text] (split on commas, semicolons, spaces; "Name <a@b.be>" works too).
     * Invalid ones stay in [Added.rest]; duplicates and your own addresses ([own]) are skipped.
     * [known] gives the names of guests seen before.
     */
    fun add(list: List<Guest>, text: String, own: Collection<String> = emptyList(), known: List<Guest> = emptyList()): Added {
        val out = list.toMutableList()
        val have = out.map { key(it.email) }.toMutableSet()
        val mine = own.map(::key).toSet()
        val names = known.associate { key(it.email) to it.name }
        val parts = mutableListOf<Triple<String, String, String>>()
        // "Name <address>" up to the previous comma or semicolon; the rest word by word.
        val loose = NAMED.replace(text) { m ->
            parts += Triple(m.groupValues[2].trim(), m.groupValues[1].trim().removeSurrounding("\""), m.groupValues[2].trim())
            " "
        }
        loose.split(SPLIT).filter { it.isNotEmpty() }.forEach { parts += Triple(it, "", it) }
        val rest = mutableListOf<String>()
        for ((email, name, raw) in parts) {
            if (!isEmail(email)) {
                rest += raw
                continue
            }
            val k = key(email)
            if (k in have || k in mine) continue
            have += k
            out += Guest(email, name.ifEmpty { names[k].orEmpty() })
        }
        return Added(out, rest.joinToString(" "))
    }

    fun remove(list: List<Guest>, email: String): List<Guest> = list.filter { key(it.email) != key(email) }

    /** [list] with the guest at [email] optional or not. */
    fun setOptional(list: List<Guest>, email: String, optional: Boolean): List<Guest> = list.map { if (key(it.email) == key(email)) it.copy(optional = optional) else it }

    /** Did the set of guest addresses (case ignored), or who is optional, change? */
    fun changed(before: List<Guest>, after: List<Guest>): Boolean = before.map { key(it.email) to it.optional }.toSet() != after.map { key(it.email) to it.optional }.toSet()

    /** Every guest seen in the loaded events, once, with the first name found. */
    fun known(events: List<CalEvent>): List<Guest> {
        val seen = LinkedHashMap<String, Guest>()
        for (e in events) for (a in e.attendees) {
            if (a.self || a.resource || a.email.isBlank()) continue
            val k = key(a.email)
            val prev = seen[k]
            if (prev == null) seen[k] = Guest(a.email, a.name.orEmpty())
            else if (prev.name.isEmpty() && !a.name.isNullOrEmpty()) seen[k] = prev.copy(name = a.name)
        }
        return seen.values.toList()
    }

    /** Known guests matching [query] (name or address), minus [exclude] and [own]; a match at the start first. */
    fun suggest(known: List<Guest>, query: String, exclude: List<Guest> = emptyList(), own: Collection<String> = emptyList(), limit: Int = 5): List<Guest> {
        val q = fold(query).trim()
        if (q.isEmpty()) return emptyList()
        val skip = (exclude.map { key(it.email) } + own.map(::key)).toSet()
        return known.asSequence()
            .filter { key(it.email) !in skip }
            .mapNotNull { g ->
                val email = fold(g.email)
                val name = fold(g.name)
                if (q !in email && q !in name) return@mapNotNull null
                val first = email.startsWith(q) || name.startsWith(q) || name.split(Regex("\\s+")).any { it.startsWith(q) }
                g to if (first) 0 else 1
            }
            .sortedWith(compareBy<Pair<Guest, Int>> { it.second }.thenBy { it.first.name.ifEmpty { it.first.email } })
            .take(limit)
            .map { it.first }
            .toList()
    }

    /**
     * The attendees to write: kept entries exactly as Google has them (response and all), you and
     * rooms always kept, new guests as {email, displayName?, optional?}. [before]: the guests the form
     * opened with. Only what changed since is written: a guest added on another device, or on the
     * series and not on this occurrence, stays (audit 2026-12-22, round 16).
     */
    fun merge(raw: List<JsonElement>, guests: List<Guest>, before: List<Guest>? = null): JsonArray {
        val want = LinkedHashMap<String, Guest>()
        guests.forEach { want.putIfAbsent(key(it.email), it) }
        if (before != null) {
            val had = before.associateBy { key(it.email) }
            val there = raw.mapNotNull { it as? JsonObject }.filter { it.b("self") != true && it.b("resource") != true }.associateBy { key(it.s("email").orEmpty()) }
            for ((k, x) in there) {
                val optional = x.b("optional") == true
                if (k !in had && k !in want) want[k] = Guest(x.s("email").orEmpty(), optional = optional)
                want[k]?.let { g -> if (had[k]?.optional == g.optional) want[k] = g.copy(optional = optional) }
            }
            for (k in had.keys) if (k !in there) want.remove(k)
        }
        val out = mutableListOf<JsonElement>()
        val kept = mutableSetOf<String>()
        for (a in raw) {
            val x = a as? JsonObject ?: continue
            val k = key(x.s("email").orEmpty())
            if (x.b("self") == true || x.b("resource") == true || k in want) {
                val g = if (x.b("self") == true || x.b("resource") == true) null else want[k]
                out += if (g != null && g.optional != (x.b("optional") == true)) JsonObject(x + ("optional" to JsonPrimitive(g.optional))) else x
                kept += k
            }
        }
        for ((k, g) in want) {
            if (k in kept) continue
            out += JsonObject(
                buildMap {
                    put("email", JsonPrimitive(g.email))
                    if (g.name.isNotEmpty()) put("displayName", JsonPrimitive(g.name))
                    if (g.optional) put("optional", JsonPrimitive(true))
                },
            )
        }
        return JsonArray(out)
    }
}
