package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.routines.dayName
import java.time.LocalDate

private val Inset = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 8.dp)

/**
 * How an event repeats ([EventRepeat]), as rows of the date card, with Google Calendar's choices:
 * every so many days, weeks (on its days, the [start]'s own day always one), months (on the day of
 * the month or its weekday) or years, without an end, up to a last day or a number of times.
 * [other]: the series has a rule these rows have no choice for; it stays as long as nothing else is chosen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepeatRows(rule: EventRepeat.Rule, start: LocalDate, problem: EventRepeat.Problem?, other: Boolean, onChange: (EventRepeat.Rule) -> Unit) {
    MenuRow(
        icon = Icons.Outlined.Repeat,
        label = stringResource(R.string.routine_repeat_title),
        options = if (other) EventRepeat.KINDS + EventRepeat.OTHER else EventRepeat.KINDS,
        optionLabel = { repeatName(it, 1) },
        // From another rule: a fresh one, not what couldn't be read.
        onChoose = { onChange((if (rule.kind == EventRepeat.OTHER) EventRepeat.Rule() else rule).copy(kind = it)) },
        enabled = true,
    ) { Text(repeatName(rule.kind, rule.every), style = MaterialTheme.typography.bodyLarge) }
    if (!rule.repeats) return
    NumberRow(stringResource(R.string.event_repeat_interval), rule.every, EventRepeat.MAX_EVERY, problem == EventRepeat.Problem.EVERY, unitName(rule.kind, rule.every)) { onChange(rule.copy(every = it)) }
    if (rule.kind == EventRepeat.WEEKLY) {
        Tile(padding = Inset) {
            val label = stringResource(R.string.routine_days)
            val on = EventRepeat.days(rule, start)
            FlowRow(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..7).forEach { d ->
                    FilterChip(selected = d in on, onClick = { onChange(EventRepeat.toggle(rule, start, d)) }, label = { Text(dayName(d)) })
                }
            }
        }
    }
    if (rule.kind == EventRepeat.MONTHLY) {
        MenuRow(
            icon = null,
            label = stringResource(R.string.routine_days),
            options = EventRepeat.monthChoices(start),
            optionLabel = { monthName(it, start) },
            onChoose = { onChange(rule.copy(by = it)) },
            enabled = true,
        ) { Text(monthName(EventRepeat.monthBy(rule, start), start), style = MaterialTheme.typography.bodyLarge) }
    }
    Tile(padding = Inset) {
        Text(stringResource(R.string.event_repeat_ends), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ConnectedChoice(
            options = EventRepeat.End.entries,
            selected = rule.end,
            optionLabel = {
                stringResource(
                    when (it) {
                        EventRepeat.End.NEVER -> R.string.event_repeat_end_never
                        EventRepeat.End.UNTIL -> R.string.event_repeat_end_until
                        EventRepeat.End.COUNT -> R.string.event_repeat_end_count
                    },
                )
            },
            onChoose = { onChange(EventRepeat.withEnd(rule, start, it)) },
        )
    }
    if (rule.end == EventRepeat.End.UNTIL) {
        FormRow(null) {
            val label = stringResource(R.string.event_repeat_until)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            DateText(
                label,
                rule.until,
                rule.until?.let { Format.date(it) } ?: stringResource(R.string.no_end),
                { onChange(rule.copy(until = it)) },
                end = true,
                onClear = { onChange(rule.copy(until = null, end = EventRepeat.End.NEVER)) },
            )
        }
    }
    if (rule.end == EventRepeat.End.COUNT) {
        NumberRow(stringResource(R.string.event_repeat_count), rule.count, EventRepeat.MAX_COUNT, problem == EventRepeat.Problem.COUNT) { onChange(rule.copy(count = it)) }
    }
    if (problem == EventRepeat.Problem.UNTIL) {
        Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
    }
}

/** A row with a number at its end, which can be emptied while typing (0 then). */
@Composable
private fun NumberRow(label: String, value: Int, max: Int, wrong: Boolean, unit: String? = null, onChange: (Int) -> Unit) {
    FormRow(null) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        PlainField(
            value.takeIf { it > 0 }?.toString().orEmpty(),
            { v -> onChange((v.filter(Char::isDigit).take(4).toIntOrNull() ?: 0).coerceAtMost(max)) },
            placeholder = "1",
            modifier = Modifier.width(72.dp).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            label = if (unit == null) label else "$label, $unit",
        )
        if (unit != null) Text(unit, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun repeatName(kind: String, every: Int): String = if (every > 1) {
    when (kind) {
        EventRepeat.DAILY -> stringResource(R.string.event_repeat_n_daily, every)
        EventRepeat.WEEKLY -> stringResource(R.string.event_repeat_n_weekly, every)
        EventRepeat.MONTHLY -> stringResource(R.string.event_repeat_n_monthly, every)
        EventRepeat.YEARLY -> stringResource(R.string.event_repeat_n_yearly, every)
        else -> repeatName(kind, 1)
    }
} else {
    stringResource(
        when (kind) {
            EventRepeat.DAILY -> R.string.routine_repeat_daily
            EventRepeat.WEEKLY -> R.string.event_repeat_weekly
            EventRepeat.MONTHLY -> R.string.event_repeat_monthly
            EventRepeat.YEARLY -> R.string.event_repeat_yearly
            EventRepeat.OTHER -> R.string.event_repeat_other
            else -> R.string.event_repeat_none
        },
    )
}

/** "week" or "weeks" behind the interval. Without the number in the text, so no plurals: only 1 takes the first. */
@Composable
private fun unitName(kind: String, every: Int): String {
    val one = every <= 1
    return stringResource(
        when (kind) {
            EventRepeat.DAILY -> if (one) R.string.event_repeat_unit_day else R.string.event_repeat_unit_days
            EventRepeat.WEEKLY -> if (one) R.string.event_repeat_unit_week else R.string.event_repeat_unit_weeks
            EventRepeat.MONTHLY -> if (one) R.string.event_repeat_unit_month else R.string.event_repeat_unit_months
            else -> if (one) R.string.event_repeat_unit_year else R.string.event_repeat_unit_years
        },
    )
}

/** "On day 22", "Fourth Tuesday" or "Last Tuesday". */
@Composable
private fun monthName(by: EventRepeat.By, start: LocalDate): String {
    if (by == EventRepeat.By.DAY) return stringResource(R.string.event_repeat_month_day, start.dayOfMonth)
    val sunday = EventRepeat.isSunday(start)
    val text = when (if (by == EventRepeat.By.LAST) 5 else EventRepeat.nthOf(start)) {
        1 -> if (sunday) R.string.event_repeat_sunday_1 else R.string.event_repeat_weekday_1
        2 -> if (sunday) R.string.event_repeat_sunday_2 else R.string.event_repeat_weekday_2
        3 -> if (sunday) R.string.event_repeat_sunday_3 else R.string.event_repeat_weekday_3
        4 -> if (sunday) R.string.event_repeat_sunday_4 else R.string.event_repeat_weekday_4
        else -> if (sunday) R.string.event_repeat_sunday_last else R.string.event_repeat_weekday_last
    }
    return stringResource(text, Format.weekday(start))
}
