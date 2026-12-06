package to.wim.planner.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.material3.ColorScheme as TileColorScheme

/**
 * The phone app's dark palette (app: ui/theme/Theme.kt, DarkColors, seed #2D7FF9) on the watch's
 * black, so the watch shows the same blue, containers and text colours as Planner on the phone.
 * The app always uses it, as the phone app does; tiles take the watch's own colours where Wear OS
 * offers them, as the phone's widgets take Material You, and this palette otherwise.
 */
internal object PlannerColors {
    const val PRIMARY = 0xFFB0C6FF.toInt()
    const val PRIMARY_DIM = 0xFF9AB3F0.toInt()
    const val ON_PRIMARY = 0xFF002D6E.toInt()
    const val PRIMARY_CONTAINER = 0xFF1F4594.toInt()
    const val ON_PRIMARY_CONTAINER = 0xFFD9E2FF.toInt()
    const val SECONDARY = 0xFFBFC6DC.toInt()
    const val SECONDARY_DIM = 0xFFA9B0C5.toInt()
    const val ON_SECONDARY = 0xFF293041.toInt()
    const val SECONDARY_CONTAINER = 0xFF3F4759.toInt()
    const val ON_SECONDARY_CONTAINER = 0xFFDBE2F9.toInt()
    const val TERTIARY = 0xFFDEBCDF.toInt()
    const val TERTIARY_DIM = 0xFFC7A6C8.toInt()
    const val ON_TERTIARY = 0xFF402843.toInt()
    const val TERTIARY_CONTAINER = 0xFF583E5B.toInt()
    const val ON_TERTIARY_CONTAINER = 0xFFFBD7FC.toInt()
    const val SURFACE_CONTAINER_LOW = 0xFF1A1B21.toInt()
    const val SURFACE_CONTAINER = 0xFF1E1F25.toInt()
    const val SURFACE_CONTAINER_HIGH = 0xFF282A2F.toInt()
    const val ON_SURFACE = 0xFFE2E2E9.toInt()
    const val ON_SURFACE_VARIANT = 0xFFC5C6D0.toInt()
    const val OUTLINE = 0xFF8F9099.toInt()
    const val OUTLINE_VARIANT = 0xFF44474F.toInt()
    const val BACKGROUND = 0xFF000000.toInt()
    const val ON_BACKGROUND = 0xFFE2E2E9.toInt()
    const val ERROR = 0xFFFFB4AB.toInt()
    const val ERROR_DIM = 0xFFE89D95.toInt()
    const val ON_ERROR = 0xFF690005.toInt()
    const val ERROR_CONTAINER = 0xFF93000A.toInt()
    const val ON_ERROR_CONTAINER = 0xFFFFDAD6.toInt()
}

private fun c(argb: Int) = Color(argb)

private val colors = with(PlannerColors) {
    ColorScheme(
        primary = c(PRIMARY), primaryDim = c(PRIMARY_DIM), primaryContainer = c(PRIMARY_CONTAINER),
        onPrimary = c(ON_PRIMARY), onPrimaryContainer = c(ON_PRIMARY_CONTAINER),
        secondary = c(SECONDARY), secondaryDim = c(SECONDARY_DIM), secondaryContainer = c(SECONDARY_CONTAINER),
        onSecondary = c(ON_SECONDARY), onSecondaryContainer = c(ON_SECONDARY_CONTAINER),
        tertiary = c(TERTIARY), tertiaryDim = c(TERTIARY_DIM), tertiaryContainer = c(TERTIARY_CONTAINER),
        onTertiary = c(ON_TERTIARY), onTertiaryContainer = c(ON_TERTIARY_CONTAINER),
        surfaceContainerLow = c(SURFACE_CONTAINER_LOW), surfaceContainer = c(SURFACE_CONTAINER), surfaceContainerHigh = c(SURFACE_CONTAINER_HIGH),
        onSurface = c(ON_SURFACE), onSurfaceVariant = c(ON_SURFACE_VARIANT),
        outline = c(OUTLINE), outlineVariant = c(OUTLINE_VARIANT),
        background = c(BACKGROUND), onBackground = c(ON_BACKGROUND),
        error = c(ERROR), errorDim = c(ERROR_DIM), errorContainer = c(ERROR_CONTAINER), onError = c(ON_ERROR), onErrorContainer = c(ON_ERROR_CONTAINER),
    )
}

/** The same palette for tiles, used where the watch offers no colours of its own. */
internal val tileColors: TileColorScheme = with(PlannerColors) {
    fun l(argb: Int) = LayoutColor(argb)
    TileColorScheme(
        primary = l(PRIMARY), primaryDim = l(PRIMARY_DIM), primaryContainer = l(PRIMARY_CONTAINER),
        onPrimary = l(ON_PRIMARY), onPrimaryContainer = l(ON_PRIMARY_CONTAINER),
        secondary = l(SECONDARY), secondaryDim = l(SECONDARY_DIM), secondaryContainer = l(SECONDARY_CONTAINER),
        onSecondary = l(ON_SECONDARY), onSecondaryContainer = l(ON_SECONDARY_CONTAINER),
        tertiary = l(TERTIARY), tertiaryDim = l(TERTIARY_DIM), tertiaryContainer = l(TERTIARY_CONTAINER),
        onTertiary = l(ON_TERTIARY), onTertiaryContainer = l(ON_TERTIARY_CONTAINER),
        surfaceContainerLow = l(SURFACE_CONTAINER_LOW), surfaceContainer = l(SURFACE_CONTAINER), surfaceContainerHigh = l(SURFACE_CONTAINER_HIGH),
        onSurface = l(ON_SURFACE), onSurfaceVariant = l(ON_SURFACE_VARIANT),
        outline = l(OUTLINE), outlineVariant = l(OUTLINE_VARIANT),
        background = l(BACKGROUND), onBackground = l(ON_BACKGROUND),
        error = l(ERROR), errorDim = l(ERROR_DIM), errorContainer = l(ERROR_CONTAINER), onError = l(ON_ERROR), onErrorContainer = l(ON_ERROR_CONTAINER),
    )
}

@Composable
fun PlannerWearTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)
