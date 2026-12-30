package to.wim.planner.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.model.AppLanguage
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.CalendarPref
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.WidgetScope
import to.wim.planner.data.repo.DataStoreSyncState
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.theme.PlannerTheme
import java.util.Locale

/**
 * A widget's own calendars and projects (Wim, 2026-12-07, #173): opens when the widget is placed
 * and again with a long press on it (Android 12+, "reconfigurable"). Leaving without Klaar keeps
 * the widget with what it had. The choice stays on this phone ([WidgetScope]).
 */
class WidgetConfigActivity : ComponentActivity() {
    private var language: String = "nl"

    override fun attachBaseContext(newBase: Context) {
        language = runCatching { runBlocking { SettingsCodec.decode(DataStoreSyncState.settings(newBase).load().local).lang } }.getOrDefault("nl")
        val locale = AppLanguage.locale(language, newBase.resources.configuration.locales[0])
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocales(LocaleList(locale))
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Only a widget of this app: another app could hand any id.
        val info = runCatching { AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId) }.getOrNull()
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || info?.provider?.packageName != packageName) {
            finish()
            return
        }
        // Placed either way: backing out keeps the widget, showing everything.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val projectsOnly = info.provider.className in PROJECTS_ONLY
        // The Routines widget: only its categories.
        val routinesOnly = info.provider.className == RoutinesWidgetReceiver::class.java.name
        // The widgets that show planned routines also get their categories (Wim, 2026-12-18).
        val withRoutines = routinesOnly || info.provider.className in WITH_ROUTINES
        val title = info.loadLabel(packageManager)
        val app = application as PlannerApp
        enableEdgeToEdge()
        setContent {
            val settings by app.repository.settings.collectAsState()
            val state by app.repository.state.collectAsState()
            val device by app.device.values.collectAsState(null)
            val routines by app.routines.state.collectAsState()
            LaunchedEffect(Unit) {
                app.ensureStarted()
                if (withRoutines && app.routines.ready() && !app.routines.state.value.loaded) runCatching { app.routines.load() }
            }
            val scope = rememberCoroutineScope()
            val dynamicColor = device?.get(DeviceKeys.DYNAMIC_COLOR) == "1"
            PlannerTheme(settings.theme, dynamicColor) {
                val loaded = device ?: return@PlannerTheme
                var choice by remember { mutableStateOf(WidgetScope.decode(loaded[WidgetScope.key(widgetId)]) ?: WidgetScope()) }
                FullScreenDialog(
                    title = title,
                    confirm = stringResource(R.string.action_done),
                    onDismiss = { finish() },
                    onConfirm = {
                        scope.launch {
                            app.device.set(WidgetScope.key(widgetId), choice.encode())
                            Widgets.updateAll(this@WidgetConfigActivity)
                            finish()
                        }
                    },
                ) {
                    if (routinesOnly) {
                        RoutinesChoice(routines.list, to.wim.planner.data.model.RoutineOrder.of(settings), choice) { choice = it }
                    } else {
                        WidgetChoice(
                            calendars = if (projectsOnly) emptyList() else shownCalendars(state.data.calendars, settings),
                            settings = settings,
                            choice = choice,
                            onChange = { choice = it },
                        )
                        if (withRoutines && app.routines.ready()) RoutinesChoice(routines.list, to.wim.planner.data.model.RoutineOrder.of(settings), choice, emptyNote = false) { choice = it }
                    }
                }
            }
        }
    }

    private companion object {
        /** Widgets without calendars: Taken and Tijd. */
        val PROJECTS_ONLY = setOf(TasksWidgetReceiver::class.java.name, TimerWidgetReceiver::class.java.name)

        /** Widgets with the planned routines among their days: all with a calendar. */
        val WITH_ROUTINES = setOf(
            PlanningWidgetReceiver::class.java.name,
            OverviewWidgetReceiver::class.java.name,
            TodayWidgetReceiver::class.java.name,
            WeekWidgetReceiver::class.java.name,
            MonthWidgetReceiver::class.java.name,
            NextWidgetReceiver::class.java.name,
        )
    }
}

/** The calendars on in Settings, and the slot calendars: the ones a widget can show. */
internal fun shownCalendars(calendars: List<CalendarInfo>, settings: PlannerSettings): List<CalendarInfo> = WidgetScope.calendars(calendars, settings)

@Composable
private fun WidgetChoice(calendars: List<CalendarInfo>, settings: PlannerSettings, choice: WidgetScope, onChange: (WidgetScope) -> Unit) {
    if (calendars.isNotEmpty()) {
        SectionTitle(stringResource(R.string.settings_calendars))
        TileGroup {
            calendars.forEach { c ->
                SwitchRow(
                    title = c.name,
                    checked = choice.calShown(c.id),
                    onChange = { onChange(choice.withCal(c.id, it)) },
                    leading = { Dot((settings.cal[c.id] ?: CalendarPref()).color ?: c.color) },
                )
            }
        }
    }
    if (settings.projects.isNotEmpty()) {
        SectionTitle(stringResource(R.string.settings_projects))
        TileGroup {
            settings.projects.forEach { p ->
                SwitchRow(
                    title = p.name,
                    checked = choice.projectShown(p.id),
                    onChange = { onChange(choice.withProject(p.id, it)) },
                    leading = { Dot(p.color) },
                )
            }
        }
    }
}

/**
 * A widget's routine categories, "Geen categorie" last (paused routines never show there). The
 * Routines widget says so when there is nothing to choose ([emptyNote]); the calendar widgets
 * then leave the group out.
 */
@Composable
private fun RoutinesChoice(list: List<to.wim.planner.data.model.Routine>, order: to.wim.planner.data.model.RoutineOrder, choice: WidgetScope, emptyNote: Boolean = true, onChange: (WidgetScope) -> Unit) {
    val cats = to.wim.planner.data.model.Routines.categories(list, order) + if (list.any { it.category.isEmpty() }) listOf("") else emptyList()
    if (cats.size < 2 && choice.hiddenCategories.isEmpty()) {
        if (!emptyNote) return
        Text(
            stringResource(R.string.routine_no_categories),
            Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    SectionTitle(stringResource(R.string.routine_categories))
    TileGroup {
        (cats + choice.hiddenCategories.filter { it !in cats }).forEach { c ->
            SwitchRow(
                title = c.ifEmpty { stringResource(R.string.routine_no_category) },
                checked = choice.categoryShown(c),
                onChange = { onChange(choice.withCategory(c, it)) },
            )
        }
    }
}

@Composable
private fun Dot(color: String?) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(color), size = 20) }
}
