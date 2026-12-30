package to.wim.planner.ui.calendar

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.SkipNext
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineCat
import to.wim.planner.data.model.RoutineEvents
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.ScheduleItemSize
import to.wim.planner.ui.components.GroupCount
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.routines.repeatText
import to.wim.planner.ui.routines.stateName
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.tileShape
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.Loading
import to.wim.planner.ui.components.PlanChip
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
/** The categories' settings ("" = Geen categorie), for the colour of a routine's icon and calendar items. */
val LocalRoutineCats = staticCompositionLocalOf<Map<String, RoutineCat>> { emptyMap() }

/** The projects, for the routine categories they hold ([RoutineEvents.routineProject], 2026-12-15). */
val LocalRoutineProjects = staticCompositionLocalOf<List<to.wim.planner.data.model.Project>> { emptyList() }

/** The colour of [r]'s project, else of its category (Instellingen › Routines), or null when it has none. Windows: useRoutineColor. */
@Composable
fun routineCatColor(r: Routine): Color? = RoutineEvents.place(r, LocalRoutineCats.current, LocalRoutineProjects.current).color?.let { hexColor(it) }

/** A routine's icon tint: its category's colour, else [fallback]. */
@Composable
fun routineTint(r: Routine, fallback: Color = MaterialTheme.colorScheme.onSurfaceVariant): Color = routineCatColor(r) ?: fallback

/**
 * A planned moment in the time grid, the all-day row and the month: drawn as a planned task there,
 * with the routine's icon in place of the task icon; no time (the grid shows it). In every
 * view filled as any other item ([itemLook]), in the category's colour (neutral without one).
 */
@Composable
fun RoutineChip(
    m: CalMoment,
    drag: DragController,
    modifier: Modifier = Modifier,
    grab: ((Offset) -> Double)? = null,
    narrow: Boolean = false,
    /** The height of a block in the time grid as long as its event: the name at the top, wrapped, as a task's block. Null: one line. */
    height: Dp? = null,
    /** Its times while its end is dragged, else null: the hours beside the grid show them (Wim, 2026-12-24). */
    resizing: String? = null,
    /** A long press let go: the time grid selects the block (a handle to change its end). */
    onHold: (() -> Unit)? = null,
    /** A chip in Maand: the text of the other chips there, which is as high as the chip. */
    month: Boolean = false,
) {
    val open = LocalRoutineMoment.current
    val tall = height != null
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    // Done and skipped are lighter; missed is no overdue item, never red (Wim, 2026-12-20), and what is past doesn't fade (Wim, 2026-12-29).
    val faded = Routines.calendarSettled(m.state)
    val base = routineCatColor(m.routine) ?: MaterialTheme.colorScheme.outline
    val color = settledColor(base, faded)
    val text = if (faded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val state = stringResource(stateName(m.state))
    Row(
        modifier.itemLook(blockFill(base, if (faded) SETTLED_FILL else 1f), shape)
            .clickable(role = Role.Button) { open(m) }
            .dragSource(drag, grab, onHold = onHold) { DragItem.RoutineItem(m.routine, m) }
            .semantics { contentDescription = listOfNotNull(m.routine.name, m.time, state).joinToString(", ") }
            .padding(horizontal = if (narrow) 2.dp else 4.dp, vertical = if (tall) 4.dp else 0.dp),
        verticalAlignment = if (tall) Alignment.Top else Alignment.CenterVertically,
    ) {
        TitleIcon(RoutineIcons.of(m.routine.icon), blockAccent(color))
        Spacer(Modifier.width(if (narrow) 2.dp else 4.dp))
        val room = Modifier.weight(1f, fill = false)
        if (month) Text(m.routine.name, style = monthText(), fontWeight = FontWeight.Medium, color = text, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, modifier = room)
        else if (narrow) Text(m.routine.name, style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = room)
        else BlockTitle(m.routine.name, text, if (resizing == null) height else null, 4.dp, room)
        if (resizing != null && !narrow) {
            Spacer(Modifier.width(4.dp))
            Text(resizing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        StateMark(m.state)
    }
}

/** Done: a check; skipped: a cross; missed, planned and open: nothing. */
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

/** A moment as a row of the Planning list: icon, name, time and state; one slim line for the whole day. */
@Composable
fun RoutineScheduleRow(m: CalMoment, drag: DragController?) {
    val open = LocalRoutineMoment.current
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    val state = stringResource(stateName(m.state))
    // As any other item in the list (ScheduleItem): filled in the category's colour.
    val faded = Routines.calendarSettled(m.state)
    val base = routineCatColor(m.routine) ?: MaterialTheme.colorScheme.outline
    val color = settledColor(base, faded)
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (m.time == null) ScheduleItemSize.ALL_DAY.dp else 48.dp).itemLook(blockFill(base, if (faded) SETTLED_FILL else 1f), shape)
            .clickable(role = Role.Button) { open(m) }
            .then(if (drag != null) Modifier.dragSource(drag) { DragItem.RoutineItem(m.routine, m) } else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RoutineIcons.of(m.routine.icon), null, tint = blockAccent(color), modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(m.routine.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // For the whole day: one slim line, as an all-day event; its state is the mark at the end.
            if (m.time != null) Text(
                m.time + " · " + state,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    byCategory: Boolean = false,
    now: java.time.LocalDateTime = java.time.LocalDateTime.now(),
    weekStart: Int = 1,
    unplanned: Boolean = false,
    order: to.wim.planner.data.model.RoutineOrder = to.wim.planner.data.model.RoutineOrder(),
    /** The categories folded shut on this device ([to.wim.planner.data.model.Fold.categoryKey]), shared with the Routines tab, and how to fold one. */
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
    val active = Routines.filter(routines, filter).filter { !it.paused }
    // Niet ingepland: only the routines not planned yet in their current period (Wim, 2026-12-14). The
    // buttons are in the Routines filter, as Taken's (Wim, 2026-12-14); the choice applies here too.
    val sections = remember(active, logs, byCategory, now, weekStart, unplanned, order) {
        val shown = if (unplanned) active.filter { !Routines.plannedNow(it, logs, now, weekStart) } else active
        Routines.planSections(shown, logs, byCategory, now, weekStart, order)
    }
    val filteredOut = active.isEmpty() && routines.any { !it.paused } && filter.on
    val dropping = (drag.item as? DragItem.RoutineItem)?.moment?.log?.state == "planned"
    // The sheet's own colour behind the sticky headings, as Taken's list beside it.
    val headingColor = MaterialTheme.colorScheme.surfaceContainerLow
    // Read here: the list's content lambda is not composable, its sticky headings get plain text.
    val labelNoCategory = stringResource(R.string.routine_no_category)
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
                    val foldKey = to.wim.planner.data.model.Fold.categoryKey(sec.category.orEmpty())
                    val shut = sec.kind == "category" && onFold != null && foldKey in folded
                    // Sticky headings, as Taken's beside it and the Routines tab (audit S-2); a category folds.
                    val title = when (sec.kind) {
                        "category" -> sec.category?.ifEmpty { null } ?: labelNoCategory
                        "today" -> labelToday
                        "day" -> labelPerDay
                        "week" -> labelWeek
                        "month" -> labelMonth
                        else -> labelNotToday
                    }
                    stickyHeader(key = "sec:" + sec.kind + ":" + sec.category.orEmpty(), contentType = "title") {
                        GroupHeading(
                            title,
                            headingColor,
                            folded = shut,
                            onFold = onFold?.takeIf { sec.kind == "category" }?.let { f -> { s: Boolean -> f(foldKey, s) } },
                            end = { GroupCount(sec.routines.size) },
                        )
                    }
                    if (!shut) itemsIndexed(sec.routines, key = { _, r -> sec.kind + ":" + r.id.orEmpty() }) { i, r ->
                        RoutineRow(r, drag, tileShape(i, sec.routines.size), onOpen, onPlan, showCategory = !byCategory)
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
            !loaded -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Loading() }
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
internal fun RoutineRow(
    r: Routine,
    drag: DragController,
    shape: Shape,
    onOpen: (Routine) -> Unit,
    onPlan: (Routine) -> Unit,
    showCategory: Boolean = true,
    draggable: Boolean = true,
    tileColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    /** With a tick state the icon becomes the tick circle (done, or +1), with Overslaan beside the calendar button. */
    tick: to.wim.planner.data.model.TickState? = null,
    onTick: (Routine, String) -> Unit = { _, _ -> },
    /** The moment it is planned next, as a label under its name like a task's planning; null: not planned. */
    planned: CalMoment? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(tileColor).heightIn(min = 64.dp)
            .clickable { onOpen(r) }
            .then(if (draggable) Modifier.dragSource(drag) { DragItem.RoutineItem(r, null) } else Modifier)
            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (draggable) Icon(Icons.Rounded.DragIndicator, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
        if (tick != null) {
            RoutineTick(r, tick) { onTick(r, "done") }
            Spacer(Modifier.width(2.dp))
        } else {
            // As wide as the tick circle, so the names line up.
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(RoutineIcons.of(r.icon), null, Modifier.size(20.dp), tint = routineTint(r))
            }
            Spacer(Modifier.width(2.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (r.category.isEmpty() || !showCategory) repeatText(r) else repeatText(r) + " · " + r.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Never red: a routine is not an overdue task (Wim, 2026-12-20).
            planned?.let { PlanChip(Format.routinePlanned(it.day, it.time), past = false) }
        }
        if (tick?.canSkip == true) RoutineSkip(r) { onTick(r, "skipped") }
        IconTooltip(stringResource(R.string.plan_for, r.name)) { IconButton(onClick = { onPlan(r) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.EditCalendar, contentDescription = stringResource(R.string.plan_for, r.name)) } }
    }
}

/**
 * A routine's tick circle (as a task's, [to.wim.planner.ui.components.TickCircle]) in its category's colour
 * with its icon inside: a tap ticks the next moment off, or adds one to a count routine; Undo follows.
 */
@Composable
fun RoutineTick(r: Routine, tick: to.wim.planner.data.model.TickState, onTick: () -> Unit) {
    val color = routineTint(r, MaterialTheme.colorScheme.primary)
    to.wim.planner.ui.components.TickCircle(
        color = color,
        progress = tick.progress,
        done = tick.done,
        label = if (tick.count) stringResource(R.string.routine_plus_one_label, r.name) else stringResource(R.string.routine_done_for, r.name),
        state = stringResource(if (tick.skipped) R.string.routine_state_skipped else if (tick.done) R.string.routine_state_done else R.string.routine_state_open),
        onClick = if (tick.canTick) onTick else null,
        inner = { Icon(RoutineIcons.of(r.icon), null, Modifier.size(14.dp), tint = color) },
        skipped = tick.skipped,
    )
}

/** Overslaan for a routine's next moment, the same icon button everywhere. */
@Composable
fun RoutineSkip(r: Routine, onSkip: () -> Unit) {
    val label = stringResource(R.string.routine_skip_for, r.name)
    IconTooltip(label) { IconButton(onClick = onSkip, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.SkipNext, contentDescription = label) } }
}
