package to.wim.planner.data.repo

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.model.SyncMerge

/** A synced document on this device: what it is now and what it was at the last successful sync. */
data class SyncState(
    val local: JsonObject = JsonObject(emptyMap()),
    val base: JsonObject? = null,
    val baseUpdatedAt: Long = 0,
    /** Whose document this is ([DocSyncer.ownerOf] the main account's address); null: not known. */
    val owner: String? = null,
    /** Since when the server says it no longer has this document ([DocSyncer.GONE_MS]); null: it has it. */
    val gone: Long? = null,
    /** Documents sent without an answer (the first and the last one): the server may have them. */
    val lost: List<JsonObject> = emptyList(),
) {
    val dirty: Boolean get() = local != (base ?: JsonObject(emptyMap()))
}

/** The two server calls a [DocSyncer] needs (SyncClient in the app, a fake in tests). */
interface DocApi {
    suspend fun get(): SyncedDoc?

    suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult
}

interface SyncStateStore {
    suspend fun load(): SyncState

    suspend fun save(state: SyncState)
}

/**
 * Keeps one synced document (settings or planning) in step with the server (spec section 3):
 * pull, merge on a newer remote, push local changes with `baseUpdatedAt`, and on 409 merge with
 * what the other device saved and push again. Plain Kotlin, tested on the JVM.
 */
class DocSyncer(
    private val api: DocApi,
    private val store: SyncStateStore,
    /** Re-applies this device's changes onto a remote document: (remote, local, base) -> merged. */
    private val merge: (JsonObject, JsonObject, JsonObject?) -> JsonObject,
    /** Brings a document into the form this app writes, so unchanged defaults don't count as edits. */
    private val normalize: (JsonObject) -> JsonObject = { it },
    /** The document as a fresh install writes it: what "unchanged" means before the first sync. */
    private val defaults: JsonObject = JsonObject(emptyMap()),
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** One [sync] at a time: two at once would each push from the state the other is changing. */
    private val lock = Mutex()

    /**
     * Every read-change-write of the stored state, short and never across a network call: a local
     * change ([update]) that lands while a sync is under way is never written over by that sync.
     */
    private val stateLock = Mutex()

    suspend fun current(): JsonObject = store.load().local

    /**
     * The account with [owner] signs in on a phone without one. A document that was synced with
     * another account (Android put back a backup of it) or with one nobody knows is forgotten:
     * merged, its settings would end up in this account. True when that happened. A document that
     * was never synced was made here without an account and goes along.
     */
    suspend fun claim(owner: String?): Boolean = lock.withLock {
        stateLock.withLock {
            val s = store.load()
            val other = s.baseUpdatedAt > 0 && (owner == null || s.owner != owner)
            store.save(if (other) SyncState(owner = owner) else s.copy(owner = owner, gone = null))
            other
        }
    }

    /** Whether this device holds changes the server doesn't have yet. */
    suspend fun dirty(): Boolean = normalized(store.load()).dirty

    /** Whose document this is, when known ([SyncState.owner]). */
    suspend fun owner(): String? = store.load().owner

    /** Notes whose document this is while that account is signed in (also for one from before this was kept). */
    suspend fun own(owner: String) = stateLock.withLock {
        val s = store.load()
        if (s.owner != owner) store.save(s.copy(owner = owner))
    }

    /** Forgets the document and its sync state (sign-out): the next account starts as a fresh install. */
    suspend fun clear() = lock.withLock { stateLock.withLock { store.save(SyncState()) } }

    /**
     * Stores a local change (sync with [sync] afterwards, debounced by the caller). [from] is the
     * document the caller changed into [local]: with it only that change is put on the stored copy,
     * so a newer copy a sync took in meanwhile is not written back over with older values.
     */
    suspend fun update(local: JsonObject, from: JsonObject? = null) = stateLock.withLock {
        val s = store.load()
        val stored = normalize(s.local)
        val known = if (from == null || from == stored) local else SyncMerge.merge3(stored, local, from) as? JsonObject ?: local
        // What a newer app wrote and this one doesn't know stays in the document.
        val next = SyncMerge.withUnknown(s.local, known, normalize)
        if (s.local != next) store.save(s.copy(local = next))
    }

    /**
     * Pulls and pushes. Returns the local document after the sync. Throws the server's or the
     * network's error; the local copy is kept, so nothing the user changed is lost. A document the
     * server lost is made again once it said so for [GONE_MS].
     */
    suspend fun sync(): JsonObject = lock.withLock {
        val remote = try {
            api.get()
        } catch (e: ApiException) {
            if (e.code == 401) setGone(null)
            throw e
        }
        // Read after the GET: a change made while it was under way is merged, not overwritten.
        var s = stateLock.withLock {
            val loaded = store.load()
            if (remote != null && remote.updatedAt > loaded.baseUpdatedAt) adopt(loaded, remote).also { store.save(it) } else loaded
        }
        var tries = 0
        while (normalized(s).dirty && tries++ < 4) {
            val sent = s
            val answer = try {
                api.put(sent.local, sent.baseUpdatedAt)
            } catch (e: Exception) {
                withContext(NonCancellable) {
                    stateLock.withLock { store.load().let { store.save(it.copy(lost = (it.lost.take(1) + sent.local).distinct())) } }
                }
                throw e
            }
            when (val r = answer) {
                is PutResult.Saved -> s = stateLock.withLock {
                    // Keep edits made while the PUT was under way: they stay local changes.
                    store.load().copy(base = sent.local, baseUpdatedAt = r.updatedAt, gone = null, lost = emptyList()).also { store.save(it) }
                }
                is PutResult.Conflict -> s = stateLock.withLock {
                    adopt(store.load(), r.remote).also { store.save(it) }
                }
                is PutResult.Gone -> {
                    val since = sent.gone ?: now()
                    if (now() - since < GONE_MS) {
                        setGone(since)
                        throw r.error
                    }
                    s = stateLock.withLock { store.load().copy(baseUpdatedAt = 0, gone = null).also { store.save(it) } }
                }
            }
        }
        s.local
    }

    private suspend fun setGone(at: Long?) = stateLock.withLock {
        val s = store.load()
        if (s.gone != at) store.save(s.copy(gone = at))
    }

    private fun normalized(s: SyncState) = s.copy(base = normalize(s.base ?: defaults), local = normalize(s.local))

    private fun adopt(s: SyncState, remote: SyncedDoc): SyncState {
        val local = normalize(s.local)
        // The server has what this phone sent itself, only the answer got lost: what changed here since
        // (undone, say) is the difference with that (audit 2026-12-22, round 10).
        // Compared as this app writes it: the server turns 8.0 into 8.
        val there = normalize(remote.data)
        val base = normalize(s.lost.firstOrNull { it == remote.data || normalize(it) == there } ?: s.base ?: defaults)
        val merged = if (s.local.isEmpty() || local == base) remote.data else SyncMerge.withUnknown(remote.data, merge(there, local, base), normalize)
        return SyncState(local = merged, base = remote.data, baseUpdatedAt = remote.updatedAt, owner = s.owner)
    }

    companion object {
        /**
         * How long the server must say that this phone's document is gone before it is made again.
         * "Delete your data" on another device ends every sign-in, but the server may still know one
         * for 5 minutes (worker/src/sync.js CACHE_MS): a phone that hasn't signed in again must not
         * bring the data back. Windows: lib/syncDoc.js.
         */
        const val GONE_MS = 6 * 60_000L

        /** An account's address as kept with its documents: a hash, because the settings go into Android's backup. */
        fun ownerOf(email: String?): String? = email?.trim()?.lowercase()?.takeIf { '@' in it }?.let {
            java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
        }
    }
}
