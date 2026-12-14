package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import to.wim.planner.data.model.Routine
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.TimeText
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.routines.stateName
import to.wim.planner.watch.RoutineIcons
import java.time.LocalDate

/**
 * What a tap on a routine moment in the calendar does (MainScreen opens its menu sheet). A
 * CompositionLocal, so every view draws moments without passing the callback through each layer.
 */
val LocalRoutineMoment = staticCompositionLocalOf<(CalMoment) -> Unit> { {} }

/**
 * A routine moment in the calendar: a pill with the routine's icon, name, optional time and a
 * state mark (a symbol too, never colour alone). Neutral colours: a routine has no project
 * colour. Held, it drags to another time or day, or back to the Routines list. Windows:
 * components/RoutineCalendar.jsx RoutineBlock / RoutineChip.
 */
@Composable
fun RoutineChip(m: CalMoment, drag: DragController, modifier: Modifier = Modifier, grab: ((Offset) -> Double)? = null, showTime: Boolean = false) {
    val open = LocalRoutineMoment.current
    val shape = RoundedCornerShape(50)
    val faded = m.state == "done" || m.state == "skipped"
    val text = if (faded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val state = stringResource(stateName(m.state))
    Row(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLowest).border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Button) { open(m) }
            .dragSource(drag, grab) { DragItem.RoutineItem(m.routine, m) }
            .semantics { contentDescription = listOfNotNull(m.routine.name, m.time, state).joinToString(", ") }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RoutineIcons.of(m.routine.icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text(m.routine.name, style = MaterialTheme.typography.labelMedium, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (showTime && m.time != null) {
            Spacer(Modifier.width(4.dp))
            Text(m.time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        StateMark(m.state)
    }
}

/** Done: a check; skipped: a cross; missed: "!" in the error colour; planned and open: nothing. */
@Composable
private fun StateMark(state: String) {
    val (icon, tint) = when (state) {
        "done" -> Icons.Rounded.Check to MaterialTheme.colorScheme.primary
        "skipped" -> Icons.Rounded.Close to MaterialTheme.colorScheme.onSurfaceVariant
        "missed" -> Icons.Rounded.PriorityHigh to MaterialTheme.colorScheme.error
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
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button) { open(m) }
            .then(if (drag != null) Modifier.dragSource(drag) { DragItem.RoutineItem(m.routine, m) } else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(RoutineIcons.of(m.routine.icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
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
 * The menu of a moment: Gedaan, Overslaan, Inplannen…, Uit de kalender, Routine openen. It is the
 * way to plan without dragging. Windows: RoutineCalendar.jsx useMomentMenu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutineMomentSheet(
    m: CalMoment,
    onTick: (String) -> Unit,
    onPlan: () -> Unit,
    onUnplan: () -> Unit,
    onOpenRoutine: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                m.routine.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            val day = LocalDate.parse(m.day)
            Text(
                Format.dayMedium(day) + " · " + (m.time ?: stringResource(R.string.all_day)) + " · " + stringResource(stateName(m.state)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            val row = @Composable { icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, action: () -> Unit ->
                ListItem(
                    headlineContent = { Text(label) },
                    leadingContent = { Icon(icon, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) { onDismiss(); action() },
                )
            }
            if (m.state != "done") row(Icons.Rounded.Check, stringResource(R.string.routine_done)) { onTick("done") }
            if (m.state != "skipped" && !(m.routine.isCount && m.routine.period == "day")) row(Icons.Outlined.SkipNext, stringResource(R.string.routine_skip)) { onTick("skipped") }
            row(Icons.Outlined.Schedule, stringResource(R.string.routine_plan), onPlan)
            if (m.log?.state == "planned") row(Icons.Outlined.EventBusy, stringResource(R.string.routine_unplan), onUnplan)
            row(Icons.Outlined.OpenInNew, stringResource(R.string.routine_open), onOpenRoutine)
        }
    }
}

/** Inplannen…: a day, Hele dag and a time; Opslaan plans it (or moves [moment]). */
@Composable
fun RoutinePlanSheet(routine: Routine, moment: CalMoment?, today: LocalDate, onSave: (LocalDate, String?) -> Unit, onDismiss: () -> Unit) {
    val first = moment?.time ?: routine.times.firstOrNull()
    var day by rememberSaveable { mutableStateOf((moment?.day?.let(LocalDate::parse) ?: today).toString()) }
    var allDay by rememberSaveable { mutableStateOf(moment != null && moment.time == null || moment == null && first == null) }
    var minute by rememberSaveable { mutableIntStateOf(first?.let { to.wim.planner.data.model.Routines.minutes(it) } ?: (9 * 60)) }
    val dayLabel = stringResource(R.string.routine_plan_day)
    val timeLabel = stringResource(R.string.routine_time)
    InputSheet(
        title = stringResource(R.string.routine_plan_title, routine.name),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_save)) {
            onSave(LocalDate.parse(day), if (allDay) null else "%02d:%02d".format(minute / 60, minute % 60))
            onDismiss()
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            val d = LocalDate.parse(day)
            DateText(dayLabel, d, Format.dayMedium(d), { day = it.toString() }, end = true)
        }
        SwitchRow(stringResource(R.string.routine_plan_all_day), allDay, { allDay = it })
        if (!allDay) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(timeLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                TimeText(timeLabel, minute, { minute = it })
            }
        }
    }
}

/**
 * The Routines side of the calendar's sheet: every active routine, held to drag into the calendar
 * or tapped to plan it. A moment dragged back here leaves the calendar. Windows: RoutinePlanList.
 */
@Composable
fun RoutinePlanList(routines: List<Routine>, drag: DragController, onPlan: (Routine) -> Unit, onNew: () -> Unit, modifier: Modifier = Modifier) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(drag) {
        drag.register("routines") { p ->
            val c = coords[0]?.takeIf { it.isAttached } ?: return@register null
            val l = c.windowToLocal(p)
            if (l.x in 0f..c.size.width.toFloat() && l.y in 0f..c.size.height.toFloat()) DropHit.Routines else null
        }
        onDispose { drag.unregister("routines") }
    }
    val active = routines.filter { !it.paused }.sortedBy { it.name.lowercase() }
    val dropping = (drag.item as? DragItem.RoutineItem)?.moment?.log?.state == "planned"
    Box(
        modifier.onGloballyPositioned { coords[0] = it }
            .then(if (dropping) Modifier.dashedBorder(MaterialTheme.colorScheme.outline, 12.dp) else Modifier),
    ) {
        if (active.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.routine_side_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onNew) { Text(stringResource(R.string.routine_new)) }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(active, key = { it.id.orEmpty() }) { r ->
                    ListItem(
                        headlineContent = { Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = r.times.takeIf { it.isNotEmpty() }?.let { t -> { Text(t.joinToString(" · ")) } },
                        leadingContent = { Icon(RoutineIcons.of(r.icon), null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(role = Role.Button) { onPlan(r) }.dragSource(drag) { DragItem.RoutineItem(r, null) },
                    )
                }
            }
        }
    }
}
