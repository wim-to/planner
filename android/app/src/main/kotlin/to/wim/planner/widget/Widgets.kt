package to.wim.planner.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.BundleCompat
import androidx.glance.ColorFilter
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LocalAppWidgetOptions
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.runComposition
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.BuildConfig
import to.wim.planner.MainActivity
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AppLanguage
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.lerp
import java.util.Locale
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.ItemKind
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.WidgetScope
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.WidgetData
import to.wim.planner.data.model.WidgetLine
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.data.repo.RoutinesState
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.WidgetRoutine
import to.wim.planner.data.model.TickMarks
import to.wim.planner.data.model.PlaceTargets
import to.wim.planner.watch.RoutineIcons
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.notify.Notifications
import to.wim.planner.notify.TimerReceiver
import to.wim.planner.watch.WatchActions
import to.wim.planner.notify.inAppLanguage
import to.wim.planner.watch.WatchResult
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.ItemMark
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.theme.DarkColors
import to.wim.planner.ui.theme.LightColors
import java.time.LocalDate
import java.time.ZoneId

/** Refreshes every Planner widget (after a refresh in the background or a change in the app). */
object Widgets {
    /**
     * Draws every placed widget right here, in this process, and hands it to the launcher.
     *
     * Glance's own update runs as a WorkManager job. Android postpones that job for an app it
     * ranks as rarely used, for hours after a restart or an update, and until then the launcher
     * shows the empty start layout: the widget looked as if it had lost its data. Drawing here
     * does not wait for that job.
     */
    suspend fun updateAll(ctx: Context) {
        for ((widget, receiver) in all()) draw(ctx, widget, receiver)
    }

    /** Draws the widgets that hold a scrolling list again (at unlock, [WidgetWake]). */
    suspend fun drawLists(ctx: Context) {
        draw(ctx, PlanningWidget(), PlanningWidgetReceiver::class.java)
        draw(ctx, OverviewWidget(), OverviewWidgetReceiver::class.java)
        draw(ctx, TasksWidget(), TasksWidgetReceiver::class.java)
        draw(ctx, RoutinesWidget(), RoutinesWidgetReceiver::class.java)
    }

    private fun all(): List<Pair<GlanceAppWidget, Class<*>>> = listOf(
        PlanningWidget() to PlanningWidgetReceiver::class.java,
        OverviewWidget() to OverviewWidgetReceiver::class.java,
        TasksWidget() to TasksWidgetReceiver::class.java,
        NowWidget() to NextWidgetReceiver::class.java,
        DayWidget() to TodayWidgetReceiver::class.java,
        WeekWidget() to WeekWidgetReceiver::class.java,
        TimeWidget() to TimerWidgetReceiver::class.java,
        MonthWidget() to MonthWidgetReceiver::class.java,
        RoutinesWidget() to RoutinesWidgetReceiver::class.java,
    )

    private suspend fun draw(ctx: Context, widget: GlanceAppWidget, receiver: Class<*>) {
        val ids = runCatching { AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, receiver)) }.getOrNull() ?: return
        val glance = GlanceAppWidgetManager(ctx)
        // A widget removed just now has no id any more; the others are still drawn.
        for (id in ids) runCatching { glance.getGlanceIdBy(id) }.getOrNull()?.let { draw(ctx, widget, it) }
    }

    /** Draws one placed widget now; Glance's own (postponable) update only if that fails. */
    suspend fun draw(ctx: Context, widget: GlanceAppWidget, glanceId: GlanceId) {
        val drawn = runCatching {
            val id = GlanceAppWidgetManager(ctx).getAppWidgetId(glanceId)
            val manager = AppWidgetManager.getInstance(ctx)
            withTimeoutOrNull(DRAW_TIMEOUT_MS) { compose(ctx, widget, glanceId, manager.getAppWidgetOptions(id)) }?.let {
                if (BuildConfig.DEBUG) Log.d("Planner", "Widget $id (${widget.javaClass.simpleName}): ${weight(it) / 1024} KB")
                manager.updateAppWidget(id, it)
            }
        }.getOrNull()
        if (drawn == null) runCatching { widget.update(ctx, glanceId) }
    }

    /**
     * The first picture of [widget], made on one thread at a time ([drawing]). Glance copies the picture
     * while it can still be filling it on another thread: on [Dispatchers.Default] itself about one in
     * ninety came out empty, and that empty widget stayed on the home screen until the next change.
     */
    @OptIn(ExperimentalGlanceApi::class)
    internal suspend fun compose(ctx: Context, widget: GlanceAppWidget, id: GlanceId, options: Bundle): RemoteViews =
        withContext(drawing) { widget.runComposition(ctx, id, options).first() }

    private val drawing = Dispatchers.Default.limitedParallelism(1)

    /** What [views] weighs on its way to the launcher, in bytes (the emulator tests read it in the log). */
    internal fun weight(views: RemoteViews): Int {
        val parcel = Parcel.obtain()
        return try {
            views.writeToParcel(parcel, 0)
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    private const val DRAW_TIMEOUT_MS = 20_000L

    /** A header tap: just opens the app, as it was left. */
    fun openApp(ctx: Context) = actionStartActivity(
        Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    )

    fun open(ctx: Context, target: String) = actionStartActivity(
        MainActivity.tap(ctx).putExtra(Notifications.EXTRA_OPEN, target).setAction("open:$target")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )
}

private val zone: ZoneId get() = ZoneId.systemDefault()

/** [st] with only what the widget's own choice shows ([WidgetScope], #173); all of it when it has none. */
private fun scoped(st: PlannerState, scope: WidgetScope?): PlannerState = scope?.state(st) ?: st

private fun input(s: PlannerState) = ScheduleInput(s.data.calendars, s.data.events, s.data.tasks, s.data.entries)

private fun fixed(c: Color) = ColorProvider(c)

/**
 * The widgets' colours (Wim, 2026-12-03: "material dynamic?"): on Android 12 and later the
 * phone's own Material You colours, from the wallpaper, live; before that the app's palette.
 * Light or dark always follows the phone, like the owner's other widgets (Wim, 2026-12-04).
 */
@Composable
private fun widgetColors(): androidx.glance.color.ColorProviders =
    when (WidgetTheme.mode(android.os.Build.VERSION.SDK_INT)) {
        WidgetTheme.Mode.LIVE_DYNAMIC -> GlanceTheme.colors
        WidgetTheme.Mode.DAY_NIGHT -> ColorProviders(light = LightColors, dark = DarkColors)
    }

/**
 * The widget's own background (Wim, 2026-12-04: tinted by the wallpaper, as Assistant's widget):
 * on Android 12 and later the launcher's widget tone (accent2 50, 800 in the dark), which is
 * more coloured than the app's surface; before that the app's surface.
 */
@Composable
private fun widgetBackground(): ColorProvider =
    when (WidgetTheme.mode(android.os.Build.VERSION.SDK_INT)) {
        WidgetTheme.Mode.LIVE_DYNAMIC -> GlanceTheme.colors.widgetBackground
        WidgetTheme.Mode.DAY_NIGHT -> GlanceTheme.colors.surface
    }

private val LocalWidgetBackground = androidx.compose.runtime.compositionLocalOf<ColorProvider?> { null }

/** The shared frame: a rounded surface in the widget colours ([widgetColors], [widgetBackground]). */
@Composable
private fun Frame(onClick: androidx.glance.action.Action? = null, content: @Composable () -> Unit) {
    val m = GlanceModifier.fillMaxSize().background(LocalWidgetBackground.current ?: GlanceTheme.colors.surface).cornerRadius(28.dp).padding(12.dp)
    Box(if (onClick != null) m.clickable(onClick) else m) { content() }
}

@Composable
private fun Header(
    title: String,
    plus: androidx.glance.action.Action?,
    plusLabel: String,
    sub: String? = null,
    count: Int? = null,
    titleAction: androidx.glance.action.Action? = null,
) {
    val ctx = LocalContext.current
    // Two cells wide the + leaves the title about 38 dp: a smaller title, and nothing beside it.
    val narrow = isNarrow()
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // A tap on the title opens the app at the widget's place (Calendar, Tasks, Routines or Time);
        // 40 dp high like the + so it is easy to hit.
        Row(GlanceModifier.defaultWeight().height(40.dp).clickable(titleAction ?: Widgets.openApp(ctx)), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (narrow && plus != null) dateText(13f, 15.6f) else 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            if (sub != null && !narrow) {
                Spacer(GlanceModifier.width(6.dp))
                Text(sub, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
            if (count != null && count > 0 && !narrow) {
                Spacer(GlanceModifier.width(6.dp))
                Badge(count)
            }
        }
        if (plus != null) {
            // A 40dp button in a [MIN_TAP] touch area.
            Box(GlanceModifier.size(MIN_TAP).clickable(plus), contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(R.drawable.ic_w_add),
                    plusLabel,
                    GlanceModifier.size(40.dp).cornerRadius(20.dp).background(GlanceTheme.colors.primaryContainer).padding(8.dp),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                )
            }
        }
    }
}

/** A count in a small tonal pill (Taken's groups, Agenda en taken's due tasks); [error] for overdue. */
@Composable
private fun Badge(count: Int, error: Boolean = false) {
    Box(GlanceModifier.cornerRadius(8.dp).background(if (error) GlanceTheme.colors.errorContainer else GlanceTheme.colors.secondaryContainer).padding(horizontal = 6.dp, vertical = 1.dp)) {
        Text(count.toString(), style = TextStyle(color = if (error) GlanceTheme.colors.onErrorContainer else GlanceTheme.colors.onSecondaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 2)
}

/** A running timer that ticks by itself (a Chronometer, no refresh every second), on one line in [width] by [height] dp. */
@Composable
private fun Chrono(e: TimeEntry, width: Float, large: Boolean = false, height: Float = Float.MAX_VALUE) {
    val ctx = LocalContext.current
    val rv = RemoteViews(ctx.packageName, if (large) R.layout.widget_chronometer_large else R.layout.widget_chronometer)
    val elapsed = System.currentTimeMillis() - e.start
    // h:mm:ss like the timer bar; the service redraws the widget when the first hour is reached.
    rv.setChronometer(R.id.chronometer, SystemClock.elapsedRealtime() - elapsed, WidgetClock.format(elapsed), true)
    val chars = if (elapsed >= 10 * 3_600_000L) 8 else 7
    rv.setTextViewTextSize(R.id.chronometer, TypedValue.COMPLEX_UNIT_DIP, WidgetClock.size(width, chars, minOf((if (large) 30f else 18f) * ctx.resources.configuration.fontScale, height / 1.35f)))
    // A RemoteViews text takes the launcher's colour otherwise, which can be dark on a dark widget.
    // Android 12+: a light and a dark colour, so it switches with the phone as the rest does.
    val onSurface = GlanceTheme.colors.onSurface
    rv.color(ctx, R.id.chronometer, "setTextColor", onSurface)
    AndroidRemoteViews(rv)
}

/** [ctx] in day ([night] false) or night mode, to read a colour as either. */
private fun inNight(ctx: Context, night: Boolean): Context {
    val config = Configuration(ctx.resources.configuration)
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
        (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
    return ctx.createConfigurationContext(config)
}

/**
 * The widget's texts and dates in the app's language (a synced setting), not the phone's: the
 * resources through a context with that locale, the dates through the default locale.
 */
@Composable
private fun InAppLanguage(lang: String, content: @Composable () -> Unit) {
    val base = LocalContext.current
    val locale = AppLanguage.locale(lang, base.resources.configuration.locales[0])
    val ctx = remember(base, locale) {
        val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
        base.createConfigurationContext(config)
    }
    // Before the content composes: Format reads the default locale.
    useDefaultLocale(locale)
    CompositionLocalProvider(LocalContext provides ctx) {
        GlanceTheme(colors = widgetColors()) {
            CompositionLocalProvider(LocalWidgetBackground provides widgetBackground(), content = content)
        }
    }
}

/** Makes [locale] the default one (for Format's dates), when it isn't yet. */
private fun useDefaultLocale(locale: Locale) {
    if (Locale.getDefault() != locale) Locale.setDefault(locale)
}

/**
 * Every Planner widget: when drawing fails, the launcher keeps what the widget showed. Glance would put its
 * error layout there, and the widget's content was gone until the next refresh (Wim, 2026-12-29).
 */
abstract class PlannerWidget : GlanceAppWidget() {
    override fun onCompositionError(context: Context, glanceId: GlanceId, appWidgetId: Int, throwable: Throwable) {
        Log.w("Planner", "Widget $appWidgetId could not be drawn", throwable)
    }
}

/** A widget's title: today's day and date, short ("Do 3 dec"), not a name that says nothing (Wim, 2026-12-03 and 12-05). */
@Composable
private fun dayTitle(today: LocalDate): String =
    if (isNarrow()) Format.dayShort(today).take(2).replaceFirstChar { it.titlecase(LocalContext.current.resources.configuration.locales[0]) } + " " + today.dayOfMonth else Format.dayHeading(today)

/** True for a widget two cells wide, where a title beside the + has hardly any room. */
@Composable
private fun isNarrow(): Boolean = LocalSize.current.width < 150.dp

private suspend fun started(ctx: Context): PlannerApp = (ctx.applicationContext as PlannerApp).also { it.ensureStarted() }

/**
 * This phone's own values (the widget's calendars and projects, Taken's filters) as they are now,
 * read before the widget draws: [Widgets.draw] keeps the first picture, and with an empty start
 * that picture ignored the widget's own choice until the app opened (Wim, 2026-12-07).
 */
private suspend fun deviceNow(app: PlannerApp): Map<String, String> =
    withTimeoutOrNull(DEVICE_READ_MS) { app.device.values.first() } ?: emptyMap()

private const val DEVICE_READ_MS = 5_000L

// ------------------------------------------------------------------ shared rows

/** How far Planning and Agenda en taken look ahead. */
private const val PLANNING_DAYS = 14

/** [days] as the widgets list them: without working locations ([Agenda.withoutLocation]) and the days left empty by that. */
private fun listed(days: List<Pair<LocalDate, List<AgendaItem>>>): List<Pair<LocalDate, List<AgendaItem>>> =
    days.mapNotNull { (d, items) -> Agenda.withoutLocation(items).takeIf { it.isNotEmpty() }?.let { d to it } }

private fun targetOf(a: AgendaItem): String = a.event?.let { "event:${it.key}" } ?: a.task?.let { "task:${it.id}" } ?: a.routine?.let { Routines.openTarget(it.routine, it) } ?: ""

/** [list] with the planned routine moments of [count] days ([Agenda.withRoutines]) when Routines is set up and loaded. */
private fun withRoutines(list: List<Pair<LocalDate, List<AgendaItem>>>, routines: RoutinesState?, now: Long, count: Int = PLANNING_DAYS): List<Pair<LocalDate, List<AgendaItem>>> =
    if (routines == null || !routines.loaded) list else Agenda.withRoutines(list, count, routines.list, routines.all, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), zone, routines.series)

/** The days of a week or a month ([byDay]) with their planned routines, as in the app's Week and Maand ([Agenda.withRoutinesOn]). */
private fun withRoutinesOn(byDay: Map<LocalDate, List<AgendaItem>>, routines: RoutinesState?, now: Long): Map<LocalDate, List<AgendaItem>> =
    if (routines == null || !routines.loaded) byDay else Agenda.withRoutinesOn(byDay, routines.list, routines.all, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), zone, routines.series)

/** A widget colour from a service's hex colour, [alpha] for a tinted fill. */
private fun tint(hex: String?, alpha: Float = 1f): ColorProvider = fixed(hexColor(hex).copy(alpha = alpha))

/** The same colour for a small icon: lightened in the dark, as in the app ([to.wim.planner.ui.components.lightened]). */
private fun iconTint(hex: String?): ColorProvider = iconTint(hexColor(hex))

private fun iconTint(color: Color): ColorProvider = color.let { c -> androidx.glance.color.ColorProvider(day = c, night = lerp(c, Color.White, to.wim.planner.ui.components.DARK_LIFT)) }

/** Stops [run] through the timer's own receiver, as the notification does. */
private fun stopAction(ctx: Context, run: TimeEntry) =
    actionSendBroadcast(Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_STOP).putExtra(TimerReceiver.EXTRA_ENTRY, run.id))

/**
 * The smallest area a widget control reacts to (Material's 48dp touch target; Wim, 2026-12-06:
 * "enkel als de knop groot genoeg is moet het functioneel zijn"). Anything smaller is only a
 * picture: a tap on it is a tap on its row.
 */
internal val MIN_TAP = 48.dp

/** How high [Header] is, with a + in it. */
private val HEADER = MIN_TAP.value

/**
 * The running timer's stop: a filled rounded square (M3 Expressive: the shape says "running",
 * where play is round).
 */
@Composable
private fun StopButton(run: TimeEntry, size: Dp = 40.dp, label: String? = null, tap: Dp = maxOf(size, MIN_TAP), align: Alignment = Alignment.Center) {
    val ctx = LocalContext.current
    Box(GlanceModifier.size(tap).clickable(stopAction(ctx, run)), contentAlignment = align) {
        Image(
            ImageProvider(R.drawable.ic_w_stop),
            label ?: ctx.getString(R.string.timer_stop),
            GlanceModifier.size(size - 8.dp).cornerRadius(size / 4).background(GlanceTheme.colors.primary).padding(size / 5),
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
        )
    }
}

/** A round play button on [action]; [strong] fills it with the primary container. */
@Composable
private fun PlayButton(action: androidx.glance.action.Action, label: String, size: Dp = 40.dp, strong: Boolean = false, tap: Dp = maxOf(size, MIN_TAP), align: Alignment = Alignment.Center) {
    Box(GlanceModifier.size(tap).clickable(action), contentAlignment = align) {
        Image(
            ImageProvider(R.drawable.ic_w_play),
            label,
            GlanceModifier.size(size - 8.dp).cornerRadius((size - 8.dp) / 2).background(if (strong) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.secondaryContainer).padding(size / 5),
            colorFilter = ColorFilter.tint(if (strong) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSecondaryContainer),
        )
    }
}

/**
 * Timing a task: play (starts it, or opens the app to switch when another timer runs), stop
 * when this task's timer is the one running, nothing when its project has no time tracking.
 * The circle at the row's start ([TaskMark]) only marks it as a task.
 */
@Composable
private fun TaskTimer(t: Task, settings: PlannerSettings, run: TimeEntry?) {
    val ctx = LocalContext.current
    val cfg = settings.project(t.projectId)?.time?.takeIf { it.ready } ?: return
    if (run != null && t.id in run.taskIds) {
        StopButton(run, label = ctx.getString(R.string.timer_stop_this, t.title))
    } else {
        // Another timer runs, or this one needs something filled in first: the app asks.
        val asks = run != null || TimeTracking.needsForm(cfg, t.title, t.id.takeIf { t.kind == SourceKind.NOTION })
        val play = if (asks) Widgets.open(ctx, "play:${t.id}") else actionRunCallback<StartTimerAction>(actionParametersOf(TASK to t.id))
        PlayButton(play, ctx.getString(R.string.timer_start_for, t.title))
    }
}

/**
 * A task's mark: the app's tick circle ([TickBitmaps], Wim 2026-12-16) in its colour, half filled
 * while in progress, at the row's start on every task row of every widget. It only shows the state:
 * far smaller than [MIN_TAP], a tap on it opens the task like the rest of the row, where ticking it
 * off still asks first.
 */
@Composable
private fun TaskMark(t: Task, settings: PlannerSettings, fallback: String? = null) {
    TickMark(hexColor(TickMarks.taskColor(t, settings) ?: fallback), TickMarks.task(t.statusGroup, t.done))
}

/** A tick circle of [TASK_MARK] in its slot before a row's text (tasks and planned routines alike). */
@Composable
private fun TickMark(color: Color, tick: to.wim.planner.data.model.TickState, inner: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val px = (TASK_MARK.value * LocalContext.current.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    Box(GlanceModifier.width(TASK_MARK_SLOT).height(24.dp), contentAlignment = Alignment.CenterStart) {
        Image(ImageProvider(TickBitmaps.of(tickInk(color, tick), tick, px, inner)), null, GlanceModifier.size(TASK_MARK), colorFilter = tickTint(color, tick))
    }
}

/** What a tick circle is drawn in: done in its own colours; open is one colour, given by [tickTint]. */
private fun tickInk(color: Color, tick: to.wim.planner.data.model.TickState): Color = if (tick.done) color else Color.Black

/** The colour laid over an open tick circle: lighter in the dark. */
private fun tickTint(color: Color, tick: to.wim.planner.data.model.TickState): ColorFilter? = if (tick.done) null else ColorFilter.tint(iconTint(color))

/** The tick circle of [TaskMark] and the room it takes before the text, the same on every task row. */
private val TASK_MARK = 18.dp
private val TASK_MARK_SLOT = 24.dp

/** The timer that runs, as the app's timer bar shows it: Planner's own, else a Toggl one ([Toggl.barTimer]). */
private fun timerOf(st: PlannerState): TimeEntry? = Toggl.barTimer(st.data.running, st.toggl)

/** A routine without a project or category colour: the theme's outline, as the phone's routine chip. */
private val NEUTRAL = Color(0xFF79747E)

/** A task row: project colour, title, project and deadline under it, and its timer button. */
@Composable
private fun TaskRow(t: Task, settings: PlannerSettings, run: TimeEntry?) {
    val ctx = LocalContext.current
    val project = settings.project(t.projectId)
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(Widgets.open(ctx, "task:${t.id}")), verticalAlignment = Alignment.CenterVertically) {
        TaskMark(t, settings)
        Column(GlanceModifier.defaultWeight()) {
            Text(t.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp), maxLines = 1)
            val sub = listOfNotNull(project?.name?.takeIf { it.isNotBlank() }, Format.value(t.deadlineFull ?: t.deadline).takeIf { it.isNotBlank() }).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
        TaskTimer(t, settings, run)
    }
}

/** A deadline group's heading with its count; overdue in the error colour. */
@Composable
private fun GroupHead(label: String, count: Int, late: Boolean, top: Boolean) {
    Row(GlanceModifier.fillMaxWidth().padding(top = if (top) 0.dp else 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = TextStyle(color = if (late) GlanceTheme.colors.error else GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        if (count > 0) {
            Spacer(GlanceModifier.width(6.dp))
            Badge(count, error = late)
        }
    }
}

/** A day heading in a list: "Vandaag", "Morgen" or the weekday and date. */
@Composable
private fun DayHeading(d: LocalDate, today: LocalDate, top: Boolean) {
    val ctx = LocalContext.current
    val label = when (d) {
        today -> ctx.getString(R.string.group_today)
        today.plusDays(1) -> ctx.getString(R.string.group_tomorrow)
        else -> Format.dayHeading(d)
    }
    Row(
        GlanceModifier.fillMaxWidth().padding(top = if (top) 0.dp else 10.dp, bottom = 2.dp).clickable(Widgets.open(ctx, "day:$d")),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

/**
 * One agenda line (Planning, Agenda en taken). A task: one small line with its start time. An
 * event: title, then its time with the place or a video call, then the tasks in it, a line each.
 * The event going on now sits in a tonal block with "Nu" (no countdown that would go stale).
 */
@Composable
private fun AgendaLine(a: AgendaItem, day: LocalDate, now: Long, settings: PlannerSettings, modifier: GlanceModifier = GlanceModifier.fillMaxWidth()) {
    val ctx = LocalContext.current
    val target = targetOf(a)
    val title = a.title.ifBlank { ctx.getString(R.string.no_title) }
    val muted = GlanceTheme.colors.onSurfaceVariant
    when (WidgetLine.of(a, day, zone)) {
        // A task (Wim, 2026-12-04): one small line, its start time first, no "Hele dag".
        WidgetLine.Kind.TASK -> Row(GlanceModifier.fillMaxWidth().clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.CenterVertically) {
            if (a.task != null) TaskMark(a.task, settings, a.color)
            a.routine?.let { RoutineMark(it, settings) }
            if (a.overdue && a.task != null) {
                // Planned before today and not done (Wim, 2026-12-08): its old day in the error
                // colour where the time would be, no heading of its own and no slot (Wim, 2026-12-12).
                Text(Format.overdueSince(a.task), style = TextStyle(color = GlanceTheme.colors.error, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
            } else if (!a.allDay) {
                Text(Format.range(ctx.resources, a, day), style = TextStyle(color = muted, fontSize = 13.sp), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
            }
            Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp), maxLines = 1)
        }
        WidgetLine.Kind.ALL_DAY -> Row(modifier.padding(vertical = 3.dp).clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.Top) {
            Box(GlanceModifier.width(4.dp).height(textLine(18f, 14f).dp).cornerRadius(2.dp).background(tint(a.color, WidgetLine.alpha(a, 1f)))) {}
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                // The list's scrollbar lies over the end of the row: a time keeps clear of it.
                Row(GlanceModifier.fillMaxWidth().padding(end = if (!a.allDay) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindMark(a)
                    Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    if (!a.allDay) Text(Format.range(ctx.resources, a, day), GlanceModifier.padding(start = 6.dp), style = TextStyle(color = muted, fontSize = 12.sp), maxLines = 1)
                }
                InnerTasks(a, settings)
            }
        }
        WidgetLine.Kind.EVENT -> {
            val ongoing = WidgetData.ongoing(a, now)
            val text = if (ongoing) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.onSurface
            val sub = if (ongoing) GlanceTheme.colors.onSecondaryContainer else muted
            val base = GlanceModifier.fillMaxWidth().clickable(Widgets.open(ctx, target))
            val outer = if (ongoing) base.padding(vertical = 2.dp) else base.padding(vertical = 3.dp)
            Column(outer) {
                val inner = if (ongoing) GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(GlanceTheme.colors.secondaryContainer).padding(horizontal = 8.dp, vertical = 4.dp) else GlanceModifier.fillMaxWidth()
                // In the "Nu" card the bar sits in the middle, the same space above and under it (Wim, 2026-12-07).
                Row(inner, verticalAlignment = if (ongoing) Alignment.CenterVertically else Alignment.Top) {
                    // A time slot's bar has its full colour; the icon before its title tells it apart.
                    Box(GlanceModifier.width(4.dp).height(32.dp).cornerRadius(2.dp).background(tint(a.color, WidgetLine.alpha(a, 1f)))) {}
                    Spacer(GlanceModifier.width(8.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            KindMark(a)
                            Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = text, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                            if (ongoing) {
                                Spacer(GlanceModifier.width(6.dp))
                                Text(ctx.getString(R.string.now), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                            }
                        }
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(Format.range(a), style = TextStyle(color = sub, fontSize = 12.sp), maxLines = 1)
                            val e = a.event
                            val call = !e?.joinUrl.isNullOrBlank()
                            val place = e?.location?.trim().orEmpty()
                            if (call || place.isNotEmpty()) {
                                Spacer(GlanceModifier.width(6.dp))
                                Image(
                                    ImageProvider(if (call) R.drawable.ic_w_videocam else R.drawable.ic_w_place),
                                    null,
                                    GlanceModifier.size(13.dp),
                                    colorFilter = ColorFilter.tint(sub),
                                )
                                Spacer(GlanceModifier.width(3.dp))
                                Text(if (call) ctx.getString(R.string.widget_video_call) else place, GlanceModifier.defaultWeight(), style = TextStyle(color = sub, fontSize = 12.sp), maxLines = 1)
                            }
                        }
                        InnerTasks(a, settings)
                    }
                }
            }
        }
    }
}

/**
 * A planned routine moment's tick circle before its time: its icon inside, in the colour of its
 * project (else its category, neutral without one), checked once done, as on the phone.
 */
@Composable
private fun RoutineMark(m: to.wim.planner.data.model.CalMoment, settings: PlannerSettings) {
    val hex = TickMarks.routineColor(m.routine, settings)
    TickMark(if (hex != null) hexColor(hex) else NEUTRAL, TickMarks.moment(m.state), RoutineIcons.of(m.routine.icon))
}

/** The list icon before a time slot's title, in a list whose tasks and routines have their tick circle; an event has none ([ItemKind]). */
@Composable
private fun KindMark(a: AgendaItem) {
    if (ItemKind.of(a) != ItemKind.SLOT) return
    Image(ImageProvider(R.drawable.ic_w_slot), null, GlanceModifier.size(13.dp), colorFilter = ColorFilter.tint(iconTint(a.color)))
    Spacer(GlanceModifier.width(4.dp))
}

/** The icon before a title in a coloured block (Dag; Maand has [MonthTitles]), as in the calendar: a time slot's list, a task's tick, a routine's own; an event has none ([ItemKind]). */
@Composable
private fun BlockMark(a: AgendaItem, settings: PlannerSettings, size: Dp, gap: Dp) {
    val icon = blockIcon(a) ?: return
    val px = (size.value * LocalContext.current.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    Image(ImageProvider(IconBitmaps.of(icon, px)), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(iconTint(blockColor(a, settings))))
    Spacer(GlanceModifier.width(gap))
}

private fun blockIcon(a: AgendaItem) = a.routine?.let { RoutineIcons.of(it.routine.icon) } ?: ItemMark.icon(ItemKind.of(a))

/** The colour of a block's icon: a routine's own (neutral without one), else the item's. */
private fun blockColor(a: AgendaItem, settings: PlannerSettings): Color =
    a.routine?.let { m -> TickMarks.routineColor(m.routine, settings)?.let { hexColor(it) } ?: NEUTRAL } ?: hexColor(a.color)

/** The fill of a coloured block: a routine in its project's or category's colour (neutral without one), as in the calendar. */
@Composable
private fun blockTint(a: AgendaItem, settings: PlannerSettings, alpha: Float): ColorProvider {
    val m = a.routine ?: return tint(a.color, WidgetLine.alpha(a, alpha))
    return TickMarks.routineColor(m.routine, settings)?.let { tint(it, alpha) } ?: GlanceTheme.colors.surfaceVariant
}

/** The tasks in a time slot or meeting, a small line each with their project's dot. */
@Composable
private fun InnerTasks(a: AgendaItem, settings: PlannerSettings) {
    if (a.tasks.isEmpty()) return
    val ctx = LocalContext.current
    Chunked(a.tasks.size) { i ->
        val t = a.tasks[i]
        Row(GlanceModifier.fillMaxWidth().height(textLine(17f, 12f).dp).clickable(Widgets.open(ctx, "task:${t.id}")), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(6.dp).cornerRadius(3.dp).background(tint(settings.project(t.projectId)?.color ?: a.color))) {}
            Spacer(GlanceModifier.width(6.dp))
            // In a slot: the time the task has of its own there, before its title (Wim, 2026-12-19).
            val own = Format.slotOwnTime(a, t)
            Text(listOfNotNull(own, t.title.ifBlank { ctx.getString(R.string.no_title) }).joinToString(" "), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
    }
}

/** What this widget's lists may weigh in the size being drawn ([WidgetBudget]): the launcher gets every size in one go. */
@Composable
private fun listRoom(): Int {
    val sizes = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        BundleCompat.getParcelableArrayList(LocalAppWidgetOptions.current, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)?.distinct()?.size ?: 0
    } else {
        0
    }
    // Not told: upright and on its side.
    return WidgetBudget.perSize(if (sizes > 0) sizes else 2)
}

/** The end of a list that would get too heavy: how many items more there are, which a tap shows in the app at [place]. */
@Composable
private fun MoreLine(left: Int, place: String) {
    val ctx = LocalContext.current
    Box(GlanceModifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).clickable(Widgets.open(ctx, place))) {
        Muted(ctx.resources.getQuantityString(R.plurals.month_more, left, left))
    }
}

/**
 * Days with their items under a heading each (today without one), or a line saying nothing is planned. All-day
 * events stand two beside each other ([WidgetData.rows]). [width]: of the list, in dp; [room]: what it may weigh.
 */
@Composable
private fun DayList(all: List<Pair<LocalDate, List<AgendaItem>>>, today: LocalDate, now: Long, settings: PlannerSettings, room: Int, width: Float, modifier: GlanceModifier = GlanceModifier, tail: (androidx.glance.appwidget.lazy.LazyListScope.(WidgetData.ListIds) -> Unit)? = null) {
    val ctx = LocalContext.current
    val ids = WidgetData.ListIds()
    val scale = ctx.resources.configuration.fontScale
    val cut = WidgetBudget.cut(all.map { it.second }, room) { i, a -> WidgetBudget.line(a, WidgetLine.of(a, all[i].first, zone)) }
    val days = cut.groups.mapIndexed { i, items -> all[i].first to items }
    LazyColumn(modifier) {
        if (days.isEmpty()) item(ids.id("empty")) { Muted(ctx.getString(R.string.widget_planning_empty)) }
        days.forEachIndexed { i, (d, items) ->
            if (d != today) item(ids.id("day:$d")) { DayHeading(d, today, i == 0) }
            val rows = WidgetData.rows(items, width, scale)
            val rowIds = rows.map { ids.id("item:$d:${it.first().key}") }
            items(rows.size, itemId = { rowIds[it] }) { j ->
                val row = rows[j]
                if (row.size == 1) AgendaLine(row.first(), d, now, settings)
                else Row(GlanceModifier.fillMaxWidth()) {
                    row.forEachIndexed { k, a ->
                        if (k > 0) Spacer(GlanceModifier.width(6.dp))
                        AgendaLine(a, d, now, settings, GlanceModifier.defaultWeight())
                    }
                }
            }
        }
        if (cut.left > 0) item(ids.id("more")) { MoreLine(cut.left, PlaceTargets.CALENDAR) }
        tail?.invoke(this, ids)
    }
}

/**
 * [count] rows in groups of ten: a Glance container holds at most ten children and drops the
 * rest, so a column of short task lines would lose its last lines.
 */
@Composable
private fun Chunked(count: Int, row: @Composable (Int) -> Unit) {
    (0 until count).chunked(10).forEach { chunk ->
        Column(GlanceModifier.fillMaxWidth()) { chunk.forEach { row(it) } }
    }
}

/** [count] layers stacked in one place, ten to a Box (Glance keeps at most ten children). */
@Composable
private fun Layers(count: Int, layer: @Composable (Int) -> Unit) {
    (0 until count).chunked(10).forEach { chunk ->
        Box(GlanceModifier.fillMaxSize()) { chunk.forEach { layer(it) } }
    }
}

/** Something drawn at [x], [y] (dp) inside a stacked Box: Glance has no offsets, so padding places it. */
@Composable
private fun At(x: Float, y: Float, content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().padding(start = x.coerceAtLeast(0f).dp, top = y.coerceAtLeast(0f).dp)) { content() }
}

/** The open tasks that are overdue or due today, grouped (Agenda en taken). */
private fun dueTasks(st: PlannerState, settings: PlannerSettings, today: LocalDate) =
    TaskGrouping.dueToday(st.data.tasks.filter { !it.done }, today, settings.weekStart, settings.projects.map { it.id })

/** The task rows of [groups] that fit in [room] ([WidgetBudget]). */
private fun cutTasks(groups: List<List<Task>>, room: Int) = WidgetBudget.cut(groups, room) { _, t -> WidgetBudget.TASK_ROW + WidgetBudget.text(t.title) }

@Composable
private fun DueHeading(top: Boolean, count: Int) {
    Row(GlanceModifier.fillMaxWidth().padding(top = if (top) 0.dp else 10.dp, bottom = 2.dp).clickable(Widgets.open(LocalContext.current, PlaceTargets.TASKS)), verticalAlignment = Alignment.CenterVertically) {
        Text(LocalContext.current.getString(R.string.widget_due_tasks), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        if (count > 0) {
            Spacer(GlanceModifier.width(6.dp))
            Badge(count)
        }
    }
}

// ------------------------------------------------------------------ 1. Planning

/**
 * The coming two weeks day by day (Wim, 2026-12-06: takes over Vandaag and Planning in twee
 * kolommen), one list that scrolls at every width (Wim, 2026-12-14: no two columns).
 */
class PlanningWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { PlanningContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }?.let { scope?.routines(it) ?: it }) }
        }
    }
}

@Composable
internal fun PlanningContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = listed(
        withRoutines(Agenda.upcoming(now, PLANNING_DAYS, input(st), st.membership, settings, zone), routines, now)
            .map { (d, items) -> d to if (d == today) items.filter { Agenda.stillShown(it, now - Dates.HOUR) } else items },
    )
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), titleAction = Widgets.open(ctx, PlaceTargets.CALENDAR))
            Spacer(GlanceModifier.height(6.dp))
            DayList(days, today, now, settings, listRoom(), LocalSize.current.width.value - 24f)
        }
    }
}

// ------------------------------------------------------------------ 2. Agenda en taken

/**
 * The coming days and the tasks due today or overdue (Wim, 2026-12-06: takes over Agenda naast
 * taken). Narrow, one list with the tasks under the days; wide, agenda left and tasks right, each
 * column scrolling on its own (Wim, 2026-12-14).
 */
class OverviewWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { OverviewContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }?.let { scope?.routines(it) ?: it }) }
        }
    }
}

@Composable
internal fun OverviewContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = listed(
        withRoutines(Agenda.upcoming(now, PLANNING_DAYS, input(st), st.membership, settings, zone), routines, now)
            .map { (d, items) -> d to if (d == today) items.filter { Agenda.stillShown(it, now) } else items },
    )
    val due = dueTasks(st, settings, today)
    val run = timerOf(st)
    val count = due.sumOf { it.open.size }
    val room = listRoom()
    val dueCut = cutTasks(due.map { it.open }, room / 2)
    val agendaRoom = WidgetBudget.agendaRoom(room, dueCut.weight)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), titleAction = Widgets.open(ctx, PlaceTargets.CALENDAR))
            Spacer(GlanceModifier.height(6.dp))
            if (!WidgetData.sideBySide(LocalSize.current.width.value)) {
                DayList(days, today, now, settings, agendaRoom, LocalSize.current.width.value - 24f) { ids ->
                    item(ids.id("due")) { DueHeading(top = false, count = count) }
                    if (due.isEmpty()) item(ids.id("due:none")) { Muted(ctx.getString(R.string.widget_no_due)) }
                    dueCut.groups.forEachIndexed { i, open ->
                        val g = due[i]
                        if (g.group == DeadlineGroup.Late) item(ids.id("group:${g.group}")) { GroupHead(Format.group(ctx.resources, g.group), g.open.size, late = true, top = false) }
                        val rowIds = open.map { ids.id("task:${it.id}") }
                        items(open.size, itemId = { rowIds[it] }) { j -> TaskRow(open[j], settings, run) }
                    }
                    if (dueCut.left > 0) item(ids.id("more:tasks")) { MoreLine(dueCut.left, PlaceTargets.TASKS) }
                }
            } else {
                // Agenda left and tasks right, each column scrolling on its own (Wim, 2026-12-14).
                Row(GlanceModifier.fillMaxSize()) {
                    DayList(days, today, now, settings, agendaRoom, (LocalSize.current.width.value - 24f - 16f) / 2, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(16.dp))
                    Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                        DueHeading(top = true, count = count)
                        val ids = WidgetData.ListIds()
                        LazyColumn(GlanceModifier.fillMaxSize()) {
                            if (due.isEmpty()) item(ids.id("due:none")) { Muted(ctx.getString(R.string.widget_no_due)) }
                            dueCut.groups.forEachIndexed { i, open ->
                                val g = due[i]
                                item(ids.id("group:${g.group}")) { GroupHead(Format.group(ctx.resources, g.group), g.open.size, g.group == DeadlineGroup.Late, top = false) }
                                val rowIds = open.map { ids.id("task:${it.id}") }
                                items(open.size, itemId = { rowIds[it] }) { j -> TaskRow(open[j], settings, run) }
                            }
                            if (dueCut.left > 0) item(ids.id("more:tasks")) { MoreLine(dueCut.left, PlaceTargets.TASKS) }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 3. Taken

class TasksWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            // Taken's own filters on this phone; the projects are the widget's own once it has a choice (#173).
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            InAppLanguage(settings.lang) { TasksContent(scoped(st, scope), settings, System.currentTimeMillis(), PanelFilter.tasks(device::get).let { f -> if (scope != null) f.copy(hidden = emptySet()) else f }) }
        }
    }
}

/** The open tasks that Taken shows with its filters ([filter]), still to plan, by deadline, with counts. */
@Composable
internal fun TasksContent(st: PlannerState, settings: PlannerSettings, now: Long, filter: PanelTaskFilter) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val run = timerOf(st)
    val tasks = st.data.tasks.filter { TaskGrouping.inPanel(it, filter, today, settings.weekStart, zone) }
    val groups = TaskGrouping.forWidget(TaskGrouping.group(tasks, today, settings.weekStart, settings.projects.map { it.id }) { !Planning.inTaken(it, now, zone) })
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(ctx.getString(R.string.tasks), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), count = groups.sumOf { it.open.size }, titleAction = Widgets.open(ctx, PlaceTargets.TASKS))
            Spacer(GlanceModifier.height(4.dp))
            if (groups.isEmpty()) Muted(ctx.getString(R.string.tasks_empty))
            val ids = WidgetData.ListIds()
            val cut = cutTasks(groups.map { it.open }, listRoom())
            LazyColumn {
                cut.groups.forEachIndexed { i, open ->
                    val g = groups[i]
                    item(ids.id("group:${g.group}")) { GroupHead(Format.group(ctx.resources, g.group), g.open.size, g.group == DeadlineGroup.Late, top = i == 0) }
                    val rowIds = open.map { ids.id("task:${it.id}") }
                    items(open.size, itemId = { rowIds[it] }) { j -> TaskRow(open[j], settings, run) }
                }
                if (cut.left > 0) item(ids.id("more")) { MoreLine(cut.left, PlaceTargets.TASKS) }
            }
        }
    }
}

private val TASK = ActionParameters.Key<String>("task")
private val ENTRY = ActionParameters.Key<String>("entry")

/** Says at the bottom of the screen why a widget's button did nothing: the widget itself has no place for it. */
private suspend fun tell(ctx: Context, text: Int) = withContext(Dispatchers.Main) {
    android.widget.Toast.makeText(ctx, ctx.inAppLanguage().getString(text), android.widget.Toast.LENGTH_LONG).show()
}

/** Play on a task (no other timer running): start it right away, with its fields' default values, as in the app. */
class StartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val task = app.repository.state.value.data.tasks.firstOrNull { it.id == parameters[TASK] } ?: return
        app.repository.startOnce {
            if (!app.repository.timerRuns()) {
                when (runCatching { WatchActions.startChecked(app, task.projectId, task.title, task) }.getOrDefault(WatchResult.FAILED)) {
                    null -> Unit
                    WatchResult.ON_PHONE -> tell(app, R.string.notify_start_in_app)
                    else -> tell(app, R.string.notify_action_failed)
                }
            } else {
                // One started since the widget was drawn: which goes first is asked in the app.
                tell(app, R.string.notify_start_in_app)
            }
        }
    }
}

/** A recent entry on Nu (no timer running): a new timer with its description, task and fields, as ▶ in Tijd. */
class RestartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val data = app.repository.state.value.data
        val entry = (data.recent + data.entries).firstOrNull { it.id == parameters[ENTRY] } ?: return
        val d = TimeTracking.restartDetails(entry)
        app.repository.startOnce {
            if (app.repository.timerRuns()) {
                tell(app, R.string.notify_start_in_app)
            } else if (app.repository.startTimer(d.projectId, d.description, null, d.opdrachtId, null, d.extraValues, taskPageId = d.taskId) == null) {
                tell(app, R.string.notify_action_failed)
            }
        }
    }
}

// ------------------------------------------------------------------ 4. Nu

/**
 * The running timer large with its stop, or play with today's total and the last few things
 * timed to start again; wide, also what comes next (Wim, 2026-12-06: takes over Volgende and
 * Timer).
 */
class NowWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { NowContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }?.let { scope?.routines(it) ?: it }) }
        }
    }
}

/** Everything timed: the timers and the Toggl entries, each once. */
private fun allEntries(st: PlannerState): List<TimeEntry> = (st.data.entries + st.toggl).distinctBy { it.id }

@Composable
internal fun NowContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val run = timerOf(st)
    val today = Dates.dayOf(now, zone)
    val size = LocalSize.current
    val wide = size.width >= 250.dp
    val tall = size.height >= 96.dp
    val next = Agenda.next(now, input(st), st.membership, settings, zone) { withRoutines(it, routines, now, Agenda.NEXT_DAYS) }
    // What fits under each other at the phone's text size: the clock and what comes next go first.
    val line = 16f * ctx.resources.configuration.fontScale
    val height = size.height.value - 24f
    val lines = WidgetClock.lines(height + 4f, line)
    // Two cells wide: a smaller button, so the clock stays on one line.
    val narrow = size.width < 130.dp
    // One cell high it gets as high as the widget allows, so its shape stays whole.
    val button = minOf(if (narrow) 40f else 52f, height + 8f).dp
    val tap = minOf(if (narrow) button.value - 4f else 52f, height).dp
    val gap = if (narrow) 6.dp else 10.dp
    Frame {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (run != null) {
                StopButton(run, size = button, tap = tap)
                Spacer(GlanceModifier.width(gap))
                val project = settings.project(run.projectId)
                Column(GlanceModifier.defaultWeight().clickable(Widgets.open(ctx, "time:${run.id}"))) {
                    if (lines > 1 && !narrow) Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(tint(project?.color))) {}
                        Spacer(GlanceModifier.width(6.dp))
                        Text(run.description.ifBlank { project?.name.orEmpty() }, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
                    }
                    Chrono(run, size.width.value - 24f - (tap + gap).value - (if (wide) 12f + nextWidth(size.width).value else 0f), large = tall, height = height - (if (lines > 1 && !narrow) line else 0f))
                }
            } else {
                if (narrow) Spacer(GlanceModifier.defaultWeight())
                PlayButton(Widgets.open(ctx, "new:timer"), ctx.getString(R.string.timer_start), size = button, strong = true, tap = tap)
                Spacer(if (narrow) GlanceModifier.defaultWeight() else GlanceModifier.width(gap))
                val minutes = WidgetData.logged(allEntries(st), today, now, zone) / Dates.MINUTE
                val recent = WidgetData.recent((st.data.recent + st.data.entries).distinctBy { it.id }, if (size.width >= 420.dp) 2 else 1)
                    .filter { settings.project(it.projectId)?.time?.ready == true }
                // Two cells wide there is no room beside the button for a word.
                if (!narrow) Column(GlanceModifier.defaultWeight()) {
                    if (tall || recent.isEmpty()) {
                        Text(
                            if (minutes > 0) Format.duration(minutes, ctx.getString(R.string.hour_short)) else ctx.getString(R.string.widget_no_timer),
                            GlanceModifier.clickable(Widgets.open(ctx, PlaceTargets.TIME)),
                            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = if (minutes > 0) 22.sp else 14.sp, fontWeight = if (minutes > 0) FontWeight.Bold else FontWeight.Normal),
                            maxLines = 1,
                        )
                    }
                    if (recent.isNotEmpty()) {
                        val room = size.width.value - 24f - (tap + gap).value - (if (wide) 12f + nextWidth(size.width).value else 0f)
                        val text = (room / recent.size - 6f * (recent.size - 1) - RECENT_CHIP).coerceIn(24f, 120f).dp
                        if (tall) Spacer(GlanceModifier.height(4.dp))
                        Row {
                            recent.forEachIndexed { i, e ->
                                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                                RecentChip(e, settings, text)
                            }
                        }
                    }
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(12.dp))
                NextBlock(next, today, nextWidth(size.width), lines)
            }
        }
    }
}

/** What a [RecentChip] is wide without its text (dp): its padding, the dot and the space after it. */
private const val RECENT_CHIP = 34f

/** A recent entry to start again: its project's dot and its description ([text] wide), in a tonal chip. */
@Composable
private fun RecentChip(e: TimeEntry, settings: PlannerSettings, text: Dp) {
    val ctx = LocalContext.current
    Row(
        GlanceModifier.height(32.dp).cornerRadius(16.dp).background(GlanceTheme.colors.secondaryContainer).padding(horizontal = 10.dp)
            .clickable(
                // Something its project asks for is missing: the form.
                if (settings.project(e.projectId)?.time?.let { TimeTracking.needsForm(it, e.description, e.taskIds.firstOrNull()) } == true) Widgets.open(ctx, "new:timer")
                else actionRunCallback<RestartTimerAction>(actionParametersOf(ENTRY to e.id)),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(tint(settings.project(e.projectId)?.color))) {}
        Spacer(GlanceModifier.width(6.dp))
        Text(e.description, GlanceModifier.width(text), style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 12.sp), maxLines = 1)
    }
}

/** How wide [NextBlock] is: narrower on a widget four cells wide, where the running clock needs the room. */
private fun nextWidth(widget: Dp): Dp = if (widget < 320.dp) 88.dp else 112.dp

/** What comes next, beside the timer: "Volgende", its title and when; with fewer [lines] its title goes first, then when. */
@Composable
private fun NextBlock(next: AgendaItem?, today: LocalDate, width: Dp, lines: Int) {
    val ctx = LocalContext.current
    Column(GlanceModifier.width(width).clickable(if (next != null) Widgets.open(ctx, targetOf(next)) else Widgets.openApp(ctx))) {
        if (lines > 2) Text(ctx.getString(R.string.widget_next), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        if (next == null) {
            Text(ctx.getString(R.string.widget_nothing_next), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 2)
        } else {
            Text(next.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            val day = Dates.dayOf(next.start, zone)
            val time = Format.range(ctx.resources, next, day)
            if (lines > 1) Text(if (day == today) time else Format.dayMedium(day) + " " + time, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ 5. Dag

/** Today as a timeline (Wim, 2026-12-06: takes over Vandaag). Blocks sit at their hour; overlapping ones share the width. */
class DayWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { DayContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }?.let { scope?.routines(it) ?: it }) }
        }
    }
}

/** Below this an hour has no room for a block's title. */
private const val MIN_HOUR_DP = 18f

/** The hour labels' column. */
private const val LABEL_DP = 26f

@Composable
internal fun DayContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val dayItems = withRoutines(listOf(today to Agenda.day(today, input(st), st.membership, settings, zone, today)), routines, now, count = 1).firstOrNull()?.second.orEmpty()
    val items = Agenda.withoutLocation(dayItems)
    // One with times of a day or longer stands above the hours too, as in the calendar.
    val allDay = items.filter(WidgetData::aboveHours)
    val allDayHeight = textLine(22f, 11f)
    val blocks = WidgetData.blocks(items, today, zone)
    val size = LocalSize.current
    // The frame's padding (24), the header, the all-day row and the space under them.
    val height = (size.height.value - 24f - HEADER - (if (allDay.isEmpty()) 4f else allDayHeight + 8f)).coerceAtLeast(1f)
    val width = size.width.value - 24f
    val nowHour = java.time.Instant.ofEpochMilli(now).atZone(zone).hour
    val (from, to) = WidgetData.fitWindow(WidgetData.window(blocks, settings.hoursFrom, settings.hoursTo), nowHour, (height / textLine(MIN_HOUR_DP, 10f)).toInt())
    val perMin = height / ((to - from) * 60f)
    fun y(minute: Int) = ((minute - from * 60) * perMin).coerceIn(0f, height)
    val shown = blocks.filter { it.to > from * 60 && it.from < to * 60 }
    val nowMinute = Dates.minuteOfDay(now, zone)
    val titleHeight = textLine(15f, 11f)
    // A short one is as high as its title where nothing follows at once.
    fun blockHeight(b: WidgetData.Block) = maxOf(y(b.to) - y(b.from), minOf(titleHeight, y(WidgetData.freeUntil(b, shown)) - y(b.from)), 6f)
    // The line of now would strike out the title of an event that has just begun: then only its dot shows.
    val overTitle = shown.any { b -> nowMinute in b.from until b.to && blockHeight(b) >= 14f && y(nowMinute) - y(b.from) < titleHeight }
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), titleAction = Widgets.open(ctx, PlaceTargets.CALENDAR))
            if (allDay.isNotEmpty()) {
                Row(GlanceModifier.fillMaxWidth().height((allDayHeight + 4f).dp).padding(bottom = 4.dp)) {
                    // Three beside each other (one in a widget two cells wide); of more, one less and how many there are left.
                    val most = if (isNarrow()) 1 else 3
                    val whole = if (allDay.size > most) (most - 1).coerceAtLeast(1) else allDay.size
                    val more = allDay.size - whole
                    allDay.take(whole).forEachIndexed { i, a ->
                        if (i > 0) Spacer(GlanceModifier.width(4.dp))
                        Box(GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(8.dp).background(blockTint(a, settings, 0.28f)).padding(horizontal = 6.dp).clickable(Widgets.open(ctx, targetOf(a))), contentAlignment = Alignment.CenterStart) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (a.overdue && a.task != null) {
                                    Text(Format.overdueSince(a.task), style = TextStyle(color = GlanceTheme.colors.error, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                                    Spacer(GlanceModifier.width(4.dp))
                                }
                                // The old day already says it is a task.
                                if (!a.overdue) BlockMark(a, settings, 11.dp, 3.dp)
                                Text(a.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                            }
                        }
                    }
                    if (more > 0) {
                        Box(GlanceModifier.fillMaxHeight().padding(horizontal = 6.dp).clickable(Widgets.open(ctx, "day:$today")), contentAlignment = Alignment.CenterStart) {
                            Text(ctx.getString(R.string.all_day_more, more), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        }
                    }
                }
            } else {
                Spacer(GlanceModifier.height(4.dp))
            }
            Row(GlanceModifier.fillMaxSize()) {
                Box(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    // Hour lines with their label.
                    Layers(to - from) { i ->
                        // The label just under its hour's line, so labels never run into each other.
                        At(0f, y((from + i) * 60)) {
                            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Text("%02d".format(java.util.Locale.ROOT, from + i), GlanceModifier.width(LABEL_DP.dp), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp), maxLines = 1)
                                Box(GlanceModifier.defaultWeight().height(1.dp).background(GlanceTheme.colors.surfaceVariant)) {}
                            }
                        }
                    }
                    Layers(shown.size) { i ->
                        val b = shown[i]
                        val lane = (width - LABEL_DP) / b.lanes
                        val top = y(b.from)
                        val h = blockHeight(b)
                        val ongoing = WidgetData.ongoing(b.item, now)
                        At(LABEL_DP + lane * b.lane, top) {
                            Box(
                                GlanceModifier.width((lane - 2f).coerceAtLeast(4f).dp).height((h - 1f).dp).cornerRadius(6.dp)
                                    .background(blockTint(b.item, settings, if (ongoing) 0.55f else 0.3f)).padding(horizontal = 4.dp)
                                    .clickable(Widgets.open(ctx, targetOf(b.item))),
                            ) {
                                if (h >= 14f) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BlockMark(b.item, settings, 11.dp, 3.dp)
                                        Text(b.item.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = if (h >= 30f) 2 else 1)
                                    }
                                }
                            }
                        }
                    }
                    if (nowMinute in from * 60 until to * 60) {
                        At(LABEL_DP - 4f, y(nowMinute) - 4f) {
                            Row(GlanceModifier.fillMaxWidth().height(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(GlanceTheme.colors.error)) {}
                                if (!overTitle) Box(GlanceModifier.defaultWeight().height(2.dp).background(GlanceTheme.colors.error)) {}
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 6. Week

/**
 * This week (from the week start). Tall, a row a day with how full it is, its first titles and
 * the deadlines; otherwise seven small timelines side by side.
 */
class WeekWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { WeekContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }?.let { scope?.routines(it) ?: it }) }
        }
    }
}

@Composable
internal fun WeekContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = WidgetData.week(today, settings.weekStart)
    val agenda = withRoutinesOn(Agenda.days(days, input(st), st.membership, settings, zone, today).mapValues { Agenda.withoutLocation(it.value) }, routines, now)
    val due = WidgetData.deadlines(st.data.tasks, days, zone)
    val size = LocalSize.current
    val title = ctx.getString(R.string.widget_week_number, WidgetData.weekNumber(today, settings.weekStart)).replaceFirstChar { it.titlecase(ctx.resources.configuration.locales[0]) }
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(title, Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), sub = Format.monthTitle(today, today, short = true), titleAction = Widgets.open(ctx, PlaceTargets.CALENDAR))
            Spacer(GlanceModifier.height(4.dp))
            // A row a day where seven fit, with the day and its date under each other where there is room.
            val row = (size.height.value - 24f - HEADER - 4f) / 7f / ctx.resources.configuration.fontScale
            if (row >= 25f) {
                WeekRows(days, agenda, due, today, settings, size.width.value - 24f, stacked = row >= 38f)
            } else {
                WeekColumns(days, agenda, due, today, settings, size.width.value - 24f, size.height.value - 24f - HEADER - 4f)
            }
        }
    }
}

/** An item's colour as a block or a dot: a planned routine in its routine's colour (neutral without one), else its own. */
@Composable
private fun itemColor(a: AgendaItem, settings: PlannerSettings, alpha: Float = 1f): ColorProvider {
    val m = a.routine ?: return tint(a.color, WidgetLine.alpha(a, alpha))
    val hex = TickMarks.routineColor(m.routine, settings)
    return if (hex != null) tint(hex, alpha) else GlanceTheme.colors.outline
}

/** A row a day: day and date, a bar for how full the day is, its first titles and the deadlines. */
@Composable
private fun WeekRows(days: List<LocalDate>, agenda: Map<LocalDate, List<AgendaItem>>, due: Map<LocalDate, Int>, today: LocalDate, settings: PlannerSettings, width: Float, stacked: Boolean) {
    val ctx = LocalContext.current
    val head = if (stacked) 36f else 52f
    val workday = ((settings.hoursTo - settings.hoursFrom) * 60).coerceAtLeast(60)
    Column(GlanceModifier.fillMaxSize()) {
        days.forEach { d ->
            val items = agenda[d].orEmpty()
            Row(GlanceModifier.fillMaxWidth().defaultWeight().clickable(Widgets.open(ctx, "day:$d")), verticalAlignment = Alignment.CenterVertically) {
                val name = @Composable { Text(Format.dayShort(d), style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = dateText(11f), fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal), maxLines = 1) }
                // Today in a filled circle, as everywhere (Wim, 2026-12-29).
                val date = @Composable {
                    if (d == today) Box(GlanceModifier.size(22.dp).cornerRadius(11.dp).background(GlanceTheme.colors.primary), contentAlignment = Alignment.Center) {
                        Text(d.dayOfMonth.toString(), style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = dateText(12f), fontWeight = FontWeight.Bold), maxLines = 1)
                    } else Text(d.dayOfMonth.toString(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = dateText(15f), fontWeight = FontWeight.Bold), maxLines = 1)
                }
                if (stacked) Column(GlanceModifier.width(head.dp)) { name(); date() }
                else Row(GlanceModifier.width(head.dp), verticalAlignment = Alignment.CenterVertically) {
                    name()
                    Spacer(GlanceModifier.width(4.dp))
                    date()
                }
                Column(GlanceModifier.defaultWeight()) {
                    val load = WidgetData.load(items, d, zone)
                    val bar = (width - head - 32f).coerceAtLeast(20f)
                    Box(GlanceModifier.width(bar.dp).height(6.dp).cornerRadius(3.dp).background(GlanceTheme.colors.surfaceVariant)) {
                        Box(GlanceModifier.width((bar * (load.toFloat() / workday).coerceIn(0f, 1f)).coerceAtLeast(if (load > 0) 6f else 0f).dp).height(6.dp).cornerRadius(3.dp).background(if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.secondary)) {}
                    }
                    val (titles, more) = WidgetData.firstTitles(items)
                    if (titles.isNotEmpty()) {
                        Text(titles.joinToString(" · ") + (if (more > 0) " +$more" else ""), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp), maxLines = 1)
                    }
                }
                val n = due[d] ?: 0
                if (n > 0) {
                    Spacer(GlanceModifier.width(6.dp))
                    Badge(n, error = d <= today)
                }
            }
        }
    }
}

/** Seven small timelines side by side, today's date in a filled circle and a dot for deadlines. */
@Composable
private fun WeekColumns(days: List<LocalDate>, agenda: Map<LocalDate, List<AgendaItem>>, due: Map<LocalDate, Int>, today: LocalDate, settings: PlannerSettings, width: Float, height: Float) {
    val ctx = LocalContext.current
    val blocks = days.associateWith { WidgetData.blocks(agenda[it].orEmpty(), it, zone) }
    val (from, to) = WidgetData.window(blocks.values.flatten(), settings.hoursFrom, settings.hoursTo)
    // The day's name, its date and the deadline dot above the timeline.
    val line = (height - 44f).coerceAtLeast(20f)
    val perMin = line / ((to - from) * 60f)
    val column = width / 7f - 4f
    // One cell high there is only room for the names and the dates.
    val circle = (height - if (column < 26f) 17f else textLine(15f, 11f)).coerceIn(14f, 22f)
    Row(GlanceModifier.fillMaxSize()) {
        days.forEach { d ->
            Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp).clickable(Widgets.open(ctx, "day:$d")), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (column < 26f) Format.dayShort(d).take(2) else Format.dayShort(d), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = if (column < 26f) dateText(11f, 14f) else dateText(11f)), maxLines = 1)
                Box(GlanceModifier.size(circle.dp).cornerRadius((circle / 2f).dp).background(if (d == today) GlanceTheme.colors.primary else LocalWidgetBackground.current ?: GlanceTheme.colors.surface), contentAlignment = Alignment.Center) {
                    Text(d.dayOfMonth.toString(), style = TextStyle(color = if (d == today) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSurface, fontSize = dateText(12f, circle), fontWeight = FontWeight.Bold), maxLines = 1)
                }
                Box(GlanceModifier.height(6.dp), contentAlignment = Alignment.Center) {
                    if ((due[d] ?: 0) > 0) Box(GlanceModifier.size(4.dp).cornerRadius(2.dp).background(GlanceTheme.colors.error)) {}
                }
                Box(GlanceModifier.fillMaxSize().cornerRadius(6.dp).background(GlanceTheme.colors.surfaceVariant)) {
                    val shown = blocks[d].orEmpty()
                    Layers(shown.size) { i ->
                        val b = shown[i]
                        val lane = column / b.lanes
                        val top = ((b.from - from * 60) * perMin).coerceIn(0f, line)
                        val h = (((b.to - from * 60) * perMin).coerceIn(0f, line) - top).coerceAtLeast(3f)
                        At(lane * b.lane, top) {
                            Box(GlanceModifier.width((lane - 1f).coerceAtLeast(2f).dp).height(h.dp).cornerRadius(3.dp).background(itemColor(b.item, settings, 0.85f))) {}
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 7. Tijd

/**
 * Time worked today per project, with the running timer; wide, also a bar per day of this week
 * (Wim, 2026-12-06: takes over Timer).
 */
class TimeWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            InAppLanguage(settings.lang) { TimeContent(scoped(st, scope), settings, System.currentTimeMillis(), scope?.hiddenProjects.orEmpty()) }
        }
    }
}

@Composable
internal fun TimeContent(st: PlannerState, settings: PlannerSettings, now: Long, hiddenProjects: Set<String> = emptySet()) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val run = timerOf(st)
    val entries = allEntries(st)
    val per = WidgetData.perProject(entries, today, now, zone)
    val total = WidgetData.logged(entries, today, now, zone) / Dates.MINUTE
    val hour = ctx.getString(R.string.hour_short)
    val size = LocalSize.current
    val wide = size.width >= 250.dp
    val left = if (wide) (size.width.value - 24f) * 0.55f else size.width.value - 24f
    // This week against the projects' weekly goals, as a last row under the legend (it comes first when room is short).
    val goal = WidgetData.weekGoal(settings, entries, today, now, zone, st.data.entriesFrom, st.data.entriesTo, hiddenProjects)
    // Room for the legend: the frame (24), title (40), total (32 or more), bar (16) and the timer line (40).
    val line = textLine(18f, 12f)
    val rows = ((size.height.value - 24f - 40f - textLine(32f, 24f) - 16f - 40f) / line).toInt().coerceIn(0, 4)
    val goalShown = goal != null && rows > 0
    val legendRows = if (goalShown) rows - 1 else rows
    Frame {
        Row(GlanceModifier.fillMaxSize()) {
            Column(GlanceModifier.width(left.dp).fillMaxHeight()) {
                Header(ctx.getString(R.string.time), null, "", sub = Format.dayHeading(today), titleAction = Widgets.open(ctx, PlaceTargets.TIME))
                Text(Format.duration(total, hour), GlanceModifier.clickable(Widgets.open(ctx, PlaceTargets.TIME)), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 24.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                // Two cells high the title and the total leave a few dp for the bar.
                val bar = (size.height.value - 24f - 40f - textLine(32f, 24f)).coerceIn(4f, 14f)
                Spacer(GlanceModifier.height((bar - 10f).coerceAtLeast(0f).dp))
                Row(GlanceModifier.width(left.dp).height(minOf(bar, 10f).dp).cornerRadius(5.dp).background(GlanceTheme.colors.surfaceVariant)) {
                    if (total > 0) per.take(9).forEach { (p, m) ->
                        Box(GlanceModifier.width((left * m / total).dp).fillMaxHeight().background(tint(settings.project(p)?.color))) {}
                    }
                }
                Spacer(GlanceModifier.height(6.dp))
                per.take(legendRows).forEach { (p, m) ->
                    Row(GlanceModifier.fillMaxWidth().height(line.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(tint(settings.project(p)?.color))) {}
                        Spacer(GlanceModifier.width(6.dp))
                        Text(settings.project(p)?.name.orEmpty(), GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp), maxLines = 1)
                        Text(Format.duration(m, hour), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                    }
                }
                if (goalShown) {
                    Row(GlanceModifier.fillMaxWidth().height(line.dp).clickable(Widgets.open(ctx, PlaceTargets.TIME)), verticalAlignment = Alignment.CenterVertically) {
                        Text(ctx.getString(R.string.goal_label), GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                        Text(ctx.getString(R.string.goal_of, Format.duration(goal.first, hour), Format.duration(goal.second, hour)), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (run != null) {
                        StopButton(run, align = Alignment.CenterStart)
                        Column(GlanceModifier.defaultWeight().clickable(Widgets.open(ctx, "time:${run.id}"))) {
                            Chrono(run, left - MIN_TAP.value)
                        }
                    } else {
                        PlayButton(Widgets.open(ctx, "new:timer"), ctx.getString(R.string.timer_start), align = Alignment.CenterStart)
                        Text(ctx.getString(R.string.widget_no_timer), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                    }
                }
            }
            if (wide) {
                Spacer(GlanceModifier.width(12.dp))
                WeekBars(st, entries, today, now, settings, size.height.value - 24f)
            }
        }
    }
}

/** A bar per day of this week for the time worked; a day whose time isn't loaded stays empty. */
@Composable
private fun WeekBars(st: PlannerState, entries: List<TimeEntry>, today: LocalDate, now: Long, settings: PlannerSettings, height: Float) {
    val ctx = LocalContext.current
    val days = WidgetData.week(today, settings.weekStart)
    val minutes = WidgetData.perDay(entries, days, now, zone) { d ->
        d <= today && Agenda.eventsLoaded(st.data.entriesFrom, st.data.entriesTo, Dates.startOfDay(d, zone), Dates.startOfDay(d.plusDays(1), zone))
    }
    val max = (minutes.filterNotNull().maxOrNull() ?: 0L).coerceAtLeast(60L)
    // Title (40), the day letters (16).
    val bar = (height - 40f - 18f).coerceAtLeast(16f)
    // The time worked is in Tijd, not in the calendar (Wim, 2026-12-29).
    Column(GlanceModifier.fillMaxSize().clickable(Widgets.open(ctx, PlaceTargets.TIME))) {
        Row(GlanceModifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(ctx.getString(R.string.widget_week_number, WidgetData.weekNumber(today, settings.weekStart)), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            Spacer(GlanceModifier.width(6.dp))
            Text(Format.duration(minutes.filterNotNull().sum(), ctx.getString(R.string.hour_short)), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, d ->
                Column(GlanceModifier.defaultWeight().fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.Bottom) {
                    val m = minutes[i]
                    if (m != null && m > 0) {
                        Box(GlanceModifier.width(10.dp).height((bar * m / max).coerceAtLeast(3f).dp).cornerRadius(5.dp).background(if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.secondary)) {}
                    }
                    Text(Format.dayShort(d).take(2), style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = dateText(10f), fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 8. Maand

/**
 * This month as a grid: today in a filled circle, a ring on days with a deadline, a dot per
 * thing on the day; large enough, the first titles instead of dots.
 */
class MonthWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { MonthContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }?.let { scope?.routines(it) ?: it }) }
        }
    }
}

@Composable
internal fun MonthContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val rows = WidgetData.month(today, settings.weekStart)
    val all = rows.flatten()
    val agenda = withRoutinesOn(Agenda.days(all, input(st), st.membership, settings, zone, today).mapValues { Agenda.withoutLocation(it.value) }, routines, now)
    val due = WidgetData.deadlines(st.data.tasks, all, zone)
    val size = LocalSize.current
    // The frame (24), the header and the weekday row.
    val names = textLine(16f, 10f)
    val chip = textLine(13f, 9f)
    val rowHeight = ((size.height.value - 24f - HEADER - names) / rows.size).coerceAtLeast(12f)
    // Titles where two or more fit under a day's number, else dots.
    val lines = if (size.width >= 360.dp) ((rowHeight - 24f) / (chip + 1f)).toInt().coerceIn(0, MONTH_LINES) else 0
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(Format.monthTitle(today, today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), titleAction = Widgets.open(ctx, PlaceTargets.CALENDAR))
            Row(GlanceModifier.fillMaxWidth().height(names.dp)) {
                rows.first().forEach { d ->
                    Text(Format.dayShort(d).take(2), GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp, textAlign = androidx.glance.text.TextAlign.Center), maxLines = 1)
                }
            }
            rows.forEach { week ->
                Row(GlanceModifier.fillMaxWidth().height(rowHeight.dp)) {
                    week.forEach { d ->
                        Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(Widgets.open(ctx, "day:$d")), horizontalAlignment = Alignment.CenterHorizontally) {
                            MonthDay(d, today, (due[d] ?: 0) > 0, d.month == today.month, rowHeight.coerceAtMost(22f))
                            val all = agenda[d].orEmpty()
                            if (lines >= 2) {
                                val (shown, more) = WidgetData.monthLines(all, lines)
                                if (shown.isNotEmpty()) MonthTitles(shown, more, settings)
                            } else if (all.isNotEmpty() && rowHeight >= 30f) {
                                Row(GlanceModifier.height(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                    // Too much for the day: its all-day events make room for what has a time.
                                    Agenda.foldAllDay(all, 3 - all.count { !it.allDayEvent }).take(3).forEachIndexed { i, a ->
                                        if (i > 0) Spacer(GlanceModifier.width(2.dp))
                                        Box(GlanceModifier.size(5.dp).cornerRadius(3.dp).background(itemColor(a, settings))) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The height of a line of [size] sp in dp, at least [min] ([WidgetClock.line]). */
@Composable
private fun textLine(min: Float, size: Float) = WidgetClock.line(min, size, LocalContext.current.resources.configuration.fontScale)

/** Text for a date that sits in a place of a fixed size: it grows with the phone's text size, but only as far as the place allows. */
@Composable
private fun dateText(size: Float) = WidgetClock.capped(size, LocalContext.current.resources.configuration.fontScale).sp

/** [dateText] in a place [room] dp high: never so large that its line doesn't fit, where a widget shows nothing at all. */
@Composable
private fun dateText(size: Float, room: Float) = WidgetClock.fitted(size, room, LocalContext.current.resources.configuration.fontScale).sp

/** The most lines a day of Maand gets: every one makes the widget heavier to hand to the launcher ([WidgetBudget]). */
private const val MONTH_LINES = 6

/**
 * A day's items in Maand and how many [more] there are, as one layout of its own (widget_month_day): Glance takes about
 * 500 parts per widget and draws nothing at all above that, which a month of titles passes with ease.
 */
@Composable
private fun MonthTitles(items: List<AgendaItem>, more: Int, settings: PlannerSettings) {
    val ctx = LocalContext.current
    val text = GlanceTheme.colors.onSurface
    val muted = GlanceTheme.colors.onSurfaceVariant
    val neutral = GlanceTheme.colors.surfaceVariant
    val px = (9 * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    val day = RemoteViews(ctx.packageName, R.layout.widget_month_day)
    // Android applies a widget's next version to the views that are there: without this the titles pile up.
    day.removeAllViews(R.id.month_day)
    items.forEach { a ->
        val chip = RemoteViews(ctx.packageName, R.layout.widget_month_chip)
        val routine = a.routine?.let { TickMarks.routineColor(it.routine, settings) }
        val plain = a.routine != null && routine == null
        chip.color(ctx, R.id.chip_fill, "setColorFilter", if (plain) neutral else tint(routine ?: a.color))
        chip.setInt(R.id.chip_fill, "setImageAlpha", if (plain) 255 else ((if (a.routine != null) 0.3f else WidgetLine.alpha(a, 0.3f)) * 255).toInt())
        blockIcon(a)?.let { icon ->
            chip.setViewVisibility(R.id.chip_icon, android.view.View.VISIBLE)
            chip.setImageViewBitmap(R.id.chip_icon, IconBitmaps.of(icon, px))
            chip.color(ctx, R.id.chip_icon, "setColorFilter", iconTint(blockColor(a, settings)))
        }
        chip.setTextViewText(R.id.chip_title, a.title.ifBlank { ctx.getString(R.string.no_title) })
        chip.color(ctx, R.id.chip_title, "setTextColor", text)
        day.addView(R.id.month_day, chip)
    }
    if (more > 0) {
        val rest = RemoteViews(ctx.packageName, R.layout.widget_month_more)
        rest.setTextViewText(R.id.month_more, ctx.getString(R.string.all_day_more, more))
        rest.color(ctx, R.id.month_more, "setTextColor", muted)
        day.addView(R.id.month_day, rest)
    }
    AndroidRemoteViews(day, GlanceModifier.fillMaxWidth())
}

/** Calls [method] with [color]; Android 12+ gets the light and the dark one, so it switches with the phone as the rest does. */
private fun RemoteViews.color(ctx: Context, id: Int, method: String, color: ColorProvider) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        setColorInt(id, method, color.getColor(inNight(ctx, false)).toArgb(), color.getColor(inNight(ctx, true)).toArgb())
    } else {
        setInt(id, method, color.getColor(ctx).toArgb())
    }
}

/** A day's number in [size] dp: in a filled circle today, in an error ring when a deadline falls on it. */
@Composable
private fun MonthDay(d: LocalDate, today: LocalDate, deadline: Boolean, inMonth: Boolean, size: Float) {
    val bg = LocalWidgetBackground.current ?: GlanceTheme.colors.surface
    val color = when {
        d == today -> GlanceTheme.colors.onPrimary
        inMonth -> GlanceTheme.colors.onSurface
        else -> GlanceTheme.colors.outline
    }
    val ring = if (size < 22f) 3f else 4f
    val number: @Composable () -> Unit = {
        Text(d.dayOfMonth.toString(), style = TextStyle(color = color, fontSize = dateText(12f, if (deadline && d != today) size - 3f else size), fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
    }
    when {
        d == today -> Box(GlanceModifier.size(size.dp).cornerRadius((size / 2f).dp).background(GlanceTheme.colors.primary), contentAlignment = Alignment.Center) { number() }
        deadline -> Box(GlanceModifier.size(size.dp).cornerRadius((size / 2f).dp).background(GlanceTheme.colors.error), contentAlignment = Alignment.Center) {
            Box(GlanceModifier.size((size - ring).dp).cornerRadius(((size - ring) / 2f).dp).background(bg), contentAlignment = Alignment.Center) { number() }
        }
        else -> Box(GlanceModifier.size(size.dp), contentAlignment = Alignment.Center) { number() }
    }
}

// ------------------------------------------------------------------ 9. Routines

/**
 * Today's routines and the counted ones, each with one button: Gedaan (the next moment) or +1
 * (docs/planner-spec.md, "Routines"). The ones with something left first; a tap on a row or the
 * title opens the Routines tab.
 */
class RoutinesWidget : PlannerWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val store = app.routines
        // Not awaited: on a bad connection that took longer than the drawing may, and nothing showed (Wim, 2026-12-29).
        // The widget is drawn again when the routines are in.
        if (store.ready() && !store.state.value.loaded && !store.state.value.loading) app.appScope.launch { runCatching { store.load() } }
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by store.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            // This widget's own categories (as a Taken widget's own projects).
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val shown = if (scope == null) st else st.copy(list = scope.routines(st.list))
            InAppLanguage(settings.lang) { RoutinesContent(shown, store.ready(), store.now(), settings.weekStart, to.wim.planner.data.model.RoutineOrder.of(settings), settings) }
        }
    }
}

@Composable
internal fun RoutinesContent(st: RoutinesState, ready: Boolean, now: java.time.LocalDateTime, weekStart: Int, order: to.wim.planner.data.model.RoutineOrder = to.wim.planner.data.model.RoutineOrder(), settings: PlannerSettings = PlannerSettings()) {
    val ctx = LocalContext.current
    val open = Widgets.open(ctx, PlaceTargets.ROUTINES)
    // Under the Routines tab's headings (Vandaag, Per dag, Deze week, Deze maand), as Taken's widget (Wim, 2026-12-17).
    val sections = if (ready) Routines.widgetSections(Routines.overview(st.list, st.all, now, weekStart, order)) else emptyList()
    val rows = sections.flatMap { it.second }
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(
                ctx.getString(R.string.main_routines),
                if (ready) Widgets.open(ctx, "new:routine") else null,
                ctx.getString(R.string.routine_new),
                count = rows.count { !it.finished },
                titleAction = open,
            )
            Spacer(GlanceModifier.height(4.dp))
            when {
                !ready -> Box(GlanceModifier.fillMaxWidth().clickable(open)) { Muted(ctx.getString(R.string.routine_no_notion)) }
                rows.isEmpty() -> routinesNote(st)?.let { Muted(ctx.getString(it)) }
                else -> {
                    val ids = WidgetData.ListIds()
                    val cut = WidgetBudget.cut(sections.map { it.second }, listRoom()) { _, r -> WidgetBudget.ROUTINE_ROW + WidgetBudget.text(r.routine.name) }
                    LazyColumn {
                        cut.groups.forEachIndexed { i, list ->
                            val (kind, all) = sections[i]
                            item(ids.id("section:$kind")) { GroupHead(ctx.getString(routineSectionLabel(kind)), all.count { !it.finished }, late = false, top = i == 0) }
                            val rowIds = list.map { ids.id("routine:${it.routine.key}") }
                            items(list.size, itemId = { rowIds[it] }) { j -> RoutineWidgetRow(list[j], Widgets.open(ctx, Routines.openTarget(list[j].routine)), TickMarks.routineColor(list[j].routine, settings)) }
                        }
                        if (cut.left > 0) item(ids.id("more")) { MoreLine(cut.left, PlaceTargets.ROUTINES) }
                    }
                }
            }
        }
    }
}

/** What the widget says without a row: never that there are no routines while they couldn't be read. Null: nothing yet. */
internal fun routinesNote(st: RoutinesState): Int? = when {
    st.list.isNotEmpty() -> R.string.routine_none_today
    st.error != null -> if (st.error.offline) R.string.sync_offline_title else R.string.sync_failed_title
    !st.loaded || st.loading -> null
    else -> R.string.routine_empty_title
}

/** A section of the Routines tab ([Routines.widgetSections]) as its heading. */
private fun routineSectionLabel(kind: String): Int = when (kind) {
    "day" -> R.string.routine_per_day
    "week" -> R.string.routine_this_week
    "month" -> R.string.routine_this_month
    else -> R.string.routine_today
}

private val ROUTINE = ActionParameters.Key<String>("routine")

/** The time of the moment a tick circle was drawn for; "" for one without a time. */
private val MOMENT = ActionParameters.Key<String>("moment")

/**
 * A routine row: the app's tick circle at its start (ring in the routine's colour, its icon inside,
 * filled per moment or per +1, a check when today is done), which ticks at once as on the phone;
 * the rest of the row opens the routine.
 */
@Composable
private fun RoutineWidgetRow(row: WidgetRoutine, open: androidx.glance.action.Action, color: String? = null) {
    val ctx = LocalContext.current
    val r = row.routine
    val tick = TickMarks.routine(row)
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
        val px = (ROUTINE_TICK.value * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val label = if (tick.count) ctx.getString(R.string.routine_plus_one_label, r.name) else ctx.getString(R.string.routine_done_for, r.name)
        val ink = if (color != null) hexColor(color) else NEUTRAL
        val image = ImageProvider(TickBitmaps.of(tickInk(ink, tick), tick, px, RoutineIcons.of(r.icon)))
        val target = GlanceModifier.size(MIN_TAP)
        val next = Routines.nextMoment(row.states, java.time.LocalDateTime.now())?.time.orEmpty()
        Box(if (tick.canTick) target.clickable(actionRunCallback<TickRoutineAction>(actionParametersOf(ROUTINE to r.key, MOMENT to next))) else target, contentAlignment = Alignment.CenterStart) {
            // In line with the headings above it.
            Image(image, if (tick.canTick) label else ctx.getString(R.string.routine_all_done), GlanceModifier.size(ROUTINE_TICK), colorFilter = tickTint(ink, tick))
        }
        Column(GlanceModifier.defaultWeight()) {
            Text(r.name, style = TextStyle(color = if (row.finished) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 14.sp), maxLines = 1)
            val sub = Routines.rowDetail(row, ctx.getString(R.string.routine_today)) { done, target -> ctx.getString(R.string.routine_progress, done, target) }
            if (sub.isNotEmpty()) Text(sub, style = TextStyle(color = if (Routines.rowLate(row)) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
    }
}

/** The routine row's tick circle: the phone's 26dp ring, in a [MIN_TAP] touch area. */
private val ROUTINE_TICK = 26.dp

/** Gedaan or +1 on a routine: the next moment of today done, or one more for a counted one. */
class TickRoutineAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val store = app.routines
        if (!store.ready()) return
        if (!store.state.value.usable) store.load()
        val r = store.state.value.list.firstOrNull { it.key == parameters[ROUTINE] } ?: return
        // A second tap before the widget was drawn again, or a moment ticked off elsewhere: not the next one of the day.
        val moment = parameters[MOMENT]
        if (!r.isCount && moment != null && Routines.closed(Routines.momentStates(r, store.now().toLocalDate(), store.state.value.all, store.now()), moment.ifEmpty { null })) return
        if (runCatching { store.tick(r) }.isFailure) tell(app, R.string.notify_action_failed)
    }
}

// ------------------------------------------------------------------ receivers
// The class names stay those of the first widgets, so widgets already placed keep working
// (Wim, 2026-12-06): Vandaag became Dag, Volgende became Nu, Timer became Tijd.

/** Every Planner widget: a widget that is removed takes its own choice of calendars and projects with it. */
abstract class PlannerWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val app = context.applicationContext as PlannerApp
        // No goAsync here: Glance's own onDeleted already took it, a second one is null and finishing that
        // crashed Planner at every widget that was removed.
        app.appScope.launch { appWidgetIds.forEach { app.device.set(WidgetScope.key(it), null) } }
    }
}

class PlanningWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlanningWidget()
}

class OverviewWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverviewWidget()
}

class TasksWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}

/** Nu. */
class NextWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()
}

/** Dag. */
class TodayWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DayWidget()
}

class WeekWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekWidget()
}

/** Tijd. */
class TimerWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimeWidget()
}

class MonthWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()
}

class RoutinesWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RoutinesWidget()
}
