package to.wim.planner.ui.places

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.GoalRow
import to.wim.planner.data.model.PlaceViews
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.WeekGoal
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.GroupCount
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.routines.RoutineBadge
import to.wim.planner.ui.routines.repeatText
import to.wim.planner.ui.tasks.TaskRow
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.Tint
import to.wim.planner.ui.theme.tileShape
import to.wim.planner.ui.time.GoalLine
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.TimeBoard
import to.wim.planner.viewmodel.ViewState
import java.time.LocalDate

/** Tracked minutes per project of a loaded [board] (the week of the weekly goals), whatever the filters say. */
internal fun boardMinutes(board: TimeBoard, model: CalendarModel): Map<String, Long> {
    val byId = LinkedHashMap<String, to.wim.planner.data.model.TimeEntry>()
    board.entries.forEach { byId[it.id] = it }
    (model.data.entries + model.state.toggl).forEach { e -> if (e.id in byId || e.running || e.start in board.from until board.to) byId[e.id] = e }
    return TimePeriods.columns(byId.values.toList(), model.settings.projects, emptySet(), board.from, board.to, model.now)
        .columns.mapNotNull { c -> c.project?.let { it.id to c.minutes } }.toMap()
}

/** Te plannen's groups (docs/redesign/step4-6.md 1.2): routines counted over the [days] the calendar shows, from today on (as the PC). */
@Composable
fun rememberPlanGroups(model: CalendarModel, vm: PlannerViewModel, view: ViewState, days: List<LocalDate>): List<PlaceViews.PlanGroup> {
    val week by vm.weekBoard.collectAsState()
    val routines by vm.routines.collectAsState()
    LaunchedEffect(model.data.recent, model.settings.weekStart) { vm.loadWeekBoard(force = true) }
    val ready = vm.routinesReady()
    val minutes = remember(week, model.data.entries, model.state.toggl, model.now) { boardMinutes(week, model) }
    return remember(model.data.tasks, routines.list, routines.all, model.settings, view.planFilter, view.planShowPlanned, minutes, model.data.events, days, model.now / 60_000) {
        val from = days.minOrNull() ?: Dates.dayOf(model.now, model.zone)
        val to = (days.maxOrNull() ?: from).plusDays(1)
        PlaceViews.toPlan(
            model.now, model.data.tasks.filter { !it.calendarOnly }, if (ready) routines.list else emptyList(), routines.all, model.settings, model.zone,
            from, to, view.planShowPlanned, view.planFilter, minutes, model.data.events, model.data.rangeFrom, model.data.rangeTo,
        )
    }
}

/** How many things Te plannen holds (the count in its title). */
internal fun planCount(groups: List<PlaceViews.PlanGroup>): Int = groups.sumOf { it.tasks.size + it.routines.size }

/**
 * Te plannen (docs/redesign/step4-6.md section 3): one list grouped by project, each with its
 * weekly-goal bar (held and dragged onto the calendar it becomes a block of the project), its
 * tasks still to plan and its routines still to plan this week, then Zonder project. A planned
 * task or routine dropped back here leaves the calendar. [header]: the sheet's title row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlanSheet(
    model: CalendarModel,
    vm: PlannerViewModel,
    groups: List<PlaceViews.PlanGroup>,
    drag: DragController,
    onOpenTask: (Task) -> Unit,
    onPlanTask: (Task) -> Unit,
    onPlay: (Task) -> Unit,
    onOpenRoutine: (Routine) -> Unit,
    onPlanRoutine: (Routine) -> Unit,
    onPlanProject: (Project) -> Unit,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // A planned task or routine dropped back on the sheet leaves the calendar.
    DisposableEffect(drag) {
        val hit = { p: androidx.compose.ui.geometry.Offset ->
            val c = coords[0]?.takeIf { it.isAttached }
            val l = c?.windowToLocal(p)
            if (c == null || l == null || l.x !in 0f..c.size.width.toFloat() || l.y !in 0f..c.size.height.toFloat()) null
            else when (drag.item) {
                is DragItem.TaskItem -> DropHit.Taken
                is DragItem.RoutineItem -> DropHit.Routines
                else -> null
            }
        }
        drag.register("taken", hit)
        drag.register("routines", hit)
        onDispose {
            drag.unregister("taken")
            drag.unregister("routines")
        }
    }
    val hour = stringResource(R.string.hour_short)
    val noProject = stringResource(R.string.time_no_project)
    Column(modifier.onGloballyPositioned { coords[0] = it }) {
        header()
        if (groups.isEmpty()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                EmptyState(Icons.Outlined.EventAvailable, stringResource(R.string.plan_nothing))
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            groups.forEach { g ->
                item(key = "p:" + g.key, contentType = "project") {
                    ProjectHead(g.project, g.goal, noProject, g.routines.size, hour, drag, onPlanProject)
                }
                itemsIndexed(g.tasks, key = { _, t -> "t:" + g.key + ":" + t.id }, contentType = { _, _ -> "task" }) { i, t ->
                    TaskRow(
                        t, model, drag, onOpenTask, onPlay, shape = tileShape(i, g.tasks.size + g.routines.size),
                        onComplete = { task, status -> vm.completeTask(task, status) }, completeChoices = vm::completeChoices,
                        onPlan = onPlanTask.takeIf { vm.repo.planAccess(t) != to.wim.planner.data.model.GtaskTimes.Access.NONE },
                    )
                }
                itemsIndexed(g.routines, key = { _, r -> "r:" + g.key + ":" + r.routine.id }, contentType = { _, _ -> "routine" }) { i, r ->
                    PlanRoutineRow(r, drag, tileShape(g.tasks.size + i, g.tasks.size + g.routines.size), onOpenRoutine, onPlanRoutine)
                }
            }
        }
    }
}

/**
 * A project's heading in Te plannen: its colour, name and weekly goal (tracked solid, planned
 * striped). Held and dragged onto the calendar it makes a block of the project; the calendar button
 * opens a new appointment with the project. Zonder project ([p] null) is only a heading.
 */
@Composable
private fun ProjectHead(p: Project?, goal: GoalRow?, noProject: String, routines: Int, hour: String, drag: DragController, onPlan: (Project) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color = p?.let { hexColor(it.color) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (color != null) Tint.fill(color, scheme.surface, 0.6f) else scheme.surfaceContainerHigh)
            .heightIn(min = 56.dp)
            .then(if (p != null) Modifier.dragSource(drag, onHold = {}) { DragItem.ProjectItem(p, WeekGoal.dragSlotMinutes(goal)) } else Modifier)
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (p != null) Icon(Icons.Rounded.DragIndicator, null, Modifier.size(20.dp), tint = scheme.outline)
        }
        Spacer(Modifier.width(8.dp))
        if (color != null) ColorDot(color, size = 12)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(p?.name ?: noProject, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when {
                goal != null && color != null -> GoalLine(goal, color, hour)
                routines > 0 -> Text(pluralStringResource(R.plurals.plan_routines_left, routines, routines), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        if (p != null) {
            val label = stringResource(R.string.block_plan_for, p.name)
            IconTooltip(label) { IconButton(onClick = { onPlan(p) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.EditCalendar, contentDescription = label) } }
        }
    }
}

/** A routine still to plan, as a task's row: drag handle, its icon, name, what is left, the calendar button. */
@Composable
private fun PlanRoutineRow(item: PlaceViews.PlanRoutine, drag: DragController, shape: androidx.compose.ui.graphics.Shape, onOpen: (Routine) -> Unit, onPlan: (Routine) -> Unit) {
    val r = item.routine
    val left = when {
        r.isCount -> stringResource(R.string.plan_routine_left, item.left)
        item.days.isNotEmpty() -> item.days.joinToString(", ") { Format.dayShort(LocalDate.parse(it)) }
        else -> ""
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(min = 64.dp)
            .clickable(role = Role.Button) { onOpen(r) }
            .dragSource(drag) { DragItem.RoutineItem(r, null) }
            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.DragIndicator, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(6.dp))
        RoutineBadge(r)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(repeatText(r), left).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconTooltip(stringResource(R.string.plan_for, r.name)) { IconButton(onClick = { onPlan(r) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.EditCalendar, contentDescription = stringResource(R.string.plan_for, r.name)) } }
    }
}

/** The sheet's title row: "Te plannen" with its count, the filter; a tap switches between peek and half. */
@Composable
fun PlanSheetHead(count: Int, filterOn: Boolean, onToggle: () -> Unit, onFilter: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = stringResource(R.string.plan_sheet_toggle), onClick = onToggle).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.plan_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        GroupCount(count)
        Spacer(Modifier.weight(1f))
        FilterIconButton(filterOn, stringResource(R.string.plan_filter), onFilter)
    }
}

/** A filter button with a dot while the filter leaves anything out. */
@Composable
internal fun FilterIconButton(on: Boolean, label: String, onClick: () -> Unit) {
    IconTooltip(label) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            androidx.compose.material3.BadgedBox(badge = { if (on) androidx.compose.material3.Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
                Icon(Icons.Outlined.FilterList, contentDescription = if (on) label + ", " + stringResource(R.string.filter_active) else label)
            }
        }
    }
}
