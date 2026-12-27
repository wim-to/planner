package to.wim.planner.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.model.DateFields
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.NotionProps
import to.wim.planner.data.model.NotionText
import to.wim.planner.data.model.TaskDates
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.a
import to.wim.planner.data.model.b
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s

@Serializable
data class SelectOption(val name: String, val color: String? = null, val group: String? = null)

@Serializable
data class PropDef(val name: String, val type: String, val options: List<SelectOption> = emptyList(), val relationDb: String? = null)

/** A Notion database's schema, reduced to what Planner uses. */
@Serializable
data class NotionSchema(
    val id: String,
    val name: String,
    val titleProp: String,
    val statusProp: String?,
    val statusType: String?,
    val props: List<PropDef>,
) {
    val dates: List<String> get() = props.filter { it.type == "date" }.map { it.name }
    val statusOptions: List<SelectOption> get() = props.firstOrNull { it.name == statusProp }?.options.orEmpty()
    val doneOptions: Set<String> get() = statusOptions.filter { it.group == "complete" }.map { it.name }.toSet()

    fun prop(name: String?): PropDef? = props.firstOrNull { it.name == name }

    /** The planning and deadline properties [source] uses ([TaskDates.sourceFields]). */
    fun fields(source: NotionSource): DateFields = TaskDates.sourceFields(source, dates)

    /** The people properties, for "Alleen taken die aan mij toegewezen zijn". */
    val people: List<String> get() = props.filter { it.type == "people" }.map { it.name }
}

@Serializable
data class DatabaseHit(val id: String, val title: String)

/** Notion API (`Notion-Version: 2022-06-28`, spec section 2). Android calls it directly. */
class NotionClient(
    private val caller: ServiceCaller,
    private val base: String = BASE,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Per database: when its view order was read and the order (null: none), shared by every account's client. */
    private val viewCache: MutableMap<String, Pair<Long, List<String>?>> = java.util.concurrent.ConcurrentHashMap(),
) {
    /** The same client for another account of the service (null = the default account). */
    fun account(acct: String?): NotionClient = NotionClient(caller.forAccount(acct), base, clock, viewCache)

    suspend fun searchDatabases(query: String): List<DatabaseHit> {
        val body = jsonOf(
            "query" to query,
            "filter" to mapOf("property" to "object", "value" to "database"),
            "page_size" to 50,
        )
        return caller.obj("POST", "$base/search", body).a("results").mapNotNull { r ->
            val o = r as? JsonObject ?: return@mapNotNull null
            val id = o.s("id") ?: return@mapNotNull null
            DatabaseHit(id, o.a("title").joinToString("") { (it as? JsonObject).s("plain_text").orEmpty() }.ifBlank { "Database" })
        }
    }

    /** Pages (not database rows) the connection can reach, to hold new databases (Settings › Routines). */
    suspend fun searchPages(query: String): List<DatabaseHit> {
        val body = jsonOf(
            "query" to query,
            "filter" to mapOf("property" to "object", "value" to "page"),
            "page_size" to 50,
        )
        return caller.obj("POST", "$base/search", body).a("results").mapNotNull { r ->
            val o = r as? JsonObject ?: return@mapNotNull null
            if (o.b("archived") == true || o.o("parent").s("type") == "database_id") return@mapNotNull null
            val id = o.s("id") ?: return@mapNotNull null
            val title = o.o("properties")?.values?.firstNotNullOfOrNull { p -> (p as? JsonObject)?.takeIf { it.s("type") == "title" } }
                .a("title").joinToString("") { (it as? JsonObject).s("plain_text").orEmpty() }
            DatabaseHit(id, title.ifBlank { "Untitled" })
        }
    }

    /** A new database titled [title] under the page [parentId] with [properties]; its id and title. */
    suspend fun createDatabase(parentId: String, title: String, properties: JsonObject): DatabaseHit {
        val body = jsonOf(
            "parent" to mapOf("type" to "page_id", "page_id" to dashless(parentId)),
            "title" to listOf(mapOf("type" to "text", "text" to mapOf("content" to title))),
            "properties" to properties,
        )
        val o = caller.obj("POST", "$base/databases", body)
        return DatabaseHit(o.s("id") ?: error("no database id"), title)
    }

    /**
     * Makes a database whose columns include a Status: the API version the rest uses can't make one,
     * so this call uses the newer one ([VIEWS_VERSION]), where the columns sit on its first data source.
     */
    suspend fun createStatusDatabase(parentId: String, title: String, properties: JsonObject): DatabaseHit {
        val body = jsonOf(
            "parent" to mapOf("type" to "page_id", "page_id" to dashless(parentId)),
            "title" to listOf(mapOf("type" to "text", "text" to mapOf("content" to title))),
            "initial_data_source" to mapOf("properties" to properties),
        )
        val o = caller.withHeaders(mapOf("Notion-Version" to VIEWS_VERSION)).obj("POST", "$base/databases", body)
        return DatabaseHit(o.s("id") ?: error("no database id"), title)
    }

    /** Adds [properties] (name → definition) to database [databaseId]; columns already there stay as they are. */
    suspend fun addProps(databaseId: String, properties: JsonObject) {
        caller.obj("PATCH", "$base/databases/${dashless(databaseId)}", jsonOf("properties" to properties))
    }

    /** The schema, its properties in the order of the database's first view (as in Notion) when Notion gives it. */
    suspend fun schema(databaseId: String): NotionSchema {
        val sc = parseSchema(caller.obj("GET", "$base/databases/${dashless(databaseId)}"))
        return viewOrder(databaseId)?.let { orderByView(sc, it) } ?: sc
    }

    /**
     * The column names of the database's first view (its first tab in Notion), kept for [VIEW_TTL_MS];
     * null when Notion doesn't give them (no access, an older workspace, a temporary id). Views need a
     * newer Notion-Version than the rest ([VIEWS_VERSION]).
     */
    private suspend fun viewOrder(databaseId: String): List<String>? {
        if (Outbox.isTempId(databaseId)) return null
        val db = dashless(databaseId)
        val now = clock()
        viewCache[db]?.let { (at, names) -> if (now - at < VIEW_TTL_MS) return names }
        val views = caller.withHeaders(mapOf("Notion-Version" to VIEWS_VERSION))
        val names = try {
            val first = views.obj("GET", "$base/views?database_id=$db&page_size=1")
                .a("results").firstNotNullOfOrNull { (it as? JsonObject).s("id") }
            first?.let { viewColumns(views.obj("GET", "$base/views/$it")) }
        } catch (e: ApiException) {
            if (e.offline) return null
            null
        }
        viewCache[db] = now to names
        return names
    }

    /** All pages matching [filter], following Notion's paging (at most [maxPages] pages of 100). */
    suspend fun query(databaseId: String, filter: JsonElement?, sorts: JsonElement? = null, maxPages: Int = 10): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var cursor: String? = null
        var n = 0
        do {
            val m = LinkedHashMap<String, JsonElement>()
            m["page_size"] = JsonPrimitive(100)
            filter?.let { m["filter"] = it }
            sorts?.let { m["sorts"] = it }
            cursor?.let { m["start_cursor"] = JsonPrimitive(it) }
            val r = caller.obj("POST", "$base/databases/${dashless(databaseId)}/query", JsonObject(m))
            r.a("results").forEach { (it as? JsonObject)?.let(out::add) }
            cursor = if (r["has_more"] == JsonPrimitive(true)) r.s("next_cursor") else null
        } while (cursor != null && ++n < maxPages)
        return out
    }

    suspend fun page(pageId: String): JsonObject = caller.obj("GET", "$base/pages/${dashless(pageId)}")

    /** The first blocks of a page (its text), for the read-only description in the task form. */
    suspend fun blocks(pageId: String): JsonObject = caller.obj("GET", "$base/blocks/${dashless(pageId)}/children?page_size=50")

    suspend fun updatePage(pageId: String, properties: JsonObject): JsonObject =
        caller.obj("PATCH", "$base/pages/${dashless(pageId)}", JsonObject(mapOf("properties" to NotionText.sent(properties))))

    suspend fun archivePage(pageId: String) {
        caller.obj("PATCH", "$base/pages/${dashless(pageId)}", JsonObject(mapOf("archived" to JsonPrimitive(true))))
    }

    /** An archived page comes back as it was, with its created_time. */
    suspend fun restorePage(pageId: String) {
        caller.obj("PATCH", "$base/pages/${dashless(pageId)}", JsonObject(mapOf("archived" to JsonPrimitive(false))))
    }

    suspend fun createPage(databaseId: String, properties: JsonObject, link: String? = null, children: JsonArray? = null): JsonObject =
        caller.obj(
            "POST",
            "$base/pages",
            JsonObject(
                buildMap {
                    put("parent", jsonOf("database_id" to dashless(databaseId)))
                    put("properties", NotionText.sent(properties))
                    if (link != null) put("children", linkBlock(link)) else if (!children.isNullOrEmpty()) put("children", children)
                },
            ),
        )

    /** The signed-in Notion person: the owner of this connection (`users/me` → bot.owner.user.id), or null (an internal integration). */
    suspend fun me(): String? = caller.obj("GET", "$base/users/me").o("bot").o("owner").o("user").s("id")

    /** The pages of a related database that are not complete (id to title), for an extra field of type relation. */
    suspend fun relationPages(databaseId: String): List<Pair<String, String>> {
        val sc = schema(databaseId)
        return query(databaseId, null, maxPages = 5).mapNotNull { pg ->
            if (pg["archived"] == JsonPrimitive(true)) return@mapNotNull null
            if (isComplete(pg, sc)) return@mapNotNull null
            val id = pg.s("id") ?: return@mapNotNull null
            id to NotionProps.plainText(pg.o("properties").o(sc.titleProp)).ifBlank { "…" }
        }
    }

    suspend fun users(): List<Person> {
        val out = mutableListOf<Person>()
        var cursor: String? = null
        var n = 0
        do {
            val r = caller.obj("GET", "$base/users?page_size=100" + (cursor?.let { "&start_cursor=$it" } ?: ""))
            r.a("results").forEach { u ->
                val o = u as? JsonObject ?: return@forEach
                if (o.s("type") == "person") out += Person(o.s("id") ?: return@forEach, o.s("name").orEmpty(), o.o("person").s("email"))
            }
            cursor = if (r["has_more"] == JsonPrimitive(true)) r.s("next_cursor") else null
        } while (cursor != null && ++n < 5)
        return out
    }

    companion object {
        const val BASE = "https://api.notion.com/v1"
        const val VERSION = "2022-06-28"

        /** The Notion-Version of the views calls (Notion added views to its API in 2026). */
        const val VIEWS_VERSION = "2026-03-11"

        /** How long a database's view order is used before it is read again. */
        const val VIEW_TTL_MS = 30 * 60 * 1000L

        /** Complete tasks of a source that loads them: only the ones edited in this many days. */
        private const val RECENT_DONE_DAYS = 90L

        /** An id without dashes; a page made offline keeps its temporary id. */
        fun dashless(id: String) = if (Outbox.isTempId(id)) id else id.replace("-", "")

        fun parseSchema(db: JsonObject): NotionSchema {
            val props = db.o("properties")?.map { (name, v) ->
                val o = v as? JsonObject ?: JsonObject(emptyMap())
                val type = o.s("type").orEmpty()
                val options = when (type) {
                    "status" -> statusOptions(o.o("status"))
                    "select", "multi_select" -> o.o(type).a("options").mapNotNull { x ->
                        (x as? JsonObject)?.let { SelectOption(it.s("name") ?: return@mapNotNull null, it.s("color")) }
                    }
                    else -> emptyList()
                }
                PropDef(name, type, options, o.o("relation").s("database_id"))
            }.orEmpty()
            val title = props.firstOrNull { it.type == "title" }?.name ?: "Name"
            val status = props.firstOrNull { it.type == "status" }
            return NotionSchema(
                id = dashless(db.s("id").orEmpty()),
                name = db.a("title").joinToString("") { (it as? JsonObject).s("plain_text").orEmpty() }.ifBlank { "Database" },
                titleProp = title,
                statusProp = status?.name,
                statusType = status?.type,
                props = props,
            )
        }

        /** The property names of a Notion view object's columns, in order (hidden ones included); null without any. */
        fun viewColumns(view: JsonObject): List<String>? =
            view.o("configuration").a("properties").mapNotNull { (it as? JsonObject).s("property_name") }.ifEmpty { null }

        /** [sc] with its properties in the order of [names]: those first, then the ones not named, in their old order. */
        fun orderByView(sc: NotionSchema, names: List<String>): NotionSchema {
            val rank = names.withIndex().associate { (i, n) -> n to i }
            return sc.copy(props = sc.props.sortedBy { rank[it.name] ?: Int.MAX_VALUE })
        }

        private val COMPLETE = Regex("complete|completed|done|voltooid|klaar|afgerond", RegexOption.IGNORE_CASE)

        /**
         * The groups that mean "done": by name, else the last of Notion's three (To-do, In progress,
         * Complete), so a renamed group or another language still counts. PC: notion.js completeGroups.
         */
        private fun completeGroups(groups: List<JsonObject>): List<JsonObject> {
            val named = groups.filter { COMPLETE.matches(it.s("name").orEmpty().trim()) }
            return if (named.isNotEmpty() || groups.size < 3) named else groups.takeLast(1)
        }

        /** Status options with their group as to_do / in_progress / complete. */
        private fun statusOptions(status: JsonObject?): List<SelectOption> {
            val opts = status.a("options").mapNotNull { x -> (x as? JsonObject)?.let { Triple(it.s("id"), it.s("name"), it.s("color")) } }
            val groups = status.a("groups").mapNotNull { it as? JsonObject }
            val complete = completeGroups(groups)
            val groupOf = HashMap<String, String>()
            groups.forEachIndexed { i, g ->
                val name = g.s("name").orEmpty().lowercase()
                val key = when {
                    g in complete -> "complete"
                    Regex("progress|bezig|gang").containsMatchIn(name) -> "in_progress"
                    Regex("to.?do|te doen|not started").containsMatchIn(name) -> "to_do"
                    i == 0 -> "to_do"
                    else -> "in_progress"
                }
                g.a("option_ids").forEach { id -> (id as? JsonPrimitive)?.content?.let { groupOf[it] = key } }
            }
            return opts.mapNotNull { (id, name, color) -> name?.let { SelectOption(it, color, groupOf[id] ?: "to_do") } }
        }

        /** Whether a page's status is one of the schema's "complete" options. */
        fun isComplete(page: JsonObject, schema: NotionSchema): Boolean {
            val sp = schema.statusProp ?: return false
            val name = page.o("properties").o(sp).o(schema.statusType ?: "status").s("name") ?: return false
            return name in schema.doneOptions
        }

        /** The people property "Alleen taken die aan mij toegewezen zijn" looks at: the chosen one, else the first. */
        fun assigneeProp(source: NotionSource, schema: NotionSchema): String? =
            source.assignee?.takeIf { it in schema.people } ?: schema.people.firstOrNull()

        /**
         * A new task's properties with the signed-in person [meId] in the source's assignee property
         * (the chosen people property, else the first): every new task is the maker's own (Wim,
         * 2026-12-12). Left as they are without a people property, without a known person (an internal
         * integration, offline) or when [props] already set that property. Same rule as lib/notion.js.
         */
        fun withMeAssigned(props: Map<String, JsonElement>, source: NotionSource, schema: NotionSchema, meId: String?): Map<String, JsonElement> {
            val prop = meId?.let { assigneeProp(source, schema) } ?: return props
            if (prop in props) return props
            return props + (prop to jsonOf("people" to listOf(mapOf("id" to meId))))
        }

        /**
         * The query filter for a source's tasks: not complete and, with [NotionSource.mine], assigned to
         * the signed-in person [meId] (left out without it, as for an internal integration). With
         * [NotionSource.openOnly] off, complete pages too, but only the ones edited in the 90 days
         * before [now], so years of done work don't load (as Windows).
         */
        fun taskFilter(source: NotionSource, schema: NotionSchema, meId: String?, now: Long = System.currentTimeMillis()): JsonElement? {
            val open = openFilter(schema)
            val openParts = open?.let { (it as? JsonObject)?.get("and")?.let { a -> (a as? JsonArray)?.toList() } ?: listOf(it) }.orEmpty()
            val who = if (source.mine && meId != null) assigneeProp(source, schema) else null
            val mine = who?.let { listOf(jsonOf("property" to it, "people" to mapOf("contains" to meId))) }.orEmpty()
            fun all(xs: List<JsonElement>): JsonElement? = when (xs.size) {
                0 -> null
                1 -> xs[0]
                else -> JsonObject(mapOf("and" to JsonArray(xs)))
            }
            if (openParts.isNotEmpty() && !source.openOnly) {
                // Notion nests compound filters two levels deep at most: the person filter goes into
                // each branch of the "or" (open, or recently changed), never around it (Wim, 2026-12-04).
                val since = java.time.Instant.ofEpochMilli(now - RECENT_DONE_DAYS * 86_400_000L).toString()
                val recent = jsonOf("timestamp" to "last_edited_time", "last_edited_time" to mapOf("on_or_after" to since))
                return JsonObject(mapOf("or" to JsonArray(listOfNotNull(all(openParts + mine), all(listOf(recent) + mine)))))
            }
            return all(openParts + mine)
        }

        /**
         * The query filter for a source's done tasks of the summary on top of Taken ([Stats]): one
         * branch per complete status, with a deadline from the day of [since] on, or without a
         * deadline and changed since [since]; [NotionSource.mine] in each branch. Null without a
         * complete status. Windows: lib/notion.js doneFilter.
         */
        fun doneFilter(source: NotionSource, schema: NotionSchema, meId: String?, since: Long, deadlineProp: String?): JsonElement? {
            val sp = schema.statusProp ?: return null
            val type = schema.statusType ?: "status"
            if (schema.doneOptions.isEmpty()) return null
            val who = if (source.mine && meId != null) assigneeProp(source, schema) else null
            val mine = who?.let { listOf(jsonOf("property" to it, "people" to mapOf("contains" to meId))) }.orEmpty()
            val at = java.time.Instant.ofEpochMilli(since)
            val day = at.toString().take(10)
            val edited = jsonOf("timestamp" to "last_edited_time", "last_edited_time" to mapOf("on_or_after" to at.toString()))
            val branches = schema.doneOptions.flatMap { name ->
                val isDone = jsonOf("property" to sp, type to mapOf("equals" to name))
                if (deadlineProp != null) {
                    listOf(
                        JsonObject(mapOf("and" to JsonArray(listOf(isDone, jsonOf("property" to deadlineProp, "date" to mapOf("on_or_after" to day))) + mine))),
                        JsonObject(mapOf("and" to JsonArray(listOf(isDone, jsonOf("property" to deadlineProp, "date" to mapOf("is_empty" to true)), edited) + mine))),
                    )
                } else {
                    listOf(JsonObject(mapOf("and" to JsonArray(listOf(isDone, edited) + mine))))
                }
            }
            return if (branches.size == 1) branches[0] else JsonObject(mapOf("or" to JsonArray(branches)))
        }

        /** Filter for open tasks: status is none of the "complete" options. */
        fun openFilter(schema: NotionSchema): JsonElement? {
            val sp = schema.statusProp ?: return null
            val type = schema.statusType ?: "status"
            val done = schema.doneOptions
            if (done.isEmpty()) return null
            val parts = done.map { jsonOf("property" to sp, type to mapOf("does_not_equal" to it)) }
            return if (parts.size == 1) parts[0] else jsonOf("and" to parts)
        }

        /** Maps a database row to a [Task] of [projectId]. */
        fun parseTask(page: JsonObject, schema: NotionSchema, source: NotionSource, projectId: String): Task? {
            val id = Slots.notionId(page.s("id").orEmpty()) ?: return null
            val props = page.o("properties")
            val fields = schema.fields(source)
            val plan = fields.planning
            val dl = fields.deadline
            val status = schema.statusProp?.let { props.o(it)?.o(schema.statusType ?: "status").s("name") }
            val opt = schema.statusOptions.firstOrNull { it.name == status }
            val planDate = plan?.let { props.o(it)?.o("date") }
            val dlDate = dl?.let { props.o(it)?.o("date") }
            val people = props?.values?.mapNotNull { it as? JsonObject }?.filter { it.s("type") == "people" }?.flatMap { p ->
                p.a("people").mapNotNull { u -> (u as? JsonObject)?.let { Person(it.s("id") ?: return@mapNotNull null, it.s("name").orEmpty()) } }
            }.orEmpty()
            return Task(
                id = id,
                kind = SourceKind.NOTION,
                url = page.s("url") ?: "https://www.notion.so/$id",
                projectId = projectId,
                sourceKey = source.key,
                title = NotionProps.plainText(props.o(schema.titleProp)).ifBlank { "" },
                status = status,
                statusGroup = opt?.group ?: "to_do",
                statusColor = opt?.color,
                planProp = plan,
                deadlineProp = dl,
                ps = planDate.s("start"),
                pe = planDate.s("end"),
                deadline = dlDate.s("start")?.take(10),
                deadlineFull = dlDate.s("start"),
                people = people,
                propFacets = Facets.notionFacets(props),
                edited = page.s("last_edited_time"),
                seen = NotionProps.seen(props, listOf(schema.titleProp, schema.statusProp, plan, dl)),
            )
        }

        /** Date property value: {date: {start, end}} or {date: null} to clear it. */
        fun dateValue(start: String?, end: String?): JsonObject =
            JsonObject(mapOf("date" to if (start == null) JsonNull else jsonOf("start" to start, "end" to end)))

        /** A page body with one paragraph holding [link] (a shared link for a new task). */
        fun linkBlock(link: String): kotlinx.serialization.json.JsonArray = kotlinx.serialization.json.JsonArray(
            listOf(
                jsonOf(
                    "object" to "block",
                    "type" to "paragraph",
                    "paragraph" to mapOf("rich_text" to listOf(mapOf("type" to "text", "text" to mapOf("content" to link.take(2000), "link" to (if (link.startsWith("http")) mapOf("url" to link) else null))))),
                ),
            ),
        )

        fun titleValue(text: String): JsonObject =
            JsonObject(mapOf("title" to JsonArray(listOf(jsonOf("text" to mapOf("content" to text))))))
    }
}
