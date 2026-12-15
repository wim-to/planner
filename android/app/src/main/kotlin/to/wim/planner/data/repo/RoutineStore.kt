package to.wim.planner.data.repo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.api.DatabaseHit
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.HcUnit
import to.wim.planner.data.model.HealthLinks
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.model.RoutineMove
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutineNames
import to.wim.planner.data.model.RoutinesConf
import to.wim.planner.data.model.RoutinesCache
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.a
import to.wim.planner.data.model.b
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** Where routines are read from and written to: the person's own Notion ([NotionRoutines]) or the demo's memory. */
interface RoutineBackend {
    suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?): List<JsonObject>

    suspend fun create(acct: String, db: String, props: JsonObject): JsonObject

    suspend fun update(acct: String, id: String, props: JsonObject)

    suspend fun archive(acct: String, id: String)

    suspend fun searchPages(acct: String, query: String): List<DatabaseHit>

    suspend fun searchDatabases(acct: String, query: String): List<DatabaseHit>

    /** A database's properties: name and type. */
    suspend fun props(acct: String, db: String): List<Pair<String, String>>

    suspend fun createDatabase(acct: String, parent: String, title: String, props: JsonObject): DatabaseHit

    /** Adds columns to a database (those already there stay). */
    suspend fun addProps(acct: String, db: String, props: JsonObject)

    /** Renames column [from] of database [db] to [to] (its values stay). */
    suspend fun renameProp(acct: String, db: String, from: String, to: String)
}

/** Routines in Notion. */
class NotionRoutines(private val notion: NotionClient) : RoutineBackend {
    override suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?) = notion.account(acct).query(db, filter, sorts, maxPages = 20)

    override suspend fun create(acct: String, db: String, props: JsonObject) = notion.account(acct).createPage(db, props)

    override suspend fun update(acct: String, id: String, props: JsonObject) {
        notion.account(acct).updatePage(id, props)
    }

    override suspend fun archive(acct: String, id: String) = notion.account(acct).archivePage(id)

    override suspend fun searchPages(acct: String, query: String) = notion.account(acct).searchPages(query)

    override suspend fun searchDatabases(acct: String, query: String) = notion.account(acct).searchDatabases(query)

    override suspend fun props(acct: String, db: String) = notion.account(acct).schema(db).props.map { it.name to it.type }

    override suspend fun createDatabase(acct: String, parent: String, title: String, props: JsonObject) = notion.account(acct).createDatabase(parent, title, props)

    override suspend fun addProps(acct: String, db: String, props: JsonObject) = notion.account(acct).addProps(db, props)

    // Notion renames a column with the same PATCH: { "<old>": { "name": "<new>" } }.
    override suspend fun renameProp(acct: String, db: String, from: String, to: String) = notion.account(acct).addProps(db, JsonObject(mapOf(from to jsonOf("name" to to))))
}

/**
 * Routines kept in memory: the demo mode of the emulator tests and the unit tests. Understands the
 * few filters the store sends (a moment on or after a day, a relation that contains a page).
 */
class MemoryRoutines(private val parents: List<DatabaseHit> = listOf(DatabaseHit("page1", "Thuis"))) : RoutineBackend {
    val pages = LinkedHashMap<String, Pair<String, JsonObject>>()
    val databases = LinkedHashMap<String, Pair<String, JsonObject>>()
    private var next = 0

    fun add(db: String, props: JsonObject): JsonObject {
        val id = "%032d".format(++next)
        val page = JsonObject(mapOf("id" to JsonPrimitive(id), "url" to JsonPrimitive("https://www.notion.so/$id"), "properties" to props))
        pages[id] = db to page
        return page
    }

    override suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?): List<JsonObject> {
        val f = filter as? JsonObject
        val prop = f.s("property").orEmpty()
        val after = f.o("date").s("on_or_after")
        val contains = f.o("relation").s("contains")?.replace("-", "")
        return pages.values.filter { it.first == db }.map { it.second }.filter { page ->
            val p = page.o("properties")
            (after == null || p.o(prop).o("date").s("start").orEmpty().take(10) >= after) &&
                (contains == null || p.o(prop).a("relation").any { (it as? JsonObject).s("id")?.replace("-", "") == contains })
        }
    }

    override suspend fun create(acct: String, db: String, props: JsonObject) = add(db, props)

    override suspend fun update(acct: String, id: String, props: JsonObject) {
        val (db, page) = pages[id] ?: throw ApiException(null, 404, "not found")
        pages[id] = db to JsonObject(page + ("properties" to JsonObject(page.o("properties").orEmpty() + props)))
    }

    override suspend fun archive(acct: String, id: String) {
        pages.remove(id)
    }

    override suspend fun searchPages(acct: String, query: String) = parents.filter { it.title.contains(query, ignoreCase = true) }

    override suspend fun searchDatabases(acct: String, query: String) = databases.map { (id, v) -> DatabaseHit(id, v.first) }.filter { it.title.contains(query, ignoreCase = true) }

    override suspend fun props(acct: String, db: String) = databases[db]?.second?.map { (name, v) -> name to (v as JsonObject).keys.first() }.orEmpty()

    override suspend fun createDatabase(acct: String, parent: String, title: String, props: JsonObject): DatabaseHit {
        val id = "d%031d".format(databases.size + 1)
        databases[id] = title to props
        return DatabaseHit(id, title)
    }

    /** The columns added to each database. */
    val added = LinkedHashMap<String, List<String>>()

    override suspend fun addProps(acct: String, db: String, props: JsonObject) {
        added[db] = added[db].orEmpty() + props.keys
        databases[db]?.let { (title, have) -> databases[db] = title to JsonObject(have + props) }
    }

    override suspend fun renameProp(acct: String, db: String, from: String, to: String) {
        databases[db]?.let { (title, have) -> databases[db] = title to JsonObject(have.mapKeys { if (it.key == from) to else it.key }) }
        for ((id, v) in pages.toList()) {
            if (v.first != db) continue
            val p = v.second.o("properties").orEmpty()
            if (from in p) pages[id] = db to JsonObject(v.second + ("properties" to JsonObject(p.mapKeys { if (it.key == from) to else it.key })))
        }
    }
}

/**
 * What the Routines tab shows: the routines, their log of the last [Routines.LOG_DAYS] days (Notion
 * pages; a planned moment is a page Ingepland, redesign step 3) and how loading went.
 */
data class RoutinesState(
    val list: List<Routine> = emptyList(),
    val logs: List<RoutineLog> = emptyList(),
    val loading: Boolean = false,
    /** Why the last load failed (offline or the service's message); null when it worked. */
    val error: LoadError? = null,
    val loaded: Boolean = false,
    /** Shown from the offline copy ([RoutineStore.restore]) and not loaded from Notion since. */
    val cached: Boolean = false,
) {
    /** The log every rule reads (the planned moments are pages Ingepland in it). */
    val all: List<RoutineLog> get() = logs
}

/** A tick from Health Connect: [routine] got [units] (named [label]); [undo] puts the log back ("Ongedaan maken"). */
class AutoTick(val routine: Routine, val units: List<HcUnit>, val label: String, val undo: suspend () -> Unit)

/** A write that failed: shown as the app's usual "not saved" message. */
class RoutineWriteException(val cause0: Throwable, val google: Boolean = false) : Exception(cause0.message, cause0) {
    val offline: Boolean get() = (cause0 as? ApiException)?.offline == true
}

/**
 * Routines on the phone (docs/planner-spec.md, "Routines"), the same reads and writes as the web
 * app's store/routinesSlice.js. Every change shows at once and is put back when the write fails.
 * A planned moment is a log page Ingepland (redesign step 3): nothing goes to Google Calendar.
 */
class RoutineStore(
    private val backend: RoutineBackend,
    private val settings: () -> PlannerSettings,
    private val updateSettings: ((PlannerSettings) -> PlannerSettings) -> Unit,
    /** Whether Notion account [acct] is signed in. */
    private val connected: (String) -> Boolean,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(RoutinesState())
    val state: StateFlow<RoutinesState> = _state.asStateFlow()

    private var temp = 0

    /** Whether each database has the optional column "Health Connect" (seen on its pages, or added). */
    private var hcColumn = false
    private var hcLogColumn = false

    /** The names each database uses ([RoutineNames]), read from its columns once per pair of databases. */
    private var vocabKey = ""
    private var dbVocab = RoutineNames.NL
    private var logVocab = RoutineNames.NL

    private fun appVocab() = RoutineNames.forLang(AppLanguage.resolve(settings().lang, Locale.getDefault()))

    private suspend fun names(c: RoutinesConf) {
        val key = "${c.db}|${c.log}"
        if (key == vocabKey) return
        val cols = backend.props(c.acct, c.db!!).map { it.first }
        val db = RoutineNames.detect(false, cols, appVocab())
        logVocab = RoutineNames.detect(true, backend.props(c.acct, c.log!!).map { it.first }, db)
        dbVocab = db
        projectColumn = db.props.project in cols
        supplyColumns = db.props.supply.all { it in cols }
        minutesColumn = db.props.minutes in cols
        vocabKey = key
    }

    /** Whether the routines database has the column Project (added with the first project written). */
    private var projectColumn = false

    private suspend fun ensureProjectColumn(c: RoutinesConf) {
        names(c)
        if (projectColumn) return
        backend.addProps(c.acct, c.db!!, JsonObject(mapOf(dbVocab.props.project to jsonOf("select" to mapOf("options" to emptyList<Any>())))))
        projectColumn = true
    }

    /** Whether the routines database has the column Duur (added with the first routine that has one). */
    private var minutesColumn = false

    private suspend fun ensureMinutesColumn(c: RoutinesConf) {
        names(c)
        if (minutesColumn) return
        backend.addProps(c.acct, c.db!!, JsonObject(mapOf(dbVocab.props.minutes to jsonOf("number" to emptyMap<String, Any>()))))
        minutesColumn = true
    }

    /** Whether the routines database has the supply columns (Voorraad), added with the first supply. */
    private var supplyColumns = false

    private suspend fun ensureSupplyColumns(c: RoutinesConf) {
        names(c)
        if (supplyColumns) return
        backend.addProps(c.acct, c.db!!, Routines.supplyDbProps(dbVocab))
        supplyColumns = true
    }

    /** Sets [routine]'s stock to [stock] (shown at once, back on failure). Throws [RoutineWriteException]. */
    private suspend fun writeStock(routine: Routine, stock: Double) {
        val c = conf() ?: return
        val id = routine.id ?: return
        val old = _state.value.list.firstOrNull { it.id == id }?.supply?.stock ?: return
        fun put(value: Double) = setList { list -> list.map { r -> if (r.id == id && r.supply != null) r.copy(supply = r.supply.copy(stock = value)) else r } }
        put(stock)
        try {
            names(c)
            backend.update(c.acct, id, JsonObject(mapOf(dbVocab.props.stock to jsonOf("number" to stock))))
        } catch (e: Exception) {
            put(old)
            throw RoutineWriteException(e)
        }
    }

    /** A tick-off uses some of the supply, undoing or skipping it gives that back ([Routines.stockDelta]). */
    private suspend fun spendStock(routine: Routine, before: RoutineLog?, after: RoutineLog?) {
        val now = _state.value.list.firstOrNull { it.id == routine.id } ?: routine
        val delta = Routines.stockDelta(now, before, after, now().toLocalDate().toString())
        val s = now.supply ?: return
        if (delta == 0.0) return
        // A failed stock write puts the stock shown back and keeps the log change (the next load shows Notion's stock).
        runCatching { writeStock(now, Math.round((s.stock + delta) * 100) / 100.0) }
    }

    /** Aangevuld: one pack more in [routine]'s supply. Returns its undo, or null without a pack size. Throws [RoutineWriteException]. */
    suspend fun restock(routine: Routine, amount: Double? = null): (suspend () -> Unit)? {
        val now = _state.value.list.firstOrNull { it.id == routine.id } ?: routine
        val next = (if (amount == null) Routines.restocked(now) else Routines.restocked(now, amount)) ?: return null
        val old = now.supply!!.stock
        writeStock(now, next)
        return { writeStock(now, old) }
    }

    private suspend fun ensureHcColumn(log: Boolean) {
        val c = conf() ?: return
        if (if (log) hcLogColumn else hcColumn) return
        names(c)
        val hc = JsonObject(mapOf((if (log) logVocab.log.hc else dbVocab.props.hc) to jsonOf("rich_text" to emptyMap<String, Any>())))
        backend.addProps(c.acct, if (log) c.log!! else c.db!!, hc)
        if (log) hcLogColumn = true else hcColumn = true
    }

    private fun conf(): RoutinesConf? = settings().routines

    /** Both databases are chosen and their Notion account is signed in. */
    fun ready(): Boolean = conf()?.let { it.ready && connected(it.acct) } == true

    fun now(): LocalDateTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(clock()), zone())

    private fun setLogs(fn: (List<RoutineLog>) -> List<RoutineLog>) = _state.update { it.copy(logs = fn(it.logs)) }

    private fun setList(fn: (List<Routine>) -> List<Routine>) = _state.update { it.copy(list = fn(it.list)) }

    private fun swapLog(id: String, next: RoutineLog?) = setLogs { logs -> if (next == null) logs.filter { it.id != id } else logs.map { if (it.id == id) next else it } }

    /** The databases the routines shown come from ("<db>|<log>"); "" while none are chosen. */
    private fun dbKey(): String = conf()?.takeIf { it.db != null && it.log != null }?.let { "${it.db}|${it.log}" }.orEmpty()

    private var shownKey = ""

    /**
     * The routines for the offline copy ([RoutinesCache], JSON), or null while nothing of the
     * databases chosen now is loaded. Moments still being written (a `tmp-` id) are left out.
     */
    fun snapshot(): String? {
        val key = dbKey()
        val s = _state.value
        if (key.isEmpty() || key != shownKey || !s.loaded) return null
        fun real(id: String?) = id?.startsWith("tmp-") != true
        val vocab = key == vocabKey
        val cache = RoutinesCache(
            key = key,
            list = s.list.filter { real(it.id) },
            logs = s.logs.filter { real(it.id) },
            dbLang = if (vocab) RoutineNames.VOCABS.entries.firstOrNull { it.value == dbVocab }?.key else null,
            logLang = if (vocab) RoutineNames.VOCABS.entries.firstOrNull { it.value == logVocab }?.key else null,
            hc = hcColumn,
            hcLog = hcLogColumn,
            project = projectColumn,
            supply = supplyColumns,
            minutes = minutesColumn,
        )
        return PlannerJson.encodeToString(RoutinesCache.serializer(), cache)
    }

    /** Opens with the routines of the offline copy [text] ([snapshot]), when they are of the databases chosen now. */
    fun restore(text: String?) {
        if (text.isNullOrEmpty() || _state.value.loaded) return
        val c = runCatching { PlannerJson.decodeFromString(RoutinesCache.serializer(), text) }.getOrNull() ?: return
        val key = dbKey()
        if (key.isEmpty() || c.key != key) return
        val db = c.dbLang?.let { RoutineNames.VOCABS[it] }
        val log = c.logLang?.let { RoutineNames.VOCABS[it] }
        if (db != null && log != null) {
            dbVocab = db
            logVocab = log
            hcColumn = c.hc
            hcLogColumn = c.hcLog
            projectColumn = c.project
            supplyColumns = c.supply
            minutesColumn = c.minutes
            vocabKey = key
        }
        shownKey = key
        _state.update { it.copy(list = c.list, logs = c.logs, loading = false, error = null, loaded = true, cached = true) }
    }

    suspend fun load() {
        val c = conf()
        if (c == null || !ready()) {
            _state.value = RoutinesState(loaded = true)
            return
        }
        val key = dbKey()
        // Other databases than the ones shown: what is shown goes.
        if (key != shownKey) _state.update { RoutinesState(loading = true) } else _state.update { it.copy(loading = true, error = null) }
        shownKey = key
        try {
            val from = now().toLocalDate().minusDays(Routines.LOG_DAYS).toString()
            names(c)
            val pages = backend.query(c.acct, c.db!!, null, null)
            val logPages = backend.query(c.acct, c.log!!, Routines.logFilter(from, logVocab), Routines.logSorts(logVocab))
            hcColumn = pages.any(Routines::hasHcColumn)
            hcLogColumn = logPages.any(Routines::hasHcColumn)
            val list = pages.filter { it.b("archived") != true }.map { Routines.fromPage(it, dbVocab) }.filter { it.name.isNotEmpty() }
            val loaded = logPages.filter { it.b("archived") != true }.mapNotNull { Routines.logFromPage(it, logVocab) }
            if (dbKey() != key) return
            // A tick-off that waits in the offline queue stays until it is sent.
            _state.update { RoutinesState(list, Routines.keepWaitingLogs(loaded, it.logs) { id -> Outbox.isTempId(id) }, loading = false, error = null, loaded = true) }
        } catch (e: Exception) {
            val api = e as? ApiException
            _state.update { it.copy(loading = false, loaded = true, error = LoadError(null, "Notion", api?.offline == true, e.message)) }
        }
    }

    /** Forgets everything (sign-out). */
    fun clear() {
        shownKey = ""
        _state.value = RoutinesState()
    }

    /** Writes one log change: [before] as it was (null: new), [after] as it becomes (null: gone). Returns the page id. */
    private suspend fun writeLog(routine: Routine, before: RoutineLog?, after: RoutineLog?): String {
        val c = conf() ?: throw RoutineWriteException(IllegalStateException("routines not set up"))
        if (before == null && after == null) return ""
        val id = before?.id ?: "tmp-${++temp}"
        var saved = id
        when {
            before != null && after != null -> swapLog(id, after.copy(id = id))
            after != null -> setLogs { listOf(after.copy(id = id)) + it }
            else -> swapLog(id, null)
        }
        try {
            val entry = after ?: before!!
            val offset = Routines.zoneOffset(LocalDate.parse(entry.day), zone())
            names(c)
            when {
                before != null && after != null -> backend.update(c.acct, id, Routines.logProps(routine, after, offset, logVocab))
                after != null -> {
                    val page = backend.create(c.acct, c.log!!, Routines.logProps(routine, after, offset, logVocab))
                    val real = page.s("id") ?: id
                    swapLog(id, after.copy(id = real))
                    saved = real
                }
                else -> backend.archive(c.acct, id)
            }
        } catch (e: Exception) {
            when {
                before != null && after != null -> swapLog(id, before)
                after != null -> swapLog(id, null)
                else -> setLogs { listOf(before!!) + it }
            }
            throw RoutineWriteException(e)
        }
        spendStock(routine, before, after)
        return saved
    }

    /** Saves a new or changed routine; returns it as saved. Throws [RoutineWriteException]. */
    suspend fun save(input: Routine): Routine {
        val c = conf() ?: throw RoutineWriteException(IllegalStateException("routines not set up"))
        val r = Routines.normalize(input)
        val id = r.id
        try {
            names(c)
            if (r.hc != null) ensureHcColumn(log = false)
            if (r.project.isNotEmpty()) ensureProjectColumn(c)
            if (r.supply != null) ensureSupplyColumns(c)
            if (r.minutes != null) ensureMinutesColumn(c)
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        if (id != null) {
            val before = _state.value.list.firstOrNull { it.id == id }
            setList { list -> list.map { if (it.id == id) r else it } }
            try {
                backend.update(c.acct, id, Routines.props(r, hcColumn, dbVocab, projectColumn, supplyColumns, minutesColumn))
            } catch (e: Exception) {
                if (before != null) setList { list -> list.map { if (it.id == id) before else it } }
                throw RoutineWriteException(e)
            }
            return r
        }
        val page = try {
            backend.create(c.acct, c.db!!, Routines.props(r, hcColumn, dbVocab, projectColumn, supplyColumns, minutesColumn))
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        val saved = r.copy(id = page.s("id"), url = page.s("url").orEmpty())
        setList { it + saved }
        return saved
    }

    /**
     * Writes [name] as the project of [routines] (only the `Project` column): a project renamed or
     * deleted, or routines without one joining a project. Returns how many were written. Throws
     * [RoutineWriteException] (the ones written before stay).
     */
    suspend fun setProject(routines: List<Routine>, name: String): Int {
        val c = conf() ?: return 0
        if (routines.isEmpty()) return 0
        try {
            ensureProjectColumn(c)
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        var n = 0
        for (r in routines) {
            val id = r.id ?: continue
            setList { list -> list.map { if (it.id == id) it.copy(project = name) else it } }
            try {
                backend.update(c.acct, id, JsonObject(mapOf(dbVocab.props.project to jsonOf("select" to mapOf("name" to name)))))
                n++
            } catch (e: Exception) {
                setList { list -> list.map { if (it.id == id) it.copy(project = r.project) else it } }
                throw RoutineWriteException(e)
            }
        }
        return n
    }

    /**
     * A project renamed from [old] to [new] (both names): its routines get the new name in Notion
     * (redesign step 3). Nothing when it has none.
     */
    suspend fun renameProject(old: String, new: String) {
        if (Routines.nameKey(old) == Routines.nameKey(new) && old.trim() == new.trim()) return
        setProject(_state.value.list.filter { Routines.nameKey(it.project) == Routines.nameKey(old) }, new.trim())
    }

    /**
     * The routines database's old Categorie column becomes Project in its language (the one-time
     * move, point 3; [RoutineMove.columnRename]). Nothing when there is nothing to rename.
     */
    suspend fun renameCategoryColumn() {
        val c = conf()?.takeIf { it.db != null } ?: return
        val props = backend.props(c.acct, c.db!!)
        val vocab = RoutineNames.detect(false, props.map { it.first }, appVocab())
        val rename = RoutineMove.columnRename(props, vocab) ?: return
        backend.renameProp(c.acct, c.db, rename.from, rename.to)
        // The names are read again with the next write.
        vocabKey = ""
    }

    /** Deletes a routine and its whole history (its planned moments too). Throws [RoutineWriteException]. */
    suspend fun delete(routine: Routine) {
        val c = conf() ?: return
        val id = routine.id ?: return
        val before = _state.value
        _state.update { s -> s.copy(list = s.list.filter { it.id != id }, logs = s.logs.filter { it.routine != routine.key }) }
        try {
            names(c)
            for (p in backend.query(c.acct, c.log!!, Routines.routineLogFilter(id, logVocab), null)) {
                if (p.b("archived") != true) backend.archive(c.acct, p.s("id") ?: continue)
            }
            backend.archive(c.acct, id)
        } catch (e: Exception) {
            _state.update { it.copy(list = before.list, logs = before.logs) }
            throw RoutineWriteException(e)
        }
    }

    /** The time now as a page holds it ("HH:MM"). */
    private fun nowTime(now: LocalDateTime) = "%02d:%02d".format(now.hour, now.minute)

    /**
     * [plan] (a page Ingepland) used up by a tick-off (redesign step 3, "Ticking off uses up the
     * period's plan"): Gedaan with the date set to the moment it was ticked off, or Overgeslagen
     * keeping its date. Undo restores it to Ingepland with its old date.
     */
    private fun usedUp(plan: RoutineLog, state: String, now: LocalDateTime): RoutineLog =
        if (state == "done") plan.copy(state = "done", day = now.toLocalDate().toString(), time = nowTime(now), minutes = null, count = 1)
        else plan.copy(state = state)

    /**
     * Gedaan (or with [state] "skipped" Overslaan): the next moment of today, or the moment at [time]
     * when [pick] is true. Gedaan uses up the period's plan ([Routines.planToUseUp]): a page Ingepland
     * turns into Gedaan; only without one is a new page made. A count routine's +1 does the same,
     * else it gets one more today. Returns what puts it back ("Ongedaan maken"), or null when there
     * was nothing to change. Throws [RoutineWriteException].
     */
    suspend fun tick(routine: Routine, state: String = "done", time: String? = null, pick: Boolean = false): (suspend () -> Unit)? {
        val now = now()
        val logs = _state.value.all
        val weekStart = settings().weekStart
        val before: RoutineLog?
        val after: RoutineLog
        if (routine.isCount) {
            if (state != "done") return null
            val plan = Routines.planToUseUp(routine, logs, now, weekStart)
            if (plan != null) {
                before = plan
                after = usedUp(plan, "done", now)
            } else {
                before = Routines.dayEntry(routine, now.toLocalDate(), logs)
                after = before?.copy(count = before.count + 1) ?: RoutineLog("", routine.key, now.toLocalDate().toString(), null, "done", 1)
            }
        } else {
            val states = Routines.momentStates(routine, now.toLocalDate(), logs, now)
            val m = (if (pick) states.firstOrNull { it.time == time } else Routines.nextMoment(states)) ?: return null
            if (m.state == state) return null
            val planned = m.log?.takeIf { it.state == "planned" }
            when {
                planned != null -> {
                    before = planned
                    after = usedUp(planned, state, now)
                }
                state == "done" && m.log == null && Routines.planToUseUp(routine, logs, now, weekStart) != null -> {
                    before = Routines.planToUseUp(routine, logs, now, weekStart)!!
                    after = usedUp(before, "done", now)
                }
                else -> {
                    before = m.log
                    after = (before ?: RoutineLog("", routine.key, now.toLocalDate().toString(), m.time, state, 1)).copy(state = state)
                }
            }
        }
        val id = writeLog(routine, before, after)
        return undoOf(routine, before, after, id)
    }

    /** What puts [routine]'s log back to [before] after [after] was written under [id] ("Ongedaan maken"): a used-up plan is Ingepland again, with its old date. */
    private fun undoOf(routine: Routine, before: RoutineLog?, after: RoutineLog?, id: String): suspend () -> Unit = {
        val current = _state.value.logs.firstOrNull { it.id == id } ?: after?.copy(id = id)
        writeLog(routine, current, before?.copy(id = id))
    }

    /** A routine moment's length: its own, else its project's, else 15 minutes ([Routines.minutesOf]). */
    fun minutes(routine: Routine?): Int = Routines.minutesOf(routine, settings().projects)

    /**
     * Inplannen: [routine] on [day] at [time] ("HH:MM", null: the whole day), lasting [minutes] (null:
     * the routine's length): a new log page Ingepland (redesign step 3, never in Google Calendar).
     * Returns its undo.
     */
    suspend fun plan(routine: Routine, day: LocalDate, time: String?, minutes: Int? = null): (suspend () -> Unit)? {
        if (routine.key.isEmpty()) return null
        val entry = RoutineLog("", routine.key, day.toString(), time, "planned", 1, minutes = if (time == null) null else minutes ?: minutes(routine))
        val id = writeLog(routine, null, entry)
        return { _state.value.logs.firstOrNull { it.id == id }?.let { writeLog(routine, it, null) } }
    }

    /**
     * Moves calendar moment [m] to [day] at [time] (and [minutes]): its page Ingepland gets the new
     * date; an "Altijd" moment without one gets a new page Ingepland. Null when nothing changes.
     */
    suspend fun move(m: CalMoment, day: LocalDate, time: String?, minutes: Int? = null): (suspend () -> Unit)? {
        val r = m.routine
        val page = m.log?.takeIf { it.state == "planned" }
        if (page == null) {
            if (m.day == day.toString() && m.time == time && minutes == null) return null
            return plan(r, day, time, minutes)
        }
        val next = page.copy(day = day.toString(), time = time, minutes = if (time == null) null else minutes ?: page.minutes ?: minutes(r))
        if (next == page) return null
        writeLog(r, page, next)
        return { writeLog(r, _state.value.logs.firstOrNull { it.id == page.id } ?: next, page) }
    }

    /** Moves the page Ingepland [page] of [routine] to start at [start] and end at [end] (a block it is in moved). */
    suspend fun movePage(routine: Routine, page: RoutineLog, start: Long, end: Long) {
        val at = java.time.Instant.ofEpochMilli(start).atZone(zone())
        val next = page.copy(day = at.toLocalDate().toString(), time = nowTime(at.toLocalDateTime()), minutes = ((end - start) / 60_000L).toInt().coerceAtLeast(1))
        if (next != page) writeLog(routine, page, next)
    }

    /**
     * A block holding routines [ids] (its lines' page ids) moved from [oldStart] to [start]..[end]:
     * the pages Ingepland of those routines that started at the old start get the new times
     * ([Routines.followBlock]; redesign step 3, "Routines in a block").
     */
    suspend fun followBlock(ids: List<String>, oldStart: Long, start: Long, end: Long) {
        for (page in Routines.followBlock(_state.value.logs, ids, oldStart, zone())) {
            val r = _state.value.list.firstOrNull { Routines.pageKey(it.id) == Routines.pageKey(page.routine) } ?: continue
            movePage(r, page, start, end)
        }
    }

    /** Uit de kalender: its page Ingepland is archived. Null when there is none. */
    suspend fun unplan(m: CalMoment): (suspend () -> Unit)? {
        val before = m.log?.takeIf { it.state == "planned" } ?: return null
        writeLog(m.routine, before, null)
        return { writeLog(m.routine, null, before) }
    }

    /**
     * The status of [m] as the routine screen sets it (as a task's status): Gedaan, Overgeslagen, or
     * back to Nog te doen ("open": the page done or skipped goes, or is Ingepland again when it was a
     * plan). Without a moment it is the moment now. Null when nothing changes.
     */
    suspend fun setState(routine: Routine, m: CalMoment?, state: String): (suspend () -> Unit)? {
        if (m == null) {
            if (state == "open") return null
            val now = now()
            if (routine.isCount) return if (state == "done") tick(routine) else null
            if (state == "done") Routines.planToUseUp(routine, _state.value.all, now, settings().weekStart)?.let { plan ->
                val after = usedUp(plan, "done", now)
                val id = writeLog(routine, plan, after)
                return undoOf(routine, plan, after, id)
            }
            val after = RoutineLog("", routine.key, now.toLocalDate().toString(), nowTime(now), state, 1)
            val id = writeLog(routine, null, after)
            return undoOf(routine, null, after, id)
        }
        if (state == "open") {
            val page = m.log?.takeIf { it.state != "planned" } ?: return null
            writeLog(routine, page, null)
            return { writeLog(routine, null, page) }
        }
        return tickMoment(m, state)
    }

    /**
     * Gedaan ([state] "done") or Overslaan ("skipped") on calendar moment [m]: its page Ingepland is
     * used up (Gedaan with the tick-off's date, or Overgeslagen); a moment without one uses up the
     * period's plan for Gedaan ([Routines.planToUseUp]), else gets a new page. A per-day count
     * routine's planned moment counts as one more. Null when nothing changes.
     */
    suspend fun tickMoment(m: CalMoment, state: String): (suspend () -> Unit)? {
        val r = m.routine
        val now = now()
        val before = m.log
        if (before?.state == state) return null
        if (before?.state == "planned") {
            val after = usedUp(before, state, now)
            val id = writeLog(r, before, after)
            return undoOf(r, before, after, id)
        }
        if (r.isCount && r.period == "day") return if (state == "done") tick(r) else null
        if (before == null && state == "done") Routines.planToUseUp(r, _state.value.all, now, settings().weekStart)?.let { plan ->
            val after = usedUp(plan, "done", now)
            val id = writeLog(r, plan, after)
            return undoOf(r, plan, after, id)
        }
        val after = (before ?: RoutineLog("", r.key, m.day, m.time, state, 1)).copy(state = state)
        val id = writeLog(r, before, after)
        return undoOf(r, before, after, id)
    }

    /**
     * Ticks off [routine] for what Health Connect logged ([units], from [HealthLinks.units], not
     * counted before): each unit first uses up the period's plan as a manual Gedaan
     * ([Routines.planToUseUp]); otherwise a count routine gets one more on the unit's day, a
     * fixed-moment one gets the day's first open moment done (a unit without an open moment changes
     * nothing). Each page keeps the units' ids and is named after the last one ([label]). Returns
     * each write with its undo. Throws [RoutineWriteException] (the writes before it stay).
     */
    suspend fun autoTick(routine: Routine, units: List<HcUnit>, label: (HcUnit) -> String): List<AutoTick> {
        if (units.isEmpty() || routine.paused) return emptyList()
        try {
            ensureHcColumn(log = true)
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        val done = mutableListOf<AutoTick>()
        // As a manual Gedaan, a unit first uses up the period's plan (a page Ingepland, redesign step 3).
        suspend fun useUp(u: HcUnit, plan: RoutineLog) {
            val after = hcDone(plan, u, label(u))
            val id = writeLog(routine, plan, after)
            done += AutoTick(routine, listOf(u), label(u), undoOf(routine, plan, after, id))
        }
        if (routine.isCount) {
            for ((day, us) in units.groupBy { it.day }) {
                val rest = mutableListOf<HcUnit>()
                for (u in us) {
                    val plan = Routines.planToUseUp(routine, _state.value.logs, hcMoment(u.day), settings().weekStart)
                    if (plan != null) useUp(u, plan) else rest += u
                }
                if (rest.isEmpty()) continue
                // Not onto a plan used up just now: its undo would take these units along.
                val before = if (rest.size < us.size) null else Routines.dayEntry(routine, day, _state.value.logs)
                val base = before ?: RoutineLog("", routine.key, day.toString(), null, "done", 0)
                val after = base.copy(count = base.count + rest.size, hc = base.hc + rest.map { it.key }, label = label(rest.last()))
                val id = writeLog(routine, before, after)
                done += AutoTick(routine, rest, label(rest.last()), undoOf(routine, before, after, id))
            }
            return done
        }
        for (u in units) {
            val m = HealthLinks.openMoment(routine, u.day, _state.value.all, now()) ?: continue
            val plan = m.log?.takeIf { it.state == "planned" }
                ?: if (m.log == null) Routines.planToUseUp(routine, _state.value.logs, hcMoment(u.day), settings().weekStart) else null
            if (plan != null) {
                useUp(u, plan)
                continue
            }
            val before = m.log
            val after = (before ?: RoutineLog("", routine.key, u.day.toString(), m.time, "done", 1)).copy(state = "done", hc = before?.hc.orEmpty() + u.key, label = label(u))
            val id = writeLog(routine, before, after)
            done += AutoTick(routine, listOf(u), label(u), undoOf(routine, before, after, id))
        }
        return done
    }

    /** The moment a Health Connect unit of [day] counts at: now when it is today, else the end of that day (its period). */
    private fun hcMoment(day: LocalDate): LocalDateTime = now().let { if (it.toLocalDate() == day) it else day.atTime(23, 59) }

    /**
     * Page Ingepland [plan] used up by Health Connect unit [u]: Gedaan with the unit's ids and name.
     * Today it gets the time of the tick-off, as a manual Gedaan; a unit of an earlier day keeps the
     * plan's time when the plan was on that day.
     */
    private fun hcDone(plan: RoutineLog, u: HcUnit, name: String): RoutineLog {
        val now = now()
        val base = if (u.day == now.toLocalDate()) usedUp(plan, "done", now)
        else plan.copy(state = "done", day = u.day.toString(), time = plan.time.takeIf { plan.day == u.day.toString() }, minutes = null, count = 1)
        return base.copy(hc = plan.hc + u.key, label = name)
    }

    /** Notion pages of account [acct] that can hold the two new databases. */
    suspend fun pages(acct: String, query: String): List<DatabaseHit> = backend.searchPages(acct, query)

    /** Notion databases of account [acct] to pick as the routines or log database. */
    suspend fun databases(acct: String, query: String): List<DatabaseHit> = backend.searchDatabases(acct, query)

    /** The properties database [db] lacks to be the log ([log] true) or the routines database; empty when it fits. */
    suspend fun missing(acct: String, db: String, log: Boolean): List<String> = Routines.missingProps(log, backend.props(acct, db), appVocab())

    /** "Databases aanmaken in Notion": both databases under page [parent] of account [acct], then chosen. Throws [RoutineWriteException]. */
    suspend fun createDatabases(acct: String, parent: String, title: String, logTitle: String) {
        try {
            // Made in the app's language ([RoutineNames]).
            val v = appVocab()
            val db = backend.createDatabase(acct, parent, title, Routines.routinesDbProps(v))
            val log = backend.createDatabase(acct, parent, logTitle, Routines.logDbProps(db.id, v))
            updateSettings { it.copy(routines = RoutinesConf(acct, db.id, log.id, db.title, log.title, raw = it.routines?.raw ?: JsonObject(emptyMap()))) }
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        load()
    }

    /**
     * Chooses (or with null clears) the routines ([log] false) or log database. A database of another
     * Notion account clears the other one: both must be in one workspace.
     */
    suspend fun choose(log: Boolean, hit: DatabaseHit?, acct: String) {
        updateSettings { s ->
            val cur = s.routines ?: RoutinesConf(acct)
            val keep = cur.acct == acct
            var next = RoutinesConf(acct, if (keep) cur.db else null, if (keep) cur.log else null, if (keep) cur.dbTitle else "", if (keep) cur.logTitle else "", raw = cur.raw)
            next = if (log) next.copy(log = hit?.id, logTitle = hit?.title.orEmpty()) else next.copy(db = hit?.id, dbTitle = hit?.title.orEmpty())
            s.copy(routines = next.takeIf { it.db != null || it.log != null })
        }
        load()
    }

    /** Loskoppelen: no routines databases any more (the Notion pages stay). */
    suspend fun disconnect() {
        updateSettings { it.copy(routines = null) }
        load()
    }
}
