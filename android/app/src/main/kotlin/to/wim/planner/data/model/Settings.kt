package to.wim.planner.data.model

import to.wim.planner.watch.IconSearch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The synced settings document (spec section 3), the same JSON on web, Windows and Android.
 * Every level keeps the object it was read from ([raw]), so keys another app added survive a
 * save from this one.
 */
data class PlannerSettings(
    val theme: String = "system",
    val lang: String = "nl",
    val weekStart: Int = 1,
    val hoursFrom: Int = 7,
    val hoursTo: Int = 20,
    val view: String = "week",
    val cal: Map<String, CalendarPref> = emptyMap(),
    val projects: List<Project> = emptyList(),
    val groupByProject: Boolean = false,
    val notify: NotifySettings = NotifySettings(),
    /** Numeric dates: "DD/MM/YYYY", "MM/DD/YYYY" or "YYYY-MM-DD" (Time Tracker's options, [DisplayFormat]). */
    val dateFormat: String = DisplayFormat.DATE_FORMATS[0],
    /** Clock times: "24h" or "12h". */
    val timeFormat: String = DisplayFormat.TIME_FORMATS[0],
    /** Time entries show "Openen in Notion". */
    val showNotionLink: Boolean = true,
    /** Time entries show delete (and running ones discard) in lists and the entry dialog. */
    val showArchiveAction: Boolean = true,
    /** The summary on top of Routines, Taken and Tijd (Weergave › Overzicht bovenaan, [Stats]). */
    val showStats: Boolean = true,
    /**
     * The order of the Compact list in Settings › Agenda's (top-level `compactOrder`, spec section 3):
     * entry keys ([DayLabels.entryKey]), the order of the day line's icons everywhere.
     */
    val compactOrder: List<String> = emptyList(),
    /** The user's order of the calendars (top-level `calOrder`, spec section 3, [CalendarOrder]): calendar ids. */
    val calOrder: List<String> = emptyList(),
    /** The user's order of the routines (top-level `routineOrder`, [RoutineOrder]): routine ids without dashes. */
    val routineOrder: List<String> = emptyList(),
    /** The user's order of the routine categories (top-level `routineCatOrder`, [RoutineOrder]): names. */
    val routineCatOrder: List<String> = emptyList(),
    /**
     * "Save as default" of Tasks, Routines and Time (top-level `listDefaults`, Wim, 2026-12-16): per
     * tab ("tasks", "routines", "time") the texts of its period, grouping and filter
     * ([to.wim.planner.viewmodel.ListDefaults]). Only written once a default was saved.
     */
    val listDefaults: Map<String, Map<String, String>> = emptyMap(),
    /** The home location (top-level `home`): the weather's place for an item without one ([Weather]); empty: none. */
    val home: String = "",
    /** The Notion databases of Routines (top-level `routines`, spec section 3); null: not set up. */
    val routines: RoutinesConf? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    fun project(id: String?): Project? = projects.firstOrNull { it.id == id }

    /** The calendars the projects keep their time slots in (several projects may share one). */
    val slotCalendars: Set<String> get() = projects.mapNotNull { it.slotCal }.toSet()

    /** The calendars Planner writes in on its own: every time slot calendar and every routine category's calendar (always loaded). */
    val plannerCalendars: Set<String> get() = slotCalendars + RoutineEvents.calendars(routines?.cats.orEmpty(), projects) + RoutineSources.of(this).mapNotNull { it.project.slotCal }

    /** The type an extra field of a project's time database was chosen with (for the filters), or null. */
    fun extraType(projectId: String, name: String): String? = project(projectId)?.time?.extraProps?.firstOrNull { it.propName == name }?.type

    fun projectByName(name: String?): Project? {
        val n = name?.trim()?.lowercase() ?: return null
        if (n.isEmpty()) return null
        return projects.firstOrNull { it.name.trim().lowercase() == n }
    }
}

/**
 * Notifications (spec section 6, "Meldingen"), key `notify`; same field names as the web app.
 * [lead] in minutes (1440 = a day before), [allDayTime] "HH:MM" for date-only items,
 * [longRunningHours] 0 = off.
 */
/** One birthday notification: [days] before the birthday (0 = on the day) at [time] "HH:MM". */
data class BirthdayAlert(val days: Int = 0, val time: String = "09:00") {
    val minute: Int get() = time.substringBefore(':').toInt() * 60 + time.substringAfter(':').toInt()
}

data class NotifySettings(
    /** Google's birthdays: Planner's own notification (Google does not share its birthday setting). */
    val birthdays: Boolean = true,
    /** When to notify for a birthday; at least one, at most [BIRTHDAY_MAX]. */
    val birthdayAlerts: List<BirthdayAlert> = listOf(BirthdayAlert()),
    val events: Boolean = true,
    val taskPlanning: Boolean = true,
    val taskDeadline: Boolean = true,
    val lead: Int = 15,
    val allDayTime: String = "09:00",
    val longRunningHours: Int = 8,
    /** Routines with Herinneren remind (spec "Routines"); off: none of them, the low supply included. */
    val routines: Boolean = true,
    /** A routine's low supply reminds (once a day). */
    val routineSupply: Boolean = true,
    /** Routine categories that don't remind ("" for routines without one), as projects' own switch. */
    val routinesMuted: List<String> = emptyList(),
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    /** Minute of the day of [allDayTime]. */
    val allDayMinute: Int get() = allDayTime.substringBefore(':').toInt() * 60 + allDayTime.substringAfter(':').toInt()


    companion object {
        val LEADS = listOf(0, 5, 10, 15, 30, 60, 1440)
        val LONG_RUNNING = listOf(0, 4, 8, 10)
        val BIRTHDAY_DAYS = listOf(0, 1, 2, 7)
        const val BIRTHDAY_MAX = 5

        /** Valid ones, each once, at most [BIRTHDAY_MAX], in the user's order; none valid gives the default one. Windows: notify.js birthdayAlerts. */
        fun cleanAlerts(list: List<BirthdayAlert>): List<BirthdayAlert> =
            list.filter { it.days in BIRTHDAY_DAYS && isTime(it.time) }.distinct().take(BIRTHDAY_MAX).ifEmpty { listOf(BirthdayAlert()) }

        /** What "Melding toevoegen" adds: the first lead not used yet, at the time of the last one. */
        fun nextAlert(list: List<BirthdayAlert>): BirthdayAlert {
            val time = list.lastOrNull()?.time ?: "09:00"
            return BirthdayAlert(BIRTHDAY_DAYS.firstOrNull { d -> list.none { it.days == d && it.time == time } } ?: 0, time)
        }
        private val TIME = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

        fun isTime(v: String) = TIME.matches(v)
    }
}

/** [notify]: notifications for this calendar's events and birthdays (spec section 3, `notify`). */
data class CalendarPref(
    val on: Boolean = true,
    val color: String? = null,
    val notify: Boolean = true,
    /** "Compact tonen" (spec section 3, `compact`): null follows [DayLabels.compactByDefault]. */
    val compact: Boolean? = null,
    /** The icon of a compact calendar (spec section 3, `icon`, a key of [IconSearch]); null: [DayLabels.defaultIcon]. */
    val icon: String? = null,
    /** Out of office of this calendar on the day line (`away`); stored only when off. */
    val away: Boolean = true,
    /** Working location of this calendar on the day line (`location`); stored only when off. */
    val location: Boolean = true,
    val raw: JsonObject = JsonObject(emptyMap()),
)

data class Project(
    val id: String,
    val name: String,
    val color: String,
    /** Notifications for this project's tasks and running timers (spec section 3, `notify`). */
    val notify: Boolean = true,
    val sources: List<TaskSource> = emptyList(),
    val time: TimeConfig? = null,
    /** Time tracking in Toggl Track (read only); never together with [time]. */
    val toggl: TogglConfig? = null,
    /** The Google Calendar this project's time slots are saved in (2026-12-08); null: none chosen yet. */
    val slotCal: String? = null,
    /** New time slots of this project show as free instead of busy. */
    val slotFree: Boolean = false,
    /** The project's meeting notes database (2026-12-10, [MeetingNotes]); null: none. */
    val notes: NotesConfig? = null,
    /** Hours per week this project aims for (2026-12-15, [WeekGoal]); null: no goal. */
    val weekGoal: Double? = null,
    /** The routine categories this project holds (2026-12-15, [RoutineEvents.routineProject]; "" = Geen categorie); null: never set. */
    val routineCats: List<String>? = null,
    /** The Notion databases this project's routines come from (2026-12-16, [RoutineSources]); null: never set. */
    val routineSources: List<RoutineSource>? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    /** Time tracking in a Notion database: choosing it turns Toggl off. */
    fun withTime(config: TimeConfig?): Project = copy(time = config, toggl = if (config != null) null else toggl)

    /** Time tracking in Toggl: choosing it turns the Notion time database off. */
    fun withToggl(config: TogglConfig?): Project = copy(toggl = config, time = if (config != null) null else time)
}

sealed interface TaskSource {
    val title: String
    val raw: JsonObject

    /**
     * The account the source is read with (spec section 3, `acct`): null = the service's first
     * account ("0"), for Google Tasks the main Google account.
     */
    val acct: String?

    /** Stable key for errors and caches. */
    val key: String

    /**
     * "Alleen onvoltooide taken" (Windows' `openOnly`): load only open tasks; on
     * unless switched off. Off, complete tasks load too and Taken shows them only when its filter asks.
     */
    val openOnly: Boolean

    companion object {
        /** `dateIs` of a ClickUp or Google Tasks source: the one date is the deadline, or the planning. */
        const val DEADLINE = "deadline"
        const val PLANNING = "planning"

        fun dateIs(value: String?): String = if (value == PLANNING) PLANNING else DEADLINE
    }
}

data class NotionSource(
    val db: String,
    override val title: String,
    val planning: String? = null,
    val deadline: String? = null,
    override val raw: JsonObject = JsonObject(emptyMap()),
    override val acct: String? = null,
    /**
     * The planning and deadline are exactly the ones chosen ("Geen" allowed, no guess).
     * An older source without it uses the stored names, else the guess
     * ([TaskDates.sourceFields]), and Settings writes it back as chosen.
     */
    val manual: Boolean = false,
    /** Only pages whose people property [assignee] (the first one when null) holds the signed-in Notion user. */
    val mine: Boolean = false,
    val assignee: String? = null,
    override val openOnly: Boolean = true,
    /** "Status bij voltooien": the Complete group's status a ticked-off task gets; null: the group's only one, else asked ([TaskCompletion]). */
    val doneStatus: String? = null,
    /** What the planning ([planFrom]) or deadline ([dueFrom]) is without a property: [TaskDates.NONE] or [TaskDates.PLANNER]; null: as before the choice ([TaskDates.choices]). */
    val planFrom: String? = null,
    val dueFrom: String? = null,
) : TaskSource {
    override val key: String get() = "notion:$db"
}

data class ClickUpSource(
    /** workspace, space, folder or list. */
    val level: String,
    val id: String,
    override val title: String,
    /** Only tasks assigned to the signed-in user. */
    val mine: Boolean = false,
    /** The workspace (team) the space, folder or list belongs to; needed to query its tasks. */
    val team: String? = null,
    override val raw: JsonObject = JsonObject(emptyMap()),
    override val acct: String? = null,
    /** What the due date is: [TaskSource.PLANNING] only when it is the planning. All an older version of the app knows. */
    val dateIs: String = TaskSource.DEADLINE,
    override val openOnly: Boolean = true,
    /** The planning and the deadline: a ClickUp date field, [TaskDates.NONE] or [TaskDates.PLANNER]; null: what [dateIs] says ([TaskDates.choices]). */
    val planFrom: String? = null,
    val dueFrom: String? = null,
) : TaskSource {
    override val key: String get() = "clickup:$level:$id"
}

/** A Google Tasks list: `{type:"gtasks", id, title, acct?}` (no `acct` or "main" = the main Google account). */
data class GoogleTasksSource(
    val id: String,
    override val title: String,
    override val raw: JsonObject = JsonObject(emptyMap()),
    override val acct: String? = null,
    /** Always [TaskSource.PLANNING]: read by nothing any more, still written for older apps. */
    val dateIs: String = TaskSource.PLANNING,
    override val openOnly: Boolean = true,
    /** The planning ("date") and the deadline ("date" or "deadline"), [TaskDates.NONE] or [TaskDates.PLANNER]; null: Google's date and Google's deadline. */
    val planFrom: String? = null,
    val dueFrom: String? = null,
) : TaskSource {
    override val key: String get() = "gtasks:$id"
}

data class TimeConfig(
    val db: String,
    val title: String,
    val date: String,
    val status: String,
    val running: String,
    val done: String,
    val taskRelation: String? = null,
    val opdracht: String? = null,
    val roundingMinutes: Int = 15,
    val descriptionRequired: Boolean = false,
    /** A timer can only start with a linked task ([taskRelation] set; Wim, 2026-12-06). */
    val taskRequired: Boolean = false,
    /** Display name of the database (not in the spec; kept for Settings). */
    val dbTitle: String? = null,
    /** Extra fields (Time Tracker's extraProps), at most [ExtraFields.MAX], in display order. */
    val extraProps: List<ExtraProp> = emptyList(),
    val raw: JsonObject = JsonObject(emptyMap()),
    /** The Notion account of the database (null = account "0"). */
    val acct: String? = null,
    /** The status value of an invoiced entry ("Gefactureerd", Wim 2026-12-08); "" = none. Tijd's filter can leave these out. */
    val invoiced: String = "",
    /** A stopped timer gets [invoiced] at once instead of [done]. */
    val invoiceOnStop: Boolean = false,
) {
    /** The status a stopped entry gets (web `stoppedStatus`). */
    val stoppedStatus: String get() = if (invoiceOnStop && invoiced.isNotEmpty()) invoiced else done

    val ready: Boolean get() = db.isNotBlank() && date.isNotBlank() && status.isNotBlank() && running.isNotBlank() && done.isNotBlank()
}

/**
 * A project's Toggl Track time tracking (spec "Toggl Track"): which of my entries in [workspaceId]
 * belong to the project. [scope] is workspace (all), client or project; [id] is the client or
 * project id (null for workspace); [workspaceName] and [name] are labels for Settings.
 */
data class TogglConfig(
    val workspaceId: Long,
    val workspaceName: String,
    val scope: String,
    val id: Long? = null,
    val name: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
    /** The Toggl account (null = account "0"). */
    val acct: String? = null,
) {
    companion object {
        const val WORKSPACE = "workspace"
        const val CLIENT = "client"
        const val PROJECT = "project"
        val SCOPES = listOf(WORKSPACE, CLIENT, PROJECT)
    }
}

object SettingsCodec {
    val ROUNDING = listOf(0, 5, 10, 15, 30)

    fun decode(doc: JsonObject?): PlannerSettings {
        val d = doc ?: JsonObject(emptyMap())
        val hours = d.o("hours")
        val cal = d.o("cal")?.mapNotNull { (id, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            id to CalendarPref(on = o.b("on") ?: true, color = o.s("color")?.takeIf(::isHex), notify = o.b("notify") ?: true, compact = o.b("compact"), icon = o.s("icon")?.takeIf(IconSearch::isIcon), away = o.b("away") ?: true, location = o.b("location") ?: true, raw = o)
        }?.toMap().orEmpty()
        val from = (hours.i("from") ?: 7).coerceIn(0, 23)
        val to = (hours.i("to") ?: 20).coerceIn(from + 1, 24)
        return PlannerSettings(
            theme = d.s("theme")?.takeIf { it in listOf("system", "light", "dark") } ?: "system",
            lang = AppLanguage.normalize(d.s("lang")),
            weekStart = (d.i("weekStart") ?: 1).let { if (it == 0) 7 else it }.coerceIn(1, 7),
            hoursFrom = from,
            hoursTo = to,
            view = d.s("view")?.takeIf { it in VIEWS } ?: "week",
            cal = cal,
            projects = d.a("projects").mapNotNull { decodeProject(it as? JsonObject, d.s("slotCal")?.takeIf { it.isNotBlank() }) },
            groupByProject = d.b("groupByProject") ?: false,
            notify = decodeNotify(d.o("notify")),
            dateFormat = d.s("dateFormat")?.takeIf { it in DisplayFormat.DATE_FORMATS } ?: DisplayFormat.DATE_FORMATS[0],
            timeFormat = d.s("timeFormat")?.takeIf { it in DisplayFormat.TIME_FORMATS } ?: DisplayFormat.TIME_FORMATS[0],
            showNotionLink = d.b("showNotionLink") ?: true,
            showArchiveAction = d.b("showArchiveAction") ?: true,
            showStats = d.b("showStats") ?: true,
            compactOrder = d.a("compactOrder").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
            calOrder = d.a("calOrder").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
            routineOrder = d.a("routineOrder").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
            listDefaults = (d["listDefaults"] as? JsonObject).orEmpty().mapNotNull { (tab, o) ->
                (o as? JsonObject)?.let { m -> tab to m.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.let { k to it.content } }.toMap() }
            }.toMap(),
            routineCatOrder = d.a("routineCatOrder").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.ifEmpty { null } },
            home = d.s("home").orEmpty().trim(),
            routines = Routines.decodeConf(d.o("routines")),
            raw = d,
        )
    }

    private fun decodeNotify(o: JsonObject?): NotifySettings {
        val n = o ?: JsonObject(emptyMap())
        return NotifySettings(
            birthdays = n.b("birthdays") ?: true,
            birthdayAlerts = NotifySettings.cleanAlerts(
                n.a("birthdayAlerts").mapNotNull { e ->
                    val x = e as? JsonObject ?: return@mapNotNull null
                    BirthdayAlert(x.i("days") ?: return@mapNotNull null, x.s("time") ?: return@mapNotNull null)
                },
            ),
            events = n.b("events") ?: true,
            taskPlanning = n.b("taskPlanning") ?: true,
            taskDeadline = n.b("taskDeadline") ?: true,
            lead = n.i("lead")?.takeIf { it in NotifySettings.LEADS } ?: 15,
            allDayTime = n.s("allDayTime")?.takeIf(NotifySettings::isTime) ?: "09:00",
            longRunningHours = n.i("longRunningHours")?.takeIf { it in NotifySettings.LONG_RUNNING } ?: 8,
            routines = n.b("routines") ?: true,
            routineSupply = n.b("routineSupply") ?: true,
            routinesMuted = n.a("routinesMuted").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.distinct(),
            raw = n,
        )
    }

    private fun encodeNotify(n: NotifySettings): JsonObject = overlay(
        n.raw,
        mapOf(
            "birthdays" to JsonPrimitive(n.birthdays),
            "birthdayAlerts" to JsonArray(n.birthdayAlerts.map { jsonOf("days" to it.days, "time" to it.time) }),
            "events" to JsonPrimitive(n.events),
            "taskPlanning" to JsonPrimitive(n.taskPlanning),
            "taskDeadline" to JsonPrimitive(n.taskDeadline),
            "lead" to JsonPrimitive(n.lead),
            "allDayTime" to JsonPrimitive(n.allDayTime),
            "longRunningHours" to JsonPrimitive(n.longRunningHours),
            "routines" to JsonPrimitive(n.routines),
            "routineSupply" to JsonPrimitive(n.routineSupply),
            "routinesMuted" to JsonArray(n.routinesMuted.map { JsonPrimitive(it) }),
        ),
    )

    val VIEWS = listOf("day", "3day", "week", "month", "schedule")

    /** [legacySlotCal]: the one time slot calendar of before, for a project without its own `slotCal` key. */
    private fun decodeProject(o: JsonObject?, legacySlotCal: String? = null): Project? {
        if (o == null) return null
        val id = o.s("id") ?: return null
        return Project(
            id = id,
            name = o.s("name").orEmpty(),
            color = o.s("color")?.takeIf(::isHex) ?: DEFAULT_COLOR,
            notify = o.b("notify") ?: true,
            sources = o.a("sources").mapNotNull { decodeSource(it as? JsonObject) },
            time = decodeTime(o.o("time")),
            toggl = decodeToggl(o.o("toggl")),
            slotCal = if ("slotCal" in o) o.s("slotCal")?.takeIf { it.isNotBlank() } else legacySlotCal,
            slotFree = o.b("slotFree") ?: false,
            notes = decodeNotes(o.o("notes")),
            weekGoal = WeekGoal.parse(o.s("weekGoal")),
            routineCats = if ("routineCats" in o) o.a("routineCats").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim() }.distinct() else null,
            routineSources = if ("routineSources" in o) o.a("routineSources").mapNotNull { RoutineSources.decode(it as? JsonObject) } else null,
            raw = o,
        )
    }

    private fun decodeNotes(o: JsonObject?): NotesConfig? {
        if (o == null) return null
        val db = o.s("db")?.takeIf { it.isNotEmpty() } ?: return null
        return NotesConfig(
            db = db,
            dbTitle = o.s("dbTitle").orEmpty(),
            title = o.s("title")?.takeIf { it.isNotEmpty() } ?: "Name",
            date = o.s("date")?.takeIf { it.isNotEmpty() },
            people = o.s("people")?.takeIf { it.isNotEmpty() },
            acct = acctOf(o),
            raw = o,
        )
    }

    private fun encodeNotes(n: NotesConfig): JsonObject = overlay(
        n.raw,
        mapOf(
            "db" to JsonPrimitive(n.db), "dbTitle" to JsonPrimitive(n.dbTitle), "title" to JsonPrimitive(n.title),
            "date" to str(n.date), "people" to str(n.people), "acct" to n.acct?.let(::JsonPrimitive),
        ),
    )

    /** Null (turned off) unless the workspace, the scope and, for a client or project, its id are valid. */
    private fun decodeToggl(o: JsonObject?): TogglConfig? {
        if (o == null) return null
        val workspace = o.l("workspaceId")?.takeIf { it > 0 } ?: return null
        val scope = o.s("scope")?.takeIf { it in TogglConfig.SCOPES } ?: return null
        val id = o.l("id")?.takeIf { it > 0 }
        if (scope != TogglConfig.WORKSPACE && id == null) return null
        return TogglConfig(
            workspaceId = workspace,
            workspaceName = o.s("workspaceName").orEmpty(),
            scope = scope,
            id = if (scope == TogglConfig.WORKSPACE) null else id,
            name = o.s("name"),
            raw = o,
            acct = acctOf(o),
        )
    }

    /** An account id as stored (`"0"`, `"main"` or `a` + 10 characters); anything else reads as none. */
    private fun acctOf(o: JsonObject): String? = o.s("acct")?.takeIf { ACCT.matches(it) }

    private val ACCT = Regex("^(0|main|a[a-z0-9]{10})$")

    private fun decodeSource(o: JsonObject?): TaskSource? {
        if (o == null) return null
        return when (o.s("type")) {
            "notion" -> o.s("db")?.takeIf { it.isNotEmpty() }?.let {
                NotionSource(
                    it, o.s("title").orEmpty(), o.s("planning")?.ifEmpty { null }, o.s("deadline")?.ifEmpty { null }, o, acctOf(o),
                    manual = o.b("manual") == true, mine = o.b("mine") == true, assignee = o.s("assignee")?.ifEmpty { null },
                    openOnly = o.b("openOnly") != false, doneStatus = o.s("doneStatus")?.ifEmpty { null },
                    planFrom = o.s("planFrom"), dueFrom = o.s("dueFrom"),
                )
            }
            "clickup" -> {
                val level = o.s("level")?.takeIf { it in listOf("workspace", "space", "folder", "list") } ?: return null
                o.s("id")?.let { ClickUpSource(level, it, o.s("title").orEmpty(), o.b("mine") ?: true, o.s("team"), o, acctOf(o), TaskSource.dateIs(o.s("dateIs")), o.b("openOnly") != false, o.s("planFrom"), o.s("dueFrom")) }
            }
            "gtasks" -> o.s("id")?.let { GoogleTasksSource(it, o.s("title").orEmpty(), o, acctOf(o), TaskSource.PLANNING, o.b("openOnly") != false, o.s("planFrom"), o.s("dueFrom")) }
            else -> null
        }
    }

    private fun decodeTime(o: JsonObject?): TimeConfig? {
        if (o == null) return null
        val db = o.s("db") ?: return null
        // "Opdracht" is no longer a field of its own: an old one becomes a
        // required extra field of type relation, first in the list (as Windows' normalizeTime).
        var extraProps = ExtraFields.decode(o["extraProps"])
        val opdracht = o.s("opdracht")?.takeIf { it.isNotEmpty() }
        if (opdracht != null && extraProps.none { it.propName == opdracht }) {
            extraProps = (listOf(ExtraProp(opdracht, "relation", required = true)) + extraProps).take(ExtraFields.MAX)
        }
        return TimeConfig(
            db = db,
            title = o.s("title").orEmpty(),
            date = o.s("date").orEmpty(),
            status = o.s("status").orEmpty(),
            running = o.s("running").orEmpty(),
            done = o.s("done").orEmpty(),
            taskRelation = o.s("taskRelation")?.takeIf { it.isNotBlank() },
            opdracht = null,
            roundingMinutes = (o.i("roundingMinutes") ?: 15).takeIf { it in ROUNDING } ?: 15,
            descriptionRequired = o.b("descriptionRequired") ?: false,
            taskRequired = o.b("taskRequired") ?: false,
            dbTitle = o.s("dbTitle"),
            extraProps = extraProps,
            raw = o,
            acct = acctOf(o),
            invoiced = o.s("invoiced").orEmpty(),
            invoiceOnStop = o.b("invoiceOnStop") ?: false,
        )
    }

    fun encode(s: PlannerSettings): JsonObject = overlay(
        s.raw,
        mapOf(
            "v" to JsonPrimitive(1),
            "theme" to JsonPrimitive(s.theme),
            "lang" to JsonPrimitive(s.lang),
            // Stored as 0 = Sunday, 1 = Monday ... 6 = Saturday, as Windows writes it.
            "weekStart" to JsonPrimitive(if (s.weekStart == 7) 0 else s.weekStart),
            "hours" to overlay(s.raw.o("hours") ?: JsonObject(emptyMap()), mapOf("from" to JsonPrimitive(s.hoursFrom), "to" to JsonPrimitive(s.hoursTo))),
            "view" to JsonPrimitive(s.view),
            "cal" to JsonObject(s.cal.mapValues { (_, c) -> overlay(c.raw, mapOf("on" to JsonPrimitive(c.on), "color" to (c.color?.let(::JsonPrimitive) ?: JsonNull), "notify" to notifyKey(c.notify), "compact" to c.compact?.let(::JsonPrimitive), "icon" to c.icon?.let(::JsonPrimitive), "away" to notifyKey(c.away), "location" to notifyKey(c.location))) }),
            // The one time slot calendar of before 2026-12-08 is folded into the projects when read (decodeProject) and no longer written.
            "slotCal" to null,
            "projects" to JsonArray(s.projects.map(::encodeProject)),
            "groupByProject" to JsonPrimitive(s.groupByProject),
            "notify" to encodeNotify(s.notify),
            "dateFormat" to JsonPrimitive(s.dateFormat),
            "timeFormat" to JsonPrimitive(s.timeFormat),
            "showNotionLink" to JsonPrimitive(s.showNotionLink),
            "showArchiveAction" to JsonPrimitive(s.showArchiveAction),
            "showStats" to JsonPrimitive(s.showStats),
            // Only written once the user has ordered the list, so older documents stay as they are.
            "compactOrder" to if (s.compactOrder.isEmpty() && "compactOrder" !in s.raw) null else JsonArray(s.compactOrder.map(::JsonPrimitive)),
            "calOrder" to if (s.calOrder.isEmpty() && "calOrder" !in s.raw) null else JsonArray(s.calOrder.map(::JsonPrimitive)),
            "routineOrder" to if (s.routineOrder.isEmpty() && "routineOrder" !in s.raw) null else JsonArray(s.routineOrder.map(::JsonPrimitive)),
            "routineCatOrder" to if (s.routineCatOrder.isEmpty() && "routineCatOrder" !in s.raw) null else JsonArray(s.routineCatOrder.map(::JsonPrimitive)),
            "listDefaults" to if (s.listDefaults.isEmpty() && "listDefaults" !in s.raw) null else JsonObject(s.listDefaults.mapValues { (_, m) -> JsonObject(m.mapValues { JsonPrimitive(it.value) }) }),
            "home" to if (s.home.isBlank() && "home" !in s.raw) null else JsonPrimitive(s.home.trim()),
            "routines" to if (s.routines == null && "routines" !in s.raw) null else Routines.encodeConf(s.routines),
        ),
    )

    /** Only written when off: a missing key means on, so documents without it stay as they are. */
    private fun notifyKey(on: Boolean): JsonElement? = if (on) null else JsonPrimitive(false)

    /** `private`: written while on, or as false once it was there, so an older document stays as it was. */

    private fun encodeProject(p: Project): JsonObject = overlay(
        p.raw,
        mapOf(
            "id" to JsonPrimitive(p.id),
            "name" to JsonPrimitive(p.name),
            "color" to JsonPrimitive(p.color),
            "notify" to notifyKey(p.notify),
            "sources" to JsonArray(p.sources.map(::encodeSource)),
            "time" to (p.time?.let(::encodeTime) ?: JsonNull),
            // An older document without the key stays as it was; an invalid one is written as null.
            "toggl" to if (p.toggl == null && "toggl" !in p.raw) null else (p.toggl?.let(::encodeToggl) ?: JsonNull),
            "slotCal" to (p.slotCal?.let(::JsonPrimitive) ?: JsonNull),
            "slotFree" to JsonPrimitive(p.slotFree),
            // Only written once set (or was), so an older document stays as it was.
            "notes" to if (p.notes == null && "notes" !in p.raw) null else (p.notes?.let(::encodeNotes) ?: JsonNull),
            "weekGoal" to if (p.weekGoal == null && "weekGoal" !in p.raw) null else (WeekGoal.normalize(p.weekGoal)?.let { JsonPrimitive(it) } ?: JsonNull),
            "routineCats" to p.routineCats?.let { l -> JsonArray(l.map { JsonPrimitive(it) }) },
            "routineSources" to p.routineSources?.let { l -> JsonArray(l.map(RoutineSources::encode)) },
        ),
    )

    private fun encodeToggl(t: TogglConfig): JsonObject = overlay(
        t.raw,
        mapOf(
            "workspaceId" to JsonPrimitive(t.workspaceId),
            "workspaceName" to JsonPrimitive(t.workspaceName),
            "scope" to JsonPrimitive(t.scope),
            "id" to (t.id?.let(::JsonPrimitive) ?: JsonNull),
            "name" to (t.name?.let(::JsonPrimitive) ?: JsonNull),
            "acct" to t.acct?.let(::JsonPrimitive),
        ),
    )

    private fun str(v: String?): JsonElement = v?.let(::JsonPrimitive) ?: JsonNull

    private fun encodeSource(src: TaskSource): JsonObject = when (src) {
        is NotionSource -> overlay(
            src.raw,
            mapOf("type" to JsonPrimitive("notion"), "db" to JsonPrimitive(src.db), "title" to JsonPrimitive(src.title), "planning" to str(src.planning), "deadline" to str(src.deadline),
                "manual" to JsonPrimitive(src.manual), "mine" to JsonPrimitive(src.mine), "assignee" to str(src.assignee),
                "openOnly" to JsonPrimitive(src.openOnly), "doneStatus" to str(src.doneStatus),
                "planFrom" to src.planFrom?.let(::JsonPrimitive), "dueFrom" to src.dueFrom?.let(::JsonPrimitive),
                "acct" to src.acct?.let(::JsonPrimitive),
            ),
        )
        is ClickUpSource -> overlay(
            src.raw,
            mapOf(
                "type" to JsonPrimitive("clickup"), "level" to JsonPrimitive(src.level), "id" to JsonPrimitive(src.id),
                "title" to JsonPrimitive(src.title), "mine" to JsonPrimitive(src.mine), "team" to src.team?.let(::JsonPrimitive),
                "dateIs" to JsonPrimitive(src.dateIs), "openOnly" to JsonPrimitive(src.openOnly),
                "planFrom" to src.planFrom?.let(::JsonPrimitive), "dueFrom" to src.dueFrom?.let(::JsonPrimitive),
                "acct" to src.acct?.let(::JsonPrimitive),
            ),
        )
        is GoogleTasksSource -> overlay(
            src.raw,
            mapOf("type" to JsonPrimitive("gtasks"), "id" to JsonPrimitive(src.id), "title" to JsonPrimitive(src.title), "dateIs" to JsonPrimitive(src.dateIs), "openOnly" to JsonPrimitive(src.openOnly),
                "planFrom" to src.planFrom?.let(::JsonPrimitive), "dueFrom" to src.dueFrom?.let(::JsonPrimitive), "acct" to src.acct?.let(::JsonPrimitive)),
        )
    }

    private fun encodeTime(t: TimeConfig): JsonObject = overlay(
        t.raw,
        mapOf(
            "db" to JsonPrimitive(t.db), "title" to JsonPrimitive(t.title), "date" to JsonPrimitive(t.date),
            "status" to JsonPrimitive(t.status), "running" to JsonPrimitive(t.running), "done" to JsonPrimitive(t.done),
            "taskRelation" to str(t.taskRelation), "opdracht" to str(t.opdracht),
            "roundingMinutes" to JsonPrimitive(t.roundingMinutes), "descriptionRequired" to JsonPrimitive(t.descriptionRequired),
            "dbTitle" to t.dbTitle?.let(::JsonPrimitive),
            // Only written once it is on (or was), so an older document stays as it was.
            "taskRequired" to if (!t.taskRequired && "taskRequired" !in t.raw) null else JsonPrimitive(t.taskRequired),
            // Only written once there are fields (or were), so an older document stays as it was.
            "extraProps" to if (t.extraProps.isEmpty() && "extraProps" !in t.raw) null else ExtraFields.encode(t.extraProps),
            "acct" to t.acct?.let(::JsonPrimitive),
            // Only written once set (or were), so an older document stays as it was.
            "invoiced" to if (t.invoiced.isEmpty() && "invoiced" !in t.raw) null else JsonPrimitive(t.invoiced),
            "invoiceOnStop" to if (!t.invoiceOnStop && "invoiceOnStop" !in t.raw) null else JsonPrimitive(t.invoiceOnStop),
        ),
    )

    fun isHex(value: String): Boolean = Regex("^#[0-9a-fA-F]{6}$").matches(value)

    /**
     * Google Calendar's event colours, in Google's order, with their names (the key of the label
     * shown in the colour picker). The same list as the web app's GOOGLE_COLORS.
     */
    val GOOGLE_COLORS = listOf(
        "tomato" to "#D50000",
        "flamingo" to "#E67C73",
        "tangerine" to "#F4511E",
        "banana" to "#F6BF26",
        "sage" to "#33B679",
        "basil" to "#0B8043",
        "peacock" to "#039BE5",
        "blueberry" to "#3F51B5",
        "lavender" to "#7986CB",
        "grape" to "#8E24AA",
        "graphite" to "#616161",
    )

    /**
     * Google Calendar's 24 calendar colours, in the order of Google's own picker (the web app's
     * CALENDAR_COLORS). The eleven event colours are among them, with the same colour.
     */
    val CALENDAR_COLORS = listOf(
        CalendarColor("radicchio", "#AD1457", "21", "#CCA6AC"),
        CalendarColor("cherryBlossom", "#D81B60", "22", "#F691B2"),
        CalendarColor("tomato", "#D50000", "3", "#F83A22"),
        CalendarColor("flamingo", "#E67C73", "2", "#D06B64"),
        CalendarColor("tangerine", "#F4511E", "4", "#FA573C"),
        CalendarColor("pumpkin", "#EF6C00", "5", "#FF7537"),
        CalendarColor("mango", "#F09300", "6", "#FFAD46"),
        CalendarColor("banana", "#F6BF26", "12", "#FAD165"),
        CalendarColor("citron", "#E4C441", "11", "#FBE983"),
        CalendarColor("avocado", "#C0CA33", "10", "#B3DC6C"),
        CalendarColor("pistachio", "#7CB342", "9", "#7BD148"),
        CalendarColor("sage", "#33B679", "13", "#92E1C0"),
        CalendarColor("basil", "#0B8043", "8", "#16A765"),
        CalendarColor("eucalyptus", "#009688", "7", "#42D692"),
        CalendarColor("peacock", "#039BE5", "14", "#9FE1E7"),
        CalendarColor("cobalt", "#4285F4", "15", "#9FC6E7"),
        CalendarColor("blueberry", "#3F51B5", "16", "#4986E7"),
        CalendarColor("lavender", "#7986CB", "17", "#9A9CFF"),
        CalendarColor("wisteria", "#B39DDB", "18", "#B99AFF"),
        CalendarColor("amethyst", "#9E69AF", "24", "#A47AE2"),
        CalendarColor("grape", "#8E24AA", "23", "#CD74E6"),
        CalendarColor("graphite", "#616161", "19", "#C2C2C2"),
        CalendarColor("birch", "#A79B8E", "20", "#CABDBF"),
        CalendarColor("cocoa", "#795548", "1", "#AC725E"),
    )

    /** The colours new projects get in turn, so neighbours differ clearly (web PROJECT_COLORS). */
    val PROJECT_COLORS = listOf("#039BE5", "#0B8043", "#F4511E", "#8E24AA", "#D50000", "#3F51B5", "#F6BF26", "#E67C73", "#33B679", "#7986CB", "#616161")

    /** The colour of a project without a valid one (Peacock). */
    const val DEFAULT_COLOR = "#039BE5"

    /**
     * The colour the next new project gets: the first of [PROJECT_COLORS] no project has yet
     * ([used]: the existing projects' colours), so a new project never looks like an existing one
     * (AI testers, 2026-12-11); once all are taken, they come round again in turn (web `nextProjectColor`).
     */
    fun nextProjectColor(used: List<String>): String =
        PROJECT_COLORS.firstOrNull { c -> used.none { it.equals(c, ignoreCase = true) } }
            ?: PROJECT_COLORS[Math.floorMod(used.size, PROJECT_COLORS.size)]
}

/**
 * One of Google Calendar's calendar colours: its [key] (for the name), the [color] Google shows,
 * its [id] in the calendar list (`colorId`) and the [old] colour the API still reports for it.
 */
data class CalendarColor(val key: String, val color: String, val id: String, val old: String)
