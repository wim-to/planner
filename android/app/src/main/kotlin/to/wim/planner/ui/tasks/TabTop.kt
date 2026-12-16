package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.TimePeriod

/** The periods the list's period chip offers on Taken and Tijd: the shared list, Alle first (the list's default). */
val TAB_PERIODS: List<TimePeriod.Kind> = listOf(TimePeriod.Kind.ALL) + TimePeriod.Kind.shownOrder.filter { it != TimePeriod.Kind.ALL }

/** One grouping of a list tab: its value and the chip's label ("By date"). */
data class TabGroup<G>(val value: G, val label: Int)

/**
 * The top of Taken, Routines and Tijd, the same on all three (Material's dropdown chips): the
 * grouping chip ("Per project ▾"), the list's period chip ("Deze week ▾", its menu [TAB_PERIODS],
 * Custom… opens [onCustom]) only while [showPeriod] (Wim, 2026-12-16: grouped per project; grouped
 * by date the groups are the time) and at the row's end the list's [filter] button, then the summary
 * ([strip]), which has a period of its own.
 */
@Composable
fun <G> TabTop(
    groups: List<TabGroup<G>>,
    group: G,
    onGroup: (G) -> Unit,
    period: TimePeriod.Kind? = null,
    onPeriod: (TimePeriod.Kind) -> Unit = {},
    onCustom: () -> Unit = {},
    showPeriod: Boolean = false,
    filter: @Composable () -> Unit,
    /** The summary under the row; null where the list shows it as its first row (it scrolls with the list). */
    strip: (@Composable () -> Unit)? = null,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val current = groups.firstOrNull { it.value == group } ?: groups.first()
                DropdownChip(
                    label = stringResource(current.label),
                    options = groups,
                    selected = current,
                    optionLabel = { stringResource(it.label) },
                    onChoose = { onGroup(it.value) },
                )
                if (showPeriod) {
                    DropdownChip(
                        label = stringResource(period?.let { periodLabel(it) } ?: R.string.period_label),
                        options = TAB_PERIODS,
                        selected = period,
                        optionLabel = { stringResource(if (it == TimePeriod.Kind.CUSTOM) R.string.period_custom_more else periodLabel(it)) },
                        onChoose = { if (it == TimePeriod.Kind.CUSTOM) onCustom() else onPeriod(it) },
                    )
                }
            }
            filter()
        }
        strip?.invoke()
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

