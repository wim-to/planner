package to.wim.planner.ui.tasks

import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.ChipRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Button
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
import to.wim.planner.ui.components.FilterSection
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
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
    changed: Boolean,
    onReset: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
    after: @Composable ColumnScope.() -> Unit = {},
) {
    InputSheet(
        title = title,
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_done), onClick = onDismiss),
        // Every filter back at its start, only while one is on (Wim, 2026-12-05).
        secondary = PanelAction(stringResource(R.string.action_clear), enabled = changed, onClick = onReset),
    ) {
        extra()
        if (projects.isEmpty()) {
            Text(stringResource(R.string.tasks_no_projects), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FilterSection(stringResource(R.string.filter_projects), list = true) {
                projects.forEach { p ->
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
        after()
    }
}

/** Niet ingepland / Alle in Taken's and Routines' filter (Wim, 2026-12-15: only there, no row of its own on the list). */
@Composable
fun TaskScopeChoice(unplanned: Boolean, onChoose: (Boolean) -> Unit) {
    FilterSection(stringResource(R.string.filter_date_planning)) { TaskScopeToggle(unplanned, onChoose) }
}

/** The connected buttons Niet ingepland / Alle, in Taken's and Routines' filters. */
@Composable
fun TaskScopeToggle(unplanned: Boolean, onChoose: (Boolean) -> Unit, modifier: Modifier = Modifier, fill: Boolean = true) {
    ConnectedChoice(
        options = listOf(true, false),
        selected = unplanned,
        optionLabel = { stringResource(if (it) R.string.tasks_scope_unplanned else R.string.tasks_scope_all) },
        onChoose = onChoose,
        modifier = modifier,
        fill = fill,
    )
}

/** Tijd's Niet gefactureerd / Alle (Wim, 2026-12-14), in its filter: [all] shows invoiced entries too. */
@Composable
fun InvoiceScopeToggle(all: Boolean, onChoose: (Boolean) -> Unit, modifier: Modifier = Modifier, fill: Boolean = true) {
    ConnectedChoice(
        options = listOf(false, true),
        selected = all,
        optionLabel = { stringResource(if (it) R.string.tasks_scope_all else R.string.time_scope_uninvoiced) },
        onChoose = onChoose,
        modifier = modifier,
        fill = fill,
    )
}

/** Tijd's scope in its filter, under its own heading. */
@Composable
fun InvoiceScopeChoice(all: Boolean, onChoose: (Boolean) -> Unit) {
    FilterSection(stringResource(R.string.filter_invoiced)) { InvoiceScopeToggle(all, onChoose) }
}

/** The periods the period chip's menu offers on Taken, Routines and Tijd (Wim, 2026-12-16); the rest is in the filter. */
val TAB_PERIODS: List<TimePeriod.Kind> = listOf(TimePeriod.Kind.LAST_WEEK, TimePeriod.Kind.WEEK, TimePeriod.Kind.NEXT_WEEK, TimePeriod.Kind.MONTH, TimePeriod.Kind.CUSTOM)

/** One grouping of a list tab: its value and the chip's label ("By date"). */
data class TabGroup<G>(val value: G, val label: Int)

/**
 * The top of Taken, Routines and Tijd, the same on all three (Wim, 2026-12-16, Material's dropdown
 * chips): the period chip ("This week ▾", its menu [TAB_PERIODS], Custom… opens [onCustom]), the
 * grouping chip ("By date ▾") and at the row's end the list's [filter] button, then the summary ([strip]).
 */
@Composable
fun <G> TabTop(
    period: TimePeriod.Kind?,
    onPeriod: (TimePeriod.Kind) -> Unit,
    onCustom: () -> Unit,
    groups: List<TabGroup<G>>,
    group: G,
    onGroup: (G) -> Unit,
    strip: @Composable () -> Unit,
    filter: @Composable () -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DropdownChip(
                    label = stringResource(period?.let { periodLabel(it) } ?: R.string.period_label),
                    options = TAB_PERIODS,
                    selected = period,
                    optionLabel = { stringResource(if (it == TimePeriod.Kind.CUSTOM) R.string.period_custom_more else periodLabel(it)) },
                    onChoose = { if (it == TimePeriod.Kind.CUSTOM) onCustom() else onPeriod(it) },
                )
                val current = groups.firstOrNull { it.value == group } ?: groups.first()
                DropdownChip(
                    label = stringResource(current.label),
                    options = groups,
                    selected = current,
                    optionLabel = { stringResource(it.label) },
                    onChoose = { onGroup(it.value) },
                )
            }
            filter()
        }
        strip()
    }
}

/** Material's dropdown chip: a filter chip with ▾ that opens a menu of [options], the [selected] one ticked. */
@Composable
fun <T> DropdownChip(label: String, options: List<T>, selected: T?, optionLabel: @Composable (T) -> String, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val labels = options.map { optionLabel(it) }
    Box {
        FilterChip(
            selected = false,
            onClick = { open = true },
            label = { Text(label, maxLines = 1) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        to.wim.planner.ui.components.OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = labels) { shown ->
            shown.forEach { o ->
                DropdownMenuItem(
                    text = { Text(optionLabel(o)) },
                    onClick = { open = false; onChoose(o) },
                    trailingIcon = if (o == selected) { { Icon(Icons.Rounded.Check, null) } } else null,
                )
            }
        }
    }
}

/** One choice of a period list: a radio row (and a note such as "alleen Taken"). */
@Composable
private fun PeriodRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Taken: by deadline or per project (this device). */
@Composable
fun TasksGroupChoice(group: TasksGroup, onChoose: (TasksGroup) -> Unit) {
    val options = listOf(TasksGroup.DEADLINE to R.string.filter_group_deadline, TasksGroup.PROJECT to R.string.filter_group_project)
    FilterSection(stringResource(R.string.filter_group)) {
        ConnectedChoice(
            options = options,
            selected = options.first { it.first == group },
            optionLabel = { stringResource(it.second) },
            onChoose = { onChoose(it.first) },
        )
    }
}

/** Tijd's grouping (this device, #170): per project or by date. */
@Composable
fun TimeGroupChoice(group: to.wim.planner.data.model.TimeGrouping, onChoose: (to.wim.planner.data.model.TimeGrouping) -> Unit) {
    val options = listOf(to.wim.planner.data.model.TimeGrouping.PROJECT to R.string.filter_group_project, to.wim.planner.data.model.TimeGrouping.DATE to R.string.filter_group_date)
    FilterSection(stringResource(R.string.filter_group)) {
        ConnectedChoice(
            options = options,
            selected = options.first { it.first == group },
            optionLabel = { stringResource(it.second) },
            onChoose = { onChoose(it.first) },
        )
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
    FilterSection(stringResource(R.string.filter_dates)) {
        ConnectedChoice(
            options = fields,
            selected = fields.first { it.first == dates.field },
            optionLabel = { stringResource(it.second) },
            onChoose = { onChange(dates.copy(field = it.first)) },
        )
    }
    // The same period list as Routines and Tijd (Wim, 2026-12-14), plus Achterstallig and Zonder datum.
    FilterSection(stringResource(R.string.period_label)) {
        Column {
            TaskDateRange.entries.forEach { r -> PeriodRow(stringResource(rangeLabel(r)), dates.range == r) { onChange(dates.copy(range = r)) } }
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

/**
 * The period in Routines' and Tijd's filter (Wim, 2026-12-14): the same list as Taken's, the bar's
 * three buttons among them; Aangepast shows two days, which start at the period chosen before.
 */
@Composable
fun TimePeriodChoice(period: TimePeriod, weekStart: Int, today: java.time.LocalDate, onChange: (TimePeriod) -> Unit) {
    val days = { p: TimePeriod ->
        when (p.kind) {
            TimePeriod.Kind.CUSTOM -> p.from to p.to
            TimePeriod.Kind.ALL -> today to today
            else -> TimePeriods.range(p, today, weekStart).let { (first, end) -> first to end.minusDays(1) }
        }
    }
    FilterSection(stringResource(R.string.period_label)) {
        Column {
            TimePeriod.Kind.entries.forEach { k ->
                PeriodRow(stringResource(periodLabel(k)), period.kind == k) {
                    onChange(if (k == TimePeriod.Kind.CUSTOM) days(period).let { (a, b) -> TimePeriod(k, a, b) } else TimePeriod(k))
                }
            }
        }
        if (period.kind == TimePeriod.Kind.CUSTOM) {
            val (from, to) = days(period)
            val none = stringResource(R.string.none)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DatePickerButton(stringResource(R.string.period_from), from, from?.let { Format.dayMedium(it) } ?: none, { d ->
                    onChange(TimePeriod(TimePeriod.Kind.CUSTOM, d, to ?: d))
                })
                DatePickerButton(stringResource(R.string.period_to), to, to?.let { Format.dayMedium(it) } ?: none, { d ->
                    onChange(TimePeriod(TimePeriod.Kind.CUSTOM, from ?: d, d))
                })
            }
        }
    }
}

/** The name of a period kind, as the Tijd tab shows it. */
fun periodLabel(k: TimePeriod.Kind): Int = when (k) {
    TimePeriod.Kind.DAY -> R.string.period_day
    TimePeriod.Kind.LAST_WEEK -> R.string.period_last_week
    TimePeriod.Kind.WEEK -> R.string.period_week
    TimePeriod.Kind.NEXT_WEEK -> R.string.period_next_week
    TimePeriod.Kind.MONTH -> R.string.period_month
    TimePeriod.Kind.ALL -> R.string.period_all
    TimePeriod.Kind.CUSTOM -> R.string.period_custom
}

/** A Taken range's name: the shared period names, Taken's own Achterstallig and Zonder datum. */
fun rangeLabel(r: TaskDateRange): Int = r.kind?.let { periodLabel(it) } ?: when (r) {
    TaskDateRange.OVERDUE -> R.string.filter_range_overdue
    else -> R.string.filter_range_none
}

/**
 * The property filters of Taken or Tijd ([time]) ([Facets]): per facet with two or more values a row of
 * chips with how many items have each value (the sheet's Wissen clears them).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacetFilters(choices: List<FacetChoice>, filter: Map<String, List<String>>, onChange: (Map<String, List<String>>) -> Unit, time: Boolean = false) {
    choices.forEach { c ->
        FilterSection(facetName(c.id, time)) {
            ChipRow {
                c.values.forEach { (value, count) ->
                    val selected = value in filter[c.id].orEmpty()
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(Facets.toggle(filter, c.id, value, !selected)) },
                        label = { Text(facetValue(c.id, value) + "  " + count) },
                        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun facetName(id: String, time: Boolean): String = when (id) {
    Facets.SRC -> stringResource(R.string.facet_src)
    // On Tijd "Status" is the time entry's own status and the linked task's status is "Taakstatus".
    Facets.ENTRY_STATUS -> stringResource(R.string.facet_status)
    Facets.STATUS -> stringResource(if (time) R.string.facet_task_status else R.string.facet_status)
    Facets.PRIORITY -> stringResource(R.string.facet_priority)
    Facets.TAGS -> stringResource(R.string.facet_tags)
    Facets.ASSIGNEE -> stringResource(R.string.facet_assignee)
    Facets.BILLABLE -> stringResource(R.string.facet_billable)
    else -> id.substringAfter(':')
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
    id == Facets.STATUS && value == Facets.DONE_VALUE -> stringResource(R.string.group_done)
    value == Facets.YES -> stringResource(R.string.facet_yes)
    value == Facets.NO -> stringResource(R.string.facet_no)
    else -> value
}
