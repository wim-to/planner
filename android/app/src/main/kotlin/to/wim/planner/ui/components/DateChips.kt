package to.wim.planner.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DeadlineLabel
import to.wim.planner.ui.Format
import to.wim.planner.ui.theme.DeadlineColors
import java.time.ZoneId

/**
 * "Today" and "tomorrow" in a deadline's label: lowercase in rows and chips, like every date there
 * (docs/planner-spec.md), capitalised in the long form. Windows: `deadlineText` in lib/deadlineLabel.js.
 */
object DeadlineWords {
    fun today(long: Boolean): Int = if (long) R.string.deadline_today else R.string.deadline_today_row
    fun tomorrow(long: Boolean): Int = if (long) R.string.deadline_tomorrow else R.string.deadline_tomorrow_row
}

/** The words of a deadline's label: "4 dagen te laat", "vandaag, 17:00", "morgen" or the day
 * (capitalised in the long form). */
@Composable
fun deadlineText(label: DeadlineLabel.Label, zone: ZoneId, long: Boolean = false): String {
    val time = if (label.hasTime) ", " + Format.time(label.at) else ""
    val today = stringResource(DeadlineWords.today(long))
    val tomorrow = stringResource(DeadlineWords.tomorrow(long))
    return when (label.kind) {
        DeadlineLabel.Kind.Late ->
            if (label.days == 0) today + time
            else pluralStringResource(R.plurals.deadline_late_days, label.days, label.days)
        DeadlineLabel.Kind.Today -> today + time
        DeadlineLabel.Kind.Tomorrow -> tomorrow + time
        DeadlineLabel.Kind.Left -> {
            val day = Format.dayMedium(Dates.dayOf(label.at, zone))
            if (long || label.hasTime) day + time else day
        }
    }
}

/**
 * A task's deadline as a small label coloured by the time left (Wim, 2026-12-12): late in the error
 * colours with a filled flag, today or tomorrow in a fixed orange with a filled flag, later neutral
 * with an outlined flag and the date. Always words beside the colour; it never wraps.
 */
@Composable
fun DeadlineChip(value: String?, now: Long, zone: ZoneId, long: Boolean = false, done: Boolean = false) {
    val found = DeadlineLabel.of(value, now, zone) ?: return
    // A finished task's deadline is never late or urgent: just its day.
    val label = if (done) found.copy(kind = DeadlineLabel.Kind.Left) else found
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val (bg, fg) = when (label.urgency) {
        DeadlineLabel.Urgency.Late -> scheme.errorContainer to scheme.onErrorContainer
        DeadlineLabel.Urgency.Soon -> if (dark) DeadlineColors.SoonDark else DeadlineColors.SoonLight
        DeadlineLabel.Urgency.Later -> Color.Transparent to scheme.onSurfaceVariant
    }
    val icon = if (label.urgency == DeadlineLabel.Urgency.Later) Icons.Outlined.Flag else Icons.Rounded.Flag
    DateLabel(icon, stringResource(R.string.field_deadline), deadlineText(label, zone, long), bg, fg, outlined = label.urgency == DeadlineLabel.Urgency.Later)
}

/** A task's planning as a neutral tinted label with its day and time ("Za 13 dec 10:00–11:00"); error colours once it is past. */
@Composable
fun PlanChip(text: String, past: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = if (past) scheme.errorContainer to scheme.onErrorContainer else scheme.secondaryContainer to scheme.onSecondaryContainer
    DateLabel(Icons.Outlined.EventAvailable, stringResource(R.string.task_planned), text, bg, fg)
}

@Composable
private fun DateLabel(icon: ImageVector?, iconLabel: String?, text: String, bg: Color, fg: Color, outlined: Boolean = false, iconTint: Color = fg) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier.clip(shape).background(bg)
            .then(if (outlined) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape) else Modifier)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon != null) Icon(icon, iconLabel, Modifier.size(14.dp), tint = iconTint)
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** "Loopt · 0:42:10": a running timer's state beside its project, in the planning label's tint. */
@Composable
fun RunningChip(text: String) {
    val scheme = MaterialTheme.colorScheme
    DateLabel(Icons.Rounded.PlayArrow, null, text, scheme.secondaryContainer, scheme.onSecondaryContainer)
}

/**
 * A ClickUp task's priority beside its status, read-only: a neutral label with a bars icon (not a
 * flag, which the deadline uses), the icon tinted by its level. The same as the PC's PriorityChip.
 */
@Composable
fun PriorityChip(value: String) {
    val scheme = MaterialTheme.colorScheme
    val (label, tint) = when (value) {
        "urgent" -> stringResource(R.string.priority_urgent) to scheme.error
        "high" -> stringResource(R.string.priority_high) to (if (scheme.surface.luminance() < 0.5f) DeadlineColors.SoonDark else DeadlineColors.SoonLight).second
        "normal" -> stringResource(R.string.priority_normal) to scheme.primary
        "low" -> stringResource(R.string.priority_low) to scheme.onSurfaceVariant
        else -> value to scheme.onSurfaceVariant
    }
    DateLabel(Icons.Outlined.BarChart, stringResource(R.string.task_priority), label, scheme.surfaceContainerHigh, scheme.onSurfaceVariant, iconTint = tint)
}

/** A ClickUp tag, read-only. */
@Composable
fun TagChip(name: String) {
    val scheme = MaterialTheme.colorScheme
    DateLabel(null, null, name, scheme.surfaceContainerHigh, scheme.onSurfaceVariant)
}
