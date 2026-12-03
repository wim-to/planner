package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.FacetChoice
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.Project
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.viewmodel.TasksGroup

/**
 * The filter of Taken or Tijd: one checkbox per project of [projects] ([hidden] = the ones left
 * out), kept on this device. The menu's projects only filter the calendar. [extra] comes first
 * (Taken's grouping), [after] last (the property filters).
 */
@Composable
fun PanelFilterSheet(
    title: String,
    projects: List<Project>,
    hidden: Set<String>,
    onChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
    after: @Composable ColumnScope.() -> Unit = {},
) {
    InputSheet(
        title = title,
        onDismiss = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        dismissButton = null,
    ) {
        extra()
        if (projects.isEmpty()) {
            Text(stringResource(R.string.tasks_no_projects), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            SectionLabel(stringResource(R.string.filter_projects))
        }
        projects.forEach { p ->
            CheckRow(
                title = p.name,
                checked = p.id !in hidden,
                onChange = { on -> onChange(PanelFilter.toggle(hidden, p.id, on)) },
                color = hexColor(p.color),
                padding = PaddingValues(),
            )
        }
        after()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
}

/** Taken: by deadline or per project (this device). */
@Composable
fun TasksGroupChoice(group: TasksGroup, onChoose: (TasksGroup) -> Unit) {
    val options = listOf(TasksGroup.DEADLINE to R.string.filter_group_deadline, TasksGroup.PROJECT to R.string.filter_group_project)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(stringResource(R.string.filter_group))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (g, label) ->
                SegmentedButton(
                    selected = group == g,
                    onClick = { onChoose(g) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    label = { Text(stringResource(label), maxLines = 1) },
                )
            }
        }
    }
}

/**
 * The property filters of Taken or Tijd ([Facets]): per facet with two or more values a row of
 * chips with how many items have each value, and "Filters wissen" while one is on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacetFilters(choices: List<FacetChoice>, filter: Map<String, List<String>>, onChange: (Map<String, List<String>>) -> Unit) {
    choices.forEach { c ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(facetName(c.id))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                c.values.forEach { (value, count) ->
                    val selected = value in filter[c.id].orEmpty()
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(Facets.toggle(filter, c.id, value, !selected)) },
                        label = { Text(facetValue(c.id, value) + "  " + count) },
                        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
    if (Facets.on(filter)) {
        TextButton(onClick = { onChange(emptyMap()) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.filter_clear)) }
    }
}

@Composable
private fun facetName(id: String): String = when (id) {
    Facets.SRC -> stringResource(R.string.facet_src)
    Facets.STATUS -> stringResource(R.string.facet_status)
    Facets.PRIORITY -> stringResource(R.string.facet_priority)
    Facets.TAGS -> stringResource(R.string.facet_tags)
    Facets.ASSIGNEE -> stringResource(R.string.facet_assignee)
    Facets.BILLABLE -> stringResource(R.string.facet_billable)
    else -> id.removePrefix(Facets.PROP)
}

@Composable
private fun facetValue(id: String, value: String): String = when {
    id == Facets.SRC -> when (value) {
        "notion" -> stringResource(R.string.place_notion)
        "clickup" -> stringResource(R.string.place_clickup)
        "gtasks" -> stringResource(R.string.place_gtasks)
        "toggl" -> stringResource(R.string.place_toggl)
        else -> value
    }
    value == Facets.YES -> stringResource(R.string.facet_yes)
    value == Facets.NO -> stringResource(R.string.facet_no)
    else -> value
}
