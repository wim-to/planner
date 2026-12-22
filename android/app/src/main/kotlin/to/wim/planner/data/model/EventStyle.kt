package to.wim.planner.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.ZoneId

/**
 * An event's Planner project and colour, kept on the Google event itself (Windows/web:
 * lib/eventStyle.js), so every device and Google Calendar see the same:
 * - `extendedProperties.private.plannerProject`: the id of the Planner project ("" = none);
 * - `colorId`: the event's colour in Google Calendar. With a project and no colour of its own,
 *   Planner writes the Google colour nearest to the project's and notes it in
 *   `extendedProperties.private.plannerAutoColor`, so that colour still counts as the project's
 *   (also after the project's colour changes) and a colour picked in Google Calendar counts as
 *   the event's own.
 * Which colour shows: the event's own colour, else its project's, else its calendar's.
 */
object EventStyle {
    const val PROJECT = "plannerProject"
    const val AUTO_COLOR = "plannerAutoColor"

    /** What the event form chose: a project id and an own colour (colorId "1".."11"), each null for none. */
    data class Choice(val projectId: String?, val color: String?)

    /** The colour the event was given itself, or null when it follows its project or calendar. */
    fun ownColor(e: CalEvent): String? {
        val id = e.colorId ?: return null
        if (id !in GoogleCalendarClient.EVENT_COLORS) return null
        return if (id == e.autoColor) null else id
    }

    /** The colour (hex) an event shows in Planner. */
    fun color(e: CalEvent, projectColor: String?, calendarColor: String?): String? =
        ownColor(e)?.let { GoogleCalendarClient.EVENT_COLORS[it] }
            ?: projectColor
            ?: e.colorId?.let { GoogleCalendarClient.EVENT_COLORS[it] }
            ?: calendarColor

    /**
     * The Google fields that give [e] (null for a new event) [choice]: only what changes, so a
     * change made elsewhere since loading stays. [projectColor] gives a project's colour by id.
     */
    fun fields(e: CalEvent?, choice: Choice, projectColor: (String) -> String?): LinkedHashMap<String, JsonElement> {
        val project = choice.projectId?.takeIf { it.isNotEmpty() }
        val priv = LinkedHashMap<String, JsonElement>()
        if (project != e?.projectId) priv[PROJECT] = JsonPrimitive(project.orEmpty())
        val auto = if (choice.color != null) null else project?.let { GoogleCalendarClient.nearestColor(projectColor(it)) }
        val want = choice.color ?: auto
        val out = LinkedHashMap<String, JsonElement>()
        if (want != e?.colorId) out["colorId"] = want?.let(::JsonPrimitive) ?: JsonNull
        if (auto.orEmpty() != e?.autoColor.orEmpty()) priv[AUTO_COLOR] = JsonPrimitive(auto.orEmpty())
        if (priv.isNotEmpty()) out["extendedProperties"] = JsonObject(mapOf("private" to JsonObject(priv)))
        return out
    }

    /** For a new event: the same fields, without empty values (nothing to clear yet). */
    fun newFields(choice: Choice, projectColor: (String) -> String?): Map<String, JsonElement> {
        val out = fields(null, choice, projectColor)
        if (out["colorId"] == JsonNull) out.remove("colorId")
        val priv = ((out["extendedProperties"] as? JsonObject)?.get("private") as? JsonObject)
            ?.filterValues { (it as? JsonPrimitive)?.content?.isNotEmpty() == true }
        if (priv.isNullOrEmpty()) out.remove("extendedProperties") else out["extendedProperties"] = JsonObject(mapOf("private" to JsonObject(priv)))
        return out
    }

    /**
     * Whether the project and colour of an event can be set: in a calendar you can write, also on
     * an invitation (Windows/web: canStyle). Both live on your own copy of the event (a private
     * extended property and `colorId`), so the organizer and the other guests never see the change.
     * A slot takes its project from its name instead; a phone calendar holds neither.
     */
    fun canSet(writable: Boolean, isSlot: Boolean, onDevice: Boolean = false): Boolean = writable && !isSlot && !onDevice

    /**
     * Whether saving [draft] into [calendarId] only sets the project, colour or reminders of [e]
     * (Windows/web: onlyStyle): nothing the guests see, so they are not told and an invitation can take it.
     */
    fun onlyStyle(e: CalEvent, calendarId: String, draft: EventDraft, zone: ZoneId): Boolean {
        if (draft.guests != null || draft.repeat != null || calendarId != e.calendarId) return false
        val fields = GoogleCalendarClient.changedFields(e, draft, zone)
        return (draft.style != null || "reminders" in fields) && fields.keys.all { it == "reminders" }
    }
}
