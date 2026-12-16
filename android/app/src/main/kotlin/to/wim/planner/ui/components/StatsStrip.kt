package to.wim.planner.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import to.wim.planner.data.model.StatsPart
import to.wim.planner.data.model.Stats

/** The grey of "Overig" and of a part without a colour of its own. */
val STATS_GREY: Color
    @Composable get() = MaterialTheme.colorScheme.outline

/**
 * The period line over the number (Wim, 2026-12-14): its name and its days ("Deze week · 14–20
 * dec"), none for Alle, Achterstallig and Zonder datum.
 */
fun statsPeriodText(name: String, days: Pair<LocalDate, LocalDate>?, locale: Locale = Locale.getDefault()): String {
    if (days == null) return name
    return "$name · " + statsDaysText(days.first, days.second, locale)
}

/**
 * The days as the PC writes them (Intl formatRange): "14–20 dec" within a month, "28 nov – 4 dec"
 * across months, with the year only across a new year.
 */
fun statsDaysText(a: LocalDate, b: LocalDate, locale: Locale = Locale.getDefault()): String {
    val dm = DateTimeFormatter.ofPattern("d MMM", locale)
    fun clean(s: String) = s.replace(".", "")
    return when {
        a == b -> clean(dm.format(a))
        a.year != b.year -> {
            val dmy = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
            clean(dmy.format(a)) + " – " + clean(dmy.format(b))
        }
        a.month == b.month -> "${a.dayOfMonth}–" + clean(dm.format(b))
        else -> clean(dm.format(a)) + " – " + clean(dm.format(b))
    }
}

/** The days a period covers, [first, last], or null for Alle. */
fun statsPeriodDays(p: TimePeriod, today: LocalDate, weekStart: Int): Pair<LocalDate, LocalDate>? = when (p.kind) {
    TimePeriod.Kind.ALL -> null
    TimePeriod.Kind.CUSTOM -> if (p.from != null && p.to != null) p.from to p.to else null
    else -> TimePeriods.range(p, today, weekStart).let { (a, b) -> a to b.minusDays(1) }
}

/** "↑ 3 meer dan vorige week": nothing without a stretch before (Alle, Volgende week). */
@Composable
fun StatsCompare(value: Long, prev: Long?, kind: TimePeriod.Kind, fmt: (Long) -> String) {
    if (prev == null) return
    val whenText = stringResource(
        when (kind) {
            TimePeriod.Kind.DAY -> R.string.stats_prev_day
            TimePeriod.Kind.WEEK -> R.string.stats_prev_week
            TimePeriod.Kind.MONTH, TimePeriod.Kind.LAST_MONTH -> R.string.stats_prev_month
            else -> R.string.stats_prev_custom
        },
    )
    val diff = value - prev
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (diff != 0L) Icon(if (diff > 0) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            when {
                diff == 0L -> stringResource(R.string.stats_same, whenText)
                diff > 0 -> stringResource(R.string.stats_more, fmt(diff), whenText)
                else -> stringResource(R.string.stats_less, fmt(-diff), whenText)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A line of detail under the number: [main], then [red] (late, missed) in the error colour. */
@Composable
fun StatsDetail(main: String?, red: String?) {
    if (main == null && red == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (main != null) Text(main, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (main != null && red != null) Text("·", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (red != null) Text(red, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
}

/**
 * Whether the summary around it is folded shut ([StatsStrip]): [StatsParts] then keeps its bar and
 * hides the list under it.
 */
private val LocalStatsFolded = compositionLocalOf { false }

/** The key of the summary in a tab's folded groups ([to.wim.planner.data.model.Fold]): kept on this device per tab. */
const val STATS_FOLD_KEY = "summary"

/**
 * The summary on top of Taken, Routines and Tijd ("Overzicht bovenaan", [Stats]), one design for all
 * three (Wim, 2026-12-14): the period it sums up with its days, a calendar icon in front; the period
 * is a menu of its own ([onPeriod], Wim, 2026-12-16: it sets only what the summary counts), the big number with [unit], a
 * line of detail and the comparison, then the bar with its legend ([body]) and the [side] line under it.
 * With [onFold] it folds (Wim, 2026-12-16): a tap on its top or the chevron in its corner hides all
 * under the bar ([folded]: the list of parts and the side line), kept per tab on this device.
 */
@Composable
fun StatsStrip(
    period: TimePeriod.Kind,
    onPeriod: (TimePeriod.Kind) -> Unit,
    days: Pair<LocalDate, LocalDate>?,
    value: String,
    unit: String?,
    compare: @Composable () -> Unit,
    side: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    small: String? = null,
    folded: Boolean = false,
    onFold: ((Boolean) -> Unit)? = null,
    body: @Composable () -> Unit,
) {
    val label = stringResource(R.string.stats_label)
    val shut = onFold != null && folded
    val state = stringResource(if (shut) R.string.state_collapsed else R.string.state_expanded)
    val action = stringResource(if (shut) R.string.action_expand else R.string.action_collapse)
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).semantics { contentDescription = label }
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .then(
                    if (onFold != null) {
                        Modifier.clickable(onClickLabel = action) { onFold(!folded) }
                            // TalkBack hears whether the list under the bar shows, as a group heading that folds.
                            .semantics(mergeDescendants = true) { stateDescription = state }
                    } else {
                        Modifier
                    },
                )
                .padding(start = 20.dp, end = 20.dp, top = 16.dp),
        ) {
            Column {
                Row(
                    Modifier.heightIn(min = 32.dp).padding(end = if (onFold != null) 32.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Outlined.CalendarToday, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    StatsPeriodMenu(period, onPeriod)
                    if (days != null) Text("· " + statsDaysText(days.first, days.second), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(value, style = MaterialTheme.typography.displaySmall)
                    if (small != null) Text(small, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
                    if (unit != null) Text(unit, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                }
                compare()
            }
            // The chevron in the card's corner, as on a folding group's heading; the whole top is its target.
            if (onFold != null) {
                Icon(
                    if (shut) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    null,
                    Modifier.align(Alignment.TopEnd).size(32.dp).padding(4.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // The gaps above the parts' list and the side line sit inside what folds, never in a spacedBy:
        // a gap between children would vanish at once when the fold ends and make the card jump (Wim, 2026-12-16).
        Column(Modifier.padding(horizontal = 20.dp)) {
            CompositionLocalProvider(LocalStatsFolded provides shut) { body() }
            if (side != null) {
                AnimatedVisibility(!shut, enter = statsFoldEnter(), exit = statsFoldExit()) {
                    Box(Modifier.padding(top = 16.dp)) { side() }
                }
            }
        }
    }
}

/**
 * The summary's own period ("Deze week ▾", Wim, 2026-12-16): a menu of [TimePeriods.STATS] that sets
 * only what the summary counts; the list shows everything (its own period is in the filter).
 */
@Composable
private fun StatsPeriodMenu(period: TimePeriod.Kind, onPeriod: (TimePeriod.Kind) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val options = TimePeriods.STATS
    val labels = options.map { stringResource(to.wim.planner.ui.tasks.periodLabel(it)) }
    val name = stringResource(R.string.period_label)
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).heightIn(min = 32.dp)
                .clickable(role = Role.DropdownList, onClickLabel = name) { open = true }
                .padding(start = 4.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(to.wim.planner.ui.tasks.periodLabel(period)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OptionsMenu(open, onDismissRequest = { open = false }, options = options, labels = labels) { shown ->
            shown.forEach { k ->
                DropdownMenuItem(
                    text = { Text(stringResource(to.wim.planner.ui.tasks.periodLabel(k))) },
                    onClick = { open = false; onPeriod(k) },
                    trailingIcon = if (k == period) { { Icon(Icons.Rounded.Check, null) } } else null,
                )
            }
        }
    }
}

/** The line under the breakdown (invoiced, planned, low stock), with its icon; [error] in the error colour. */
@Composable
fun StatsSide(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, error: Boolean = false) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = color)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/**
 * One bar split per part with a 2 dp gap, and the legend under it as a list: each part's dot and
 * name, its value at the end. A tap on a part ([onPick]) filters the tab to it; [picked] is the one
 * it shows alone.
 */
@Composable
fun StatsParts(parts: List<StatsPart>, fmt: @Composable (StatsPart) -> String, nameOf: @Composable (String) -> String, colorOf: (String) -> Color?, picked: String?, below: @Composable (StatsPart) -> Unit = {}, onPick: (String) -> Unit) {
    val total = parts.sumOf { it.value }
    if (parts.isEmpty()) return
    val other = stringResource(R.string.stats_other)
    val grey = STATS_GREY
    val color = { k: String -> if (k == Stats.OTHER) grey else colorOf(k) ?: grey }
    Column {
        val bar = parts.filter { it.value > 0 }
        if (total > 0) Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            bar.forEachIndexed { i, p ->
                val shape = when {
                    bar.size == 1 -> RoundedCornerShape(5.dp)
                    i == 0 -> RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp)
                    i == bar.lastIndex -> RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Box(Modifier.weight(p.value.toFloat() / total).height(10.dp).widthIn(min = 3.dp).clip(shape).background(color(p.key)))
            }
        }
        AnimatedVisibility(!LocalStatsFolded.current, enter = statsFoldEnter(), exit = statsFoldExit()) { Column(Modifier.padding(top = if (total > 0) 8.dp else 0.dp)) {
            parts.forEach { p ->
                val name = if (p.key == Stats.OTHER) other else nameOf(p.key)
                val can = p.key != Stats.OTHER
                val on = picked == p.key
                // The part shown alone is a secondaryContainer row with a check, so it reads without colour
                // alone (the old surfaceContainerHighest tint was almost invisible; audit A-3). The row and
                // what sits under it (Tijd's goal bar) are one tile: picked and tapped together (Wim, 2026-12-16).
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .then(if (can) Modifier.clickable(role = Role.Button) { onPick(p.key) }.semantics(mergeDescendants = true) { selected = on } else Modifier),
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ColorDot(color(p.key), size = 10)
                        Text(
                            name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (on) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(fmt(p), style = MaterialTheme.typography.bodyLarge, color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    below(p)
                }
            }
        } }
    }
}

/**
 * How the summary's list and side line fold. The size follows a spring without bounce: the app's
 * expressive spatial spring overshoots, so the card grew past its height and settled back, or hit
 * zero and snapped, which read as a jump after folding (Wim, 2026-12-16).
 */
private val statsFoldSize = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)

@Composable
private fun statsFoldEnter() = expandVertically(statsFoldSize, expandFrom = Alignment.Top) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec())

@Composable
private fun statsFoldExit() = shrinkVertically(statsFoldSize, shrinkTowards = Alignment.Top) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
