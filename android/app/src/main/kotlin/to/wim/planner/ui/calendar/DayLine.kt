package to.wim.planner.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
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
 * not chips (Material: chips are actions). Each name opens its own event; where only icons show, an icon opens its event, or the day when
 * its group holds several. [iconsOnly] for narrow places (centred unless [center] is false): one icon per group, with the count when more than one.
 * Windows: DayLine in Calendar.jsx.
 */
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
        // Every icon exactly the same size (Wim, 2026-12-09): never squeezed by a narrow column.
        val icon = @Composable { Icon(labelIcon(g.kind, g.items[0].event), null, Modifier.requiredSize(ICON), tint = tint) }
        if (iconsOnly) {
            // One icon for the group: it opens its event, or the day when it holds several.
            val n = DayLabels.iconCount(g) { it.title }
            Row(
                m.heightIn(min = 20.dp)
                    .clickable(role = Role.Button) { if (g.items.size == 1) onOpenEvent(g.items[0].event) else onOpenDay() }
                    .semantics(mergeDescendants = true) { contentDescription = names },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon()
                if (n > 1) Text(n.toString(), style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, softWrap = false)
            }
        } else {
            // With names, every item is its own name that opens its own event, also two of the same
            // out of office from two calendars (Wim, 2026-12-09).
            Row(m.heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.width(3.dp))
                g.items.forEachIndexed { i, l ->
                    if (i > 0) Text(", ", style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, softWrap = false)
                    // Each name shares the room and ends in "…" when it has too little.
                    Text(
                        l.title,
                        Modifier.weight(1f, fill = false).clickable(role = Role.Button) { onOpenEvent(l.event) },
                        style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    if (iconsOnly) {
        // One line, never wrapped (Wim, 2026-12-09: a wrapped line pushed the month's day numbers
        // down): as many icons as fit, the rest as "+n", and always at least one icon.
        BoxWithConstraints(modifier.clipToBounds()) {
            val counts = groups.map { DayLabels.iconCount(it) { l -> l.title } }
            val (fit, more) = iconsThatFit(maxWidth, counts)
            val h = if (center) Arrangement.spacedBy(GAP, Alignment.CenterHorizontally) else Arrangement.spacedBy(GAP)
            Row(Modifier.fillMaxWidth().heightIn(min = 20.dp), horizontalArrangement = h, verticalAlignment = Alignment.CenterVertically) {
                groups.take(fit).forEach { g -> group(g, Modifier) }
                val rest = groups.size - fit
                if (more && rest > 0) {
                    Text(
                        "+$rest",
                        Modifier.clickable(role = Role.Button, onClick = onOpenDay),
                        style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { g -> group(g, Modifier.weight(1f, fill = false)) }
        }
    }
}

private val ICON = 14.dp
private val GAP = 4.dp

/** Room for a count beside an icon, and for the "+n" after the icons. */
private val COUNT = 8.dp
private val MORE = 14.dp

/**
 * How many of a day's icon groups (with [counts], the number beside each) fit in [width] on one
 * line, and whether "+n" for the rest fits after them. At least one icon, so a day with something
 * always shows it; where not even that and "+n" fit (a narrow month cell), only the first icon.
 */
internal fun iconsThatFit(width: Dp, counts: List<Int>): Pair<Int, Boolean> {
    fun w(c: Int) = ICON + if (c > 1) COUNT else 0.dp
    val all = counts.fold(0.dp) { acc, c -> acc + w(c) } + GAP * (counts.size - 1).coerceAtLeast(0)
    if (all <= width) return counts.size to false
    var used = 0.dp
    var k = 0
    for (c in counts) {
        val next = used + (if (k > 0) GAP else 0.dp) + w(c)
        if (next + GAP + MORE > width) break
        used = next
        k++
    }
    return if (k == 0) 1 to false else k to true
}
