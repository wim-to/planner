package to.wim.planner.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A reminder swiped away on the watch: the phone takes its copy away too (Wim, 2026-12-18). */
class NoticeDismissedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ids = intent.getStringArrayExtra(EXTRA_IDS)?.toList().orEmpty()
        if (ids.isEmpty()) return
        val app = context.applicationContext
        val done = goAsync()
        scope.launch {
            try {
                // A broadcast may run about ten seconds.
                withTimeoutOrNull(8_000L) { WatchStore.dismiss(app, ids) }
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        const val EXTRA_IDS = "ids"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
