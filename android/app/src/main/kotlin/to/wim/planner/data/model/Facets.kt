package to.wim.planner.data.model

import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One thing a task or time entry tells about itself: a facet [id] and its [value]. */
@Serializable
data class Facet(val id: String, val value: String)

/** The values of one facet a list offers, with how many items have each. */
data class FacetChoice(val id: String, val values: List<Pair<String, Int>>)

/** A group of the Taken list by project: [project] null for tasks of a project that is gone. */
data class ProjectTasks(val projectId: String?, val project: Project?, val tasks: List<Task>)

/**
 * Filters on what Notion, ClickUp and Toggl tell about a task or a time entry (Wim, 2026-12-03),
 * on top of the project filter of Taken and Tijd; the same rules as Windows' lib/facets.js. Each
 * item gives facets; a filter is {facet id: [values]} and lets an item through when, for every
 * facet in it, the item has one of the chosen values. Kept on this device only. Facet ids: "src"
 * (the service), "status", "entryStatus" (a time entry's own status, Wim 2026-12-06), "priority", "tags", "assignee", "billable" and "prop:<property>".
 * Relation properties are no filter (Wim, 2026-12-05).
 */
object Facets {
    const val SRC = "src"
    const val STATUS = "status"

    /** A time entry's own status (Lopende, Voltooide, Gefactureerde tijdsregistratie); on Tijd [STATUS] is its task's status. */
    const val ENTRY_STATUS = "entryStatus"
    const val PRIORITY = "priority"
    const val TAGS = "tags"
    const val ASSIGNEE = "assignee"
    const val BILLABLE = "billable"
    const val PROP = "prop:"
    const val REL = "rel:"
    const val YES = "yes"
    const val NO = "no"

    /** The status value of a complete task that has no status of its own (Google Tasks); shown as "Voltooid". */
    const val DONE_VALUE = "__done"

    private val UUID = Regex("^[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}$", RegexOption.IGNORE_CASE)
    private val NOTION_TYPES = setOf("select", "multi_select", "status", "people", "checkbox")

    /** The facets of a Notion page's properties (select, multi-select, status, people, checkbox), in their order; [skip] names properties that are no filter. */
    fun notionFacets(properties: JsonObject?, skip: Collection<String> = emptySet()): List<Facet> {
        val out = mutableListOf<Facet>()
        for ((name, v) in properties.orEmpty()) {
            if (name in skip) continue
            val p = v as? JsonObject ?: continue
            val type = p.s("type") ?: continue
            if (type !in NOTION_TYPES) continue
            val id = when (type) {
                "status" -> STATUS
                else -> PROP + name
            }
            when (type) {
                "select", "status" -> p.o(type).s("name")?.takeIf { it.isNotEmpty() }?.let { out += Facet(id, it) }
                "multi_select" -> p.a("multi_select").forEach { o -> (o as? JsonObject).s("name")?.let { out += Facet(id, it) } }
                "people" -> p.a("people").forEach { u -> (u as? JsonObject).s("name")?.takeIf { it.isNotEmpty() }?.let { out += Facet(id, it) } }
                "checkbox" -> out += Facet(id, if (p.b("checkbox") == true) YES else NO)
            }
        }
        return out
    }

    /** The service of a task, as Windows names it. */
    fun src(task: Task): String = when (task.kind) {
        SourceKind.NOTION -> "notion"
        SourceKind.CLICKUP -> "clickup"
        SourceKind.GTASKS -> "gtasks"
    }

    /** The facets of a task (Notion, ClickUp or Google Tasks). */
    fun taskFacets(task: Task): List<Facet> {
        val out = mutableListOf(Facet(SRC, src(task)))
        val status = task.status?.takeIf { it.isNotEmpty() }
        if (task.kind == SourceKind.NOTION) {
            // The status the task has now: one just changed here isn't in the properties read last.
            // A database can have more than one status property: only the task's own one follows.
            val was = task.seen.o("properties")?.values?.firstNotNullOfOrNull { (it as? JsonObject).o("status").s("name") }
            val at = task.propFacets.indexOfFirst { it.id == STATUS && (was == null || it.value == was) }
            return out + task.propFacets.mapIndexed { i, f -> if (i == at && status != null) Facet(STATUS, status) else f }
        }
        if (status != null) out += Facet(STATUS, status) else if (task.done) out += Facet(STATUS, DONE_VALUE)
        task.priority?.takeIf { it.isNotEmpty() }?.let { out += Facet(PRIORITY, it) }
        task.tags.forEach { out += Facet(TAGS, it) }
        task.people.forEach { p -> p.name.takeIf { it.isNotEmpty() }?.let { out += Facet(ASSIGNEE, it) } }
        return out
    }

    /**
     * The facets of a time entry: Toggl's tags, billable and project; for Planner's own entries the
     * page's own select, multi-select, status, people and checkbox values ([TimeEntry.facets], Wim
     * 2026-12-03) and the text values of the extra fields ([typeOf] gives a field's type: a checkbox reads yes/no, a
     * multi-select each name; numbers, ids of people and related pages and long text are no filter).
     */
    fun entryFacets(entry: TimeEntry, typeOf: (String, String) -> String? = { _, _ -> null }, linked: Map<String, List<Facet>> = emptyMap()): List<Facet> {
        if (Toggl.togglId(entry.id) != null) {
            val out = mutableListOf(Facet(SRC, "toggl"))
            entry.tags.forEach { out += Facet(TAGS, it) }
            entry.billable?.let { out += Facet(BILLABLE, if (it) YES else NO) }
            entry.togglProjectName?.let { out += Facet(PROP + "Toggl", it) }
            return out
        }
        val out = mutableListOf(Facet(SRC, "notion"))
        entry.status?.takeIf { it.isNotEmpty() }?.let { out += Facet(ENTRY_STATUS, it) }
        out += entry.facets
        out += linkedFacets(entry, linked)
        for ((name, v) in entry.extraValues) {
            val values = when (typeOf(entry.projectId, name)) {
                "checkbox" -> listOf(if (v.lowercase() == "true") YES else NO)
                "multi_select" -> ExtraFields.list(v)
                "number" -> emptyList()
                else -> listOf(v)
            }
            for (x in values) if (x.isNotEmpty() && x.length <= 60 && !UUID.matches(x)) out += Facet(PROP + name, x)
        }
        return out
    }

    /** A Notion page id as relations and tasks compare it: without dashes, lowercase. */
    fun pageKey(id: String): String = id.replace("-", "").lowercase()

    /**
     * The filter values of the Notion tasks a time entry is logged on (Wim, 2026-12-04: Tijd filters
     * on the task's status and properties, as Taken does). [linked] maps a page key to that task's facets.
     */
    fun linkedFacets(entry: TimeEntry, linked: Map<String, List<Facet>>): List<Facet> =
        entry.taskIds.flatMap { linked[pageKey(it)].orEmpty() }.filter { it.id != SRC }

    /** The task ids of Notion entries whose task is not in [linked] yet: Tijd loads those pages. */
    fun missingLinked(entries: List<TimeEntry>, linked: Map<String, List<Facet>>): List<String> =
        entries.filter { Toggl.togglId(it.id) == null }.flatMap { it.taskIds }.filter { pageKey(it) !in linked }.distinct()

    /** The page key -> facets map of the loaded Notion tasks plus the task pages Tijd loaded itself ([fetched]). */
    fun linkedMap(tasks: List<Task>, fetched: Map<String, List<Facet>> = emptyMap()): Map<String, List<Facet>> {
        val out = fetched.toMutableMap()
        for (t in tasks) if (t.kind == SourceKind.NOTION) out[pageKey(t.id)] = taskFacets(t)
        return out
    }

    /** The pages of [keys] whose title is neither [known] nor [asked] yet, at most [limit]. */
    fun missingTitles(keys: Map<String, String?>, known: Set<String>, asked: Set<String>, limit: Int = 60): Map<String, String?> =
        keys.filterKeys { it !in known && it !in asked }.entries.take(limit).associate { it.key to it.value }

    /** A Notion task database's statuses for the filter: its options in order, the ones in the "Complete" group, and whether the source loads complete tasks. */
    data class StatusList(val options: List<String>, val done: Set<String>, val openOnly: Boolean)

    /**
     * Every status of the Notion task databases, in Notion's order (Wim, 2026-12-05: the detailed
     * statuses, not only the ones the loaded tasks happen to have). A complete one only where the
     * source loads complete tasks ("Alleen onvoltooide taken" off). Same rule as Windows' notionStatuses.
     */
    fun notionStatuses(lists: List<StatusList>): List<String> {
        val out = mutableListOf<String>()
        for (l in lists) for (o in l.options) if (o.isNotEmpty() && o !in out && (!l.openOnly || o !in l.done)) out += o
        return out
    }

    /**
     * Every status of the time databases, in Notion's order (Wim, 2026-12-06: "Lopende
     * tijdsregistratie", not only the task statuses). [lists]: each time database's status options. Same rule as Windows' timeStatuses.
     */
    fun timeStatuses(lists: List<List<String>>): List<String> {
        val out = mutableListOf<String>()
        for (l in lists) for (o in l) if (o.isNotEmpty() && o !in out) out += o
        return out
    }

    /**
     * The choices of a list: facets with at least two values (or one chosen), values sorted, facets
     * in a fixed order. [known]: values offered also when no item has them, first and in that order
     * (the Notion statuses).
     */
    fun <T> choices(items: List<T>, facetsOf: (T) -> List<Facet>, filter: Map<String, List<String>> = emptyMap(), known: Map<String, List<String>> = emptyMap()): List<FacetChoice> {
        val map = LinkedHashMap<String, LinkedHashMap<String, Int>>()
        for ((id, values) in known) if (values.isNotEmpty()) map[id] = LinkedHashMap(values.associateWith { 0 })
        for (item in items) {
            for (f in facetsOf(item).distinct()) {
                val m = map.getOrPut(f.id) { LinkedHashMap() }
                m[f.value] = (m[f.value] ?: 0) + 1
            }
        }
        return map.filter { (id, m) -> m.size >= 2 || filter[id].orEmpty().isNotEmpty() }
            .map { (id, m) ->
                val first = known[id].orEmpty()
                val rank = { v: String -> first.indexOf(v).let { if (it < 0) first.size else it } }
                FacetChoice(id, m.entries.map { it.key to it.value }.sortedWith(compareBy<Pair<String, Int>> { rank(it.first) }.then(compareBy(String.CASE_INSENSITIVE_ORDER) { it.first })))
            }
            .sortedWith(compareBy<FacetChoice> { order(it.id) }.thenBy { it.id })
    }

    private val ORDER = listOf(SRC, ENTRY_STATUS, STATUS, PRIORITY, ASSIGNEE, TAGS, BILLABLE)

    private fun order(id: String) = ORDER.indexOf(id).let { if (it < 0) ORDER.size else it }

    /** True when an item passes the filter. */
    fun <T> passes(item: T, filter: Map<String, List<String>>, facetsOf: (T) -> List<Facet>): Boolean {
        val active = filter.filterValues { it.isNotEmpty() }
        if (active.isEmpty()) return true
        val facets = facetsOf(item)
        return active.all { (id, values) -> facets.any { it.id == id && it.value in values } }
    }

    /** A stored filter (JSON) -> a valid one (string lists only). */
    fun normalize(element: JsonElement?): Map<String, List<String>> {
        val o = element as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        for ((k, v) in o) {
            // A relation filter from before relations stopped being filters (Wim, 2026-12-05) is dropped.
            if (k.startsWith(REL)) continue
            val list = (v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()
            if (list.isNotEmpty()) out[k] = list
        }
        return out
    }

    fun decode(text: String?): Map<String, List<String>> =
        normalize(text?.let { runCatching { PlannerJson.parseToJsonElement(it) }.getOrNull() })

    fun encode(filter: Map<String, List<String>>): String? =
        filter.filterValues { it.isNotEmpty() }.takeIf { it.isNotEmpty() }?.let { f -> JsonObject(f.mapValues { (_, v) -> JsonArray(v.map(::JsonPrimitive)) }).toString() }

    /** The filter with one value switched on or off. */
    fun toggle(filter: Map<String, List<String>>, id: String, value: String, on: Boolean): Map<String, List<String>> {
        val cur = filter[id].orEmpty()
        val next = if (on) (cur + value).distinct() else cur.filter { it != value }
        return if (next.isEmpty()) filter - id else filter + (id to next)
    }

    /** True when any value is chosen. */
    fun on(filter: Map<String, List<String>>): Boolean = filter.values.any { it.isNotEmpty() }

    /**
     * Whether Taken shows complete task [task]: only when the status filter picks its status (Wim,
     * 2026-12-03: no separate "show completed" switch), so complete tasks stay hidden by default.
     */
    fun doneChosen(task: Task, filter: Map<String, List<String>>): Boolean {
        val chosen = filter[STATUS].orEmpty()
        return chosen.isNotEmpty() && taskFacets(task).any { it.id == STATUS && it.value in chosen }
    }

    /**
     * Tasks grouped by project (settings order), each group in the default order (deadline, then
     * planning, then title: [TaskOrder]). Tasks of an unknown project go last.
     */
    fun tasksByProject(tasks: List<Task>, projects: List<Project>, zone: ZoneId = ZoneId.systemDefault()): List<ProjectTasks> {
        val sort = TaskOrder.comparator(zone)
        val known = projects.map { it.id }.toSet()
        val groups = projects.map { p -> ProjectTasks(p.id, p, tasks.filter { it.projectId == p.id }.sortedWith(sort)) }.filter { it.tasks.isNotEmpty() }
        val rest = tasks.filter { it.projectId !in known }.sortedWith(sort)
        return if (rest.isEmpty()) groups else groups + ProjectTasks(null, null, rest)
    }
}
