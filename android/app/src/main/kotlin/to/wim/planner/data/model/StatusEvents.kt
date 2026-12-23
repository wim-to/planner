package to.wim.planner.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneId

/**
 * Google Calendar's status events: out of office, focus time and working location (Google's
 * eventType). Google allows them only on the primary calendar of a work or school account (Google
 * Workspace); Planner reads them on every calendar and offers to make them only there.
 * Windows: lib/statusEvents.js.
 */
object StatusEvents {
    const val AWAY = "outOfOffice"
    const val FOCUS = "focusTime"
    const val WORK_LOCATION = "workingLocation"
    val TYPES = listOf(AWAY, FOCUS, WORK_LOCATION)

    const val HOME = "home"
    const val OFFICE = "office"
    const val CUSTOM = "custom"
    val PLACES = listOf(HOME, OFFICE, CUSTOM)
    private val PLACE_TYPE = mapOf(HOME to "homeOffice", OFFICE to "officeLocation", CUSTOM to "customLocation")

    /** The settings of a status event: decline new invitations (with a message), or a working location's place. */
    data class Settings(
        val autoDecline: Boolean = false,
        val declineMessage: String = "",
        val place: String = HOME,
        val placeLabel: String = "",
        /** [DECLINE_ALL] when Google also declines the meetings already accepted; Planner can't choose it, only keep it. */
        val declineMode: String? = null,
        /** A focus time's chat status when it isn't "do not disturb"; kept like [declineMode]. */
        val chatStatus: String? = null,
    )

    const val DECLINE_ALL = "declineAllConflictingInvitations"

    /** The status settings [e] has now. */
    fun of(e: CalEvent): Settings = Settings(e.autoDecline, e.declineMessage, e.place ?: HOME, e.placeLabel, e.declineMode, e.chatStatus)

    fun isStatus(e: CalEvent): Boolean = e.eventType in TYPES

    /** Out of office and a working location take no tasks; focus time does, as any timed event. */
    fun takesNoTasks(e: CalEvent): Boolean = e.eventType == AWAY || e.eventType == WORK_LOCATION

    /** The status fields of a Google event, as [CalEvent] keeps them (place null when not a working location). */
    fun fromGoogle(o: JsonObject): Settings? {
        fun obj(k: String) = o[k] as? JsonObject
        fun str(x: JsonObject?, k: String) = (x?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content
        return when (str(o, "eventType")) {
            AWAY, FOCUS -> {
                val p = obj(if (str(o, "eventType") == AWAY) "outOfOfficeProperties" else "focusTimeProperties")
                val mode = str(p, "autoDeclineMode")
                Settings(autoDecline = mode != null && mode != "declineNone", declineMessage = str(p, "declineMessage").orEmpty(), declineMode = mode.takeIf { it == DECLINE_ALL }, chatStatus = str(p, "chatStatus")?.takeIf { it != "doNotDisturb" })
            }
            WORK_LOCATION -> {
                val w = obj("workingLocationProperties")
                val type = str(w, "type")
                val office = w?.get("officeLocation") as? JsonObject
                val custom = w?.get("customLocation") as? JsonObject
                val place = when {
                    type == "officeLocation" || office != null -> OFFICE
                    type == "customLocation" || custom != null -> CUSTOM
                    else -> HOME
                }
                Settings(place = place, placeLabel = str(office, "label") ?: str(custom, "label") ?: "")
            }
            else -> null
        }
    }

    /**
     * True when Google takes status events on this calendar: your own primary calendar of a work or
     * school account. A personal account's address ends in gmail.com or googlemail.com.
     */
    fun canHold(cal: CalendarInfo?): Boolean =
        cal != null && cal.primary && cal.accessRole == "owner" && !cal.birthdays &&
            !Regex("@(gmail|googlemail)\\.com$", RegexOption.IGNORE_CASE).containsMatchIn(cal.id)

    /** What a working location shows: its own label, else its title, else the word for the place. */
    fun placeName(place: String?, placeLabel: String, title: String, words: Map<String, String>): String =
        placeLabel.takeIf { place != HOME && it.isNotEmpty() } ?: title.ifEmpty { words[place ?: HOME].orEmpty() }

    /** Google's status fields of an event of [type] with [s]. [edit]: for an event that exists, where only null empties a text. */
    fun props(type: String, s: Settings, edit: Boolean = false): Map<String, JsonElement> = when (type) {
        AWAY, FOCUS -> {
            val m = LinkedHashMap<String, JsonElement>()
            m["autoDeclineMode"] = JsonPrimitive(if (s.autoDecline) s.declineMode ?: "declineOnlyNewConflictingInvitations" else "declineNone")
            s.declineMessage.trim().let { if (it.isNotEmpty() || edit) m["declineMessage"] = if (it.isEmpty()) JsonNull else JsonPrimitive(it) }
            if (type == FOCUS) m["chatStatus"] = JsonPrimitive(s.chatStatus ?: "doNotDisturb")
            mapOf((if (type == AWAY) "outOfOfficeProperties" else "focusTimeProperties") to JsonObject(m))
        }
        WORK_LOCATION -> {
            val p = if (s.place in PLACES) s.place else HOME
            val label = s.placeLabel.trim()
            val inner = if (p == HOME || (label.isEmpty() && !edit)) JsonObject(emptyMap()) else JsonObject(mapOf("label" to (if (label.isEmpty()) JsonNull else JsonPrimitive(label))))
            val t = PLACE_TYPE.getValue(p)
            mapOf("workingLocationProperties" to JsonObject(mapOf("type" to JsonPrimitive(t), t to inner)))
        }
        else -> emptyMap()
    }

    /** The fixed fields Google asks of a new status event of [type]. */
    fun fixed(type: String): Map<String, JsonElement> = when (type) {
        AWAY, FOCUS -> mapOf("eventType" to JsonPrimitive(type), "transparency" to JsonPrimitive("opaque"))
        WORK_LOCATION -> mapOf(
            "eventType" to JsonPrimitive(type),
            "transparency" to JsonPrimitive("transparent"),
            "visibility" to JsonPrimitive("public"),
        )
        else -> emptyMap()
    }

    data class Times(val start: Long, val end: Long, val allDay: Boolean)

    /**
     * The times Google takes: out of office and focus time are never all-day events (a whole day is
     * midnight to midnight), an all-day working location is one day.
     */
    fun times(type: String, start: Long, end: Long, allDay: Boolean, zone: ZoneId): Times {
        if (!allDay) return Times(start, end, false)
        val day = Dates.dayOf(start, zone)
        return when (type) {
            WORK_LOCATION -> Times(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1), zone), true)
            AWAY, FOCUS -> Times(Dates.startOfDay(day, zone), Dates.startOfDay(Dates.dayOf(end, zone), zone), false)
            else -> Times(start, end, allDay)
        }
    }
}
