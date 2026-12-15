package to.wim.planner.ui.places

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.PlaceViews
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.calendar.LocalRoutineMoment
import to.wim.planner.ui.components.FoldTitle
import to.wim.planner.ui.components.GroupCount
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.routines.RoutineBadge
import to.wim.planner.ui.tasks.TaskRow
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.Tint
import to.wim.planner.ui.theme.tileShape
import to.wim.planner.viewmodel.PlannerViewModel

/** Vandaag's data (docs/redesign/step4-6.md 1.1) from what is loaded. */
@Composable
internal fun rememberToday(model: CalendarModel, vm: PlannerViewModel): PlaceViews.Today {
    val routines by vm.routines.collectAsState()
    val ready = vm.routinesReady()
    return remember(model.state, model.settings, model.now, model.calHidden, routines.list, routines.all, ready) {
        // The running timers (Planner's and Toggl's) and the recent entries (the Recent chips).
        val entries = (model.data.entries + model.data.recent + model.state.toggl).distinctBy { it.id }
        PlaceViews.today(
            model.now, ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, entries), model.state.membership,
            if (ready) routines.list else emptyList(), routines.all, model.settings, model.zone, model.calHidden,
        )
    }
}

/**
 * Vandaag (docs/redesign/step4-6.md section 4): the Nu card (the block or appointment going on with
 * its tasks, routine moments and timer; else the timer alone; else Hierna and two Recent chips),
 * then Straks, Nog te doen and Te laat (folded). Rows open the same panels as elsewhere.
 */
@Composable
fun TodayScreen(
    model: CalendarModel,
    vm: PlannerViewModel,
    drag: DragController,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onOpenEntry: (TimeEntry) -> Unit,
    onOpenRoutine: (Routine) -> Unit,
    onPlay: (Task) -> Unit,
    onRunning: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = rememberToday(model, vm)
    val openMoment = LocalRoutineMoment.current
    var lateOpen by rememberSaveable { mutableStateOf(false) }
    val complete = { t: Task, status: String? -> vm.completeTask(t, status) }
    LazyColumn(modifier, state = rememberLazyListState(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item(key = "now") {
            NowCard(today, model, vm, drag, onOpenEvent, onOpenTask, onOpenEntry, onPlay, onRunning)
        }
        if (today.allDay.isNotEmpty()) {
            item(key = "allday") {
                Text(
                    today.allDay.joinToString(" · ") { it.title },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (today.later.isNotEmpty()) {
            item(key = "later-title") { GroupHeading(stringResource(R.string.today_later), MaterialTheme.colorScheme.surface) }
            itemsIndexed(today.later, key = { _, it -> "l:" + it.item.key }) { i, it ->
                LaterRow(it, model, vm, drag, tileShape(i, today.later.size), onOpenEvent, onOpenTask, onPlay, openMoment)
            }
        }
        if (today.todo.isNotEmpty()) {
            item(key = "todo-title") { GroupHeading(stringResource(R.string.today_todo), MaterialTheme.colorScheme.surface, end = { GroupCount(today.todo.size) }) }
            itemsIndexed(today.todo, key = { _, it -> "d:" + (it.task?.id ?: it.routine?.id ?: it.moment?.id) }) { i, it ->
                val shape = tileShape(i, today.todo.size)
                when {
                    it.task != null -> TaskRow(it.task, model, drag, onOpenTask, onPlay, shape = shape, onComplete = complete, completeChoices = vm::completeChoices)
                    it.routine != null -> CountRow(it.routine, it.progress!!, shape, onOpenRoutine) { vm.tickRoutine(it.routine) }
                    it.moment != null -> MomentRow(it.moment, shape, { openMoment(it.moment) }) { vm.tickMoment(it.moment, "done") }
                }
            }
        }
        if (today.late.isNotEmpty()) {
            item(key = "late-title") {
                FoldTitle(stringResource(R.string.group_late), folded = !lateOpen, onFold = { lateOpen = !it }, end = { GroupCount(today.late.size, late = true) })
            }
            if (lateOpen) {
                itemsIndexed(today.late, key = { _, it -> "x:" + it.task.id }) { i, it ->
                    TaskRow(it.task, model, drag, onOpenTask, onPlay, shape = tileShape(i, today.late.size), onComplete = complete, completeChoices = vm::completeChoices)
                }
            }
        }
        if (today.now == null && today.later.isEmpty() && today.todo.isEmpty() && today.late.isEmpty() && today.idle?.next == null) {
            item(key = "empty") { EmptyState(Icons.Outlined.WbSunny, stringResource(R.string.today_empty)) }
        }
    }
}

/** The Nu card: tinted in the project's colour (visual.md rule 2). */
@Composable
private fun NowCard(
    today: PlaceViews.Today,
    model: CalendarModel,
    vm: PlannerViewModel,
    drag: DragController,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onOpenEntry: (TimeEntry) -> Unit,
    onPlay: (Task) -> Unit,
    onRunning: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val now = today.now
    val event = now?.item?.item?.event
    val projectColor = (now?.projectId ?: now?.timer?.projectId)?.let { model.settings.project(it)?.color }?.let { hexColor(it) }
    val color = projectColor ?: event?.let { model.eventColor(it) }
    Surface(
        color = if (color != null && now != null) Tint.fill(color, scheme.surface) else scheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (now == null) {
                // Hierna: the next item, and two Recent chips that restart a timer.
                Text(stringResource(R.string.today_next), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                val next = today.idle?.next
                if (next != null) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { next.item.event?.let(onOpenEvent) ?: next.item.task?.let(onOpenTask) }, verticalAlignment = Alignment.CenterVertically) {
                        Text(Format.time(next.start), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                        Spacer(Modifier.width(12.dp))
                        Text(next.item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(stringResource(R.string.today_nothing_next), style = MaterialTheme.typography.bodyMedium)
                }
                val recent = today.idle?.recent.orEmpty()
                if (recent.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        recent.forEach { e ->
                            val name = e.description.ifBlank { model.settings.project(e.projectId)?.name.orEmpty() }
                            AssistChip(
                                onClick = { if (e.readOnly) vm.startTogglTimer(e.projectId, e.description, from = e) else vm.restartEntry(e) },
                                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_restart), Modifier.size(18.dp)) },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.now).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onPrimary,
                    modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).background(scheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(8.dp))
                if (event != null) {
                    Icon(kindIcon(now.kind), null, Modifier.size(18.dp), tint = color?.let { Tint.shade(it, scheme.onSurface) } ?: scheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        event.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clickable(role = Role.Button) { onOpenEvent(event) },
                    )
                    Text(
                        stringResource(R.string.today_left, Format.duration((event.end - model.now) / Dates.MINUTE, stringResource(R.string.hour_short))),
                        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            now.tasks.forEachIndexed { i, t ->
                TaskRow(
                    t, model, drag, onOpenTask, onPlay, draggable = false, tileColor = scheme.surface.copy(alpha = 0.7f), shape = tileShape(i, now.tasks.size),
                    onComplete = { task, status -> vm.completeTask(task, status) }, completeChoices = vm::completeChoices,
                )
            }
            val openMoment = LocalRoutineMoment.current
            now.routines.forEach { m -> MomentRow(m, tileShape(0, 1), { openMoment(m) }) { vm.tickMoment(m, "done") } }
            now.timer?.let { TimerLine(it, model, vm, onOpenEntry) }
            if (today.runningCount > 1) {
                TextButton(onClick = onRunning, shapes = ButtonDefaults.shapes()) {
                    Text(pluralStringResource(R.plurals.today_timers_running, today.runningCount, today.runningCount))
                }
            }
        }
    }
    // A running timer that is not this block's: its own Nu card under it.
    val other = today.timer?.takeIf { now?.timer == null && now?.kind != PlaceViews.Kind.TIMER && now != null }
    if (other != null) {
        Surface(color = scheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Box(Modifier.padding(16.dp)) { TimerLine(other, model, vm, onOpenEntry) }
        }
    }
}

/** The running timer inside the Nu card: its name, the live clock and Stop; a tap opens it. */
@Composable
private fun TimerLine(run: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onOpen: (TimeEntry) -> Unit) {
    val tick by vm.now.collectAsState()
    val project = model.settings.project(run.projectId)
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClickLabel = stringResource(R.string.action_edit)) { onOpen(run) }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(TimeTracking.clock(tick - run.start), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(run.description.ifBlank { project?.name.orEmpty() }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilledIconButton(onClick = { if (Toggl.togglId(run.id) != null) vm.stopTogglTimer(run) else vm.stopTimer(run) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop)) }
    }
}

private fun kindIcon(k: PlaceViews.Kind) = when (k) {
    PlaceViews.Kind.BLOCK -> Icons.AutoMirrored.Outlined.ListAlt
    PlaceViews.Kind.MEETING -> Icons.Outlined.Groups
    else -> Icons.Outlined.Event
}

/** A row of Straks: its time, then a routine moment, a task or an event (a block with its tasks). */
@Composable
private fun LaterRow(
    it: PlaceViews.Item,
    model: CalendarModel,
    vm: PlannerViewModel,
    drag: DragController,
    shape: androidx.compose.ui.graphics.Shape,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onPlay: (Task) -> Unit,
    openMoment: (CalMoment) -> Unit,
) {
    val m = it.item.routine
    val t = it.item.task
    val e = it.item.event
    when {
        m != null -> MomentRow(m, shape, { openMoment(m) }) { vm.tickMoment(m, "done") }
        t != null -> TaskRow(t, model, drag, onOpenTask, onPlay, shape = shape, onComplete = { task, status -> vm.completeTask(task, status) }, completeChoices = vm::completeChoices)
        e != null -> {
            val color = model.eventColor(e)
            val scheme = MaterialTheme.colorScheme
            val tasks = it.item.tasks.count { x -> !x.done }
            val until = stringResource(R.string.today_until, Format.time(e.end))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(scheme.surfaceContainerHigh).heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { onOpenEvent(e) }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(Format.time(e.start), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = scheme.onSurfaceVariant, modifier = Modifier.width(48.dp))
                Box(Modifier.size(40.dp).clip(CircleShape).background(Tint.circle(color, scheme.surface)), contentAlignment = Alignment.Center) {
                    Icon(kindIcon(it.kind), null, tint = Tint.shade(color, scheme.onSurface))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (tasks > 0) pluralStringResource(R.plurals.today_block_tasks, tasks, tasks) + " · " + until else until,
                        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1,
                    )
                }
            }
            // A block's routine moments, as in the calendar.
            it.routines.forEach { r -> MomentRow(r, tileShape(1, 2), { openMoment(r) }) { vm.tickMoment(r, "done") } }
        }
    }
}

/** A routine moment: its icon in a round tint, its name and time, Gedaan. */
@Composable
private fun MomentRow(m: CalMoment, shape: androidx.compose.ui.graphics.Shape, onOpen: () -> Unit, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(scheme.surfaceContainerHigh).heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(m.time ?: "", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = scheme.onSurfaceVariant, modifier = Modifier.width(48.dp))
        RoutineBadge(m.routine)
        Spacer(Modifier.width(16.dp))
        Text(m.routine.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = onDone, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.routine_done))
        }
    }
}

/** A count routine still behind: its progress ("3 van 8") and +1. */
@Composable
private fun CountRow(r: Routine, p: to.wim.planner.data.model.CountProgress, shape: androidx.compose.ui.graphics.Shape, onOpen: (Routine) -> Unit, onPlus: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(scheme.surfaceContainerHigh).heightIn(min = 64.dp)
            .clickable(role = Role.Button) { onOpen(r) }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoutineBadge(r)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.routine_progress, p.done, p.target), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        val label = stringResource(R.string.routine_plus_one_label, r.name)
        OutlinedButton(onClick = onPlus, shapes = ButtonDefaults.shapes(), modifier = Modifier.semantics { contentDescription = label }) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Text("1")
        }
    }
}
