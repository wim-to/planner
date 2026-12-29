package to.wim.planner.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.EventReminders
import to.wim.planner.data.model.EventReminders.Key
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.FormRow

/** A reminder's name: "10 minuten van tevoren", "1 dag van tevoren om 09:00" (Windows: useReminderLabel). */
@Composable
internal fun reminderName(minutes: Int, allDay: Boolean): String {
    val name = EventReminders.describe(minutes, allDay)
    val time = name.time?.let(Format::minuteLabel).orEmpty()
    val n = name.n
    return when (name.key) {
        Key.AT_START -> stringResource(R.string.reminder_at_start)
        Key.MINUTES -> pluralStringResource(R.plurals.reminder_minutes, n, n)
        Key.HOURS -> pluralStringResource(R.plurals.reminder_hours, n, n)
        Key.DAYS -> pluralStringResource(R.plurals.reminder_days, n, n)
        Key.WEEKS -> pluralStringResource(R.plurals.reminder_weeks, n, n)
        Key.ON_DAY -> stringResource(R.string.reminder_on_day, time)
        Key.DAYS_AT -> pluralStringResource(R.plurals.reminder_days_at, n, n, time)
        Key.WEEKS_AT -> pluralStringResource(R.plurals.reminder_weeks_at, n, n, time)
    }
}

/**
 * An event's reminders, as in Google Calendar (Wim, 2026-12-10): the calendar's [defaults] until
 * one is added or removed ([value] null), then the event's own list; "Standaard gebruiken" goes
 * back to the defaults. The same field as Windows' ReminderField. Rules: [EventReminders].
 */
@Composable
internal fun ReminderRows(value: List<Int>?, defaults: List<Int>, allDay: Boolean, onChange: (List<Int>?) -> Unit) {
    val shown = EventReminders.sorted(value ?: defaults)
    val removeLabel = stringResource(R.string.reminder_remove)
    if (shown.isEmpty()) {
        FormRow(Icons.Outlined.Notifications) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(stringResource(R.string.reminder_none), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (value == null) Text(stringResource(R.string.reminder_default_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    shown.forEachIndexed { i, m ->
        FormRow(if (i == 0) Icons.Outlined.Notifications else null) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(reminderName(m, allDay), style = MaterialTheme.typography.bodyLarge)
                // The first row says where the list comes from while it follows the calendar.
                if (i == 0 && value == null) Text(stringResource(R.string.reminder_default_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onChange(shown - m) }) {
                Icon(Icons.Rounded.Close, removeLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val choices = EventReminders.choices(shown, allDay)
    if (choices.isNotEmpty()) {
        MenuRow(
            icon = null,
            label = stringResource(R.string.reminder_add),
            options = choices,
            optionLabel = { reminderName(it, allDay) },
            onChoose = { onChange(shown + it) },
            enabled = true,
            leading = { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            named = false,
        ) {
            Text(stringResource(R.string.reminder_add), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (value != null) {
        FormRow(null) {
            TextButton(onClick = { onChange(null) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.reminder_use_default)) }
        }
    }
}
