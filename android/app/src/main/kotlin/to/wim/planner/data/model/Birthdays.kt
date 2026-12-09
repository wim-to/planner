package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.ZoneId

/**
 * The age on Google's birthdays (spec section 2, "Verjaardagen"). A birthday event has no year of
 * birth, only the contact it comes from (`birthdayProperties.contact`, "people/c123"); that
 * contact's birthday in Google Contacts may have the year (people:batchGet, read only, the same
 * sign-in as the guest suggestions). Years are kept in memory only. Windows: `src/lib/birthdays.js`.
 */
object Birthdays {
    /** At most this many contacts per people:batchGet (Google's limit). */
    const val BATCH = 200

    /** Ask Google again for a contact's year after this long (a year added in Contacts shows up). */
    const val YEARS_TTL_MS = 12 * 60 * 60 * 1000L

    private val CONTACT = Regex("^people/[A-Za-z0-9_-]+$")

    fun isContact(s: String?): Boolean = s != null && CONTACT.matches(s)

    /** The contact of a birthday event that may have a year: only real birthdays, not anniversaries. */
    fun contactOf(event: JsonObject): String? {
        val p = event.o("birthdayProperties") ?: return null
        val type = p.s("type")
        if (type != null && type != "birthday") return null
        return p.s("contact")?.takeIf(::isContact)
    }

    /** The year of birth in a People API person (its `birthdays`), the primary one first; null without one. */
    fun birthYearOf(person: JsonObject?): Int? {
        val list = person?.a("birthdays")?.mapNotNull { it as? JsonObject } ?: return null
        return list.sortedByDescending { it.o("metadata")?.b("primary") == true }
            .firstNotNullOfOrNull { b -> b.o("date").i("year")?.takeIf { it > 0 } }
    }

    /** The age in the year of [start] (epoch ms in [zone]), or null when there is no year or it makes no sense. */
    fun ageOn(birthYear: Int?, start: Long, zone: ZoneId): Int? {
        birthYear ?: return null
        val age = Instant.ofEpochMilli(start).atZone(zone).year - birthYear
        return age.takeIf { it in 1..149 }
    }

    /** "Jan (42)"; the title as it is without an age. */
    fun titleWithAge(title: String, age: Int?): String = if (age == null) title else "$title ($age)"

    /** The events with an age in their title where the contact's year is known. */
    fun withAges(events: List<CalEvent>, years: Map<String, Int?>, zone: ZoneId): List<CalEvent> = events.map { e ->
        val age = e.birthdayContact?.let { ageOn(years[it], e.start, zone) }
        if (age == null) e else e.copy(title = titleWithAge(e.title, age))
    }
}
