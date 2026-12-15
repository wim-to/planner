package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.ui.components.GroupCount
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.routines.repeatText
import to.wim.planner.ui.routines.stateName
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.tileShape
import to.wim.planner.watch.RoutineIcons

/**
 * What a tap on a routine moment in the calendar does: MainScreen opens the routine with that moment
 * in its planning card, as a task's tap opens the task. A CompositionLocal, so every view draws
 * moments without passing the callback through each layer.
 */
val LocalRoutineMoment = staticCompositionLocalOf<(CalMoment) -> Unit> { {} }

/**
 * A routine moment in the calendar: a pill with the routine's icon, name, optional time and a
 * state mark (a symbol too, never colour alone). Neutral colours: a routine has no project
 * colour. Held, it drags to another time or day, or back to the Routines list. Windows:
 * components/RoutineCalendar.jsx RoutineBlock / RoutineChip.
 */
/**
 * Tijd blokkeren from the calendar's menu (redesign step 3, section 4): for a planned task and a
 * routine moment, what blocks its time, or null when it isn't offered (no project, not at a time,
 * in a block already). MainScreen provides it.
 */
class BlockTimeActions(val task: (to.wim.planner.data.model.Task) -> (() -> Unit)?, val moment: (CalMoment) -> (() -> Unit)?)

val LocalBlockTime = staticCompositionLocalOf { BlockTimeActions({ null }, { null }) }

/**
 * The calendar's menu of a planned task or routine moment: opened by a long press let go without
 * moving (long-press and move still drags). Only Tijd blokkeren, when [block] is set.
 */
@Composable
fun BlockTimeMenu(open: Boolean, block: (() -> Unit)?, onDismiss: () -> Unit) {
    val label = stringResource(R.string.block_time)
    to.wim.planner.ui.components.OptionsMenu(open && block != null, onDismiss, listOf(label), listOf(label)) {
        androidx.compose.material3.DropdownMenuItem(
            text = { Text(label) },
            onClick = {
                onDismiss()
                block?.invoke()
            },
        )
    }
}

/** The projects, for the colour of a routine's icon and calendar items (a routine takes its project's colour). */
val LocalRoutineProjects = staticCompositionLocalOf<List<Project>> { emptyList() }

/** The colour of [r]'s project, or null when it has none. Windows: useRoutineColor. */
@Composable
fun routineCatColor(r: Routine): Color? = Routines.colorOf(r, LocalRoutineProjects.current)?.let { hexColor(it) }

/** A routine's icon tint: its project's colour, else [fallback]. */
@Composable
fun routineTint(r: Routine, fallback: Color = MaterialTheme.colorScheme.onSurfaceVariant): Color = routineCatColor(r) ?: fallback

/**
 * A planned moment in the time grid, the all-day row and the month: drawn as a planned task's block
 * (TaskBlock), its border in the project's colour (neutral without one) and the routine's icon in
 * place of the task icon; one line with the time after the name.
 */
@Composable
fun RoutineChip(m: CalMoment, drag: DragController, modifier: Modifier = Modifier, grab: ((Offset) -> Double)? = null, showTime: Boolean = false) {
    val open = LocalRoutineMoment.current
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    val faded = m.state == "done" || m.state == "skipped"
    val color = pastColor(routineCatColor(m.routine) ?: MaterialTheme.colorScheme.outline, faded)
    // Missed: the name in the error colour, as an overdue task (Wim, 2026-12-14: no "!").
    val text = when {
        m.state == "missed" -> MaterialTheme.colorScheme.error
        faded -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val state = stringResource(stateName(m.state))
    val block = LocalBlockTime.current.moment(m)
    var menu by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Row(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLowest).border(1.5.dp, color, shape)
            .clickable(role = Role.Button) { open(m) }
            .dragSource(drag, grab, onHold = block?.let { { menu = true } }) { DragItem.RoutineItem(m.routine, m) }
            .semantics { contentDescription = listOfNotNull(m.routine.name, m.time, state).joinToString(", ") }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RoutineIcons.of(m.routine.icon), null, tint = blockAccent(color), modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text(m.routine.name, style = MaterialTheme.typography.labelMedium, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (showTime && m.time != null) {
            Spacer(Modifier.width(4.dp))
            Text(m.time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        StateMark(m.state)
        BlockTimeMenu(menu, block) { menu = false }
    }
}

/** Done: a check; skipped: a cross; missed, planned and open: nothing (missed is in the error colour, as an overdue task). */
@Composable
private fun StateMark(state: String) {
    val (icon, tint) = when (state) {
        "done" -> Icons.Rounded.Check to MaterialTheme.colorScheme.primary
        "skipped" -> Icons.Rounded.Close to MaterialTheme.colorScheme.onSurfaceVariant
        else -> return
    }
    Spacer(Modifier.width(2.dp))
    Icon(icon, null, tint = tint, modifier = Modifier.size(12.dp))
}

/** A moment as a row of the Planning list: icon, name, time (or Hele dag) and state, 48 dp high. */
@Composable
fun RoutineScheduleRow(m: CalMoment, drag: DragController?) {
    val open = LocalRoutineMoment.current
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    val state = stringResource(stateName(m.state))
    // As a planned task's item in the list (ScheduleItem): filled with the project's colour.
    val color = pastColor(routineCatColor(m.routine) ?: MaterialTheme.colorScheme.outline, m.state == "done" || m.state == "skipped")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(blockFill(color))
            .clickable(role = Role.Button) { open(m) }
            .then(if (drag != null) Modifier.dragSource(drag) { DragItem.RoutineItem(m.routine, m) } else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RoutineIcons.of(m.routine.icon), null, tint = blockAccent(color), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(m.routine.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (m.time ?: stringResource(R.string.all_day)) + " · " + state,
                style = MaterialTheme.typography.bodySmall,
                color = if (m.state == "missed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StateMark(m.state)
    }
}

/**
 * The Routines side of the calendar's sheet: every active routine, as a row like a task's. A tap
 * opens the routine, the calendar button opens it with its planning picker, holding drags it into
 * the calendar. A moment dragged back here leaves the calendar. Until the routines have loaded, a
 * spinner; a failed load says so with Opnieuw proberen; none at all, the empty state of the Routines
 * tab. Windows: RoutinePlanList.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RoutinePlanList(
    routines: List<Routine>,
    loaded: Boolean,
    error: String?,
    drag: DragController,
    onOpen: (Routine) -> Unit,
    onPlan: (Routine) -> Unit,
    onNew: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    filter: to.wim.planner.data.model.RoutinesFilter = to.wim.planner.data.model.RoutinesFilter(),
    onClearFilter: () -> Unit = {},
    logs: List<to.wim.planner.data.model.RoutineLog> = emptyList(),
    byProject: Boolean = false,
    now: java.time.LocalDateTime = java.time.LocalDateTime.now(),
    weekStart: Int = 1,
    unplanned: Boolean = false,
    order: to.wim.planner.data.model.RoutineOrder = to.wim.planner.data.model.RoutineOrder(),
    /** The projects folded shut on this device ([to.wim.planner.data.model.Fold.categoryKey]), shared with the Routines tab, and how to fold one. */
    folded: Set<String> = emptySet(),
    onFold: ((String, Boolean) -> Unit)? = null,
    /** The row above the list (Taken | Tijd | Routines), part of the area a planned routine is dropped back on. */
    header: @Composable () -> Unit = {},
) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(drag) {
        drag.register("routines") { p ->
            val c = coords[0]?.takeIf { it.isAttached } ?: return@register null
            val l = c.windowToLocal(p)
            if (l.x in 0f..c.size.width.toFloat() && l.y in 0f..c.size.height.toFloat()) DropHit.Routines else null
        }
        onDispose { drag.unregister("routines") }
    }
    // The Routines filter and grouping apply here too, as Taken's do to the tasks beside the calendar.
    val projects = LocalRoutineProjects.current
    val active = Routines.filter(routines, filter, projects).filter { !it.paused }
    // Niet ingepland: only the routines not planned yet in their current period (Wim, 2026-12-14). The
    // buttons are in the Routines filter, as Taken's (Wim, 2026-12-14); the choice applies here too.
    val sections = remember(active, logs, byProject, now, weekStart, unplanned, order, projects) {
        val shown = if (unplanned) active.filter { !Routines.plannedNow(it, logs, now, weekStart) } else active
        Routines.planSections(shown, logs, byProject, now, weekStart, order, projects)
    }
    val filteredOut = active.isEmpty() && routines.any { !it.paused } && filter.on
    val dropping = (drag.item as? DragItem.RoutineItem)?.moment?.log?.state == "planned"
    // The sheet's own colour behind the sticky headings, as Taken's list beside it.
    val headingColor = MaterialTheme.colorScheme.surfaceContainerLow
    // Read here: the list's content lambda is not composable, its sticky headings get plain text.
    val labelNoProject = stringResource(R.string.time_no_project)
    val labelToday = stringResource(R.string.routine_today)
    val labelPerDay = stringResource(R.string.routine_per_day)
    val labelWeek = stringResource(R.string.routine_this_week)
    val labelMonth = stringResource(R.string.routine_this_month)
    val labelNotToday = stringResource(R.string.routine_not_today)
    Box(
        modifier.onGloballyPositioned { coords[0] = it }
            .then(if (dropping) Modifier.dashedBorder(MaterialTheme.colorScheme.outline, 12.dp) else Modifier),
    ) {
        Column(Modifier.fillMaxSize()) {
        header()
        when {
            active.isNotEmpty() -> LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                if (sections.isEmpty()) {
                    item(key = "all-planned") { EmptyState(Icons.Outlined.EventAvailable, stringResource(R.string.routine_all_planned)) }
                }
                sections.forEach { sec ->
                    val foldKey = to.wim.planner.data.model.Fold.categoryKey(sec.project.orEmpty())
                    val shut = sec.kind == "project" && onFold != null && foldKey in folded
                    // Sticky headings, as Taken's beside it and the Routines tab (audit S-2); a project folds.
                    val title = when (sec.kind) {
                        "project" -> sec.project?.ifEmpty { null } ?: labelNoProject
                        "today" -> labelToday
                        "day" -> labelPerDay
                        "week" -> labelWeek
                        "month" -> labelMonth
                        else -> labelNotToday
                    }
                    stickyHeader(key = "sec:" + sec.kind + ":" + sec.project.orEmpty(), contentType = "title") {
                        GroupHeading(
                            title,
                            headingColor,
                            folded = shut,
                            onFold = onFold?.takeIf { sec.kind == "project" }?.let { f -> { s: Boolean -> f(foldKey, s) } },
                            end = { GroupCount(sec.routines.size) },
                        )
                    }
                    if (!shut) itemsIndexed(sec.routines, key = { _, r -> sec.kind + ":" + r.id.orEmpty() }) { i, r ->
                        RoutineRow(r, drag, tileShape(i, sec.routines.size), onOpen, onPlan, showProject = !byProject)
                    }
                }
            }
            filteredOut -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                EmptyState(Icons.Outlined.FilterList, stringResource(R.string.routine_filtered)) {
                    OutlinedButton(onClick = onClearFilter, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.filter_clear)) }
                }
            }
            error != null -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                EmptyState(Icons.Outlined.ErrorOutline, stringResource(R.string.routine_load_failed, error)) {
                    Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_retry)) }
                }
            }
            !loaded -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            routines.isNotEmpty() -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                EmptyState(Icons.Outlined.PauseCircle, stringResource(R.string.routine_side_all_paused))
            }
            else -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                EmptyState(Icons.Outlined.Repeat, stringResource(R.string.routine_empty_title), body = stringResource(R.string.routine_none)) {
                    Button(onClick = onNew, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.routine_new))
                    }
                }
            }
        }
        }
    }
}

/** One routine in the sheet, as a task's row: drag handle, icon, name and how often, the calendar button. */
@Composable
private fun RoutineRow(r: Routine, drag: DragController, shape: Shape, onOpen: (Routine) -> Unit, onPlan: (Routine) -> Unit, showProject: Boolean = true) {
    val project = Routines.projectOf(r, LocalRoutineProjects.current)?.name
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(min = 64.dp)
            .clickable { onOpen(r) }
            .dragSource(drag) { DragItem.RoutineItem(r, null) }
            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.DragIndicator, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(RoutineIcons.of(r.icon), null, Modifier.size(20.dp), tint = routineTint(r))
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (project == null || !showProject) repeatText(r) else repeatText(r) + " · " + project, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconTooltip(stringResource(R.string.plan_for, r.name)) { IconButton(onClick = { onPlan(r) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.EditCalendar, contentDescription = stringResource(R.string.plan_for, r.name)) } }
    }
}
