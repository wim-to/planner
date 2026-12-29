package to.wim.planner.data.repo

import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.Task

/** Something to tell the user in a snackbar. The screens turn these into translated text. */
sealed interface Notice {
    /** [undo] puts the task and the slots it touched back as they were (null: only its planning). */
    data class Planned(val task: Task, val start: Long, val previous: Plan?, val undo: (suspend () -> Unit)? = null, val allDay: Boolean = false, val end: Long? = null) : Notice

    data class Unplanned(val task: Task, val previous: Plan?, val undo: (suspend () -> Unit)? = null) : Notice

    data class FollowedHost(val count: Int) : Notice

    /** [undo] puts the event back (spec: "Ongedaan maken" for 6 s after a drag, unplan, delete, status change or save). */
    data class EventMoved(val tasks: Int, val undo: (suspend () -> Unit)? = null) : Notice

    /** [undo] writes the old values back (null: guests were changed or a whole series was saved). */
    data class EventSaved(val undo: (suspend () -> Unit)? = null) : Notice

    /** Made with "+": the form closes and this confirms it (spec: create forms close after Maken); [undo] deletes it again. */
    data class EventCreated(val undo: (suspend () -> Unit)? = null) : Notice

    data class SlotCreated(val undo: (suspend () -> Unit)? = null) : Notice

    /** A time slot made by dropping a project's card on the calendar; [undo] deletes it again. */
    data class SlotMade(val undo: (suspend () -> Unit)? = null) : Notice

    data object TimerCreated : Notice

    /** A task snapped into a time slot of its project (a new one or one it touched); [undo] takes it back out. */
    data class Merged(val undo: (suspend () -> Unit)? = null) : Notice

    /** A block-menu action on a time slot: [action] is "convert", "clone", "split" or "fit". */
    data class SlotAction(val action: String, val undo: (suspend () -> Unit)? = null) : Notice

    data class EventDeleted(val undo: (suspend () -> Unit)? = null) : Notice

    /** A meeting note was linked, unlinked or made ([kind]: "linked", "unlinked", "created"); [undo] puts the old link back. */
    data class NoteChanged(val kind: String, val undo: (suspend () -> Unit)? = null) : Notice

    data class TaskSaved(val undo: (suspend () -> Unit)? = null) : Notice

    data class TaskCreated(val task: Task?, val undo: (suspend () -> Unit)? = null) : Notice

    /** A Google Tasks task was completed; [undo] sets it back to open. */
    data class TaskCompleted(val undo: (suspend () -> Unit)? = null) : Notice

    /** Several tasks were completed at once (Alles voltooien on a reminder); [undo] sets them all back. */
    data class TasksCompleted(val count: Int, val undo: (suspend () -> Unit)? = null) : Notice

    data object TaskDeleted : Notice

    data object Responded : Notice

    /** A calendar file or link held no event to add. */
    data object ImportNone : Notice

    /** The calendar file has more events than the list to add holds ([n]). */
    data class ImportMore(val n: Int) : Notice

    /** A Google Calendar event link pointed to an event none of the calendars has. */
    data object EventNotFound : Notice

    /** Events of a calendar file were added. */
    data class EventsAdded(val count: Int) : Notice

    /** A timer was stopped; [undo] lets it run on and answers whether it does (null when there is nothing to undo), in the Toggl account [toggl]. */
    data class TimerStopped(val undo: (suspend () -> Boolean)? = null, val toggl: String? = null) : Notice

    /** "Ongedaan maken" was tapped and done: confirmed like every finished action. */
    data object Undone : Notice

    /** "Timer wisselen": the running timer was stopped and the new one started. */
    data object TimerSwitched : Notice

    /** ▶ on the task whose timer already runs: nothing to switch. */
    data object TimerAlreadyRunning : Notice

    /** A time entry (Notion or Toggl) was deleted, or a running timer discarded. */
    data object EntryDeleted : Notice

    /** [undo] puts a stopped entry back as it was (null for a running timer). */
    data class TimerSaved(val undo: (suspend () -> Unit)? = null) : Notice

    /** The running timer was stopped on another device (or in another app). */
    data object TimerStoppedElsewhere : Notice

    /** A project with a running timer can't be deleted or lose its time tracking. */
    data object TimerProjectRuns : Notice

    /** A Toggl timer that had to make way could not be stopped and runs on beside the new one. */
    data object TimerTogglRuns : Notice

    /** A time entry's page is gone in Notion (deleted or no longer shared): "Pagina niet gevonden in Notion". */
    data object PageGone : Notice

    /** Stopping failed; the timer keeps running. [retry] tries the same stop again. */
    data class StopFailed(val retry: suspend () -> Unit) : Notice

    data object NoPlanningProperty : Notice

    /** The planning or deadline can't be written to the task's service, so it is read-only (Wim, 2026-12-04). */
    data object ReadOnlyPlanning : Notice

    /** Google Tasks keeps only the day here: a time can't be written without Google Tasks times. */
    data object GoogleDayOnly : Notice

    data object ReadOnlyCalendar : Notice


    data object OrganizerOnly : Notice

    data object NoSlotCalendar : Notice

    data object TimeNotSetUp : Notice

    data object DescriptionRequired : Notice

    data object TaskRequired : Notice

    data object SettingsImported : Notice

    data object ImportFailed : Notice

    /** [count] changes made offline were sent. */
    data class OfflineSent(val count: Int) : Notice

    /** An offline change was not sent: [label] was changed elsewhere meanwhile (that change wins). */
    data class OfflineConflict(val label: String) : Notice

    /** An offline change was not sent: [label] no longer exists. */
    data class OfflineGone(val label: String) : Notice

    /** The service refused an offline change to [label] with [error]. */
    data class OfflineRefused(val label: String, val error: String) : Notice

    /** The event was deleted elsewhere: the change was not saved. */
    data object EventGone : Notice

    /** A write failed; the change was undone on screen. */
    data class WriteFailed(val service: Service?, val offline: Boolean, val detail: String?) : Notice

    /** Google Tasks times: the time could not be written to Google and stays in Planner only. */
    data class GoogleTimeFailed(val error: GttError) : Notice

    /** A Google Tasks task's deadline could not be written to Google. */
    data class GoogleDeadlineFailed(val error: GttError) : Notice

    /** One occurrence of a repeating Google task could not be ticked off, or opened again. */
    data class GoogleDoneFailed(val error: GttError) : Notice

    /** Google Tasks times was connected: Google gave [tasks] tasks, [timed] of them with a time. */
    data class GtaskTimesConnected(val tasks: Int, val timed: Int) : Notice

    /** Everything Planner's server kept for the account is deleted ([done]), or nothing was. */
    data class ServerDataDeleted(val done: Boolean) : Notice

    data class SignInFailed(val service: Service, val detail: String) : Notice

    data class SignedIn(val service: Service) : Notice

    /** A routine's moment was ticked off ([skipped]: skipped); [undo] puts it back. */
    data class RoutineTicked(val name: String, val skipped: Boolean, val undo: (suspend () -> Unit)? = null) : Notice

    /** Health Connect ticked [name] off for [label] ([count]: a "X keer per …" routine, +1); [undo] takes it back. */
    data class RoutineAutoTicked(val name: String, val label: String, val count: Boolean, val undo: (suspend () -> Unit)? = null) : Notice

    /** Planner gave back every Health Connect permission. */
    data object HealthDisconnected : Notice

    /** Geschiedenis ophalen ended: [count] ticks made, null when Health Connect could not be read. */
    data class HealthHistory(val count: Int?) : Notice

    /** A routine was planned in the calendar ([unplanned]: taken out of it), with Ongedaan maken. */
    data class RoutinePlanned(val name: String, val unplanned: Boolean = false, val undo: (suspend () -> Unit)? = null) : Notice

    /** Ongedaan maken of a routine's message; null for one that has none. */
    val takeBack: (suspend () -> Unit)?
        get() = when (this) {
            is RoutineSaved -> undo
            is RoutineTicked -> undo
            is RoutineReopened -> undo
            is RoutineEntryDeleted -> undo
            is RoutineEntryChanged -> undo
            is RoutinePlanned -> undo
            else -> null
        }

    data class RoutinePaused(val name: String, val paused: Boolean) : Notice

    /** A routine's category has no calendar, so it can't be planned (Instellingen › Routines). */
    data object NoRoutineCalendar : Notice

    /** A moment done or skipped is to do again ("Nog te doen"); [undo] takes it back. */
    data class RoutineReopened(val name: String, val undo: (suspend () -> Unit)? = null) : Notice

    /** One entry of a routine's history was deleted; [undo] brings it back. */
    data class RoutineEntryDeleted(val undo: (suspend () -> Unit)? = null) : Notice

    /** A past occurrence of a routine got another status; [undo] puts the old one back. */
    data class RoutineEntryChanged(val undo: (suspend () -> Unit)? = null) : Notice

    data class RoutineDeleted(val name: String) : Notice

    /** A routine saved, or made ([created]); [undo] puts its fields back or takes the new one away. */
    data class RoutineSaved(val name: String, val created: Boolean, val undo: (suspend () -> Unit)? = null) : Notice

    /** Aangevuld: [name]'s supply got one pack more; [undo] takes it back. */
    data class RoutineRestocked(val name: String, val undo: (suspend () -> Unit)? = null) : Notice

    /** A database chosen for routines lacks properties ([props], comma separated). */
    data class RoutinesMissing(val name: String, val props: String) : Notice

    /** Instellingen › Routines made the two databases in Notion. */
    data object RoutineDbsCreated : Notice

    data class SignInExpired(val service: Service) : Notice
}

/** A source that failed to load: shown next to that source, the rest keeps working. */
data class LoadError(val service: Service?, val label: String, val offline: Boolean, val detail: String?)
