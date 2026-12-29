package to.wim.planner.data.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/*
 * Offline writes (spec section 6, "Offline"): a write to an event, task or page that gets no
 * answer is kept in a queue on this phone and sent again later, in order; the app goes on with an
 * answer made up from the request. The same rules as windows/src/lib/outbox.js. A write that can't
 * be sent now (no answer, 401, 429, a server error, Google's rate limit) waits, and with it the
 * later writes of the same service and account; any other refusal drops it and the user is told.
 * Before a change is sent again the item is read and compared field by field ([OutboxFields]): only
 * a field that was changed elsewhere later is left alone. Every write keeps what was tried
 * ([OutboxOp.tried]), so one whose answer was lost is recognised on the item. A create whose answer
 * was lost may have reached the service: the item is looked for first ([OutboxLookup]) and used when
 * it is there; deleting such an item offline deletes the one that was made after all. A write to
 * another item that names a temporary id waits until that item is made.
 */

/** One request as the outbox keeps it: [path] relative to the service's base, without the query. */
@Serializable
data class OutboxRequest(
    val method: String = "GET",
    val path: String,
    val query: Map<String, String> = emptyMap(),
    val body: JsonElement? = null,
    /** The account it is sent with (null: the default one, see data/api/Http.kt ServiceCaller). */
    val acct: String? = null,
)

/** What a request does to which item: [target] is the item's id, [check] the path that reads it before a change is sent again. */
@Serializable
data class OutboxWrite(
    val action: String,
    val target: String? = null,
    val check: String? = null,
    val stamp: String? = null,
    /** The create of an event whose id was made here. */
    val own: Boolean = false,
    /** The [check] of a write that was just compared, for when that try fails. */
    val recheck: String? = null,
)

/** A write that was sent at [at] with [body] without anyone knowing whether it arrived; [later]: the tries of an event's create that said something else. */
@Serializable
data class OutboxTry(val at: Long, val body: JsonElement? = null, val later: List<OutboxTry> = emptyList()) {
    /** One more try of the same create; one that says the same as an earlier one adds nothing. */
    fun again(body: JsonElement?, ms: Long): OutboxTry = if (this.body == body || later.any { it.body == body }) this else copy(later = later + OutboxTry(ms, body))

    /** Which of the tries made [item]: the one it contradicts least, then the one it says most of. */
    fun madeBy(service: String, item: JsonObject?): OutboxTry {
        fun count(t: OutboxTry, answer: Boolean) = OutboxFields.of(t.body).count { OutboxFields.same(service, it, t.body, item) == answer }
        return (listOf(this) + later).minWith(compareBy({ count(it, false) }, { -count(it, true) }))
    }
}

/** The changes of an event that waited when it was put back whole (Undo of a delete): all that is written when it turns out to be there. */
@Serializable
data class OutboxChanges(val body: JsonObject, val times: Map<String, Long> = emptyMap(), val base: JsonObject? = null)

/**
 * A queued write. [n] keeps the order, [at] is when it was asked for and [times] the same per field
 * ([OutboxFields.key]), [temp] the temporary id of a new item, [base] what the item said about these
 * fields before, [deleted] a tried create that was deleted again, [made] the tried create of an event
 * that this delete is for, [restore] a create that brings back an event whose delete waited here.
 */
@Serializable
data class OutboxOp(
    val n: Int,
    val service: String,
    val req: OutboxRequest,
    val d: OutboxWrite,
    val at: Long,
    val temp: String? = null,
    val label: String = "",
    val tried: OutboxTry? = null,
    val deleted: Boolean = false,
    val times: Map<String, Long> = emptyMap(),
    val base: JsonObject? = null,
    val changes: OutboxChanges? = null,
    val made: OutboxOp? = null,
    /** The person it was made as ([Outbox.accountWho]). */
    val who: String? = null,
    val restore: Boolean = false,
)

/**
 * The stored queue; [written] holds when this phone last wrote an item ("service:id" to ms, a Google event as "google:calendar|id"), [ids] the temporary ids and the
 * real ones they became, [elsewhere] when an item was last changed elsewhere, [known] the items made here
 * and [untold] what [Outbox.keepUntold] keeps.
 */
@Serializable
data class OutboxState(
    val ops: List<OutboxOp> = emptyList(),
    val written: Map<String, Long> = emptyMap(),
    val ids: Map<String, String> = emptyMap(),
    val elsewhere: Map<String, Long> = emptyMap(),
    val known: List<String> = emptyList(),
    val untold: List<OutboxUntold> = emptyList(),
)

/** A change that was not kept, while no screen was open to say so: [kind] is "conflict", "gone" or "failed". */
@Serializable
data class OutboxUntold(val kind: String, val service: String, val label: String, val error: String = "")

/** A service's answer: [status] 0 = no answer. [queued] when the outbox made the answer up. */
data class OutboxResponse(val status: Int, val data: JsonElement? = null, val text: String = "", val queued: Boolean = false)

data class OutboxItem(val service: String, val label: String)

data class OutboxFailure(val service: String, val label: String, val error: String)

/** What a run of [Outbox.flush] came to. */
data class OutboxReport(
    val sent: Int = 0,
    val conflicts: List<OutboxItem> = emptyList(),
    val gone: List<OutboxItem> = emptyList(),
    val failed: List<OutboxFailure> = emptyList(),
    val remaining: Int = 0,
)

/** Where the queue is kept (a JSON file on the phone; memory in tests). null = nothing queued. */
interface OutboxStorage {
    fun load(): String?

    fun save(text: String?)
}

/**
 * The queue. [send] is the platform door (status 0 = no answer); [current] gives the item as the
 * app has it (raw, for the made-up answer) and [label] a name for messages. [onChange] after every
 * change of the queue, [onRemap] when an item made offline got its real id. [bases] maps each
 * service ("google", "gtasks", "notion", "clickup") to its base URL ([route]). [accountExists]
 * tells whether the account a write was made with is still on this phone.
 */
class Outbox(
    private val storage: OutboxStorage,
    private val send: suspend (service: String, req: OutboxRequest) -> OutboxResponse,
    var current: (service: String, d: OutboxWrite) -> JsonObject? = { _, _ -> null },
    /** The fields the service said when the item was last read: what it was before a change. */
    var seen: (service: String, d: OutboxWrite) -> JsonObject? = { _, _ -> null },
    var label: (service: String, req: OutboxRequest, d: OutboxWrite) -> String = { _, _, _ -> "" },
    var onChange: (count: Int) -> Unit = {},
    var onRemap: (tempId: String, realId: String, service: String, data: JsonElement?) -> Unit = { _, _, _, _ -> },
    var accountExists: (service: String, acct: String?, who: String?) -> Boolean = { _, _, _ -> true },
    /** The person an account is, when another one can get its id (null: not known, or no matter). */
    var accountWho: (service: String, acct: String?) -> String? = { _, _ -> null },
    private val now: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
    private val bases: Map<String, String> = emptyMap(),
    private val pause: suspend (ms: Long) -> Unit = { delay(it) },
) {
    private val lock = Any()
    private var state: OutboxState = read()
    private var seq = state.ops.maxOfOrNull { it.n } ?: 0
    private val flushLock = Mutex()

    /** The write being sent right now ([OutboxOp.n]): nothing is merged into it. */
    @Volatile private var inflight: Int? = null

    /** Items made here with their answer received ("service:id"): never the lost one of another create. */
    private val known = LinkedHashSet<String>()

    /** How new an item was with this phone's last direct write in it, by the service's clock ("service:id" to ms). */
    private val own = LinkedHashMap<String, Long>()

    /** The writes to one item that are sent straight away, one after another ([request]). */
    private class Turn(val lock: Mutex = Mutex(), var users: Int = 0)

    private val turns = HashMap<String, Turn>()

    /** Goes up when the queue is emptied: a write asked before that is not sent or kept any more. */
    @Volatile private var session = 0

    private val _waiting = MutableStateFlow(state.ops.size)

    /** The number of queued writes. */
    val waiting: StateFlow<Int> = _waiting.asStateFlow()

    private val _offline = MutableStateFlow(false)

    /** True after a call got no answer, false again after any answer ([answered]). */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private val _sending = MutableStateFlow(false)

    /** True while [flush] runs. */
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    /** Every call to Google, Notion, ClickUp or the Planner server reports here whether it got an answer. */
    fun answered(gotAnswer: Boolean) {
        _offline.value = !gotAnswer
    }

    private fun read(): OutboxState = storage.load()?.takeIf { it.isNotBlank() }?.let { text ->
        runCatching { PlannerJson.decodeFromString(OutboxState.serializer(), text) }.getOrNull()
    } ?: OutboxState()

    private fun save() {
        if (state.ops.isEmpty()) state = state.copy(written = emptyMap(), elsewhere = emptyMap(), known = emptyList())
        storage.save(if (state.ops.isEmpty() && state.ids.isEmpty() && state.untold.isEmpty()) null else PlannerJson.encodeToString(OutboxState.serializer(), state))
        _waiting.value = state.ops.size
        onChange(state.ops.size)
    }

    private fun tempId() = TEMP + now().toString(36) + random.nextInt(1_000_000_000).toString(36)

    private fun sameTarget(op: OutboxOp, service: String, target: String?) =
        op.service == service && target != null && (op.d.target == target || op.temp == target)

    /** Where a queued write leaves its Google event: a move's destination, else the calendar it is in. */
    private fun calendarAfter(o: OutboxOp): String? = (if (o.d.action == "move") o.req.query["destination"] else null) ?: calendarOf(o.req.path)

    /**
     * The numbers of the queued writes to one item. A Google event is an id in a calendar: a meeting
     * two accounts of one person are invited to has one id in both, and a change of one copy says
     * nothing about the other. Read from the last write back, because a move takes the event along.
     */
    private fun writesTo(ops: List<OutboxOp>, service: String, target: String?, calendar: String?): Set<Int> {
        val out = HashSet<Int>()
        var at = calendar
        for (o in ops.asReversed()) {
            if (!sameTarget(o, service, target)) continue
            if (service == "google" && at != null) {
                if (calendarAfter(o) != at) continue
                at = calendarOf(o.req.path)
            }
            out += o.n
        }
        return out
    }

    /** The service and request for a full [url] under one of [bases], or null when no queue covers it. */
    fun route(method: String, url: String, body: JsonElement?): Pair<String, OutboxRequest>? {
        val (service, req) = route(bases, url) ?: return null
        val full = req.copy(method = method.uppercase(), body = body)
        return if (describe(service, full) == null) null else service to full
    }

    /** [at]: when it was asked for. [triedAt]: it was sent then, and nobody knows whether it arrived. */
    private fun enqueue(service: String, req: OutboxRequest, d: OutboxWrite, at: Long, triedAt: Long? = null): OutboxResponse {
        synchronized(lock) {
            val key = stampKey(service, req, d.target)
            own[key]?.let { state = state.copy(written = state.written + (key to maxOf(state.written[key] ?: 0, it))) }
            val answer = enqueueLocked(service, req, d, at, triedAt?.let { OutboxTry(it, req.body) })
            save()
            return OutboxResponse(200, answer, queued = true)
        }
    }

    private fun enqueueLocked(service: String, req: OutboxRequest, d: OutboxWrite, at: Long, tried: OutboxTry?): JsonObject? {
        val cur = if (d.target != null) current(service, d) else null
        val name = label(service, req, d)
        val temp = if (d.action == "create" && d.target == null) tempId() else null
        val answer = optimisticAnswer(service, req, d, temp, cur, now())
        val times = OutboxFields.times(req.body, at)
        // What the item said before this change.
        val base = if (d.action == "update") OutboxFields.seenBase(req.body, seen(service, d)) ?: OutboxFields.base(req.body, cur) else null
        // The last queued write for the same item: merge into it where possible.
        val item = writesTo(state.ops, service, d.target, calendarOf(req.path))
        val idx = state.ops.indexOfLast { it.n in item }
        val last = if (idx == -1 || state.ops[idx].n == inflight) null else state.ops[idx]
        val ops = state.ops.toMutableList()
        // An event that may exist already is moved after its create: made again in the other calendar it would be there twice.
        if (last != null && last.d.action == "create" && !(d.action == "move" && (last.tried != null || last.restore))) {
            if (d.action == "delete") {
                // It may exist. A Google event has the id it got here, so its delete is sent; another
                // item is looked for when the queue is sent, and deleted when it is there. A Notion page
                // that never was sent is kept as deleted too: its Undo brings back the page, not a new one.
                val look = service == "notion" || (last.tried != null && service != "google")
                // Brought back after a delete that still waited: the event is there as it was, so its
                // delete is sent, after a move to the calendar it is deleted from (audit 2026-12-23).
                val rest = ops.filter { it.n == inflight || (look && it.n == last.n) || it.n !in item || (last.restore && it.d.action == "move") }
                    .map { if (look && it.n == last.n) it.copy(at = at, deleted = true) else it }
                state = state.copy(ops = rest)
                if ((last.tried != null || last.restore) && !look) push(OutboxOp(0, service, req, d, at, null, last.label.ifEmpty { name }, made = last))
                return answer
            }
            val change = if (d.action == "move") null else req.body
            var body = mergeBodies(last.req.body, change)
            // Only its Undo brings back a page that was deleted before it was sent, not a field saved late.
            val keepsGone = service == "notion" && last.deleted && (req.body as? JsonObject)?.get("archived") != JsonPrimitive(false)
            // Notion: an item that is not sent yet is simply not archived.
            if (service == "notion" && (req.body as? JsonObject)?.containsKey("archived") == true) body = JsonObject(body - "archived")
            var lreq = last.req.copy(body = body, query = mergeQuery(last.req.query, req.query))
            // Moving an event that is not sent yet: create it in the other calendar.
            val dest = req.query["destination"]
            if (d.action == "move" && dest != null) lreq = lreq.copy(path = "calendars/${enc(dest)}/events")
            // Brought back (Undo), the event exists as it was: only what is changed after that is written then.
            val changes = if (last.restore && d.action == "update") {
                joined(last.changes, OutboxChanges((change as? JsonObject) ?: JsonObject(emptyMap()), OutboxFields.times(change, at), base ?: OutboxFields.base(change, last.req.body as? JsonObject)))
            } else {
                last.changes
            }
            ops[idx] = last.copy(at = at, times = timesOf(last) + OutboxFields.times(change, at), req = lreq, deleted = keepsGone, changes = changes)
            state = state.copy(ops = ops)
            return answer
        }
        if (last != null && d.action == "update" && last.d.action == "update" && last.req.method == req.method && last.req.path == req.path && last.req.query == req.query) {
            ops[idx] = last.copy(
                at = at,
                label = name.ifEmpty { last.label },
                req = last.req.copy(body = mergeBodies(last.req.body, req.body)),
                times = timesOf(last) + times,
                // What was there before the first of them, per field.
                base = if (last.base != null || base != null) mergeBodies(base, last.base) else null,
                tried = if (tried == null) last.tried else OutboxTry(tried.at, mergeBodies(last.tried?.body, tried.body)),
            )
            state = state.copy(ops = ops)
            return answer
        }
        var restore = false
        val back = service == "notion" && d.action == "update" && (req.body as? JsonObject)?.get("archived") == JsonPrimitive(false)
        if (last != null && last.d.action == "delete" && (back || (d.action == "create" && last.req.path == "${req.path}/${enc(d.target.orEmpty())}"))) {
            // Undo of a delete that still waits: the delete goes. What follows tells whether it had arrived.
            ops.removeAt(idx)
            restore = d.action == "create"
            val made = last.made
            if (made != null) {
                // It was made here and may not have arrived: that create waits again, with what the Undo says.
                state = state.copy(ops = ops + made.copy(at = at, times = timesOf(made) + times, req = made.req.copy(body = mergeBodies(made.req.body, req.body))))
                return answer
            }
        }
        // A create holds the whole event, so the changes to it that still wait go into it (Undo of a
        // delete). When the event turns out to be there, only those are written (`changes`).
        var changes: OutboxChanges? = null
        if (d.action == "create" && d.target != null && !d.own) {
            restore = restore || ops.any { it.d.action == "delete" && it.n in item }
            fun mine(o: OutboxOp) = o.n != inflight && o.d.action == "update" && o.n in item
            // An event brought back whose delete had arrived: the write that says so may have arrived too.
            restore = restore || ((req.body as? JsonObject)?.containsKey("recurrence") != true && ops.any { mine(it) && (it.req.body as? JsonObject).s("status") == "confirmed" })
            if (restore) for (o in ops.filter(::mine)) changes = joined(changes, OutboxChanges(mergeBodies(null, o.req.body), timesOf(o), o.base))
            ops.removeAll(::mine)
        }
        // Which items this phone made, for when the app is stopped before the queue is sent.
        state = state.copy(ops = ops, known = if (d.action == "create") known.toList() else state.known)
        push(OutboxOp(0, service, req, d, at, temp, name, tried, times = times, base = base, changes = changes, restore = restore))
        return answer
    }

    /** Changes to one item as one: the later value, with what was there before the first. */
    private fun joined(a: OutboxChanges?, b: OutboxChanges) =
        OutboxChanges(mergeBodies(a?.body, b.body), a?.times.orEmpty() + b.times, mergeBodies(b.base, a?.base))

    /** The time each field of a write was asked for; writes kept by an older version have one time for all. */
    private fun timesOf(op: OutboxOp) = OutboxFields.times(op.req.body, op.at) + op.times

    private fun push(op: OutboxOp) {
        seq += 1
        state = state.copy(ops = state.ops + op.copy(n = seq, who = op.who ?: accountWho(op.service, op.req.acct)))
    }

    /** Queued writes, of one [service] or of all. */
    fun pending(service: String? = null): Int = synchronized(lock) {
        if (service == null) state.ops.size else state.ops.count { it.service == service }
    }

    private fun pendingFor(service: String, acct: String?): Boolean = synchronized(lock) {
        state.ops.any { it.service == service && it.req.acct == acct }
    }

    /** Empties the queue (sign-out): nothing made with this account is sent later. */
    fun clear() = synchronized(lock) {
        session++
        own.clear()
        state = OutboxState()
        save()
    }

    fun count(): Int = pending()

    /** Keeps what [report] lost until a screen can tell it ([takeUntold]); the newest [UNTOLD_MAX]. */
    fun keepUntold(report: OutboxReport) = synchronized(lock) {
        val lost = report.conflicts.map { OutboxUntold("conflict", it.service, it.label) } +
            report.gone.map { OutboxUntold("gone", it.service, it.label) } +
            report.failed.map { OutboxUntold("failed", it.service, it.label, it.error) }
        if (lost.isNotEmpty()) {
            state = state.copy(untold = (state.untold + lost).takeLast(UNTOLD_MAX))
            save()
        }
    }

    /** What was kept, once. */
    fun takeUntold(): List<OutboxUntold> = synchronized(lock) {
        val kept = state.untold
        if (kept.isNotEmpty()) {
            state = state.copy(untold = emptyList())
            save()
        }
        kept
    }

    fun list(): List<OutboxOp> = synchronized(lock) { state.ops.toList() }

    fun flushing(): Boolean = flushLock.isLocked

    /**
     * Sends [req] or, when it is a write that cannot be sent now, queues it and answers at once.
     * Writes to one item go one after another: an older one that gets no answer is queued first, and
     * the newer one then comes behind it instead of being undone by it when the queue is sent.
     * One that is on its way is finished (sent or queued) also when whoever asked it stops: cut off
     * halfway, nobody would know whether the service has it.
     */
    suspend fun request(service: String, req: OutboxRequest): OutboxResponse {
        val asked = Asked(session, now())
        val key = "$service:${describe(service, req)?.target ?: return requestNow(service, req, asked)}"
        val turn = synchronized(turns) { turns.getOrPut(key) { Turn() }.also { it.users++ } }
        try {
            return turn.lock.withLock { withContext(NonCancellable) { requestNow(service, req, asked) } }
        } finally {
            synchronized(turns) { if (--turn.users == 0) turns.remove(key) }
        }
    }

    /** The queue's [session] a write was asked in, and when. */
    private class Asked(val session: Int, val at: Long)

    private suspend fun requestNow(service: String, req: OutboxRequest, asked: Asked): OutboxResponse {
        // Signed out while it waited for its turn.
        if (asked.session != session) return OutboxResponse(0)
        var r = req
        var d = describe(service, r) ?: return send(service, r)
        // Asked with the temporary id of an item that was sent meanwhile: anywhere in it.
        if ("local" in encode(r)) {
            for ((temp, real) in synchronized(lock) { state.ids }) if (names(encode(r), temp)) r = replaceIn(r, temp, real)
            d = describe(service, r) ?: d
        }
        // A new Google event gets its id here, so sending it twice never makes two events.
        if (service == "google" && d.action == "create" && d.target == null) {
            val id = newEventId(random)
            r = r.copy(body = JsonObject((r.body as? JsonObject).orEmpty() + ("id" to JsonPrimitive(id))))
            d = d.copy(target = id, own = true)
        }
        // Behind the writes of the same account that wait, so their order is kept, and behind the item it names.
        if (pendingFor(service, r.acct) || namesWaiting(r)) return enqueue(service, r, d, asked.at)
        val sentAt = now()
        val res = send(service, r)
        // Signed out while it was sent: never kept for the account that signs in next.
        if (res.status in NO_ANSWER) return if (asked.session == session) enqueue(service, r, d, asked.at, sentAt) else res
        val data = res.data as? JsonObject
        if (d.action == "create") data.s("id")?.let { remember(service, it) }
        if (d.target != null && res.status in 200..299) {
            synchronized(lock) {
                own[stampKey(service, r, d.target, after = true)] = stampMs(STAMPS[service]?.let { data?.get(it) }) ?: now()
                if (own.size > KNOWN_MAX) own.remove(own.keys.first())
            }
        }
        return res
    }

    /** True when [req] names an item that waits to be made. */
    private fun namesWaiting(req: OutboxRequest): Boolean = synchronized(lock) {
        val temps = state.ops.mapNotNull { it.temp }
        temps.isNotEmpty() && encode(req).let { text -> temps.any { names(text, it) } }
    }

    private fun remember(service: String, id: String) = synchronized(lock) {
        known += "$service:$id"
        if (known.size > KNOWN_MAX) known.remove(known.first())
    }

    /** Changes a queued write in place; null when it is no longer in the queue. */
    private fun update(op: OutboxOp, change: (OutboxOp) -> OutboxOp): OutboxOp? = synchronized(lock) {
        state = state.copy(ops = state.ops.map { if (it.n == op.n) change(it) else it })
        save()
        state.ops.firstOrNull { it.n == op.n }
    }

    /** What looking for the item of a create came to: [wait] when that can't be told now, [item] null when it isn't there, [likely] when it was changed since or is another one. */
    private class Found(val item: JsonObject? = null, val wait: Boolean = false, val likely: Boolean = false)

    private suspend fun findMade(op: OutboxOp, tried: OutboxTry): Found {
        val first = OutboxLookup.request(op.service, op.req, tried.at) ?: return Found()
        var again = false
        while (true) {
            var req: OutboxRequest? = first
            var likely: JsonObject? = null
            var page = 0
            while (req != null && page < OutboxLookup.PAGES) {
                val res = trySend(op.service, req)
                if (isTransient(op.service, res)) return Found(wait = true)
                // The list can't be read (no access any more): the create itself gets the service's answer.
                if (res.status !in 200..299) return Found()
                val data = res.data as? JsonObject
                val items = OutboxLookup.items(op.service, data).filter { x -> synchronized(lock) { "${op.service}:${x.s("id")}".let { it !in known && it !in state.known } } }
                items.firstOrNull { OutboxLookup.isMadeFrom(op.service, tried.body as? JsonObject, it) }?.let { return Found(it) }
                likely = likely ?: items.firstOrNull { OutboxLookup.isLikelyFrom(op.service, tried.body as? JsonObject, it) }
                req = OutboxLookup.next(op.service, req, data)
                page += 1
            }
            // Changed on another device meanwhile.
            if (likely != null) return Found(likely, likely = true)
            // A service needs a moment before a new item shows up in its lists.
            val young = SETTLE_MS - (now() - tried.at)
            if (again || young <= 0) return Found()
            pause(minOf(young, SETTLE_MS))
            again = true
        }
    }

    /** A Google event that nobody changed since it was made, by Google's own clock (this phone's may be off). */
    private fun isUntouched(service: String, item: JsonObject?): Boolean {
        val made = stampMs(item?.get("created")) ?: return false
        return service == "google" && kotlin.math.abs((stampMs(item?.get("updated")) ?: return false) - made) < 2_000
    }

    /**
     * Tells per field whether [item] changed elsewhere after it was asked for ([times]). A change
     * made elsewhere is remembered: once a write of our own goes over it, the item's time no longer
     * shows it.
     */
    private fun newerThan(op: OutboxOp, item: JsonObject?, times: Map<String, Long>): (List<String>, Boolean) -> Boolean = synchronized(lock) {
        if ((op.d.own || op.made != null) && isUntouched(op.service, item)) return { _, _ -> false }
        val ids = listOf(item.s("id"), op.d.target)
        // Kept by an older version: without the calendar.
        val keys = ids.map { stampKey(op.service, op.req, it) } + ids.map { "${op.service}:$it" }
        val stamp = stampMs(STAMPS[op.service]?.let { item?.get(it) })
        val own = keys.maxOf { state.written[it] ?: 0 }
        val tried = op.tried
        val arrived = if (tried?.body != null && OutboxFields.holds(op.service, tried.body, item)) tried.at + OutboxLookup.TRY_MS else 0
        if (stamp != null && changedAfter(op.service, stamp, maxOf(own, arrived))) {
            state = state.copy(elsewhere = state.elsewhere + (keys[0] to stamp))
            save()
        }
        val other = keys.maxOf { state.elsewhere[it] ?: 0 }
        return { path, ours ->
            val asked = times[OutboxFields.key(path)] ?: op.at
            changedAfter(op.service, stamp, maxOf(asked, own, if (ours) arrived else 0)) || changedAfter(op.service, other, asked)
        }
    }

    /** The item of the create [op] exists: what is left of it is what changed here since, or its delete. */
    private fun adopt(op: OutboxOp, tried: OutboxTry?, item: JsonObject, id: String, report: Report, done: MutableSet<Int>) {
        remember(op.service, id)
        synchronized(lock) {
            val mine = state.ops.firstOrNull { it.n == op.n } ?: op
            var req: OutboxRequest? = null
            var times = emptyMap<String, Long>()
            var base: JsonObject? = null
            if (mine.deleted) {
                req = OutboxLookup.deletion(op.service, mine.req, id)
            } else {
                val full = OutboxLookup.changeable(op.service, mine.req.body)
                // Made here: what changed since the try that made it. Brought back (Undo) and never gone:
                // what changed after that. Anything else (a series under an id of its own, a queue
                // kept by an older version) is written as a whole.
                val ours = tried != null && (op.d.own || op.service != "google")
                val body = when {
                    mine.restore -> mine.changes?.body ?: JsonObject(emptyMap())
                    ours -> OutboxFields.only(full) { p -> OutboxFields.withPair(p).any { OutboxFields.at(full, it) != OutboxFields.at(tried?.body, it) } }
                    else -> full
                }
                times = timesOf(mine) + mine.changes?.times.orEmpty()
                // Made here: a field the try didn't name was empty.
                val known = if (mine.restore) mine.changes?.base else if (ours) OutboxFields.base(full, (tried?.body as? JsonObject) ?: JsonObject(emptyMap())) else null
                val left = OutboxFields.settle(op.service, item, body, tried?.body, known, newerThan(op, item, times))
                base = OutboxFields.base(left.left, item)
                if (left.lost) report.conflicts += OutboxItem(op.service, op.label)
                if (!left.written && OutboxFields.of(left.left).isNotEmpty()) req = OutboxLookup.change(op.service, mine.req, left.left, id)
            }
            val change = req
            if (change != null) {
                val d = (describe(op.service, change) ?: OutboxWrite("delete", id)).let { it.copy(check = null, recheck = it.check) }
                val next = OutboxOp(op.n, op.service, change, d, mine.at, null, mine.label, times = times, base = base, who = mine.who)
                state = state.copy(ops = state.ops.map { if (it.n == op.n) next else it })
                // Sent in this same run.
                done -= op.n
            } else {
                state = state.copy(ops = state.ops.filter { it.n != op.n })
                report.sent += 1
            }
        }
        remap(op, id, item)
        synchronized(lock) {
            // The item as it was found is this phone's own write, not a change made elsewhere.
            val stamp = stampMs(STAMPS[op.service]?.let { item[it] })
            state = state.copy(written = state.written + (stampKey(op.service, op.req, id) to (stamp ?: now())))
            save()
        }
    }

    /** The real id of an item made here replaces its temporary one in the waiting writes and in the app. */
    private fun remap(op: OutboxOp, realId: String?, data: JsonElement?) {
        val temp = op.temp ?: return
        if (realId == null || realId == temp) return
        synchronized(lock) {
            state = state.copy(
                ids = (state.ids + (temp to realId)).entries.toList().takeLast(IDS_MAX).associate { it.key to it.value },
                ops = state.ops.map { o ->
                    if (!names(encode(o), temp)) return@map o
                    val next = replaceIn(o, temp, realId)
                    val nd = describe(o.service, next.req) ?: next.d
                    val asked = if (o.d.check == null) nd.copy(check = null, recheck = nd.check) else nd
                    next.copy(d = asked.copy(target = nd.target ?: next.d.target, own = o.d.own))
                },
            )
        }
        onRemap(temp, realId, op.service, data)
    }

    /**
     * Takes a write out of the queue. A create that will never be sent takes the writes for its item
     * along; a write to another item only loses the fields that name it.
     */
    private fun drop(op: OutboxOp, withDependents: Boolean) = synchronized(lock) {
        val temp = op.temp?.takeIf { withDependents }
        state = state.copy(
            ops = state.ops.mapNotNull { o ->
                if (o.n == op.n || (temp != null && names(o.d.target.orEmpty(), temp))) return@mapNotNull null
                if (temp == null || !names(encode(o.req), temp)) return@mapNotNull o
                val body = OutboxFields.only(o.req.body) { !names(OutboxFields.at(o.req.body, it).toString(), temp) }
                if (OutboxFields.of(body).isEmpty() && o.d.action != "create") null else o.copy(req = o.req.copy(body = body))
            },
        )
    }

    /** A move the service refused: the event is still in its old calendar, so what waits for it goes there. */
    private fun stayed(op: OutboxOp) = synchronized(lock) {
        fun root(path: String) = path.split("/").take(3).joinToString("/")
        fun into(o: OutboxOp) = "calendars/${enc(o.req.query["destination"].orEmpty())}/events"
        val to = root(op.req.path)
        val from = into(op)
        fun back(path: String) = if (root(path) == from) to + path.removePrefix(from) else path
        state = state.copy(
            ops = state.ops.map { o ->
                if (!sameTarget(o, op.service, op.d.target)) o else o.copy(req = o.req.copy(path = back(o.req.path)), d = o.d.copy(check = o.d.check?.let(::back)))
            }.filterNot { // Moved on to the calendar it never left.
                sameTarget(it, op.service, op.d.target) && it.d.action == "move" && into(it) == root(it.req.path)
            },
        )
    }

    /** The write is done; [data] is the item as the service has it now. */
    private fun finish(op: OutboxOp, data: JsonObject?, report: Report) {
        drop(op, false)
        report.sent += 1
        val realId = if (op.d.action == "create") data.s("id") ?: op.d.target else op.d.target
        if (op.d.action == "create" && realId != null) remember(op.service, realId)
        remap(op, realId, data)
        val stamp = stampMs(STAMPS[op.service]?.let { data?.get(it) })
        synchronized(lock) {
            if (realId != null) {
                val key = stampKey(op.service, op.req, realId, after = true)
                // A move takes along what is known of changes made elsewhere.
                val from = state.elsewhere[stampKey(op.service, op.req, realId)]
                state = state.copy(
                    written = state.written + (key to (stamp ?: now())),
                    elsewhere = if (from == null) state.elsewhere else state.elsewhere + (key to maxOf(from, state.elsewhere[key] ?: 0)),
                )
            }
            save()
        }
    }

    private fun queued(op: OutboxOp) = synchronized(lock) { state.ops.any { it.n == op.n } }

    /** The next write to send. One that names an item that isn't made yet waits, and so do the later writes to its own item. */
    private fun nextOp(done: Set<Int>, blocked: Set<String>): OutboxOp? = synchronized(lock) {
        val temps = state.ops.mapNotNull { o -> o.temp?.let { o.n to it } }
        val waits = HashSet<String>()
        state.ops.firstOrNull { o ->
            if (o.n in done || blockKey(o) in blocked) return@firstOrNull false
            val item = "${o.service}:${o.d.target}"
            val text = if (temps.isEmpty()) "" else encode(o.req)
            if (item !in waits && temps.none { (n, temp) -> n != o.n && names(text, temp) }) return@firstOrNull true
            if (o.d.target != null) waits += item
            false
        }
    }

    /** One call while sending again: an exception (no sign-in, ...) counts as no answer. */
    private suspend fun trySend(service: String, req: OutboxRequest): OutboxResponse = try {
        send(service, req)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        OutboxResponse(0, null, e.message.orEmpty())
    }

    private suspend fun replay(): OutboxReport {
        val report = Report()
        val blocked = HashSet<String>()
        val done = HashSet<Int>()
        // Writes queued while this runs are sent in the same run.
        while (true) {
            val op = nextOp(done, blocked) ?: break
            done += op.n
            inflight = op.n
            try {
                replayOne(op, report, blocked, done)
            } finally {
                inflight = null
            }
        }
        return OutboxReport(report.sent, report.conflicts, report.gone, report.failed, count())
    }

    private class Report {
        var sent = 0
        val conflicts = mutableListOf<OutboxItem>()
        val gone = mutableListOf<OutboxItem>()
        val failed = mutableListOf<OutboxFailure>()
    }

    /** What waits together: the writes of one account of one service. */
    private fun blockKey(op: OutboxOp) = "${op.service}:${op.req.acct.orEmpty()}"

    private suspend fun replayOne(queued: OutboxOp, report: Report, blocked: MutableSet<String>, done: MutableSet<Int>) {
        var op = queued
        val d = op.d
        if (!accountExists(op.service, op.req.acct, op.who)) {
            // Its account was disconnected: it can never be sent.
            drop(op, true)
            synchronized(lock) { save() }
            report.failed += OutboxFailure(op.service, op.label, NO_ACCOUNT)
            return
        }
        if (d.check != null && !isTempId(d.target)) {
            val res = trySend(op.service, OutboxRequest("GET", d.check, acct = op.req.acct))
            if (isTransient(op.service, res)) {
                blocked += blockKey(op)
                return
            }
            val item = res.data as? JsonObject
            val body = op.req.body as? JsonObject
            val back = body.s("status") == "confirmed" || body?.get("archived") == JsonPrimitive(false)
            if (res.status == 404 || res.status == 410 || (res.status in 200..299 && isGone(op.service, item) && !back)) {
                val dest = op.req.query["destination"]
                if (d.action == "move" && op.tried != null && dest != null) {
                    // Not here any more: the lost try may have moved it.
                    val there = trySend(op.service, OutboxRequest("GET", "calendars/${enc(dest)}/events/${enc(d.target.orEmpty())}", acct = op.req.acct))
                    if (isTransient(op.service, there)) {
                        blocked += blockKey(op)
                        return
                    }
                    if (there.status in 200..299 && !isGone(op.service, there.data as? JsonObject)) {
                        finish(op, there.data as? JsonObject, report)
                        return
                    }
                }
                drop(op, false)
                synchronized(lock) { save() }
                if (d.action == "delete") report.sent += 1 else report.gone += OutboxItem(op.service, op.label)
                return
            }
            if (res.status in 200..299) {
                if (!queued(op)) return
                fun conflict() {
                    report.conflicts += OutboxItem(op.service, op.label.ifEmpty { item.s("summary") ?: item.s("name") ?: item.s("title") ?: "" })
                }
                if (d.action == "update") {
                    val left = OutboxFields.settle(op.service, item, op.req.body, op.tried?.body, op.base, newerThan(op, item, timesOf(op)))
                    if (left.lost) conflict()
                    if (op.tried != null && left.written && !left.lost) {
                        // The lost try did arrive.
                        finish(op, item, report)
                        return
                    }
                    if (OutboxFields.of(left.left).isEmpty() && OutboxFields.of(op.req.body).isNotEmpty()) {
                        drop(op, false)
                        synchronized(lock) { save() }
                        return
                    }
                    if (left.lost) op = update(op) { it.copy(req = it.req.copy(body = left.left)) } ?: return
                } else if (newerThan(op, item, emptyMap())(listOf("*"), false) && d.action != "move") {
                    // A move takes nothing away from what was changed elsewhere, so it is always sent; what was
                    // changed is still remembered (newerThan), for the changes of this item that wait behind it.
                    drop(op, false)
                    synchronized(lock) { save() }
                    conflict()
                    return
                }
            }
        }
        if (d.action == "create") {
            val tried = op.tried
            if (op.deleted && tried == null) {
                // Never sent, and not wanted any more. What was made with it (tracked time) goes without it.
                drop(op, true)
                synchronized(lock) { save() }
                return
            }
            if (tried != null && op.service != "google") {
                val made = findMade(op, tried)
                if (made.wait) {
                    blocked += blockKey(op)
                    return
                }
                // Emptied meanwhile (signed out): nothing of it is sent or shown any more.
                if (!queued(op)) return
                val id = made.item.s("id")
                if (made.likely && op.deleted) {
                    // Somebody changed it since, or it is another one: it stays.
                    report.conflicts += OutboxItem(op.service, op.label)
                    drop(op, false)
                    synchronized(lock) { save() }
                    return
                }
                if (made.item != null && id != null) {
                    adopt(op, tried, made.item, id, report, done)
                    return
                }
                if (op.deleted) {
                    // Never made, and not wanted any more.
                    drop(op, true)
                    synchronized(lock) { save() }
                    return
                }
                // It never arrived: the next try is a first one.
                op = update(op) { it.copy(tried = null) } ?: return
            }
        }
        // Kept before it is sent: an app that is stopped before the answer leaves a try behind. An
        // event keeps every try that said something else: any of them may be the one that made it.
        val before = op.tried
        val event = op.service == "google" && d.action == "create"
        op = update(op) { it.copy(tried = if (it.tried != null && event) it.tried.again(it.req.body, now()) else OutboxTry(now(), it.req.body)) } ?: return
        var res = trySend(op.service, op.req)
        if (event && res.status == 409) {
            // It is there: an earlier try made it and its answer was lost, or a delete that was undone
            // never arrived (Wim, 2026-12-07: an event moved to 19:40 stayed at 20:00).
            val id = d.target.orEmpty()
            val there = trySend(op.service, OutboxRequest("GET", "${op.req.path}/${enc(id)}", acct = op.req.acct))
            if (isTransient(op.service, there)) {
                if (before == null) update(op) { it.copy(tried = null) }
                blocked += blockKey(op)
                return
            }
            if (!queued(op)) return
            val item = there.data as? JsonObject
            val cancelled = isGone(op.service, item)
            if (there.status !in 200..299 || (cancelled && ((op.req.body as? JsonObject).s("status") != "confirmed" || endedSince(op, id, item)))) {
                // Deleted in Google meanwhile.
                drop(op, true)
                synchronized(lock) { save() }
                report.gone += OutboxItem(op.service, op.label)
                return
            }
            if (!cancelled) {
                adopt(op.copy(tried = before?.madeBy(op.service, item)), before?.madeBy(op.service, item), item ?: JsonObject(emptyMap()), id, report, done)
                return
            }
            // Deleted here and brought back: as a whole.
            res = trySend(op.service, existingEventPatch(op.req, d.target))
        }
        if (isTransient(op.service, res)) {
            // Refused without being done (too many calls, sign in again): the next try is a first one.
            if (!isUnknown(res.status)) update(op) { it.copy(tried = before) }
            // It was looked at just before this try; before the next one it is looked at again.
            if (d.recheck != null) update(op) { it.copy(d = it.d.copy(check = d.recheck, recheck = null)) }
            blocked += blockKey(op)
            return
        }
        val ok = res.status in 200..299 || (d.action == "delete" && (res.status == 404 || res.status == 410))
        if (!ok) {
            drop(op, true)
            if (d.action == "move") stayed(op)
            synchronized(lock) { save() }
            report.failed += OutboxFailure(op.service, op.label, errorOf(res.data) ?: "HTTP ${res.status}")
            return
        }
        finish(op, res.data as? JsonObject, report)
    }

    /** Sends the queue again; one run at a time (a call during a run waits for it and gets an empty report). */
    suspend fun flush(): OutboxReport {
        if (count() == 0) return OutboxReport()
        if (!flushLock.tryLock()) {
            flushLock.withLock { }
            return OutboxReport(remaining = count())
        }
        _sending.value = true
        return try {
            replay()
        } finally {
            _sending.value = false
            flushLock.unlock()
        }
    }

    /** The items with a queued write for a service: id to "create", "update" or "delete" (the last one). */
    fun targets(service: String): Map<String, String> = synchronized(lock) {
        val m = LinkedHashMap<String, String>()
        for (o in state.ops) {
            if (o.service != service) continue
            val id = o.d.target ?: o.temp ?: continue
            m[id] = if (o.deleted) "delete" else if (o.d.action == "move") "update" else o.d.action
        }
        m
    }

    /**
     * [targets] for Google events, by calendar and id ([CalEvent.key]): the same event can sit in two
     * loaded calendars (an invitation between two accounts of one person), and a change to one copy
     * says nothing about the other. A waiting move hides the event in the calendar it leaves.
     */
    fun eventTargets(): Map<String, String> = synchronized(lock) {
        val m = LinkedHashMap<String, String>()
        for (o in state.ops) {
            if (o.service != "google") continue
            val id = o.d.target ?: o.temp ?: continue
            val cal = calendarOf(o.req.path) ?: continue
            val dest = if (o.d.action == "move") o.req.query["destination"] else null
            if (dest != null && !o.deleted) {
                m["$cal|$id"] = "delete"
                m["$dest|$id"] = "update"
            } else {
                m["$cal|$id"] = if (o.deleted) "delete" else if (o.d.action == "move") "update" else o.d.action
            }
        }
        m
    }

    companion object {
        const val TEMP = "local-"

        private val EVENT_CALENDAR = Regex("^calendars/([^/]+)/")

        /** The calendar a Google request is about; null for another service's. */
        fun calendarOf(path: String?): String? = path?.let { EVENT_CALENDAR.find(it) }?.groupValues?.get(1)?.let(::dec)

        /**
         * What [OutboxState.written] and [OutboxState.elsewhere] name an item by: a Google event by its
         * calendar too, because a meeting two accounts of one person are invited to has one id in both.
         * [after]: where a move leaves it.
         */
        private fun stampKey(service: String, req: OutboxRequest, id: String?, after: Boolean = false): String {
            val moved = if (after && req.path.endsWith("/move")) req.query["destination"] else null
            val cal = if (service == "google") moved ?: calendarOf(req.path) else null
            return if (cal == null) "$service:$id" else "$service:$cal|$id"
        }

        private const val SETTLE_MS = 5000L

        private const val KNOWN_MAX = 200

        /** Temporary ids kept with their real one. */
        private const val IDS_MAX = 50

        /** No answer, or one from a server on the way (Cloudflare's own codes are 520-524) that says nothing about the write: it may have been done. */
        val NO_ANSWER = setOf(0, 408, 502, 503, 504, 520, 521, 522, 523, 524)

        /** Mails to the guests: the widest of two writes that become one. */
        private val MAILS = listOf("none", "externalOnly", "all")

        private fun mergeQuery(a: Map<String, String>, b: Map<String, String>): Map<String, String> {
            val mail = maxOf(MAILS.indexOf(a["sendUpdates"]), MAILS.indexOf(b["sendUpdates"]))
            return b + a - "destination" + (if (mail >= 0) mapOf("sendUpdates" to MAILS[mail]) else emptyMap())
        }

        /** The item is gone at the service: Google keeps a deleted event and task readable, Notion a deleted page. */
        private fun isGone(service: String, item: JsonObject?): Boolean = when (service) {
            "google" -> item.s("status") == "cancelled"
            "gtasks" -> item?.get("deleted") == JsonPrimitive(true)
            "notion" -> item?.get("archived") == JsonPrimitive(true) || item?.get("in_trash") == JsonPrimitive(true)
            else -> false
        }

        /** [OutboxFailure.error] of a write whose account is no longer connected. */
        const val NO_ACCOUNT = "account_disconnected"

        fun isTempId(id: String?): Boolean = id != null && id.startsWith(TEMP)

        /** Whether [text] names the item with temporary id [temp], also without its dash (a routine's id in its events). */
        fun names(text: String, temp: String): Boolean = temp in text || temp.replace("-", "") in text

        private data class Endpoint(val service: String, val method: String, val rx: Regex, val action: String, val idFromBody: Boolean = false, val stamp: String? = null)

        private val ENDPOINTS = listOf(
            Endpoint("google", "POST", Regex("^calendars/([^/]+)/events$"), "create", idFromBody = true),
            Endpoint("google", "PATCH", Regex("^calendars/([^/]+)/events/([^/]+)$"), "update", stamp = "updated"),
            Endpoint("google", "DELETE", Regex("^calendars/([^/]+)/events/([^/]+)$"), "delete", stamp = "updated"),
            Endpoint("google", "POST", Regex("^calendars/([^/]+)/events/([^/]+)/move$"), "move", stamp = "updated"),
            Endpoint("gtasks", "POST", Regex("^lists/([^/]+)/tasks$"), "create"),
            Endpoint("gtasks", "PATCH", Regex("^lists/([^/]+)/tasks/([^/]+)$"), "update", stamp = "updated"),
            Endpoint("gtasks", "DELETE", Regex("^lists/([^/]+)/tasks/([^/]+)$"), "delete", stamp = "updated"),
            Endpoint("notion", "POST", Regex("^pages$"), "create"),
            Endpoint("notion", "PATCH", Regex("^pages/([^/]+)$"), "update", stamp = "last_edited_time"),
            Endpoint("clickup", "POST", Regex("^list/([^/]+)/task$"), "create"),
            Endpoint("clickup", "PUT", Regex("^task/([^/]+)$"), "update", stamp = "date_updated"),
        )

        private val STAMPS = mapOf("google" to "updated", "gtasks" to "updated", "notion" to "last_edited_time", "clickup" to "date_updated")

        /** Percent-decoding of a path segment ("+" stays "+"). */
        private fun dec(s: String): String = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)

        private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

        /** What a request does to which item, or null when it is not queued. */
        fun describe(service: String, req: OutboxRequest): OutboxWrite? {
            val method = req.method.uppercase()
            for (e in ENDPOINTS) {
                if (e.service != service || e.method != method) continue
                val m = e.rx.find(req.path) ?: continue
                if (e.action == "create") {
                    return OutboxWrite("create", if (e.idFromBody) (req.body as? JsonObject).s("id") else null, null, null)
                }
                val target = dec(m.groupValues.last())
                val archive = service == "notion" && (req.body as? JsonObject)?.get("archived") == JsonPrimitive(true)
                val check = if (e.action == "move") req.path.removeSuffix("/move") else req.path
                return OutboxWrite(if (archive) "delete" else e.action, target, check, e.stamp)
            }
            return null
        }

        /** The service and request (path and query, GET) of a full [url] under one of [bases]. */
        fun route(bases: Map<String, String>, url: String): Pair<String, OutboxRequest>? {
            for ((service, base) in bases) {
                val prefix = base.trimEnd('/') + "/"
                if (!url.startsWith(prefix)) continue
                val rest = url.removePrefix(prefix)
                val path = rest.substringBefore('?')
                val query = LinkedHashMap<String, String>()
                if ('?' in rest) {
                    for (part in rest.substringAfter('?').split('&')) {
                        if (part.isEmpty()) continue
                        query[URLDecoder.decode(part.substringBefore('='), "UTF-8")] = URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
                    }
                }
                return service to OutboxRequest("GET", path, query)
            }
            return null
        }

        /** [base] plus the path and query of [req]. */
        fun urlOf(base: String, req: OutboxRequest): String {
            val q = req.query.entries.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
            return base.trimEnd('/') + "/" + req.path + (if (q.isEmpty()) "" else "?$q")
        }

        /** The calendar of a Google event write ("calendars/<id>/events/..."), decoded. */
        fun calendarOf(d: OutboxWrite): String? =
            d.check?.let { Regex("^calendars/([^/]+)/").find(it) }?.groupValues?.get(1)?.let(::dec)

        /** The clocks of a phone and of Google may differ this much. */
        private const val CLOCK_MS = 2 * 60_000L
        private val SERIES_ID = Regex("rt[0-9a-f]+\\d{4}")

        /**
         * An "Altijd inplannen" series (its id is fixed per time, [RoutineEvents]) that was ended after
         * the change [op] was made here: another device gave the routine other times, and this change would
         * bring the old series back beside the new one (audit 2026-12-22, round 12). Windows/web: endedSince.
         */
        private fun endedSince(op: OutboxOp, id: String, event: JsonObject?): Boolean {
            if (!SERIES_ID.matches(id)) return false
            val ended = event.s("updated")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return false
            return ended > op.at + CLOCK_MS
        }

        /**
         * The queued create [req] of the Google event [id] as a patch of that event: every field the
         * create holds (the changes merged into it too), with its own query (sendUpdates).
         */
        fun existingEventPatch(req: OutboxRequest, id: String?): OutboxRequest {
            val obj = req.body as? JsonObject
            val body = obj.orEmpty()
            val eventId = id ?: obj.s("id") ?: ""
            return req.copy(method = "PATCH", path = req.path.trimEnd('/') + "/" + enc(eventId), body = JsonObject(body - "id"))
        }

        /** A new Google event id (base32hex, as Google allows ids chosen by the app): an offline insert sent twice stays one event. */
        fun newEventId(random: Random = Random.Default): String {
            val chars = "0123456789abcdefghijklmnopqrstuv"
            return buildString { repeat(26) { append(chars[random.nextInt(32)]) } }
        }

        /** A Notion property as written (title: [{text}]) in the form Notion reads it back (with plain_text and type). */
        fun readProperty(value: JsonElement): JsonElement {
            val o = value as? JsonObject ?: return value
            val type = o.keys.firstOrNull { it != "type" && it != "id" } ?: return value
            val v = o.getValue(type)
            val read = if ((type == "title" || type == "rich_text") && v is JsonArray) {
                JsonArray(
                    v.map { r ->
                        val x = r as? JsonObject ?: return@map r
                        val plain = x.s("plain_text") ?: x.o("text").s("content") ?: ""
                        JsonObject(mapOf("type" to JsonPrimitive("text")) + x + ("plain_text" to JsonPrimitive(plain)))
                    },
                )
            } else {
                v
            }
            return JsonObject(mapOf("type" to JsonPrimitive(type), type to read))
        }

        fun readProperties(props: JsonObject?): JsonObject = JsonObject(props.orEmpty().mapValues { (_, v) -> readProperty(v) })

        private fun iso(ms: Long): String =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").format(Instant.ofEpochMilli(ms).atOffset(ZoneOffset.UTC))

        /** The answer the app gets for a queued write. [current] is the item as this phone knows it (raw), or null. */
        fun optimisticAnswer(service: String, req: OutboxRequest, d: OutboxWrite, tempId: String?, current: JsonObject?, now: Long): JsonObject? {
            val body = (req.body as? JsonObject).orEmpty()
            val updated = JsonPrimitive(iso(now))
            if (d.action == "delete" && service != "notion") return null
            if (service == "google") {
                if (d.action == "create") {
                    val base = mapOf("status" to JsonPrimitive("confirmed"), "organizer" to jsonOf("self" to true), "htmlLink" to JsonPrimitive(""))
                    return JsonObject(base + body + mapOf("id" to (body["id"] ?: JsonNull), "updated" to updated))
                }
                return JsonObject(mergeBodies(current, if (d.action == "move") JsonObject(emptyMap()) else JsonObject(body)) + mapOf("id" to JsonPrimitive(d.target), "updated" to updated))
            }
            if (service == "notion") {
                if (d.action == "create") {
                    return JsonObject(
                        mapOf(
                            "object" to JsonPrimitive("page"),
                            "id" to JsonPrimitive(tempId),
                            "url" to JsonPrimitive("https://www.notion.so/$tempId"),
                            "archived" to JsonPrimitive(false),
                            "parent" to (body["parent"] ?: JsonNull),
                            "created_time" to updated,
                            "last_edited_time" to updated,
                            "properties" to readProperties(body["properties"] as? JsonObject),
                        ),
                    )
                }
                val cur = current.orEmpty()
                val archived = body["archived"] ?: cur["archived"] ?: JsonPrimitive(false)
                val props = (cur["properties"] as? JsonObject).orEmpty() + readProperties(body["properties"] as? JsonObject)
                return JsonObject(
                    mapOf("object" to JsonPrimitive("page")) + cur + mapOf(
                        "id" to JsonPrimitive(d.target),
                        "archived" to archived,
                        "last_edited_time" to updated,
                        "properties" to JsonObject(props),
                    ),
                )
            }
            if (d.action == "create") return JsonObject(body + ("id" to JsonPrimitive(tempId)))
            return JsonObject(current.orEmpty() + body + ("id" to JsonPrimitive(d.target)))
        }

        /** The title written in a Notion page body (its "title" property), for messages. */
        fun notionTitle(body: JsonObject?): String? {
            val props = body.o("properties") ?: return null
            val title = props.values.firstNotNullOfOrNull { (it as? JsonObject)?.get("title") as? JsonArray } ?: return null
            return title.joinToString("") { r -> (r as? JsonObject).let { it.s("plain_text") ?: it.o("text").s("content").orEmpty() } }.ifEmpty { null }
        }

        /** Two queued bodies for the same item as one: the later wins per field (Notion: per property). */
        fun mergeBodies(a: JsonElement?, b: JsonElement?): JsonObject {
            val x = (a as? JsonObject).orEmpty()
            val y = (b as? JsonObject).orEmpty()
            val out = LinkedHashMap<String, JsonElement>(x)
            out.putAll(y)
            if (x["properties"] != null || y["properties"] != null) {
                out["properties"] = JsonObject((x["properties"] as? JsonObject).orEmpty() + (y["properties"] as? JsonObject).orEmpty())
            }
            // Google merges a patch's extendedProperties key by key (an event's Planner project and colour).
            val ex = x["extendedProperties"] as? JsonObject
            val ey = y["extendedProperties"] as? JsonObject
            if (ex != null && ey != null) {
                val ext = LinkedHashMap<String, JsonElement>(ex)
                ext.putAll(ey)
                for (k in listOf("private", "shared")) {
                    if (ex[k] != null || ey[k] != null) ext[k] = JsonObject((ex[k] as? JsonObject).orEmpty() + (ey[k] as? JsonObject).orEmpty())
                }
                out["extendedProperties"] = JsonObject(ext)
            }
            return JsonObject(out)
        }

        /** An item's change stamp in ms: a number (ClickUp) or an ISO time (Google, Notion). */
        fun stampMs(raw: JsonElement?): Long? {
            val p = raw as? JsonPrimitive ?: return null
            if (p is JsonNull) return null
            val s = p.contentOrNull?.trim().orEmpty()
            if (s.isEmpty()) return null
            if (s.all { it.isDigit() }) return s.toLongOrNull()
            return runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
                ?: runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
        }

        /** True when the item changed elsewhere after [since] (ms). Notion keeps the edit time to the minute, so there only a later minute counts. */
        fun changedAfter(service: String, stamp: Long?, since: Long?): Boolean {
            if (stamp == null || since == null) return false
            if (service == "notion") return Math.floorDiv(stamp, 60_000L) > Math.floorDiv(since, 60_000L)
            return stamp > since
        }

        /** How many lost changes are kept to tell ([Outbox.keepUntold]). */
        private const val UNTOLD_MAX = 20

        /** No answer, a refused sign-in, too many calls or a server error: try again later. */
        fun isTransient(status: Int): Boolean = status == 0 || status == 401 || status == 408 || status == 429 || status >= 500

        /** An answer that leaves open whether the write was done; a refused sign-in or "too many calls" means it was not. */
        private fun isUnknown(status: Int): Boolean = status == 0 || status == 408 || status >= 500

        private val GOOGLE_RATE_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded")

        /** [isTransient], Notion busy with another change (409) and Google's 403 for too many calls (reason rateLimitExceeded or userRateLimitExceeded). */
        fun isTransient(service: String, res: OutboxResponse): Boolean {
            if (isTransient(res.status) || (service == "notion" && res.status == 409)) return true
            if (res.status != 403 || (service != "google" && service != "gtasks")) return false
            return (res.data as? JsonObject).o("error").a("errors").any { (it as? JsonObject).s("reason") in GOOGLE_RATE_REASONS }
        }

        private fun encode(req: OutboxRequest) = PlannerJson.encodeToString(OutboxRequest.serializer(), req)

        private fun encode(op: OutboxOp) = PlannerJson.encodeToString(OutboxOp.serializer(), op)

        private fun replaceIn(req: OutboxRequest, from: String, to: String): OutboxRequest =
            PlannerJson.decodeFromString(OutboxRequest.serializer(), replaceId(encode(req), from, to))

        private fun replaceIn(op: OutboxOp, from: String, to: String): OutboxOp =
            PlannerJson.decodeFromString(OutboxOp.serializer(), replaceId(encode(op), from, to))

        /**
         * [text] with the temporary id [temp] replaced by [real]: as it is, in links (a page's
         * address, which has no dashes) and, without its dash, in the key of a Notion task.
         */
        fun replaceId(text: String, temp: String, real: String): String {
            if (!isTempId(temp) || "local" !in text) return text.replace(temp, real)
            fun bare(x: String) = x.replace("-", "")
            return text.replace("notion.so/$temp", "notion.so/${bare(real)}").replace(temp, real).replace(bare(temp), bare(real))
        }

        /** The message of a refusal, as the services word it. */
        fun errorOf(data: JsonElement?): String? {
            val o = data as? JsonObject ?: return null
            return o.o("error").s("message") ?: o.s("message") ?: o.s("err") ?: (o["error"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        }

        /**
         * [loaded] with the items that have a queued write ([targets], by [idOf]) as this phone has
         * them in [local]: a refresh never undoes a waiting offline change. A queued delete keeps
         * the item hidden; a queued create or change keeps the local copy (none: hidden). Items
         * [idOf] gives no id for are left alone.
         */
        fun <T> keepLocal(loaded: List<T>, local: List<T>, targets: Map<String, String>, idOf: (T) -> String?): List<T> {
            if (targets.isEmpty()) return loaded
            val localById = local.mapNotNull { x -> idOf(x)?.let { it to x } }.toMap()
            val out = ArrayList<T>()
            val seen = HashSet<String>()
            for (x in loaded) {
                val id = idOf(x)
                val action = id?.let { targets[it] }
                if (id == null || action == null) {
                    out += x
                    continue
                }
                if (action == "delete") continue
                localById[id]?.let { if (seen.add(id)) out += it }
            }
            for ((id, action) in targets) {
                if (action == "delete" || id in seen) continue
                localById[id]?.let { if (seen.add(id)) out += it }
            }
            return out
        }
    }
}
