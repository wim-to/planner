package to.wim.planner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import to.wim.planner.ui.theme.argb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.StatusColor

/** One status a task can have: its name and its colour in the service (a Notion colour name or a hex colour). */
data class StatusChoice(val name: String, val color: String?)

/**
 * A task's status as a menu button beside its project (docs/design.md, "Item forms"; Wim,
 * 2026-12-12): a neutral button whose dot has the status's colour, never a coloured fill, so it can't
 * clash with a deadline's colour. The same as the PC's StatusButton (components/FormParts.jsx).
 */
@Composable
fun StatusButton(value: String?, options: List<StatusChoice>, label: String = stringResource(R.string.field_status), /** What it says instead of the status's name ("Gedaan om 07:59"). */ shown: String? = value, onChoose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.none)
    val scheme = MaterialTheme.colorScheme
    fun dot(c: String?) = StatusColor.of(c)?.let { argb(it) } ?: scheme.onSurfaceVariant
    val current = options.firstOrNull { it.name == value }
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(8.dp),
            color = scheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.semantics { contentDescription = "$label: ${shown ?: none}" },
        ) {
            Row(
                Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.Circle, null, Modifier.size(10.dp), tint = dot(current?.color))
                Text(shown ?: none, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
            }
        }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = options.map { it.name }) { found ->
            found.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.name) },
                    leadingIcon = { Icon(Icons.Rounded.Circle, null, Modifier.size(10.dp), tint = dot(o.color)) },
                    trailingIcon = if (o.name == value) {
                        { Icon(Icons.Rounded.Check, null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onChoose(o.name)
                    },
                )
            }
        }
    }
}
