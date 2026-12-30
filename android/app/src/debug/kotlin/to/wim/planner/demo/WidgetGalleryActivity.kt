package to.wim.planner.demo

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.SizeF
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.PlannerApp
import to.wim.planner.widget.DayWidget
import to.wim.planner.widget.MonthWidget
import to.wim.planner.widget.MonthWidgetReceiver
import to.wim.planner.widget.NextWidgetReceiver
import to.wim.planner.widget.NowWidget
import to.wim.planner.widget.OverviewWidget
import to.wim.planner.widget.OverviewWidgetReceiver
import to.wim.planner.widget.PlanningWidget
import to.wim.planner.widget.PlanningWidgetReceiver
import to.wim.planner.widget.RoutinesWidget
import to.wim.planner.widget.RoutinesWidgetReceiver
import to.wim.planner.widget.TasksWidget
import to.wim.planner.widget.TasksWidgetReceiver
import to.wim.planner.widget.TimeWidget
import to.wim.planner.widget.TimerWidgetReceiver
import to.wim.planner.widget.TodayWidgetReceiver
import to.wim.planner.widget.WeekWidget
import to.wim.planner.widget.WeekWidgetReceiver
import to.wim.planner.widget.Widgets
import java.io.File
import kotlin.coroutines.resume

/**
 * Debug builds only: draws every widget in the sizes people give them and keeps a picture of each in
 * `files/gallery`, without a launcher (docs/testing.md, "Emulator tests", part `gallery`). It holds the
 * widgets as a launcher does, for which a computer has to allow it first:
 *
 *     adb shell appwidget grantbind --package <package> --user 0
 *     adb shell am start -n <package>/to.wim.planner.demo.WidgetGalleryActivity --es name light [--ez idle true]
 *
 * [NAME] goes before each picture's name; [IDLE] stops the running timer first; [REPEAT] also makes
 * each widget [REPEATS] times and logs an error when one comes out empty; the file
 * `<name>.done` says that all are there.
 */
class WidgetGalleryActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var host: AppWidgetHost

    private class Shown(val name: String, val widget: () -> GlanceAppWidget, val receiver: Class<*>, val sizes: List<Pair<Int, Int>>)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(NAME) ?: "gallery"
        val idle = intent.getBooleanExtra(IDLE, false)
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(0x6E, 0x86, 0x8C)) }
        setContentView(root)
        host = AppWidgetHost(this, HOST)
        host.deleteHost()
        host.startListening()
        scope.launch {
            val dir = File(filesDir, "gallery").apply { mkdirs() }
            val app = application as PlannerApp
            app.ensureStarted()
            withTimeoutOrNull(LOAD_MS) { app.repository.state.first { it.data.updatedAt != null && !it.loading } }
            if (app.routines.ready() && !app.routines.state.value.loaded) runCatching { app.routines.load() }
            if (idle) app.repository.runningEntry()?.let { runCatching { app.repository.stopTimer(it, null) } }
            for (w in WIDGETS) for ((width, height) in w.sizes) {
                runCatching { picture(root, w, width, height, File(dir, "$name-${w.name}-${width}x$height.png")) }
                    .onFailure { Log.e("Planner", "Gallery: ${w.name} $width x $height", it) }
            }
            File(dir, "$name.done").writeText("")
            finish()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        host.stopListening()
        super.onDestroy()
    }

    private suspend fun picture(root: FrameLayout, w: Shown, width: Int, height: Int, file: File) {
        // Android stops telling a host that fell behind on heavy updates; listening again repairs that.
        host.stopListening()
        host.startListening()
        val manager = AppWidgetManager.getInstance(this)
        val id = host.allocateAppWidgetId()
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(width.toFloat(), height.toFloat())))
        }
        check(manager.bindAppWidgetIdIfAllowed(id, ComponentName(this, w.receiver), options)) { "not allowed: run appwidget grantbind first" }
        val density = resources.displayMetrics.density
        val view = host.createView(applicationContext, id, manager.getAppWidgetInfo(id))
        view.setPadding(0, 0, 0, 0)
        val margin = (MARGIN * density).toInt()
        root.removeAllViews()
        root.addView(
            view,
            FrameLayout.LayoutParams((width * density).toInt(), (height * density).toInt()).apply { setMargins(margin, (TOP * density).toInt(), 0, 0) },
        )
        withContext(Dispatchers.Default) { Widgets.draw(this@WidgetGalleryActivity, w.widget(), GlanceAppWidgetManager(this@WidgetGalleryActivity).getGlanceIdBy(id)) }
        // Until the widget took the place of the start layout; the rows of a list come a moment later.
        val drawn = withTimeoutOrNull(DRAWN_MS) { while (starting(view)) delay(100) }
        checkNotNull(drawn) { "not drawn" }
        delay(SETTLE_MS)
        // A heavy widget can take longer than that to reach the screen on a slow emulator.
        checkNotNull(withTimeoutOrNull(DRAWN_MS) { repeat(2) { frame(view) } }) { "not on the screen" }
        check(!starting(view)) { "the start layout came back" }
        val edge = margin / 2
        val area = Rect(view.left - edge, view.top - edge, view.right + edge, view.bottom + edge)
        val bitmap = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
        val copied = suspendCancellableCoroutine { c -> PixelCopy.request(window, area, bitmap, { c.resume(it) }, Handler(Looper.getMainLooper())) }
        check(copied == PixelCopy.SUCCESS) { "no picture: $copied" }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (intent.getBooleanExtra(REPEAT, false)) repeated(w, id, options)
        host.deleteAppWidgetId(id)
    }

    /** Makes the widget's picture many times as the app does; one that comes out empty is an error in the log. */
    private suspend fun repeated(w: Shown, id: Int, options: Bundle) = withContext(Dispatchers.Default) {
        val glanceId = GlanceAppWidgetManager(this@WidgetGalleryActivity).getGlanceIdBy(id)
        val weights = List(REPEATS) { Widgets.weight(Widgets.compose(this@WidgetGalleryActivity, w.widget(), glanceId, options)) }
        val empty = weights.count { it < EMPTY_BYTES }
        Log.d("Planner", "Gallery: ${w.name} made $REPEATS times, $empty empty")
        check(empty == 0) { "$empty of $REPEATS came out empty" }
    }

    /** Waits until the next frame with [view] in it is on its way to the screen. */
    private suspend fun frame(view: View) = suspendCancellableCoroutine { c ->
        val done = Runnable { if (c.isActive) c.resume(Unit) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) view.viewTreeObserver.registerFrameCommitCallback(done) else view.postOnAnimation(done)
        view.invalidate()
    }

    /** Whether [view] still shows Glance's start layout, a spinner. */
    private fun starting(view: View): Boolean =
        view is ProgressBar || view is ViewGroup && (view.childCount == 0 && view is AppWidgetHostView || (0 until view.childCount).any { starting(view.getChildAt(it)) })

    private companion object {
        const val NAME = "name"
        const val IDLE = "idle"
        const val REPEAT = "repeat"
        const val REPEATS = 10

        /** The lightest real widget (Nu) weighs about 4 KB, one without anything in it 2 KB. */
        const val EMPTY_BYTES = 3_000
        const val HOST = 4711
        const val MARGIN = 16
        const val TOP = 64
        const val LOAD_MS = 15_000L
        const val DRAWN_MS = 15_000L
        const val SETTLE_MS = 1_000L

        /** In dp: about 2 to 4 cells wide and 1 to 5 high on a Pixel, and the smallest a widget can be made. */
        val WIDGETS = listOf(
            Shown("planning", ::PlanningWidget, PlanningWidgetReceiver::class.java, listOf(366 to 326, 366 to 550, 178 to 214)),
            Shown("overview", ::OverviewWidget, OverviewWidgetReceiver::class.java, listOf(366 to 326, 178 to 326, 110 to 110)),
            Shown("tasks", ::TasksWidget, TasksWidgetReceiver::class.java, listOf(272 to 214, 366 to 326, 178 to 214, 110 to 110)),
            Shown("now", ::NowWidget, NextWidgetReceiver::class.java, listOf(366 to 102, 272 to 102, 178 to 102, 366 to 60, 110 to 60)),
            Shown("day", ::DayWidget, TodayWidgetReceiver::class.java, listOf(178 to 326, 366 to 326, 366 to 550, 178 to 214, 110 to 110)),
            Shown("week", ::WeekWidget, WeekWidgetReceiver::class.java, listOf(366 to 214, 366 to 326, 366 to 438, 272 to 214, 180 to 110)),
            Shown("time", ::TimeWidget, TimerWidgetReceiver::class.java, listOf(178 to 214, 366 to 214, 366 to 326, 110 to 110)),
            Shown("month", ::MonthWidget, MonthWidgetReceiver::class.java, listOf(366 to 326, 366 to 438, 366 to 600, 272 to 326, 180 to 180)),
            Shown("routines", ::RoutinesWidget, RoutinesWidgetReceiver::class.java, listOf(272 to 214, 366 to 326, 178 to 214, 110 to 110)),
        )
    }
}
