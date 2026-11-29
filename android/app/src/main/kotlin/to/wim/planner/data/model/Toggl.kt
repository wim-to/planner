package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A Toggl Track project of a workspace (for the project and client scopes and the entry's label). */
@Serializable
data class TogglProject(val id: Long, val name: String, val clientId: Long? = null)

/** A Toggl client, for the "Klant" choice in Settings. */
data class TogglClientRef(val id: Long, val name: String)

data class TogglWorkspace(val id: Long, val name: String)

/** `GET me`: the e-mail is the label of the connection in Settings. */
data class TogglMe(val email: String, val defaultWorkspaceId: Long?)

/** The projects of one workspace as loaded at [at] (epoch ms); kept for [Toggl.PROJECTS_MAX_AGE_MS]. */
@Serializable
data class TogglProjectsCache(val at: Long, val projects: List<TogglProject>)

/**
 * One of my time entries as Toggl returns it (`me/time_entries`), before it is matched with a
 * Planner project. [end] is null while it runs (Toggl: negative duration).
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
)

/**
 * Toggl Track (spec "Toggl Track", read only): turning Toggl's entries into Planner's time
 * entries and the rules for how often Toggl is asked. Plain, so it is unit tested.
 */
object Toggl {
    const val TIMER_URL = "https://track.toggl.com/timer"

    /** The projects list of a workspace is kept this long. */
    const val PROJECTS_MAX_AGE_MS = 6 * 60 * 60_000L

    /** The projects of the page size Toggl is asked for, and how many pages at most. */
    const val PAGE_SIZE = 200
    const val MAX_PAGES = 10

    fun entryId(togglId: Long) = "toggl:$togglId"

    /** An entry as the `me/time_entries` answer has it; null when it has no usable id or start. */
    fun parseEntry(o: JsonObject): TogglRawEntry? {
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
        )
    }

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

    /** Workspaces whose projects list is missing or older than 6 hours. */
    fun staleWorkspaces(workspaces: List<Long>, cache: Map<Long, TogglProjectsCache>, now: Long): List<Long> =
        workspaces.filter { w -> cache[w]?.let { now - it.at >= PROJECTS_MAX_AGE_MS } != false }

    /**
     * Whether [entry] belongs to the Planner project with [cfg]: it is in the workspace and, for a
     * client, its Toggl project belongs to that client; for a project, it is on that project.
     */
    fun matches(cfg: TogglConfig, entry: TogglRawEntry, projectsOfWorkspace: Map<Long, TogglProject>): Boolean {
        if (entry.workspaceId != cfg.workspaceId) return false
        return when (cfg.scope) {
            TogglConfig.WORKSPACE -> true
            TogglConfig.CLIENT -> entry.projectId?.let { projectsOfWorkspace[it]?.clientId } == cfg.id && cfg.id != null
            TogglConfig.PROJECT -> entry.projectId != null && entry.projectId == cfg.id
            else -> false
        }
    }

    /**
     * Planner's read-only time entries: each of [raw] goes to the first Planner project it matches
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
