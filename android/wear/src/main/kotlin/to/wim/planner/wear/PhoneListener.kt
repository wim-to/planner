package to.wim.planner.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import to.wim.planner.watch.WatchCodec

/** Receives the phone's snapshots, answers and reminders, also while the watch app is closed. */
class PhoneListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { event ->
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == WatchCodec.SNAPSHOT_PATH) {
                event.dataItem.data?.let { WatchStore.receive(this, it) }
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WatchCodec.RESULT_PATH -> WatchStore.answer(event.data)
            WatchCodec.NOTICE_PATH -> WatchCodec.notice(event.data)?.let { Notices.show(this, it) }
        }
    }
}
