package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.AccountInfo
import to.wim.planner.data.auth.Accounts
import java.time.ZoneId

/** One task of Google's internal sync service, as the Planner server gives it (`GET /gtasktimes/tasks`). */
@Serializable
data class GttEntry(
    val id: String,
    val raw: String? = null,
    val title: String? = null,
    val list: String? = null,
    /** `YYYY-MM-DD` or null. */
    val date: String? = null,
    /** `HH:MM` or null for a whole day. */
    val time: String? = null,
    val tz: String? = null,
    /** The moment in epoch seconds (null without a time). */
    val at: Long? = null,
    val done: Boolean = false,
    val recurring: Boolean = false,
    val series: String? = null,
)

/** Why a call to the Planner server's Google Tasks times failed: each has its own message. */
enum class GttError { REFUSED, OTHER_ACCOUNT, EXPIRED, UNREACHABLE, INVALID, UNKNOWN, OTHER }

/**
 * What Planner knows of Google Tasks times: [connected] with Google's [tasks] and the [email] of
 * the account, or not connected ([expired] when Google no longer accepted the sign-in). [error]:
 * the last read failed (what was read before stays).
 */
data class GttState(
    val connected: Boolean = false,
    val email: String? = null,
    val tasks: Map<String, GttEntry> = emptyMap(),
    val expired: Boolean = false,
    val error: GttError? = null,
    val errorDetail: String? = null,
)

/**
 * The last connected answer, kept in the device's data cache (never backed up) so the next start
 * shows Google tasks with their time at once.
 */
@Serializable
data class GttCache(val email: String? = null, val tasks: Map<String, GttEntry> = emptyMap())

/** Google's tasks indexed for matching: by id in both forms, and by title and day. */
class GttIndex(val byId: Map<String, GttEntry>, val byTitleDay: Map<String, GttEntry>)

/** The open tasks, those with a time and the repeating ones (the summary line). */
data class GttCounts(val tasks: Int, val timed: Int, val recurring: Int)

/** For the connect form: the list ids of Planner's Google Tasks sources and the e-mail to suggest. */
data class GttHints(val lists: List<String>, val email: String)

/**
 * Google Tasks times, an advanced option that is off until the user connects it (spec section 4,
 * "Google Tasks times"). The Google Tasks API keeps only a task's day; the Planner server reads and
 * writes the real time in Google's internal sync service (worker/src/gtasktimes.js). Here:
 * matching Google's times to Planner's tasks. The same rules as Windows' lib/gtasktimes.js.
 */
object GtaskTimes {
    /**
     * A task planned in its service's one date (ClickUp's or Google's due date): the service keeps
     * no end, so Planner shows only the start (Wim, 2026-12-04); its block is an hour long.
     */
    fun startOnly(task: Task?): Boolean = task != null && task.planIn == TaskDates.SERVICE

    /** What Planner can change of a planning or deadline: day and time, a day, or nothing. */
    enum class Access { ALL, DAY, NONE }

    /**
     * Whether Google's sync service (Google Tasks times) can write this task's time: connected, and
     * the task is in its last answer. A repeating task never (the server refuses it).
     */
    fun timeWritable(task: Task?, connected: Boolean, index: GttIndex?): Boolean =
        connected && index != null && task != null && task.kind == SourceKind.GTASKS && !task.gOnly && !task.gRecurring && index.byId.containsKey(task.rawId)

    /**
     * What Planner can change of a task's planning (Wim, 2026-12-04: "what can't be written to the
     * service is read-only, for every service"; only a planning the service has no field for lives
     * in Planner). The same rule as Windows' planAccess:
     * - Notion with a planning property, or planning in Planner: everything.
     * - ClickUp's due date as the planning: everything (a day or a moment).
     * - Google Tasks' date as the planning: a repeating task nothing (the Tasks API can't change
     *   it); a time only where Google Tasks times can write it, else the day.
     */
    fun planAccess(task: Task?, connected: Boolean = false, index: GttIndex? = null): Access = when {
        task == null -> Access.NONE
        task.kind == SourceKind.NOTION && task.planIn == TaskDates.NOTION && task.planProp == null -> Access.NONE
        task.kind != SourceKind.GTASKS || task.planIn != TaskDates.SERVICE -> Access.ALL
        task.gOnly || task.gRecurring -> Access.NONE
        timeWritable(task, connected, index) -> Access.ALL
        else -> Access.DAY
    }

    /**
     * What Planner can change of a task's deadline, by the same rule: Notion and ClickUp the day
     * and time; Google Tasks the day (a time with Google Tasks times), a repeating task nothing.
     */
    fun deadlineAccess(task: Task?, connected: Boolean = false, index: GttIndex? = null): Access = when {
        task == null -> Access.NONE
        task.kind != SourceKind.GTASKS -> Access.ALL
        task.gOnly || task.gRecurring -> Access.NONE
        timeWritable(task, connected, index) -> Access.ALL
        else -> Access.DAY
    }

    /** Where the user gets the temporary sign-in token. */
    const val EMBEDDED_SETUP = "https://accounts.google.com/EmbeddedSetup"

    /** How often the times are read again (unless asked for, as on the Settings screen). */
    const val EVERY_MS = 5 * 60_000L

    /** The pasted cookie value: without spaces, quotes or a leading "oauth_token=". */
    fun cleanToken(value: String?): String = value.orEmpty().trim()
        .removePrefix("oauth_token=")
        .replace(Regex("^[\"']|[\"']$"), "")
        .replace(Regex("\\s+"), "")

    /** The kind of error of a failed server call, from its error [code] and HTTP [status]. */
    fun errorKey(code: String?, status: Int): GttError = when {
        code == "refused" -> GttError.REFUSED
        code == "other_account" -> GttError.OTHER_ACCOUNT
        code == "expired" || status == 410 -> GttError.EXPIRED
        code == "unreachable" -> GttError.UNREACHABLE
        code == "invalid_request" -> GttError.INVALID
        code == "unknown_outcome" -> GttError.UNKNOWN
        else -> GttError.OTHER
    }

    /** The `tasks` object of the server's answer. */
    fun parseTasks(o: JsonObject?): Map<String, GttEntry> = o?.mapNotNull { (id, v) ->
        val t = v as? JsonObject ?: return@mapNotNull null
        id to GttEntry(
            id = id,
            raw = t.s("raw"),
            title = t.s("title"),
            list = t.s("list"),
            date = t.s("date"),
            time = t.s("time"),
            tz = t.s("tz"),
            at = t.l("at"),
            done = t.b("done") == true,
            recurring = t.b("recurring") == true,
            series = t.s("series"),
        )
    }?.toMap().orEmpty()

    /** The state for the server's answer to `GET tasks`. */
    fun stateOf(o: JsonObject): GttState =
        if (o.b("connected") == true) GttState(connected = true, email = o.s("email"), tasks = parseTasks(o.o("tasks"))) else GttState()

    private fun titleDay(title: String, day: String) = "$title\u0000$day"

    /** Indexed for matching; an occurrence of a repeating task is found by title and day (its own id never shows in the Tasks API). */
    fun index(tasks: Map<String, GttEntry>): GttIndex {
        val byId = LinkedHashMap<String, GttEntry>()
        val byTitleDay = LinkedHashMap<String, GttEntry>()
        for ((id, t) in tasks) {
            if (t.done) continue
            byId[id] = t
            t.raw?.let { byId[it] = t }
            if (t.title != null && t.date != null) byTitleDay.putIfAbsent(titleDay(t.title, t.date), t)
        }
        return GttIndex(byId, byTitleDay)
    }

    /** Google's entry for a Google Tasks task on [day] (its Google day), or null. */
    fun googleEntry(index: GttIndex?, task: Task, day: String?): GttEntry? {
        if (index == null || task.kind != SourceKind.GTASKS || day == null) return null
        val hit = index.byId[task.rawId] ?: index.byTitleDay[titleDay(task.title, day)] ?: return null
        return hit.takeIf { it.date == day }
    }

    /**
     * A Google Tasks task with Google's real time applied. Google's day is kept as [Task.gDay] so this
     * can be applied again. With the planning model ([TaskDates.SERVICE]) the time becomes the
     * planning (shown as its start only, the block an hour long); otherwise the deadline gets it.
     * [Task.gRecurring]: the task repeats, so its date and time are read-only in Planner.
     */
    fun withGoogleTime(task: Task, index: GttIndex?, zone: ZoneId): Task {
        if (task.kind != SourceKind.GTASKS) return task
        val day = if (task.planIn == TaskDates.SERVICE) task.serviceDate else task.gDay ?: task.deadline?.takeIf { Dates.isDateOnly(it) }
        val entry = googleEntry(index, task, day) ?: return task
        val out = task.copy(gDay = day, gRecurring = entry.recurring)
        if (entry.time == null || entry.at == null) return out
        val at = entry.at * 1000
        if (task.planIn == TaskDates.SERVICE) {
            return out.copy(ps = Dates.offsetIso(at, zone), pe = Dates.offsetIso(at + 60 * Dates.MINUTE, zone), gTime = entry.time)
        }
        return out.copy(deadline = Dates.dayOf(at, zone).toString(), deadlineFull = Dates.offsetIso(at, zone), gTime = entry.time)
    }

    /**
     * A loaded Google Tasks task applied again with a newer [index] (or none): first back to what
     * Google's API gives, then Google's time.
     */
    fun reapply(task: Task, index: GttIndex?, zone: ZoneId): Task {
        if (task.kind != SourceKind.GTASKS) return task
        val base = when {
            task.planIn == TaskDates.SERVICE && task.serviceDate != null -> task.copy(ps = task.serviceDate, pe = null)
            task.planIn != TaskDates.SERVICE && task.gDay != null -> task.copy(deadline = task.gDay, deadlineFull = task.gDay)
            else -> task
        }.copy(gDay = null, gRecurring = false, gTime = null)
        return withGoogleTime(base, index, zone)
    }

    /** The day and time (`HH:MM`, null for a whole day) to write for a planning or deadline [value]. */
    fun dayAndTime(value: String, zone: ZoneId): Pair<String, String?>? {
        if (Dates.isDateOnly(value)) return Dates.parseDay(value)?.let { it.toString() to null }
        val ms = Dates.parse(value, zone) ?: return null
        val m = Dates.minuteOfDay(ms, zone)
        return Dates.dayOf(ms, zone).toString() to "%02d:%02d".format(m / 60, m % 60)
    }

    /** [state] after Google took [day] and [time] for [task]: the old time doesn't come back on the next match. */
    fun written(state: GttState, task: Task, day: String, time: String?, at: Long?): GttState {
        val entry = index(state.tasks).byId[task.rawId] ?: return state
        val updated = entry.copy(date = day, time = time, at = at?.let { it / 1000 })
        return state.copy(tasks = state.tasks + (entry.id to updated))
    }

    /**
     * The list ids of Planner's Google Tasks sources and the Google account to suggest: the one
     * those sources use most (an extra account's label is its e-mail address), else the main one.
     */
    fun connectHints(sources: List<GoogleTasksSource>, googleAccounts: List<AccountInfo>): GttHints {
        val count = LinkedHashMap<String, Int>()
        for (s in sources) {
            val acct = s.acct ?: Accounts.MAIN
            count[acct] = (count[acct] ?: 0) + 1
        }
        val top = count.entries.maxByOrNull { it.value }?.key ?: Accounts.MAIN
        val account = googleAccounts.firstOrNull { it.acct == top } ?: googleAccounts.firstOrNull { it.acct == Accounts.MAIN }
        return GttHints(sources.map { it.id }.filter { it.isNotEmpty() }.distinct(), account?.label.orEmpty())
    }

    /**
     * The tasks of one Google Tasks list that only Google's sync service shows: the Tasks API leaves
     * most repeating tasks out. [list] is what the Tasks API gave for the list. Google's list for it
     * is the one holding those tasks; with none of them to go by, the only list Google's answer has.
     * Per repeating series the first open occurrence comes back (as the Google Tasks app shows it),
     * unless the API already gave one of the series; a task without a series only when the API
     * didn't give it. Shaped as the Tasks API's answer, with `gOnly`: the Tasks API can't change
     * these, so Planner only plans them. The same rules as Windows' googleOnlyTasks.
     */
    fun googleOnlyTasks(list: List<Task>, times: Map<String, GttEntry>?): List<JsonObject> {
        val open = times.orEmpty().filter { (_, t) -> !t.done && t.date != null }
        if (open.isEmpty()) return emptyList()
        val byId = HashMap<String, GttEntry>()
        for ((id, t) in open) {
            byId[id] = t
            t.raw?.let { byId[it] = t }
        }
        val seen = list.map { titleDay(it.title, it.serviceDate ?: it.gDay ?: it.deadline?.take(10).orEmpty()) }.toSet()
        val matched = list.mapNotNull { byId[it.rawId] }
        val matchedIds = matched.map { it.id }.toSet()
        val lists = matched.mapNotNull { it.list }.toMutableSet<String?>()
        if (lists.isEmpty()) {
            val all = open.values.map { it.list }.toSet()
            if (all.size != 1) return emptyList()
            lists += all.first()
        }
        val shown = matched.mapNotNull { it.series }.toMutableSet()
        val first = LinkedHashMap<String, GttEntry>()
        for ((id, t) in open) {
            if (t.list !in lists) continue
            val date = t.date ?: continue
            if (id in matchedIds || titleDay(t.title.orEmpty(), date) in seen) {
                t.series?.let { shown += it }
                continue
            }
            val group = t.series ?: "id:$id"
            val cur = first[group]
            if (cur == null || date < cur.date.orEmpty()) first[group] = t
        }
        return first.filterKeys { it !in shown }.values
            .sortedBy { it.date }
            .map { t ->
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(t.id),
                        "title" to JsonPrimitive(t.title.orEmpty()),
                        "due" to JsonPrimitive("${t.date}T00:00:00.000Z"),
                        "status" to JsonPrimitive("needsAction"),
                        "gOnly" to JsonPrimitive(true),
                    ),
                )
            }
    }

    /**
     * Under which Google account Settings shows Google Tasks times: the connected one (by its
     * e-mail), else the account Planner's Google Tasks lists use most, else the main one.
     * [Accounts.MAIN] or an extra account's id.
     */
    fun gttHost(googleAccounts: List<AccountInfo>, sources: List<GoogleTasksSource>, state: GttState?): String {
        val email = if (state?.connected == true) state.email else connectHints(sources, googleAccounts).email
        if (email.isNullOrEmpty()) return Accounts.MAIN
        val host = googleAccounts.firstOrNull { !it.label.isNullOrEmpty() && it.label.equals(email, ignoreCase = true) }
        return host?.acct ?: Accounts.MAIN
    }

    fun counts(tasks: Map<String, GttEntry>): GttCounts {
        val open = tasks.values.filter { !it.done }
        return GttCounts(open.size, open.count { it.time != null }, open.count { it.recurring })
    }
}
