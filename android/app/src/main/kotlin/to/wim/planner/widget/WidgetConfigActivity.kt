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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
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
        // The Routines widget: only its projects.
        val routinesOnly = info.provider.className == RoutinesWidgetReceiver::class.java.name
        // The Project widget: one project.
        val oneProject = info.provider.className == ProjectWidgetReceiver::class.java.name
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
                if (routinesOnly && app.routines.ready() && !app.routines.state.value.loaded) runCatching { app.routines.load() }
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
                    if (oneProject) {
                        ProjectChoice(settings, choice.project) { choice = choice.copy(project = it) }
                    } else if (routinesOnly) {
                        RoutinesChoice(routines.list, settings, choice) { choice = it }
                    } else {
                        WidgetChoice(
                            calendars = if (projectsOnly) emptyList() else shownCalendars(state.data.calendars, settings),
                            settings = settings,
                            choice = choice,
                            onChange = { choice = it },
                        )
                    }
                }
            }
        }
    }

    private companion object {
        /** Widgets without calendars: Taken and Overzicht (Tijd's receiver). */
        val PROJECTS_ONLY = setOf(TasksWidgetReceiver::class.java.name, TimerWidgetReceiver::class.java.name)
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

/** The Routines widget's own projects: the ones with routines, in the project order (redesign step 3). */
@Composable
private fun RoutinesChoice(list: List<to.wim.planner.data.model.Routine>, settings: PlannerSettings, choice: WidgetScope, onChange: (WidgetScope) -> Unit) {
    val projects = to.wim.planner.data.model.Routines.projectsWithRoutines(list.filter { !it.paused }, settings.projects)
    if (projects.size < 2 && choice.hiddenProjects.isEmpty()) {
        Text(
            stringResource(R.string.routine_no_projects),
            Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    SectionTitle(stringResource(R.string.settings_projects))
    TileGroup {
        projects.forEach { p ->
            SwitchRow(
                title = p.name,
                checked = choice.projectShown(p.id),
                onChange = { onChange(choice.withProject(p.id, it)) },
                leading = { Dot(p.color) },
            )
        }
    }
}

/** The Project widget's one project (redesign step 5), in the project order. */
@Composable
private fun ProjectChoice(settings: PlannerSettings, chosen: String?, onChoose: (String) -> Unit) {
    SectionTitle(stringResource(R.string.settings_projects))
    TileGroup {
        settings.projects.forEach { p ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .selectable(selected = p.id == chosen, role = Role.RadioButton, onClick = { onChoose(p.id) })
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = p.id == chosen, onClick = null)
                Dot(p.color)
                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2)
            }
        }
    }
}

@Composable
private fun Dot(color: String?) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { ColorDot(hexColor(color), size = 20) }
}
