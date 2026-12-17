package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * One pair of Notion databases a project's routines come from (Wim, 2026-12-16: routines per
 * project, several per project, as task sources): the routines and their log. [cats]: only the
 * routines in these categories ("" = no category); null: all of them (those no other source of the
 * same databases claims by category). Synced as `projects[].routineSources`.
 */
data class RoutineSource(
    val acct: String = "0",
    val db: String? = null,
    val log: String? = null,
    val dbTitle: String = "",
    val logTitle: String = "",
    val cats: List<String>? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    val ready: Boolean get() = !db.isNullOrBlank() && !log.isNullOrBlank()

    /** The two databases as one key ("<db>|<log>"): sources with the same key are loaded once. */
    val key: String get() = "$db|$log"

    /** The databases as the routine store reads and writes them. */
    fun conf(): RoutinesConf = RoutinesConf(acct, db, log, dbTitle, logTitle)
}

/** A project's routine source, with its project. */
data class ProjectRoutines(val project: Project, val source: RoutineSource)

object RoutineSources {
    /** Stands in for the project of routines while there are no projects (id ""). */
    val NO_PROJECT = Project("", "", "")

    /**
     * Every routine source in project order. Projects that never had their own ([Project.routineSources]
     * null on every project) use the one shared pair of `routines` as before (2026-12-15): a project
     * holding categories gets that pair for those categories, and the first project the rest.
     * The routines' `projectId` of a source under [NO_PROJECT] is "": no project.
     */
    fun of(settings: PlannerSettings): List<ProjectRoutines> {
        if (settings.projects.any { it.routineSources != null }) {
            return settings.projects.flatMap { p -> p.routineSources.orEmpty().map { ProjectRoutines(p, it) } }
        }
        val c = settings.routines?.takeIf { it.ready } ?: return emptyList()
        val shared = RoutineSource(c.acct, c.db, c.log, c.dbTitle, c.logTitle)
        // Without projects the routines still load, under no project.
        val rest = ProjectRoutines(settings.projects.firstOrNull() ?: NO_PROJECT, shared)
        // The first project takes the rest, its own categories included: one pair, not the same databases twice.
        val byCats = settings.projects.filter { !it.routineCats.isNullOrEmpty() && it.id != rest.project.id }.map { ProjectRoutines(it, shared.copy(cats = it.routineCats)) }
        return byCats + rest
    }

    /** The settings with every project's sources written out ([of]), before one of them changes. */
    fun materialize(settings: PlannerSettings): PlannerSettings {
        if (settings.projects.any { it.routineSources != null }) return settings
        val all = of(settings)
        return settings.copy(projects = settings.projects.map { p -> p.copy(routineSources = all.filter { it.project.id == p.id }.map { it.source }) })
    }

    /** Whether any project has a routine source with both databases. */
    fun any(settings: PlannerSettings): Boolean = of(settings).any { it.source.ready }

    /** The distinct pairs of databases to load, with the account each is read with. */
    fun pairs(settings: PlannerSettings): List<RoutinesConf> = of(settings).filter { it.source.ready }.distinctBy { it.source.key }.map { it.source.conf() }

    /**
     * The project of a routine in category [category] from databases [key]: the first source of those
     * databases that names the category, else the first that takes all, else the first of them
     * (categories kept from before 3.6 can't be edited any more, so a routine never vanishes for
     * them); null: no source.
     */
    fun projectOf(sources: List<ProjectRoutines>, key: String, category: String): Project? {
        val same = sources.filter { it.source.key == key }
        return (same.firstOrNull { it.source.cats?.contains(category) == true } ?: same.firstOrNull { it.source.cats == null } ?: same.firstOrNull())?.project
    }

    /**
     * Project [projectId] with one routine source more. The shared `routines` pair (what the PC, the
     * website and the server still read) follows the first source while it has none.
     */
    fun add(settings: PlannerSettings, projectId: String, source: RoutineSource): PlannerSettings {
        val s = materialize(settings)
        val next = s.copy(projects = s.projects.map { p -> if (p.id == projectId) p.copy(routineSources = p.routineSources.orEmpty() + source) else p })
        return withShared(next)
    }

    /** Project [projectId]'s source [index] changed by [fn]. */
    fun update(settings: PlannerSettings, projectId: String, index: Int, fn: (RoutineSource) -> RoutineSource): PlannerSettings {
        val s = materialize(settings)
        return s.copy(projects = s.projects.map { p -> if (p.id == projectId) p.copy(routineSources = p.routineSources.orEmpty().mapIndexed { i, r -> if (i == index) fn(r) else r }) else p })
    }

    /** Project [projectId]'s source [from] moved to place [to] (up/down arrows, Wim 2026-12-16). */
    fun move(settings: PlannerSettings, projectId: String, from: Int, to: Int): PlannerSettings {
        val s = materialize(settings)
        return s.copy(projects = s.projects.map { p -> if (p.id == projectId) p.copy(routineSources = ListReorder.move(p.routineSources.orEmpty(), from, to)) else p })
    }

    /** Project [projectId] without its source [index]; the shared pair moves to a source still there, else goes. */
    fun remove(settings: PlannerSettings, projectId: String, index: Int): PlannerSettings {
        val s = materialize(settings)
        val next = s.copy(projects = s.projects.map { p -> if (p.id == projectId) p.copy(routineSources = p.routineSources.orEmpty().filterIndexed { i, _ -> i != index }) else p })
        return withShared(next)
    }

    /** The shared `routines` pair kept on one of the sources (its category settings stay). */
    private fun withShared(s: PlannerSettings): PlannerSettings {
        val ready = s.projects.flatMap { it.routineSources.orEmpty() }.filter { it.ready }
        val cur = s.routines
        if (cur != null && ready.any { it.key == "${cur.db}|${cur.log}" }) return s
        val first = ready.firstOrNull()
        val cats = cur?.cats.orEmpty()
        return s.copy(routines = first?.let { RoutinesConf(it.acct, it.db, it.log, it.dbTitle, it.logTitle, cats) } ?: cur?.takeIf { cats.isNotEmpty() }?.copy(db = null, log = null, dbTitle = "", logTitle = ""))
    }

    fun decode(o: JsonObject?): RoutineSource? {
        if (o == null) return null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return RoutineSource(
            acct = s("acct")?.takeIf { it.isNotBlank() } ?: "0",
            db = s("db")?.takeIf { it.isNotBlank() },
            log = s("log")?.takeIf { it.isNotBlank() },
            dbTitle = s("dbTitle").orEmpty(),
            logTitle = s("logTitle").orEmpty(),
            cats = (o["cats"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim() }?.distinct(),
            raw = o,
        )
    }

    fun encode(s: RoutineSource): JsonObject {
        val m = LinkedHashMap<String, JsonElement>(s.raw)
        m["acct"] = JsonPrimitive(s.acct)
        m["db"] = s.db?.let(::JsonPrimitive) ?: JsonNull
        m["log"] = s.log?.let(::JsonPrimitive) ?: JsonNull
        m["dbTitle"] = JsonPrimitive(s.dbTitle)
        m["logTitle"] = JsonPrimitive(s.logTitle)
        if (s.cats != null) m["cats"] = JsonArray(s.cats.map(::JsonPrimitive)) else m.remove("cats")
        return JsonObject(m)
    }
}
