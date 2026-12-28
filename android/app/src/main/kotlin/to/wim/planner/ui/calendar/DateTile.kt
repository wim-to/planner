package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.Format
import java.time.LocalDate

/**
 * A date in the calendar, the same everywhere (Wim, 2026-12-28): the one that counts is [filled] (the chosen
 * day on a phone, today where the whole week or month shows), and today has a [ring] where another day is the
 * chosen one. The name a screen reader hears goes on the element around it.
 */
@Composable
internal fun DateTile(
    text: String,
    filled: Boolean,
    ring: Boolean,
    shape: Shape,
    style: TextStyle,
    modifier: Modifier = Modifier,
    other: Boolean = false,
    hovered: Boolean = false,
    /** What stands beside the number (the day line's icons); the number then goes to the start. */
    beside: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val fill = when {
        hovered -> colors.primaryContainer
        filled -> colors.primary
        else -> Color.Transparent
    }
    Box(
        modifier.clip(shape).background(fill)
            .then(if (ring && !filled || hovered) Modifier.border(2.dp, colors.primary, shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val number = @Composable {
            Text(
                text,
                style = style,
                fontWeight = if (other && !filled) FontWeight.Normal else FontWeight.SemiBold,
                color = when {
                    hovered -> colors.onPrimaryContainer
                    filled -> colors.onPrimary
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

/** The ground of a Saturday or Sunday in every view: a breath of grey, no colour (Wim, 2026-12-28). */
@Composable
internal fun weekendFill(day: LocalDate): Color {
    if (day.dayOfWeek.value < 6) return Color.Transparent
    val colors = MaterialTheme.colorScheme
    return colors.onSurface.copy(alpha = if (colors.surfaceContainerLowest.luminance() < 0.5f) 0.07f else 0.04f)
}

/**
 * Before the days of a week on a wide screen: its number with the arrow that opens it, in the same place as
 * the one that closes it ([open]) above the hours. While something is dragged it can be held on it ([held], 0 to 1).
 */
@Composable
internal fun WeekToggle(number: Int, open: Boolean, held: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = if (open) stringResource(R.string.to_month) else stringResource(R.string.open_week, number)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = label }.padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, softWrap = false)
        Icon(
            if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null,
            Modifier.size(28.dp).background(if (held > 0f) colors.primary.copy(alpha = 0.2f + 0.8f * held) else Color.Transparent, CircleShape).padding(2.dp),
            tint = if (held > 0.5f) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

/** The width of the hours' names; on a wide screen also of the week's arrow ([WeekToggle]), so both keep their place. */
internal val GUTTER = 44.dp
internal val WIDE_GUTTER = 48.dp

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

