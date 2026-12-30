package to.wim.planner.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchNotice
import to.wim.planner.wear.ui.NotificationsPrompt
import to.wim.planner.wear.ui.PlannerWearApp

/** The watch app: Kalender, Taken and Tijd as three pages, as the phone's tabs. */
class MainActivity : ComponentActivity() {
    /** Where a tile, complication or the timer chip asked to open, and what to do there. */
    private val request = mutableStateOf<Opened?>(null)

    /** Notifications are not allowed here: Kalender offers to allow them. */
    private val notificationsOff = mutableStateOf(false)
    /** The ask came from that button: when Android no longer asks, its settings open instead. */
    private var fromButton = false

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Surfaces.update(this)
        refreshNotifications()
        if (!granted && fromButton && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) openNotificationSettings()
        fromButton = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchStore.current(this)
        // Recreated (Wear OS stops apps in the background) or reopened from Recents, Android hands over
        // the intent the app was first opened with: a reminder's button or tap, handled then. Doing it
        // again sent Snooze or a dismissal a second time, and the returned reminder went at once.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (handlesLaunch(savedInstanceState != null, fromRecents)) request.value = opened(intent)
        setContent { PlannerWearApp(request, NotificationsPrompt(notificationsOff) { allowNotifications() }) }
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

    override fun onResume() {
        super.onResume()
        // Also after coming back from the settings.
        refreshNotifications()
    }

    private fun refreshNotifications() {
        notificationsOff.value = !Notices.canShow(this)
        // Allowed or not decides whether the watch sets its own alarms for the reminders.
        WatchAlarms.schedule(this)
        lifecycleScope.launch { Notices.advertise(this@MainActivity) }
    }

    private fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            fromButton = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))) }
        }
    }

    override fun onStart() {
        super.onStart()
        // The last snapshot the Data Layer holds, then ask the phone for a fresh one.
        lifecycleScope.launch {
            WatchStore.load(this@MainActivity)
            WatchStore.send(this@MainActivity, WatchAction(WatchStore.newId(), WatchAction.REFRESH))
        }
    }

    private fun opened(intent: Intent?): Opened? {
        val screen = intent?.getStringExtra(EXTRA_SCREEN) ?: return null
        // Another app can start this activity too (the launcher and the tiles do): a reminder and its
        // buttons only count from Planner's own notifications.
        val own = intent.component?.className == TAP
        val notice = if (own) intent.getByteArrayExtra(EXTRA_NOTICE)?.let { WatchCodec.notice(it) } else null
        val action = intent.getStringExtra(EXTRA_ACTION)
        // A tap on a reminder (not one of its buttons): the phone's copy goes too (Wim, 2026-12-18).
        if (notice != null && action == null) {
            val app = applicationContext
            lifecycleScope.launch { WatchStore.dismiss(app, Notices.dismissIds(notice)) }
        }
        return Opened(screen, action, notice = notice)
    }

    /**
     * [screen]: one of the SCREEN_* values, [task], [routine], "item/<key>" or [NOTICE] and a target;
     * [action]: [ACTION_STOP], [start] or [quick] (a button on the reminder [notice]).
     */
    data class Opened(val screen: String, val action: String?, val at: Long = System.nanoTime(), val notice: WatchNotice? = null)

    companion object {
        /** The manifest's alias of this activity that only Planner itself can start. */
        private const val TAP = "to.wim.planner.wear.TapActivity"

        /** An intent of Planner's own (notifications, complications) that opens the app. */
        fun tap(context: Context): Intent = Intent().setClassName(context, TAP)

        const val EXTRA_SCREEN = "screen"
        const val EXTRA_ACTION = "action"
        /** The reminder a button was tapped on ([WatchCodec.encode] of its [WatchNotice]). */
        const val EXTRA_NOTICE = "notice"

        /** Whether the intent the activity starts with is new ([recreated] or [fromRecents]: it was handled before). */
        fun handlesLaunch(recreated: Boolean, fromRecents: Boolean): Boolean = !recreated && !fromRecents
        const val SCREEN_CALENDAR = "calendar"
        const val SCREEN_TASKS = "tasks"
        const val SCREEN_ROUTINES = "routines"
        const val SCREEN_TIME = "time"
        const val SCREEN_TIMER = "timer"
        const val SCREEN_START = "start"
        const val SCREEN_FILTER = "filter"
        const val ACTION_STOP = "stop"
        /** A reminder's target ([WatchView.noticeScreen]), worked out when it opens. */
        const val NOTICE = "notice:"

        fun task(id: String) = "task/$id"
        /** An appointment, or Kalender when the watch no longer has it ([WatchView.noticeScreen]). */
        fun event(key: String) = NOTICE + "event:" + key
        fun routine(key: String) = "routine/$key"
        fun start(kind: String, id: String) = "start:$kind:$id"
        /** A button ([WatchNotice.BUTTONS]) on a reminder's notification. */
        fun quick(button: String) = "quick:$button"
    }
}
