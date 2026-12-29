package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.GoalRow
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.WeekGoal
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.theme.Motion

/**
 * The projects on top of the calendar's drawer (Wim, 2026-12-16): one chip per project in its own
 * colour, with the hours still to plan this week when it has a weekly goal. A tap shows only that
 * project's tasks in the drawer, a second tap all of them ([chosen]). Holding a chip and dropping it on
 * an hour makes project time of the usual event length; the grip in front says so (Wim, 2026-12-28).
 */
@Composable
fun ProjectChips(projects: List<Project>, goals: Map<String, GoalRow>, drag: DragController, chosen: String?, onTap: (Project) -> Unit, modifier: Modifier = Modifier) {
    if (projects.isEmpty()) return
    val hour = stringResource(R.string.hour_short)
    val state = rememberLazyListState()
    // The row fades out at an edge where more chips are hidden (Wim, 2026-12-16: no hard cut at the filter).
    val endFade by animateFloatAsState(if (state.canScrollForward) 1f else 0f, Motion.fadeSpec(), label = "endFade")
    val startFade by animateFloatAsState(if (state.canScrollBackward) 1f else 0f, Motion.fadeSpec(), label = "startFade")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LazyRow(
        modifier.fillMaxWidth()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val edge = FADE_EDGE.toPx().coerceAtMost(size.width / 2)
                val fadeLeft = if (rtl) endFade else startFade
                val fadeRight = if (rtl) startFade else endFade
                if (fadeLeft > 0f) drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 1f - fadeLeft), 1f to Color.Black, startX = 0f, endX = edge), blendMode = BlendMode.DstIn)
                if (fadeRight > 0f) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Black.copy(alpha = 1f - fadeRight), startX = size.width - edge, endX = size.width), blendMode = BlendMode.DstIn)
            },
        state = state,
        // Plain scrolling that stops at the ends, without Android's stretch at the edge (Wim, 2026-12-18).
        overscrollEffect = null,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(projects, key = { it.id }) { p ->
            val left = WeekGoal.chipToPlan(goals[p.id])
            FilterChip(
                selected = p.id == chosen,
                onClick = { onTap(p) },
                label = { Text(if (left != null) p.name + " · " + Format.duration(left, hour) else p.name, maxLines = 1) },
                leadingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DragIndicator, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.width(4.dp))
                        ColorDot(hexColor(p.color), size = 10)
                    }
                },
                colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                border = null,
                modifier = Modifier.dragSource(drag) { DragItem.ProjectItem(p, NewKinds.DEFAULT_MINUTES) },
            )
        }
    }
}

/** How wide the chips' row fades out at an edge with more chips behind it. */
private val FADE_EDGE = 24.dp
