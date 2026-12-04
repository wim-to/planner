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

    /** The date model of a source; a Notion source needs its [fields]. */
    fun model(source: TaskSource, fields: DateFields = DateFields(null, null)): DateModel = when (source) {
        is NotionSource -> if (fields.planning != null) DateModel(NOTION, fields.deadline == null) else DateModel(PLANNER, false)
        is ClickUpSource -> oneDate(source.dateIs)
        is GoogleTasksSource -> oneDate(source.dateIs)
    }

    private fun oneDate(dateIs: String) = if (dateIs == TaskSource.PLANNING) DateModel(SERVICE, true) else DateModel(PLANNER, false)

    /**
     * The key of a task in the plans document: the Notion page id with dashes (as the Notion API
     * and Windows write it), the ClickUp or Google Tasks id.
     */
    fun planKey(task: Task): String = if (task.kind == SourceKind.NOTION) dashed(task.rawId) else task.rawId

    /** A 32-character Notion id as 8-4-4-4-12; anything else as it is. */
    fun dashed(id: String): String = if (id.length == 32 && '-' !in id) "${id.substring(0, 8)}-${id.substring(8, 12)}-${id.substring(12, 16)}-${id.substring(16, 20)}-${id.substring(20)}" else id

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
                val (ps, pe) = if (task.kind == SourceKind.GTASKS) withPlannerTime(day, planOf(task, plans)) else day to null
                t.copy(ps = ps, pe = pe, deadline = null, deadlineFull = null, serviceDate = if (task.kind == SourceKind.GTASKS) day else null)
            }
            else -> t
        }
    }

    /**
     * Google Tasks keeps only a day (its API can't read or write a time, Wim 2026-12-03), so a time
     * planned in Planner is kept in the plans document next to Google's day. The time goes onto
     * Google's day, also when the day was moved in Google; without a plan, or a plan for a whole
     * day, the task stays a whole day. The same rule as Windows' withPlannerTime.
     */
    fun withPlannerTime(day: String?, plan: PlanValues?, zone: ZoneId = ZoneId.systemDefault()): Pair<String?, String?> {
        if (day == null || day.length != 10 || plan?.ps == null || plan.ps.length == 10) return day to null
        val start = runCatching { OffsetDateTime.parse(plan.ps) }.getOrNull() ?: return day to null
        val end = plan.pe?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
        val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return day to null
        val at = date.atTime(start.atZoneSameInstant(zone).toLocalTime().withSecond(0).withNano(0)).atZone(zone)
        val minutes = end?.let { Duration.between(start, it).toMinutes() }?.takeIf { it > 0 } ?: 60L
        val ms = at.toInstant().toEpochMilli()
        return Dates.offsetIso(ms, zone) to Dates.offsetIso(ms + minutes * 60_000L, zone)
    }

    /** The tasks that belong in Taken and the sidebar (not the calendar-only ones). */
    fun bucketTasks(tasks: List<Task>): List<Task> = tasks.filter { !it.calendarOnly }

    private val PLAN = Regex("plan|gepland|inplan|schedul|werkdatum|do date", RegexOption.IGNORE_CASE)
    private val DEADLINE = Regex("deadline|due|vervaldatum|einddatum|uiterlijk", RegexOption.IGNORE_CASE)
}
