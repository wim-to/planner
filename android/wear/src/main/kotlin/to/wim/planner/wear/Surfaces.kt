package to.wim.planner.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import to.wim.planner.wear.complications.NextComplication
import to.wim.planner.wear.complications.RoutinesComplication
import to.wim.planner.wear.complications.TasksComplication
import to.wim.planner.wear.complications.TimerComplication
import to.wim.planner.wear.tiles.NextTile
import to.wim.planner.wear.tiles.RoutinesTile
import to.wim.planner.wear.tiles.TasksTile
import to.wim.planner.wear.tiles.TimerTile

/** Everything outside the app that shows the snapshot: tiles, complications, the running timer. */
object Surfaces {
    private const val CHANNEL = "timer"
    private const val TIMER_ID = 1

    fun update(context: Context) {
        val app = context.applicationContext
        listOf(TimerTile::class.java, NextTile::class.java, TasksTile::class.java, RoutinesTile::class.java).forEach {
            runCatching { TileService.getUpdater(app).requestUpdate(it) }
        }
        listOf(TimerComplication::class.java, NextComplication::class.java, TasksComplication::class.java, RoutinesComplication::class.java).forEach {
            runCatching { ComplicationDataSourceUpdateRequester.create(app, ComponentName(app, it)).requestUpdateAll() }
        }
        timer(app)
    }

    /** Opens the app on [screen] (MainActivity.SCREEN_*), with [action] to do there first. */
    fun open(context: Context, screen: String, action: String? = null, code: Int = 0): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SCREEN, screen)
        action?.let { intent.putExtra(MainActivity.EXTRA_ACTION, it) }
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /**
     * While a timer runs, an ongoing notification with its time on the watch face, as Wear OS does
     * for a workout, showing the project, the task, its start time and a Stop button: a Live Update on Wear OS 7 (status chip with the time), an Ongoing Activity
     * before that. The phone's own timer notification stays on the phone (local only), so the watch
     * never shows it twice.
     */
    private fun timer(app: Context) {
        val manager = NotificationManagerCompat.from(app)
        val snap = WatchStore.current(app)
        val running = snap?.running
        if (running == null) {
            manager.cancel(TIMER_ID)
            return
        }
        if (ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        // In the phone app's words, titled as the phone's own timer notification ("Project – description").
        val context = PhoneLook.context(app, snap)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_timer), NotificationManager.IMPORTANCE_LOW),
        )
        val open = open(app, MainActivity.SCREEN_TIMER)
        // As the tile: Stop opens the timer and asks first. The phone checks the fields with Notion,
        // so this never trusts what the watch was last told about them.
        val stop = Surfaces.open(app, MainActivity.SCREEN_TIMER, MainActivity.ACTION_STOP, code = 1)
        val title = WatchView.timerTitle(running.project, running.title, context.getString(R.string.timer))
        // The project as the title, the task under it and when it started, so nothing is cut off.
        val (heading, task) = WatchView.timerLines(running.project, running.title, context.getString(R.string.timer))
        val since = context.getString(R.string.timer_since, PhoneLook.clock(running.start, snap))
        val builder = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify_timer)
            // Android 17 shows the app icon on a notification; this one keeps its own (as the phone).
            .apply { if (android.os.Build.VERSION.SDK_INT >= 37) addExtras(android.os.Bundle().apply { putBoolean(android.app.Notification.EXTRA_PREFER_SMALL_ICON, true) }) }
            .setContentTitle(heading)
            .setContentText(task ?: since)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(task, since).joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            // Wear OS 7: a Live Update, with the elapsed time in its status chip (counted by Wear OS).
            .setRequestPromotedOngoing(true)
            .setSilent(true)
            .setUsesChronometer(true)
            .setWhen(running.start)
            .setContentIntent(open)
            .addAction(R.drawable.ic_w_stop, context.getString(R.string.timer_stop), stop)
        // The ongoing chip counts from SystemClock.elapsedRealtime(), not wall-clock time.
        val zero = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - running.start)
        OngoingActivity.Builder(app, TIMER_ID, builder)
            .setStaticIcon(R.drawable.ic_notify_timer)
            .setTouchIntent(open)
            .setTitle(title)
            .setStatus(Status.Builder().addTemplate("#time# · $title").addPart("time", Status.StopwatchPart(zero)).build())
            .build()
            .apply(app)
        runCatching { manager.notify(TIMER_ID, builder.build()) }
    }
}
