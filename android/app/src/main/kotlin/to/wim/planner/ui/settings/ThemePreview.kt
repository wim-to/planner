package to.wim.planner.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import to.wim.planner.ui.theme.DarkColors
import to.wim.planner.ui.theme.LightColors

/**
 * The light and the dark theme side by side, each a small calendar in its own colours (the
 * wallpaper's with dynamic color on). The one in use has the outline. A picture only: the
 * choice itself is the row of options under it.
 */
@Composable
fun ThemePreview(theme: String, dynamicColor: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val light = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicLightColorScheme(context) else LightColors
    val dark = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(context) else DarkColors
    val darkInUse = theme == "dark" || (theme != "light" && isSystemInDarkTheme())
    Row(modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MiniCalendar(light, inUse = !darkInUse, Modifier.weight(1f))
        MiniCalendar(dark, inUse = darkInUse, Modifier.weight(1f))
    }
}

private val Screen = RoundedCornerShape(12.dp)
private val Block = RoundedCornerShape(4.dp)

@Composable
private fun MiniCalendar(scheme: ColorScheme, inUse: Boolean, modifier: Modifier = Modifier) {
    val outline = if (inUse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier
            .height(96.dp)
            .clip(Screen)
            .background(scheme.surface)
            .border(if (inUse) 2.dp else 1.dp, outline, Screen)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(40.dp).height(6.dp).background(scheme.onSurface, CircleShape))
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Day(Modifier.weight(1f), scheme.primaryContainer to 1f, scheme.primary to 2f)
            Day(Modifier.weight(1f), scheme.surfaceContainerHighest to 2f, scheme.tertiaryContainer to 1f)
            Day(Modifier.weight(1f), scheme.secondaryContainer to 1f, scheme.surfaceContainerHighest to 1f, scheme.primary to 1f)
        }
    }
}

/** One day column: blocks of a colour and a relative height. */
@Composable
private fun Day(modifier: Modifier, vararg blocks: Pair<Color, Float>) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        blocks.forEach { (color, height) -> Box(Modifier.fillMaxWidth().weight(height).background(color, Block)) }
    }
}
