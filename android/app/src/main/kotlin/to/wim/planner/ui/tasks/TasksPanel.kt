package to.wim.planner.ui.tasks

import to.wim.planner.viewmodel.PanelFilter

import to.wim.planner.ui.calendar.RoutineRow
import to.wim.planner.data.model.TodoList
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.Routine
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.ui.components.TickCircle
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.CompleteTaskDialog
import to.wim.planner.ui.components.DeadlineChip
import to.wim.planner.ui.components.GroupCount
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.PlanChip
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.SkeletonLine
import to.wim.planner.ui.theme.loadingSemantics
import to.wim.planner.ui.theme.tileShape
import to.wim.planner.viewmodel.TasksGroup

/**
 * Taken: every open task in one list, grouped by deadline (Te laat, per day, Volgende week, Later,
 * Zonder deadline); a planned task stays in its group with a small calendar mark, or per project
 * ([group]). [filter] holds Taken's own filters: projects, properties,
 * dates and complete tasks (these last, in Voltooid). While a task is dragged, this panel is the
 * "back to Taken" drop zone.
 */
/** The routines [TasksPanel] shows with the tasks, and what places and opens them. */
class TodoRoutines(
    val list: List<Routine>,
    val logs: List<to.wim.planner.data.model.RoutineLog>,
    val now: java.time.LocalDateTime,
    val order: to.wim.planner.data.model.RoutineOrder,
    val onOpen: (Routine) -> Unit,
    val onPlan: (Routine) -> Unit,
    /** Ticks [Routine] off ("done", or +1 for a count routine) or skips its next moment ("skipped"). */
    val onTick: (Routine, String) -> Unit = { _, _ -> },
    val weekStart: Int = 1,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TasksPanel(
    model: CalendarModel,
    drag: DragController,
    onOpenTask: (Task) -> Unit,
    onPlay: (Task) -> Unit,
    onSetup: () -> Unit,
    onRetry: () -> Unit,
    filter: PanelTaskFilter,
    /** "Clear filters" when the filter hides every task. */
    onClearFilter: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    group: TasksGroup = TasksGroup.DEADLINE,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    /** The task rows are tiles in this colour, a step off [containerColor]. */
    tileColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    header: @Composable () -> Unit = {},
    /** False on the Taken tab: there is no calendar to drag a task to. */
    draggable: Boolean = true,
    /** Room under the last row, for a "+" button that floats over the list. */
    bottomSpace: Dp = 0.dp,
    /** Ticks a task off after "Taak voltooien?" (the status circle); null: the circle is only a mark. */
    onComplete: ((Task, String?) -> Unit)? = null,
    canComplete: (Task) -> Boolean = { false },
    /** The statuses "Taak voltooien?" asks to choose from (a Notion database without "Status bij voltooien"). */
    completeChoices: (Task) -> List<String> = { emptyList() },
    /** The calendar button next to the calendar: opens the task with its planning picker; null: none. */
    onPlan: ((Task) -> Unit)? = null,
    /** Whether Planner can change a task's planning (no calendar button where it can't). */
    canPlan: (Task) -> Boolean = { true },
    /** The first row of the list, scrolling with it (the Taken tab's summary, [TaskOverview]). */
    top: (@Composable () -> Unit)? = null,
    /** Per project: the groups folded shut on this device ([to.wim.planner.data.model.Fold.projectKey]) and how to fold one. */
    folded: Set<String> = emptySet(),
    onFold: ((String, Boolean) -> Unit)? = null,
    /** The list's scroll position (the Taken tab's "+" shrinks while it is scrolled down). */
    listState: LazyListState = rememberLazyListState(),
    /** Per project: its weekly goal, shown under the project's heading when grouped per project. */
    goals: Map<String, to.wim.planner.data.model.GoalRow> = emptyMap(),
    /** The routines in the same list (Wim, 2026-12-15: one list of tasks and routines); null: tasks only. */
    routines: TodoRoutines? = null,
    /** False when the list shows only routines. */
    showTasks: Boolean = true,
    /** The drawer's filter: projects ("p:"), task databases ("s:") and routine categories ("rc:") left out ([PanelFilter]). */
    drawerHidden: Set<String> = emptySet(),
    /** The one project whose tasks and routines show, chosen with its chip in the drawer; null: all of them. */
    onlyProject: String? = null,
) {
    val res = LocalResources.current
    val zone = model.zone
    val today = Dates.dayOf(model.now, zone)
    // Another project chosen, or none: from the top, where the late tasks are.
    var listedProject by remember { mutableStateOf(onlyProject) }
    LaunchedEffect(onlyProject) {
        if (onlyProject != listedProject) {
            listedProject = onlyProject
            listState.scrollToItem(0)
        }
    }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tasks = if (!showTasks) emptyList() else model.data.tasks.filter { TaskGrouping.inPanel(it, filter, today, model.settings.weekStart, zone) && PanelFilter.itemShown(drawerHidden, it.projectId, it.sourceKey) && PanelFilter.projectChosen(onlyProject, it.projectId) }
    val groups = TaskGrouping.group(tasks, today, model.settings.weekStart, model.settings.projects.map { it.id }) { false }
    // The routines in the same list: by their period, or under the project that holds their category.
    val routineList = routines?.list?.filter { !it.paused && PanelFilter.routineShown(drawerHidden, it.category) && PanelFilter.itemShown(drawerHidden, it.projectId) && PanelFilter.projectChosen(onlyProject, it.projectId) }.orEmpty()
    val whenGroups = remember(groups, routineList, routines?.logs, routines?.now, routines?.order, today) {
        TodoList.byWhen(groups, if (routines == null || routineList.isEmpty()) emptyList() else Routines.planSections(routineList, routines.logs, false, routines.now, model.settings.weekStart, routines.order), today, model.settings.weekStart)
    }
    // Per project: a block per project, its tasks in time order (Taken's own grouping, this device).
    val byProject = if (group == TasksGroup.PROJECT) TodoList.byProject(Facets.tasksByProject(tasks, model.settings.projects, zone), routineList, model.settings.projects) else null
    val noProject = stringResource(R.string.time_no_project)
    val draggingPlanned = (drag.item as? DragItem.TaskItem)?.task?.let { !Planning.inTaken(it, model.now, zone) || it.ps != null } == true ||
        (routines != null && (drag.item as? DragItem.RoutineItem)?.moment?.log?.state == "planned")

    // Only the list beside the calendar takes drops. The Taken tab stays built (not shown) once it
    // was opened, with its last place covering the whole screen: as a target it took every drop
    // there, so nothing landed in the calendar any more (Wim, 2026-12-17).
    if (draggable) DisposableEffect(drag, routines != null) {
        val target: (Offset) -> DropHit? = { p ->
            val c = coords[0]?.takeIf { it.isAttached }
            if (c == null) null else {
                val l = c.windowToLocal(p)
                // A planned routine dropped here leaves the calendar, as on the Routines list.
                val hit = if (routines != null && drag.item is DragItem.RoutineItem) DropHit.Routines else DropHit.Taken
                if (l.x in 0f..c.size.width.toFloat() && l.y in 0f..c.size.height.toFloat()) hit else null
            }
        }
        drag.register("taken", target)
        onDispose { drag.unregister("taken", target) }
    }
    val routineRow: @Composable (Routine, Int, Int) -> Unit = { r, i, n ->
        routines?.let {
            // Nothing due today: its icon without the circle, as there is nothing to tick (Wim, 2026-12-27).
            val tick = Routines.tickState(r, it.logs, it.now, it.weekStart).takeIf { s -> s.canTick || s.done }
            val planned = remember(r, it.logs, today) { Routines.plannedAhead(r, it.logs, today, 1).firstOrNull() }
            RoutineRow(r, drag, tileShape(i, n), it.onOpen, it.onPlan, draggable = draggable, tileColor = tileColor, tick = tick, onTick = it.onTick, planned = planned)
        }
    }

    Box(modifier.onGloballyPositioned { coords[0] = it }) {
        Column(Modifier.fillMaxSize()) {
            header()
            when {
                model.state.initial && model.state.loading -> LoadingRows()
                whenGroups.isEmpty() -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomSpace)) {
                    if (top != null) item(key = "top") { top() }
                    item(key = "empty") { EmptyTasks(model, onSetup, onRetry, filter, onClearFilter, drawerHidden.isNotEmpty() || onlyProject != null) }
                }
                byProject != null -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomSpace)) {
                    if (top != null) item(key = "top") { top() }
                    byProject.forEach { g ->
                        // A tap on the heading folds the project shut or open (this device; Windows: Tasks.jsx Bucket).
                        val foldKey = to.wim.planner.data.model.Fold.projectKey(g.projectId)
                        val shut = onFold != null && foldKey in folded
                        val n = g.tasks.size + g.routines.size
                        stickyHeader(key = "p:${g.projectId}") {
                            GroupHeader(
                                g.project?.name ?: noProject, n, late = false, color = containerColor, dot = hexColor(g.project?.color),
                                folded = shut, onFold = onFold?.let { f -> { s: Boolean -> f(foldKey, s) } },
                            )
                        }
                        // The project's weekly goal under its heading (Wim, 2026-12-15): how far this week is.
                        goals[g.projectId]?.let { goal ->
                            item(key = "g:${g.projectId}") {
                                to.wim.planner.ui.time.GoalLine(goal, hexColor(g.project?.color), stringResource(R.string.hour_short), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
                            }
                        }
                        if (!shut) {
                            itemsIndexed(g.tasks, key = { _, t -> "t:${t.id}" }) { i, t -> TaskRow(t, model, drag, onOpenTask, onPlay, draggable, tileColor, tileShape(i, n), onComplete.takeIf { canComplete(t) }, completeChoices, onPlan?.takeIf { canPlan(t) }) }
                            itemsIndexed(g.routines, key = { _, r -> "r:${g.projectId}:${r.id.orEmpty()}" }) { i, r -> routineRow(r, g.tasks.size + i, n) }
                        }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomSpace)) {
                    if (top != null) item(key = "top") { top() }
                    whenGroups.forEach { g ->
                        val key = g.group.toString()
                        val n = g.tasks.size + g.routines.size
                        stickyHeader(key = "h:$key") {
                            GroupHeader(Format.group(res, g.group), n, late = g.group == DeadlineGroup.Late, color = containerColor)
                        }
                        itemsIndexed(g.tasks, key = { _, t -> "t:${t.id}" }) { i, t -> TaskRow(t, model, drag, onOpenTask, onPlay, draggable, tileColor, tileShape(i, n), onComplete.takeIf { canComplete(t) }, completeChoices, onPlan?.takeIf { canPlan(t) }) }
                        itemsIndexed(g.routines, key = { _, r -> "r:$key:${r.id.orEmpty()}" }) { i, r -> routineRow(r, g.tasks.size + i, n) }
                    }
                }
            }
        }
        // Drop zone shown over the list while a planned task is dragged.
        if (draggingPlanned) {
            val over by remember(drag) { androidx.compose.runtime.derivedStateOf { drag.hit == DropHit.Taken || drag.hit == DropHit.Routines } }
            Box(
                Modifier.matchParentSize().padding(8.dp)
                    .background(if (over) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardReturn, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.drop_to_tasks), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

/**
 * Nothing in Taken, with one action for why: no task source (set up projects), a source that
 * failed to load (retry) or truly nothing open. A new task is made with "+".
 */
@Composable
private fun EmptyTasks(model: CalendarModel, onSetup: () -> Unit, onRetry: () -> Unit, filter: PanelTaskFilter, onClearFilter: (() -> Unit)?, drawerFiltered: Boolean) {
    val res = LocalResources.current
    when (TaskGrouping.emptyCase(model.settings.projects, model.state.errors.keys, filter.unplanned, filtered = filter.active(model.settings.projects.map { it.id }) || drawerFiltered)) {
        TaskGrouping.Empty.NO_SOURCE -> Column {
            EmptyState(
                Icons.Outlined.FolderOpen,
                stringResource(if (model.settings.projects.isEmpty()) R.string.tasks_no_projects else R.string.tasks_no_source),
            ) { Button(onClick = onSetup, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.tasks_setup)) } }
        }
        TaskGrouping.Empty.ERROR -> Column {
            val errors = model.state.errors.filterKeys { it.startsWith("src:") }.values
            EmptyState(
                Icons.Outlined.ErrorOutline,
                stringResource(R.string.tasks_error),
                body = errors.joinToString("\n") { Format.loadError(res, it) },
            ) { Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_retry)) } }
        }
        TaskGrouping.Empty.FILTERED -> EmptyState(
            Icons.Outlined.FilterList,
            stringResource(R.string.tasks_filtered),
            actions = onClearFilter?.let { clear -> { OutlinedButton(onClick = clear, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.filter_clear)) } } },
        )
        TaskGrouping.Empty.ALL_PLANNED -> EmptyState(Icons.Outlined.EventAvailable, stringResource(R.string.tasks_all_planned))
        TaskGrouping.Empty.EMPTY -> EmptyState(Icons.Outlined.TaskAlt, stringResource(R.string.tasks_empty))
    }
}

/**
 * Group title with the number of open tasks in it; "Late" reads in the error colour. With [onFold]
 * (a project) a tap folds the group shut or open, a chevron at its end. The shared [GroupHeading],
 * as Routines and Tijd.
 */
@Composable
private fun GroupHeader(title: String, count: Int, late: Boolean, color: Color, dot: Color? = null, folded: Boolean = false, onFold: ((Boolean) -> Unit)? = null) {
    GroupHeading(title, color, late = late, dot = dot, folded = folded, onFold = onFold, end = { if (count > 0) GroupCount(count, late) })
}

/** Still placeholder rows shaped like task rows while the first load runs (also Routines and Tijd). */
@Composable
internal fun LoadingRows() {
    val label = stringResource(R.string.loading)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).loadingSemantics(label)) {
        repeat(4) { i ->
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonLine(if (i % 2 == 0) 220.dp else 170.dp)
                    SkeletonLine(120.dp, height = 10.dp)
                }
            }
        }
    }
}

/** The status icon by status group: open, busy or done. */

/**
 * One task: status icon in the project colour, title, then project (with ClickUp's list), deadline (error colour when
 * late) and planning; play starts a timer for the task.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskRow(
    t: Task,
    model: CalendarModel,
    drag: DragController,
    onOpenTask: (Task) -> Unit,
    onPlay: (Task) -> Unit,
    draggable: Boolean = true,
    tileColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: Shape = tileShape(0, 1),
    /** The status circle ticks the task off, after "Taak voltooien?" (Wim, 2026-12-06). */
    onComplete: ((Task, String?) -> Unit)? = null,
    completeChoices: (Task) -> List<String> = { emptyList() },
    /** The calendar button (Inplannen): opens the task with its planning picker, as a routine's row. */
    onPlan: ((Task) -> Unit)? = null,
) {
    val project = model.settings.project(t.projectId)
    var askComplete by remember { mutableStateOf(false) }
    val color = model.taskColor(t)
    val plan = Planning.planOf(t, model.zone)
    val playable = project?.time?.ready == true
    Row(
        // A tile: 16dp from the edges, a 2dp gap to the next row of its group.
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(tileColor).heightIn(min = 64.dp)
            .clickable { onOpenTask(t) }
            .then(if (draggable) Modifier.dragSource(drag) { DragItem.TaskItem(t, model.state.membership.hostOf[t.id]) } else Modifier)
            .padding(start = 4.dp, end = if (playable || onPlan != null) 8.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Shows the row can be dragged (press and hold) onto the calendar.
        if (draggable) {
            Icon(Icons.Rounded.DragIndicator, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
        } else {
            Spacer(Modifier.width(2.dp))
        }
        // The tick circle, the same for tasks and routines (Wim, 2026-12-16): empty to do, half in progress,
        // filled with a check when done; on an open task a tap asks first ("Taak voltooien?").
        val tick = onComplete?.takeIf { !t.done }
        TickCircle(
            color = color,
            progress = if (t.statusGroup == "in_progress" || t.statusGroup == "custom") 0.5f else 0f,
            done = t.done,
            label = stringResource(R.string.task_complete_for, t.title),
            state = t.status.orEmpty(),
            onClick = if (tick != null) ({ askComplete = true }) else null,
        )
        Spacer(Modifier.width(2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // One meta line, as a routine's row (Wim, 2026-12-16): the project, then the deadline (coloured by
            // the time left) and the planning labels; they only wrap when the line is too narrow.
            if (project != null || t.deadline != null || plan != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (project != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(color, size = 8)
                            Spacer(Modifier.width(6.dp))
                            Text(t.placeName(project.name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    DeadlineChip(t.deadlineFull ?: t.deadline, model.now, model.zone, done = t.done)
                    plan?.let {
                        PlanChip(Format.planned(t, it), Planning.plannedPast(t, Dates.dayOf(model.now, model.zone), model.zone))
                    }
                }
            }
        }
        if (onPlan != null) {
            IconTooltip(stringResource(R.string.plan_for, t.title)) { IconButton(onClick = { onPlan(t) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.EditCalendar, contentDescription = stringResource(R.string.plan_for, t.title)) } }
        }
        if (playable) {
            // The same plain icon button as Start on a Tijd row (docs/ui-rules.md).
            IconTooltip(stringResource(R.string.timer_start_for, t.title)) { IconButton(onClick = { onPlay(t) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.timer_start_for, t.title)) } }
        }
    }
    if (askComplete && onComplete != null) {
        CompleteTaskDialog(t.title, onConfirm = { askComplete = false; onComplete(t, it) }, onDismiss = { askComplete = false }, choices = remember(t.id) { completeChoices(t) })
    }
}
