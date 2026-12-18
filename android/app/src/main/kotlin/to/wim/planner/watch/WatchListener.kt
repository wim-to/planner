package to.wim.planner.watch

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import to.wim.planner.PlannerApp
import to.wim.planner.data.model.runSuspendCatching
import to.wim.planner.notify.Alarms
import to.wim.planner.notify.Background

/**
 * A tap on the watch ([WatchAction]): stop or start a timer, tick a task off, or send the watch
 * what it shows. Done here as the app does it, then answered with a [WatchResult]. The watch has
 * already asked for any confirmation.
 */
class WatchListener : WearableListenerService() {
    /** The watch changed its Filter: send it a snapshot without what it now leaves out. */
    override fun onDataChanged(events: DataEventBuffer) {
        var changed = false
        events.forEach { event ->
            if (event.dataItem.uri.path != WatchCodec.FILTER_PATH) return@forEach
            WatchSync.filterChanged(if (event.type == DataEvent.TYPE_DELETED) null else event.dataItem.data?.let { WatchCodec.filter(it) })
            changed = true
        }
        if (!changed) return
        val app = application as PlannerApp
        runBlocking {
            // Never let a snapshot that can't be made stop Planner: the watch keeps what it has.
            runSuspendCatching {
                app.ensureStarted()
                WatchSync.push(app, force = true)
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path == WatchCodec.DISMISS_PATH) {
            // Swiped away, tapped or answered on the watch: the phone's copy goes too.
            WatchCodec.dismiss(event.data)?.let { runCatching { to.wim.planner.notify.Notifications.dismissedElsewhere(this, it.ids) } }
            return
        }
        if (event.path != WatchCodec.ACTION_PATH) return
        val action = WatchCodec.action(event.data) ?: return
        val app = application as PlannerApp
        // Play services calls this on its own background thread and waits: the work is done before the service may stop.
        runBlocking {
            if (action.type == WatchAction.REFRESH) {
                runSuspendCatching {
                    app.ensureStarted()
                    WatchSync.push(app, force = true)
                    Alarms.refreshSoon(app, false)
                }
                return@runBlocking
            }
            // The watch always gets an answer: anything that goes wrong here is "Lukte niet" on the
            // watch, never 20 seconds of waiting and "Telefoon niet bereikbaar".
            val result = runSuspendCatching {
                app.ensureStarted()
                WatchActions.run(app, action)
            }.getOrElse { WatchResult(action.id, false, WatchResult.FAILED) }
            WatchSync.answer(app, event.sourceNodeId, result)
            runSuspendCatching { Background.update(app) }
        }
    }
}
