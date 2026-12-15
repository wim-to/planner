package to.wim.planner.ui.dialogs

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.res.stringResource
import to.wim.planner.R
import to.wim.planner.data.model.BlockMenu
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Project
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.hexColor

/**
 * "Kopiëren als blok" from the block menu: a new block of a project is made at [e]'s time, the
 * event itself stays as it is. Only the project is asked (desktop: AsSlotPanel).
 */
@Composable
fun AsSlotSheet(e: CalEvent, projects: List<Project>, calendars: List<to.wim.planner.data.model.CalendarInfo>, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var projectId by rememberSaveable(e.key) { mutableStateOf(BlockMenu.defaultProject(projects, e.title)?.id) }
    val project = projects.firstOrNull { it.id == projectId }
    // The block goes into the project's own calendar.
    val hasSlotCalendar = to.wim.planner.data.model.SlotCalendar.of(project, calendars) != null
    InputSheet(
        title = stringResource(R.string.menu_clone),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.menu_clone_do), enabled = project != null && hasSlotCalendar) { projectId?.let(onDone) },
    ) {
        Text("${e.title.ifBlank { stringResource(R.string.no_title) }} · ${Format.range(e.start, e.end)}", style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.menu_clone_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (project != null && !hasSlotCalendar) Text(stringResource(R.string.notice_no_slot_calendar), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        ChoiceField(
            label = stringResource(R.string.field_project),
            value = project?.name.orEmpty(),
            options = projects,
            optionLabel = { it.name },
            onChoose = { projectId = it.id },
            leading = { ColorDot(hexColor(it.color)) },
            contentPadding = PaddingValues(),
        )
    }
}
