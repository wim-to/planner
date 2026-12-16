package to.wim.planner.data.api

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.model.Birthdays
import to.wim.planner.data.model.Contacts
import to.wim.planner.data.model.Guest
import to.wim.planner.data.model.Profile
import to.wim.planner.data.model.a
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.net.URLEncoder

/**
 * Google Contacts through the People API with the Google sign-in's token, read only: guest
 * suggestions (spec section 4, "Gasten"). Windows: `src/lib/contacts.js`.
 */
class GoogleContactsClient(private val caller: ServiceCaller, private val base: String = BASE) {
    /** The same client for another Google account (null = the main account). */
    fun account(acct: String?): GoogleContactsClient = GoogleContactsClient(caller.forAccount(acct), base)

    /**
     * Your contacts, the organisation's directory and "other contacts", merged. [Contacts.State.reauth]
     * when the sign-in lacks the contacts scopes; a kind Google refuses otherwise is left out.
     */
    suspend fun load(): Contacts.State = coroutineScope {
        val results = KINDS.map { (path, field) -> async { runCatching { loadKind(path, field) } } }.awaitAll()
        Contacts.State(
            list = Contacts.merge(*results.map { it.getOrDefault(emptyList()) }.toTypedArray()),
            reauth = results.any { r -> r.exceptionOrNull()?.let(GoogleScope::isScopeError) == true },
        )
    }

    /**
     * The year of birth of each contact behind a birthday event ([Birthdays]); null for one without
     * a year. A contact Google could not answer for is left out. Throws when the call fails.
     */
    suspend fun birthYears(contacts: List<String>): Map<String, Int?> {
        val out = mutableMapOf<String, Int?>()
        contacts.filter(Birthdays::isContact).distinct().chunked(Birthdays.BATCH).forEach { chunk ->
            val r = caller.obj("GET", "$base/people:batchGet?personFields=birthdays" + chunk.joinToString("") { "&resourceNames=${enc(it)}" })
            r.a("responses").forEach { x ->
                val o = x as? JsonObject ?: return@forEach
                val name = o.s("requestedResourceName") ?: return@forEach
                val person = o.o("person") ?: return@forEach
                out[name] = Birthdays.birthYearOf(person)
            }
        }
        return out
    }

    /** The account's own name and photo, for the account button ([Profile]); throws when the call fails. */
    suspend fun me(): Profile.Me = Profile.meOf(caller.obj("GET", "$base/${Profile.ME_PATH}"))

    private suspend fun loadKind(path: String, field: String): List<Guest> {
        val out = mutableListOf<Guest>()
        var page: String? = null
        var n = 0
        do {
            val r = caller.obj("GET", "$base/$path&pageSize=1000" + (page?.let { "&pageToken=${enc(it)}" } ?: ""))
            r.a(field).forEach { p -> (p as? JsonObject)?.let { out += Contacts.guestsOf(it) } }
            page = r.s("nextPageToken")
        } while (page != null && ++n < MAX_PAGES)
        return out
    }

    companion object {
        const val BASE = "https://people.googleapis.com/v1"

        /** At most this many pages of 1000 per kind, so a huge address book stays a quick load. */
        const val MAX_PAGES = 5

        private const val READ = "names%2CemailAddresses"

        /** Path with query, and the field of the answer that holds the people. */
        val KINDS = listOf(
            "people/me/connections?personFields=$READ" to "connections",
            "people:listDirectoryPeople?readMask=$READ&sources=DIRECTORY_SOURCE_TYPE_DOMAIN_PROFILE&sources=DIRECTORY_SOURCE_TYPE_DOMAIN_CONTACT" to "people",
            "otherContacts?readMask=$READ" to "otherContacts",
        )

        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
    }
}
