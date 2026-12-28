package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.Format
import to.wim.planner.viewmodel.CalendarStage
import java.time.LocalDate

/** How much of the primary colour each tint ([CalendarStage.tint]) mixes into the surface; less in the dark theme, so the light number stays readable. */
private val TINTS = listOf(0f, 0.10f, 0.18f, 0.28f, 0.40f, 0.55f)
private val DARK_TINTS = listOf(0f, 0.10f, 0.16f, 0.22f, 0.30f, 0.38f)

/** A date of another month keeps this part of its tint, as its number is quieter too. */
private const val OTHER_MONTH = 0.4f

/**
 * A date in the calendar, the same in every stage (Wim, 2026-12-28): a tile tinted by the hours planned
 * on that day; the chosen day is filled, today has a ring. [strength]: the tint, 0 to 5. The name a screen
 * reader hears goes on the element around it.
 */
@Composable
internal fun DateTile(
    text: String,
    strength: Int,
    chosen: Boolean,
    today: Boolean,
    shape: Shape,
    style: TextStyle,
    modifier: Modifier = Modifier,
    other: Boolean = false,
    hovered: Boolean = false,
    /** What stands beside the number (the day line's icons); the number then goes to the start. */
    beside: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val ground = colors.surfaceContainerLowest
    val tints = if (ground.luminance() < 0.5f) DARK_TINTS else TINTS
    val fill = when {
        hovered -> colors.primaryContainer
        chosen -> colors.primary
        else -> lerp(ground, colors.primary, tints[strength] * if (other) OTHER_MONTH else 1f)
    }
    Box(
        modifier.clip(shape).background(fill)
            .then(if (today || hovered) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            // Today and chosen: the ring stays apart from the fill.
            .then(if (today && chosen && !hovered) Modifier.padding(2.dp).border(1.5.dp, ground, shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val number = @Composable {
            Text(
                text,
                style = style,
                fontWeight = if (other && !chosen) FontWeight.Normal else FontWeight.SemiBold,
                color = when {
                    hovered -> colors.onPrimaryContainer
                    chosen -> colors.onPrimary
                    other -> colors.onSurfaceVariant
                    else -> colors.onSurface
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }
        if (beside == null) number()
        else Row(Modifier.fillMaxWidth().padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            number()
            beside()
        }
    }
}

/** The line with the weekdays' names, as high in every stage. */
internal val NAMES_HEIGHT: androidx.compose.ui.unit.Dp @Composable get() = 24.dp * LocalDensity.current.fontScale.coerceIn(1f, DENSE_MAX_FONT_SCALE)

/** The name of a weekday above its dates; today's in the primary colour. */
@Composable
internal fun WeekdayName(day: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val isToday = day.dayOfWeek == today.dayOfWeek
    Text(
        Format.dayShort(day),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (isToday) FontWeight.Bold else null,
        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = 1,
        softWrap = false,
    )
}

/** The minutes planned per day ([dayMinutes]), each day worked out once per change of the data. */
@Composable
internal fun rememberDayLoad(model: CalendarModel): (LocalDate) -> Int {
    val cache = remember(model.content) { HashMap<LocalDate, Int>() }
    return remember(cache) { { day -> cache.getOrPut(day) { dayMinutes(day, model) } } }
}

/** What a screen reader says for a date: the day and the time planned on it. */
@Composable
internal fun dateLabel(day: LocalDate, minutes: Int): String {
    if (minutes <= 0) return Format.dayLong(day)
    return Format.dayLong(day) + ", " + stringResource(R.string.goal_part_planned, Format.duration(minutes.toLong(), stringResource(R.string.hour_short)))
}

