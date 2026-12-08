package to.wim.planner.notify

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps the running-timer notification as a foreground service, as Time Tracker does: Android
 * only colours the whole notification in the project's colour for a foreground service. The
 * service itself does nothing while the timer runs: Android's own clock counts the elapsed time in
 * the notification (issue #217: redrawing it every second showed as background battery use). It
 * stops when [Notifications.timer] is cleared.
 */
class TimerService : Service() {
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
        val n = Notifications.timerNotification(this, spec)
        try {
            ServiceCompat.startForeground(this, Notifications.TIMER_ID, n, foregroundType())
        } catch (_: RuntimeException) {
            // Not allowed now (Android 12+ from the background): the plain notification stays.
            Notifications.post(this, Notifications.TIMER_ID, n)
            stopSelf()
        }
        return START_NOT_STICKY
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
