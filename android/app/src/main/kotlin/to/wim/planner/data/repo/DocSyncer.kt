package to.wim.planner.data.repo

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.model.SyncMerge

/** A synced document on this device: what it is now and what it was at the last successful sync. */
data class SyncState(
    val local: JsonObject = JsonObject(emptyMap()),
    val base: JsonObject? = null,
    val baseUpdatedAt: Long = 0,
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
) {
    /** One [sync] at a time: two at once would each push from the state the other is changing. */
    private val lock = Mutex()

    /**
     * Every read-change-write of the stored state, short and never across a network call: a local
     * change ([update]) that lands while a sync is under way is never written over by that sync.
     */
    private val stateLock = Mutex()

    suspend fun current(): JsonObject = store.load().local

    /** Forgets the document and its sync state (sign-out): the next account starts as a fresh install. */
    suspend fun clear() = lock.withLock { stateLock.withLock { store.save(SyncState()) } }

    /**
     * Stores a local change (sync with [sync] afterwards, debounced by the caller). [from] is the
     * document the caller changed into [local]: with it only that change is put on the stored copy,
     * so a newer copy a sync took in meanwhile is not written back over with older values.
     */
    suspend fun update(local: JsonObject, from: JsonObject? = null) = stateLock.withLock {
        val s = store.load()
        val next = if (from == null || from == s.local) local else SyncMerge.merge3(s.local, local, from) as? JsonObject ?: local
        if (s.local != next) store.save(s.copy(local = next))
    }

    /**
     * Pulls and pushes. Returns the local document after the sync. Throws the server's or the
     * network's error; the local copy is kept, so nothing the user changed is lost.
     */
    suspend fun sync(): JsonObject = lock.withLock {
        val remote = api.get()
        // Read after the GET: a change made while it was under way is merged, not overwritten.
        var s = stateLock.withLock {
            val loaded = store.load()
            if (remote != null && remote.updatedAt > loaded.baseUpdatedAt) adopt(loaded, remote).also { store.save(it) } else loaded
        }
        var tries = 0
        while (normalized(s).dirty && tries++ < 4) {
            val sent = s
            when (val r = api.put(sent.local, sent.baseUpdatedAt)) {
                is PutResult.Saved -> s = stateLock.withLock {
                    // Keep edits made while the PUT was under way: they stay local changes.
                    store.load().copy(base = sent.local, baseUpdatedAt = r.updatedAt).also { store.save(it) }
                }
                is PutResult.Conflict -> s = stateLock.withLock {
                    adopt(store.load(), r.remote).also { store.save(it) }
                }
            }
        }
        s.local
    }

    private fun normalized(s: SyncState) = s.copy(base = normalize(s.base ?: defaults), local = normalize(s.local))

    private fun adopt(s: SyncState, remote: SyncedDoc): SyncState {
        val local = normalize(s.local)
        val base = normalize(s.base ?: defaults)
        val merged = if (s.local.isEmpty() || local == base) remote.data else merge(normalize(remote.data), local, base)
        return SyncState(local = merged, base = remote.data, baseUpdatedAt = remote.updatedAt)
    }
}
