package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import to.wim.planner.R
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PanelFilter

/**
 * The filter of Taken or Tijd: one checkbox per project ([hidden] = the ones left out), kept on
 * this device. The menu's projects only filter the calendar. [extra] adds Tijd's grouping switch.
 */
@Composable
fun PanelFilterSheet(
    title: String,
    settings: PlannerSettings,
    hidden: Set<String>,
    onChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    InputSheet(
        title = title,
        onDismiss = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        dismissButton = null,
    ) {
        extra()
        if (settings.projects.isEmpty()) {
            Text(stringResource(R.string.tasks_no_projects), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        settings.projects.forEach { p ->
            CheckRow(
                title = p.name,
                checked = p.id !in hidden,
                onChange = { on -> onChange(PanelFilter.toggle(hidden, p.id, on)) },
                color = hexColor(p.color),
                padding = PaddingValues(),
            )
        }
    }
}
