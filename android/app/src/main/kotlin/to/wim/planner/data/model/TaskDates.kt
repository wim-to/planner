package to.wim.planner.data.model

import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** The planning and deadline date properties a Notion source uses (null = none). */
data class DateFields(val planning: String?, val deadline: String?)

/**
 * How a source's tasks keep their dates ([TaskDates.model]): [planWhere] is [TaskDates.NOTION]
 * (the planning property), [TaskDates.PLANNER] (the synced plans document) or [TaskDates.SERVICE]
 * (ClickUp's or Google's one date is the planning); [calendarOnly] when there is no deadline to
 * sort the task into a Taken group.
 */
data class DateModel(val planWhere: String, val calendarOnly: Boolean)

/**
 * Where a task's dates live (Wim, 2026-12-03; the same rules as Windows' lib/taskDates.js): every
 * task source follows one model. A source has a planning date, a deadline or both, and the user
 * says which is which (no guessing):
 * - planning and deadline (Notion with both properties): both live in the service;
 * - deadline only: the planning lives in Planner's synced `plans` document;
 * - planning only: the date is the planning, written to the service; the task shows in the
 *   calendar only, not in Taken or the sidebar.
 */
object TaskDates {
    const val NOTION = "notion"
    const val PLANNER = "planner"
    const val SERVICE = "service"

    /** Guesses the planning and deadline from the property names (spec section 3), for a source from before the choice. */
    fun guess(dates: List<String>): DateFields {
        val planning = dates.firstOrNull { PLAN.containsMatchIn(it) } ?: dates.firstOrNull()
        val deadline = dates.firstOrNull { it != planning && DEADLINE.containsMatchIn(it) }
        return DateFields(planning, deadline)
    }

    /**
     * The planning and deadline a Notion source uses: exactly the chosen ones when [NotionSource.manual]
     * (a property that is gone counts as none), else the stored names or the guess.
     */
    fun sourceFields(source: NotionSource, dates: List<String>): DateFields {
        if (source.manual) {
            val planning = source.planning?.takeIf { it in dates }
            val deadline = source.deadline?.takeIf { it in dates && it != planning }
            return DateFields(planning, deadline)
        }
        val guess = guess(dates)
        val planning = source.planning?.takeIf { it in dates } ?: guess.planning
        val deadline = (source.deadline?.takeIf { it in dates } ?: guess.deadline)?.takeIf { it != planning }
        return DateFields(planning, deadline)
    }

    /** The chosen planning or deadline property of [source] that its database no longer has, or null. Windows: missingDateProp. */
    fun missingDateProp(source: NotionSource, dates: List<String>): String? =
        if (!source.manual) null else listOfNotNull(source.planning, source.deadline).firstOrNull { it.isNotEmpty() && it !in dates }

    /** The date model of a source; a Notion source needs its [fields]. */
    fun model(source: TaskSource, fields: DateFields = DateFields(null, null)): DateModel = when (source) {
        is NotionSource -> if (fields.planning != null) DateModel(NOTION, fields.deadline == null) else DateModel(PLANNER, false)
        is ClickUpSource -> oneDate(source.dateIs)
        // Google's date is the planning; Google's own deadline (read through Google Tasks times)
        // sorts its tasks into the buckets, like Notion's with both fields (Wim, 2026-12-05).
        is GoogleTasksSource -> DateModel(SERVICE, false)
    }

    private fun oneDate(dateIs: String) = if (dateIs == TaskSource.PLANNING) DateModel(SERVICE, true) else DateModel(PLANNER, false)

    /**
     * The key of a task in the plans document: the Notion page id with dashes (as the Notion API
     * and Windows write it), the ClickUp or Google Tasks id.
     */
    fun planKey(task: Task): String = if (task.kind == SourceKind.NOTION) dashed(task.rawId) else task.rawId

    /** A 32-character Notion id as 8-4-4-4-12; anything else as it is. */
    fun dashed(id: String): String = if (id.length == 32 && '-' !in id) "${id.substring(0, 8)}-${id.substring(8, 12)}-${id.substring(12, 16)}-${id.substring(16, 20)}-${id.substring(20)}" else id

    /** The planning document without [task]: its plan (under either key) and its meeting link, for a deleted task. */
    fun withoutTask(doc: PlanningDoc, task: Task): PlanningDoc =
        doc.copy(plans = doc.plans - planKey(task) - task.rawId, meetings = doc.meetings - task.meetingKey)

    /** The task's plan in the plans document (also under an id without dashes). */
    fun planOf(task: Task, plans: Map<String, PlanValues>): PlanValues? = plans[planKey(task)] ?: plans[task.rawId]

    /**
     * A task as read from its service, with the model applied: the plan from the plans document
     * ([PLANNER]), or the service's one date as the planning ([SERVICE]: no deadline then; a
     * moment lasts an hour, see [Planning.planOf]).
     */
    fun withModel(task: Task, model: DateModel, plans: Map<String, PlanValues>): Task {
        val t = task.copy(planWhere = model.planWhere, calendarOnly = model.calendarOnly)
        return when (model.planWhere) {
            PLANNER -> planOf(task, plans).let { p -> t.copy(ps = p?.ps, pe = p?.pe) }
            SERVICE -> {
                val day = task.deadlineFull ?: task.deadline
                // Google keeps a day here (a time only through Google Tasks times): never a time of
                // Planner's own (Wim, 2026-12-04: what can't be written to the service is read-only).
                // Google Tasks keeps a deadline of its own next to its date (read from the Tasks API).
                val own = if (task.kind == SourceKind.GTASKS) task.gDeadline else null
                t.copy(ps = day, pe = null, deadline = own, deadlineFull = own, serviceDate = if (task.kind == SourceKind.GTASKS) day else null)
            }
            else -> t
        }
    }

    /** The tasks that belong in Taken and the sidebar (not the calendar-only ones). */
    fun bucketTasks(tasks: List<Task>): List<Task> = tasks.filter { !it.calendarOnly }

    private val PLAN = Regex("plan|gepland|inplan|schedul|werkdatum|do date", RegexOption.IGNORE_CASE)
    private val DEADLINE = Regex("deadline|due|vervaldatum|einddatum|uiterlijk", RegexOption.IGNORE_CASE)
}
