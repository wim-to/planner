package to.wim.planner.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import to.wim.planner.MainActivity
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AppLanguage
import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import java.util.Locale
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DayLabels
import to.wim.planner.data.model.StatusEvents
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.GoalRow
import to.wim.planner.data.model.NewKind
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.PlaceViews
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.WeekGoal
import to.wim.planner.data.model.WidgetPlaces
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.WidgetScope
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.WidgetData
import to.wim.planner.data.model.WidgetLine
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.data.repo.RoutinesState
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.WidgetRoutine
import to.wim.planner.watch.CompactIcons
import to.wim.planner.watch.RoutineIcons
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.notify.Notifications
import to.wim.planner.notify.TimerReceiver
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.theme.DarkColors
import to.wim.planner.ui.theme.LightColors
import to.wim.planner.ui.theme.Tint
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

    private fun all(): List<Pair<GlanceAppWidget, Class<*>>> = listOf(
        PlanningWidget() to PlanningWidgetReceiver::class.java,
        TodayPlaceWidget() to OverviewWidgetReceiver::class.java,
        TasksWidget() to TasksWidgetReceiver::class.java,
        NowWidget() to NextWidgetReceiver::class.java,
        DayWidget() to TodayWidgetReceiver::class.java,
        WeekWidget() to WeekWidgetReceiver::class.java,
        OverviewPlaceWidget() to TimerWidgetReceiver::class.java,
        MonthWidget() to MonthWidgetReceiver::class.java,
        RoutinesWidget() to RoutinesWidgetReceiver::class.java,
        ProjectWidget() to ProjectWidgetReceiver::class.java,
    )

    private suspend fun draw(ctx: Context, widget: GlanceAppWidget, receiver: Class<*>) {
        val ids = runCatching { AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, receiver)) }.getOrNull() ?: return
        val glance = GlanceAppWidgetManager(ctx)
        for (id in ids) draw(ctx, widget, glance.getGlanceIdBy(id))
    }

    /** Draws one placed widget now; Glance's own (postponable) update only if that fails. */
    @OptIn(ExperimentalGlanceApi::class)
    suspend fun draw(ctx: Context, widget: GlanceAppWidget, glanceId: GlanceId) {
        val drawn = runCatching {
            val id = GlanceAppWidgetManager(ctx).getAppWidgetId(glanceId)
            val manager = AppWidgetManager.getInstance(ctx)
            withTimeoutOrNull(DRAW_TIMEOUT_MS) {
                widget.runComposition(ctx, glanceId, manager.getAppWidgetOptions(id)).first()
            }?.let { manager.updateAppWidget(id, it) }
        }.getOrNull()
        if (drawn == null) runCatching { widget.update(ctx, glanceId) }
    }

    private const val DRAW_TIMEOUT_MS = 20_000L

    /** A header tap: just opens the app, as it was left. */
    fun openApp(ctx: Context) = actionStartActivity(
        Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    )

    fun open(ctx: Context, target: String) = actionStartActivity(
        Intent(ctx, MainActivity::class.java).putExtra(Notifications.EXTRA_OPEN, target).setAction("open:$target")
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
    labels: List<DayLabels.Group<AgendaItem>> = emptyList(),
    labelDay: LocalDate? = null,
    titleAction: androidx.glance.action.Action? = null,
    /** A project's colour, as a dot before the title (the Project widget). */
    dot: String? = null,
) {
    val ctx = LocalContext.current
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // A tap on the title opens the app (Wim, 2026-11-29), at its place (docs/redesign/desktop-watch-widgets.md 3.3); 40 dp high like the + so it is easy to hit.
        Row(GlanceModifier.defaultWeight().height(40.dp).clickable(titleAction ?: Widgets.openApp(ctx)), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                Box(GlanceModifier.size(10.dp).cornerRadius(5.dp).background(tint(dot))) {}
                Spacer(GlanceModifier.width(8.dp))
            }
            Text(title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            if (sub != null) {
                Spacer(GlanceModifier.width(6.dp))
                Text(sub, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
            if (count != null && count > 0) {
                Spacer(GlanceModifier.width(6.dp))
                Badge(count)
            }
        }
        // The day line as icons, before the + (Wim, 2026-12-09); a tap opens the app on that day.
        if (labelDay != null && DayLabels.widgetIcons(labels).first.isNotEmpty()) {
            LabelIcons(labels, GlanceModifier.height(40.dp).padding(horizontal = 4.dp).clickable(Widgets.open(ctx, "day:$labelDay")))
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

/** A running timer that ticks by itself (a Chronometer, no refresh every second). */
@Composable
private fun Chrono(e: TimeEntry, large: Boolean = false) {
    val ctx = LocalContext.current
    val rv = RemoteViews(ctx.packageName, if (large) R.layout.widget_chronometer_large else R.layout.widget_chronometer)
    val elapsed = System.currentTimeMillis() - e.start
    // h:mm:ss like the timer bar; the service redraws the widget when the first hour is reached.
    rv.setChronometer(R.id.chronometer, SystemClock.elapsedRealtime() - elapsed, WidgetClock.format(elapsed), true)
    // A RemoteViews text takes the launcher's colour otherwise, which can be dark on a dark widget.
    // Android 12+: a light and a dark colour, so it switches with the phone as the rest does.
    val onSurface = GlanceTheme.colors.onSurface
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        rv.setColorInt(R.id.chronometer, "setTextColor", onSurface.getColor(inNight(ctx, false)).toArgb(), onSurface.getColor(inNight(ctx, true)).toArgb())
    } else {
        rv.setTextColor(R.id.chronometer, onSurface.getColor(ctx).toArgb())
    }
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

/** A widget's title: today's day and date, short ("Do 3 dec"), not a name that says nothing (Wim, 2026-12-03 and 12-05). */
private fun dayTitle(today: LocalDate): String = Format.dayHeading(today)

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

/**
 * The day line of a widget ([DayLabels.widgetIcons]): icons only, one per entry of the Compact list
 * in its order and its calendar's colour, at most three, then a small dot when there are more
 * (Wim, 2026-12-12, instead of "+n"), no working location. Fixed size, so the title is what gets cut with "…", never the icons (Wim, 2026-12-09).
 */
@Composable
private fun LabelIcons(groups: List<DayLabels.Group<AgendaItem>>, modifier: GlanceModifier = GlanceModifier) {
    val (shown, more) = DayLabels.widgetIcons(groups)
    if (shown.isEmpty()) return
    val px = (16 * LocalContext.current.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        shown.forEachIndexed { i, g ->
            if (i > 0) Spacer(GlanceModifier.width(6.dp))
            val first = g.items[0]
            Image(
                labelImage(g, first, px),
                g.items.joinToString(", ") { it.title },
                GlanceModifier.size(16.dp),
                colorFilter = ColorFilter.tint(tint(first.labelColor ?: first.color)),
            )
        }
        if (more > 0) {
            Spacer(GlanceModifier.width(4.dp))
            Image(
                ImageProvider(R.drawable.ic_w_dot),
                LocalContext.current.resources.getQuantityString(R.plurals.month_more, more, more),
                GlanceModifier.size(4.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
            )
        }
    }
}

/** A label's icon: a compact calendar's icon of the set as a bitmap (Glance draws no vector icons), else a fixed drawable. */
private fun labelImage(g: DayLabels.Group<AgendaItem>, a: AgendaItem, px: Int): ImageProvider = when (g.kind) {
    DayLabels.Kind.CALENDAR -> ImageProvider(IconBitmaps.of(CompactIcons.of(a.labelIcon), px))
    DayLabels.Kind.AWAY -> ImageProvider(R.drawable.ic_w_flight)
    DayLabels.Kind.LOCATION -> ImageProvider(
        when (a.event?.place) {
            StatusEvents.OFFICE -> R.drawable.ic_w_business
            StatusEvents.CUSTOM -> R.drawable.ic_w_place
            else -> R.drawable.ic_w_home
        },
    )
}

/**
 * The widgets' lists without the day line's items, and those items per day as groups. A day that
 * holds only labels keeps its heading (with the icons); today's labels are on the title line.
 */
private fun splitLabels(days: List<Pair<LocalDate, List<AgendaItem>>>, today: LocalDate, settings: PlannerSettings): Pair<List<Pair<LocalDate, List<AgendaItem>>>, Map<LocalDate, List<DayLabels.Group<AgendaItem>>>> {
    val labels = days.associate { (d, items) -> d to Agenda.labelGroups(items, settings) }.filterValues { it.isNotEmpty() }
    val rest = days.map { (d, items) -> d to Agenda.unlabelled(items) }.filter { (d, items) -> items.isNotEmpty() || (d != today && d in labels) }
    return rest to labels
}

private fun targetOf(a: AgendaItem): String = a.event?.let { "event:${it.key}" } ?: a.task?.let { "task:${it.id}" } ?: a.routine?.let { Routines.openTarget(it.routine, it) } ?: ""

/** [list] with the planned routine moments of [count] days ([Agenda.withRoutines]) when Routines is set up and loaded. */
private fun withRoutines(list: List<Pair<LocalDate, List<AgendaItem>>>, routines: RoutinesState?, now: Long, count: Int = PLANNING_DAYS): List<Pair<LocalDate, List<AgendaItem>>> =
    if (routines == null || !routines.loaded) list else Agenda.withRoutines(list, count, routines.list, routines.all, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), zone)

/** A widget colour from a service's hex colour, [alpha] for a tinted fill. */
private fun tint(hex: String?, alpha: Float = 1f): ColorProvider = fixed(hexColor(hex).copy(alpha = alpha))

/**
 * A block's fill in [hex], as the app's blocks (docs/redesign/visual.md, rule 2): the colour over the
 * widget's background at 20 % by day and 38 % by night ([Tint]), [amount] scaling it.
 */
private fun blockTint(hex: String?, amount: Float = 1f): ColorProvider {
    val c = hexColor(hex)
    return androidx.glance.color.ColorProvider(day = c.copy(alpha = Tint.LIGHT * amount), night = c.copy(alpha = Tint.DARK * amount))
}

/** Stops [run] through the timer's own receiver, as the notification does. */
private fun stopAction(ctx: Context, run: TimeEntry) =
    actionSendBroadcast(Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_STOP).putExtra(TimerReceiver.EXTRA_ENTRY, run.id))

/**
 * The smallest area a widget control reacts to (Material's 48dp touch target; Wim, 2026-12-06:
 * "enkel als de knop groot genoeg is moet het functioneel zijn"). Anything smaller is only a
 * picture: a tap on it is a tap on its row.
 */
internal val MIN_TAP = 48.dp

/**
 * The running timer's stop: a filled rounded square (M3 Expressive: the shape says "running",
 * where play is round).
 */
@Composable
private fun StopButton(run: TimeEntry, size: androidx.compose.ui.unit.Dp = 40.dp, label: String? = null) {
    val ctx = LocalContext.current
    Box(GlanceModifier.size(maxOf(size, MIN_TAP)).clickable(stopAction(ctx, run)), contentAlignment = Alignment.Center) {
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
private fun PlayButton(action: androidx.glance.action.Action, label: String, size: androidx.compose.ui.unit.Dp = 40.dp, strong: Boolean = false) {
    Box(GlanceModifier.size(maxOf(size, MIN_TAP)).clickable(action), contentAlignment = Alignment.Center) {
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
    if (settings.project(t.projectId)?.time?.ready != true) return
    if (run != null && t.id in run.taskIds) {
        StopButton(run, label = ctx.getString(R.string.timer_stop_this, t.title))
    } else {
        val play = if (run != null) Widgets.open(ctx, "play:${t.id}") else actionRunCallback<StartTimerAction>(actionParametersOf(TASK to t.id))
        PlayButton(play, ctx.getString(R.string.timer_start_for, t.title))
    }
}

/**
 * A task's mark: the circle in its project's colour, at the row's start, on every task row of
 * every widget, like the status circle in the app's lists (Wim, 2026-12-06: "waarom zien deze
 * taken er niet hetzelfde uit?"). It only tells a task from an event (a colour bar is an event's,
 * never a task's) and does nothing of its own: it is far smaller than [MIN_TAP] (Wim: "het hoeft
 * niks te doen"), so a tap on it opens the task like the rest of the row.
 */
@Composable
private fun TaskMark(color: String?) {
    Box(GlanceModifier.width(TASK_MARK_SLOT).height(24.dp), contentAlignment = Alignment.CenterStart) {
        Image(
            ImageProvider(R.drawable.ic_w_circle),
            null,
            GlanceModifier.size(TASK_MARK),
            colorFilter = ColorFilter.tint(tint(color)),
        )
    }
}

/** The circle of [TaskMark] and the room it takes before the text, the same on every task row. */
private val TASK_MARK = 14.dp
private val TASK_MARK_SLOT = 22.dp

/** A task row: project colour, title, project and deadline under it, and its timer button. */
@Composable
private fun TaskRow(t: Task, settings: PlannerSettings, run: TimeEntry?) {
    val ctx = LocalContext.current
    val project = settings.project(t.projectId)
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(Widgets.open(ctx, "task:${t.id}")), verticalAlignment = Alignment.CenterVertically) {
        TaskMark(project?.color)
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
        Spacer(GlanceModifier.width(6.dp))
        Badge(count, error = late)
    }
}

/** A day heading in a list: "Vandaag", "Morgen" or the weekday and date. */
@Composable
private fun DayHeading(d: LocalDate, today: LocalDate, top: Boolean, labels: List<DayLabels.Group<AgendaItem>> = emptyList()) {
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
        if (DayLabels.widgetIcons(labels).first.isNotEmpty()) {
            Spacer(GlanceModifier.width(6.dp))
            LabelIcons(labels)
        }
    }
}

/**
 * One agenda line (Planning, Agenda en taken). A task: one small line with its start time. An
 * event: title, then its time with the place or a video call, then the tasks in it, a line each.
 * The event going on now sits in a tonal block with "Nu" (no countdown that would go stale).
 */
@Composable
private fun AgendaLine(a: AgendaItem, now: Long, settings: PlannerSettings) {
    val ctx = LocalContext.current
    val target = targetOf(a)
    // Only an event that is over fades: an open task stays as it is, and a time slot holding open
    // tasks until the end of its day (Wim, 2026-12-12; Agenda.past).
    val faded = if (!a.allDay && Agenda.past(a, now, zone)) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface
    val title = a.title.ifBlank { ctx.getString(R.string.no_title) }
    val muted = GlanceTheme.colors.onSurfaceVariant
    when (WidgetLine.of(a)) {
        // A task (Wim, 2026-12-04): one small line, its start time first, no "Hele dag".
        WidgetLine.Kind.TASK -> Row(GlanceModifier.fillMaxWidth().clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.CenterVertically) {
            if (a.task != null) TaskMark(a.color)
            a.routine?.let { RoutineMark(it, settings) }
            if (a.overdue && a.task != null) {
                // Planned before today and not done (Wim, 2026-12-08): its old day in the error
                // colour where the time would be, no heading of its own and no slot (Wim, 2026-12-12).
                Text(Format.overdueSince(a.task), style = TextStyle(color = GlanceTheme.colors.error, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
            } else if (!a.allDay) {
                Text(Format.range(a), style = TextStyle(color = muted, fontSize = 13.sp), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
            }
            // An open task stays solid: only what is over and done with fades.
            Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = if (a.task != null) GlanceTheme.colors.onSurface else faded, fontSize = 13.sp), maxLines = 1)
        }
        WidgetLine.Kind.ALL_DAY -> Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.Top) {
            Box(GlanceModifier.width(4.dp).height(18.dp).cornerRadius(2.dp).background(tint(a.color, WidgetLine.alpha(a, 1f)))) {}
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    KindMark(a)
                    Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = faded, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                }
                InnerTasks(a, settings)
            }
        }
        WidgetLine.Kind.EVENT -> {
            val ongoing = WidgetData.ongoing(a, now)
            val text = if (ongoing) GlanceTheme.colors.onSecondaryContainer else faded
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

/** A planned routine's icon before its time, in its project's colour (neutral without one), as in the calendar. */
@Composable
private fun RoutineMark(m: to.wim.planner.data.model.CalMoment, settings: PlannerSettings) {
    val cat = Routines.colorOf(m.routine, settings.projects)
    val ctx = LocalContext.current
    val px = (14 * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)
    Box(GlanceModifier.width(TASK_MARK_SLOT).height(24.dp), contentAlignment = Alignment.CenterStart) {
        Image(ImageProvider(IconBitmaps.of(RoutineIcons.of(m.routine.icon), px)), null, GlanceModifier.size(14.dp), colorFilter = ColorFilter.tint(if (cat != null) tint(cat) else GlanceTheme.colors.onSurfaceVariant))
    }
}

/** The icon before an event's title (slot, meeting or appointment, as in the app), with a small gap after it. */
@Composable
private fun KindMark(a: AgendaItem, size: androidx.compose.ui.unit.Dp = 13.dp) {
    val mark = WidgetLine.mark(a) ?: return
    Image(
        ImageProvider(
            when (mark) {
                WidgetLine.Mark.SLOT -> R.drawable.ic_w_slot
                WidgetLine.Mark.MEETING -> R.drawable.ic_w_meeting
                WidgetLine.Mark.EVENT -> R.drawable.ic_w_event
            },
        ),
        null,
        GlanceModifier.size(size),
        colorFilter = ColorFilter.tint(tint(a.color)),
    )
    Spacer(GlanceModifier.width(4.dp))
}

/** The tasks in a time slot or meeting, a small line each with their project's dot. */
@Composable
private fun InnerTasks(a: AgendaItem, settings: PlannerSettings) {
    if (a.tasks.isEmpty()) return
    val ctx = LocalContext.current
    Chunked(a.tasks.size) { i ->
        val t = a.tasks[i]
        Row(GlanceModifier.fillMaxWidth().height(17.dp).clickable(Widgets.open(ctx, "task:${t.id}")), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(6.dp).cornerRadius(3.dp).background(tint(settings.project(t.projectId)?.color ?: a.color))) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(t.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
    }
}

/** Days with their items under a heading each (today without one), or a line saying nothing is planned. */
@Composable
private fun DayList(days: List<Pair<LocalDate, List<AgendaItem>>>, today: LocalDate, now: Long, settings: PlannerSettings, labels: Map<LocalDate, List<DayLabels.Group<AgendaItem>>> = emptyMap(), modifier: GlanceModifier = GlanceModifier, tail: (androidx.glance.appwidget.lazy.LazyListScope.(WidgetData.ListIds) -> Unit)? = null) {
    val ctx = LocalContext.current
    val ids = WidgetData.ListIds()
    LazyColumn(modifier) {
        if (days.isEmpty()) item(ids.id("empty")) { Muted(ctx.getString(R.string.widget_planning_empty)) }
        days.forEachIndexed { i, (d, items) ->
            if (d != today) item(ids.id("day:$d")) { DayHeading(d, today, i == 0, labels[d].orEmpty()) }
            val rowIds = items.map { ids.id("item:$d:${it.key}") }
            items(items.size, itemId = { rowIds[it] }) { j -> AgendaLine(items[j], now, settings) }
        }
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

// ------------------------------------------------------------------ 1. Planning

/**
 * The coming two weeks day by day (Wim, 2026-12-06: takes over Vandaag and Planning in twee
 * kolommen), one list that scrolls at every width (Wim, 2026-12-14: no two columns).
 */
class PlanningWidget : GlanceAppWidget() {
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
            InAppLanguage(settings.lang) { PlanningContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }) }
        }
    }
}

@Composable
internal fun PlanningContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val (days, labels) = splitLabels(
        withRoutines(Agenda.upcoming(now, PLANNING_DAYS, input(st), st.membership, settings, zone), routines, now)
            .map { (d, items) -> d to if (d == today) items.filter { Agenda.stillShown(it, now - Dates.HOUR) } else items },
        today,
        settings,
    )
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), labels = labels[today].orEmpty(), labelDay = today, titleAction = Widgets.open(ctx, "place:plan"))
            Spacer(GlanceModifier.height(6.dp))
            DayList(days, today, now, settings, labels)
        }
    }
}

// ------------------------------------------------------------------ 2. Vandaag

/** How long a widget waits for this week's entries ([to.wim.planner.data.repo.PlannerRepository.weekEntries]) before it draws without. */
private const val WEEK_WAIT_MS = 8_000L

/** This week's entries for Overzicht and Project (cached in the repository); empty when they don't come in time. */
private suspend fun weekEntries(app: PlannerApp): List<TimeEntry> =
    withTimeoutOrNull(WEEK_WAIT_MS) { runCatching { app.repository.weekEntries().entries }.getOrNull() }.orEmpty()

/** Routines loaded for a widget that shows them, when Routines is set up. */
private suspend fun routinesLoaded(app: PlannerApp) {
    val store = app.routines
    if (store.ready() && !store.state.value.loaded) runCatching { store.load() }
}

/** [r] with only the routines of the projects [scope] shows (routines follow their project). */
private fun scopedRoutines(r: RoutinesState, scope: WidgetScope?, settings: PlannerSettings): RoutinesState =
    if (scope == null) r else r.copy(list = scope.routines(r.list, settings.projects))

/** Vandaag's data for a widget (docs/redesign/step4-6.md 1.1), from what is loaded, as the app's own. */
private fun placeToday(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState?): PlaceViews.Today {
    val entries = (st.data.entries + st.data.recent + st.toggl).distinctBy { it.id }
    val r = routines?.takeIf { it.loaded }
    return PlaceViews.today(now, ScheduleInput(st.data.calendars, st.data.events, st.data.tasks, entries), st.membership, r?.list.orEmpty(), r?.all.orEmpty(), settings, zone)
}

/**
 * Vandaag (docs/redesign/desktop-watch-widgets.md 3.2): the Nu block, today in time order (routine
 * moments with Gedaan, meetings, blocks, planned tasks), Nog te doen (tasks with ▶, count routines
 * with +1) and "Te laat (2)", which opens Vandaag; from 4 cells wide the timeline left and Nog te
 * doen right. Takes over the receiver of Agenda en taken, its own calendars and projects too.
 */
class TodayPlaceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        routinesLoaded(app)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            val shown = routines.takeIf { app.routines.ready() }?.let { scopedRoutines(it, scope, settings) }
            InAppLanguage(settings.lang) { TodayPlaceContent(scoped(st, scope), settings, System.currentTimeMillis(), shown) }
        }
    }
}

@Composable
internal fun TodayPlaceContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val t = placeToday(st, settings, now, routines)
    val labels = Agenda.labelGroups(Agenda.day(today, input(st), st.membership, settings, zone, today), settings)
    val run = st.data.running
    val open = Widgets.open(ctx, "place:today")
    val todoCount = t.todo.size
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(
                ctx.getString(R.string.place_today) + " · " + dayTitle(today),
                Widgets.open(ctx, "new:${NewKinds.CHOOSE}"),
                ctx.getString(R.string.action_new),
                labels = labels,
                labelDay = today,
                titleAction = open,
            )
            Spacer(GlanceModifier.height(6.dp))
            if (!WidgetData.sideBySide(LocalSize.current.width.value)) {
                val ids = WidgetData.ListIds()
                LazyColumn(GlanceModifier.fillMaxSize()) {
                    timeline(t, now, settings, run, ids)
                    todoList(t, settings, run, ids, todoCount, top = false)
                }
            } else {
                // The timeline left and Nog te doen right, each scrolling on its own.
                Row(GlanceModifier.fillMaxSize()) {
                    val left = WidgetData.ListIds()
                    LazyColumn(GlanceModifier.defaultWeight().fillMaxHeight()) { timeline(t, now, settings, run, left) }
                    Spacer(GlanceModifier.width(16.dp))
                    val right = WidgetData.ListIds()
                    LazyColumn(GlanceModifier.defaultWeight().fillMaxHeight()) { todoList(t, settings, run, right, todoCount, top = true) }
                }
            }
        }
    }
}

/** Vandaag's timeline: the Nu block (or Hierna), today's all-day line, then the rest of today in time order. */
private fun androidx.glance.appwidget.lazy.LazyListScope.timeline(t: PlaceViews.Today, now: Long, settings: PlannerSettings, run: TimeEntry?, ids: WidgetData.ListIds) {
    val cur = t.now
    if (cur != null) {
        item(ids.id("now")) { NowBlock(cur, now, settings, run) }
    } else {
        item(ids.id("next")) { NextLine(t.idle?.next) }
    }
    if (t.allDay.isNotEmpty()) item(ids.id("allday")) { Muted(t.allDay.joinToString(" · ") { it.title }) }
    val next = t.idle?.next?.item?.key
    t.later.filter { it.item.key != next }.forEach { x ->
        item(ids.id("later:${x.item.key}")) { LaterLine(x, now, settings) }
        x.routines.forEach { m -> item(ids.id("moment:${m.id}")) { MomentRow(m, settings) } }
    }
}

/** Nog te doen (tasks with ▶, count routines with +1, whole-day moments with Gedaan), then "Te laat (n)", which opens Vandaag. */
private fun androidx.glance.appwidget.lazy.LazyListScope.todoList(t: PlaceViews.Today, settings: PlannerSettings, run: TimeEntry?, ids: WidgetData.ListIds, count: Int, top: Boolean) {
    item(ids.id("todo")) { SectionHead(LocalContext.current.getString(R.string.today_todo), count, late = false, top = top) }
    if (t.todo.isEmpty()) item(ids.id("todo:none")) { Muted(LocalContext.current.getString(R.string.today_empty)) }
    t.todo.forEach { r ->
        when {
            r.task != null -> item(ids.id("task:${r.task.id}")) { TaskRow(r.task, settings, run) }
            r.routine != null && r.progress != null -> item(ids.id("count:${r.routine.key}")) {
                RoutineWidgetRow(WidgetRoutine(r.routine, count = r.progress), Widgets.open(LocalContext.current, Routines.openTarget(r.routine)), Routines.colorOf(r.routine, settings.projects))
            }
            r.moment != null -> item(ids.id("moment:${r.moment.id}")) { MomentRow(r.moment, settings) }
        }
    }
    if (t.late.isNotEmpty()) item(ids.id("late")) {
        val ctx = LocalContext.current
        Row(GlanceModifier.fillMaxWidth().height(MIN_TAP).clickable(Widgets.open(ctx, "place:today")), verticalAlignment = Alignment.CenterVertically) {
            Text(Format.group(ctx.resources, DeadlineGroup.Late) + " (" + t.late.size + ")", style = TextStyle(color = GlanceTheme.colors.error, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
    }
}

/** A heading with its count: Nog te doen; [late] in the error colour. */
@Composable
private fun SectionHead(label: String, count: Int, late: Boolean, top: Boolean) {
    Row(GlanceModifier.fillMaxWidth().padding(top = if (top) 0.dp else 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = TextStyle(color = if (late) GlanceTheme.colors.error else GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        if (count > 0) {
            Spacer(GlanceModifier.width(6.dp))
            Badge(count, error = late)
        }
    }
}

/**
 * The Nu block (Vandaag's Nu card): the block or appointment going on, tinted in its colour, with
 * its open tasks (▶ / ■) and its routine moments (Gedaan), and the timer when it runs in it; or the
 * running timer alone, with ■ and the time so far.
 */
@Composable
private fun NowBlock(n: PlaceViews.Now, now: Long, settings: PlannerSettings, run: TimeEntry?) {
    val ctx = LocalContext.current
    val a = n.item?.item
    val color = a?.color ?: settings.project(n.timer?.projectId ?: n.projectId)?.color
    Column(GlanceModifier.fillMaxWidth().cornerRadius(16.dp).background(blockTint(color)).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight().clickable(Widgets.open(ctx, if (a != null) targetOf(a) else "time:${n.timer?.id}"))) {
                Text(ctx.getString(R.string.now), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                val title = a?.title?.ifBlank { null } ?: n.timer?.description?.ifBlank { null } ?: settings.project(n.timer?.projectId)?.name ?: ctx.getString(R.string.no_title)
                Text(title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                if (a != null) Text(ctx.getString(R.string.today_until, Format.time(a.end)), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
            val timer = n.timer ?: run?.takeIf { a == null }
            if (timer != null) {
                Chrono(timer)
                StopButton(timer)
            }
        }
        if (n.tasks.isNotEmpty()) Chunked(n.tasks.size) { i -> TaskRow(n.tasks[i], settings, run) }
        if (n.routines.isNotEmpty()) Chunked(n.routines.size) { i -> MomentRow(n.routines[i], settings) }
    }
}

/** Idle: "Hierna" and the next timed item of today with its time, or that nothing is planned any more. */
@Composable
private fun NextLine(next: PlaceViews.Item?) {
    val ctx = LocalContext.current
    Column(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp).clickable(Widgets.open(ctx, next?.let { targetOf(it.item) } ?: "place:today"))) {
        Text(ctx.getString(R.string.today_next), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        if (next == null) {
            Muted(ctx.getString(R.string.today_nothing_next))
        } else {
            Text(Format.range(next.item) + "  " + next.item.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
    }
}

/** One item of Straks: a routine moment with Gedaan, otherwise as Planning's lines (blocks with their tasks, appointments, planned tasks). */
@Composable
private fun LaterLine(it: PlaceViews.Item, now: Long, settings: PlannerSettings) {
    val m = it.item.routine
    if (m != null) MomentRow(m, settings) else AgendaLine(it.item, now, settings)
}

/** A routine moment of today: its icon in the project colour, its time and name, and Gedaan while it is still open. */
@Composable
private fun MomentRow(m: to.wim.planner.data.model.CalMoment, settings: PlannerSettings) {
    val ctx = LocalContext.current
    val done = m.state == "done" || m.state == "skipped"
    Row(GlanceModifier.fillMaxWidth().clickable(Widgets.open(ctx, Routines.openTarget(m.routine, m))), verticalAlignment = Alignment.CenterVertically) {
        RoutineMark(m, settings)
        if (m.time != null) {
            Text(m.time, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(m.routine.name, GlanceModifier.defaultWeight(), style = TextStyle(color = if (done) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 13.sp), maxLines = 1)
        if (!done) {
            Box(GlanceModifier.size(MIN_TAP).clickable(actionRunCallback<TickRoutineAction>(actionParametersOf(ROUTINE to m.routine.key))), contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(R.drawable.ic_w_check),
                    ctx.getString(R.string.routine_done) + ": " + m.routine.name,
                    GlanceModifier.size(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.primaryContainer).padding(8.dp),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 3. Taken

class TasksWidget : GlanceAppWidget() {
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
    val run = st.data.running
    val tasks = st.data.tasks.filter { TaskGrouping.inPanel(it, filter, today, settings.weekStart, zone) }
    val groups = TaskGrouping.forWidget(TaskGrouping.group(tasks, today, settings.weekStart, settings.projects.map { it.id }) { !Planning.inTaken(it, now, zone) })
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(ctx.getString(R.string.tasks), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), count = groups.sumOf { it.open.size }, titleAction = Widgets.open(ctx, "overview:tasks"))
            Spacer(GlanceModifier.height(4.dp))
            if (groups.isEmpty()) Muted(ctx.getString(R.string.tasks_empty))
            val ids = WidgetData.ListIds()
            LazyColumn {
                groups.forEachIndexed { i, g ->
                    item(ids.id("group:${g.group}")) { GroupHead(Format.group(ctx.resources, g.group), g.open.size, g.group == DeadlineGroup.Late, top = i == 0) }
                    val rowIds = g.open.map { ids.id("task:${it.id}") }
                    items(g.open.size, itemId = { rowIds[it] }) { j -> TaskRow(g.open[j], settings, run) }
                }
            }
        }
    }
}

private val TASK = ActionParameters.Key<String>("task")
private val ENTRY = ActionParameters.Key<String>("entry")

/** Play on a task (no other timer running): start it right away. */
class StartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val task = app.repository.state.value.data.tasks.firstOrNull { it.id == parameters[TASK] } ?: return
        if (app.repository.runningEntry() != null) return
        app.repository.startTimer(task.projectId, task.title, task, null)
    }
}

/** A recent entry on Nu (no timer running): a new timer with its description, task and fields, as ▶ in Tijd. */
class RestartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val data = app.repository.state.value.data
        val entry = (data.recent + data.entries).firstOrNull { it.id == parameters[ENTRY] } ?: return
        if (app.repository.runningEntry() != null) return
        val d = TimeTracking.restartDetails(entry)
        app.repository.startTimer(d.projectId, d.description, null, d.opdrachtId, null, d.extraValues, taskPageId = d.taskId)
    }
}

// ------------------------------------------------------------------ 4. Nu

/**
 * Vandaag's Nu card (docs/redesign/desktop-watch-widgets.md 3.2). Running: a large ■, the project's
 * dot and the description, the time so far and the block it runs in. Idle: a large ▶ (a new timer),
 * what comes next with its time and Recent chips (one, two when wide). 2×1: only ■ or ▶ with the time.
 */
class NowWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        routinesLoaded(app)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            val shown = routines.takeIf { app.routines.ready() }?.let { scopedRoutines(it, scope, settings) }
            InAppLanguage(settings.lang) { NowContent(scoped(st, scope), settings, System.currentTimeMillis(), shown) }
        }
    }
}

/** Everything timed: the timers and the Toggl entries, each once. */
private fun allEntries(st: PlannerState): List<TimeEntry> = (st.data.entries + st.toggl).distinctBy { it.id }

@Composable
internal fun NowContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState? = null) {
    val ctx = LocalContext.current
    val run = st.data.running
    val size = LocalSize.current
    // 2×1: only ■ or ▶ with the time.
    val small = size.width < 180.dp
    val tall = size.height >= 96.dp
    val t = placeToday(st, settings, now, routines)
    Frame {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (run != null) {
                StopButton(run, size = 52.dp)
                Spacer(GlanceModifier.width(10.dp))
                val project = settings.project(run.projectId)
                Column(GlanceModifier.defaultWeight().clickable(Widgets.open(ctx, "time:${run.id}"))) {
                    if (!small) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(tint(project?.color))) {}
                            Spacer(GlanceModifier.width(6.dp))
                            Text(run.description.ifBlank { project?.name.orEmpty() }, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
                        }
                    }
                    Chrono(run, large = tall && !small)
                    // The block or appointment it runs in, as Vandaag's Nu card.
                    if (!small) WidgetPlaces.blockName(t)?.let { Text(it, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1) }
                }
            } else {
                PlayButton(Widgets.open(ctx, "new:timer"), ctx.getString(R.string.timer_start), size = 52.dp, strong = true)
                Spacer(GlanceModifier.width(10.dp))
                val next = t.idle?.next
                val recent = if (small) emptyList() else t.idle?.recent.orEmpty()
                    .filter { settings.project(it.projectId)?.time?.ready == true && it.description.isNotBlank() }
                    .take(if (size.width >= 420.dp) 2 else 1)
                Column(GlanceModifier.defaultWeight().clickable(Widgets.open(ctx, next?.let { targetOf(it.item) } ?: "place:today"))) {
                    when {
                        next == null -> Text(ctx.getString(if (small) R.string.widget_no_timer else R.string.today_nothing_next), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 2)
                        small -> Text(Format.time(next.start), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        else -> {
                            Text(ctx.getString(R.string.today_next) + " · " + Format.range(next.item), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                            Text(next.item.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        }
                    }
                    if (tall && recent.isNotEmpty()) {
                        Spacer(GlanceModifier.height(4.dp))
                        RecentChips(recent, settings)
                    }
                }
                if (!tall && recent.isNotEmpty()) {
                    Spacer(GlanceModifier.width(8.dp))
                    RecentChips(recent, settings)
                }
            }
        }
    }
}

@Composable
private fun RecentChips(recent: List<TimeEntry>, settings: PlannerSettings) {
    Row {
        recent.forEachIndexed { i, e ->
            if (i > 0) Spacer(GlanceModifier.width(6.dp))
            RecentChip(e, settings)
        }
    }
}

/** A recent entry to start again: its project's dot and its description, in a tonal chip. */
@Composable
private fun RecentChip(e: TimeEntry, settings: PlannerSettings) {
    val ctx = LocalContext.current
    Row(
        GlanceModifier.height(32.dp).cornerRadius(16.dp).background(GlanceTheme.colors.secondaryContainer).padding(horizontal = 10.dp)
            .clickable(actionRunCallback<RestartTimerAction>(actionParametersOf(ENTRY to e.id))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(tint(settings.project(e.projectId)?.color))) {}
        Spacer(GlanceModifier.width(6.dp))
        Text(e.description, GlanceModifier.width(84.dp), style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 12.sp), maxLines = 1)
    }
}

// ------------------------------------------------------------------ 5. Dag

/**
 * Today as a timeline, with the time worked beside it when wide (Wim, 2026-12-06: takes over
 * Vandaag). Blocks sit at their hour; overlapping ones share the width.
 */
class DayWidget : GlanceAppWidget() {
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
            InAppLanguage(settings.lang) { DayContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }) }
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
    // Holidays, birthdays and the like are icons on the title line instead (Wim, 2026-12-09).
    val labels = Agenda.labelGroups(dayItems, settings)
    val items = Agenda.unlabelled(dayItems)
    val allDay = items.filter { it.allDay }
    val blocks = WidgetData.blocks(items, today, zone)
    val size = LocalSize.current
    val strip = size.width >= 250.dp
    // The frame's padding (24), the header (40), the all-day row and the space under them.
    val height = size.height.value - 24f - 40f - (if (allDay.isEmpty()) 4f else 30f)
    val width = size.width.value - 24f - (if (strip) 14f else 0f)
    val nowHour = java.time.Instant.ofEpochMilli(now).atZone(zone).hour
    val (from, to) = WidgetData.fitWindow(WidgetData.window(blocks, settings.hoursFrom, settings.hoursTo), nowHour, (height / MIN_HOUR_DP).toInt())
    val perMin = height / ((to - from) * 60f)
    fun y(minute: Int) = ((minute - from * 60) * perMin).coerceIn(0f, height)
    val shown = blocks.filter { it.to > from * 60 && it.from < to * 60 }
    val worked = if (strip) WidgetData.worked(allEntries(st), today, now, zone).filter { it.to > from * 60 && it.from < to * 60 } else emptyList()
    val nowMinute = ((now - Dates.startOfDay(today, zone)) / Dates.MINUTE).toInt()
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), labels = labels, labelDay = today, titleAction = Widgets.open(ctx, "day:$today"))
            if (allDay.isNotEmpty()) {
                Row(GlanceModifier.fillMaxWidth().height(26.dp).padding(bottom = 4.dp)) {
                    allDay.take(3).forEachIndexed { i, a ->
                        if (i > 0) Spacer(GlanceModifier.width(4.dp))
                        Box(GlanceModifier.defaultWeight().fillMaxHeight().cornerRadius(8.dp).background(if (a.routine != null) GlanceTheme.colors.surfaceVariant else blockTint(a.color)).padding(horizontal = 6.dp).clickable(Widgets.open(ctx, targetOf(a))), contentAlignment = Alignment.CenterStart) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (a.overdue && a.task != null) {
                                    Text(Format.overdueSince(a.task), style = TextStyle(color = GlanceTheme.colors.error, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                                    Spacer(GlanceModifier.width(4.dp))
                                }
                                Text(a.title.ifBlank { ctx.getString(R.string.no_title) }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                            }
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
                                Text("%02d".format(from + i), GlanceModifier.width(LABEL_DP.dp), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp), maxLines = 1)
                                Box(GlanceModifier.defaultWeight().height(1.dp).background(GlanceTheme.colors.surfaceVariant)) {}
                            }
                        }
                    }
                    Layers(shown.size) { i ->
                        val b = shown[i]
                        val lane = (width - LABEL_DP) / b.lanes
                        val top = y(b.from)
                        val h = (y(b.to) - top).coerceAtLeast(6f)
                        val ongoing = WidgetData.ongoing(b.item, now)
                        At(LABEL_DP + lane * b.lane, top) {
                            Box(
                                GlanceModifier.width((lane - 2f).coerceAtLeast(4f).dp).height((h - 1f).dp).cornerRadius(6.dp)
                                    .background(if (b.item.routine != null) GlanceTheme.colors.surfaceVariant else blockTint(b.item.color, WidgetLine.alpha(b.item, if (ongoing) 1.5f else 1f))).padding(horizontal = 4.dp)
                                    .clickable(Widgets.open(ctx, targetOf(b.item))),
                            ) {
                                if (h >= 14f) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        KindMark(b.item, 11.dp)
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
                                Box(GlanceModifier.defaultWeight().height(2.dp).background(GlanceTheme.colors.error)) {}
                            }
                        }
                    }
                }
                if (strip) {
                    Spacer(GlanceModifier.width(6.dp))
                    // The time worked today, at the same hours (Tijd's colours per project).
                    Box(GlanceModifier.width(8.dp).fillMaxHeight().cornerRadius(4.dp).background(GlanceTheme.colors.surfaceVariant)) {
                        Layers(worked.size) { i ->
                            val w = worked[i]
                            val top = y(w.from)
                            At(0f, top) {
                                Box(GlanceModifier.width(8.dp).height((y(w.to) - top).coerceAtLeast(3f).dp).cornerRadius(4.dp).background(tint(settings.project(w.projectId)?.color))) {}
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
class WeekWidget : GlanceAppWidget() {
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
            InAppLanguage(settings.lang) { WeekContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis()) }
        }
    }
}

@Composable
internal fun WeekContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = WidgetData.week(today, settings.weekStart)
    // The day line's items are left out here (Wim, 2026-12-09).
    val agenda = Agenda.days(days, input(st), st.membership, settings, zone, today).mapValues { Agenda.unlabelled(it.value) }
    val due = WidgetData.deadlines(st.data.tasks, days)
    val size = LocalSize.current
    val title = ctx.getString(R.string.widget_week_number, WidgetData.weekNumber(today, settings.weekStart)).replaceFirstChar { it.titlecase(ctx.resources.configuration.locales[0]) }
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(title, Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), sub = Format.monthTitle(today, today, short = true), titleAction = Widgets.open(ctx, "place:plan"))
            Spacer(GlanceModifier.height(4.dp))
            if (size.height >= 250.dp) {
                WeekRows(days, agenda, due, today, settings, size.width.value - 24f)
            } else {
                WeekColumns(days, agenda, due, today, settings, size.width.value - 24f, size.height.value - 24f - 44f)
            }
        }
    }
}

/** A row a day: day and date, a bar for how full the day is, its first titles and the deadlines. */
@Composable
private fun WeekRows(days: List<LocalDate>, agenda: Map<LocalDate, List<AgendaItem>>, due: Map<LocalDate, Int>, today: LocalDate, settings: PlannerSettings, width: Float) {
    val ctx = LocalContext.current
    val workday = ((settings.hoursTo - settings.hoursFrom) * 60).coerceAtLeast(60)
    Column(GlanceModifier.fillMaxSize()) {
        days.forEach { d ->
            val items = agenda[d].orEmpty()
            val past = d < today
            Row(GlanceModifier.fillMaxWidth().defaultWeight().clickable(Widgets.open(ctx, "day:$d")), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.width(36.dp)) {
                    Text(Format.dayShort(d), style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
                    Text(d.dayOfMonth.toString(), style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
                Column(GlanceModifier.defaultWeight()) {
                    val load = items.filter { !it.allDay }.sumOf { ((it.end - it.start) / Dates.MINUTE).coerceAtLeast(0) }
                    val bar = (width - 36f - 32f).coerceAtLeast(20f)
                    Box(GlanceModifier.width(bar.dp).height(6.dp).cornerRadius(3.dp).background(GlanceTheme.colors.surfaceVariant)) {
                        Box(GlanceModifier.width((bar * (load.toFloat() / workday).coerceIn(0f, 1f)).coerceAtLeast(if (load > 0) 6f else 0f).dp).height(6.dp).cornerRadius(3.dp).background(if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.secondary)) {}
                    }
                    val (titles, more) = WidgetData.firstTitles(items)
                    if (titles.isNotEmpty()) {
                        Text(titles.joinToString(" · ") + (if (more > 0) " +$more" else ""), style = TextStyle(color = if (past) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 12.sp), maxLines = 1)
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
    Row(GlanceModifier.fillMaxSize()) {
        days.forEach { d ->
            Column(GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp).clickable(Widgets.open(ctx, "day:$d")), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Format.dayShort(d), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
                Box(GlanceModifier.size(22.dp).cornerRadius(11.dp).background(if (d == today) GlanceTheme.colors.primary else LocalWidgetBackground.current ?: GlanceTheme.colors.surface), contentAlignment = Alignment.Center) {
                    Text(d.dayOfMonth.toString(), style = TextStyle(color = if (d == today) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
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
                            Box(GlanceModifier.width((lane - 1f).coerceAtLeast(2f).dp).height(h.dp).cornerRadius(3.dp).background(tint(b.item.color, WidgetLine.alpha(b.item, if (d < today) 0.45f else 0.85f)))) {}
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 7. Overzicht

/**
 * Overzicht for this week (docs/redesign/desktop-watch-widgets.md 3.2): a row per project with its
 * late tasks, routines done of due and the goal bar (a tap opens the project's page), and at the
 * foot today's total with ■ or ▶. 2×2: the week against all goals, routines done and late tasks.
 * Takes over Tijd's receiver, its own projects too.
 */
class OverviewPlaceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        routinesLoaded(app)
        val week = weekEntries(app)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            val shown = routines.takeIf { app.routines.ready() }?.let { scopedRoutines(it, scope, settings) }
            InAppLanguage(settings.lang) {
                OverviewPlaceContent(scoped(st, scope), settings, System.currentTimeMillis(), shown, scope?.entries(week) ?: week, scope?.hiddenProjects.orEmpty())
            }
        }
    }
}

@Composable
internal fun OverviewPlaceContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState?, week: List<TimeEntry>, hiddenProjects: Set<String> = emptySet()) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val run = st.data.running
    val hour = ctx.getString(R.string.hour_short)
    val shownSettings = settings.copy(projects = settings.projects.filter { it.id !in hiddenProjects })
    val r = routines?.takeIf { it.loaded }
    val o = PlaceViews.overview(
        TimePeriod(TimePeriod.Kind.WEEK), now, st.data.tasks.filter { !it.calendarOnly }, r?.list.orEmpty(), r?.all.orEmpty(),
        (week + allEntries(st)).distinctBy { it.id }, shownSettings, zone, st.data.events, st.data.rangeFrom, st.data.rangeTo,
    )
    val size = LocalSize.current
    val open = Widgets.open(ctx, "overview:")
    // "Deze week · 14–20 dec".
    val first = o.window.from.toLocalDate()
    val last = o.window.to.toLocalDate().minusDays(1)
    val title = ctx.getString(R.string.period_week) + " · " + weekRange(first, last)
    val worked = WidgetData.perProject(allEntries(st), today, now, zone).sumOf { it.second }
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            if (size.width < 250.dp) {
                // 2×2: the week against all goals, routines done, late tasks, and ■ / ▶.
                val c = WidgetPlaces.compact(o)
                Header(ctx.getString(R.string.place_overview), null, "", titleAction = open)
                Column(GlanceModifier.fillMaxWidth().defaultWeight().clickable(open)) {
                    if (c.tracked != null) {
                        Text(
                            if (c.goal != null) ctx.getString(R.string.goal_of, Format.duration(c.tracked, hour), Format.duration(c.goal, hour)) else Format.duration(c.tracked, hour),
                            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1,
                        )
                    }
                    if (c.routinesDue != null) Muted(ctx.getString(R.string.overview_routines_done, c.routinesDone ?: 0, c.routinesDue))
                    if (c.late > 0) Text(Format.group(ctx.resources, DeadlineGroup.Late) + " (" + c.late + ")", style = TextStyle(color = GlanceTheme.colors.error, fontSize = 13.sp), maxLines = 1)
                }
                TimerLine(run, null)
                return@Column
            }
            Header(title, null, "", titleAction = open)
            val ids = WidgetData.ListIds()
            LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                if (o.cards.isEmpty()) item(ids.id("none")) { Muted(ctx.getString(R.string.project_page_empty)) }
                items(o.cards.size, itemId = { ids.id("card:${o.cards[it].project.id}") }) { i -> CardRow(o.cards[i], size.width.value - 24f) }
            }
            TimerLine(run, worked)
        }
    }
}

/** "14–20 dec", or "28 dec–3 jan" across two months. */
private fun weekRange(first: LocalDate, last: LocalDate): String {
    val f = java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    return (if (first.month == last.month) first.dayOfMonth.toString() else f.format(first).replace(".", "")) + "–" + f.format(last).replace(".", "")
}

/** One project of Overzicht: dot and name, late tasks, routines done of due, and the goal bar (or the time tracked). A tap opens its page. */
@Composable
private fun CardRow(c: PlaceViews.Card, width: Float) {
    val ctx = LocalContext.current
    val hour = ctx.getString(R.string.hour_short)
    Column(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(Widgets.open(ctx, "project:${c.project.id}"))) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(tint(c.project.color))) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(c.project.name, GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            val late = c.tasks?.late ?: 0
            if (late > 0) {
                Spacer(GlanceModifier.width(6.dp))
                Badge(late, error = true)
            }
            c.routines?.let { rp ->
                Spacer(GlanceModifier.width(6.dp))
                Text("${rp.done}/${rp.total}", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
            }
        }
        val goal = c.goal
        if (goal != null) {
            GoalBar(goal, c.project.color, width - 110f)
        } else if (c.tracked != null) {
            Text(Format.duration(c.tracked, hour), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
    }
}

/** A weekly goal as a bar (tracked solid, planned lighter) and "6 u 30 / 20 u". */
@Composable
private fun GoalBar(g: GoalRow, color: String?, width: Float) {
    val ctx = LocalContext.current
    val hour = ctx.getString(R.string.hour_short)
    val w = width.coerceAtLeast(40f)
    Row(GlanceModifier.fillMaxWidth().height(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.width(w.dp).height(6.dp).cornerRadius(3.dp).background(GlanceTheme.colors.surfaceVariant)) {
            val done = (w * g.barDone).coerceIn(0f, w)
            val planned = (w * g.barPlanned).coerceIn(0f, w - done)
            if (done > 0f) Box(GlanceModifier.width(done.dp).fillMaxHeight().background(tint(color))) {}
            if (planned > 0f) Box(GlanceModifier.width(planned.dp).fillMaxHeight().background(tint(color, 0.4f))) {}
        }
        Spacer(GlanceModifier.width(8.dp))
        Text(ctx.getString(R.string.goal_of, Format.duration(g.tracked, hour), Format.duration(g.goal, hour)), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
    }
}

/** The foot of Overzicht: today's total ([worked]; null: left out) and ■ with the time so far, or ▶. */
@Composable
private fun TimerLine(run: TimeEntry?, worked: Long?) {
    val ctx = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().height(MIN_TAP), verticalAlignment = Alignment.CenterVertically) {
        if (worked != null) {
            Text(ctx.getString(R.string.period_day) + " " + Format.duration(worked, ctx.getString(R.string.hour_short)), GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        } else {
            Spacer(GlanceModifier.defaultWeight())
        }
        if (run != null) {
            Box(GlanceModifier.clickable(Widgets.open(ctx, "time:${run.id}"))) { Chrono(run) }
            StopButton(run)
        } else {
            PlayButton(Widgets.open(ctx, "new:timer"), ctx.getString(R.string.timer_start))
        }
    }
}

// ------------------------------------------------------------------ 10. Project

/**
 * One project (docs/redesign/desktop-watch-widgets.md 3.2), chosen when it is placed: its weekly
 * goal with Blok plannen and ▶ / ■ when it tracks time, its tasks for today and late ones, and its
 * routines of today. A part it doesn't have is left out; the title opens the project's page.
 */
class ProjectWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        routinesLoaded(app)
        val week = weekEntries(app)
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val routines by app.routines.state.collectAsState()
            InAppLanguage(settings.lang) { ProjectContent(st, settings, System.currentTimeMillis(), routines.takeIf { app.routines.ready() }, week, scope?.project, app.routines.now()) }
        }
    }
}

@Composable
internal fun ProjectContent(st: PlannerState, settings: PlannerSettings, now: Long, routines: RoutinesState?, week: List<TimeEntry>, projectId: String?, nowAt: java.time.LocalDateTime) {
    val ctx = LocalContext.current
    val p = projectId?.let { settings.project(it) }
    if (p == null) {
        // Not set up (or the project was removed): a long press on the widget picks one.
        Frame(Widgets.openApp(ctx)) { Muted(ctx.getString(R.string.widget_project_choose)) }
        return
    }
    val r = routines?.takeIf { it.loaded }
    val t = placeToday(st, settings, now, routines)
    val rows = if (r != null) Routines.widgetRows(Routines.overview(r.list, r.all, nowAt, settings.weekStart, to.wim.planner.data.model.RoutineOrder.of(settings))) else emptyList()
    val goal = if (WeekGoal.normalize(p.weekGoal) == null) null else PlaceViews.overview(
        TimePeriod(TimePeriod.Kind.WEEK), now, emptyList(), emptyList(), emptyList(), (week + allEntries(st)).distinctBy { it.id },
        settings.copy(projects = listOf(p)), zone, st.data.events, st.data.rangeFrom, st.data.rangeTo,
    ).cards.firstOrNull()?.goal
    val d = WidgetPlaces.projectToday(p, t, rows, settings.projects, goal, r?.list.orEmpty())
    val run = st.data.running
    val size = LocalSize.current
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(
                p.name,
                Widgets.open(ctx, if (d.plus == NewKind.ROUTINE) "new:routine" else "new:task"),
                ctx.getString(if (d.plus == NewKind.ROUTINE) R.string.routine_new else R.string.action_new),
                titleAction = Widgets.open(ctx, "project:${p.id}"),
                dot = p.color,
            )
            if (d.tracks) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        if (d.goal != null) GoalBar(d.goal, p.color, size.width.value - 24f - 200f)
                    }
                    Box(
                        GlanceModifier.height(MIN_TAP).cornerRadius(20.dp).background(GlanceTheme.colors.secondaryContainer).padding(horizontal = 12.dp)
                            .clickable(Widgets.open(ctx, "new:event:${p.id}")),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(ctx.getString(R.string.project_plan_block), style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    }
                    if (run != null && run.projectId == p.id) StopButton(run) else PlayButton(Widgets.open(ctx, "new:timer:${p.id}"), ctx.getString(R.string.timer_start_for, p.name))
                }
            }
            val ids = WidgetData.ListIds()
            LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                if (d.empty) item(ids.id("none")) { Muted(ctx.getString(R.string.today_empty)) }
                items(d.tasks.size, itemId = { ids.id("task:${d.tasks[it].id}") }) { i -> TaskRow(d.tasks[i], settings, run) }
                if (d.late.isNotEmpty()) item(ids.id("late")) { SectionHead(Format.group(ctx.resources, DeadlineGroup.Late), d.late.size, late = true, top = d.tasks.isEmpty()) }
                items(d.late.size, itemId = { ids.id("late:${d.late[it].task.id}") }) { i -> TaskRow(d.late[i].task, settings, run) }
                items(d.routines.size, itemId = { ids.id("routine:${d.routines[it].routine.key}") }) { i ->
                    RoutineWidgetRow(d.routines[i], Widgets.open(ctx, Routines.openTarget(d.routines[i].routine)), p.color)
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
class MonthWidget : GlanceAppWidget() {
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
            InAppLanguage(settings.lang) { MonthContent(app.repository.withAhead(scoped(st, scope)), settings, System.currentTimeMillis()) }
        }
    }
}

@Composable
internal fun MonthContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val rows = WidgetData.month(today, settings.weekStart)
    val all = rows.flatten()
    val agenda = Agenda.days(all, input(st), st.membership, settings, zone, today).mapValues { Agenda.unlabelled(it.value) }
    val due = WidgetData.deadlines(st.data.tasks, all)
    val size = LocalSize.current
    val large = size.width >= 360.dp && size.height >= 330.dp
    // The frame (24), the header (40) and the weekday row (16).
    val rowHeight = ((size.height.value - 24f - 40f - 16f) / rows.size).coerceAtLeast(20f)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(Format.monthTitle(today, today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new), titleAction = Widgets.open(ctx, "place:plan"))
            Row(GlanceModifier.fillMaxWidth().height(16.dp)) {
                rows.first().forEach { d ->
                    Text(Format.dayShort(d).take(2), GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp, textAlign = androidx.glance.text.TextAlign.Center), maxLines = 1)
                }
            }
            rows.forEach { week ->
                Row(GlanceModifier.fillMaxWidth().height(rowHeight.dp)) {
                    week.forEach { d ->
                        Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(Widgets.open(ctx, "day:$d")), horizontalAlignment = Alignment.CenterHorizontally) {
                            MonthDay(d, today, (due[d] ?: 0) > 0, d.month == today.month)
                            val items = agenda[d].orEmpty()
                            if (large) {
                                val fit = ((rowHeight - 24f) / 14f).toInt().coerceIn(0, 3)
                                items.take(fit).forEach { a ->
                                    Box(GlanceModifier.fillMaxWidth().height(13.dp).padding(horizontal = 1.dp)) {
                                        Box(GlanceModifier.fillMaxSize().cornerRadius(3.dp).background(blockTint(a.color)).padding(horizontal = 2.dp)) {
                                            Text(a.title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 9.sp), maxLines = 1)
                                        }
                                    }
                                }
                            } else if (items.isNotEmpty() && rowHeight >= 30f) {
                                Row(GlanceModifier.height(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                    items.take(3).forEachIndexed { i, a ->
                                        if (i > 0) Spacer(GlanceModifier.width(2.dp))
                                        Box(GlanceModifier.size(5.dp).cornerRadius(3.dp).background(tint(a.color))) {}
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

/** A day's number: in a filled circle today, in an error ring when a deadline falls on it. */
@Composable
private fun MonthDay(d: LocalDate, today: LocalDate, deadline: Boolean, inMonth: Boolean) {
    val bg = LocalWidgetBackground.current ?: GlanceTheme.colors.surface
    val color = when {
        d == today -> GlanceTheme.colors.onPrimary
        inMonth -> GlanceTheme.colors.onSurface
        else -> GlanceTheme.colors.outline
    }
    val number: @Composable () -> Unit = {
        Text(d.dayOfMonth.toString(), style = TextStyle(color = color, fontSize = 12.sp, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
    }
    when {
        d == today -> Box(GlanceModifier.size(22.dp).cornerRadius(11.dp).background(GlanceTheme.colors.primary), contentAlignment = Alignment.Center) { number() }
        deadline -> Box(GlanceModifier.size(22.dp).cornerRadius(11.dp).background(GlanceTheme.colors.error), contentAlignment = Alignment.Center) {
            Box(GlanceModifier.size(18.dp).cornerRadius(9.dp).background(bg), contentAlignment = Alignment.Center) { number() }
        }
        else -> Box(GlanceModifier.size(22.dp), contentAlignment = Alignment.Center) { number() }
    }
}

// ------------------------------------------------------------------ 9. Routines

/**
 * Today's routines and the counted ones, each with one button: Gedaan (the next moment) or +1
 * (docs/planner-spec.md, "Routines"). The ones with something left first; a tap on a row or the
 * title opens the Routines tab.
 */
class RoutinesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        val store = app.routines
        if (store.ready() && !store.state.value.loaded) runCatching { store.load() }
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val start = deviceNow(app)
        provideContent {
            val st by store.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            val device by app.device.values.collectAsState(start)
            // This widget's own projects (as a Taken widget's own projects).
            val scope = WidgetScope.decode(device[WidgetScope.key(widgetId)])
            val shown = if (scope == null) st else st.copy(list = scope.routines(st.list, settings.projects))
            InAppLanguage(settings.lang) { RoutinesContent(shown, store.ready(), store.now(), settings.weekStart, to.wim.planner.data.model.RoutineOrder.of(settings), settings.projects) }
        }
    }
}

@Composable
internal fun RoutinesContent(st: RoutinesState, ready: Boolean, now: java.time.LocalDateTime, weekStart: Int, order: to.wim.planner.data.model.RoutineOrder = to.wim.planner.data.model.RoutineOrder(), projects: List<to.wim.planner.data.model.Project> = emptyList()) {
    val ctx = LocalContext.current
    // Today's routines are on Vandaag (docs/redesign/desktop-watch-widgets.md 3.3).
    val open = Widgets.open(ctx, "place:today")
    val rows = if (ready) Routines.widgetRows(Routines.overview(st.list, st.all, now, weekStart, order)) else emptyList()
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(
                ctx.getString(R.string.main_routines),
                Widgets.open(ctx, "new:${NewKinds.CHOOSE}"),
                ctx.getString(R.string.action_new),
                count = rows.count { !it.finished },
                titleAction = open,
            )
            Spacer(GlanceModifier.height(4.dp))
            when {
                !ready -> Box(GlanceModifier.fillMaxWidth().clickable(open)) { Muted(ctx.getString(R.string.routine_no_notion)) }
                rows.isEmpty() -> Muted(ctx.getString(if (st.list.isEmpty()) R.string.routine_empty_title else R.string.routine_none_today))
                else -> {
                    val ids = WidgetData.ListIds()
                    // Per project in the project order when it shows more than one.
                    val groups = WidgetPlaces.routineGroups(rows, projects)
                    LazyColumn {
                        groups.forEachIndexed { g, (p, list) ->
                            if (groups.size > 1) item(ids.id("project:${p?.id.orEmpty()}")) {
                                SectionHead(p?.name ?: ctx.getString(R.string.time_no_project), list.count { !it.finished }, late = false, top = g == 0)
                            }
                            items(list.size, itemId = { ids.id("routine:${list[it].routine.key}") }) { i ->
                                RoutineWidgetRow(list[i], Widgets.open(ctx, Routines.openTarget(list[i].routine)), Routines.colorOf(list[i].routine, projects))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ROUTINE = ActionParameters.Key<String>("routine")

@Composable
private fun RoutineWidgetRow(row: WidgetRoutine, open: androidx.glance.action.Action, cat: String? = null) {
    val ctx = LocalContext.current
    val r = row.routine
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {
        val px = (20 * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        // The icon in a circle of its colour at 30 %, in a darker shade of it (as in the app, RoutineBadge).
        val c = cat?.let { hexColor(it) }
        Image(
            ImageProvider(IconBitmaps.of(RoutineIcons.of(r.icon), px)),
            null,
            GlanceModifier.size(32.dp).cornerRadius(16.dp).background(if (c != null) tint(cat, Tint.ICON_CIRCLE) else GlanceTheme.colors.secondaryContainer).padding(6.dp),
            colorFilter = ColorFilter.tint(
                if (c != null) androidx.glance.color.ColorProvider(day = Tint.shade(c, LightColors.onSurface), night = Tint.shade(c, DarkColors.onSurface))
                else GlanceTheme.colors.onSecondaryContainer,
            ),
        )
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(r.name, style = TextStyle(color = if (row.finished) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface, fontSize = 14.sp), maxLines = 1)
            val sub = Routines.rowDetail(row, ctx.getString(R.string.routine_today)) { done, target -> ctx.getString(R.string.routine_progress, done, target) }
            if (sub.isNotEmpty()) Text(sub, style = TextStyle(color = if (Routines.rowLate(row)) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
        }
        if (row.finished) {
            Box(GlanceModifier.size(MIN_TAP), contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.ic_w_check), ctx.getString(R.string.routine_all_done), GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
            }
        } else {
            val label = if (row.count != null) ctx.getString(R.string.routine_plus_one_label, r.name) else ctx.getString(R.string.routine_done) + ": " + r.name
            Box(GlanceModifier.size(MIN_TAP).clickable(actionRunCallback<TickRoutineAction>(actionParametersOf(ROUTINE to r.key))), contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(if (row.count != null) R.drawable.ic_w_add else R.drawable.ic_w_check),
                    label,
                    GlanceModifier.size(40.dp).cornerRadius(20.dp).background(GlanceTheme.colors.primaryContainer).padding(8.dp),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                )
            }
        }
    }
}

/** Gedaan or +1 on a routine: the next moment of today done, or one more for a counted one. */
class TickRoutineAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val store = app.routines
        if (!store.ready()) return
        if (!store.state.value.loaded || store.state.value.error != null) store.load()
        val r = store.state.value.list.firstOrNull { it.key == parameters[ROUTINE] } ?: return
        runCatching { store.tick(r) }
    }
}

// ------------------------------------------------------------------ receivers
// The class names stay those of the first widgets, so widgets already placed keep working
// (Wim, 2026-12-06): Vandaag became Dag, Volgende became Nu, Timer became Tijd. Redesign step 5:
// Agenda en taken (OverviewWidgetReceiver) became Vandaag, Tijd (TimerWidgetReceiver) Overzicht.

/** Every Planner widget: a widget that is removed takes its own choice of calendars and projects with it. */
abstract class PlannerWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val app = context.applicationContext as PlannerApp
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                appWidgetIds.forEach { app.device.set(WidgetScope.key(it), null) }
            } finally {
                done.finish()
            }
        }
    }
}

class PlanningWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlanningWidget()
}

/** Vandaag (was Agenda en taken). */
class OverviewWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayPlaceWidget()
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

/** Overzicht (was Tijd). */
class TimerWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverviewPlaceWidget()
}

class ProjectWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ProjectWidget()
}

class MonthWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonthWidget()
}

class RoutinesWidgetReceiver : PlannerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RoutinesWidget()
}
