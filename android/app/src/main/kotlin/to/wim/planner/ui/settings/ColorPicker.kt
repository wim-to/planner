package to.wim.planner.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.hexColor

/** The label of one of Google Calendar's colours. */
fun googleColorLabel(key: String): Int = when (key) {
    "tomato" -> R.string.color_tomato
    "flamingo" -> R.string.color_flamingo
    "tangerine" -> R.string.color_tangerine
    "banana" -> R.string.color_banana
    "sage" -> R.string.color_sage
    "basil" -> R.string.color_basil
    "peacock" -> R.string.color_peacock
    "blueberry" -> R.string.color_blueberry
    "lavender" -> R.string.color_lavender
    "grape" -> R.string.color_grape
    "radicchio" -> R.string.color_radicchio
    "cherryBlossom" -> R.string.color_cherry_blossom
    "pumpkin" -> R.string.color_pumpkin
    "mango" -> R.string.color_mango
    "citron" -> R.string.color_citron
    "avocado" -> R.string.color_avocado
    "pistachio" -> R.string.color_pistachio
    "eucalyptus" -> R.string.color_eucalyptus
    "cobalt" -> R.string.color_cobalt
    "wisteria" -> R.string.color_wisteria
    "amethyst" -> R.string.color_amethyst
    "birch" -> R.string.color_birch
    "cocoa" -> R.string.color_cocoa
    else -> R.string.color_graphite
}

/**
 * Google Calendar's colours as swatches (named for screen readers), and only those
 * (docs/redesign/visual.md, rule 1): a [calendar] gets Google's 24 calendar colours, anything
 * else its 11 event colours. [allowDefault] offers the calendar's own colour (null), named
 * [defaultLabel] when given.
 */
@Composable
fun ColorPicker(
    current: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
    allowDefault: Boolean = true,
    calendar: Boolean = false,
    defaultLabel: String? = null,
) {
    val palette = if (calendar) SettingsCodec.CALENDAR_COLORS.map { it.key to it.color } else SettingsCodec.GOOGLE_COLORS
    InputSheet(
        title = stringResource(R.string.color),
        onDismiss = onDismiss,
        primary = if (allowDefault) PanelAction(defaultLabel ?: stringResource(R.string.color_default)) { onPick(null) } else null,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            palette.forEach { (key, c) ->
                val name = stringResource(googleColorLabel(key))
                Swatch(hexColor(c), c.equals(current, true), name) { onPick(c) }
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, on: Boolean, name: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).semantics { contentDescription = name; selected = on }) {
        Box(contentAlignment = Alignment.Center) {
            ColorDot(color, size = 32)
            // The chosen colour carries a check, so it doesn't rely on colour alone.
            if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = if (color.luminance() > 0.45f) Color.Black else Color.White)
        }
    }
}

