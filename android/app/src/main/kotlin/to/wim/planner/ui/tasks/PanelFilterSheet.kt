package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.FacetChoice
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.TaskDateField
import to.wim.planner.data.model.TaskDateFilter
import to.wim.planner.data.model.TaskDateRange
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.DatePickerButton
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
 * Taken's date filter (this device): deadline or planning, then a period relative to today, no
 * date, or (Aangepast) between two chosen days, either of which may stay open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskDatesChoice(dates: TaskDateFilter, onChange: (TaskDateFilter) -> Unit) {
    val fields = listOf(TaskDateField.DEADLINE to R.string.filter_date_deadline, TaskDateField.PLANNING to R.string.filter_date_planning)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(stringResource(R.string.filter_dates))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            fields.forEachIndexed { i, (f, label) ->
                SegmentedButton(
                    selected = dates.field == f,
                    onClick = { onChange(dates.copy(field = f)) },
                    shape = SegmentedButtonDefaults.itemShape(i, fields.size),
                    label = { Text(stringResource(label), maxLines = 1) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TaskDateRange.entries.forEach { r ->
                val selected = dates.range == r
                FilterChip(
                    selected = selected,
                    onClick = { onChange(dates.copy(range = r)) },
                    label = { Text(stringResource(rangeLabel(r))) },
                    leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                )
            }
        }
        if (dates.range == TaskDateRange.CUSTOM) {
            val fromLabel = stringResource(R.string.period_from)
            val toLabel = stringResource(R.string.period_to)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DatePickerButton(fromLabel, dates.from ?: dates.to, dates.from?.let(Format::dayMedium) ?: fromLabel, { d -> onChange(dates.copy(from = d)) })
                DatePickerButton(toLabel, dates.to ?: dates.from, dates.to?.let(Format::dayMedium) ?: toLabel, { d -> onChange(dates.copy(to = d)) })
            }
        }
    }
}

private fun rangeLabel(r: TaskDateRange): Int = when (r) {
    TaskDateRange.ANY -> R.string.filter_range_any
    TaskDateRange.OVERDUE -> R.string.filter_range_overdue
    TaskDateRange.TODAY -> R.string.filter_range_today
    TaskDateRange.THIS_WEEK -> R.string.filter_range_this_week
    TaskDateRange.NEXT_WEEK -> R.string.filter_range_next_week
    TaskDateRange.THIS_MONTH -> R.string.filter_range_this_month
    TaskDateRange.NONE -> R.string.filter_range_none
    TaskDateRange.CUSTOM -> R.string.filter_range_custom
}

/**
 * The property filters of Taken or Tijd ([Facets]): per facet with two or more values a row of
 * chips with how many items have each value, and "Filters wissen" while one is on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacetFilters(choices: List<FacetChoice>, filter: Map<String, List<String>>, onChange: (Map<String, List<String>>) -> Unit, titles: Map<String, String> = emptyMap()) {
    choices.forEach { c ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel(facetName(c.id))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                c.values.forEach { (value, count) ->
                    val selected = value in filter[c.id].orEmpty()
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(Facets.toggle(filter, c.id, value, !selected)) },
                        label = { Text(facetValue(c.id, value, titles) + "  " + count) },
                        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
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
    else -> id.substringAfter(':')
}

@Composable
private fun facetValue(id: String, value: String, titles: Map<String, String>): String = when {
    // A relation's value is the related page's key; its title is read from Notion ("…" until then or when it can't be).
    id.startsWith(Facets.REL) -> titles[value]?.takeIf { it.isNotEmpty() } ?: "…"
    id == Facets.SRC -> when (value) {
        "notion" -> stringResource(R.string.place_notion)
        "clickup" -> stringResource(R.string.place_clickup)
        "gtasks" -> stringResource(R.string.place_gtasks)
        "toggl" -> stringResource(R.string.place_toggl)
        else -> value
    }
    id == Facets.STATUS && value == Facets.DONE_VALUE -> stringResource(R.string.group_done)
    value == Facets.YES -> stringResource(R.string.facet_yes)
    value == Facets.NO -> stringResource(R.string.facet_no)
    else -> value
}
