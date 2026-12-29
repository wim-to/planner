package to.wim.planner.ui.calendar

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * The surfaces of the calendar, from the tinted top of a phone to a day of the chosen month. What counts
 * most is the lightest, in light and in dark (Wim, 2026-12-29: in dark the chosen month was nearly black,
 * darker than everything around it).
 */
internal data class CalendarTones(
    /** Around everything on a phone, with the top bar. */
    val backdrop: Color,
    /** Under the hours and Planning. */
    val panel: Color,
    /** A day of the week row. */
    val tile: Color,
    /** Maand: a weekday of the chosen month, a weekend day of it, and a day of another month. */
    val day: Color,
    val weekend: Color,
    val outside: Color,
)

internal fun calendarTones(s: ColorScheme): CalendarTones =
    if (s.surface.luminance() < 0.5f) CalendarTones(s.surface, s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest, s.surfaceContainerHigh, s.surfaceContainerLow)
    else CalendarTones(s.surfaceContainer, s.surfaceContainerLowest, s.surfaceContainerLowest, s.surfaceContainerLowest, s.surface, s.surfaceContainerLow)

@Composable
internal fun calendarTones(): CalendarTones = calendarTones(MaterialTheme.colorScheme)
