package to.wim.planner.data.model

import to.wim.planner.data.repo.PlannerData

/**
 * Private mode (Wim, 2026-12-15): a toggle on this device for presenting. While it is on, the
 * calendar shows items of private projects and private calendars as [label] without their details
 * (and they can't be opened), and the lists, search and Tijd leave them out. Widgets, the watch and
 * notifications don't change. Windows: lib/privateMode.js.
 */
object PrivateMode {
    /** Whether anything is private, so the toggle shows. */
    fun any(settings: PlannerSettings): Boolean = settings.projects.any { it.private } || settings.cal.values.any { it.private }

    /** The ids of the private projects. */
    fun projects(settings: PlannerSettings): Set<String> = settings.projects.filter { it.private }.map { it.id }.toSet()

    /** Whether event [e] is private: its calendar is, or its project is (a time slot's by [WeekGoal.slotProjectId]). */
    fun event(e: CalEvent, settings: PlannerSettings, private: Set<String> = projects(settings)): Boolean {
        if (settings.cal[e.calendarId]?.private == true) return true
        if (private.isEmpty()) return false
        val project = WeekGoal.slotProjectId(e, settings) ?: e.projectId
        return project != null && project in private
    }

    fun task(t: Task, private: Set<String>): Boolean = t.projectId in private

    fun entry(e: TimeEntry, private: Set<String>): Boolean = e.projectId in private

    /** Whether routine [r] is private: the project that holds its category is. */
    fun routine(r: Routine, settings: PlannerSettings): Boolean = RoutineEvents.routineProject(r, settings.projects)?.private == true

    /** [data] as the calendar shows it while private mode is on: private items titled [label], without their details. */
    fun mask(data: PlannerData, settings: PlannerSettings, label: String): PlannerData {
        val private = projects(settings)
        if (private.isEmpty() && settings.cal.values.none { it.private }) return data
        fun ev(e: CalEvent) = if (event(e, settings, private)) e.copy(title = label, description = "", location = "", attendees = emptyList(), joinUrl = null, noteId = null, noteTitle = null, htmlLink = null) else e
        return data.copy(
            events = data.events.map(::ev),
            ahead = data.ahead.map(::ev),
            tasks = data.tasks.map { if (task(it, private)) it.copy(title = label) else it },
            entries = data.entries.map { if (entry(it, private)) it.copy(description = label) else it },
        )
    }
}
