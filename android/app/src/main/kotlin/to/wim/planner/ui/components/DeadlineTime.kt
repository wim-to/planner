package to.wim.planner.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R

/**
 * The optional time of a deadline (Notion and ClickUp keep one, Google Tasks does not): "none"
 * until a time is picked, then the time and a button to clear it. Only [enabled] once the
 * deadline has a day.
 */
@Composable
fun DeadlineTimeButton(minute: Int?, enabled: Boolean, onChange: (Int?) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.field_deadline_time)
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.none)
    if (minute != null && enabled) {
        TimePickerButton(label, minute, { onChange(it) }, modifier)
        IconButton(onClick = { onChange(null) }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) }
    } else {
        OutlinedButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = "$label: $none" },
        ) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(none)
        }
        if (open) TimePickerDialogFor(label, 9 * 60, { onChange(it) }, onDismiss = { open = false })
    }
}
