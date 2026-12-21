package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.routines.dayName
import java.time.LocalDate

/**
 * How a new event repeats ([EventRepeat]), as rows of the date card: never, every day, week, month or
 * year; a week has its days (the [start]'s own day is always one) and every rule an optional last day.
 * [wrong]: that last day lies before the start.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepeatRows(rule: EventRepeat.Rule, start: LocalDate, wrong: Boolean, onChange: (EventRepeat.Rule) -> Unit) {
    MenuRow(
        icon = Icons.Outlined.Repeat,
        label = stringResource(R.string.routine_repeat_title),
        options = EventRepeat.KINDS,
        optionLabel = { repeatName(it) },
        onChoose = { onChange(rule.copy(kind = it)) },
        enabled = true,
    ) { Text(repeatName(rule.kind), style = MaterialTheme.typography.bodyLarge) }
    if (rule.kind == EventRepeat.NONE) return
    if (rule.kind == EventRepeat.WEEKLY) {
        Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 4.dp)) {
            val label = stringResource(R.string.routine_days)
            val on = EventRepeat.days(rule, start)
            FlowRow(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..7).forEach { d ->
                    FilterChip(selected = d in on, onClick = { onChange(EventRepeat.toggle(rule, start, d)) }, label = { Text(dayName(d)) })
                }
            }
        }
    }
    FormRow(null) {
        val label = stringResource(R.string.event_repeat_until)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        DateText(
            label,
            rule.until,
            rule.until?.let { Format.date(it) } ?: stringResource(R.string.no_end),
            { onChange(rule.copy(until = it)) },
            end = true,
            onClear = { onChange(rule.copy(until = null)) },
        )
    }
    if (wrong) {
        Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
    }
}

@Composable
private fun repeatName(kind: String): String = stringResource(
    when (kind) {
        EventRepeat.DAILY -> R.string.routine_repeat_daily
        EventRepeat.WEEKLY -> R.string.event_repeat_weekly
        EventRepeat.MONTHLY -> R.string.event_repeat_monthly
        EventRepeat.YEARLY -> R.string.event_repeat_yearly
        else -> R.string.event_repeat_none
    },
)
