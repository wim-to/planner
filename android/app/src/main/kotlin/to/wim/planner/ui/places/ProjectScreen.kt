package to.wim.planner.ui.places

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.PlaceViews
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.WeekGoal
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.routines.RoutinesBoard
import to.wim.planner.ui.tasks.TasksPanel
import to.wim.planner.ui.time.GoalLine
import to.wim.planner.ui.time.TimeBoard
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.ViewState

/** The name of a project page's tab. */
private fun tabLabel(t: PlaceViews.Tab): Int = when (t) {
    PlaceViews.Tab.TASKS -> R.string.tasks
    PlaceViews.Tab.ROUTINES -> R.string.main_routines
    PlaceViews.Tab.TIME -> R.string.time
    PlaceViews.Tab.NOTES -> R.string.project_notes_tab
}

/**
 * A project's page (docs/redesign/step4-6.md section 5): its weekly goal (tracked solid, planned
 * striped), Blok plannen and Timer starten (when it tracks time), then its tabs: Taken, Routines,
 * Tijd and Verslagen, only those it has; the first opens first. ✎ (its settings) is in the top bar.
 */
@Composable
fun ProjectScreen(
    project: Project,
    model: CalendarModel,
    vm: PlannerViewModel,
    view: ViewState,
    drag: DragController,
    onOpenTask: (Task) -> Unit,
    onPlay: (Task) -> Unit,
    onOpenEntry: (TimeEntry) -> Unit,
    onOpenRoutine: (Routine) -> Unit,
    onNewRoutine: () -> Unit,
    onPlanBlock: () -> Unit,
    onStartTimer: () -> Unit,
    onSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val routines by vm.routines.collectAsState()
    val page = remember(project, routines.list, model.settings.projects) { PlaceViews.projectPage(project, routines.list, model.settings.projects) }
    var tab by rememberSaveable(project.id) { mutableStateOf(page.first) }
    if (tab !in page.tabs) tab = page.first
    val week by vm.weekBoard.collectAsState()
    val hour = stringResource(R.string.hour_short)
    val goal = remember(week, model.state, model.settings, model.now / 60_000) {
        if (!WeekGoal.has(project)) null else WeekGoal.week(
            model.settings, boardMinutes(week, model), model.data.events, TimePeriod(TimePeriod.Kind.WEEK), week.from, week.to, model.now, model.data.rangeFrom, model.data.rangeTo,
        ).rows[project.id]
    }
    androidx.compose.runtime.LaunchedEffect(project.id) { vm.loadWeekBoard() }
    val others = remember(model.settings.projects, project.id) { model.settings.projects.map { it.id }.filter { it != project.id }.toSet() + "" }
    Column(modifier) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (goal != null) GoalLine(goal, hexColor(project.color), hour)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onPlanBlock, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.EditCalendar, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.project_plan_block))
                }
                if (project.time != null || project.toggl != null) {
                    OutlinedButton(onClick = onStartTimer, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.project_start_timer))
                    }
                }
            }
        }
        if (page.tabs.size > 1) {
            PrimaryTabRow(selectedTabIndex = page.tabs.indexOf(tab).coerceAtLeast(0)) {
                page.tabs.forEach { t -> Tab(selected = t == tab, onClick = { tab = t }, text = { Text(stringResource(tabLabel(t))) }) }
            }
        }
        val body = Modifier.weight(1f).fillMaxWidth()
        when (tab) {
            PlaceViews.Tab.TASKS -> TasksPanel(
                model, drag, onOpenTask, onPlay, onSetup = onSetup, onRetry = vm::reload,
                filter = PanelTaskFilter(hidden = others), modifier = body, containerColor = MaterialTheme.colorScheme.surface,
                tileColor = MaterialTheme.colorScheme.surfaceContainer, draggable = false, bottomSpace = 88.dp,
                onComplete = { t, status -> vm.completeTask(t, status) }, canComplete = vm::canComplete, completeChoices = vm::completeChoices,
            )
            PlaceViews.Tab.ROUTINES -> RoutinesBoard(vm, model.settings, onSetup = onSetup, onOpen = onOpenRoutine, onNew = onNewRoutine, modifier = body, only = project)
            PlaceViews.Tab.TIME -> TimeBoard(model, vm, view.copy(timeHidden = others), onOpenEntry = onOpenEntry, onSetup = onSetup, modifier = body)
            PlaceViews.Tab.NOTES -> NotesTab(project, vm, model.zone, body)
            null -> Column(body.verticalScroll(rememberScrollState())) {
                to.wim.planner.ui.theme.EmptyState(Icons.Outlined.Description, stringResource(R.string.project_page_empty))
            }
        }
    }
}

/** Verslagen: the project's meeting notes from Notion, newest first; a tap opens one in Notion. */
@Composable
private fun NotesTab(project: Project, vm: PlannerViewModel, zone: java.time.ZoneId, modifier: Modifier) {
    val context = LocalContext.current
    val notes = project.notes ?: return
    var list by remember(project.id) { mutableStateOf<List<to.wim.planner.data.model.NoteChoice>?>(null) }
    androidx.compose.runtime.LaunchedEffect(project.id, notes.db) { list = runCatching { vm.repo.projectNotes(project.id) }.getOrDefault(emptyList()) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 88.dp)) {
        when {
            list == null -> to.wim.planner.ui.tasks.LoadingRows()
            list!!.isEmpty() -> to.wim.planner.ui.theme.EmptyState(Icons.Outlined.Description, stringResource(R.string.project_notes_none))
            else -> TileGroup {
                list!!.forEach { n ->
                    SettingRow(
                        n.title.ifBlank { "…" },
                        n.date?.let { to.wim.planner.ui.Format.dayMedium(to.wim.planner.data.model.Dates.dayOf(it, zone)) },
                        icon = Icons.Outlined.Description,
                        onClick = { context.openWeb("https://www.notion.so/" + n.id.replace("-", "")) },
                    )
                }
            }
        }
        TileGroup(modifier = Modifier.padding(top = 16.dp)) {
            SettingRow(
                notes.dbTitle.ifBlank { stringResource(R.string.project_notes_tab) },
                stringResource(R.string.project_notes_open),
                onClick = { context.openWeb("https://www.notion.so/" + notes.db.replace("-", "")) },
            )
        }
    }
}
