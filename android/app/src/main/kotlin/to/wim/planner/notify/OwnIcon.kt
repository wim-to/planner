package to.wim.planner.notify

import android.app.Notification
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat

/**
 * Android 17 shows the app's icon on a notification instead of its small icon. Planner's
 * notifications keep their own: the calendar for events, the check for tasks, the timer for time.
 */
fun NotificationCompat.Builder.ownIcon(): NotificationCompat.Builder = apply {
    if (Build.VERSION.SDK_INT >= 37) addExtras(Bundle().apply { putBoolean(Notification.EXTRA_PREFER_SMALL_ICON, true) })
}
