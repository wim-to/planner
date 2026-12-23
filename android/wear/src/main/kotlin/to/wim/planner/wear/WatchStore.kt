package to.wim.planner.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchDismiss
import to.wim.planner.watch.WatchFilter
import to.wim.planner.watch.WatchResult
import to.wim.planner.watch.WatchSnapshot

/**
 * The watch's copy of what the phone sent (docs/architecture.md, "Watch"). Kept in a file so
 * tiles, complications and the app show the last known state at once, even without the phone.
 * Nothing goes online from the watch: every action is a message to Planner on the phone.
 */
object WatchStore {
    /** The result the watch shows when it finds no phone with Planner (or can't send to it). */
    const val UNREACHABLE = "unreachable"

    /** The phone got the tap but sent no answer in time ("Telefoon antwoordt niet"). */
    const val NO_ANSWER = "no_answer"

    /**
     * How long the watch waits for the phone's answer: longer than the phone's own time limit on a
     * request to Notion, ClickUp or Google (20 s to connect, 30 s to read, data/api/Http.kt), so a
     * slow network on the phone ends in its own answer instead of "Telefoon antwoordt niet". It was
     * 20 s, shorter than one slow request (Wim, 2026-12-17: ticking a task off on the watch said
     * "Telefoon niet bereikbaar").
     */
    const val ANSWER_MS = 60_000L

    private const val FILE = "snapshot.json"
    private val state = MutableStateFlow<WatchSnapshot?>(null)
    private val results = MutableSharedFlow<WatchResult>(extraBufferCapacity = 8)
    @Volatile private var loaded = false

    val snapshot: StateFlow<WatchSnapshot?> = state.asStateFlow()
    val answers: SharedFlow<WatchResult> = results

    /** The last snapshot, read from the file the first time. */
    fun current(context: Context): WatchSnapshot? {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val file = File(context.filesDir, FILE)
                    if (file.exists()) state.value = WatchCodec.snapshot(file.readBytes())
                    loaded = true
                }
            }
        }
        return state.value
    }

    /** A snapshot from the phone: keep it and redraw every surface. */
    fun receive(context: Context, bytes: ByteArray) {
        val snap = WatchCodec.snapshot(bytes) ?: return
        current(context)
        state.value = snap
        runCatching { File(context.filesDir, FILE).writeBytes(bytes) }
        // Signed out on the phone: what it reminded of goes too.
        if (!snap.signedIn) {
            Notices.clear(context)
            WatchAlarms.clear(context)
        }
        Surfaces.update(context)
    }

    fun answer(bytes: ByteArray) {
        WatchCodec.result(bytes)?.let { results.tryEmit(it) }
    }

    /** Fetch the phone's latest snapshot from the Data Layer (it may have come while the watch slept). */
    suspend fun load(context: Context) {
        current(context)
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchCodec.SNAPSHOT_PATH).build()
        val items = runCatching { Wearable.getDataClient(context).getDataItems(uri).await() }.getOrNull() ?: return
        try {
            items.forEach { item -> item.data?.let { receive(context, it) } }
        } finally {
            items.release()
        }
        // The coming reminders for the watch's own alarms, also from while the watch slept.
        val reminders = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchCodec.REMINDERS_PATH).build()
        val more = runCatching { Wearable.getDataClient(context).getDataItems(reminders).await() }.getOrNull() ?: return
        try {
            more.forEach { item -> item.data?.let { WatchAlarms.receive(context, it) } }
        } finally {
            more.release()
        }
    }

    /**
     * Send [action] to Planner on the phone and wait for its answer. When no phone with Planner
     * is reachable the answer is [UNREACHABLE]; when it doesn't answer in time, [NO_ANSWER].
     */
    suspend fun send(context: Context, action: WatchAction, waitMs: Long = ANSWER_MS): WatchResult {
        val capable = runCatching {
            Wearable.getCapabilityClient(context)
                .getCapability(WatchCodec.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes.toList()
        }.getOrDefault(emptyList())
        // Wear OS can lose an app's capability for a while after the phone app is updated (Wim,
        // 2026-12-17: "Telefoon niet bereikbaar" at once on 3.7.0): then the connected phone itself.
        val connected = if (capable.isNotEmpty()) emptyList() else runCatching { Wearable.getNodeClient(context).connectedNodes.await() }.getOrDefault(emptyList())
        val node = phoneNode(capable, connected) ?: return WatchResult(action.id, false, UNREACHABLE)
        return coroutineScope {
            // Listen before sending: a quick answer ("Rond af op je telefoon") can come before
            // sendMessage reports back, and an answer nobody listens for is lost.
            val answer = async(start = CoroutineStart.UNDISPATCHED) { answers.filter { it.id == action.id }.first() }
            val sent = runCatching {
                Wearable.getMessageClient(context).sendMessage(node.id, WatchCodec.ACTION_PATH, WatchCodec.encode(action)).await()
            }.isSuccess
            if (!sent || action.type == WatchAction.REFRESH) {
                answer.cancel()
                return@coroutineScope WatchResult(action.id, sent, if (sent) null else UNREACHABLE)
            }
            withTimeoutOrNull(waitMs) { answer.await() } ?: WatchResult(action.id, false, NO_ANSWER).also { answer.cancel() }
        }
    }

    /**
     * A reminder's notification was taken away here (swiped or tapped): the phone's copy goes too
     * (Wim, 2026-12-18). No answer; out of reach it simply stays there.
     */
    suspend fun dismiss(context: Context, ids: List<String>) {
        if (ids.isEmpty()) return
        val capable = runCatching {
            Wearable.getCapabilityClient(context)
                .getCapability(WatchCodec.PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes.toList()
        }.getOrDefault(emptyList())
        val connected = if (capable.isNotEmpty()) emptyList() else runCatching { Wearable.getNodeClient(context).connectedNodes.await() }.getOrDefault(emptyList())
        val node = phoneNode(capable, connected) ?: return
        runCatching { Wearable.getMessageClient(context).sendMessage(node.id, WatchCodec.DISMISS_PATH, WatchCodec.encode(WatchDismiss(ids))).await() }
    }

    /**
     * The phone to send a tap to: one that says it has Planner ([WatchCodec.PHONE_CAPABILITY]),
     * nearby first; without one, a [connected] phone (nearby first). Planner there answers; a
     * phone without it doesn't, and the watch then says "Telefoon antwoordt niet".
     */
    fun phoneNode(capable: List<Node>, connected: List<Node>): Node? =
        capable.firstOrNull { it.isNearby } ?: capable.firstOrNull() ?: connected.firstOrNull { it.isNearby } ?: connected.firstOrNull()

    fun newId(): String = UUID.randomUUID().toString()

    private const val FILTER_FILE = "filter.json"
    private val filterState = MutableStateFlow(WatchFilter())
    @Volatile private var filterLoaded = false

    /** What this watch leaves out (its Filter), read from its file the first time. */
    fun filter(context: Context): StateFlow<WatchFilter> {
        if (!filterLoaded) {
            synchronized(this) {
                if (!filterLoaded) {
                    val file = File(context.filesDir, FILTER_FILE)
                    if (file.exists()) WatchCodec.filter(file.readBytes())?.let { filterState.value = it }
                    filterLoaded = true
                }
            }
        }
        return filterState.asStateFlow()
    }

    /**
     * A switch in Filter changed: keep it here and put it on the Data Layer. The phone sends a
     * snapshot without what is left out; out of reach, it gets the choice when they meet again.
     */
    suspend fun setFilter(context: Context, filter: WatchFilter) {
        filter(context)
        filterState.value = filter
        val bytes = WatchCodec.encode(filter)
        runCatching { File(context.filesDir, FILTER_FILE).writeBytes(bytes) }
        val request = PutDataRequest.create(WatchCodec.FILTER_PATH).setData(bytes).setUrgent()
        runCatching { Wearable.getDataClient(context).putDataItem(request).await() }
    }

}

/** Waits for a Play services task without the extra coroutines library. */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont: CancellableContinuation<T> ->
    addOnCompleteListener { task ->
        val error = task.exception
        if (error != null) cont.resumeWith(Result.failure(error)) else if (task.isCanceled) cont.cancel() else cont.resume(task.result)
    }
}
