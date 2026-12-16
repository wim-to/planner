package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.GoalRow
import to.wim.planner.data.model.NewKinds
import to.wim.planner.data.model.Project
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.dragSource

/** What a project chip in the calendar's drawer reads: its name, and the hours still to plan when it has a weekly goal. */
object ProjectChip {
    /** The minutes still to plan this week (goal − tracked − planned from now), or null without a goal or when nothing is left. */
    fun toPlan(row: GoalRow?): Long? = row?.toPlan?.takeIf { it > 0 && !row.past }
}

/**
 * The projects on top of the calendar's drawer (Wim, 2026-12-16): one chip per project in its own
 * colour, with the hours still to plan this week when it has a weekly goal. Holding a chip and
 * dropping it on an hour makes project time of the usual event length; a tap opens a new project time.
 */
@Composable
fun ProjectChips(projects: List<Project>, goals: Map<String, GoalRow>, drag: DragController, onTap: (Project) -> Unit, modifier: Modifier = Modifier) {
    if (projects.isEmpty()) return
    val hour = stringResource(R.string.hour_short)
    LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(projects, key = { it.id }) { p ->
            val left = ProjectChip.toPlan(goals[p.id])
            AssistChip(
                onClick = { onTap(p) },
                label = { Text(if (left != null) p.name + " · " + Format.duration(left, hour) else p.name, maxLines = 1) },
                leadingIcon = { ColorDot(hexColor(p.color), size = 10) },
                colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                border = null,
                modifier = Modifier.dragSource(drag) { DragItem.ProjectItem(p, NewKinds.DEFAULT_MINUTES) },
            )
        }
    }
}
