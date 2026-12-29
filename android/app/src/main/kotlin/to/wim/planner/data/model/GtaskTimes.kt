package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
    /** Google's deadline (`YYYY-MM-DD`; Google keeps no time for it), or null. */
    val deadline: String? = null,
    /** The Google account the task is in (answers from before 2026-12-06 have none). */
    val email: String? = null,
)

/** A Google account the server holds a Google Tasks times connection for; [error]: its last read failed. */
data class GttAccount(val email: String, val error: GttError? = null, val errorDetail: String? = null)

/** Why a call to the Planner server's Google Tasks times failed: each has its own message. */
enum class GttError { REFUSED, OTHER_ACCOUNT, EXPIRED, UNREACHABLE, INVALID, UNKNOWN, SERIES, OTHER }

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
    /** Every connected Google account (one connection per account since 2026-12-06). */
    val accounts: List<GttAccount> = emptyList(),
    /** Google accounts whose sign-in Google stopped accepting, until they are connected again. */
    val expiredEmails: List<String> = emptyList(),
)

/** What one Google account's Settings page shows of Google Tasks times. */
data class GttAccountView(val connected: Boolean, val email: String, val expired: Boolean, val error: GttError?, val errorDetail: String?, val counts: GttCounts)

/**
 * The last connected answer, kept in the device's data cache (never backed up) so the next start
 * shows Google tasks with their time at once.
 */
@Serializable
data class GttCache(val email: String? = null, val tasks: Map<String, GttEntry> = emptyMap(), val accounts: List<String> = emptyList())

/** Google's tasks indexed for matching: by id in both forms, and by title and day. */
class GttIndex(val byId: Map<String, GttEntry>, val byTitleDay: Map<String, GttEntry>)

/** The open tasks, those with a time and the repeating ones (the summary line). */
data class GttCounts(val tasks: Int, val timed: Int, val recurring: Int)

/**
 * Google Tasks times, an advanced option that is off until the user connects it (spec section 4,
 * "Google Tasks times"). The Google Tasks API keeps only a task's day; the Planner server reads and
 * writes the real time in Google's internal sync service (worker/src/gtasktimes.js). Here:
 * matching Google's times to Planner's tasks. The same rules as Windows' lib/gtasktimes.js.
 */
object GtaskTimes {
    /**
     * A task planned in a date field of its service (ClickUp's or Google's): the service keeps
     * no end, so Planner shows only the start (Wim, 2026-12-04); its block is an hour long.
     */
    fun startOnly(task: Task?): Boolean = task != null && task.planIn == TaskDates.SERVICE

    /** What Planner can change of a planning or deadline: day and time, a day, or nothing. */
    enum class Access {
        ALL, DAY, NONE;

        /** A drag may move it to another day (also back to Taken). */
        val canMove get() = this != NONE

        /** It may get a time: a slot or meeting takes it (Windows: canTime). */
        val takesTime get() = this == ALL
    }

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
     * - ClickUp's start or due date as the planning: everything (a day or a moment).
     * - No planning (the source's choice): nothing.
     * - Google Tasks' date as the planning: a repeating task nothing (the Tasks API can't change
     *   it); a time only where Google Tasks times can write it, else the day.
     * - Google's own deadline as the planning: as [deadlineAccess], the day through Google Tasks times.
     */
    fun planAccess(task: Task?, connected: Boolean = false, index: GttIndex? = null): Access = when {
        task == null || task.planIn == TaskDates.NONE -> Access.NONE
        task.kind == SourceKind.NOTION && task.planIn == TaskDates.NOTION && task.planProp == null -> Access.NONE
        task.kind != SourceKind.GTASKS || task.planIn != TaskDates.SERVICE -> Access.ALL
        task.gOnly || task.gRecurring -> Access.NONE
        task.planField == TaskDates.DEADLINE_FIELD -> if (timeWritable(task, connected, index)) Access.DAY else Access.NONE
        timeWritable(task, connected, index) -> Access.ALL
        else -> Access.DAY
    }

    /**
     * What Planner can change of a task's deadline, by the same rule: a deadline kept in Planner,
     * and Notion's and ClickUp's, the day and time; Google's date as the deadline as for a planning;
     * Google's own deadline the day where Google Tasks times can write it (the Tasks API reads it
     * but ignores it on a write; Google keeps no time for it), else nothing.
     */
    fun deadlineAccess(task: Task?, connected: Boolean = false, index: GttIndex? = null): Access = when {
        task == null || task.dueIn == TaskDates.NONE -> Access.NONE
        task.kind != SourceKind.GTASKS || task.dueIn == TaskDates.PLANNER -> Access.ALL
        task.dueField == TaskDates.DATE -> if (task.gOnly || task.gRecurring) Access.NONE else if (timeWritable(task, connected, index)) Access.ALL else Access.DAY
        timeWritable(task, connected, index) -> Access.DAY
        else -> Access.NONE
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
        code == "series_changed" -> GttError.SERIES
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
            deadline = t.s("deadline"),
            email = t.s("email"),
        )
    }?.toMap().orEmpty()

    /** The state for the server's answer to `GET tasks`. */
    fun stateOf(o: JsonObject): GttState {
        if (o.b("connected") != true) return GttState()
        val listed = (o["accounts"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? JsonObject }
        // An answer from before 2026-12-06 names one account, `email`.
        val all = listed ?: listOfNotNull(o.s("email")?.let { kotlinx.serialization.json.buildJsonObject { put("email", JsonPrimitive(it)) } })
        val live = all.filter { it.b("expired") != true }.mapNotNull { a ->
            a.s("email")?.let { GttAccount(it, a.s("error")?.let { code -> errorKey(code, 0) }, a.s("google")) }
        }
        val gone = all.filter { it.b("expired") == true }.mapNotNull { it.s("email") }
        return GttState(connected = true, email = o.s("email"), tasks = parseTasks(o.o("tasks")), accounts = live, expiredEmails = gone)
    }

    private fun same(a: String?, b: String?) = !a.isNullOrEmpty() && !b.isNullOrEmpty() && a.equals(b, ignoreCase = true)

    /**
     * The state after an answer on top of [prev]: accounts whose sign-in Google stopped accepting
     * stay in `expiredEmails` until they are connected again. The same rules as Windows' nextTimesState.
     */
    fun next(prev: GttState?, answer: GttState): GttState {
        val live = answer.accounts.map { it.email }
        val expired = (prev?.expiredEmails.orEmpty() + answer.expiredEmails).distinct().filter { e -> live.none { same(it, e) } }
        return answer.copy(expiredEmails = expired)
    }

    /** The state after a 410: Google accepts none of the sign-ins any more ([gone]: the ones the server named). */
    fun allExpired(prev: GttState?, gone: List<String>?): GttState {
        val names = gone ?: prev?.accounts?.map { it.email }.orEmpty()
        return GttState(expired = true, expiredEmails = (prev?.expiredEmails.orEmpty() + names).distinct())
    }

    /**
     * What one Google account's page shows: connected, its sign-in no longer accepted, the last error,
     * and the counts of its tasks. [others]: every Google account's address, given for the main
     * account, whose page also shows a connection that matches none of them (one made before
     * connections were per account). The same rules as Windows' accountTimes.
     */
    fun accountView(state: GttState?, email: String, others: List<String>? = null): GttAccountView {
        val hit = state?.takeIf { it.connected }?.accounts?.firstOrNull { a -> same(a.email, email) || (others != null && others.none { same(it, a.email) }) }
        val tasks = if (hit == null) emptyMap() else state.tasks.filterValues { it.email == null || same(it.email, hit.email) }
        val expired = hit == null && state?.expiredEmails.orEmpty().any { same(it, email) }
        val error = hit?.error ?: state?.error.takeIf { hit == null }
        val detail = if (hit != null) hit.errorDetail else state?.errorDetail
        return GttAccountView(hit != null, hit?.email ?: email, expired, error, detail.takeIf { error != null }, counts(tasks))
    }

    /**
     * The address under which Google Tasks times can write to the lists of the Google account [acct],
     * or null: decides whether a new task there can get a deadline and a time (Wim, 2026-12-28).
     * [labels]: every Google account and its address. The same rule as Windows' timesEmailOf.
     */
    fun emailOf(state: GttState?, labels: Map<String, String?>, acct: String): String? {
        if (acct !in labels) return null
        val main = acct == to.wim.planner.data.auth.Accounts.MAIN
        return accountView(state, labels[acct].orEmpty(), if (main) labels.values.filterNotNull() else null).takeIf { it.connected }?.email
    }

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

    /**
     * Google's entry for a Google Tasks task, or null: by id (either form), else, for an occurrence
     * of a repeating task, by title and [day] (the task's Google date), only in the task's own list:
     * Google Tasks times hold one Google account, and another account's list can have a task with
     * the same title and day (2026-12-06: a work list showed the personal list's "Afval").
     */
    fun googleEntry(index: GttIndex?, task: Task, day: String?): GttEntry? {
        if (index == null || task.kind != SourceKind.GTASKS) return null
        index.byId[task.rawId]?.let { return it }
        val t = day?.let { index.byTitleDay[titleDay(task.title, it)] } ?: return null
        return t.takeIf { sameList(it, task.listId) }
    }

    /** Whether Google's entry is in the Tasks API list [listId] (an entry or task without one: unknown, so yes). */
    private fun sameList(t: GttEntry, listId: String?) = t.list == null || listId == null || t.list == listId

    /**
     * A Google Tasks task with what only Google's sync service knows: the time of its date, while
     * the days agree, on the planning (shown without an end, the block an hour long) or the
     * deadline, whichever uses Google's date ([TaskDates]), and Google's own deadline (a day;
     * Google keeps no time for it) where that is the deadline or the planning.
     * [Task.gRecurring]: the task repeats, so its date and time are read-only in Planner.
     * The same rules as Windows' withGoogleTime.
     */
    fun withGoogleTime(task: Task, index: GttIndex?, zone: ZoneId): Task {
        if (task.kind != SourceKind.GTASKS) return task
        val day = task.serviceDate
        val entry = googleEntry(index, task, day) ?: return task
        var out = task.copy(gRecurring = entry.recurring)
        if (ownDeadline(task)) out = TaskDates.dueOn(out, entry.deadline ?: task.gDeadline)
        if (task.planField == TaskDates.DEADLINE_FIELD) out = out.copy(ps = entry.deadline ?: task.gDeadline, pe = null)
        if (day == null || entry.date != day || entry.time == null || entry.at == null) return out
        val at = entry.at * 1000
        val start = Dates.offsetIso(at, zone)
        out = out.copy(gTime = entry.time)
        if (planOnDate(task)) out = out.copy(ps = start, pe = Dates.offsetIso(at + 60 * Dates.MINUTE, zone))
        return if (task.dueField == TaskDates.DATE) TaskDates.dueOn(out, start) else out
    }

    /** Whether Google's date is [task]'s planning; a task from an older cache has no fields yet, and there it was. */
    private fun planOnDate(task: Task) = task.planField == TaskDates.DATE || task.dueWhere == null

    /** Whether Google's own deadline is [task]'s deadline, as it was in an older cache. */
    private fun ownDeadline(task: Task) = task.dueField == TaskDates.DEADLINE_FIELD || task.dueWhere == null

    /**
     * A loaded Google Tasks task applied again with a newer [index] (or none): first back to what
     * Google's API gives, then Google's time.
     */
    fun reapply(task: Task, index: GttIndex?, zone: ZoneId): Task {
        if (task.kind != SourceKind.GTASKS) return task
        var base = task.copy(gRecurring = false, gTime = null)
        if (planOnDate(task)) base = base.copy(ps = task.serviceDate, pe = null) else if (task.planField == TaskDates.DEADLINE_FIELD) base = base.copy(ps = task.gDeadline, pe = null)
        if (ownDeadline(task)) base = TaskDates.dueOn(base, task.gDeadline) else if (task.dueField == TaskDates.DATE) base = TaskDates.dueOn(base, task.serviceDate)
        return withGoogleTime(base, index, zone)
    }

    /** The day and time (`HH:MM`, null for a whole day) to write for a planning or deadline [value]. */
    fun dayAndTime(value: String, zone: ZoneId): Pair<String, String?>? {
        if (Dates.isDateOnly(value)) return Dates.parseDay(value)?.let { it.toString() to null }
        val ms = Dates.parse(value, zone) ?: return null
        val m = Dates.minuteOfDay(ms, zone)
        return Dates.dayOf(ms, zone).toString() to "%02d:%02d".format(java.util.Locale.ROOT, m / 60, m % 60)
    }

    /** [state] after Google took [day] and [time] for [task]: the old time doesn't come back on the next match. */
    fun written(state: GttState, task: Task, day: String, time: String?, at: Long?): GttState {
        val entry = index(state.tasks).byId[task.rawId] ?: return state
        val updated = entry.copy(date = day, time = time, at = at?.let { it / 1000 })
        return state.copy(tasks = state.tasks + (entry.id to updated))
    }

    /** [state] after Google took [day] (null: removed) as [task]'s deadline. */
    fun deadlineWritten(state: GttState, task: Task, day: String?): GttState {
        val entry = index(state.tasks).byId[task.rawId] ?: return state
        return state.copy(tasks = state.tasks + (entry.id to entry.copy(deadline = day)))
    }

    /**
     * The tasks of one Google Tasks list that only Google's sync service shows: the Tasks API leaves
     * most repeating tasks out. [list] is what the Tasks API gave for the list, [listId] its Tasks API
     * id. Only Google's entries of that list count: Google Tasks times hold one Google account, and a
     * source of another account (or list) must never get its tasks (2026-12-06: the work project
     * showed the personal account's repeating tasks). Google's list ids are in the Tasks API's form;
     * should they not match, the list holding the source's own tasks (matched by id, same account).
     * Per repeating series the first open occurrence comes back (as the Google Tasks app shows it),
     * unless the API already gave one of the series. Never a task without a series: the Tasks API
     * gives every single task, so one it leaves out was deleted. Shaped as the Tasks API's answer, with `gOnly`: the Tasks API can't change
     * these; the Planner server can tick them off. The same rules as Windows' googleOnlyTasks.
     */
    fun googleOnlyTasks(list: List<Task>, times: Map<String, GttEntry>?, listId: String?): List<JsonObject> {
        val open = times.orEmpty().filter { (_, t) -> !t.done && t.date != null }
        if (open.isEmpty()) return emptyList()
        val byId = HashMap<String, GttEntry>()
        for ((id, t) in open) {
            byId[id] = t
            t.raw?.let { byId[it] = t }
        }
        val seen = list.map { titleDay(it.title, it.serviceDate.orEmpty()) }.toSet()
        val matched = list.mapNotNull { byId[it.rawId] }
        val matchedIds = matched.map { it.id }.toSet()
        val lists: Set<String?> =
            if (listId != null && open.values.any { it.list == listId }) setOf(listId) else matched.mapNotNull { it.list }.toSet()
        if (lists.isEmpty()) return emptyList()
        val shown = matched.mapNotNull { it.series }.toMutableSet()
        val first = LinkedHashMap<String, GttEntry>()
        for ((id, t) in open) {
            if (t.list !in lists) continue
            val date = t.date ?: continue
            if (id in matchedIds || titleDay(t.title.orEmpty(), date) in seen) {
                t.series?.let { shown += it }
                continue
            }
            // Only an occurrence of a repeating task: a single task the Tasks API doesn't give is gone
            // (deleted; Wim 2026-12-05: it came back after a delete). The Tasks API decides what exists.
            val group = t.series ?: continue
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

    /** [tasks] with the task [rawId] (the Tasks API's id, or the sync service's) done: deleted or ticked off in Planner; [done] false: opened again. */
    fun withDone(tasks: Map<String, GttEntry>, rawId: String, done: Boolean = true): Map<String, GttEntry> {
        if (tasks.values.none { (it.id == rawId || it.raw == rawId) && it.done != done }) return tasks
        return tasks.mapValues { (_, t) -> if (t.id == rawId || t.raw == rawId) t.copy(done = done) else t }
    }

    /**
     * The open tasks of the Tasks API that Google's times ([index]) don't know: made in Google after those
     * were read. Shown as they are, one would stand there without its time first (2026-12-27).
     */
    fun withoutTimes(list: List<Task>, index: GttIndex?): List<String> =
        if (index == null) emptyList() else list.filter { !it.done && it.serviceDate != null && googleEntry(index, it, it.serviceDate) == null }.map { it.rawId }

    /** How often Google's times are read again for the same task they don't know (another account's never will be). */
    const val ASK_TIMES = 3

    /** Whether to read the times again for the tasks [ids]; [asked] (id to count) remembers for which it was done. */
    fun askAgain(ids: List<String>, asked: MutableMap<String, Int>): Boolean {
        val now = ids.filter { (asked[it] ?: 0) < ASK_TIMES }
        for (id in now) asked[id] = (asked[id] ?: 0) + 1
        return now.isNotEmpty()
    }

    fun counts(tasks: Map<String, GttEntry>): GttCounts {
        val open = tasks.values.filter { !it.done }
        return GttCounts(open.size, open.count { it.time != null }, open.count { it.recurring })
    }
}
