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
import kotlinx.coroutines.flow.first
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
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlanningColumns
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.WidgetLine
import to.wim.planner.data.repo.PlannerState
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.notify.Notifications
import to.wim.planner.notify.TimerReceiver
import to.wim.planner.ui.Format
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

    private fun all(): List<Pair<GlanceAppWidget, Class<*>>> = listOf(
        TodayWidget() to TodayWidgetReceiver::class.java,
        NextWidget() to NextWidgetReceiver::class.java,
        TasksWidget() to TasksWidgetReceiver::class.java,
        TimerWidget() to TimerWidgetReceiver::class.java,
        WeekWidget() to WeekWidgetReceiver::class.java,
        PlanningWidget() to PlanningWidgetReceiver::class.java,
        PlanningColumnsWidget() to PlanningColumnsWidgetReceiver::class.java,
        OverviewWidget() to OverviewWidgetReceiver::class.java,
        AgendaTasksWidget() to AgendaTasksWidgetReceiver::class.java,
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
private fun Header(title: String, plus: androidx.glance.action.Action?, plusLabel: String) {
    val ctx = LocalContext.current
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // A tap on the title opens the app (Wim, 2026-11-29); 40 dp high like the + so it is easy to hit.
        Text(title, GlanceModifier.defaultWeight().height(40.dp).clickable(Widgets.openApp(ctx)).padding(top = 10.dp), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        if (plus != null) {
            Image(
                ImageProvider(R.drawable.ic_w_add),
                plusLabel,
                GlanceModifier.size(40.dp).cornerRadius(20.dp).background(GlanceTheme.colors.primaryContainer).padding(8.dp).clickable(plus),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
            )
        }
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 2)
}

/** A running timer that ticks by itself (a Chronometer, no refresh every second). */
@Composable
private fun Chrono(e: TimeEntry) {
    val ctx = LocalContext.current
    val rv = RemoteViews(ctx.packageName, R.layout.widget_chronometer)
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

// ------------------------------------------------------------------ 1. Vandaag

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { TodayContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
        }
    }
}

@Composable
internal fun TodayContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val items = Agenda.day(today, input(st), st.membership, settings, zone).filter { it.allDay || it.end > now - Dates.HOUR }
    val small = LocalSize.current.height < 180.dp
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new))
            Spacer(GlanceModifier.height(6.dp))
            if (items.isEmpty()) {
                Muted(ctx.getString(R.string.day_empty))
            } else {
                val shown = if (small) items.take(3) else items
                val nowIndex = PlanningColumns.nowIndex(shown, now)
                LazyColumn {
                    items(shown.size + 1) { i ->
                        when {
                            i == nowIndex -> NowMarker(ctx.getString(R.string.now))
                            else -> AgendaLine(shown[if (i > nowIndex) i - 1 else i], now)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowMarker(label: String) {
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = TextStyle(color = GlanceTheme.colors.error, fontSize = 11.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.width(4.dp))
        Box(GlanceModifier.defaultWeight().height(2.dp).background(GlanceTheme.colors.error)) {}
    }
}

@Composable
private fun AgendaLine(a: AgendaItem, now: Long) {
    val ctx = LocalContext.current
    val target = a.event?.let { "event:${it.key}" } ?: a.task?.let { "task:${it.id}" } ?: ""
    val faded = if (a.end <= now) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface
    val title = a.title.ifBlank { ctx.getString(R.string.no_title) }
    val muted = GlanceTheme.colors.onSurfaceVariant
    when (WidgetLine.of(a)) {
        // A task (Wim, 2026-12-04): one small line, its start time first, no "Hele dag".
        WidgetLine.Kind.TASK -> Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.width(4.dp).height(14.dp).cornerRadius(2.dp).background(fixed(hexColor(a.color)))) {}
            Spacer(GlanceModifier.width(8.dp))
            if (!a.allDay) {
                Text(Format.range(a), style = TextStyle(color = muted, fontSize = 13.sp), maxLines = 1)
                Spacer(GlanceModifier.width(6.dp))
            }
            Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = faded, fontSize = 13.sp), maxLines = 1)
        }
        // An all-day event: its title only.
        WidgetLine.Kind.ALL_DAY -> Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.width(4.dp).height(18.dp).cornerRadius(2.dp).background(fixed(hexColor(a.color)))) {}
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(title, style = TextStyle(color = faded, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                if (a.tasks.isNotEmpty()) Text(a.tasks.joinToString(", ") { it.title }, style = TextStyle(color = muted, fontSize = 12.sp), maxLines = 2)
            }
        }
        WidgetLine.Kind.EVENT -> Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(Widgets.open(ctx, target)), verticalAlignment = Alignment.Top) {
            Box(GlanceModifier.width(4.dp).height(32.dp).cornerRadius(2.dp).background(fixed(hexColor(a.color)))) {}
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(title, style = TextStyle(color = faded, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                val time = Format.range(a)
                Text(if (a.tasks.isEmpty()) time else time + " · " + a.tasks.joinToString(", ") { it.title }, style = TextStyle(color = muted, fontSize = 12.sp), maxLines = 2)
            }
        }
    }
}

// ------------------------------------------------------------------ 2. Volgende

class NextWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { NextContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
        }
    }
}

@Composable
internal fun NextContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val run = st.data.running
    val next = Agenda.next(now, input(st), st.membership, settings, zone)
    val compact = run != null && LocalSize.current.height < 100.dp
    Frame(onClick = Widgets.open(ctx, next?.event?.let { "event:${it.key}" } ?: next?.task?.let { "task:${it.id}" } ?: "")) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (next == null) {
                Muted(ctx.getString(R.string.widget_nothing_next))
            } else {
                val title = next.title.ifBlank { ctx.getString(R.string.no_title) }
                val time = Format.nextWhen(next.start, next.end, now, ctx.getString(R.string.widget_now_busy), { ctx.getString(R.string.widget_in, it) }, ctx.getString(R.string.group_tomorrow))
                if (compact) {
                    // One row high with a running timer: title and time on one line, so nothing is cut off.
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        Spacer(GlanceModifier.width(6.dp))
                        Text(time, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
                    }
                } else {
                    Text(title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    Muted(time)
                }
            }
            if (run != null) {
                Spacer(GlanceModifier.height(if (compact) 2.dp else 4.dp))
                Row(GlanceModifier.height(if (compact) 24.dp else 28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(fixed(hexColor(settings.project(run.projectId)?.color)))) {}
                    Spacer(GlanceModifier.width(6.dp))
                    // A timer icon, so the running time doesn't read as a clock time.
                    Image(ImageProvider(R.drawable.ic_w_timer), ctx.getString(R.string.channel_timer), GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant))
                    Spacer(GlanceModifier.width(4.dp))
                    Chrono(run)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 3. Taken

class TasksWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            // Taken's own filters on this phone (Wim, 2026-12-05: no filter of its own in the widget).
            val device by app.device.values.collectAsState(emptyMap())
            InAppLanguage(settings.lang) { TasksContent(st, settings, System.currentTimeMillis(), PanelFilter.tasks(device::get)) }
        }
    }
}

/** The open tasks that Taken shows with its filters ([filter]), still to plan, by deadline. */
@Composable
internal fun TasksContent(st: PlannerState, settings: PlannerSettings, now: Long, filter: PanelTaskFilter) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val running = st.data.running != null
    val tasks = st.data.tasks.filter { TaskGrouping.inPanel(it, filter, today, settings.weekStart, zone) && settings.project(it.projectId)?.hidden != true }
    val groups = TaskGrouping.forWidget(TaskGrouping.group(tasks, today, settings.weekStart, settings.projects.map { it.id }) { !Planning.inTaken(it, now, zone) })
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Text(dayTitle(today), GlanceModifier.fillMaxWidth().height(40.dp).clickable(Widgets.openApp(ctx)).padding(top = 10.dp), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.height(6.dp))
            if (groups.isEmpty()) Muted(ctx.getString(R.string.tasks_empty))
            LazyColumn {
                groups.forEach { g ->
                    item { Text(Format.group(ctx.resources, g.group), style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.padding(top = 6.dp, bottom = 2.dp)) }
                    items(g.open, itemId = { it.id.hashCode().toLong() }) { t ->
                        val project = settings.project(t.projectId)
                        Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(Widgets.open(ctx, "task:${t.id}")), verticalAlignment = Alignment.CenterVertically) {
                            Box(GlanceModifier.width(4.dp).height(28.dp).cornerRadius(2.dp).background(fixed(hexColor(project?.color)))) {}
                            Spacer(GlanceModifier.width(8.dp))
                            Text(t.title, GlanceModifier.defaultWeight(), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp), maxLines = 2)
                            if (project?.time?.ready == true) {
                                val play = if (running) Widgets.open(ctx, "play:${t.id}") else actionRunCallback<StartTimerAction>(actionParametersOf(TASK to t.id))
                                Image(ImageProvider(R.drawable.ic_w_play), ctx.getString(R.string.timer_start_for, t.title), GlanceModifier.size(40.dp).padding(8.dp).clickable(play), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val TASK = ActionParameters.Key<String>("task")

/** Play on a task (no other timer running): start it right away. */
class StartTimerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = started(context)
        val task = app.repository.state.value.data.tasks.firstOrNull { it.id == parameters[TASK] } ?: return
        if (app.repository.runningEntry() != null) return
        app.repository.startTimer(task.projectId, task.title, task, null)
    }
}

// ------------------------------------------------------------------ 4. Timer

class TimerWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { TimerContent(st, settings) }
        }
    }
}

@Composable
internal fun TimerContent(st: PlannerState, settings: PlannerSettings) {
    val ctx = LocalContext.current
    val run = st.data.running
    Frame {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (run == null) {
                Column(GlanceModifier.defaultWeight().clickable(Widgets.openApp(ctx))) {
                    Text(ctx.getString(R.string.time), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                    Muted(ctx.getString(R.string.widget_no_timer))
                }
                Image(
                    ImageProvider(R.drawable.ic_w_play),
                    ctx.getString(R.string.timer_start),
                    GlanceModifier.size(44.dp).padding(10.dp).cornerRadius(22.dp).background(GlanceTheme.colors.primary).clickable(Widgets.open(ctx, "new:timer")),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                )
            } else {
                val project = settings.project(run.projectId)
                Column(GlanceModifier.defaultWeight().clickable(Widgets.open(ctx, "time:${run.id}"))) {
                    Text(run.description.ifBlank { project?.name.orEmpty() }, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp), maxLines = 1)
                    Chrono(run)
                }
                Image(
                    ImageProvider(R.drawable.ic_w_stop),
                    ctx.getString(R.string.timer_stop),
                    GlanceModifier.size(44.dp).padding(10.dp).cornerRadius(22.dp).background(GlanceTheme.colors.primary).clickable(
                        actionSendBroadcast(Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_STOP).putExtra(TimerReceiver.EXTRA_ENTRY, run.id)),
                    ),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 5. Week

class WeekWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { WeekContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
        }
    }
}

@Composable
internal fun WeekContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = (0L until 7L).map { today.plusDays(it) }
    val loads = days.map { Agenda.load(it, input(st), st.membership, settings, zone) }
    val counts = days.map { Agenda.day(it, input(st), st.membership, settings, zone).size }
    val workday = ((settings.hoursTo - settings.hoursFrom) * 60).coerceAtLeast(60)
    val barMax = (LocalSize.current.height - 88.dp).coerceAtLeast(16.dp)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            // The same 40 dp title as the other widgets, so titles line up side by side.
            Text(dayTitle(today), GlanceModifier.fillMaxWidth().height(40.dp).clickable(Widgets.openApp(ctx)).padding(top = 10.dp), style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                days.forEachIndexed { i, d ->
                    Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(Widgets.open(ctx, "day:$d")), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.Bottom) {
                        Text(if (counts[i] > 0) counts[i].toString() else "", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                        val h = barMax * (loads[i].toFloat() / workday).coerceIn(0.04f, 1f)
                        Box(GlanceModifier.width(14.dp).height(h).cornerRadius(4.dp).background(if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.secondaryContainer)) {}
                        Text(Format.dayShort(d), style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal))
                        Text(d.dayOfMonth.toString(), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 6. Planning

/** How far the "Planning" widget looks ahead. */
private const val PLANNING_DAYS = 14

class PlanningWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { PlanningContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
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
    Text(
        label,
        GlanceModifier.fillMaxWidth().padding(top = if (top) 0.dp else 10.dp, bottom = 2.dp).clickable(Widgets.open(ctx, "day:$d")),
        style = TextStyle(color = if (d == today) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
}

@Composable
internal fun PlanningContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = Agenda.upcoming(now, PLANNING_DAYS, input(st), st.membership, settings, zone)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new))
            Spacer(GlanceModifier.height(6.dp))
            DayList(days, today, now)
        }
    }
}

/** Days with their items under a heading each, or a line saying nothing is planned. */
@Composable
private fun DayList(days: List<Pair<LocalDate, List<AgendaItem>>>, today: LocalDate, now: Long) {
    val ctx = LocalContext.current
    if (days.isEmpty()) {
        Muted(ctx.getString(R.string.widget_planning_empty))
    } else {
        LazyColumn {
            days.forEachIndexed { i, (d, items) ->
                if (d != today) item { DayHeading(d, today, i == 0) }
                items(items.size) { j -> AgendaLine(items[j], now) }
            }
        }
    }
}

// ------------------------------------------------------------------ 6b. Planning in twee kolommen

class PlanningColumnsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { PlanningColumnsContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
        }
    }
}

/**
 * The coming days as one list that runs on from the left column into the right one, showing
 * what fits without scrolling (Wim, 2026-12-05); narrow, one column that scrolls.
 */
@Composable
internal fun PlanningColumnsContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = Agenda.upcoming(now, PLANNING_DAYS, input(st), st.membership, settings, zone)
    val size = LocalSize.current
    val columns = if (PlanningColumns.twoColumns(size.width.value)) 2 else 1
    // The frame's padding (2 × 12), the header (40) and the space under it (6).
    val room = size.height.value - 70f
    val flow = if (columns == 1) emptyList() else PlanningColumns.flow(days, columns, room, ctx.resources.configuration.fontScale, noHeading = today)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new))
            Spacer(GlanceModifier.height(6.dp))
            if (columns == 1) {
                // One column scrolls, as Planning (Wim, 2026-12-05).
                DayList(days, today, now)
            } else if (days.isEmpty()) {
                Muted(ctx.getString(R.string.widget_planning_empty))
            } else {
                Row(GlanceModifier.fillMaxSize()) {
                    flow.forEachIndexed { c, lines ->
                        if (c > 0) Spacer(GlanceModifier.width(16.dp))
                        Column(GlanceModifier.defaultWeight().fillMaxHeight()) { FlowLines(lines, today, now) }
                    }
                }
            }
        }
    }
}

/** One column of [PlanningColumns.flow]: day headings and agenda lines, nothing scrolls. */
@Composable
private fun FlowLines(lines: List<PlanningColumns.Line>, today: LocalDate, now: Long) {
    Chunked(lines.size) { i ->
        when (val line = lines[i]) {
            is PlanningColumns.Line.Heading -> DayHeading(line.day, today, i == 0)
            is PlanningColumns.Line.Item -> AgendaLine(line.item, now)
        }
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

// ------------------------------------------------------------------ 7. Agenda en taken

class OverviewWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { OverviewContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
        }
    }
}

/** Today's agenda, then the open tasks that are overdue or due today. */
@Composable
internal fun OverviewContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val items = Agenda.day(today, input(st), st.membership, settings, zone).filter { it.allDay || it.end > now }
    val running = st.data.running != null
    val due = dueTasks(st, settings, today)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new))
            Spacer(GlanceModifier.height(6.dp))
            LazyColumn {
                if (items.isEmpty()) item { Muted(ctx.getString(R.string.day_empty)) }
                items(items.size) { i -> AgendaLine(items[i], now) }
                item { DueHeading(top = false) }
                if (due.isEmpty()) item { Muted(ctx.getString(R.string.widget_no_due)) }
                due.forEach { g ->
                    items(g.open, itemId = { it.id.hashCode().toLong() }) { t -> DueTaskRow(t, g.group, settings, running) }
                }
            }
        }
    }
}

/** The open tasks that are overdue or due today, grouped (Agenda en taken, Agenda | taken). */
private fun dueTasks(st: PlannerState, settings: PlannerSettings, today: LocalDate) =
    TaskGrouping.dueToday(st.data.tasks.filter { !it.done && settings.project(it.projectId)?.hidden != true }, today, settings.weekStart, settings.projects.map { it.id })

/** A due task: its project colour, title, "Te laat" when overdue, and play when it can be timed. */
@Composable
private fun DueTaskRow(t: Task, group: DeadlineGroup, settings: PlannerSettings, running: Boolean) {
    val ctx = LocalContext.current
    val project = settings.project(t.projectId)
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).clickable(Widgets.open(ctx, "task:${t.id}")), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(4.dp).height(28.dp).cornerRadius(2.dp).background(fixed(hexColor(project?.color)))) {}
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(t.title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp), maxLines = 1)
            if (group == DeadlineGroup.Late) {
                Text(ctx.getString(R.string.group_late), style = TextStyle(color = GlanceTheme.colors.error, fontSize = 12.sp), maxLines = 1)
            }
        }
        if (project?.time?.ready == true) {
            val play = if (running) Widgets.open(ctx, "play:${t.id}") else actionRunCallback<StartTimerAction>(actionParametersOf(TASK to t.id))
            Image(ImageProvider(R.drawable.ic_w_play), ctx.getString(R.string.timer_start_for, t.title), GlanceModifier.size(40.dp).padding(8.dp).clickable(play), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
        }
    }
}

// ------------------------------------------------------------------ 7b. Agenda | taken

class AgendaTasksWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = started(context)
        provideContent {
            val st by app.repository.state.collectAsState()
            val settings by app.repository.settings.collectAsState()
            InAppLanguage(settings.lang) { AgendaTasksContent(app.repository.withAhead(st), settings, System.currentTimeMillis()) }
        }
    }
}

/**
 * The coming days on the left, the tasks due today or overdue on the right (Wim, 2026-12-05),
 * each showing what fits without scrolling; narrow, one list that scrolls with the tasks under
 * the days.
 */
@Composable
internal fun AgendaTasksContent(st: PlannerState, settings: PlannerSettings, now: Long) {
    val ctx = LocalContext.current
    val today = Dates.dayOf(now, zone)
    val days = Agenda.upcoming(now, PLANNING_DAYS, input(st), st.membership, settings, zone)
    val due = dueTasks(st, settings, today)
    val running = st.data.running != null
    val two = PlanningColumns.twoColumns(LocalSize.current.width.value)
    Frame {
        Column(GlanceModifier.fillMaxSize()) {
            Header(dayTitle(today), Widgets.open(ctx, "new:${NewKinds.CHOOSE}"), ctx.getString(R.string.action_new))
            Spacer(GlanceModifier.height(6.dp))
            if (!two) {
                LazyColumn {
                    if (days.isEmpty()) item { Muted(ctx.getString(R.string.widget_planning_empty)) }
                    days.forEachIndexed { i, (d, items) ->
                        if (d != today) item { DayHeading(d, today, i == 0) }
                        items(items.size) { j -> AgendaLine(items[j], now) }
                    }
                    item { DueHeading(top = false) }
                    if (due.isEmpty()) item { Muted(ctx.getString(R.string.widget_no_due)) }
                    due.forEach { g -> items(g.open, itemId = { it.id.hashCode().toLong() }) { t -> DueTaskRow(t, g.group, settings, running) } }
                }
            } else {
                // Two columns show what fits, without scrolling (Wim, 2026-12-05).
                val room = LocalSize.current.height.value - 70f
                val fontScale = ctx.resources.configuration.fontScale
                val agenda = PlanningColumns.flow(days, 1, room, fontScale, noHeading = today).first()
                val open = due.flatMap { g -> g.open.map { it to g.group } }
                val shown = open.take(
                    PlanningColumns.fitting(
                        open.map { (t, group) -> PlanningColumns.dueHeight(group == DeadlineGroup.Late, settings.project(t.projectId)?.time?.ready == true, fontScale) },
                        room - PlanningColumns.height(PlanningColumns.Line.Heading(today), true, fontScale),
                    ),
                )
                Row(GlanceModifier.fillMaxSize()) {
                    Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                        if (days.isEmpty()) Muted(ctx.getString(R.string.widget_planning_empty)) else FlowLines(agenda, today, now)
                    }
                    Spacer(GlanceModifier.width(16.dp))
                    Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                        DueHeading(top = true)
                        if (due.isEmpty()) Muted(ctx.getString(R.string.widget_no_due))
                        Chunked(shown.size) { i -> DueTaskRow(shown[i].first, shown[i].second, settings, running) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DueHeading(top: Boolean) {
    Text(
        LocalContext.current.getString(R.string.widget_due_tasks),
        GlanceModifier.fillMaxWidth().padding(top = if (top) 0.dp else 10.dp, bottom = 2.dp),
        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
}

class AgendaTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaTasksWidget()
}

class PlanningWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlanningWidget()
}

class PlanningColumnsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlanningColumnsWidget()
}

class OverviewWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverviewWidget()
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

class NextWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextWidget()
}

class TasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TasksWidget()
}

class TimerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimerWidget()
}

class WeekWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekWidget()
}
