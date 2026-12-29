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
    /** Behind the hours, dates and all-day items, and around everything on a phone, with the top bar. */
    val backdrop: Color,
    /** An hour block, and under Planning. */
    val panel: Color,
    /** Maand: a day of the chosen month, and one of another month. Weekend days look like the others (Wim, 2026-12-29). */
    val day: Color,
    val outside: Color,
)

internal fun calendarTones(s: ColorScheme): CalendarTones =
    if (s.surface.luminance() < 0.5f) CalendarTones(s.surface, s.surfaceContainer, s.surfaceContainerHighest, s.surfaceContainerLow)
    else CalendarTones(s.surfaceContainer, s.surfaceContainerLowest, s.surfaceContainerLowest, s.surfaceContainerLow)

@Composable
internal fun calendarTones(): CalendarTones = calendarTones(MaterialTheme.colorScheme)
