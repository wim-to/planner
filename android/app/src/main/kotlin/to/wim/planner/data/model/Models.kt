package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A Google calendar from `users/me/calendarList`. */
@Serializable
data class CalendarInfo(
    val id: String,
    val name: String,
    val color: String? = null,
    /** owner, writer, reader or freeBusyReader. */
    val accessRole: String = "reader",
    val primary: Boolean = false,
    /** Minutes of the calendar's default popup reminders. */
    val defaultReminders: List<Int> = emptyList(),
    /** The Google account that owns it, else the first that lists it (main first): its events are read and written with that account. */
    val acct: String = "main",
    /** Google's birthdays of this account, shown as a calendar of their own (read only). */
    val birthdays: Boolean = false,
    /** The e-mail of the account that owns a secondary calendar (Google's `dataOwner`); decides [acct]. */
    val dataOwner: String? = null,
    /** Whether Google makes Meet links in it ([EventExtras]). */
    val meet: Boolean = true,
) {
    val writable: Boolean get() = accessRole == "owner" || accessRole == "writer"
}

@Serializable
data class Attendee(
    val email: String,
    val name: String? = null,
    val self: Boolean = false,
    val resource: Boolean = false,
    val organizer: Boolean = false,
    /** needsAction, declined, tentative, accepted. */
    val response: String? = null,
    /** Needn't come. */
    val optional: Boolean = false,
    /** The note with the answer and the extra people they bring: kept when the guests are written from here. */
    val comment: String? = null,
    val extra: Int = 0,
)

/** One event from `calendars/{id}/events` (singleEvents=true). */
@Serializable
data class CalEvent(
    val calendarId: String,
    val id: String,
    val title: String,
    val description: String = "",
    val location: String = "",
    /** Start and end in epoch ms; for an all-day event the end is the exclusive next day at 00:00. */
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    /**
     * Shown as all-day but kept with times in Google: it runs from 0:00 to 0:00 ([Dates.isWholeDays]).
     * Times written for it stay times ([GoogleCalendarClient.asDates]).
     */
    val timedAllDay: Boolean = false,
    /** Exact Google values, so an all-day event keeps its dates. */
    val startDate: String? = null,
    val endDate: String? = null,
    val free: Boolean = false,
    val colorId: String? = null,
    val eventType: String = "default",
    val attendees: List<Attendee> = emptyList(),
    val organizerSelf: Boolean = true,
    val htmlLink: String? = null,
    val recurring: Boolean = false,
    /** Popup reminder minutes of the event itself; null = the calendar's defaults. */
    val reminders: List<Int>? = null,
    /** The series this instance belongs to. */
    val recurringEventId: String? = null,
    /** Where an occurrence stands in its series (epoch ms); it stays when the occurrence is moved on its own. */
    val originalStart: Long? = null,
    /** Video call link (hangoutLink or a conferenceData video entry point). */
    val joinUrl: String? = null,
    /** The iCalendar UID (Google's iCalUID), which finds the same event in a calendar on the phone. */
    val uid: String? = null,
    /** The Planner project the event belongs to, kept on the Google event ([EventStyle]). */
    val projectId: String? = null,
    /** The colour Planner wrote for that project ([EventStyle]): not a colour of the event's own. */
    val autoColor: String? = null,
    /** The meeting note linked to the event, a Notion page id, and its title when linked ([MeetingNotes]). */
    val noteId: String? = null,
    val noteTitle: String? = null,
    /** Out of office, focus time: declines new invitations, with this message ([StatusEvents]). */
    val autoDecline: Boolean = false,
    val declineMessage: String = "",
    /** What Google keeps beside them that Planner has no choice for ([StatusEvents.Settings]). */
    val declineMode: String? = null,
    val chatStatus: String? = null,
    /** A working location's place (home, office, custom) and its label; null for other events. */
    val place: String? = null,
    val placeLabel: String = "",
    /** A birthday's contact ("people/c123"), for its age ([Birthdays]); null for other events. */
    val birthdayContact: String? = null,
    /** A planned routine: its Notion page id (without dashes), and the time of an "Altijd inplannen" series ([RoutineEvents]). */
    val routineId: String? = null,
    val routineAt: String? = null,
    /** The account that made it: someone else's "Altijd" series on a shared calendar stays theirs ([RoutineEvents.seriesSeen]). */
    val creator: String? = null,
    /** The time zone it is planned in, by its name; null: none known or a whole day ([EventExtras]). */
    val timeZone: String? = null,
    /** default, public or private. */
    val visibility: String = "default",
    /** Its video call as Google keeps it (`conferenceData`). */
    val conference: JsonObject? = null,
    val rights: GuestRights = GuestRights(),
    val attachments: List<Attachment> = emptyList(),
    /** The repeat of a repeating event that still waits to be sent (made offline); Google answers occurrences, without one. */
    val recurrence: List<String> = emptyList(),
) {
    val key: String get() = "$calendarId|$id"

    /** From a calendar on the phone (read only), not from Google Calendar. */
    val onDevice: Boolean get() = DeviceCalendars.isDevice(calendarId)
    val guests: List<Attendee> get() = attendees.filter { !it.self && !it.resource }

    /** A meeting: it has guests, or somebody else's event names only you (an organizer can hide the guest list). */
    val withOthers: Boolean get() = guests.isNotEmpty() || (!organizerSelf && attendees.any { !it.resource })
    /** Declined by you, or by the calendar's owner when it is another account's calendar you see (its id is that address). */
    val declined: Boolean get() = attendees.any { (it.self || it.email.equals(calendarId, ignoreCase = true)) && it.response == "declined" }

    /** Your own entry when you are invited (not the organizer). */
    val selfAttendee: Attendee? get() = attendees.firstOrNull { it.self && !it.organizer }
}

enum class SourceKind { NOTION, CLICKUP, GTASKS }

@Serializable
data class Person(val id: String, val name: String, val email: String? = null)

/** A Notion page, ClickUp task or Google Tasks task as Planner shows it. */
@Serializable
data class Task(
    /** Notion: page id as 32 lowercase hex; ClickUp: "cu:" + task id; Google Tasks: "gtasks:" + task id. Matches what a slot description holds. */
    val id: String,
    val kind: SourceKind,
    val url: String,
    val projectId: String,
    /** [TaskSource.key] of the source it came from. */
    val sourceKey: String,
    val title: String,
    val status: String? = null,
    /** Notion status group (to_do, in_progress, complete) or ClickUp status type (open, custom, done, closed). */
    val statusGroup: String = "to_do",
    val statusColor: String? = null,
    /** Notion: the date property that holds the planning; null when the database has none. ClickUp: "planner". */
    val planProp: String? = null,
    val deadlineProp: String? = null,
    /** Planning start and end: ISO date-time, or YYYY-MM-DD for all day (end then is the last day). */
    val ps: String? = null,
    val pe: String? = null,
    /** Deadline as YYYY-MM-DD, and the full value when it has a time. */
    val deadline: String? = null,
    val deadlineFull: String? = null,
    val people: List<Person> = emptyList(),
    /** ClickUp list id (statuses and members are per list). */
    val listId: String? = null,
    /** ClickUp: the list's name, shown beside the project ([placeName]). */
    val listName: String? = null,
    /** Google Tasks: the task's notes. */
    val notes: String? = null,
    /**
     * Where its planning lives ([TaskDates]): "notion" (the planning property), "planner" (the
     * synced plans document), "service" (ClickUp's or Google's date field [planField]) or "none";
     * null = as before the model (Notion in Notion, the others in Planner).
     */
    val planWhere: String? = null,
    val planField: String? = null,
    /** The same of its deadline; null = a task from a cache from before 2026-12-28. */
    val dueWhere: String? = null,
    val dueField: String? = null,
    /** ClickUp: the start date, a day or a moment, as the service gave it. */
    val startDate: String? = null,
    /** Only in the calendar: its source has no deadline, so not in Taken or the sidebar. */
    val calendarOnly: Boolean = false,
    /** ClickUp: the priority and the tags (for the filters). */
    val priority: String? = null,
    val tags: List<String> = emptyList(),
    /** Notion: the page's select, multi-select, status, people and checkbox values (for the filters). */
    val propFacets: List<Facet> = emptyList(),
    /** Google Tasks: the day of Google's date, which the planning or the deadline can be built on. */
    val serviceDate: String? = null,
    /** Google Tasks: Google's own deadline from the Tasks API. */
    val gDeadline: String? = null,
    /**
     * Google Tasks times ([GtaskTimes]): whether the task repeats ([gRecurring]: Planner can't write
     * its date or time) and Google's time (`HH:MM`, [gTime]) when it has one.
     */
    val gRecurring: Boolean = false,
    val gTime: String? = null,
    /**
     * Google Tasks: a repeating task only Google's sync service shows ([GtaskTimes.googleOnlyTasks]).
     * The Tasks API can't change it, so Planner only plans it.
     */
    val gOnly: Boolean = false,
    /**
     * When it was done (ClickUp's and Google's own time, ms); Notion keeps none. Only on the done
     * tasks of the summary on top of Taken ([Stats]).
     */
    val doneAt: Long? = null,
    /** Notion: when the page was last changed (ISO); stands in for the done time in [Stats.onTime]. */
    val edited: String? = null,
    /** The fields Planner writes, as the service said them, for a change that has to wait ([OutboxFields.seenBase]). */
    val seen: JsonObject? = null,
) {
    /** Where it belongs, on its row and its screen: its [project]'s name, and for ClickUp its list (Wim, 2026-12-29), once when they are the same. Windows: taskPlaceName. */
    fun placeName(project: String?): String =
        listOfNotNull(project, listName.takeIf { kind == SourceKind.CLICKUP }).filter { it.isNotBlank() }.distinct().joinToString(" · ")

    /** [planWhere], or what it was before the model for a task from an older cache. */
    val planIn: String get() = planWhere ?: if (kind == SourceKind.NOTION) TaskDates.NOTION else TaskDates.PLANNER

    /** [dueWhere], or what it was before 2026-12-28. */
    val dueIn: String get() = dueWhere ?: if (calendarOnly) TaskDates.NONE else if (kind == SourceKind.NOTION) TaskDates.NOTION else TaskDates.SERVICE

    val rawId: String get() = when (kind) {
        SourceKind.CLICKUP -> id.removePrefix("cu:")
        SourceKind.GTASKS -> id.removePrefix("gtasks:")
        SourceKind.NOTION -> id
    }

    /** Key of this task in the synced `planning` document's `meetings`. */
    val meetingKey: String get() = when (kind) {
        SourceKind.CLICKUP -> "clickup:$rawId"
        SourceKind.GTASKS -> "gtasks:$rawId"
        SourceKind.NOTION -> "notion:$rawId"
    }

    val done: Boolean get() = statusGroup == "complete" || statusGroup == "done" || statusGroup == "closed"
}

/** A time entry page in a project's time-entries database. */
@Serializable
data class TimeEntry(
    val id: String,
    val projectId: String,
    val description: String,
    val start: Long,
    /** Null while running. */
    val end: Long? = null,
    val running: Boolean = false,
    /** Related Notion task page ids (32 hex). */
    val taskIds: List<String> = emptyList(),
    val opdrachtIds: List<String> = emptyList(),
    val url: String? = null,
    /** Extra field values read from the page (strings, see ExtraFields). */
    val extraValues: Map<String, String> = emptyMap(),
    /** A Toggl Track entry: no extra fields, edited on its own screen; started and stopped in Toggl through Planner. */
    val readOnly: Boolean = false,
    /** Toggl: the name and id of the entry's Toggl project, its workspace and the Toggl account it was read with. */
    val togglProjectName: String? = null,
    val togglProjectId: Long? = null,
    /** Toggl: the entry's task (null: none). */
    val togglTaskId: Long? = null,
    val togglWorkspaceId: Long? = null,
    val togglAcct: String? = null,
    /** Toggl: the entry's tags and whether it is billable (null: not known), for the filters. */
    val tags: List<String> = emptyList(),
    val billable: Boolean? = null,
    /** Notion: the page's select, multi-select, status, people and checkbox values (Tijd's filter), not the timer's own status. */
    val facets: List<Facet> = emptyList(),
    /** Notion: the entry's own status ("Lopende tijdsregistratie"), Tijd's "Status" filter (Wim, 2026-12-06). */
    val status: String? = null,
    /** Notion: the entry has its project's invoiced status (Wim, 2026-12-08); Tijd's filter can leave it out. */
    val invoiced: Boolean = false,
    /** Notion: the properties Planner writes, as Notion said them ([Task.seen]). */
    val seen: JsonObject? = null,
)
