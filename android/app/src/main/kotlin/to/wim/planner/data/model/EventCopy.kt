package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Moving an event to a calendar of another Google account ("Omzetten naar tijdslot"): Google can
 * only move within one account, so there the event is copied and the original removed. Plain, so
 * it is unit tested.
 */
object EventCopy {
    /** What Google lets an app write on a new event; the rest (id, organizer, links) is Google's own. */
    private val WRITABLE = listOf(
        "summary", "description", "location", "start", "end", "transparency", "visibility", "colorId", "reminders", "conferenceData",
    )

    private val GUEST_FIELDS = listOf("email", "displayName", "optional", "responseStatus", "comment", "additionalGuests", "resource")

    /**
     * True when [from] and [to] are calendars of different Google accounts: only then is an event
     * copied instead of moved. A calendar that is not in [calendars] counts as the same account,
     * so a move is tried and its error shown.
     */
    fun acrossAccounts(calendars: List<CalendarInfo>, from: String, to: String): Boolean {
        val a = calendars.firstOrNull { it.id == from }?.acct ?: return false
        val b = calendars.firstOrNull { it.id == to }?.acct ?: return false
        return a != b
    }

    /**
     * The body of the copy of [raw] (the event as Google holds it): every field that can be
     * written, with its guests. A copy is a single event: an occurrence does not take its series along.
     */
    fun body(raw: JsonObject): JsonObject {
        val out = LinkedHashMap<String, JsonElement>()
        for (k in WRITABLE) raw[k]?.let { out[k] = it }
        val guests = raw.a("attendees").mapNotNull { a ->
            val x = a as? JsonObject ?: return@mapNotNull null
            if (x.s("email").isNullOrBlank()) null else JsonObject(x.filterKeys { it in GUEST_FIELDS })
        }
        if (guests.isNotEmpty()) out["attendees"] = JsonArray(guests)
        return JsonObject(out)
    }
}
