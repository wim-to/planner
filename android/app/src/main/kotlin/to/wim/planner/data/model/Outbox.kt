package to.wim.planner.data.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * A create whose answer was lost ([OutboxOp.tried]) may have reached the service: the item is looked
 * for first ([OutboxLookup]) and used when it is there; deleting such an item offline deletes the
 * one that was made after all.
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
)

/** A create that was sent at [at] with [body] without anyone knowing whether it arrived. */
@Serializable
data class OutboxTry(val at: Long, val body: JsonElement? = null)

/** A queued write. [n] keeps the order, [at] is when it was made here, [temp] the temporary id of a new item, [deleted] a tried create that was deleted again. */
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
)

/** The stored queue; [written] holds when this phone last wrote an item ("service:id" to ms). */
@Serializable
data class OutboxState(val ops: List<OutboxOp> = emptyList(), val written: Map<String, Long> = emptyMap())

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
    var label: (service: String, req: OutboxRequest, d: OutboxWrite) -> String = { _, _, _ -> "" },
    var onChange: (count: Int) -> Unit = {},
    var onRemap: (tempId: String, realId: String, service: String, data: JsonElement?) -> Unit = { _, _, _, _ -> },
    var accountExists: (service: String, acct: String?) -> Boolean = { _, _ -> true },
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

    /** Temporary ids and the real ones they became: a write can still come with the temporary one. */
    private val realIds = LinkedHashMap<String, String>()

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
        if (state.ops.isEmpty()) state = state.copy(written = emptyMap())
        storage.save(if (state.ops.isEmpty()) null else PlannerJson.encodeToString(OutboxState.serializer(), state))
        _waiting.value = state.ops.size
        onChange(state.ops.size)
    }

    private fun tempId() = TEMP + now().toString(36) + random.nextInt(1_000_000_000).toString(36)

    private fun sameTarget(op: OutboxOp, service: String, target: String?) =
        op.service == service && target != null && (op.d.target == target || op.temp == target)

    /** The service and request for a full [url] under one of [bases], or null when no queue covers it. */
    fun route(method: String, url: String, body: JsonElement?): Pair<String, OutboxRequest>? {
        val (service, req) = route(bases, url) ?: return null
        val full = req.copy(method = method.uppercase(), body = body)
        return if (describe(service, full) == null) null else service to full
    }

    /** [triedAt]: the write was sent then, and nobody knows whether it arrived. */
    private fun enqueue(service: String, req: OutboxRequest, d: OutboxWrite, triedAt: Long? = null): OutboxResponse {
        synchronized(lock) { return enqueueLocked(service, req, d, triedAt) }
    }

    private fun enqueueLocked(service: String, req: OutboxRequest, d: OutboxWrite, triedAt: Long?): OutboxResponse {
        val at = now()
        val cur = if (d.target != null) current(service, d) else null
        val name = label(service, req, d)
        val temp = if (d.action == "create" && d.target == null) tempId() else null
        val answer = optimisticAnswer(service, req, d, temp, cur, at)
        // The last queued write for the same item: merge into it where possible.
        val idx = if (d.target == null) -1 else state.ops.indexOfLast { sameTarget(it, service, d.target) }
        val last = if (idx == -1 || state.ops[idx].n == inflight) null else state.ops[idx]
        val ops = state.ops.toMutableList()
        // An event that may exist already is moved after its create: made again in the other calendar it would be there twice.
        if (last != null && last.d.action == "create" && !(d.action == "move" && last.tried != null)) {
            if (d.action == "delete") {
                // It may exist. A Google event has the id it got here, so its delete is sent; another
                // item is looked for when the queue is sent, and deleted when it is there.
                val look = last.tried != null && service != "google"
                val rest = ops.filter { it.n == inflight || (look && it.n == last.n) || !sameTarget(it, service, d.target) }
                    .map { if (look && it.n == last.n) it.copy(at = at, deleted = true) else it }
                state = state.copy(ops = rest)
                if (last.tried != null && !look) {
                    seq += 1
                    state = state.copy(ops = state.ops + OutboxOp(seq, service, req, d.copy(check = null), at, null, last.label.ifEmpty { name }))
                }
                save()
                return OutboxResponse(200, answer, queued = true)
            }
            var body = mergeBodies(last.req.body, if (d.action == "move") null else req.body)
            // Notion: an item that is not sent yet is simply not archived.
            if (service == "notion" && (req.body as? JsonObject)?.containsKey("archived") == true) body = JsonObject(body - "archived")
            var lreq = last.req.copy(body = body)
            // Moving an event that is not sent yet: create it in the other calendar.
            val dest = req.query["destination"]
            if (d.action == "move" && dest != null) lreq = lreq.copy(path = "calendars/${enc(dest)}/events")
            ops[idx] = last.copy(at = at, req = lreq, deleted = false)
            state = state.copy(ops = ops)
            save()
            return OutboxResponse(200, answer, queued = true)
        }
        if (last != null && d.action == "update" && last.d.action == "update" && last.req.method == req.method && last.req.path == req.path && last.req.query == req.query) {
            ops[idx] = last.copy(at = at, label = name.ifEmpty { last.label }, req = last.req.copy(body = mergeBodies(last.req.body, req.body)))
            state = state.copy(ops = ops)
            save()
            return OutboxResponse(200, answer, queued = true)
        }
        // A create holds the whole event: changes to it that still wait add nothing (Undo of a delete).
        if (d.action == "create" && d.target != null) ops.removeAll { it.n != inflight && it.d.action == "update" && sameTarget(it, service, d.target) }
        seq += 1
        ops += OutboxOp(seq, service, req, d, at, temp, name, if (d.action == "create" && triedAt != null) OutboxTry(triedAt, req.body) else null)
        state = state.copy(ops = ops)
        save()
        return OutboxResponse(200, answer, queued = true)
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
        realIds.clear()
        state = OutboxState()
        save()
    }

    fun count(): Int = pending()

    fun list(): List<OutboxOp> = synchronized(lock) { state.ops.toList() }

    fun flushing(): Boolean = flushLock.isLocked

    /**
     * Sends [req] or, when it is a write that cannot be sent now, queues it and answers at once.
     * Writes to one item go one after another: an older one that gets no answer is queued first, and
     * the newer one then comes behind it instead of being undone by it when the queue is sent.
     */
    suspend fun request(service: String, req: OutboxRequest): OutboxResponse {
        val asked = session
        val key = "$service:${describe(service, req)?.target ?: return requestNow(service, req, asked)}"
        val turn = synchronized(turns) { turns.getOrPut(key) { Turn() }.also { it.users++ } }
        try {
            return turn.lock.withLock { requestNow(service, req, asked) }
        } finally {
            synchronized(turns) { if (--turn.users == 0) turns.remove(key) }
        }
    }

    private suspend fun requestNow(service: String, req: OutboxRequest, asked: Int): OutboxResponse {
        // Signed out while it waited for its turn.
        if (asked != session) return OutboxResponse(0)
        var r = req
        var d = describe(service, r) ?: return send(service, r)
        // Asked with the temporary id of an item that was sent meanwhile.
        d.target?.takeIf { isTempId(it) }?.let { temp -> synchronized(lock) { realIds[temp] }?.let { real -> r = replaceIn(r, temp, real) } }
        d = describe(service, r) ?: d
        // A new Google event gets its id here, so sending it twice never makes two events.
        if (service == "google" && d.action == "create" && d.target == null) {
            val id = newEventId(random)
            r = r.copy(body = JsonObject((r.body as? JsonObject).orEmpty() + ("id" to JsonPrimitive(id))))
            d = d.copy(target = id)
        }
        // Behind the writes of the same account that wait, so their order is kept.
        if (pendingFor(service, r.acct)) return enqueue(service, r, d)
        val sentAt = now()
        val res = send(service, r)
        // Signed out while it was sent: never kept for the account that signs in next.
        if (res.status == 0) return if (asked == session) enqueue(service, r, d, sentAt) else res
        if (d.action == "create") (res.data as? JsonObject).s("id")?.let { remember(service, it) }
        return res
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

    /** What looking for the item of a create came to: [wait] when that can't be told now, [item] null when it isn't there. */
    private class Found(val item: JsonObject? = null, val wait: Boolean = false)

    private suspend fun findMade(op: OutboxOp, tried: OutboxTry): Found {
        val first = OutboxLookup.request(op.service, op.req, tried.at) ?: return Found()
        var again = false
        while (true) {
            var req: OutboxRequest? = first
            var page = 0
            while (req != null && page < OutboxLookup.PAGES) {
                val res = trySend(op.service, req)
                if (isTransient(op.service, res)) return Found(wait = true)
                // The list can't be read (no access any more): the create itself gets the service's answer.
                if (res.status !in 200..299) return Found()
                val data = res.data as? JsonObject
                val item = OutboxLookup.items(op.service, data).firstOrNull { x ->
                    synchronized(lock) { "${op.service}:${x.s("id")}" !in known } && OutboxLookup.isMadeFrom(op.service, tried.body as? JsonObject, x)
                }
                if (item != null) return Found(item)
                req = OutboxLookup.next(op.service, req, data)
                page += 1
            }
            // A service needs a moment before a new item shows up in its lists.
            val young = SETTLE_MS - (now() - tried.at)
            if (again || young <= 0) return Found()
            pause(minOf(young, SETTLE_MS))
            again = true
        }
    }

    /** The item of [op] exists: what is left of the create is its later changes, or its delete. */
    private fun adopt(op: OutboxOp, tried: OutboxTry, item: JsonObject, report: Report, done: MutableSet<Int>) {
        val id = item.s("id") ?: return
        remember(op.service, id)
        synchronized(lock) {
            val req = if (op.deleted) OutboxLookup.deletion(op.service, op.req, id) else OutboxLookup.laterChanges(op.service, op.req, tried.body as? JsonObject, id)
            if (req != null) {
                val d = describe(op.service, req) ?: OutboxWrite("delete", id)
                state = state.copy(ops = state.ops.map { if (it.n == op.n) it.copy(req = req, d = d, temp = null, tried = null, deleted = false) else it })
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
            state = state.copy(written = state.written + ("${op.service}:$id" to maxOf(stamp ?: 0, now())))
            save()
        }
    }

    /** The real id of an item made here replaces its temporary one in the waiting writes and in the app. */
    private fun remap(op: OutboxOp, realId: String?, data: JsonElement?) {
        val temp = op.temp ?: return
        if (realId == null || realId == temp) return
        synchronized(lock) {
            realIds[temp] = realId
            if (realIds.size > KNOWN_MAX) realIds.remove(realIds.keys.first())
            state = state.copy(
                ops = state.ops.map { o ->
                    if (!encode(o).contains(temp)) return@map o
                    val req = replaceIn(o.req, temp, realId)
                    val nd = describe(o.service, req) ?: o.d
                    o.copy(req = req, d = nd.copy(target = nd.target ?: o.d.target))
                },
            )
        }
        onRemap(temp, realId, op.service, data)
    }

    /** Takes a write out of the queue; a create that will never be sent takes the writes for its item along. */
    private fun drop(op: OutboxOp, withDependents: Boolean) = synchronized(lock) {
        val temp = op.temp
        state = state.copy(
            ops = state.ops.filter { o ->
                o.n != op.n && !(withDependents && temp != null && encode(o.req).contains(temp))
            },
        )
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
            val op = synchronized(lock) { state.ops.firstOrNull { it.n !in done && blockKey(it) !in blocked } } ?: break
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
        if (!accountExists(op.service, op.req.acct)) {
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
            if (res.status == 404 || res.status == 410) {
                drop(op, false)
                synchronized(lock) { save() }
                if (d.action != "delete") report.gone += OutboxItem(op.service, op.label)
                return
            }
            if (res.status in 200..299) {
                val data = res.data as? JsonObject
                val stamp = stampMs(d.stamp?.let { data?.get(it) })
                val own = synchronized(lock) { state.written["${op.service}:${d.target}"] }
                if (changedAfter(op.service, stamp, maxOf(op.at, own ?: 0))) {
                    drop(op, false)
                    synchronized(lock) { save() }
                    report.conflicts += OutboxItem(op.service, op.label.ifEmpty { data.s("summary") ?: data.s("name") ?: data.s("title") ?: "" })
                    return
                }
            }
        }
        if (d.action == "create") {
            val tried = op.tried
            if (tried != null && op.service != "google") {
                val made = findMade(op, tried)
                if (made.wait) {
                    blocked += blockKey(op)
                    return
                }
                // Emptied meanwhile (signed out): nothing of it is sent or shown any more.
                if (synchronized(lock) { state.ops.none { it.n == op.n } }) return
                if (made.item != null) {
                    adopt(op, tried, made.item, report, done)
                    return
                }
                if (op.deleted) {
                    // Never made, and not wanted any more.
                    drop(op, false)
                    synchronized(lock) { save() }
                    return
                }
            }
            // Kept before it is sent: an app that is stopped before the answer leaves a try behind.
            op = update(op) { it.copy(tried = OutboxTry(now(), it.req.body)) } ?: return
        }
        var res = trySend(op.service, op.req)
        // A Google event already made (409): the first try reached Google but its answer was lost.
        // Changes made since then were merged into this create, so they still have to be written:
        // they go to the event as a patch (Wim, 2026-12-07: an event moved to 19:40 stayed at 20:00).
        val made = op.service == "google" && d.action == "create" && res.status == 409
        if (made) res = trySend(op.service, existingEventPatch(op.req, d.target))
        if (isTransient(op.service, res)) {
            // Refused without being done (too many calls, sign in again): the next try is a first one.
            if (d.action == "create" && !made && !isUnknown(res.status)) update(op) { it.copy(tried = null) }
            blocked += blockKey(op)
            return
        }
        if (made && (res.status == 404 || res.status == 410)) {
            // Deleted in Google meanwhile.
            drop(op, true)
            synchronized(lock) { save() }
            report.gone += OutboxItem(op.service, op.label)
            return
        }
        val ok = res.status in 200..299 ||
            (d.action == "delete" && (res.status == 404 || res.status == 410))
        drop(op, !ok)
        if (!ok) {
            synchronized(lock) { save() }
            report.failed += OutboxFailure(op.service, op.label, errorOf(res.data) ?: "HTTP ${res.status}")
            return
        }
        report.sent += 1
        val data = res.data as? JsonObject
        val realId = if (d.action == "create") data.s("id") ?: d.target else d.target
        if (d.action == "create" && realId != null) remember(op.service, realId)
        remap(op, realId, res.data)
        val stamp = stampMs(STAMPS[op.service]?.let { data?.get(it) })
        synchronized(lock) {
            if (realId != null) state = state.copy(written = state.written + ("${op.service}:$realId" to maxOf(stamp ?: 0, now())))
            save()
        }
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

    companion object {
        const val TEMP = "local-"

        private const val SETTLE_MS = 5000L

        private const val KNOWN_MAX = 200

        /** [OutboxFailure.error] of a write whose account is no longer connected. */
        const val NO_ACCOUNT = "account_disconnected"

        fun isTempId(id: String?): Boolean = id != null && id.startsWith(TEMP)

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
                            "url" to JsonPrimitive(""),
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

        /** No answer, a refused sign-in, too many calls or a server error: try again later. */
        fun isTransient(status: Int): Boolean = status == 0 || status == 401 || status == 408 || status == 429 || status >= 500

        /** An answer that leaves open whether the write was done; a refused sign-in or "too many calls" means it was not. */
        private fun isUnknown(status: Int): Boolean = status == 0 || status == 408 || status >= 500

        private val GOOGLE_RATE_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded")

        /** [isTransient], and Google's 403 for too many calls (reason rateLimitExceeded or userRateLimitExceeded). */
        fun isTransient(service: String, res: OutboxResponse): Boolean {
            if (isTransient(res.status)) return true
            if (res.status != 403 || (service != "google" && service != "gtasks")) return false
            return (res.data as? JsonObject).o("error").a("errors").any { (it as? JsonObject).s("reason") in GOOGLE_RATE_REASONS }
        }

        private fun encode(req: OutboxRequest) = PlannerJson.encodeToString(OutboxRequest.serializer(), req)

        private fun encode(op: OutboxOp) = PlannerJson.encodeToString(OutboxOp.serializer(), op)

        private fun replaceIn(req: OutboxRequest, from: String, to: String): OutboxRequest =
            PlannerJson.decodeFromString(OutboxRequest.serializer(), encode(req).split(from).joinToString(to))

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
