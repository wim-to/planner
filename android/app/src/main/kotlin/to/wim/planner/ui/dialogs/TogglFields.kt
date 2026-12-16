package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Paid
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.TogglConfig
import to.wim.planner.data.model.TogglProject
import to.wim.planner.data.model.TogglTask
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.SheetRow
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * Toggl's own choices for an entry: the Toggl project (within the Planner project's scope, see
 * [Toggl.scopeProjects]), its task (only when the project has tasks) and billable. 0 means "none".
 * [own] keeps an entry's current Toggl project choosable while the list loads or when it is out of
 * scope. [onProjects] gets the workspace's projects once loaded (to pick the defaults).
 */
@Composable
internal fun TogglFields(
    cfg: TogglConfig,
    vm: PlannerViewModel,
    projectId: Long,
    taskId: Long,
    billable: Boolean,
    onChange: (projectId: Long, taskId: Long, billable: Boolean) -> Unit,
    contentPadding: PaddingValues,
    own: TogglProject? = null,
    onProjects: (List<TogglProject>) -> Unit = {},
    withIcons: Boolean = false,
) {
    var all by remember { mutableStateOf<List<TogglProject>?>(null) }
    var tasks by remember { mutableStateOf<List<TogglTask>>(emptyList()) }
    val loaded by rememberUpdatedState(onProjects)
    LaunchedEffect(cfg.workspaceId, cfg.acct) {
        val list = vm.togglWorkspaceProjects(cfg.workspaceId, cfg.acct)
        all = list
        if (list != null) loaded(list)
    }
    LaunchedEffect(cfg.workspaceId, cfg.acct, projectId) {
        tasks = emptyList()
        if (projectId > 0) tasks = vm.togglTasks(cfg.workspaceId, projectId, cfg.acct)
    }
    val inScope = Toggl.scopeProjects(cfg, all.orEmpty())
    val choices = listOfNotNull(own?.takeIf { o -> inScope.none { it.id == o.id } }) + inScope
    val none = stringResource(R.string.toggl_no_project)
    val noTask = stringResource(R.string.toggl_no_task)
    val canBeNone = cfg.scope != TogglConfig.PROJECT
    IconSlot(Icons.Outlined.FolderOpen, withIcons) { m ->
        ChoiceField(
            label = stringResource(R.string.toggl_entry_project),
            // While Toggl's projects load: "Laden…", as the opdracht on the new-timer form.
            value = when {
                all == null && own == null -> stringResource(R.string.loading)
                projectId == 0L -> none
                else -> choices.firstOrNull { it.id == projectId }?.name ?: "…"
            },
            options = (if (canBeNone) listOf(0L) else emptyList()) + choices.map { it.id },
            optionLabel = { id -> if (id == 0L) none else choices.firstOrNull { it.id == id }?.name.orEmpty() },
            onChoose = { id -> onChange(id, 0L, choices.firstOrNull { it.id == id }?.billable ?: billable) },
            modifier = m,
            enabled = all != null || own != null,
            contentPadding = contentPadding,
        )
    }
    if (tasks.isNotEmpty()) IconSlot(Icons.Outlined.TaskAlt, withIcons) { m ->
        ChoiceField(
            label = stringResource(R.string.toggl_task),
            value = if (taskId == 0L) noTask else tasks.firstOrNull { it.id == taskId }?.name ?: "…",
            options = listOf(0L) + tasks.map { it.id },
            optionLabel = { id -> if (id == 0L) noTask else tasks.firstOrNull { it.id == id }?.name.orEmpty() },
            onChoose = { onChange(projectId, it, billable) },
            modifier = m,
            contentPadding = contentPadding,
        )
    }
    IconSlot(Icons.Outlined.Paid, withIcons) { m ->
        Row(
            m.padding(contentPadding).heightIn(min = 48.dp).toggleable(billable, role = Role.Checkbox) { onChange(projectId, taskId, it) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(billable, onCheckedChange = null)
            Text(stringResource(R.string.facet_billable), Modifier.padding(start = 12.dp))
        }
    }
}

/** A row of the new-timer form with its icon ([SheetRow]), or the plain field elsewhere. */
@Composable
private fun IconSlot(icon: ImageVector, withIcon: Boolean, content: @Composable (Modifier) -> Unit) {
    if (withIcon) SheetRow(icon) { content(Modifier.weight(1f)) } else content(Modifier.fillMaxWidth())
}
