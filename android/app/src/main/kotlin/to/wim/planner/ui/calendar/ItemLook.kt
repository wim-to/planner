package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/** How much of the usual fill a routine moment that is done or skipped keeps ([blockFill]). */
const val SETTLED_FILL = 0.5f

/**
 * How every item looks in every calendar view: an appointment, a time slot, a planned task and a routine
 * moment alike are filled with [fill] ([blockFill]), without a line (Wim, 2026-12-30: the outline that tasks and
 * routines had since 2026-12-18 was too harsh). What it is, its icon says ([ItemMark]). Windows: `.block`, `.chip-ev` and
 * `.sched-item` in index.css.
 */
fun Modifier.itemLook(fill: Color, shape: Shape): Modifier = this.clip(shape).background(fill)
