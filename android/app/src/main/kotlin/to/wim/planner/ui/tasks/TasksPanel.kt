package to.wim.planner.ui.tasks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.components.CompleteTaskDialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.shape.CircleShape
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Facets
import to.wim.planner.viewmodel.TasksGroup
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.Planning
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.PanelTaskFilter
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.DeadlineChip
import to.wim.planner.ui.components.PlanChip
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.SkeletonLine
import to.wim.planner.ui.theme.tileShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import to.wim.planner.ui.theme.loadingSemantics
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource

/**
 * Taken: every open task in one list, grouped by deadline (Te laat, per day, Volgende week, Later,
 * Zonder deadline); a planned task stays in its group with a small calendar mark, or per project
 * ([group]). [filter] holds Taken's own filters: projects, properties,
 * dates and complete tasks (these last, in Voltooid). While a task is dragged, this panel is the
 * "back to Taken" drop zone.
 */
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
) {
    val res = LocalResources.current
    val zone = model.zone
    val today = Dates.dayOf(model.now, zone)
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tasks = model.data.tasks.filter { TaskGrouping.inPanel(it, filter, today, model.settings.weekStart, zone) }
    val groups = TaskGrouping.group(tasks, today, model.settings.weekStart, model.settings.projects.map { it.id }) { false }
    // Per project: a block per project, its tasks in time order (Taken's own grouping, this device).
    val byProject = if (group == TasksGroup.PROJECT) Facets.tasksByProject(tasks, model.settings.projects, zone) else null
    val noProject = stringResource(R.string.time_no_project)
    val draggingPlanned = (drag.item as? DragItem.TaskItem)?.task?.let { !Planning.inTaken(it, model.now, zone) || it.ps != null } == true

    DisposableEffect(drag) {
        drag.register("taken") { p ->
            val c = coords[0]?.takeIf { it.isAttached } ?: return@register null
            val l = c.windowToLocal(p)
            if (l.x in 0f..c.size.width.toFloat() && l.y in 0f..c.size.height.toFloat()) DropHit.Taken else null
        }
        onDispose { drag.unregister("taken") }
    }

    Box(modifier.onGloballyPositioned { coords[0] = it }) {
        Column(Modifier.fillMaxSize()) {
            header()
            when {
                model.state.initial && model.state.loading -> LoadingRows()
                groups.isEmpty() -> EmptyTasks(model, onSetup, onRetry, filter.unplanned)
                byProject != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomSpace)) {
                    if (top != null) item(key = "top") { top() }
                    byProject.forEach { g ->
                        // A tap on the heading folds the project shut or open (this device; Windows: Tasks.jsx Bucket).
                        val foldKey = to.wim.planner.data.model.Fold.projectKey(g.projectId)
                        val shut = onFold != null && foldKey in folded
                        stickyHeader(key = "p:${g.projectId}") {
                            GroupHeader(
                                g.project?.name ?: noProject, g.tasks.size, late = false, color = containerColor, dot = hexColor(g.project?.color),
                                folded = shut, onFold = onFold?.let { f -> { s: Boolean -> f(foldKey, s) } },
                            )
                        }
                        if (!shut) itemsIndexed(g.tasks, key = { _, t -> "t:${t.id}" }) { i, t -> TaskRow(t, model, drag, onOpenTask, onPlay, draggable, tileColor, tileShape(i, g.tasks.size), onComplete.takeIf { canComplete(t) }, completeChoices, onPlan?.takeIf { canPlan(t) }) }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomSpace)) {
                    if (top != null) item(key = "top") { top() }
                    groups.forEach { g ->
                        val key = g.group.toString()
                        stickyHeader(key = "h:$key") {
                            GroupHeader(Format.group(res, g.group), g.open.size, late = g.group == DeadlineGroup.Late, color = containerColor)
                        }
                        itemsIndexed(g.open, key = { _, t -> "t:${t.id}" }) { i, t -> TaskRow(t, model, drag, onOpenTask, onPlay, draggable, tileColor, tileShape(i, g.open.size), onComplete.takeIf { canComplete(t) }, completeChoices, onPlan?.takeIf { canPlan(t) }) }
                    }
                }
            }
        }
        // Drop zone shown over the list while a planned task is dragged.
        if (draggingPlanned) {
            val over = drag.hit == DropHit.Taken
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
private fun EmptyTasks(model: CalendarModel, onSetup: () -> Unit, onRetry: () -> Unit, unplanned: Boolean) {
    val res = LocalResources.current
    when (TaskGrouping.emptyCase(model.settings.projects, model.state.errors.keys, unplanned)) {
        TaskGrouping.Empty.NO_SOURCE -> Column {
            EmptyState(
                Icons.Outlined.FolderOpen,
                stringResource(if (model.settings.projects.isEmpty()) R.string.tasks_no_projects else R.string.tasks_no_source),
            ) { Button(onClick = onSetup) { Text(stringResource(R.string.tasks_setup)) } }
        }
        TaskGrouping.Empty.ERROR -> Column {
            val errors = model.state.errors.filterKeys { it.startsWith("src:") }.values
            EmptyState(
                Icons.Outlined.ErrorOutline,
                stringResource(R.string.tasks_error),
                body = errors.joinToString("\n") { Format.loadError(res, it) },
            ) { Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) } }
        }
        TaskGrouping.Empty.ALL_PLANNED -> EmptyState(Icons.Outlined.EventAvailable, stringResource(R.string.tasks_all_planned))
        TaskGrouping.Empty.EMPTY -> EmptyState(Icons.Outlined.TaskAlt, stringResource(R.string.tasks_empty))
    }
}

/**
 * Group title with the number of open tasks in it; "Late" reads in the error colour. With [onFold]
 * (a project) a tap folds the group shut or open, a chevron at its end.
 */
@Composable
private fun GroupHeader(title: String, count: Int, late: Boolean, color: Color, dot: Color? = null, folded: Boolean = false, onFold: ((Boolean) -> Unit)? = null) {
    if (onFold != null) {
        Surface(color = color, modifier = Modifier.fillMaxWidth()) {
            to.wim.planner.ui.components.FoldTitle(
                title, folded, onFold, Modifier.padding(bottom = 4.dp), top = 8.dp,
                lead = dot?.let { d -> { ColorDot(d, size = 10) } },
                end = { if (count > 0) CountBadge(count, late) },
            )
        }
        return
    }
    // Same colour as the list behind it: the sticky header covers rows, it is not a band of its own.
    Surface(color = color, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                ColorDot(dot, size = 10)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (count > 0) {
                Spacer(Modifier.width(8.dp))
                CountBadge(count, late)
            }
        }
    }
}

/** The number of open tasks of a group, on a small pill. */
@Composable
private fun CountBadge(count: Int, late: Boolean) {
    Text(
        count.toString(),
        style = MaterialTheme.typography.labelMedium,
        color = if (late) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .background(if (late) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Still placeholder rows shaped like task rows while the first load runs. */
@Composable
private fun LoadingRows() {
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
private fun statusIcon(group: String) = when (group) {
    "in_progress", "custom" -> Icons.Outlined.Contrast
    "complete", "done", "closed" -> Icons.Outlined.TaskAlt
    else -> Icons.Outlined.RadioButtonUnchecked
}

/**
 * One task: status icon in the project colour, title, then project, deadline (error colour when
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
    val color = hexColor(project?.color)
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
        // The status circle; on an open task that can be ticked off, a 40dp tap target that asks first.
        val tick = onComplete?.takeIf { !t.done }
        val label = stringResource(R.string.task_complete_for, t.title)
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .then(if (tick != null) Modifier.clickable(role = Role.Button, onClickLabel = label) { askComplete = true }.semantics { contentDescription = label } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(statusIcon(t.statusGroup), if (tick != null) null else t.status, Modifier.size(20.dp), tint = color)
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (project != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(color, size = 8)
                    Spacer(Modifier.width(6.dp))
                    Text(project.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // The deadline and the planning as labels (Wim, 2026-12-12): the deadline coloured by the time
            // left, the planning neutral with its day and time; they wrap onto another line when they don't fit.
            if (t.deadline != null || plan != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                    DeadlineChip(t.deadlineFull ?: t.deadline, model.now, model.zone, done = t.done)
                    plan?.let {
                        PlanChip(Format.planned(t, it), Planning.plannedPast(t, Dates.dayOf(model.now, model.zone), model.zone))
                    }
                }
            }
        }
        if (onPlan != null) {
            IconButton(onClick = { onPlan(t) }) { Icon(Icons.Outlined.EditCalendar, stringResource(R.string.plan_for, t.title)) }
        }
        if (playable) {
            // The same plain icon button as Start on a Tijd row (docs/ui-rules.md).
            IconButton(onClick = { onPlay(t) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_start_for, t.title)) }
        }
    }
    if (askComplete && onComplete != null) {
        CompleteTaskDialog(t.title, onConfirm = { askComplete = false; onComplete(t, it) }, onDismiss = { askComplete = false }, choices = remember(t.id) { completeChoices(t) })
    }
}
