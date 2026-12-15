package to.wim.planner.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.components.IconTooltip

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
        TimeText(label, minute, { onChange(it) }, modifier)
        IconTooltip(stringResource(R.string.action_clear)) { IconButton(onClick = { onChange(null) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear)) } }
    } else {
        // The value as text at the end of the row, as every time in a form (docs/ui-rules.md).
        Box(
            modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClickLabel = label) { open = true }.padding(horizontal = 8.dp).semantics { contentDescription = "$label: $none" },
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(none, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f))
        }
        if (open) TimePickerDialogFor(label, 9 * 60, { onChange(it) }, onDismiss = { open = false })
    }
}
