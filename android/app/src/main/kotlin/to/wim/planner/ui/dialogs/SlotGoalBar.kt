package to.wim.planner.ui.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.SlotGoal
import to.wim.planner.ui.Format

/** The four parts of a [SlotGoal]'s bar, each drawn its own way so they read without colour alone. */
private enum class GoalPart { TRACKED, PLANNED, NOW, REST }

/**
 * Draws [part] in the rectangle [x]..[x]+[w] of the bar: tracked solid in the project's [color],
 * planned light and striped (as Tijd's goal bars), this slot half strong with an outline in the
 * colour, what is left in the [track] colour.
 */
private fun DrawScope.part(part: GoalPart, x: Float, w: Float, color: Color, track: Color) {
    if (w <= 0f) return
    val h = size.height
    val r = CornerRadius(minOf(h, w) / 2)
    when (part) {
        GoalPart.TRACKED -> drawRoundRect(color, Offset(x, 0f), Size(w, h), r)
        GoalPart.PLANNED -> {
            drawRoundRect(color.copy(alpha = 0.3f), Offset(x, 0f), Size(w, h), r)
            clipRect(x, 0f, x + w, h) {
                val step = 5.dp.toPx()
                var sx = x - h
                while (sx < x + w) {
                    drawLine(color, Offset(sx, h), Offset(sx + h, 0f), strokeWidth = 1.5.dp.toPx())
                    sx += step
                }
            }
        }
        GoalPart.NOW -> {
            val s = 1.5.dp.toPx()
            drawRoundRect(color.copy(alpha = 0.55f), Offset(x, 0f), Size(w, h), r)
            drawRoundRect(color, Offset(x + s / 2, s / 2), Size((w - s).coerceAtLeast(0f), h - s), r, style = Stroke(s))
        }
        GoalPart.REST -> drawRoundRect(track, Offset(x, 0f), Size(w, h), r)
    }
}

/**
 * The weekly goal in the form of a new time slot (Wim, 2026-12-16, instead of a line of text): one
 * bar split in what is tracked, planned in other slots, added by this slot and still to go, with a
 * legend of the same parts and their times under it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SlotGoalBar(g: SlotGoal, color: Color, modifier: Modifier = Modifier) {
    val hour = stringResource(R.string.hour_short)
    val dur = { m: Long -> Format.duration(m, hour) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val parts = listOf(GoalPart.TRACKED to g.tracked, GoalPart.PLANNED to g.planned, GoalPart.NOW to g.now, GoalPart.REST to g.rest)
    val legend = buildList {
        if (g.tracked > 0) add(GoalPart.TRACKED to stringResource(R.string.goal_part_tracked, dur(g.tracked)))
        if (g.planned > 0) add(GoalPart.PLANNED to stringResource(R.string.goal_part_planned, dur(g.planned)))
        if (g.now > 0) add(GoalPart.NOW to stringResource(R.string.goal_part_now, dur(g.now)))
        if (g.rest > 0) add(GoalPart.REST to stringResource(R.string.goal_part_rest, dur(g.rest)))
        if (g.over > 0) add(null to stringResource(R.string.goal_extra, dur(g.over)))
    }
    val title = stringResource(R.string.goal_label)
    val read = title + ", " + dur(g.goal) + ": " + legend.joinToString(", ") { it.second }
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = read }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(dur(g.goal), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val gap = 2.dp.toPx()
            val shown = parts.filter { it.second > 0 }
            if (g.goal <= 0 || shown.isEmpty()) return@Canvas
            val room = size.width - gap * (shown.size - 1)
            var x = 0f
            shown.forEach { (p, m) ->
                val w = room * m / g.goal
                part(p, x, w, color, track)
                x += w + gap
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            legend.forEach { (p, text) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (p != null) Canvas(Modifier.size(width = 14.dp, height = 10.dp)) { part(p, 0f, size.width, color, track) }
                    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
