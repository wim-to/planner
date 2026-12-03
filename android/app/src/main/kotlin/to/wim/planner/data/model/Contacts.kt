package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject

/**
 * Google Contacts as guest suggestions (spec section 4, "Gasten"): your contacts, the people you
 * e-mailed ("other contacts") and, for a Google Workspace account, your organisation's directory.
 * Kept in memory only. Windows: `src/lib/contacts.js`.
 */
object Contacts {
    /** Load the contacts again after this long. */
    const val TTL_MS = 30 * 60 * 1000L

    /** The contacts of every Google account; [reauth]: the main sign-in lacks the contacts scopes. */
    data class State(val list: List<Guest> = emptyList(), val reauth: Boolean = false)

    private fun key(s: String) = s.trim().lowercase()

    /** One person of the People API as guests: one per address, with the primary name. */
    fun guestsOf(person: JsonObject): List<Guest> {
        val names = person.a("names").mapNotNull { it as? JsonObject }
        val name = (names.firstOrNull { it.o("metadata").b("primary") == true } ?: names.firstOrNull()).s("displayName").orEmpty().trim()
        return person.a("emailAddresses").mapNotNull { e ->
            val email = (e as? JsonObject).s("value").orEmpty().trim()
            if ('@' in email) Guest(email, name) else null
        }
    }

    /** The lists joined, every address once; the first list with a name for an address gives it. */
    fun merge(vararg lists: List<Guest>): List<Guest> {
        val seen = LinkedHashMap<String, Guest>()
        for (list in lists) for (g in list) {
            if (g.email.isBlank()) continue
            val k = key(g.email)
            val prev = seen[k]
            if (prev == null) seen[k] = g
            else if (prev.name.isEmpty() && g.name.isNotEmpty()) seen[k] = prev.copy(name = g.name)
        }
        return seen.values.toList()
    }
}
