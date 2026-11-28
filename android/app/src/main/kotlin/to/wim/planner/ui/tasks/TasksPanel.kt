package to.wim.planner.ui.tasks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.KeyboardReturn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import java.time.LocalDate

/**
 * Taken: open tasks grouped by deadline (Te laat, per day, Volgende week, Later, Zonder
 * deadline); planned ones collapse behind "N ingepland". While a task is dragged, this panel
 * is the "back to Taken" drop zone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TasksPanel(
    model: CalendarModel,
    lastDay: LocalDate,
    drag: DragController,
    onOpenTask: (Task) -> Unit,
    onPlay: (Task) -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val res = LocalResources.current
    val zone = model.zone
    val today = Dates.dayOf(model.now, zone)
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tasks = model.data.tasks.filter { model.taskVisible(it) }
    val groups = TaskGrouping.group(tasks, today, lastDay, model.settings.weekStart, model.settings.projects.map { it.id }) {
        !Planning.inTaken(it, model.now, zone)
    }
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
                model.state.initial && model.state.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                model.settings.projects.isEmpty() -> Empty(stringResource(R.string.tasks_no_projects))
                groups.isEmpty() -> Empty(stringResource(R.string.tasks_empty))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        TextButton(onClick = onQuickAdd, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.quick_add_task))
                        }
                    }
                    groups.forEach { g ->
                        val key = g.group.toString()
                        stickyHeader(key = "h:$key") {
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    Format.group(res, g.group, today),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (g.group == DeadlineGroup.Late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                        items(g.open, key = { "t:${it.id}" }) { t -> TaskRow(t, model, drag, onOpenTask, onPlay) }
                        if (g.planned.isNotEmpty()) {
                            val open = expanded[key] == true
                            item(key = "p:$key") {
                                TextButton(onClick = { expanded[key] = !open }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                                    Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(pluralStringResource(R.plurals.tasks_planned, g.planned.size, g.planned.size))
                                }
                            }
                            if (open) items(g.planned, key = { "tp:${it.id}" }) { t -> TaskRow(t, model, drag, onOpenTask, onPlay) }
                        }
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
                    Icon(Icons.Outlined.KeyboardReturn, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.drop_to_tasks), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
}

/** Card: project colour bar and name, title, deadline; play starts a timer for the task. */
@Composable
fun TaskRow(t: Task, model: CalendarModel, drag: DragController, onOpenTask: (Task) -> Unit, onPlay: (Task) -> Unit) {
    val project = model.settings.project(t.projectId)
    val color = hexColor(project?.color)
    val plan = Planning.planOf(t, model.zone)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable { onOpenTask(t) }
            .dragSource(drag) { DragItem.TaskItem(t, model.state.membership.hostOf[t.id]) }
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().heightIn(min = 36.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val bits = listOfNotNull(
                project?.name,
                t.deadline?.let { stringResource(R.string.deadline_short, Format.value(t.deadlineFull ?: it)) },
                plan?.let { if (it.allDay) Format.dayMedium(Dates.dayOf(it.start, model.zone)) else Format.dayMedium(Dates.dayOf(it.start, model.zone)) + " " + Format.time(it.start) },
            )
            Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (project?.time?.ready == true) {
            IconButton(onClick = { onPlay(t) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_start_for, t.title)) }
        }
    }
}
