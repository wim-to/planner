package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A Toggl Track project of a workspace (for the project and client scopes and the entry's label). */
@Serializable
data class TogglProject(val id: Long, val name: String, val clientId: Long? = null, val active: Boolean = true, val billable: Boolean = false)

/** What a new Toggl timer is started with: the Toggl project (null: none), its task and billable (null: Toggl's default). */
data class TogglChoice(val projectId: Long?, val taskId: Long? = null, val billable: Boolean? = null)

/** An active task of a Toggl project (a paid Toggl feature). */
data class TogglTask(val id: Long, val name: String)

/** A Toggl client, for the "Klant" choice in Settings. */
data class TogglClientRef(val id: Long, val name: String)

data class TogglWorkspace(val id: Long, val name: String)

/** `GET me`: the id is the server's account key, the e-mail the label of the connection in Settings. */
data class TogglMe(val email: String, val defaultWorkspaceId: Long?, val id: Long? = null)

/** The projects of one workspace as loaded at [at] (epoch ms); kept for [Toggl.PROJECTS_MAX_AGE_MS]. */
@Serializable
data class TogglProjectsCache(val at: Long, val projects: List<TogglProject>)

/**
 * One of my time entries as Toggl returns it (`me/time_entries`), before it is matched with a
 * Planner project. [end] is null while it runs (Toggl: negative duration). [acct] is the Toggl
 * account it was read with.
 */
@Serializable
data class TogglRawEntry(
    val id: Long,
    val workspaceId: Long,
    val projectId: Long?,
    val description: String,
    val start: Long,
    val end: Long?,
    val running: Boolean,
    val acct: String = "0",
    val tags: List<String> = emptyList(),
    /** Null when Toggl does not say. */
    val billable: Boolean? = null,
    /** The Toggl task of the entry (null: none). */
    val taskId: Long? = null,
)

/**
 * What the Toggl entry screen saves: [stop] is ignored for a running entry. The task only goes
 * with a project; [billable] null leaves Toggl's value alone.
 */
data class TogglEdit(val description: String, val projectId: Long?, val start: Long, val stop: Long?, val taskId: Long? = null, val billable: Boolean? = null)

/**
 * Toggl Track (spec "Toggl Track"): turning Toggl's entries into Planner's time entries, the body
 * of an edit and the rules for how often Toggl is asked. Plain, so it is unit tested.
 */
object Toggl {
    const val TIMER_URL = "https://track.toggl.com/timer"

    /** The projects list of a workspace is kept this long. */
    const val PROJECTS_MAX_AGE_MS = 6 * 60 * 60_000L

    /** The projects of the page size Toggl is asked for, and how many pages at most. */
    const val PAGE_SIZE = 200
    const val MAX_PAGES = 10

    fun entryId(togglId: Long) = "toggl:$togglId"

    /**
     * An entry as the `me/time_entries` answer (or an edit's answer) has it; null when it has no
     * usable id or start, or was deleted in Toggl (`server_deleted_at`).
     */
    fun parseEntry(o: JsonObject, acct: String = "0"): TogglRawEntry? {
        val id = o.l("id") ?: return null
        if (!o.s("server_deleted_at").isNullOrBlank()) return null
        val start = Dates.parse(o.s("start"), java.time.ZoneOffset.UTC) ?: return null
        val duration = o.l("duration") ?: 0
        val running = duration < 0
        val stop = if (running) null else Dates.parse(o.s("stop"), java.time.ZoneOffset.UTC) ?: (start + duration * 1000)
        return TogglRawEntry(
            id = id,
            workspaceId = o.l("workspace_id") ?: o.l("wid") ?: return null,
            projectId = (o.l("project_id") ?: o.l("pid"))?.takeIf { it > 0 },
            description = o.s("description").orEmpty(),
            start = start,
            end = stop?.coerceAtLeast(start),
            running = running,
            acct = acct,
            tags = o.a("tags").mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content },
            billable = o.b("billable"),
            taskId = o.l("task_id")?.takeIf { it > 0 },
        )
    }

    /**
     * The body of `POST workspaces/{wid}/time_entries` that starts a timer at [start]: a running
     * entry (duration -1, no stop), as Windows' togglStartBody.
     */
    fun startBody(workspaceId: Long, description: String, projectId: Long?, start: Long, taskId: Long? = null, billable: Boolean? = null, stop: Long? = null, tags: List<String> = emptyList()): JsonObject {
        val from = start / 1000 * 1000
        // With a [stop]: time that already ended (the new-timer form with an end), not a running timer.
        val to = stop?.let { (it / 1000 * 1000).coerceAtLeast(from) }
        return jsonOf(
            "created_with" to "Planner",
            "workspace_id" to workspaceId,
            "description" to description.trim(),
            "project_id" to projectId?.takeIf { it > 0 },
            "task_id" to taskIdFor(projectId, taskId),
            *billablePair(billable),
            *(if (tags.isEmpty()) emptyArray<Pair<String, Any?>>() else arrayOf<Pair<String, Any?>>("tags" to tags)),
            "start" to iso(from),
            *(if (to == null) emptyArray<Pair<String, Any?>>() else arrayOf<Pair<String, Any?>>("stop" to iso(to))),
            "duration" to if (to == null) -1L else (to - from) / 1000,
        )
    }

    /** Whether [raw], from Toggl's own list, is what a try to make [body] made: the same text, project, start and (when it has one) end. */
    fun isMadeFrom(body: JsonObject, raw: TogglRawEntry): Boolean {
        fun at(key: String) = body.s(key)?.let { java.time.Instant.parse(it).epochSecond }
        return raw.workspaceId == body.s("workspace_id")?.toLongOrNull() && raw.description == body.s("description").orEmpty() &&
            (raw.projectId ?: 0L) == (body.s("project_id")?.toLongOrNull() ?: 0L) && raw.start / 1000 == at("start") && raw.end?.let { it / 1000 } == at("stop")
    }

    /** A task only belongs to a project: null without one. */
    private fun taskIdFor(projectId: Long?, taskId: Long?): Long? = taskId?.takeIf { it > 0 && projectId != null && projectId > 0 }

    /** `billable` is only sent when it was chosen. */
    private fun billablePair(billable: Boolean?): Array<Pair<String, Any?>> = if (billable == null) emptyArray() else arrayOf("billable" to billable)

    /**
     * The Toggl projects a timer of a Planner project can use, by name: the chosen project
     * (project scope), the client's active projects (client scope) or every active project of the
     * workspace.
     */
    fun scopeProjects(cfg: TogglConfig?, workspaceProjects: List<TogglProject>): List<TogglProject> {
        if (cfg == null) return emptyList()
        val active = workspaceProjects.filter { it.active }
        val list = when (cfg.scope) {
            TogglConfig.PROJECT -> active.filter { it.id == cfg.id }
            TogglConfig.CLIENT -> active.filter { it.clientId != null && it.clientId == cfg.id }
            else -> active
        }
        return list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    fun parseTask(o: JsonObject): TogglTask? {
        if (o.b("active") == false) return null
        return TogglTask(o.l("id") ?: return null, o.s("name").orEmpty())
    }

    /**
     * The Toggl project a new timer of a Planner project gets: the chosen Toggl project (project
     * scope), the first active project of the client by name (client scope), or none (workspace).
     */
    fun startProjectId(cfg: TogglConfig?, workspaceProjects: List<TogglProject>): Long? = when (cfg?.scope) {
        TogglConfig.PROJECT -> cfg.id
        TogglConfig.CLIENT -> workspaceProjects.filter { it.clientId != null && it.clientId == cfg.id && it.active }.minWithOrNull(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })?.id
        else -> null
    }

    /**
     * Billable for a new timer: the choice when there is one, else the Toggl project's own "billable
     * by default" (Toggl's API itself defaults to false), else null (Toggl's default).
     */
    fun startBillable(billable: Boolean?, projectId: Long?, workspaceProjects: List<TogglProject>): Boolean? =
        billable ?: projectId?.let { id -> workspaceProjects.firstOrNull { it.id == id }?.billable }

    /**
     * [list] after [started] began: Toggl stops the account's other running timer, so that one is
     * shown as stopped at the new start, or [now] when the started one goes on from before it began (a
     * stop undone); the new entry is added or replaces its old copy.
     */
    fun afterStart(list: List<TogglRawEntry>, started: TogglRawEntry, now: Long = System.currentTimeMillis()): List<TogglRawEntry> {
        // Saved time that already ended stops nothing.
        if (!started.running) return list.filter { it.id != started.id } + started
        val others = list.filter { it.id != started.id }.map { if (it.running && it.acct == started.acct) it.copy(running = false, end = stoppedAt(it.start, started.start, now)) else it }
        return others + started
    }

    private fun stoppedAt(start: Long, started: Long, now: Long): Long = if (started > start) started else maxOf(start, now)

    /**
     * The body of `PUT workspaces/{wid}/time_entries/{id}`: times in UTC ISO (whole seconds),
     * `duration` in seconds = stop - start. A running entry's stop and duration are left out: it may
     * have been stopped elsewhere since it was loaded, and naming them would open it again. With [was]
     * (the entry the form was filled from) only what differs from it is sent: the rest may have
     * changed in Toggl since. Empty when nothing changed. Web: togglChanges.
     */
    fun editBody(edit: TogglEdit, running: Boolean, was: TogglEdit? = null): JsonObject {
        val body = fullBody(edit, running)
        if (was == null) return body
        val old = fullBody(was, running)
        val changed = EDIT_GROUPS.filter { keys -> keys.any { it in body && body[it] != old[it] } }.flatten()
        return JsonObject(body.filterKeys { it in changed })
    }

    /** What is sent together: a task belongs to its project, and an end needs its start and duration. */
    private val EDIT_GROUPS = listOf(listOf("description"), listOf("project_id", "task_id"), listOf("billable"), listOf("start", "stop", "duration"))

    private fun fullBody(edit: TogglEdit, running: Boolean): JsonObject {
        val start = edit.start / 1000 * 1000
        val stop = if (running) null else edit.stop?.let { it / 1000 * 1000 }?.coerceAtLeast(start)
        return jsonOf(
            "description" to edit.description.trim(),
            "project_id" to edit.projectId?.takeIf { it > 0 },
            "task_id" to taskIdFor(edit.projectId, edit.taskId),
            *billablePair(edit.billable),
            "start" to iso(start),
            *if (stop == null) emptyArray() else arrayOf("stop" to iso(stop), "duration" to (stop - start) / 1000),
        )
    }

    /** Whether an edit can be saved: a stopped entry needs an end after its start. */
    fun validEdit(edit: TogglEdit, running: Boolean): Boolean = running || (edit.stop != null && edit.stop > edit.start)

    private fun iso(ms: Long): String = java.time.Instant.ofEpochMilli(ms).toString()

    /** [list] with the entry [updated] in place of the one with its id (an edit's answer); unchanged when it isn't there. */
    fun replace(list: List<TogglRawEntry>, updated: TogglRawEntry): List<TogglRawEntry> =
        list.map { if (it.id == updated.id) updated else it }

    fun remove(list: List<TogglRawEntry>, id: Long): List<TogglRawEntry> = list.filter { it.id != id }

    /**
     * The timer the timer bar shows: Planner's own running timer, else a running Toggl timer among
     * the Tijd tab's [entries]. "+" sits above the bar whenever this is not null.
     */
    fun barTimer(running: TimeEntry?, entries: List<TimeEntry>): TimeEntry? =
        running ?: entries.firstOrNull { it.running && togglId(it.id) != null }

    /** The Toggl id of a shown entry ([entryId]), or null for another kind of entry. */
    fun togglId(entryId: String): Long? = entryId.removePrefix("toggl:").takeIf { entryId.startsWith("toggl:") }?.toLongOrNull()

    fun parseProject(o: JsonObject): TogglProject? {
        val id = o.l("id") ?: return null
        return TogglProject(id, o.s("name").orEmpty(), (o.l("client_id") ?: o.l("cid"))?.takeIf { it > 0 }, o.b("active") != false, o.b("billable") == true)
    }

    fun parseWorkspace(o: JsonObject): TogglWorkspace? = o.l("id")?.let { TogglWorkspace(it, o.s("name").orEmpty()) }

    /** A client for the "Klant" choice; null for an archived one, which Toggl no longer offers either. */
    fun parseClient(o: JsonObject): TogglClientRef? =
        if (o.b("archived") == true) null else o.l("id")?.let { TogglClientRef(it, o.s("name").orEmpty()) }

    /** The projects that track time in Toggl, in the order of the settings (the first match wins). */
    fun configs(projects: List<Project>): List<Pair<Project, TogglConfig>> = projects.mapNotNull { p -> p.toggl?.let { p to it } }

    /** The workspaces whose project lists the configured projects need. */
    fun workspaces(projects: List<Project>): List<Long> = configs(projects).map { it.second.workspaceId }.distinct()

    /** The Toggl accounts the projects use (missing `acct` = "0"), each asked once for its entries. */
    fun accounts(projects: List<Project>): List<String> = configs(projects).map { it.second.acct ?: "0" }.distinct()

    /** The account that reads the projects list of [workspace]: the first project's that uses it. */
    fun accountOf(projects: List<Project>, workspace: Long): String =
        configs(projects).firstOrNull { it.second.workspaceId == workspace }?.second?.acct ?: "0"

    /** Workspaces whose projects list is missing or older than 6 hours. */
    fun staleWorkspaces(workspaces: List<Long>, cache: Map<Long, TogglProjectsCache>, now: Long): List<Long> =
        workspaces.filter { w -> cache[w]?.let { now - it.at >= PROJECTS_MAX_AGE_MS } != false }

    /**
     * Whether [entry] belongs to the Planner project with [cfg]: it was read with the project's Toggl
     * account, it is in the workspace and, for a client, its Toggl project belongs to that client;
     * for a project, it is on that project.
     */
    fun matches(cfg: TogglConfig, entry: TogglRawEntry, projectsOfWorkspace: Map<Long, TogglProject>): Boolean {
        if (entry.workspaceId != cfg.workspaceId || entry.acct != (cfg.acct ?: "0")) return false
        return when (cfg.scope) {
            TogglConfig.WORKSPACE -> true
            TogglConfig.CLIENT -> entry.projectId?.let { projectsOfWorkspace[it]?.clientId } == cfg.id && cfg.id != null
            TogglConfig.PROJECT -> entry.projectId != null && entry.projectId == cfg.id
            else -> false
        }
    }

    /**
     * Planner's Toggl time entries: each of [raw] goes to the first Planner project it matches
     * (an entry that matches several shows once), the others are dropped. [catalog] holds the
     * projects of each workspace.
     */
    fun entries(raw: List<TogglRawEntry>, projects: List<Project>, catalog: Map<Long, List<TogglProject>>): List<TimeEntry> {
        val configs = configs(projects)
        if (configs.isEmpty()) return emptyList()
        val byWorkspace = catalog.mapValues { (_, list) -> list.associateBy { it.id } }
        return raw.mapNotNull { e ->
            val ws = byWorkspace[e.workspaceId].orEmpty()
            val owner = configs.firstOrNull { (_, cfg) -> matches(cfg, e, ws) }?.first ?: return@mapNotNull null
            TimeEntry(
                id = entryId(e.id),
                projectId = owner.id,
                description = e.description,
                start = e.start,
                end = if (e.running) null else e.end,
                running = e.running,
                readOnly = true,
                togglProjectName = e.projectId?.let { ws[it]?.name },
                togglProjectId = e.projectId,
                togglTaskId = e.taskId,
                togglWorkspaceId = e.workspaceId,
                togglAcct = e.acct,
                tags = e.tags,
                billable = e.billable,
            )
        }.sortedBy { it.start }
    }

    /**
     * The shown entry of a timer just started for [project]: as the matching gives it, else (its
     * Toggl project does not match the scope) under [project] all the same until the next load.
     */
    fun shown(raw: TogglRawEntry, project: Project, projects: List<Project>, catalog: Map<Long, List<TogglProject>>): TimeEntry =
        entries(listOf(raw), projects, catalog).firstOrNull()
            ?: entries(listOf(raw), listOf(project.copy(toggl = project.toggl?.copy(scope = TogglConfig.WORKSPACE, id = null))), catalog).firstOrNull()
            ?: TimeEntry(entryId(raw.id), project.id, raw.description, raw.start, raw.end, raw.running, readOnly = true, togglProjectId = raw.projectId, togglTaskId = raw.taskId, togglWorkspaceId = raw.workspaceId, togglAcct = raw.acct)

    /**
     * A shown list (the Tijd tab's) after [started] began: the other running entries of its Toggl
     * account are shown as stopped at its start, and it is added or replaces its old copy.
     */
    fun shownAfterStart(list: List<TimeEntry>, started: TimeEntry, now: Long = System.currentTimeMillis()): List<TimeEntry> =
        list.filter { it.id != started.id }.map {
            if (started.running && it.running && togglId(it.id) != null && it.togglAcct == started.togglAcct) it.copy(running = false, end = stoppedAt(it.start, started.start, now)) else it
        } + started

    /** The catalog the matching needs, from what is cached. */
    fun catalog(cache: Map<Long, TogglProjectsCache>): Map<Long, List<TogglProject>> = cache.mapValues { it.value.projects }
}

/**
 * How often Toggl is asked (spec: the free plan allows about 30 calls an hour). The same range is
 * loaded at most once every 5 minutes; a range not loaded yet, a manual refresh or a changed setup
 * load at once, but never twice within 60 seconds.
 */
object TogglThrottle {
    const val SAME_RANGE_MS = 5 * 60_000L
    const val MIN_GAP_MS = 60_000L

    /** [lastAt] is when Toggl was last asked (0 = never), [lastFrom]/[lastTo] the range it was asked for. */
    fun mayLoad(lastAt: Long, now: Long): Boolean = lastAt <= 0 || now - lastAt >= MIN_GAP_MS

    fun shouldLoad(lastAt: Long, lastFrom: Long, lastTo: Long, from: Long, to: Long, now: Long, manual: Boolean): Boolean {
        if (!mayLoad(lastAt, now)) return false
        if (lastAt <= 0 || manual || lastFrom != from || lastTo != to) return true
        return now - lastAt >= SAME_RANGE_MS
    }
}
