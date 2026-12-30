package to.wim.planner.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.api.DatabaseHit
import to.wim.planner.data.api.NotionClient
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.RoutineCat
import to.wim.planner.data.model.RoutineEvents
import to.wim.planner.data.model.RoutinePlace
import to.wim.planner.data.model.HcUnit
import to.wim.planner.data.model.HealthLinks
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.model.RoutineLogList
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutineNames
import to.wim.planner.data.model.RoutinesConf
import to.wim.planner.data.model.RoutinesCache
import to.wim.planner.data.model.RoutineSource
import to.wim.planner.data.model.RoutineSources
import to.wim.planner.data.model.SeriesEvent
import to.wim.planner.data.model.SeriesHistory
import to.wim.planner.data.model.SeriesSeen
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
import java.util.concurrent.ConcurrentHashMap

/** Where routines are read from and written to: the person's own Notion ([NotionRoutines]) or the demo's memory. */
interface RoutineBackend {
    suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?): List<JsonObject>

    suspend fun create(acct: String, db: String, props: JsonObject): JsonObject

    suspend fun update(acct: String, id: String, props: JsonObject)

    suspend fun archive(acct: String, id: String)

    /** An archived page comes back as it was. */
    suspend fun restore(acct: String, id: String)

    /** One page as Notion has it now; null when it can't be read. */
    suspend fun page(acct: String, id: String): JsonObject? = null

    suspend fun searchPages(acct: String, query: String): List<DatabaseHit>

    suspend fun searchDatabases(acct: String, query: String): List<DatabaseHit>

    /** A database's properties: name and type. */
    suspend fun props(acct: String, db: String): List<Pair<String, String>>

    suspend fun createDatabase(acct: String, parent: String, title: String, props: JsonObject): DatabaseHit

    /** Adds columns to a database (those already there stay). */
    suspend fun addProps(acct: String, db: String, props: JsonObject)
}

/** How long the log is merged from changed pages before it is read whole again (an older page that was removed then leaves). */
const val LOG_FULL_MS = 6 * 60 * 60_000L

/** Read again from a little before the last load: Notion's edit times are per minute. */
private const val LOG_MARGIN_MS = 2 * 60_000L

/** Routines in Notion. */
class NotionRoutines(private val notion: NotionClient) : RoutineBackend {
    override suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?) = notion.account(acct).query(db, filter, sorts, maxPages = 20)

    override suspend fun create(acct: String, db: String, props: JsonObject) = notion.account(acct).createPage(db, props)

    override suspend fun update(acct: String, id: String, props: JsonObject) {
        notion.account(acct).updatePage(id, props)
    }

    override suspend fun archive(acct: String, id: String) = notion.account(acct).archivePage(id)

    override suspend fun restore(acct: String, id: String) = notion.account(acct).restorePage(id)

    override suspend fun page(acct: String, id: String) = notion.account(acct).page(id)

    override suspend fun searchPages(acct: String, query: String) = notion.account(acct).searchPages(query)

    override suspend fun searchDatabases(acct: String, query: String) = notion.account(acct).searchDatabases(query)

    override suspend fun props(acct: String, db: String) = notion.account(acct).schema(db).props.map { it.name to it.type }

    override suspend fun createDatabase(acct: String, parent: String, title: String, props: JsonObject) = notion.account(acct).createDatabase(parent, title, props)

    override suspend fun addProps(acct: String, db: String, props: JsonObject) = notion.account(acct).addProps(db, props)
}

/**
 * Routines kept in memory: the demo mode of the emulator tests and the unit tests. Understands the
 * few filters the store sends (a moment on or after a day, a relation that contains a page).
 */
class MemoryRoutines(private val parents: List<DatabaseHit> = listOf(DatabaseHit("page1", "Thuis"))) : RoutineBackend {
    val pages = LinkedHashMap<String, Pair<String, JsonObject>>()
    val databases = LinkedHashMap<String, Pair<String, JsonObject>>()
    private var next = 0

    /** A new page; [created] is its created_time (Notion sets it on every page; the demo picks one). */
    fun add(db: String, props: JsonObject, created: String? = null): JsonObject {
        val id = "%032d".format(++next)
        val page = JsonObject(
            mapOf("id" to JsonPrimitive(id), "url" to JsonPrimitive("https://www.notion.so/$id"), "properties" to props) +
                (if (created != null) mapOf("created_time" to JsonPrimitive(created)) else emptyMap()),
        )
        pages[id] = db to page
        return page
    }

    override suspend fun query(acct: String, db: String, filter: JsonElement?, sorts: JsonElement?): List<JsonObject> {
        // A changed-since filter ([Routines.logChangedFilter]): its first part; every page counts as changed.
        val f = (filter as? JsonObject)?.let { it.a("and").firstOrNull() as? JsonObject ?: it }
        val prop = f.s("property").orEmpty()
        val after = f.o("date").s("on_or_after")
        val contains = f.o("relation").s("contains")?.replace("-", "")
        return pages.values.filter { it.first == db }.map { it.second }.filter { page ->
            val p = page.o("properties")
            (after == null || p.o(prop).o("date").s("start").orEmpty().take(10) >= after) &&
                (contains == null || p.o(prop).a("relation").any { (it as? JsonObject).s("id")?.replace("-", "") == contains })
        }
    }

    override suspend fun create(acct: String, db: String, props: JsonObject) = add(db, props, java.time.Instant.now().toString())

    override suspend fun update(acct: String, id: String, props: JsonObject) {
        val (db, page) = pages[id] ?: throw ApiException(null, 404, "not found")
        pages[id] = db to JsonObject(page + ("properties" to JsonObject(page.o("properties").orEmpty() + props)))
    }

    override suspend fun archive(acct: String, id: String) {
        pages.remove(id)?.let { trash[id] = it }
    }

    private val trash = LinkedHashMap<String, Pair<String, JsonObject>>()

    override suspend fun restore(acct: String, id: String) {
        pages[id] = trash.remove(id) ?: throw ApiException(null, 404, "not found")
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
}

/**
 * Google Calendar for routines ([RoutineEvents]): the planned moments are events. Each call throws
 * when Google refuses it; [reload] reads the calendars again (a series written or deleted).
 */
interface RoutineCalendar {
    /**
     * Writes a new event; one with a fixed id (a series) that exists already is brought back and
     * updated. With [keep] one that is still there stays as it is, and one deleted since the routine
     * was last changed ([edited]) stays deleted (null then, [RoutineEvents.staysDeleted]).
     */
    suspend fun insert(cal: String, body: JsonObject, series: Boolean = false, keep: Boolean = false, edited: String = ""): CalEvent?

    suspend fun patch(cal: String, id: String, body: JsonObject): CalEvent?

    /** Deletes an event (one already gone is fine). */
    suspend fun delete(cal: String, id: String)

    /**
     * What the series [id] held up to [until], to keep its past when it changes; null when there is
     * none, or without a connection to read it (the change then goes on without it; [strict]: it fails).
     */
    suspend fun history(cal: String, id: String, until: Long, strict: Boolean): SeriesHistory?

    /** The Google accounts signed in here. */
    fun emails(): Set<String> = emptySet()

    /** Brings the settings up to date with the server; false when that failed. */
    suspend fun pull(): Boolean = false

    /** When event [id] was last changed (epoch ms); null when it is gone. */
    suspend fun changedAt(cal: String, id: String): Long? = null

    suspend fun reload()
}

/**
 * What the Routines tab shows: the routines, their log of the last [Routines.LOG_DAYS] days (Notion
 * pages), the planned moments Google Calendar holds ([events], as log entries) and how loading went.
 */
data class RoutinesState(
    val list: List<Routine> = emptyList(),
    val logs: List<RoutineLog> = emptyList(),
    val loading: Boolean = false,
    /** Why the last load failed (offline or the service's message); null when it worked. */
    val error: LoadError? = null,
    val loaded: Boolean = false,
    /** The planned moments in Google Calendar ([RoutineEvents.eventLogs]). */
    val events: List<RoutineLog> = emptyList(),
    /** The categories' settings (settings `routines.cats`). */
    val cats: Map<String, RoutineCat> = emptyMap(),
    /** The projects, for the categories they hold ([RoutineEvents.routineProject]). */
    val projects: List<Project> = emptyList(),
    /** Shown from the offline copy ([RoutineStore.restore]) and not loaded from Notion since. */
    val cached: Boolean = false,
) {
    /** The routines are here to tick off, also when the last reload failed: a tick then doesn't wait for a whole load. */
    val usable: Boolean get() = loaded && (error == null || list.isNotEmpty())

    /** The log with the planned moments of Google Calendar in it: what every rule reads. */
    val all: List<RoutineLog> by lazy { RoutineLogList.of(RoutineEvents.withEventLogs(logs, events)) }

    /** The routines whose "Altijd inplannen" moments come from Google as repeating events. */
    val series: Set<String> by lazy { RoutineEvents.seriesRoutines(list, cats, projects) }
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
 */
class RoutineStore(
    private val backend: RoutineBackend,
    private val settings: () -> PlannerSettings,
    private val updateSettings: ((PlannerSettings) -> PlannerSettings) -> Unit,
    /** Whether Notion account [acct] is this user's: signed in, or its sign-in expired. */
    private val connected: (String) -> Boolean,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Google Calendar, where planned moments are events; null: none (planning is refused). */
    var calendar: RoutineCalendar? = null,
    /** Whether the page with this id is still in the offline queue. */
    private val waits: (String) -> Boolean = { Outbox.isTempId(it) },
    /** Whether a change of the page with this id has not reached Notion yet. */
    private val unsent: (String) -> Boolean = { Outbox.isTempId(it) },
    /** The pages with a change in the offline queue: id to "create", "update" or "delete". */
    private val queued: () -> Map<String, String> = { emptyMap() },
) {
    private val _state = MutableStateFlow(RoutinesState())
    val state: StateFlow<RoutinesState> = _state.asStateFlow()

    private var temp = 0

    /**
     * What one pair of databases uses (Wim, 2026-12-16: a project can have several): the names of its
     * columns ([RoutineNames]) and which optional columns it has (Health Connect, Categorie, Duur,
     * Eerdere schema's, the supply columns), read once per pair.
     */
    private class Db(
        val conf: RoutinesConf,
        val db: to.wim.planner.data.model.RoutineVocab,
        val log: to.wim.planner.data.model.RoutineVocab,
        var hc: Boolean = false,
        var hcLog: Boolean = false,
        var category: Boolean = false,
        var supply: Boolean = false,
        var minutes: Boolean = false,
        var history: Boolean = false,
    )

    private val dbs = HashMap<String, Db>()

    private fun appVocab() = RoutineNames.forLang(AppLanguage.resolve(settings().lang, Locale.getDefault()))

    private suspend fun names(c: RoutinesConf): Db {
        val key = "${c.db}|${c.log}"
        dbs[key]?.let { return it }
        val cols = backend.props(c.acct, c.db!!).map { it.first }
        val db = RoutineNames.detect(false, cols, appVocab())
        val log = RoutineNames.detect(true, backend.props(c.acct, c.log!!).map { it.first }, db)
        return Db(c, db, log, category = db.props.category in cols, supply = db.props.supply.all { it in cols }, minutes = db.props.minutes in cols, history = db.props.history in cols).also { dbs[key] = it }
    }

    /**
     * Looks again whether the routines database has the optional columns this phone has not seen: a
     * "no" from its first read may be long ago (audit 2026-12-22, round 14). No answer: as known.
     */
    private suspend fun recheckColumns(d: Db) {
        if (d.category && d.supply && d.minutes && d.history && d.hc) return
        val cols = soon { backend.props(d.conf.acct, d.conf.db!!).map { it.first } } ?: return
        d.category = d.category || d.db.props.category in cols
        d.supply = d.supply || d.db.props.supply.all { it in cols }
        d.minutes = d.minutes || d.db.props.minutes in cols
        d.history = d.history || d.db.props.history in cols
        d.hc = d.hc || d.db.props.hc in cols
    }

    /**
     * Without `options`: an empty list would tell Notion to remove every category a column that is
     * there already has, from all routines (audit 2026-12-22, round 14).
     */
    private suspend fun ensureCatColumn(d: Db) {
        if (d.category) return
        backend.addProps(d.conf.acct, d.conf.db!!, JsonObject(mapOf(d.db.props.category to jsonOf("select" to emptyMap<String, Any>()))))
        d.category = true
    }

    private suspend fun ensureMinutesColumn(d: Db) {
        if (d.minutes) return
        backend.addProps(d.conf.acct, d.conf.db!!, JsonObject(mapOf(d.db.props.minutes to jsonOf("number" to emptyMap<String, Any>()))))
        d.minutes = true
    }

    private suspend fun ensureHistoryColumn(d: Db) {
        if (d.history) return
        backend.addProps(d.conf.acct, d.conf.db!!, JsonObject(mapOf(d.db.props.history to jsonOf("rich_text" to emptyMap<String, Any>()))))
        d.history = true
    }

    private suspend fun ensureSupplyColumns(d: Db) {
        if (d.supply) return
        backend.addProps(d.conf.acct, d.conf.db!!, Routines.supplyDbProps(d.db))
        d.supply = true
    }

    /**
     * The routine and log pages written while a load runs (how many writes go on, and the number of
     * the last one that ended): that load may have read them from before (audit 2026-12-22, round 10).
     */
    private class Write(var going: Int = 0, var ended: Long = 0)

    private val writes = HashMap<String, Write>()
    private var writeCount = 0L

    /** Notes that page [id] is being written; [written] ends it. */
    private fun writing(id: String) {
        synchronized(writes) { writes.getOrPut(id) { Write() }.going++ }
    }

    private fun written(id: String) {
        synchronized(writes) { writes.getOrPut(id) { Write() }.let { it.going--; it.ended = ++writeCount } }
    }

    private fun writtenSince(from: Long): Set<String> = synchronized(writes) { writes.filterValues { it.going > 0 || it.ended > from }.keys.toSet() }

    /** One tick, and one stock change, of a routine at a time: each counts on from the one before it. */
    private val tickTurns = ConcurrentHashMap<String, Mutex>()
    private val stockTurns = ConcurrentHashMap<String, Mutex>()

    private fun ConcurrentHashMap<String, Mutex>.of(routine: Routine): Mutex = getOrPut(routine.key) { Mutex() }

    /**
     * Changes [routine]'s stock by [delta] (shown at once, back on failure). On the stock Notion has
     * now: another device may have used or filled it up since the last load (audit 2026-12-22, round
     * 10). On the one known here when that can't be told within 4 s or a change of it waits here.
     * Throws [RoutineWriteException].
     */
    private suspend fun changeStock(routine: Routine, delta: Double) = stockTurns.of(routine).withLock {
        val c = conf(routine) ?: return@withLock
        val id = routine.id ?: return@withLock
        val known = _state.value.list.firstOrNull { it.id == id }?.supply?.stock ?: return@withLock
        fun put(fn: (Double) -> Double) = setList { list -> list.map { r -> if (r.id == id && r.supply != null) r.copy(supply = r.supply.copy(stock = Math.round(fn(r.supply.stock) * 100) / 100.0)) else r } }
        writing(id)
        put { it + delta }
        try {
            val d = names(c)
            val there = if (unsent(id)) null else soon { backend.page(c.acct, id)?.let { Routines.fromPage(it, d.db).supply?.stock } }
            // Counted here, not read back from the list: a load may have emptied that meanwhile.
            val stock = Math.round(((there ?: known) + delta) * 100) / 100.0
            put { stock }
            backend.update(c.acct, id, JsonObject(mapOf(d.db.props.stock to jsonOf("number" to stock))))
        } catch (e: Exception) {
            put { it - delta }
            throw RoutineWriteException(e)
        } finally {
            written(id)
        }
    }

    /**
     * [routine] as Notion has it now; as it is known here when that can't be told within 4 s or a
     * change of it waits here, null when it is deleted. A copy of before a change on another device
     * would undo that change in the calendar (audit 2026-12-22, round 11).
     */
    private suspend fun freshRoutine(routine: Routine): Routine? {
        val id = routine.id ?: return routine
        val c = conf(routine) ?: return routine
        if (unsent(id)) return routine
        val page = soon { backend.page(c.acct, id) } ?: return routine
        if (page.b("archived") == true || page.b("in_trash") == true) return null
        val db = runCatching { names(c).db }.getOrNull() ?: return routine
        return Routines.fromPage(page, db, zone()).copy(source = routine.source, projectId = routine.projectId)
    }

    /** What [read] gives within 4 s, else null: a check that doesn't hold up the write for long. */
    private suspend fun <T> soon(read: suspend () -> T?): T? = withTimeoutOrNull(4_000) {
        var out: T? = null
        each { out = read() }
        out
    }

    /** A tick-off uses some of the supply, undoing or skipping it gives that back ([Routines.stockDelta]). */
    private suspend fun spendStock(routine: Routine, before: RoutineLog?, after: RoutineLog?, day: LocalDate) {
        val now = _state.value.list.firstOrNull { it.id == routine.id } ?: routine
        val delta = Routines.stockDelta(now, before, after, day.toString())
        if (delta == 0.0) return
        // A failed stock write puts the stock shown back and keeps the log change (the next load shows Notion's stock).
        runCatching { changeStock(now, delta) }
    }

    /** Aangevuld: one pack more in [routine]'s supply. Returns its undo, or null without a pack size. Throws [RoutineWriteException]. */
    suspend fun restock(routine: Routine, amount: Double? = null): (suspend () -> Unit)? {
        val now = _state.value.list.firstOrNull { it.id == routine.id } ?: routine
        val next = (if (amount == null) Routines.restocked(now) else Routines.restocked(now, amount)) ?: return null
        val delta = next - now.supply!!.stock
        changeStock(now, delta)
        return { changeStock(now, -delta) }
    }

    private suspend fun ensureHcColumn(d: Db, log: Boolean) {
        if (if (log) d.hcLog else d.hc) return
        val c = d.conf
        val hc = JsonObject(mapOf((if (log) d.log.log.hc else d.db.props.hc) to jsonOf("rich_text" to emptyMap<String, Any>())))
        backend.addProps(c.acct, if (log) c.log!! else c.db!!, hc)
        if (log) d.hcLog = true else d.hc = true
    }

    /** The pairs of databases the projects' routines come from ([RoutineSources.pairs]), signed in. */
    private fun pairs(): List<RoutinesConf> = RoutineSources.pairs(settings()).filter { connected(it.acct) }

    /** The databases [routine] lives in: its own, else (a new one) its project's first ([Routine.source]). */
    private fun conf(routine: Routine): RoutinesConf? {
        val all = RoutineSources.pairs(settings())
        all.firstOrNull { "${it.db}|${it.log}" == routine.source }?.let { return it }
        val own = RoutineSources.of(settings()).firstOrNull { it.project.id == routine.projectId && it.source.ready }?.source?.conf()
        return own ?: all.firstOrNull()
    }

    /** The categories' settings (`routines.cats`). */
    private fun cats(): Map<String, RoutineCat> = settings().routines?.cats.orEmpty()

    /** A project has both databases of a routine source and their Notion account is connected (its sign-in may have expired). */
    fun ready(): Boolean = pairs().isNotEmpty()

    fun now(): LocalDateTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(clock()), zone())

    private fun setLogs(fn: (List<RoutineLog>) -> List<RoutineLog>) = _state.update { it.copy(logs = fn(it.logs)) }

    private fun setList(fn: (List<Routine>) -> List<Routine>) = _state.update { it.copy(list = fn(it.list)) }

    private fun swapLog(id: String, next: RoutineLog?) = setLogs { logs -> if (next == null) logs.filter { it.id != id } else logs.map { if (it.id == id) next else it } }

    /** The databases the routines shown come from ("<db>|<log>"); "" while none are chosen. */
    private fun dbKey(): String = pairs().joinToString(",") { "${it.db}|${it.log}" }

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
        fun lang(v: to.wim.planner.data.model.RoutineVocab) = RoutineNames.VOCABS.entries.firstOrNull { it.value == v }?.key
        val cache = RoutinesCache(
            key = key,
            list = s.list.filter { real(it.id) },
            logs = s.logs.filter { real(it.id) },
            dbs = pairs().mapNotNull { c -> dbs["${c.db}|${c.log}"]?.let { d -> "${c.db}|${c.log}" to to.wim.planner.data.model.RoutinesCacheDb(lang(d.db), lang(d.log), d.hc, d.hcLog, d.category, d.supply, d.minutes, d.history) } }.toMap(),
            // A pair that couldn't be read has older routines in the copy: the next start reads everything.
            logFullAt = if (unread.isEmpty()) logFullAt else 0,
            logReadAt = if (unread.isEmpty()) logReadAt else 0,
            logFrom = logFrom,
        )
        return PlannerJson.encodeToString(RoutinesCache.serializer(), cache)
    }

    /** Opens with the routines of the offline copy [text] ([snapshot]), when they are of the databases chosen now. */
    fun restore(text: String?) {
        if (text.isNullOrEmpty() || _state.value.loaded) return
        val c = runCatching { PlannerJson.decodeFromString(RoutinesCache.serializer(), text) }.getOrNull() ?: return
        val key = dbKey()
        if (key.isEmpty() || c.key != key) return
        shownKey = key
        // The column names came with the copy: a tick-off needs no read of Notion first. A copy from
        // before several pairs (one pair, its fields on the copy itself) counts for that pair.
        val one = to.wim.planner.data.model.RoutinesCacheDb(c.dbLang, c.logLang, c.hc, c.hcLog, c.category, c.supply, c.minutes, c.history)
        val saved = c.dbs.ifEmpty { if (c.dbLang != null && !key.contains(',')) mapOf(key to one) else emptyMap() }
        for (conf in pairs()) {
            val k = "${conf.db}|${conf.log}"
            val d = saved[k] ?: continue
            val db = RoutineNames.VOCABS[d.dbLang] ?: continue
            val log = RoutineNames.VOCABS[d.logLang] ?: continue
            dbs[k] = Db(conf, db, log, d.hc, d.hcLog, d.category, d.supply, d.minutes, d.history)
        }
        _state.update { it.copy(list = c.list, logs = c.logs, loading = false, error = null, loaded = true, cats = cats(), projects = settings().projects, cached = true) }
        // The copy was up to date then: the first load reads only what changed since.
        logFullAt = c.logFullAt
        logReadAt = c.logReadAt
        logFrom = c.logFrom
    }

    /** When the log was last read whole, and when the last load started: the next loads read only what changed since ([Routines.logChangedFilter]). */
    private var logFullAt = 0L
    private var logReadAt = 0L

    /** The pairs of databases ("<db>|<log>") the last load couldn't read: their routines and log are the ones of before. */
    private var unread: Set<String> = emptySet()

    /** The first day of the log that is loaded ("yyyy-MM-dd"), null before the first load. */
    private var logFrom: String? = null

    /** Whether the whole [Routines.LOG_DAYS] are wanted (a routine's stats, the calendar far back), else only [Routines.recentFrom]. */
    private var history = false

    /** The routine stats or days far back are shown: loads the log of all [Routines.LOG_DAYS] days once. */
    suspend fun needHistory() = historyTurn.withLock {
        // Also with a kept copy that goes back far enough: the next load doesn't shorten it.
        history = true
        if (historyLoaded()) return@withLock
        if (_state.value.loaded && ready()) load()
    }

    /** One load of the whole log at a time: whoever asks while it runs waits for it (audit 2026-12-22, round 15). */
    private val historyTurn = Mutex()

    /** Whether the log of all [Routines.LOG_DAYS] days is there. */
    fun historyLoaded(): Boolean = dbKey() == shownKey && covers(now().toLocalDate())

    private fun covers(today: java.time.LocalDate): Boolean = logFrom?.let { it <= today.minusDays(Routines.LOG_DAYS).toString() } == true

    /** Whether [day] lies before the log that is loaded (or will be): its moments need [needHistory]. */
    fun beforeLog(day: java.time.LocalDate): Boolean = !history && day < Routines.recentFrom(now().toLocalDate())

    /**
     * Loads the routines and their log. The routines are read whole (a short list); the log of
     * [Routines.LOG_DAYS] days (thousands of pages) only on the first load, with [full] (pull to
     * refresh) and once every [LOG_FULL_MS]; in between only the log pages changed since the last
     * load are read and merged in.
     */
    suspend fun load(full: Boolean = false) {
        val pairs = pairs()
        if (pairs.isEmpty()) {
            // The same databases linked again later: read whole, nothing of them is here any more.
            shownKey = ""
            logFrom = null
            _state.update { RoutinesState(loaded = true, events = it.events) }
            return
        }
        val key = dbKey()
        // Other databases than the ones shown: what is shown goes.
        val was = _state.value
        val others = key != shownKey
        if (others) _state.update { RoutinesState(loading = true, events = it.events) } else _state.update { it.copy(loading = true, error = null) }
        val today = now().toLocalDate()
        // The calendar, the drawer and the tabs' periods need a few weeks; the 120 days only the stats (Wim, 2026-12-16).
        val whole = history
        val from = (if (whole) today.minusDays(Routines.LOG_DAYS) else Routines.recentFrom(today)).toString()
        val covered = logFrom?.let { it <= from } == true
        // As this load begins: another one that runs meanwhile may change it.
        val missed = if (others) emptySet() else unread
        val partial = !full && key == shownKey && was.loaded && (was.error == null || missed.isNotEmpty()) &&
            logReadAt > 0 && clock() - logFullAt < LOG_FULL_MS && covered
        shownKey = key
        if (others) {
            logFrom = null
            unread = emptySet()
        }
        val startedAt = clock()
        val from0 = synchronized(writes) { writeCount }
        val queuedBefore = queued()
        try {
            // Notion keeps the edit time per minute: a margin so a change made while the last load ran is read again.
            val since = java.time.Instant.ofEpochMilli(logReadAt - LOG_MARGIN_MS).toString()
            val sources = RoutineSources.of(settings())
            val list = ArrayList<Routine>()
            val loaded = ArrayList<RoutineLog>()
            // Every pair of databases once; each routine gets the project of the source that takes it.
            // One that can't be read (deleted, no longer shared) leaves the others up to date.
            val failed = LinkedHashMap<String, Exception>()
            // Read whole in a partial load: what the load before missed.
            val again = ArrayList<RoutineLog>()
            suspend fun readPair(c: RoutinesConf, pair: String, partial: Boolean) {
                val d = names(c)
                val pages = backend.query(c.acct, c.db!!, null, null)
                val logPages = backend.query(c.acct, c.log!!, if (partial) Routines.logChangedFilter(from, since, d.log, today) else Routines.logFilter(from, d.log), Routines.logSorts(d.log))
                d.hc = pages.any(Routines::hasHcColumn)
                // Only the changed pages: none says nothing about the column.
                if (!partial || logPages.isNotEmpty()) d.hcLog = logPages.any(Routines::hasHcColumn)
                // Reading thousands of pages takes a while: not on the thread that draws the screen.
                withContext(Dispatchers.Default) {
                    list += pages.filter { it.b("archived") != true }.map { Routines.fromPage(it, d.db, zone()) }.filter { it.name.isNotEmpty() }
                        .mapNotNull { r -> RoutineSources.projectOf(sources, pair, r.category)?.let { p -> r.copy(source = pair, projectId = p.id) } }
                    (if (partial) loaded else again) += logPages.filter { it.b("archived") != true }.mapNotNull { Routines.logFromPage(it, d.log) }
                }
            }
            for (c in pairs) {
                val pair = "${c.db}|${c.log}"
                try {
                    readPair(c, pair, partial && pair !in missed)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed[pair] = e
                }
            }
            if (dbKey() != key) {
                _state.update { it.copy(loading = false) }
                return
            }
            if (failed.size == pairs.size) throw failed.values.first()
            val reread = if (partial) missed - failed.keys else emptySet()
            // The whole log came in meanwhile: this shorter one doesn't replace it.
            if (!whole && history && covers(today)) {
                _state.update { it.copy(loading = false) }
                return
            }
            logReadAt = startedAt
            if (!partial) logFullAt = startedAt
            logFrom = from
            // A tick-off that waits in the offline queue stays until it is sent.
            // The merge and the comparison off the drawing thread too; done again here only when a tick came in meanwhile.
            fun held(here: List<String>) = Routines.heldPages(queuedBefore.toList() + queued().toList(), here.toSet())
            fun next(st: RoutinesState): List<RoutineLog> {
                val source = st.list.associate { r -> r.key to r.source }
                val sent = st.logs.filter { l -> !Outbox.isTempId(l.id) }
                val stays = sent.filter { l -> source[l.routine] in failed }
                val read = if (partial) {
                    val old = sent.filter { l -> source[l.routine].let { it !in failed && it !in reread } }
                    Routines.mergeLog(old, loaded, Routines.takenBack(old, loaded, today, since), from) + again + stays
                } else again + stays
                val log = if (others) read else Routines.keepWritten(read, st.logs, writtenSince(from0) + held(st.logs.map { l -> l.id })) { l -> l.id }
                val logs = Routines.keepWaitingLogs(log, st.logs, waits)
                return if (logs == st.logs) st.logs else logs
            }
            val before = _state.value
            val ready = withContext(Dispatchers.Default) { next(before) }
            _state.update {
                val all = list + it.list.filter { r -> r.source in failed }
                val now = if (others) all else Routines.keepWritten(all, it.list, writtenSince(from0) + held(it.list.mapNotNull { r -> r.id })) { r -> r.id.orEmpty() }
                RoutinesState(
                    if (now == it.list) it.list else now,
                    if (it.logs === before.logs) ready else next(it),
                    loading = false, error = failed.values.firstOrNull()?.let(::loadError), loaded = true, events = it.events, cats = cats(), projects = settings().projects,
                )
            }
            unread = failed.keys.toSet()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Stopped halfway: not a failed load.
            _state.update { it.copy(loading = false) }
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, loaded = true, error = loadError(e)) }
        }
    }

    private fun loadError(e: Exception) = LoadError(null, "Notion", (e as? ApiException)?.offline == true, e.message)

    /** Forgets everything (sign-out). */
    fun clear() {
        shownKey = ""
        _state.value = RoutinesState()
    }

    /** A routine or tick made offline got its real id: the next change goes to that page. */
    fun remap(temp: String, real: String) = _state.update { st ->
        if (st.logs.none { it.id == temp } && st.list.none { it.id == temp }) return@update st
        // The log names its routine without dashes ([Routine.key]).
        val key = temp.replace("-", "")
        st.copy(
            list = st.list.map { if (it.id == temp) it.copy(id = real) else it },
            logs = st.logs.map { if (it.id == temp) it.copy(id = real) else if (it.routine == key) it.copy(routine = real.replace("-", "")) else it },
        )
    }

    /** Writes one log change: [before] as it was (null: new), [after] as it becomes (null: gone). Returns the page id. [spendDay]: from which day on it changes the supply. */
    private suspend fun writeLog(routine: Routine, before0: RoutineLog?, after0: RoutineLog?, spendDay: LocalDate = now().toLocalDate(), back: Boolean = false): String {
        val c = conf(routine) ?: throw RoutineWriteException(IllegalStateException("routines not set up"))
        // A planned moment held by an event is no page: ticking it off makes a new page (the event stays).
        val before = before0?.takeIf { !RoutineEvents.isEventLog(it) }?.copy(event = null)
        val after = after0?.copy(event = null)
        if (before == null && after == null) return ""
        // [back]: a deleted page comes back itself, so when it was ticked off stays known.
        val id = before?.id ?: after?.id?.takeIf { back } ?: "tmp-${++temp}"
        var saved = id
        writing(id)
        when {
            before != null && after != null -> swapLog(id, after.copy(id = id))
            after != null -> setLogs { listOf(after.copy(id = id)) + it }
            else -> swapLog(id, null)
        }
        try {
            val entry = after ?: before!!
            val offset = Routines.zoneOffset(LocalDate.parse(entry.day), zone())
            val d = names(c)
            when {
                before != null && after != null -> backend.update(c.acct, id, Routines.logProps(routine, after, offset, d.log))
                back -> backend.restore(c.acct, id)
                after != null -> {
                    val page = backend.create(c.acct, c.log!!, Routines.logProps(routine, after, offset, d.log))
                    val real = page.s("id") ?: id
                    // The page's created_time is when it was ticked off ([Routines.doneTime]).
                    saved = real
                    if (real != id) writing(real)
                    // A load that ran meanwhile may have brought the new page already.
                    if (real != id) setLogs { logs -> logs.filter { it.id != real } }
                    swapLog(id, after.copy(id = real, created = page.s("created_time") ?: java.time.Instant.now().toString()))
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
        } finally {
            written(id)
            if (saved != id) written(saved)
        }
        spendStock(routine, before, after, spendDay)
        return saved
    }

    /**
     * Saves a new or changed routine; returns it as saved. [base]: the routine the form started from,
     * so only what differs from it changes ([Routines.merge]), on the routine as Notion has it now. Throws [RoutineWriteException].
     */
    suspend fun save(input: Routine, base: Routine? = null): Routine {
        val c = conf(input) ?: throw RoutineWriteException(IllegalStateException("routines not set up"))
        val pair = "${c.db}|${c.log}"
        val stored = input.id?.let { k -> _state.value.list.firstOrNull { it.id == k } }
        val r = (if (base != null && stored != null) Routines.merge(base, input, stored) else Routines.normalize(input)).copy(source = pair, projectId = input.projectId ?: RoutineSources.projectOf(RoutineSources.of(settings()), pair, input.category)?.id)
        val id = r.id
        val d = try {
            names(c).also { d ->
                recheckColumns(d)
                if (r.hc != null) ensureHcColumn(d, log = false)
                if (r.category.isNotEmpty()) ensureCatColumn(d)
                if (r.supply != null) ensureSupplyColumns(d)
                if (r.minutes != null) ensureMinutesColumn(d)
            }
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        if (id != null) {
            val known = stored ?: _state.value.list.firstOrNull { it.id == id }
            fun show(x: Routine) = setList { list -> list.map { if (it.id == id) x else it } }
            writing(id)
            show(r)
            var before = known
            var saved = r
            try {
                stockTurns.of(r).withLock {
                    if (known != null) {
                        // Null: deleted elsewhere, which the write below says.
                        val now = freshRoutine(known) ?: known
                        // A tick-off may have changed the stock shown while this one waited for its turn.
                        val on = if (now === known) _state.value.list.firstOrNull { it.id == id } ?: known else now
                        before = now
                        saved = Routines.merge(known, r, on).copy(source = r.source, projectId = r.projectId)
                        // Another schedule, paused or resumed: the one before is kept, so the past days stay as they were.
                        // Its column not made (no right to, no answer): the change itself still goes through.
                        val history = Routines.historyAfter(now, saved, _state.value.all, now().toLocalDate())
                        if (history != saved.history) {
                            if (!d.history) try {
                                ensureHistoryColumn(d)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                            }
                            if (d.history) saved = saved.copy(history = history)
                        }
                        show(saved)
                    }
                    fun props(x: Routine) = Routines.props(x, d.hc, d.db, d.category, d.supply, d.minutes, d.history)
                    val was = before?.let(::props)
                    val changed = JsonObject(props(saved).filter { (k, v) -> was?.get(k) != v })
                    if (changed.isNotEmpty()) backend.update(c.acct, id, changed)
                }
            } catch (e: Exception) {
                before?.let(::show)
                throw RoutineWriteException(e)
            } finally {
                written(id)
            }
            // "Altijd inplannen" in Google follows (a failure there leaves the routine saved).
            runCatching { syncSeries(before, saved) }
            return saved
        }
        val page = try {
            backend.create(c.acct, c.db!!, Routines.props(r, d.hc, d.db, d.category, d.supply, d.minutes, d.history))
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        val saved = r.copy(id = page.s("id"), url = page.s("url").orEmpty(), created = now().toLocalDate().toString())
        saved.id?.let(::writing)
        setList { list -> list.filter { it.id != saved.id } + saved }
        saved.id?.let(::written)
        runCatching { syncSeries(null, saved) }
        return saved
    }

    /** Deletes a routine and its whole history. Throws [RoutineWriteException]. */
    suspend fun delete(routine: Routine) {
        val c = conf(routine) ?: return
        val id = routine.id ?: return
        val before = _state.value
        writing(id)
        _state.update { s -> s.copy(list = s.list.filter { it.id != id }, logs = s.logs.filter { it.routine != routine.key }) }
        try {
            val d = names(c)
            for (p in backend.query(c.acct, c.log!!, Routines.routineLogFilter(id, d.log), null)) {
                if (p.b("archived") != true) backend.archive(c.acct, p.s("id") ?: continue)
            }
            backend.archive(c.acct, id)
        } catch (e: Exception) {
            _state.update { it.copy(list = before.list, logs = before.logs) }
            throw RoutineWriteException(e)
        } finally {
            written(id)
        }
        // The moments planned from today on leave the calendar with it (audit 2026-12-23, round 2).
        for (m in Routines.plannedAhead(routine, before.all, now().toLocalDate(), Int.MAX_VALUE)) {
            val ev = m.log?.event?.takeIf { !it.recurring } ?: continue
            runCatching { cal().delete(ev.calId, ev.id) }.onSuccess { dropEvent(ev.calId, ev.id) }
        }
        runCatching { syncSeries(routine, null) }
    }

    /**
     * Gedaan (or with [state] "skipped" Overslaan): the next moment of today, or the moment at [time]
     * when [pick] is true. A count routine gets one more today: its planned moment ([moment] its
     * screen was opened from, or today's, [Routines.countedMoment]) is then the one that is done. Returns what puts it back
     * ("Ongedaan maken"), or null when there was nothing to change. Throws [RoutineWriteException].
     */
    suspend fun tick(routine: Routine, state: String = "done", time: String? = null, pick: Boolean = false, moment: CalMoment? = null): (suspend () -> Unit)? {
        val planned = if (routine.isCount && state == "done") Routines.countedMoment(routine, moment, _state.value.all, now()) else null
        if (planned != null) return tickMoment(planned, state)
        return tickTurns.of(routine).withLock { tickNow(routine, state, time, pick, now().toLocalDate()) }
    }

    /**
     * Ticks off the moment of a reminder, on the reminder's own [day]: its button may be tapped after
     * midnight (audit 2026-12-22, round 12). [count]: the reminder of a counted routine's period
     * ([Reminders.isCount]), not of one planned moment. False when the routine has no such moment (any more).
     */
    suspend fun tickReminder(routine: Routine, day: LocalDate, time: String?, state: String, count: Boolean = false): Boolean {
        val st = _state.value
        // "Nog 2 te gaan": +1 is for the moment still planned that day, as in the app, and else one
        // more, also when one at the reminder's time is done already (audit 2026-12-23, round 9).
        val planned = if (count && routine.isCount && state == "done") {
            Routines.countedMoment(routine, null, st.all, if (day == now().toLocalDate()) now() else day.atTime(23, 59))
        } else {
            Routines.calendarMoments(listOf(routine), st.all, day, now(), st.series).firstOrNull { it.time == time }
        }
        if (planned != null) {
            tickMoment(planned, state, day)
            return true
        }
        if (!routine.isCount && Routines.momentStates(routine, day, st.all, now()).none { it.time == time }) return false
        tickTurns.of(routine).withLock { tickNow(routine, state, time, pick = true, day) }
        return true
    }

    private suspend fun tickNow(routine: Routine, state: String, time: String?, pick: Boolean, day: LocalDate, spendDay: LocalDate = day): (suspend () -> Unit)? {
        val now = now()
        val logs = _state.value.all
        val before: RoutineLog?
        val after: RoutineLog
        if (routine.isCount) {
            if (state != "done") return null
            before = freshLog(routine, Routines.dayEntry(routine, day, logs))
            after = before?.copy(count = before.count + 1) ?: RoutineLog("", routine.key, day.toString(), null, "done", 1)
        } else {
            val states = Routines.momentStates(routine, day, logs, now)
            val m = (if (pick) states.firstOrNull { it.time == time } else Routines.nextMoment(states, now)) ?: return null
            if (m.state == state) return null
            before = m.log
            after = (before ?: RoutineLog("", routine.key, day.toString(), m.time, state, 1)).copy(state = state)
        }
        // A dose of yesterday evening ticked off after midnight was still taken from the supply.
        val id = writeLog(routine, before, after, spendDay)
        return undoOf(routine, before, after, id)
    }

    /**
     * Today's page of a count routine as Notion has it now: another device may have counted since the
     * last load, and one more on the old number would take that away (audit 2026-12-22, round 9). As it
     * is known here when that can't be told within 4 s or a change of it waits here.
     */
    private suspend fun freshLog(routine: Routine, log: RoutineLog?): RoutineLog? {
        if (log == null || RoutineEvents.isEventLog(log) || unsent(log.id)) return log
        val c = conf(routine) ?: return log
        val page = soon { backend.page(c.acct, log.id) }
        // Taken back on another device: this page is gone, a tick makes a new one.
        if (page != null && (page.b("archived") == true || page.b("in_trash") == true)) {
            setLogs { l -> l.filter { it.id != log.id } }
            return null
        }
        val now = page?.let { soon { Routines.logFromPage(it, names(c).log) } }
        return now?.takeIf { it.day == log.day && it.state == log.state }?.copy(event = log.event) ?: log
    }

    /** What puts [routine]'s log back to [before] after [after] was written under [id] ("Ongedaan maken"). */
    private fun undoOf(routine: Routine, before: RoutineLog?, after: RoutineLog?, id: String): suspend () -> Unit = {
        tickTurns.of(routine).withLock {
            val current = _state.value.logs.firstOrNull { it.id == id } ?: after?.copy(id = id)
            // Before, it was only an event: the new page goes again.
            writeLog(routine, current, before?.takeIf { !RoutineEvents.isEventLog(it) }?.copy(id = id))
        }
    }

    /** The page of moment [m] as it is now: a tap just before this one may have made it, under a name of its own until Notion answered. */
    private fun pageNow(m: CalMoment): RoutineLog? =
        m.log?.takeIf { !RoutineEvents.isEventLog(it) }?.let { l -> _state.value.logs.firstOrNull { it.id == l.id } }
            ?: _state.value.logs.firstOrNull { it.routine == m.routine.key && it.day == m.day && it.time == m.time && !RoutineEvents.isEventLog(it) }

    /** The page [m] was shown with, unless Notion refused to make it: under its name of here it is nowhere. */
    private fun ownPage(m: CalMoment): RoutineLog? = m.log?.takeIf { !it.id.startsWith("tmp-") }

    /** Where and how [routine] is planned: its category's calendar, busy or free and length ([RoutineEvents.place]). */
    fun place(routine: Routine): RoutinePlace = RoutineEvents.place(routine, cats(), settings().projects)

    private fun cal(): RoutineCalendar = calendar ?: throw RoutineWriteException(IllegalStateException("no calendar"), google = true)

    /** Runs a Google write; a failure is a [RoutineWriteException]. */
    private suspend fun <T> google(block: suspend () -> T): T = try {
        block()
    } catch (e: RoutineWriteException) {
        throw e
    } catch (e: Exception) {
        throw RoutineWriteException(e, google = true)
    }

    /** The planned moments Google Calendar holds now (the app's loaded events with a routine). */
    fun setEvents(events: List<CalEvent>) {
        val entries = RoutineEvents.eventLogs(events, zone())
        val cats = cats()
        val projects = settings().projects
        // Nothing new: the same state, so the calendar and the lists are not worked out again.
        _state.update { if (it.events == entries && it.cats == cats && it.projects == projects) it else it.copy(events = entries, cats = cats, projects = projects) }
    }

    private fun putEvent(ev: CalEvent?) {
        ev ?: return
        val e = RoutineEvents.eventLogs(listOf(ev), zone())
        _state.update { st -> st.copy(events = st.events.filter { it.id != e.first().id } + e) }
    }

    private fun dropEvent(calId: String, id: String) = _state.update { st -> st.copy(events = st.events.filter { it.id != "ev:$calId|$id" }) }

    /**
     * Inplannen: [routine] in the calendar on [day] at [time] ("HH:MM", null: the whole day) as an
     * event in its category's calendar, lasting [minutes] (null: the routine's length), busy or
     * [free]. Returns its undo; null without a calendar (nothing planned). Throws [RoutineWriteException].
     */
    suspend fun plan(routine: Routine, day: LocalDate, time: String?, minutes: Int? = null, free: Boolean? = null): (suspend () -> Unit)? {
        val place = place(routine)
        val calId = place.cal ?: return null
        val body = RoutineEvents.momentEvent(routine, place, day, time, minutes, free ?: place.free, zone())
        // The category's colour, as a project's time slot has its project's.
        val colored = colored(body, place.color)
        val ev = google { cal().insert(calId, colored) } ?: return null
        putEvent(ev)
        return {
            dropEvent(ev.calendarId, ev.id)
            google { cal().delete(ev.calendarId, ev.id) }
        }
    }

    /**
     * Moves calendar moment [m] to [day] at [time] (and [minutes], busy or [free]): its event moves;
     * a planned page of before or an "Altijd" moment without an event gets an event. Null when
     * nothing changes, or without a calendar.
     */
    suspend fun move(m: CalMoment, day: LocalDate, time: String?, minutes: Int? = null, free: Boolean? = null): (suspend () -> Unit)? {
        val r = m.routine
        val ev = m.log?.event
        val place = place(r)
        if (ev != null) {
            val same = m.day == day.toString() && m.time == time && (minutes == null || minutes == ev.minutes) && (free == null || free == ev.free)
            if (same) return null
            val body = RoutineEvents.momentEvent(r, place, day, time, minutes ?: ev.minutes, free ?: ev.free, zone())
            val fields = JsonObject(body.filterKeys { it == "start" || it == "end" || it == "transparency" })
            val old = RoutineEvents.momentEvent(r, place, LocalDate.parse(m.day), m.time, ev.minutes, ev.free, zone())
            putEvent(google { cal().patch(ev.calId, ev.id, fields) })
            val back: suspend () -> Unit = { putEvent(google { cal().patch(ev.calId, ev.id, JsonObject(old.filterKeys { it == "start" || it == "end" || it == "transparency" })) }) }
            // Done or skipped already: its page has the event's day and time, else it was open again
            // (audit 2026-12-23, round 4). A per-day count's page is about the whole day and stays.
            val page = if (r.isCount && r.period == "day") null else pageNow(m)?.takeIf { it.state != "planned" }
            val moved = page?.copy(day = day.toString(), time = time)
            if (page == null || moved == page) return back
            try {
                tickTurns.of(r).withLock { writeLog(r, page, moved) }
            } catch (e: RoutineWriteException) {
                each { back() }
                throw e
            }
            return {
                back()
                tickTurns.of(r).withLock { writeLog(r, _state.value.logs.firstOrNull { it.id == page.id } ?: moved, page) }
            }
        }
        if (m.day == day.toString() && m.time == time && minutes == null && free == null && m.log?.state == "planned") return null
        val undoPlan = plan(r, day, time, minutes, free) ?: return null
        // A page Ingepland of before becomes the event.
        val page = m.log?.takeIf { it.state == "planned" && !RoutineEvents.isEventLog(it) }
        if (page != null) writeLog(r, page, null)
        return {
            undoPlan()
            if (page != null) writeLog(r, null, page)
        }
    }

    /** Uit de kalender: the moment's event goes (a page Ingepland of before too). Null when there is none. */
    suspend fun unplan(m: CalMoment): (suspend () -> Unit)? {
        val ev = m.log?.event
        if (ev != null) {
            val place = place(m.routine)
            val body = RoutineEvents.momentEvent(m.routine, place, LocalDate.parse(m.day), m.time, ev.minutes, ev.free, zone())
            dropEvent(ev.calId, ev.id)
            google { cal().delete(ev.calId, ev.id) }
            return {
                // An occurrence of a series comes back as it was; a single event is made again.
                if (ev.recurring) putEvent(google { cal().patch(ev.calId, ev.id, JsonObject(mapOf("status" to JsonPrimitive("confirmed")))) })
                else putEvent(google { cal().insert(ev.calId, colored(body, place.color)) })
            }
        }
        val before = m.log?.takeIf { it.state == "planned" } ?: return null
        writeLog(m.routine, before, null)
        return { writeLog(m.routine, null, before) }
    }

    /**
     * Deletes one entry of [routine]'s history (Wim, 2026-12-27), never one Health Connect made.
     * Returns what brings the same page back, or null when it is gone already.
     */
    suspend fun deleteEntry(routine: Routine, log: RoutineLog): (suspend () -> Unit)? = tickTurns.of(routine).withLock {
        val page = _state.value.logs.firstOrNull { it.id == log.id }?.takeIf { Routines.canDelete(it) } ?: return@withLock null
        writeLog(routine, page, null)
        suspend { tickTurns.of(routine).withLock { writeLog(routine, null, page, back = true) }; Unit }
    }

    /**
     * The status of [m] as the routine screen sets it (as a task's status): Gedaan, Overgeslagen, or
     * back to Nog te doen ("open": the page done or skipped goes, the event stays). Without a moment
     * it is the moment now. Null when nothing changes.
     */
    suspend fun setState(routine: Routine, m: CalMoment?, state: String): (suspend () -> Unit)? {
        if (m == null) {
            if (state == "open") return null
            val now = now()
            val time = "%02d:%02d".format(java.util.Locale.ROOT, now.hour, now.minute)
            if (routine.isCount) return if (state == "done") tick(routine) else null
            val after = RoutineLog("", routine.key, now.toLocalDate().toString(), time, state, 1)
            val id = tickTurns.of(routine).withLock { writeLog(routine, null, after) }
            return undoOf(routine, null, after, id)
        }
        if (state == "open") {
            // In its turn: the page of a tap just before this one may still be being made (audit 2026-12-23, round 3).
            return tickTurns.of(routine).withLock {
                val page = (pageNow(m) ?: ownPage(m))?.takeIf { !RoutineEvents.isEventLog(it) && it.state != "planned" } ?: return@withLock null
                writeLog(routine, page, null)
                suspend { tickTurns.of(routine).withLock { writeLog(routine, null, page, back = true) }; Unit }
            }
        }
        return tickMoment(m, state)
    }

    /**
     * Writes the "Altijd inplannen" series when [before] becomes [after] ([RoutineEvents.seriesChanges]).
     * One whose event stays as it was ([SeriesChanges.same]) is left alone when Google still has it.
     * Written again it would start today: its past moments and the changes to single days would go.
     * Each time of the routine is a series of its own: one that can't be read or written (offline,
     * say) doesn't stop the others (audit 2026-12-22, round 9).
     */
    private suspend fun syncSeries(before: Routine?, after: Routine?, catsBefore: Map<String, RoutineCat> = cats(), projectsBefore: List<Project> = settings().projects) {
        val at = now()
        val ch = RoutineEvents.seriesChanges(before, after, cats(), at.toLocalDate(), zone(), catsBefore, settings().projects, projectsBefore, at.toLocalTime())
        if (ch.write.isEmpty() && ch.remove.isEmpty()) return
        val c = calendar ?: return
        var failed: Throwable? = null
        val until = at.atZone(zone()).toInstant().toEpochMilli()
        for ((calId, id) in ch.remove) each {
            // Deleting the routine deletes its past too.
            if (after != null) keepPast(c, calId, id, until, ch.write.isNotEmpty(), strict = false)
            c.delete(calId, id)
        }?.let { failed = failed ?: it }
        for (w in ch.write) {
            val kept = w in ch.same
            val e = each {
                if (!kept) keepPast(c, w.cal, w.id, until, true, strict = false)
                if (!writeSeries(c, after, w, kept) && kept) seriesChecked.remove(w.id)
            } ?: continue
            // Nothing changed about this one: whether Google still has it is asked again at the next load.
            if (kept) seriesChecked.remove(w.id) else failed = failed ?: e
        }
        google {
            c.reload()
            failed?.let { throw it }
        }
    }

    /** Runs one write of several; its failure is returned, so the others still go. */
    private suspend fun each(block: suspend () -> Unit): Throwable? = try {
        block()
        null
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        e
    }

    /**
     * Puts the past of a series in events of its own ([RoutineEvents.pastCopies]), before it is
     * written again from [until] on or deleted: that takes its past blocks out of the calendar. When
     * it fails the series stays as it is. [goesOn]: the routine still plans.
     * [strict]: without a connection to read it, it fails too.
     */
    private suspend fun keepPast(c: RoutineCalendar, calId: String, id: String, until: Long, goesOn: Boolean, strict: Boolean) {
        val old = c.history(calId, id, until, strict) ?: return
        for (body in RoutineEvents.pastCopies(old, until, goesOn)) c.insert(calId, body, series = true)
    }

    /** [body] in Google's colour nearest to the category's [color]. */
    private fun colored(body: JsonObject, color: String?): JsonObject =
        if (color == null) body else JsonObject(body + ("colorId" to JsonPrimitive(to.wim.planner.data.api.GoogleCalendarClient.nearestColor(color))))

    /** Writes one series of [r]; with [keep] only when Google doesn't have it. False when it was deleted and stays so ([RoutineEvents.staysDeleted]). */
    private suspend fun writeSeries(c: RoutineCalendar, r: Routine?, w: SeriesEvent, keep: Boolean): Boolean =
        c.insert(w.cal, colored(JsonObject(w.body + ("id" to JsonPrimitive(w.id))), r?.let { place(it).color }), series = true, keep = keep, edited = r?.edited.orEmpty()) != null

    private val seriesChecked = HashSet<String>()

    /**
     * Writes the series of "Altijd inplannen" routines that have none in the calendar yet (made
     * before routines were in Google, on a device without a calendar, or a time that never got
     * there): once per time per run,
     * and only once the routines are loaded from Notion, not while the offline copy shows.
     */
    suspend fun ensureSeries() {
        val st = _state.value
        // Not from the offline copy: a series turned off on another device since would be written again (audit B2).
        val c = calendar ?: return
        if (!st.loaded || st.cached) return
        val have = st.events.mapNotNull { l -> l.event?.series?.let { "${l.routine}|$it" } }.toSet()
        var asked = false
        for (r in st.list) {
            if (r.key !in st.series || r.source in unread) continue
            for (w in RoutineEvents.seriesEvents(r, cats(), now().toLocalDate(), zone(), settings().projects, now().toLocalTime())) {
                if ("${r.key}|${w.time}" in have || !seriesChecked.add(w.id)) continue
                // Google can't be asked, or it was deleted since: looked at again at the next load.
                var there = false
                each { there = writeSeries(c, r, w, keep = true) }
                if (there) asked = true else seriesChecked.remove(w.id)
            }
        }
        if (asked) runCatching { c.reload() }
        cleanSeries(c)
    }

    /** When each left-behind series was last looked at ("cal|id"): not again for [SERIES_REST_MS]. */
    private val looked = HashMap<String, Long>()
    private val cleaning = Mutex()

    /**
     * Takes "Altijd inplannen" series out of the calendar that their routine no longer wants: the
     * delete failed or Planner was closed before it, and nothing tried again (audit 2026-12-23,
     * round 4). Only on the settings and the routine as the server and Notion have them now.
     */
    private suspend fun cleanSeries(c: RoutineCalendar) {
        if (!ready() || !cleaning.tryLock()) return
        try {
            val now = clock()
            val left = RoutineEvents.seriesSeen(_state.value.events, c.emails()).filter { x ->
                if (now - (looked["${x.cal}|${x.id}"] ?: 0) < SERIES_REST_MS) return@filter false
                val r = _state.value.list.firstOrNull { it.key == x.routine } ?: return@filter unread.isEmpty()
                r.source !in unread && unwanted(r, x)
            }
            if (left.isEmpty()) return
            left.forEach { looked["${it.cal}|${it.id}"] = now }
            if (!c.pull()) return
            var gone = false
            for (x in left) each { if (cleanOne(c, x)) gone = true }
            if (gone) each { c.reload() }
        } finally {
            cleaning.unlock()
        }
    }

    /** Whether [r] as shown here no longer wants series [x] and no change of it is under way. */
    private fun unwanted(r: Routine, x: SeriesSeen): Boolean {
        val busy = r.id != null && (unsent(r.id) || synchronized(writes) { (writes[r.id]?.going ?: 0) > 0 })
        return !busy && RoutineEvents.seriesStale(r, x.time)
    }

    /** Deletes series [x] when Notion says its routine is deleted or no longer wants it, and nobody wrote it lately. */
    private suspend fun cleanOne(c: RoutineCalendar, x: SeriesSeen): Boolean {
        val known = _state.value.list.firstOrNull { it.key == x.routine }
        var r: Routine? = null
        if (known != null) {
            val conf = conf(known) ?: return false
            val page = soon { backend.page(conf.acct, known.id ?: return@soon null) } ?: return false
            if (!trashed(page)) {
                val v = names(conf).db
                if (!Routines.hasSeriesColumns(page, v)) return false
                r = Routines.fromPage(page, v, zone())
                if (!RoutineEvents.seriesStale(r, x.time)) return false
            }
        } else {
            val page = pairs().map { it.acct }.distinct().firstNotNullOfOrNull { acct -> soon { backend.page(acct, x.routine) } } ?: return false
            if (!trashed(page)) return false
        }
        // Another device may be moving it at this very moment.
        suspend fun atRest() = c.changedAt(x.cal, x.id)?.let { clock() - it > SERIES_REST_MS } ?: false
        if (!atRest()) return false
        // Deleting the routine deletes its past too.
        if (r != null) keepPast(c, x.cal, x.id, clock(), r.always && !r.paused, strict = true)
        // Changed here or elsewhere in the meantime: a delete would be for good.
        if (!atRest() || _state.value.list.firstOrNull { it.key == x.routine }?.let { !unwanted(it, x) } == true) return false
        c.delete(x.cal, x.id)
        return true
    }

    private fun trashed(page: JsonObject) = page.b("archived") == true || page.b("in_trash") == true

    private val migrated = HashSet<String>()

    /**
     * Planned moments of before that are still Notion log pages (state Ingepland, no event) become
     * events in their category's calendar and the pages go, once per page per run, only once the
     * routines are loaded from Notion (structure analysis 7; Windows: migratePlannedRoutines).
     */
    suspend fun migratePlanned() {
        val st = _state.value
        if (!st.loaded || st.cached || calendar == null) return
        for (item in RoutineEvents.legacyPlanned(st.logs, st.list, st.events) { Outbox.isTempId(it) }) {
            if (item.routine.source in unread || place(item.routine).cal == null || !migrated.add(item.log.id)) continue
            runCatching {
                val day = LocalDate.parse(item.log.day)
                if (!item.covered) plan(item.routine, day, item.log.time) ?: return@runCatching
                writeLog(item.routine, item.log, null)
            }
        }
    }

    /**
     * Puts category [name] ("" = Geen categorie) in project [projectId] and out of every other one;
     * null: in none (Wim, 2026-12-15). The series of its "Altijd inplannen" routines move along.
     */
    suspend fun setCategoryProject(name: String, projectId: String?) {
        val before = settings().projects
        updateSettings { s -> s.copy(projects = RoutineEvents.withCategoryProject(s.projects, name, projectId)) }
        _state.update { it.copy(projects = settings().projects) }
        val touched = _state.value.list.filter { it.always && it.category == name }
        for (r in fresh(touched)) runCatching { syncSeries(r, r, projectsBefore = before) }
    }

    /**
     * Changes the Projecttijd calendar [cal] or [free] of project [projectId] (null: as it is): the
     * series of its "Altijd inplannen" routines go along (audit 2026-12-23, round 4).
     */
    suspend fun setProjectSlot(projectId: String, cal: String? = null, free: Boolean? = null) {
        val before = settings().projects
        updateSettings { s -> s.copy(projects = s.projects.map { p -> if (p.id == projectId) p.copy(slotCal = cal ?: p.slotCal, slotFree = free ?: p.slotFree) else p }) }
        _state.update { it.copy(projects = settings().projects) }
        val touched = _state.value.list.filter { it.always && RoutineEvents.routineProject(it, before)?.id == projectId }
        for (r in fresh(touched)) runCatching { syncSeries(r, r, projectsBefore = before) }
    }

    /**
     * Changes category [name]'s settings ("" = Geen categorie) and moves the series of its routines
     * that are "Altijd inplannen" to its calendar.
     */
    suspend fun setCat(name: String, cat: RoutineCat) {
        val before = cats()
        updateSettings { s -> s.routines?.let { s.copy(routines = it.copy(cats = it.cats + (name to cat))) } ?: s }
        _state.update { it.copy(cats = cats()) }
        val touched = _state.value.list.filter { it.always && (it.category == name || name.isEmpty()) }
        for (r in fresh(touched)) runCatching { syncSeries(r, r, before) }
    }

    private suspend fun fresh(list: List<Routine>): List<Routine> = coroutineScope { list.map { async { freshRoutine(it) } }.awaitAll().filterNotNull() }

    /**
     * Gedaan ([state] "done") or Overslaan ("skipped") on calendar moment [m]: its page gets that state
     * (a new page for an "Altijd" moment); a per-day count routine adds one to the day instead and
     * its planned page goes. Null when nothing changes.
     */
    suspend fun tickMoment(m: CalMoment, state: String, spendDay: LocalDate = now().toLocalDate()): (suspend () -> Unit)? {
        val r = m.routine
        if (r.isCount && r.period == "day") {
            if (state != "done") return unplan(m)
            val undo = tickTurns.of(r).withLock { tickNow(r, "done", null, false, LocalDate.parse(m.day), spendDay) } ?: return null
            // Its planned moment goes, held by an event too: that stayed in the calendar and kept
            // reminding (audit 2026-12-23, round 4). It counted: a moment that can't go now changes nothing about that.
            var back: (suspend () -> Unit)? = null
            if (m.log?.state == "planned") each { back = unplan(m) }
            return {
                try {
                    undo()
                } finally {
                    back?.invoke()
                }
            }
        }
        return tickTurns.of(r).withLock {
            // As it is after a tap just before this one, which may have made its page (audit 2026-12-22, round 13).
            val before = pageNow(m) ?: ownPage(m)
            if (before?.state == state) return@withLock null
            val after = (before?.takeIf { !RoutineEvents.isEventLog(it) } ?: RoutineLog("", r.key, m.day, m.time, state, 1)).copy(state = state)
            val id = writeLog(r, before, after, spendDay)
            undoOf(r, before, after, id)
        }
    }

    /**
     * Ticks off [routine] for what Health Connect logged ([units], from [HealthLinks.units], not
     * counted before): a count routine gets one more per unit on the unit's day, a fixed-moment one
     * gets the day's first open moment done per unit (a unit without an open moment changes
     * nothing). Each page keeps the units' ids and is named after the last one ([label]). Returns
     * each write with its undo. Throws [RoutineWriteException] (the writes before it stay).
     */
    suspend fun autoTick(routine: Routine, units: List<HcUnit>, label: (HcUnit) -> String): List<AutoTick> {
        if (units.isEmpty() || routine.paused) return emptyList()
        try {
            val c = conf(routine) ?: return emptyList()
            ensureHcColumn(names(c), log = true)
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        val done = mutableListOf<AutoTick>()
        // One at a time with a tap on the same routine, which may be making the page of this moment.
        tickTurns.of(routine).withLock {
            if (routine.isCount) for ((day, us) in units.groupBy { it.day }) {
                val before = freshLog(routine, Routines.dayEntry(routine, day, _state.value.logs))
                val base = before ?: RoutineLog("", routine.key, day.toString(), null, "done", 0)
                val after = base.copy(count = base.count + us.size, hc = base.hc + us.flatMap { it.keys }, label = label(us.last()))
                val id = writeLog(routine, before, after)
                done += AutoTick(routine, us, label(us.last()), undoOf(routine, before, after, id))
            } else for (u in units) {
                val m = HealthLinks.openMoment(routine, u.day, _state.value.all, now()) ?: continue
                val before = m.log
                val after = (before ?: RoutineLog("", routine.key, u.day.toString(), m.time, "done", 1)).copy(state = "done", hc = before?.hc.orEmpty() + u.keys, label = label(u))
                val id = writeLog(routine, before, after)
                done += AutoTick(routine, listOf(u), label(u), undoOf(routine, before, after, id))
            }
        }
        return done
    }

    /** Notion pages of account [acct] that can hold the two new databases. */
    suspend fun pages(acct: String, query: String): List<DatabaseHit> = backend.searchPages(acct, query)

    /** Notion databases of account [acct] to pick as the routines or log database. */
    suspend fun databases(acct: String, query: String): List<DatabaseHit> = backend.searchDatabases(acct, query)

    /** The properties database [db] lacks to be the log ([log] true) or the routines database; empty when it fits. */
    suspend fun missing(acct: String, db: String, log: Boolean): List<String> = Routines.missingProps(log, backend.props(acct, db), appVocab())

    /**
     * "Nieuwe database in Notion": both databases under page [parent] of account [acct], added as a
     * routine source of project [projectId]. Throws [RoutineWriteException].
     */
    suspend fun createDatabases(projectId: String, acct: String, parent: String, title: String, logTitle: String) {
        try {
            // Made in the app's language ([RoutineNames]).
            val v = appVocab()
            val db = backend.createDatabase(acct, parent, title, Routines.routinesDbProps(v))
            val log = backend.createDatabase(acct, parent, logTitle, Routines.logDbProps(db.id, v))
            updateSettings { RoutineSources.add(it, projectId, RoutineSource(acct, db.id, log.id, db.title, log.title)) }
        } catch (e: Exception) {
            throw RoutineWriteException(e)
        }
        load()
    }

    /** Links two existing databases (routines [db], log [log]) of account [acct] as a routine source of project [projectId]. */
    suspend fun link(projectId: String, acct: String, db: DatabaseHit, log: DatabaseHit) {
        updateSettings { RoutineSources.add(it, projectId, RoutineSource(acct, db.id, log.id, db.title, log.title)) }
        load()
    }

    /** Project [projectId]'s routine source [from] moves to place [to]. */
    suspend fun move(projectId: String, from: Int, to: Int) {
        updateSettings { RoutineSources.move(it, projectId, from, to) }
        load()
    }

    /** Loskoppelen: project [projectId]'s routine source [index] goes (the Notion pages stay). */
    suspend fun remove(projectId: String, index: Int) {
        updateSettings { RoutineSources.remove(it, projectId, index) }
        load()
    }

    private companion object {
        /** A left-behind series goes only when nobody wrote it lately, and is looked at this often. */
        const val SERIES_REST_MS = 10 * 60_000L
    }
}
