package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** The width of the border around a planned task or routine moment. */
val PLANNED_BORDER = 1.5.dp

/**
 * How a planned task or routine moment looks in every calendar view (Wim, 2026-12-18: the month
 * filled them while Dag and Week drew them outlined): a plain [surface] (surfaceContainerLowest)
 * with a border in its [color], so it never looks like an event, which is filled with its colour.
 * The week and the month use it; in the list the bar before the row is outlined. Windows draws tasks and routines the same in
 * every view as well (a light fill with a dashed border).
 */
fun Modifier.plannedLook(color: Color, surface: Color, shape: Shape): Modifier =
    this.clip(shape).background(surface).border(PLANNED_BORDER, color, shape)
