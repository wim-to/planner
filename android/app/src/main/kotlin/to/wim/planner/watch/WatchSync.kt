package to.wim.planner.watch

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.PlannerApp
import to.wim.planner.notify.inAppLanguage
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.WatchData
import to.wim.planner.data.model.WidgetScope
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
        val scope = WidgetScope.of(filter(app))
        val snapshot = WatchData.build(
            st = repo.withAhead(repo.state.value),
            settings = repo.settings.value,
            filter = PanelFilter.tasks(device::get),
            now = System.currentTimeMillis(),
            zone = ZoneId.systemDefault(),
            signedIn = app.accounts.isConnected(Service.GOOGLE),
            canComplete = repo::canComplete,
            lang = AppLanguage.locale(repo.settings.value.lang, Locale.getDefault()).toLanguageTag(),
            scope = scope,
            routines = routines(app, scope),
            // Planned routines on the Kalender page, as the phone's calendar and the widgets show them.
            routineList = routineState(app)?.let { scope.routines(it.list) },
            routineLogs = routineState(app)?.all.orEmpty(),
            series = routineState(app)?.series.orEmpty(),
        ).copy(filterCategories = categories(app, scope.hiddenCategories))
        if (!force && WatchData.same(last, snapshot)) return
        val request = PutDataRequest.create(WatchCodec.SNAPSHOT_PATH).setData(WatchCodec.encode(WatchData.fit(snapshot) { WatchCodec.encode(it).size })).setUrgent()
        // A phone without Google Play services, or no watch at all: the watch app simply has nothing new.
        if (runCatching { Wearable.getDataClient(app).putDataItem(request).await() }.isSuccess) last = snapshot
    }

    /** The Routines page, in the app's language; null when Routines is not set up (or not loaded yet). */
    private fun routines(app: PlannerApp, scope: WidgetScope): List<to.wim.planner.watch.WatchRoutine>? {
        val store = app.routines
        val st = store.state.value
        if (!store.ready() || !st.loaded) return null
        val words = app.inAppLanguage()
        // The watch's Filter leaves out its hidden categories (as a Routines widget's own choice).
        val now = store.now()
        val sections = to.wim.planner.data.model.Routines.widgetSections(to.wim.planner.data.model.Routines.overview(scope.routines(st.list), st.all, now, app.repository.settings.value.weekStart, to.wim.planner.data.model.RoutineOrder.of(app.repository.settings.value)))
        val settings = app.repository.settings.value
        val dueNow = { r: to.wim.planner.data.model.Routine -> to.wim.planner.data.model.Routines.countDueNow(r, st.all, now.toLocalDate(), settings.weekStart) }
        // Each routine in its own project's colour (routines come from every project's routine databases), under the Routines tab's headings.
        return WatchData.routineSections(sections, words.getString(R.string.routine_today), now, settings.routines?.cats.orEmpty(), settings.projects, dueNow) { done, target -> words.getString(R.string.routine_progress, done, target) }
    }

    /** The routines and their log when Routines is set up and loaded; null otherwise. */
    private fun routineState(app: PlannerApp): to.wim.planner.data.repo.RoutinesState? =
        app.routines.state.value.takeIf { app.routines.ready() && it.loaded }

    /**
     * The routine categories the watch's Filter offers ([WatchData.filterCategories]): "Geen categorie"
     * last; none with fewer than two, unless the watch hides one ([hidden]), which it can then show again.
     */
    private fun categories(app: PlannerApp, hidden: Set<String>): List<to.wim.planner.watch.WatchOption> {
        val store = app.routines
        val st = store.state.value
        if (!store.ready() || !st.loaded) return emptyList()
        val cats = WatchData.filterCategories(st.list, to.wim.planner.data.model.RoutineOrder.of(app.repository.settings.value), hidden)
        val none = app.inAppLanguage().getString(R.string.routine_no_category)
        return cats.map { to.wim.planner.watch.WatchOption(it, it.ifEmpty { none }) }
    }

    @Volatile private var watchFilter: WatchFilter? = null
    @Volatile private var filterLoaded = false

    /** The watch changed its Filter ([WatchCodec.FILTER_PATH]): keep it for the next snapshot. */
    fun filterChanged(filter: WatchFilter?) {
        watchFilter = filter
        filterLoaded = true
    }

    /**
     * What the watch leaves out: read from the Data Layer once (it stays there, also while the watch
     * is out of reach), then kept up to date by [filterChanged]. Null: the watch shows everything.
     */
    private suspend fun filter(context: Context): WatchFilter? {
        if (filterLoaded) return watchFilter
        val read = withTimeoutOrNull(FILTER_TIMEOUT_MS) {
            runCatching {
                val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchCodec.FILTER_PATH).build()
                val items = Wearable.getDataClient(context).getDataItems(uri).await()
                try {
                    items.firstNotNullOfOrNull { item -> item.data?.let { WatchCodec.filter(it) } }
                } finally {
                    items.release()
                }
            }
        }
        // Play services answered (with or without a filter): no need to ask again until the watch changes it.
        if (read != null && read.isSuccess) filterChanged(read.getOrNull())
        return read?.getOrNull()
    }

    private const val FILTER_TIMEOUT_MS = 2_000L

    @Volatile private var lastReminders: WatchReminders? = null

    /** Puts the coming reminders on the Data Layer for the watch's own alarms, when they changed. */
    suspend fun reminders(context: Context, reminders: WatchReminders) {
        if (WatchData.same(lastReminders, reminders)) return
        val request = PutDataRequest.create(WatchCodec.REMINDERS_PATH)
            .setData(WatchCodec.encode(WatchData.fit(reminders, { WatchCodec.encode(it).size })))
            .setUrgent()
        if (runCatching { Wearable.getDataClient(context).putDataItem(request).await() }.isSuccess) lastReminders = reminders
    }

    /**
     * A watch has its own alarm for the reminder [id] ([WatchCodec.SCHEDULED_PATH], the copy on this
     * phone, also while the watch is out of reach): it shows it itself, so the phone's notification
     * stays off the watch and doesn't arrive there a second time later.
     */
    suspend fun watchHas(context: Context, id: String, parts: List<String> = emptyList()): Boolean =
        withTimeoutOrNull(SCHEDULED_TIMEOUT_MS) {
            runCatching {
                val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchCodec.SCHEDULED_PATH).build()
                val items = Wearable.getDataClient(context).getDataItems(uri).await()
                try {
                    val scheduled = items.flatMapTo(HashSet()) { item -> item.data?.let { WatchCodec.scheduled(it) }?.ids.orEmpty() }
                    ReminderRules.watchHas(scheduled, id, parts)
                } finally {
                    items.release()
                }
            }.getOrDefault(false)
        } ?: false

    private const val SCHEDULED_TIMEOUT_MS = 2_000L

    /**
     * Hands a reminder to every watch nearby whose Planner app can show notifications (it says so with
     * [WatchCodec.WATCH_CAPABILITY]); that watch shows it as its own notification. True when one got
     * it: the phone's own notification then stays off the watch. False (no such watch in reach, no
     * Play services, too slow): Android copies the phone's notification to the watch as before.
     */
    suspend fun notice(context: Context, notice: WatchNotice): Boolean =
        withTimeoutOrNull(NOTICE_TIMEOUT_MS) {
            runCatching {
                val capable = Wearable.getCapabilityClient(context)
                    .getCapability(WatchCodec.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes.map { it.id }
                // Wear OS can lose a capability for a while: then the connected watches that show their own.
                val nodes = if (capable.isNotEmpty()) capable else ReminderRules.noticeNodes(
                    capable,
                    Wearable.getNodeClient(context).connectedNodes.await().map { it.id },
                    showingWatches(context),
                )
                val bytes = WatchCodec.encode(notice)
                nodes.count { node ->
                    runCatching { Wearable.getMessageClient(context).sendMessage(node, WatchCodec.NOTICE_PATH, bytes).await() }.isSuccess
                } > 0
            }.getOrDefault(false)
        } ?: false

    /** The watches whose [WatchCodec.SCHEDULED_PATH] item lists reminders: their Planner app shows notifications. */
    private suspend fun showingWatches(context: Context): Set<String> {
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchCodec.SCHEDULED_PATH).build()
        val items = Wearable.getDataClient(context).getDataItems(uri).await()
        return try {
            items.mapNotNullTo(HashSet()) { item ->
                item.uri.host?.takeIf { item.data?.let { WatchCodec.scheduled(it) }?.ids.orEmpty().isNotEmpty() }
            }
        } finally {
            items.release()
        }
    }

    /** A reminder's alarm may run about ten seconds; the phone's notification must still come in time. */
    private const val NOTICE_TIMEOUT_MS = 4_000L

    /**
     * A reminder's notification was taken away here (swiped, tapped or a button): the watch takes its
     * copy away too ([ReminderRules.dismissedBy], Wim 2026-12-18). Android's dismissal id only does
     * that for a notification it copies to the watch itself, not for the watch app's own one.
     */
    suspend fun dismiss(context: Context, ids: List<String>) {
        if (ids.isEmpty()) return
        withTimeoutOrNull(NOTICE_TIMEOUT_MS) {
            runCatching {
                val capable = Wearable.getCapabilityClient(context)
                    .getCapability(WatchCodec.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
                // Wear OS can lose a capability for a while after an update: then every connected watch.
                val nodes = capable.ifEmpty { Wearable.getNodeClient(context).connectedNodes.await().toSet() }
                val bytes = WatchCodec.encode(WatchDismiss(ids.distinct()))
                nodes.forEach { node -> runCatching { Wearable.getMessageClient(context).sendMessage(node.id, WatchCodec.DISMISS_PATH, bytes).await() } }
            }
        }
    }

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
