package to.wim.planner.notify

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import to.wim.planner.PlannerApp
import to.wim.planner.widget.WidgetClock
import to.wim.planner.widget.Widgets

/**
 * Keeps the running-timer notification as a foreground service, as Time Tracker does: the whole
 * notification in the project's colour and the elapsed time redrawn every second. It shows what
 * [Notifications.timer] holds and stops when that is cleared. With the screen off nobody sees the
 * notification, so it is not redrawn then: the ticking stops and starts again when the screen
 * comes on, so a timer that runs all day doesn't keep the phone busy every second.
 */
class TimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    /** The elapsed time at the last tick, to see the timer pass its first hour. */
    private var lastElapsed: Long? = null
    /** Stops and restarts the ticking as the screen goes off and on; registered while the service runs. */
    private var screen: BroadcastReceiver? = null
    private val ticker = object : Runnable {
        override fun run() {
            val spec = Notifications.timer
            if (spec == null) {
                stopSelf()
                return
            }
            // Screen off: wait for it to come on ([screen] starts the ticking again).
            if (getSystemService(PowerManager::class.java)?.isInteractive == false) return
            Notifications.post(this@TimerService, Notifications.TIMER_ID, Notifications.timerNotification(this@TimerService, spec, ticking = true))
            // The timer widget writes the hour itself only once it is reached: redraw it then.
            val elapsed = System.currentTimeMillis() - spec.start
            val before = lastElapsed
            lastElapsed = elapsed
            if (before != null && WidgetClock.reachedHour(before, elapsed)) {
                val app = application as PlannerApp
                app.appScope.launch { Widgets.updateAll(app) }
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val spec = Notifications.timer
        if (spec == null) {
            // Started for a timer that has stopped since: Android still wants the foreground call first.
            runCatching {
                val n = androidx.core.app.NotificationCompat.Builder(this, Notifications.CH_TIMER)
                    .setSmallIcon(to.wim.planner.R.drawable.ic_notify_timer)
                    .ownIcon()
                    .setSilent(true)
                    .build()
                ServiceCompat.startForeground(this, Notifications.TIMER_ID, n, foregroundType())
            }
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val n = Notifications.timerNotification(this, spec, ticking = true)
        try {
            ServiceCompat.startForeground(
                this,
                Notifications.TIMER_ID,
                n,
                foregroundType(),
            )
        } catch (_: RuntimeException) {
            // Not allowed now (Android 12+ from the background): the plain notification stays.
            Notifications.post(this, Notifications.TIMER_ID, Notifications.timerNotification(this, spec, ticking = false))
            stopSelf()
            return START_NOT_STICKY
        }
        listenToScreen()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000L)
        return START_NOT_STICKY
    }

    private fun listenToScreen() {
        if (screen != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                handler.removeCallbacks(ticker)
                // Screen on: the right time at once, then every second again.
                if (intent.action == Intent.ACTION_SCREEN_ON) handler.post(ticker)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screen = receiver
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        screen?.let { runCatching { unregisterReceiver(it) } }
        screen = null
        super.onDestroy()
    }

    private fun foregroundType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        /** Starts (or refreshes) the service; false when Android does not allow it right now. */
        fun start(ctx: Context): Boolean = try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, TimerService::class.java))
            true
        } catch (_: RuntimeException) {
            false
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, TimerService::class.java))
        }
    }
}
