package to.wim.planner.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.DayLabels

/** One label of the day line: its kind, its event, its shown name and its calendar's colour. */
data class LineLabel(val kind: DayLabels.Kind, val event: CalEvent, val title: String, val color: Color)

/** The icon of a label: a flag for a holiday, a cake for birthdays, a plane, the place of a working location. */
fun labelIcon(kind: DayLabels.Kind, e: CalEvent?): ImageVector = when (kind) {
    DayLabels.Kind.HOLIDAY -> Icons.Outlined.Flag
    DayLabels.Kind.BIRTHDAY -> Icons.Outlined.Cake
    DayLabels.Kind.AWAY -> Icons.Outlined.FlightTakeoff
    DayLabels.Kind.LOCATION -> statusIcon(e) ?: Icons.Outlined.Flag
}

/** The day line's groups of [labels] ([DayLabels.groups]). */
fun lineGroups(labels: List<LineLabel>): List<DayLabels.Group<LineLabel>> = DayLabels.groups(labels, { it.kind }, { it.title })

/**
 * The day line (Wim, 2026-12-09): holidays, birthdays, a whole day out of office and the working
 * location as one quiet line of icons and names in onSurfaceVariant, not as blocks. Supporting text,
 * not chips (Material: chips are actions). A group opens its event, or the day when it holds several
 * (birthdays). [iconsOnly] for narrow places (centred unless [center] is false): one icon per group, with the count when more than one.
 * Windows: DayLine in Calendar.jsx.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayLine(
    labels: List<LineLabel>,
    iconsOnly: Boolean,
    center: Boolean = true,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val groups = lineGroups(labels)
    if (groups.isEmpty()) return
    val text = MaterialTheme.colorScheme.onSurfaceVariant
    val group: @Composable (DayLabels.Group<LineLabel>, Modifier) -> Unit = { g, m ->
        val names = g.items.joinToString(", ") { it.title }
        // Holidays and birthdays in their calendar's colour, the status labels in the text colour.
        val tint = if (g.kind == DayLabels.Kind.HOLIDAY || g.kind == DayLabels.Kind.BIRTHDAY) g.items[0].color else text
        Row(
            m.heightIn(min = 20.dp)
                .clickable(role = Role.Button) { if (g.items.size == 1) onOpenEvent(g.items[0].event) else onOpenDay() }
                .semantics(mergeDescendants = true) { contentDescription = names },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Every icon exactly the same size (Wim, 2026-12-09): never squeezed by a narrow column.
            Icon(labelIcon(g.kind, g.items[0].event), null, Modifier.requiredSize(ICON), tint = tint)
            if (iconsOnly) {
                if (g.items.size > 1) Text(g.items.size.toString(), style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, softWrap = false)
            } else {
                Spacer(Modifier.width(3.dp))
                // Each group shares the room and ends in "…" when it has too little.
                Text(names, style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (iconsOnly) {
        // Icons that don't fit a narrow column go to a next line rather than shrink.
        val h = if (center) Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(4.dp)
        FlowRow(modifier, horizontalArrangement = h, itemVerticalAlignment = Alignment.CenterVertically) {
            groups.forEach { g -> group(g, Modifier) }
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { g -> group(g, Modifier.weight(1f, fill = false)) }
        }
    }
}

private val ICON = 14.dp
