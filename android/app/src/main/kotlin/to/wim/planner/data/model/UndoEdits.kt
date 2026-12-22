package to.wim.planner.data.model

import kotlinx.serialization.json.JsonNull
import to.wim.planner.data.api.EventDraft
import java.time.ZoneId

/**
 * "Ongedaan maken" after saving (spec 4): what puts an edit back. Plain, so it is unit tested.
 * The PC does the same in `windows/src/lib/undoEdits.js`.
 */
object UndoEdits {
    /**
     * The draft that writes [e]'s old values back over what [draft] changed, or null when there is
     * no undo: a changed guest list (Google already told the guests).
     */
    fun eventDraft(e: CalEvent, draft: EventDraft): EventDraft? {
        if (draft.guests != null) return null
        val status = StatusEvents.isStatus(e)
        return EventDraft(
            title = e.title,
            start = e.start,
            end = e.end,
            allDay = e.allDay,
            description = e.description.takeIf { draft.description != null },
            location = e.location.takeIf { draft.location != null },
            free = e.free,
            // Only an event that didn't repeat gets here: a changed series has no undo.
            repeat = draft.repeat?.let { EventRepeat.Rule() },
            style = draft.style?.let { EventStyle.Choice(e.projectId, EventStyle.ownColor(e)) },
            statusType = e.eventType.takeIf { status && draft.statusType != null },
            status = StatusEvents.Settings(e.autoDecline, e.declineMessage, e.place ?: StatusEvents.HOME, e.placeLabel),
            timeZone = draft.timeZone?.let { EventExtras.zoneOf(e, ZoneId.systemDefault()).id },
            visibility = draft.visibility?.let { e.visibility },
            // A new Meet link goes again; one taken away comes back as it was.
            conference = draft.conference?.let { e.conference ?: JsonNull },
            rights = draft.rights?.let { e.rights },
            attachments = draft.attachments?.let { e.attachments },
            reminders = draft.reminders?.let { EventReminders.Choice(e.reminders) },
        )
    }

    /** The Toggl edit that puts [entry] back as it was before an edit. */
    fun togglEdit(entry: TimeEntry): TogglEdit =
        TogglEdit(entry.description, entry.togglProjectId, entry.start, entry.end, entry.togglTaskId, entry.billable)
}
