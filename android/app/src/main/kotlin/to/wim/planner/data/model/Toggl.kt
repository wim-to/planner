package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A Toggl Track project of a workspace (for the project and client scopes and the entry's label). */
@Serializable
data class TogglProject(val id: Long, val name: String, val clientId: Long? = null)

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
)

/** What the Toggl entry screen saves: [stop] is ignored for a running entry. */
data class TogglEdit(val description: String, val projectId: Long?, val start: Long, val stop: Long?)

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

    /** An entry as the `me/time_entries` answer (or an edit's answer) has it; null when it has no usable id or start. */
    fun parseEntry(o: JsonObject, acct: String = "0"): TogglRawEntry? {
        val id = o.l("id") ?: return null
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
        )
    }

    /**
     * The body of `PUT workspaces/{wid}/time_entries/{id}`: times in UTC ISO (whole seconds),
     * `duration` in seconds = stop - start. A running entry keeps `stop: null` (and Toggl's
     * running duration, -1): only its description, project and start change.
     */
    fun editBody(edit: TogglEdit, running: Boolean): JsonObject {
        val start = edit.start / 1000 * 1000
        val stop = if (running) null else edit.stop?.let { it / 1000 * 1000 }?.coerceAtLeast(start)
        return jsonOf(
            "description" to edit.description.trim(),
            "project_id" to edit.projectId?.takeIf { it > 0 },
            "start" to iso(start),
            "stop" to stop?.let(::iso),
            "duration" to if (stop == null) -1L else (stop - start) / 1000,
        )
    }

    /** Whether an edit can be saved: a stopped entry needs an end after its start. */
    fun validEdit(edit: TogglEdit, running: Boolean): Boolean = running || (edit.stop != null && edit.stop > edit.start)

    private fun iso(ms: Long): String = java.time.Instant.ofEpochMilli(ms).toString()

    /** [list] with the entry [updated] in place of the one with its id (an edit's answer); unchanged when it isn't there. */
    fun replace(list: List<TogglRawEntry>, updated: TogglRawEntry): List<TogglRawEntry> =
        list.map { if (it.id == updated.id) updated else it }

    fun remove(list: List<TogglRawEntry>, id: Long): List<TogglRawEntry> = list.filter { it.id != id }

    /** The Toggl id of a shown entry ([entryId]), or null for another kind of entry. */
    fun togglId(entryId: String): Long? = entryId.removePrefix("toggl:").takeIf { entryId.startsWith("toggl:") }?.toLongOrNull()

    fun parseProject(o: JsonObject): TogglProject? {
        val id = o.l("id") ?: return null
        return TogglProject(id, o.s("name").orEmpty(), (o.l("client_id") ?: o.l("cid"))?.takeIf { it > 0 })
    }

    fun parseWorkspace(o: JsonObject): TogglWorkspace? = o.l("id")?.let { TogglWorkspace(it, o.s("name").orEmpty()) }

    fun parseClient(o: JsonObject): TogglClientRef? = o.l("id")?.let { TogglClientRef(it, o.s("name").orEmpty()) }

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
                togglWorkspaceId = e.workspaceId,
                togglAcct = e.acct,
            )
        }.sortedBy { it.start }
    }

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
