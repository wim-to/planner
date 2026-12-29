package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.data.model.CalEvent
import to.wim.planner.R
import to.wim.planner.data.model.DayLabels
import to.wim.planner.ui.components.lightened
import to.wim.planner.watch.CompactIcons

/**
 * One label of the day line: its kind, its event, its shown name, its calendar's colour and, for a
 * compact calendar, that calendar's icon ([DayLabels.calIcon]).
 */
data class LineLabel(val kind: DayLabels.Kind, val event: CalEvent, val title: String, val color: Color, val icon: String? = null)

/** The icon of a label: its calendar's icon, a plane for out of office, the place of a working location. */
fun labelIcon(l: LineLabel): ImageVector = when (l.kind) {
    DayLabels.Kind.CALENDAR -> CompactIcons.of(l.icon)
    DayLabels.Kind.AWAY -> Icons.Outlined.FlightTakeoff
    DayLabels.Kind.LOCATION -> statusIcon(l.event) ?: Icons.Outlined.Flag
}

/** The day line's groups of [labels] in the icon order ([DayLabels.groups]). */
fun lineGroups(labels: List<LineLabel>, rank: (String) -> Int): List<DayLabels.Group<LineLabel>> =
    DayLabels.groups(labels, { it.kind }, { it.event.calendarId }, rank)

/**
 * The day line (Wim, 2026-12-09; redesigned 2026-12-10): all-day events of compact calendars, a
 * whole day out of office and the working location as one quiet line of icons (in their calendar's
 * colour) and names in onSurfaceVariant, not as blocks, in the order of the Compact list ([rank]).
 * Supporting text, not chips (Material: chips are actions). Each name opens its own event; where
 * only icons show, an icon opens its event, or the day when its entry holds several. [past] for a
 * day before today: the icons fade. [iconsOnly] for narrow places (centred unless [center] is
 * false): one icon per entry, at most [max], and a small dot after them when some don't fit (Wim,
 * 2026-12-12; [DayLabels.iconsShown], [iconSlots]). Windows: DayLine in Calendar.jsx.
 */
@Composable
fun DayLine(
    labels: List<LineLabel>,
    iconsOnly: Boolean,
    rank: (String) -> Int,
    max: Int = 3,
    small: Boolean = false,
    center: Boolean = true,
    past: Boolean = false,
    onOpenEvent: (CalEvent) -> Unit,
    /** Null: the icons are no buttons, a tap or hold is for the day under them. */
    onOpenDay: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val groups = lineGroups(labels, rank)
    if (groups.isEmpty()) return
    val text = MaterialTheme.colorScheme.onSurfaceVariant
    val group: @Composable (DayLabels.Group<LineLabel>, Modifier) -> Unit = { g, m ->
        val names = g.items.joinToString(", ") { it.title }
        // Every icon in its calendar's colour; out of office and working location in the colour of
        // the calendar they belong to (Wim, 2026-12-10). A day that is over: the icons fade as past
        // events do (Wim, 2026-12-10). Windows: .day-line.past.
        val tint = pastIcon(lightened(g.items[0].color), past)
        // Every icon exactly the same size (Wim, 2026-12-09): never squeezed by a narrow column.
        val icon = @Composable { Icon(labelIcon(g.items[0]), null, Modifier.requiredSize(if (small) SMALL_ICON else ICON), tint = tint) }
        if (iconsOnly) {
            // One icon for the entry, without a count (Wim, 2026-12-09): it opens its event, or the
            // day when it holds several.
            Row(
                m.heightIn(min = DAY_LINE)
                    .then(if (onOpenDay == null) Modifier else Modifier.clickable(role = Role.Button) { if (g.items.size == 1) onOpenEvent(g.items[0].event) else onOpenDay() })
                    .semantics(mergeDescendants = true) { contentDescription = names },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                icon()
            }
        } else {
            // With names, every item is its own name that opens its own event (Wim, 2026-12-09).
            Row(m.heightIn(min = DAY_LINE), verticalAlignment = Alignment.CenterVertically) {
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
        // down): at most [max] icons, a dot when some don't fit, and always at least one icon.
        BoxWithConstraints(modifier.clipToBounds()) {
            val size = if (small) SMALL_ICON else ICON
            val gap = if (small) SMALL_GAP else GAP
            val (fit, rest) = iconSlots(maxWidth, groups.size, max, size, gap)
            val h = if (center) Arrangement.spacedBy(gap, Alignment.CenterHorizontally) else Arrangement.spacedBy(gap)
            Row(Modifier.fillMaxWidth().heightIn(min = DAY_LINE), horizontalArrangement = h, verticalAlignment = Alignment.CenterVertically) {
                groups.take(fit).forEach { g -> group(g, Modifier) }
                if (rest > 0) {
                    // The dot: there are more than fit (Wim, 2026-12-12, instead of "+n"). Opens the day.
                    val more = pluralStringResource(R.plurals.month_more, rest, rest)
                    Box(
                        Modifier.heightIn(min = DAY_LINE)
                            .then(if (onOpenDay == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpenDay))
                            .semantics { contentDescription = more },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(DOT).background(pastIcon(text, past), CircleShape))
                    }
                }
            }
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { g -> group(g, Modifier.weight(1f, fill = false)) }
        }
    }
}

/** A day line icon on a day that is over: halfway to the surface, as Windows' `.day-line.past .dl-icon`. */
@Composable
fun pastIcon(color: Color, past: Boolean): Color = if (past) lerp(color, MaterialTheme.colorScheme.surface, PAST_ICON) else color

/** How far a past day's icons fade toward the surface. */
internal const val PAST_ICON = 0.5f

/** The height of the line of icons. */
internal val DAY_LINE = 20.dp

private val ICON = 14.dp
private val GAP = 4.dp

/**
 * A phone's month cell (about 33 dp beside the date): icons as small as the date's digits and closer
 * together, so two icons and the dot fit (Wim, 2026-12-12). Windows: .mhead in index.css.
 */
internal val SMALL_ICON = 12.dp
internal val SMALL_GAP = 2.dp

/** The dot after the icons when some don't fit. Windows: MORE_DOT and .dl-dot. */
internal val DOT = 4.dp

/**
 * How many of a day's [n] icons fit in [width] on one line with the dot after them when some don't
 * fit. At least one icon, so a day with something always shows it, and the dot whenever one is
 * hidden: the last icon makes room for it (a phone's month cell: 1 icon and the dot).
 */
internal fun iconsThatFit(width: Dp, n: Int, icon: Dp = ICON, gap: Dp = GAP): Pair<Int, Boolean> {
    if (n == 0) return 0 to false
    if (icon * n + gap * (n - 1) <= width) return n to false
    var k = 1
    while (k < n - 1 && icon * (k + 1) + gap * (k + 1) + DOT <= width) k++
    return k to true
}

/**
 * How many of a day's [n] icons show in [width] with at most [max] places, and how many hide behind
 * the dot: [DayLabels.iconsShown], or where even that is too wide for the column, [iconsThatFit].
 */
internal fun iconSlots(width: Dp, n: Int, max: Int, icon: Dp = ICON, gap: Dp = GAP): Pair<Int, Int> {
    val (shown, rest) = DayLabels.iconsShown(n, max)
    val need = icon * shown + gap * (shown - 1).coerceAtLeast(0) + if (rest > 0) gap + DOT else 0.dp
    if (need <= width) return shown to rest
    val (fit, _) = iconsThatFit(width, n, icon, gap)
    return fit to n - fit
}
