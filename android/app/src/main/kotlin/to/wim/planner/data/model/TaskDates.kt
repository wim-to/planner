package to.wim.planner.data.model

import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** The planning and deadline date properties a Notion source uses (null = none). */
data class DateFields(val planning: String?, val deadline: String?)

/** What the user chose for a source: each [TaskDates.NONE], [TaskDates.PLANNER] or a [TaskDates.fieldChoice]. */
data class DateChoices(val planning: String, val deadline: String)

/** One option of a source's Planning or Deadline drop-down: [field] is the service's date field it stands for. */
data class DateOption(val value: String, val field: String?, val enabled: Boolean)

/** The options of a source's two drop-downs ([TaskDates.options]). */
data class DateOptions(val planning: List<DateOption>, val deadline: List<DateOption>)

/**
 * How a source's tasks keep their dates ([TaskDates.model]): [planWhere] is [TaskDates.NOTION]
 * (the planning property), [TaskDates.SERVICE] (ClickUp's or Google's date field [planField]),
 * [TaskDates.PLANNER] (the synced plans document) or [TaskDates.NONE]; [dueWhere] and [dueField]
 * say the same of the deadline. [calendarOnly]: no deadline, so the tasks stay out of Taken.
 */
data class DateModel(val planWhere: String, val planField: String?, val dueWhere: String, val dueField: String?) {
    val calendarOnly: Boolean get() = dueWhere == TaskDates.NONE
}

/**
 * Where a task's dates live (Wim, 2026-12-03 and 2026-12-28; the same rules as Windows'
 * lib/taskDates.js): every task source follows one model. The user says per source which date is
 * the planning (it shows in the calendar) and which one the deadline (it shows in Taken), with no
 * guessing. Each of the two is:
 * - a date field of the service: a Notion date property, ClickUp's start or due date, Google
 *   Tasks' date or its deadline;
 * - Planner itself: kept in the synced `planning` document (`plans`, `deadlines`);
 * - nothing: the source's tasks never show there.
 */
object TaskDates {
    const val NOTION = "notion"
    const val PLANNER = "planner"
    const val SERVICE = "service"
    const val NONE = "none"

    /** ClickUp's date fields. */
    const val START_DATE = "start_date"
    const val DUE_DATE = "due_date"

    /** Google Tasks' date, and the deadline Google keeps beside it. */
    const val DATE = "date"
    const val DEADLINE_FIELD = "deadline"

    private const val FIELD = "field:"

    /** A choice that is a date field of the service: apart from [NONE] and [PLANNER], whatever a Notion property is called. */
    fun fieldChoice(name: String): String = FIELD + name

    /** The date field a choice stands for, or null (none, or kept in Planner). */
    fun choiceField(choice: String): String? = if (choice.startsWith(FIELD)) choice.removePrefix(FIELD) else null

    private val CLICKUP_FIELDS = listOf(START_DATE, DUE_DATE)
    private val GOOGLE_FIELDS = listOf(DATE, DEADLINE_FIELD)

    /**
     * The pair made possible: one field is not both, and the tasks always show somewhere. Without a
     * deadline the planning has to be a field of the service: a task that Planner itself plans
     * starts without a planning, so it would show nowhere.
     */
    private fun possible(planning: String, deadline: String): DateChoices {
        var due = deadline
        if (choiceField(due) != null && due == planning) due = NONE
        if (due == NONE && choiceField(planning) == null) due = PLANNER
        return DateChoices(planning, due)
    }

    private fun stored(value: String?, names: List<String>): String? = when (value) {
        null -> null
        in names -> fieldChoice(value)
        NONE, PLANNER -> value
        else -> null
    }

    /**
     * The planning and deadline of a source. A Notion source needs its [fields] ([sourceFields]).
     * Settings from before 2026-12-28, or changed since in an older version of the app, keep what
     * they meant there.
     */
    fun choices(source: TaskSource, fields: DateFields = DateFields(null, null)): DateChoices = when (source) {
        is NotionSource -> possible(
            fields.planning?.let(::fieldChoice) ?: if (source.planFrom == NONE) NONE else PLANNER,
            fields.deadline?.let(::fieldChoice) ?: if (source.dueFrom == PLANNER) PLANNER else NONE,
        )
        is GoogleTasksSource -> possible(
            stored(source.planFrom, GOOGLE_FIELDS) ?: fieldChoice(DATE),
            stored(source.dueFrom, GOOGLE_FIELDS) ?: fieldChoice(DEADLINE_FIELD),
        )
        is ClickUpSource -> {
            val planning = stored(source.planFrom, CLICKUP_FIELDS)
            val deadline = stored(source.dueFrom, CLICKUP_FIELDS)
            // `dateIs` (what the due date is) is all an older version of the app knows and changes.
            val isPlanning = source.dateIs == TaskSource.PLANNING
            when {
                planning != null && deadline != null && (choiceField(planning) == DUE_DATE) == isPlanning -> possible(planning, deadline)
                isPlanning -> possible(fieldChoice(DUE_DATE), NONE)
                else -> possible(PLANNER, fieldChoice(DUE_DATE))
            }
        }
    }

    /**
     * The choices after [value] was picked as the planning or the deadline. A field the other one uses
     * swaps the two (Wim, 2026-12-29: Google's deadline could not be picked as the planning). Windows: pickDate.
     */
    fun pickPlanning(choices: DateChoices, value: String): DateChoices =
        DateChoices(value, if (choiceField(value) != null && choices.deadline == value) choices.planning else choices.deadline)

    fun pickDeadline(choices: DateChoices, value: String): DateChoices =
        DateChoices(if (choiceField(value) != null && choices.planning == value) choices.deadline else choices.planning, value)

    /** [source] with these choices: also in the keys older versions of the app read. Windows: datesPatch. */
    fun withChoices(source: TaskSource, choices: DateChoices): TaskSource = withChoices(source, choices.planning, choices.deadline)

    fun withChoices(source: TaskSource, planning: String, deadline: String): TaskSource {
        val pair = possible(planning, deadline)
        val plan = choiceField(pair.planning)
        val due = choiceField(pair.deadline)
        return when (source) {
            is NotionSource -> source.copy(manual = true, planning = plan, deadline = due, planFrom = pair.planning.takeIf { plan == null }, dueFrom = pair.deadline.takeIf { due == null })
            is ClickUpSource -> source.copy(planFrom = plan ?: pair.planning, dueFrom = due ?: pair.deadline, dateIs = if (plan == DUE_DATE) TaskSource.PLANNING else TaskSource.DEADLINE)
            is GoogleTasksSource -> source.copy(planFrom = plan ?: pair.planning, dueFrom = due ?: pair.deadline)
        }
    }

    /**
     * The options of the two drop-downs. What would leave the tasks nowhere can't be picked. [dateProps]: the date properties of a Notion source; a chosen one its
     * database lost stays in the list. Windows: dateOptions.
     */
    fun options(source: TaskSource, choices: DateChoices, dateProps: List<String> = emptyList()): DateOptions {
        val (planFields, dueFields) = when (source) {
            is NotionSource -> dateProps to dateProps
            is ClickUpSource -> CLICKUP_FIELDS to CLICKUP_FIELDS
            is GoogleTasksSource -> GOOGLE_FIELDS to GOOGLE_FIELDS
        }
        fun list(own: String, fields: List<String>, noneBlocked: Boolean, plannerBlocked: Boolean): List<DateOption> {
            val mine = choiceField(own)
            val all = if (mine != null && mine !in fields) listOf(mine) + fields else fields
            return listOf(DateOption(NONE, null, !noneBlocked), DateOption(PLANNER, null, !plannerBlocked)) + all.map { DateOption(fieldChoice(it), it, true) }
        }
        val noDeadline = choices.deadline == NONE
        return DateOptions(
            planning = list(choices.planning, planFields, noneBlocked = noDeadline, plannerBlocked = noDeadline),
            deadline = list(choices.deadline, dueFields, noneBlocked = choiceField(choices.planning) == null, plannerBlocked = false),
        )
    }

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
    fun model(source: TaskSource, fields: DateFields = DateFields(null, null)): DateModel {
        val c = choices(source, fields)
        val service = if (source is NotionSource) NOTION else SERVICE
        val plan = choiceField(c.planning)
        val due = choiceField(c.deadline)
        return DateModel(if (plan != null) service else c.planning, plan, if (due != null) service else c.deadline, due)
    }

    /**
     * The key of a task in the plans document: the Notion page id with dashes (as the Notion API
     * and Windows write it), the ClickUp or Google Tasks id.
     */
    fun planKey(task: Task): String = if (task.kind == SourceKind.NOTION) dashed(task.rawId) else task.rawId

    /** A 32-character Notion id as 8-4-4-4-12; anything else as it is. */
    fun dashed(id: String): String = if (id.length == 32 && '-' !in id) "${id.substring(0, 8)}-${id.substring(8, 12)}-${id.substring(12, 16)}-${id.substring(16, 20)}-${id.substring(20)}" else id

    /** The planning document without [task]: its plan and deadline (under either key) and its meeting link, for a deleted task. */
    fun withoutTask(doc: PlanningDoc, task: Task): PlanningDoc =
        doc.copy(plans = doc.plans - planKey(task) - task.rawId, deadlines = doc.deadlines - planKey(task) - task.rawId, meetings = doc.meetings - task.meetingKey)

    /** The task's plan in the plans document (also under an id without dashes). */
    fun planOf(task: Task, plans: Map<String, PlanValues>): PlanValues? = plans[planKey(task)] ?: plans[task.rawId]

    /** The deadline Planner itself keeps for [task]. */
    fun deadlineOf(task: Task, deadlines: Map<String, String>): String? = deadlines[planKey(task)] ?: deadlines[task.rawId]

    /** The planning document with [value] as the deadline Planner keeps for [task] (null: none). */
    fun withDeadline(doc: PlanningDoc, task: Task, value: String?): PlanningDoc {
        val rest = doc.deadlines - planKey(task) - task.rawId
        return doc.copy(deadlines = if (value == null) rest else rest + (planKey(task) to value))
    }

    /** [task] with [value] (a day, or a moment) as its deadline. */
    fun dueOn(task: Task, value: String?): Task = task.copy(deadline = value?.take(10), deadlineFull = value)

    /**
     * A task as read from its service, with the model applied: each date from its service's field
     * (a planned moment lasts an hour, see [Planning.planOf]) or from the planning document [doc].
     */
    fun withModel(task: Task, model: DateModel, doc: PlanningDoc): Task {
        val date = task.deadlineFull ?: task.deadline
        // Google keeps a day here (a time only through Google Tasks times): never a time of
        // Planner's own (Wim, 2026-12-04: what can't be written to the service is read-only).
        fun value(field: String?): String? = when (field) {
            DEADLINE_FIELD -> task.gDeadline
            START_DATE -> task.startDate
            else -> date
        }
        var t = task.copy(
            planWhere = model.planWhere, planField = model.planField, dueWhere = model.dueWhere, dueField = model.dueField, calendarOnly = model.calendarOnly,
            serviceDate = if (task.kind == SourceKind.GTASKS) date else null,
        )
        t = when (model.planWhere) {
            PLANNER -> planOf(task, doc.plans).let { p -> t.copy(ps = p?.ps, pe = p?.pe) }
            SERVICE -> t.copy(ps = value(model.planField), pe = null)
            NONE -> t.copy(ps = null, pe = null)
            else -> t
        }
        return when (model.dueWhere) {
            PLANNER -> dueOn(t, deadlineOf(task, doc.deadlines))
            SERVICE -> dueOn(t, value(model.dueField))
            NONE -> dueOn(t, null)
            else -> t
        }
    }

    /** The tasks that belong in Taken and the sidebar (not the calendar-only ones). */
    fun bucketTasks(tasks: List<Task>): List<Task> = tasks.filter { !it.calendarOnly }

    private val PLAN = Regex("plan|gepland|inplan|schedul|werkdatum|do date", RegexOption.IGNORE_CASE)
    private val DEADLINE = Regex("deadline|due|vervaldatum|einddatum|uiterlijk", RegexOption.IGNORE_CASE)
}
