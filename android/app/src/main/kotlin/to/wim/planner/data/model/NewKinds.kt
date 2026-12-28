package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId

/** What "+" can make: the one place to create anything (as "+" on Windows and the web). */
enum class NewKind { EVENT, SLOT, TASK, ROUTINE, TIMER } // Afspraak, Projecttijd, Taak, Routine, Timer (Wim, 2026-12-15)

object NewKinds {
    /**
     * The kinds "+" offers, in this order: Timer only when time tracking is set up. For a whole day
     * (a tap on the all-day row) only Afspraak, Taak and Routine: a time slot and a timer need times.
     * Routine also at a time picked in the calendar, where the new routine is then planned (Wim,
     * 2026-12-14; as the PC's offeredKinds).
     */
    fun offered(canTime: Boolean, allDay: Boolean = false): List<NewKind> =
        NewKind.entries.filter { (it != NewKind.TIMER || canTime) && (!allDay || it == NewKind.EVENT || it == NewKind.TASK || it == NewKind.ROUTINE) }

    /** Whether a new event starts free (Google's "transparent"): a whole day does, as in Google Calendar. */
    fun defaultFree(allDay: Boolean): Boolean = allDay

    /**
     * The day "+" in Kalender makes something on: today when it is shown, else the day the view was
     * opened on, else its first day (Wim, 2026-12-09).
     */
    fun plusDay(days: List<LocalDate>, anchor: LocalDate, today: LocalDate): LocalDate = when {
        today in days -> today
        anchor in days -> anchor
        else -> days.firstOrNull() ?: today
    }

    /** What "+" on a widget opens: the same choice as "+" in the app, then the chosen form (Wim, 2026-12-05). */
    const val CHOOSE = "choose"

    /** The kind a "new:<id>" target (a widget, a notification) opens at once; null for [CHOOSE] and unknown ids. */
    fun ofTarget(id: String): NewKind? = when (id) {
        "event" -> NewKind.EVENT
        "slot" -> NewKind.SLOT
        "task" -> NewKind.TASK
        "timer" -> NewKind.TIMER
        "routine" -> NewKind.ROUTINE
        else -> null
    }

    /**
     * Where "+" → Taak can put a task: every Notion database, ClickUp list and Google Tasks list of
     * every project, in the order of the projects and their sources.
     */
    fun taskTargets(projects: List<Project>): List<Pair<Project, TaskSource>> = projects.flatMap { p ->
        p.sources.filter { it is NotionSource || it is GoogleTasksSource || (it is ClickUpSource && it.level == "list") }.map { p to it }
    }

    /**
     * Whether time tracking can be used: a project with a ready Notion time database whose Notion
     * account is connected, or with Toggl Track whose Toggl account is connected (as Windows'
     * canTrackTime). The lambdas answer for an account (null = account "0").
     */
    fun canTrackTime(projects: List<Project>, notionConnected: (String?) -> Boolean, togglConnected: (String?) -> Boolean): Boolean =
        projects.any { p -> (p.time?.ready == true && notionConnected(p.time.acct)) || (p.toggl != null && togglConnected(p.toggl.acct)) }

    /** The projects a new timer can go in: a ready Notion time database, or Toggl Track. */
    fun timerProjects(projects: List<Project>): List<Project> = projects.filter { it.time?.ready == true || it.toggl != null }

    /** A timer of [project] runs in Toggl Track (no Notion time database: no extra fields or opdracht). */
    fun isToggl(project: Project?): Boolean = project != null && project.time == null && project.toggl != null

    /** A timer starts now, unless a time was picked in the calendar: then it records that range. */
    fun timerStartsNow(pickedStart: Long?): Boolean = pickedStart == null

    /**
     * The task the new-timer form starts from (the play button in a task's panel opens the form, as
     * on the PC): only when its project tracks time, else the form starts empty.
     */
    fun timerTask(task: Task?, timeProjectIds: Collection<String>): Task? = task?.takeIf { it.projectId in timeProjectIds }

    /** The tasks a new timer of [projectId] can be linked to: the project's Notion tasks (a time entry links only to a Notion page). */
    fun timerLinkable(tasks: List<Task>, projectId: String?, zone: ZoneId = ZoneId.systemDefault()): List<Task> =
        if (projectId == null) emptyList() else TaskOrder.sorted(tasks.filter { it.projectId == projectId && it.kind == SourceKind.NOTION && !it.done }, zone)

    /**
     * The tasks the + row of a slot's or event's tasks offers: open tasks only (Wim, 2026-12-06: completed
     * ones made the list too long), not the ones already linked ([linkedIds]), and with a project only that
     * project's. A completed task that is already linked stays in the linked list itself.
     * Nor the tasks of a source without a planning: they never show in the calendar (Wim, 2026-12-28).
     * In the default order: deadline, then planning (Wim, 2026-12-11, [TaskOrder]).
     */
    fun linkPickable(tasks: List<Task>, linkedIds: Set<String>, projectId: String?, zone: ZoneId = ZoneId.systemDefault()): List<Task> =
        TaskOrder.sorted(tasks.filter { !it.done && it.planIn != TaskDates.NONE && it.id !in linkedIds && (projectId == null || it.projectId == projectId) }, zone)

    /**
     * A slot's or event's task picker (Wim, 2026-12-20): first = the open tasks of [projectId] (all
     * open tasks without one), listed; second = the other projects' open tasks, found only by typing.
     * Any task may join any slot or event. Windows/web: linkPickerLists.
     */
    fun linkPickerLists(tasks: List<Task>, linkedIds: Set<String>, projectId: String?, zone: ZoneId = ZoneId.systemDefault()): Pair<List<Task>, List<Task>> {
        val open = linkPickable(tasks, linkedIds, null, zone)
        if (projectId == null) return open to emptyList()
        return open.partition { it.projectId == projectId }
    }

    /** What a task picker shows for [query]: [own] while nothing is typed, else the matches of [own] then [more]. */
    fun pickerShown(own: List<Task>, more: List<Task>, query: String): List<Task> =
        if (query.isBlank()) own else (own + more).filter { it.title.contains(query.trim(), ignoreCase = true) }

    /** A new event's usual length in minutes: a picked time, and a project dropped from the drawer (Wim, 2026-12-16). */
    const val DEFAULT_MINUTES = 60

    /** The range a picked time stands for: up to [end] when a stretch was marked, else one hour from [start], as a new event. */
    fun pickedRange(start: Long, end: Long? = null): Pair<Long, Long> = start to (end ?: (start + DEFAULT_MINUTES * Dates.MINUTE))

    /** Property types the new-task form offers besides title and deadline: simple ones Notion can write without a lookup. */
    val TASK_FIELD_TYPES = listOf("status", "select", "multi_select", "checkbox", "number", "rich_text", "url", "email", "phone_number", "date", "relation")

    /**
     * The other properties of a Notion task database on the new-task form, as extra fields: the
     * status first, then the database's own order; not the title, the planning or the deadline
     * (those have their own fields). Same rule as the web app's lib/newKinds.js taskFieldDefs.
     */
    fun taskFieldDefs(props: List<TimeFields.Prop>, skip: Set<String?>): List<ExtraDef> {
        val shown = props.filter { it.type in TASK_FIELD_TYPES && it.name !in skip }
        return (shown.filter { it.type == "status" } + shown.filter { it.type != "status" }).map { p ->
            // A relation's options (the related database's open pages) are loaded by the repository (relationDb).
            ExtraDef(p.name, p.type, options = if (p.type in setOf("select", "multi_select", "status")) p.options.map { it to it } else emptyList(), relationDb = if (p.type == "relation") p.relationDb else null)
        }
    }

    /** What a new task's form asks: ALL (day and time), DAY or NONE (no such field). */
    data class NewTaskDates(val planning: GtaskTimes.Access, val deadline: GtaskTimes.Access)

    /**
     * [NewTaskDates] as the source's settings and its service allow ([TaskDates]). [fields]: a Notion
     * source's properties (null: not known yet); [times]: Google Tasks times can write there. The
     * same rule as Windows' newTaskDates.
     */
    fun newTaskDates(source: TaskSource?, fields: DateFields? = null, times: Boolean = false): NewTaskDates {
        if (source == null) return NewTaskDates(GtaskTimes.Access.ALL, GtaskTimes.Access.NONE)
        if (source is NotionSource && fields == null) return NewTaskDates(GtaskTimes.Access.ALL, GtaskTimes.Access.ALL)
        val model = TaskDates.model(source, fields ?: DateFields(null, null))
        fun access(where: String, field: String?) = when {
            where == TaskDates.NONE -> GtaskTimes.Access.NONE
            source !is GoogleTasksSource || where == TaskDates.PLANNER -> GtaskTimes.Access.ALL
            // Google keeps no time with its own deadline, and only Google Tasks times writes it.
            field == TaskDates.DEADLINE_FIELD -> if (times) GtaskTimes.Access.DAY else GtaskTimes.Access.NONE
            else -> if (times) GtaskTimes.Access.ALL else GtaskTimes.Access.DAY
        }
        return NewTaskDates(access(model.planWhere, model.planField), access(model.dueWhere, model.dueField))
    }

    /**
     * Whether a new task in this source is planned in a date field of the service (Google Tasks'
     * date, ClickUp's start or due date): the service keeps no end, so the form offers only a start
     * (Wim, 2026-12-05: an end picked there was never saved).
     */
    fun newTaskStartOnly(source: TaskSource?): Boolean = source != null && source !is NotionSource && TaskDates.model(source).planWhere == TaskDates.SERVICE

    /**
     * A deadline from a [day] and an optional time ([minuteOfDay]): the day alone (`2026-12-05`), or
     * that moment with [zone]'s offset (`2026-12-05T14:30:00+01:00`). No day: no deadline.
     */
    /**
     * The deadline a pick in the day-and-time picker gives: the day and, [withTime], its minute,
     * together, so the form writes them in one go (a day and a time written one after the other
     * each from the old value lost the new day; Wim, 2026-12-12). No day = no deadline.
     */
    fun pickedDeadline(picked: PlanFields, withTime: Boolean, zone: ZoneId): String? =
        deadlineValue(picked.day, if (withTime) picked.start else null, zone)

    fun deadlineValue(day: LocalDate?, minuteOfDay: Int?, zone: ZoneId): String? = when {
        day == null -> null
        minuteOfDay == null -> day.toString()
        else -> Dates.offsetIso(Dates.at(day, minuteOfDay, zone), zone)
    }

    /** The time of a deadline value in [zone] as minutes of the day; null for a day alone (or no value). */
    fun deadlineMinute(value: String?, zone: ZoneId): Int? =
        value?.takeIf { !Dates.isDateOnly(it) }?.let { Dates.parse(it, zone) }?.let { Dates.minuteOfDay(it, zone) }
}
