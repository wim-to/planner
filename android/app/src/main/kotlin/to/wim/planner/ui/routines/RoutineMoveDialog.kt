package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.settings.NewProjectSheet
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * "Bij welk project horen je routines zonder categorie?" (docs/redesign/step3.md, section 2, point
 * 2): the projects to choose from, and Nieuw project. Until it is answered the one-time move waits;
 * Later asks again on the next start.
 */
@Composable
fun RoutineMoveDialog(vm: PlannerViewModel, settings: PlannerSettings, onAnswer: (String) -> Unit, onLater: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(settings.projects.firstOrNull()?.id) }
    var naming by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.routine_move_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                settings.projects.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().height(48.dp).selectable(selected = chosen == p.id, role = Role.RadioButton) { chosen = p.id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = chosen == p.id, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        ColorDot(hexColor(p.color), size = 12)
                        Spacer(Modifier.width(8.dp))
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(onClick = { naming = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.project_new))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { settings.projects.firstOrNull { it.id == chosen }?.let { onAnswer(it.name) } },
                enabled = settings.projects.any { it.id == chosen },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onLater, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_later)) } },
    )
    if (naming) {
        NewProjectSheet(settings, onDismiss = { naming = false }) { p ->
            naming = false
            vm.updateSettings { s -> s.copy(projects = s.projects + p) }
            chosen = p.id
        }
    }
}
