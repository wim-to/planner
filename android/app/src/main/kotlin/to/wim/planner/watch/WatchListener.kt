package to.wim.planner.watch

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import to.wim.planner.PlannerApp
import to.wim.planner.notify.Alarms
import to.wim.planner.notify.Background

/**
 * A tap on the watch ([WatchAction]): stop or start a timer, tick a task off, or send the watch
 * what it shows. Done here as the app does it, then answered with a [WatchResult]. The watch has
 * already asked for any confirmation.
 */
class WatchListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchCodec.ACTION_PATH) return
        val action = WatchCodec.action(event.data) ?: return
        val app = application as PlannerApp
        // Play services calls this on its own background thread and waits: the work is done before the service may stop.
        runBlocking {
            app.ensureStarted()
            if (action.type == WatchAction.REFRESH) {
                WatchSync.push(app, force = true)
                Alarms.refreshSoon(app, false)
                return@runBlocking
            }
            val result = WatchActions.run(app, action)
            WatchSync.answer(app, event.sourceNodeId, result)
            Background.update(app)
        }
    }
}
