package to.wim.planner.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import to.wim.planner.watch.WatchCodec

/** Receives the phone's snapshots, coming reminders, answers and reminders, also while the watch app is closed. */
class PhoneListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            when (event.dataItem.uri.path) {
                WatchCodec.SNAPSHOT_PATH -> event.dataItem.data?.let { WatchStore.receive(this, it) }
                WatchCodec.REMINDERS_PATH -> event.dataItem.data?.let { WatchAlarms.receive(this, it) }
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WatchCodec.RESULT_PATH -> WatchStore.answer(event.data)
            // Swiped away, tapped or answered on the phone: the copy here goes too.
            WatchCodec.DISMISS_PATH -> WatchCodec.dismiss(event.data)?.let { Notices.dismissedElsewhere(this, it.ids) }
            WatchCodec.NOTICE_PATH -> {
                val shown = WatchCodec.notice(event.data)?.let { Notices.show(this, it) } ?: false
                // Notifications were switched off here: stop the phone from sending reminders, so its own come through again.
                if (!shown) {
                    runBlocking { Notices.advertise(this@PhoneListener) }
                    WatchAlarms.schedule(this)
                }
            }
        }
    }
}
