package to.wim.planner.watch

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.PlannerApp
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.WatchData
import to.wim.planner.viewmodel.PanelFilter
import java.time.ZoneId
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Hands the watch app what it shows (a [WatchSnapshot] as one Data Layer item). The Data Layer
 * goes over Bluetooth or the phone's own connection to the watch, through Google Play services; it
 * never reaches the internet. Nothing is sent when nothing changed.
 */
object WatchSync {
    @Volatile private var last: WatchSnapshot? = null

    /** Builds the snapshot from what is loaded now and puts it on the Data Layer when it changed. */
    suspend fun push(app: PlannerApp, force: Boolean = false) {
        val repo = app.repository
        val device = app.device.values.first()
        val snapshot = WatchData.build(
            st = repo.withAhead(repo.state.value),
            settings = repo.settings.value,
            filter = PanelFilter.tasks(device::get),
            now = System.currentTimeMillis(),
            zone = ZoneId.systemDefault(),
            signedIn = app.accounts.isConnected(Service.GOOGLE),
            canComplete = repo::canComplete,
            lang = AppLanguage.locale(repo.settings.value.lang, Locale.getDefault()).toLanguageTag(),
        )
        if (!force && WatchData.same(last, snapshot)) return
        val request = PutDataRequest.create(WatchCodec.SNAPSHOT_PATH).setData(WatchCodec.encode(snapshot)).setUrgent()
        // A phone without Google Play services, or no watch at all: the watch app simply has nothing new.
        if (runCatching { Wearable.getDataClient(app).putDataItem(request).await() }.isSuccess) last = snapshot
    }

    /**
     * Hands a reminder the phone just showed to every watch nearby that runs Planner's watch app,
     * which shows it as its own notification (a tap opens it there). Only a message: nothing waits
     * or repeats when no watch is in reach. At most a few seconds, as a reminder's alarm allows.
     */
    suspend fun notice(context: Context, notice: WatchNotice) {
        withTimeoutOrNull(NOTICE_TIMEOUT_MS) {
            runCatching {
                val nodes = Wearable.getCapabilityClient(context)
                    .getCapability(WatchCodec.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
                val bytes = WatchCodec.encode(notice)
                nodes.forEach { node -> runCatching { Wearable.getMessageClient(context).sendMessage(node.id, WatchCodec.NOTICE_PATH, bytes).await() } }
            }
        }
    }

    private const val NOTICE_TIMEOUT_MS = 8_000L

    /** Sends [result] to the watch ([node]) that asked. */
    suspend fun answer(context: Context, node: String, result: WatchResult) {
        runCatching { Wearable.getMessageClient(context).sendMessage(node, WatchCodec.RESULT_PATH, WatchCodec.encode(result)).await() }
    }
}

/** Waits for a Play services task; its failure is thrown. */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        if (t.isSuccessful) cont.resume(t.result) else cont.resumeWith(Result.failure(t.exception ?: IllegalStateException("Task failed")))
    }
}
