package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import to.wim.planner.R
import to.wim.planner.data.model.FacetChoice
import to.wim.planner.data.model.Stats
import to.wim.planner.data.model.StatsFilter
import to.wim.planner.data.model.TaskDateField
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.FilterSection
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.viewmodel.PanelFilter

/** One thing a summary can count: a project or a routine category, by [key], with its [name] and [color]. */
data class StatsGroup(val key: String, val name: String, val color: Color?)

/**
 * The summary's own filter on Taken, Routines or Tijd (Wim, 2026-12-17: the same filter as the
 * list's, but for the summary): its period ([TimePeriods.STATS]), on Taken the date a task counts by
 * ([field]), the projects or categories it counts ([groups], under [groupsTitle]) and on Taken and
 * Tijd the property filters ([facets]). Kept on this device; Wissen puts it back to Deze week and
 * everything. Windows: StatsFilterPanel.
 */
@Composable
fun StatsFilterSheet(
    period: TimePeriod,
    onPeriod: (TimePeriod.Kind) -> Unit,
    filter: StatsFilter,
    onChange: (StatsFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    groupsTitle: String,
    groups: List<StatsGroup>,
    field: Boolean = false,
    facets: List<FacetChoice> = emptyList(),
    time: Boolean = false,
) {
    InputSheet(
        title = stringResource(R.string.stats_filter),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_done), onClick = onDismiss),
        secondary = PanelAction(stringResource(R.string.action_clear), enabled = Stats.statsFilterOn(filter, period), onClick = onReset),
    ) {
        FilterSection(stringResource(R.string.period_label)) {
            Column {
                TimePeriods.STATS.forEach { k -> PeriodRow(stringResource(periodLabel(k)), period.kind == k) { onPeriod(k) } }
            }
        }
        if (field) {
            val fields = listOf(TaskDateField.DEADLINE to R.string.filter_date_deadline, TaskDateField.PLANNING to R.string.filter_date_planning)
            FilterSection(stringResource(R.string.filter_dates)) {
                ConnectedChoice(
                    options = fields,
                    selected = fields.first { it.first == filter.field },
                    optionLabel = { stringResource(it.second) },
                    onChoose = { onChange(filter.copy(field = it.first)) },
                )
            }
        }
        if (groups.isNotEmpty()) {
            FilterSection(groupsTitle, list = true) {
                groups.forEach { g ->
                    CheckRow(
                        title = g.name,
                        checked = g.key !in filter.hidden,
                        onChange = { on -> onChange(filter.copy(hidden = PanelFilter.toggle(filter.hidden, g.key, on))) },
                        color = g.color,
                        padding = PaddingValues(),
                    )
                }
            }
        }
        FacetFilters(facets, filter.facets, { onChange(filter.copy(facets = it)) }, time = time)
    }
}
