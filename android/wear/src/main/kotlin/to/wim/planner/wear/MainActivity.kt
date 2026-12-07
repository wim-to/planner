package to.wim.planner.wear

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import to.wim.planner.watch.WatchAction
import to.wim.planner.wear.ui.PlannerWearApp

/** The watch app: Kalender, Taken and Tijd as three pages, as the phone's tabs. */
class MainActivity : ComponentActivity() {
    /** Where a tile, complication or the timer chip asked to open, and what to do there. */
    private val request = mutableStateOf<Opened?>(null)

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        Surfaces.update(this)
        lifecycleScope.launch { Notices.advertise(this@MainActivity) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchStore.current(this)
        request.value = opened(intent)
        setContent { PlannerWearApp(request) }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        request.value = opened(intent)
    }

    override fun onStart() {
        super.onStart()
        // The last snapshot the Data Layer holds, then ask the phone for a fresh one.
        lifecycleScope.launch {
            // Whether the phone should send reminders here (notifications may have been switched on or off).
            Notices.advertise(this@MainActivity)
            WatchStore.load(this@MainActivity)
            WatchStore.send(this@MainActivity, WatchAction(WatchStore.newId(), WatchAction.REFRESH))
        }
    }

    private fun opened(intent: Intent?): Opened? {
        val screen = intent?.getStringExtra(EXTRA_SCREEN) ?: return null
        return Opened(screen, intent.getStringExtra(EXTRA_ACTION))
    }

    /** [screen]: one of the SCREEN_* values, [task], "item/<key>" or [NOTICE] and a target; [action]: [ACTION_STOP] or [start]. */
    data class Opened(val screen: String, val action: String?, val at: Long = System.nanoTime())

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_ACTION = "action"
        const val SCREEN_CALENDAR = "calendar"
        const val SCREEN_TASKS = "tasks"
        const val SCREEN_TIME = "time"
        const val SCREEN_TIMER = "timer"
        const val SCREEN_START = "start"
        const val ACTION_STOP = "stop"
        /** A reminder's target ([WatchView.noticeScreen]), worked out when it opens. */
        const val NOTICE = "notice:"

        fun task(id: String) = "task/$id"
        fun start(kind: String, id: String) = "start:$kind:$id"
    }
}
