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


