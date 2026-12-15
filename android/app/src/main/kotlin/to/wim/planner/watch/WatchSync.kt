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
import to.wim.planner.data.model.PlaceViews
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.TimePeriod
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
        val st = repo.withAhead(repo.state.value)
        val settings = repo.settings.value
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val (place, overview) = places(app, st, settings, scope, now, zone)
        val snapshot = WatchData.build(
            st = st,
            settings = settings,
            filter = PanelFilter.tasks(device::get),
            now = now,
            zone = zone,
            signedIn = app.accounts.isConnected(Service.GOOGLE),
            canComplete = repo::canComplete,
            lang = AppLanguage.locale(settings.lang, Locale.getDefault()).toLanguageTag(),
            scope = scope,
            routines = routines(app, scope),
            place = place,
            overview = overview,
        )
        if (!force && WatchData.same(last, snapshot)) return
        val request = PutDataRequest.create(WatchCodec.SNAPSHOT_PATH).setData(WatchCodec.encode(snapshot)).setUrgent()
        // A phone without Google Play services, or no watch at all: the watch app simply has nothing new.
        if (runCatching { Wearable.getDataClient(app).putDataItem(request).await() }.isSuccess) last = snapshot
    }

    /**
     * The watch's Vandaag and Overzicht (redesign step 5) as the phone's own, with the watch's Filter
     * applied: this week's entries come from the repository's copy ([to.wim.planner.data.repo.PlannerRepository.weekEntries]).
     */
    private suspend fun places(
        app: PlannerApp,
        st: to.wim.planner.data.repo.PlannerState,
        settings: to.wim.planner.data.model.PlannerSettings,
        scope: WidgetScope,
        now: Long,
        zone: ZoneId,
    ): Pair<PlaceViews.Today, PlaceViews.Overview> {
        val shown = scope.state(st)
        val d = shown.data
        val store = app.routines
        val rs = store.state.value.takeIf { store.ready() && it.loaded }
        val list = rs?.let { scope.routines(it.list, settings.projects) }.orEmpty()
        val logs = rs?.all.orEmpty()
        val entries = (d.entries + d.recent + shown.toggl).distinctBy { it.id }
        val today = PlaceViews.today(now, ScheduleInput(d.calendars, d.events, d.tasks, entries), st.membership, list, logs, settings, zone)
        val week = withTimeoutOrNull(8_000) { runCatching { app.repository.weekEntries().entries }.getOrNull() }.orEmpty()
        val overview = PlaceViews.overview(
            TimePeriod(TimePeriod.Kind.WEEK), now, d.tasks.filter { !it.calendarOnly }, list, logs, scope.entries((week + entries).distinctBy { it.id }),
            settings.copy(projects = settings.projects.filter { scope.projectShown(it.id) }), zone, d.events, st.data.rangeFrom, st.data.rangeTo,
        )
        return today to overview
    }

    /** The Routines page, in the app's language; null when Routines is not set up (or not loaded yet). */
    private fun routines(app: PlannerApp, scope: WidgetScope): List<to.wim.planner.watch.WatchRoutine>? {
        val store = app.routines
        val st = store.state.value
        if (!store.ready() || !st.loaded) return null
        val words = app.inAppLanguage()
        // The watch's Filter leaves out the routines of its hidden projects (as a Routines widget's own choice).
        val settings = app.repository.settings.value
        val rows = to.wim.planner.data.model.Routines.widgetRows(to.wim.planner.data.model.Routines.overview(scope.routines(st.list, settings.projects), st.all, store.now(), settings.weekStart, to.wim.planner.data.model.RoutineOrder.of(settings)))
        return WatchData.routines(rows, words.getString(R.string.routine_today), settings.projects) { done, target -> words.getString(R.string.routine_progress, done, target) }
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
        val request = PutDataRequest.create(WatchCodec.REMINDERS_PATH).setData(WatchCodec.encode(reminders)).setUrgent()
        if (runCatching { Wearable.getDataClient(context).putDataItem(request).await() }.isSuccess) lastReminders = reminders
    }

    /**
     * A watch has its own alarm for the reminder [id] ([WatchCodec.SCHEDULED_PATH], the copy on this
     * phone, also while the watch is out of reach): it shows it itself, so the phone's notification
     * stays off the watch and doesn't arrive there a second time later.
     */
    suspend fun watchHas(context: Context, id: String): Boolean =
        withTimeoutOrNull(SCHEDULED_TIMEOUT_MS) {
            runCatching {
                val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WatchCodec.SCHEDULED_PATH).build()
                val items = Wearable.getDataClient(context).getDataItems(uri).await()
                try {
                    items.any { item -> item.data?.let { WatchCodec.scheduled(it) }?.ids?.contains(id) == true }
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
                val nodes = Wearable.getCapabilityClient(context)
                    .getCapability(WatchCodec.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
                val bytes = WatchCodec.encode(notice)
                nodes.count { node ->
                    runCatching { Wearable.getMessageClient(context).sendMessage(node.id, WatchCodec.NOTICE_PATH, bytes).await() }.isSuccess
                } > 0
            }.getOrDefault(false)
        } ?: false

    /** A reminder's alarm may run about ten seconds; the phone's notification must still come in time. */
    private const val NOTICE_TIMEOUT_MS = 4_000L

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
