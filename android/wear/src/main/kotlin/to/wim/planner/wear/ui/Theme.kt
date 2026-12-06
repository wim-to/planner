package to.wim.planner.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

/** Planner's blue (seed #2b5bb5) on black, as on the mockups (docs/design.md, "Watch"). */
private val colors = ColorScheme(
    primary = Color(0xFFB0C6FF),
    primaryDim = Color(0xFF9DB4EE),
    primaryContainer = Color(0xFF2F4A7E),
    onPrimary = Color(0xFF0E2F63),
    onPrimaryContainer = Color(0xFFDAE2FF),
    tertiary = Color(0xFFE5BAD8),
    tertiaryContainer = Color(0xFF5D3F57),
    onTertiaryContainer = Color(0xFFFFD7F2),
    surfaceContainerLow = Color(0xFF1A1C22),
    surfaceContainer = Color(0xFF1E2129),
    surfaceContainerHigh = Color(0xFF292C35),
    onSurface = Color(0xFFE3E2E9),
    onSurfaceVariant = Color(0xFFC4C6D0),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun PlannerWearTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
