package to.wim.planner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * The running timer in the accent colour: project colour, description, live counter and stop; a tap
 * opens it. The bar under a wide screen's tabs and, [large], the card in Tijd on a phone (Wim, 2026-12-28),
 * which also names the project and when it started.
 */
@Composable
internal fun TimerCard(run: TimeEntry, model: CalendarModel, vm: PlannerViewModel, onOpen: (TimeEntry) -> Unit, modifier: Modifier = Modifier, large: Boolean = false, elevation: Dp = 0.dp) {
    val tick by vm.now.collectAsState()
    val project = model.settings.project(run.projectId)
    val name = project?.name.orEmpty()
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = AppShapes.Group,
        shadowElevation = elevation,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (large) 80.dp else FabPlacement.BAR_HEIGHT.dp)
                .clickable(onClickLabel = stringResource(R.string.action_edit)) { onOpen(run) }
                .padding(start = 20.dp, end = 12.dp, top = if (large) 12.dp else 0.dp, bottom = if (large) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorDot(hexColor(project?.color), size = 12)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    run.description.ifBlank { name },
                    style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (large) {
                    val started = Format.time(run.start)
                    Text(
                        if (name.isBlank() || run.description.isBlank()) started else "$name · $started",
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Clock(tick - run.start, large = false)
                }
            }
            if (large) {
                Spacer(Modifier.width(12.dp))
                Clock(tick - run.start, large = true)
                Spacer(Modifier.width(12.dp))
            }
            FilledIconButton(shapes = IconButtonDefaults.shapes(), onClick = { if (Toggl.togglId(run.id) != null) vm.stopTogglTimer(run) else vm.stopTimer(run) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop)) }
        }
    }
}

/** The running time. Tabular figures, so it does not jitter. */
@Composable
private fun Clock(ms: Long, large: Boolean) {
    val style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium
    Text(TimeTracking.clock(ms), style = style.copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
}
