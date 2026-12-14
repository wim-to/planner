package to.wim.planner.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.StatsKind
import to.wim.planner.data.model.StatsPart
import to.wim.planner.data.model.Stats

/** The grey of "Overig" and of a part without a colour of its own. */
val STATS_GREY: Color
    @Composable get() = MaterialTheme.colorScheme.outline

/** The period's name over the number: Vandaag, Deze week, Deze maand, Aangepast or Altijd. */
@Composable
fun statsPeriodName(kind: StatsKind): String = stringResource(
    when (kind) {
        StatsKind.DAY -> R.string.stats_today
        StatsKind.WEEK -> R.string.period_week
        StatsKind.MONTH -> R.string.period_month
        StatsKind.CUSTOM -> R.string.period_custom
        StatsKind.ALL -> R.string.period_all
    },
)

/** "↑ 3 meer dan vorige week": nothing without a stretch before ("always"). */
@Composable
fun StatsCompare(value: Long, prev: Long?, kind: StatsKind, fmt: (Long) -> String) {
    if (prev == null || kind == StatsKind.ALL) return
    val whenText = stringResource(
        when (kind) {
            StatsKind.DAY -> R.string.stats_prev_day
            StatsKind.MONTH -> R.string.stats_prev_month
            StatsKind.CUSTOM -> R.string.stats_prev_custom
            else -> R.string.stats_prev_week
        },
    )
    val diff = value - prev
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (diff != 0L) Icon(if (diff > 0) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            when {
                diff == 0L -> stringResource(R.string.stats_same, whenText)
                diff > 0 -> stringResource(R.string.stats_more, fmt(diff), whenText)
                else -> stringResource(R.string.stats_less, fmt(-diff), whenText)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The summary on top of Routines, Taken and Tijd ("Overzicht bovenaan", [Stats]): the period, its
 * number with [unit], the comparison and a [side] line, then the breakdown ([body]).
 */
@Composable
fun StatsStrip(period: String, value: String, unit: String?, compare: @Composable () -> Unit, side: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, body: @Composable () -> Unit) {
    val label = stringResource(R.string.stats_label)
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp).semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(period, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(value, style = MaterialTheme.typography.headlineMedium)
                if (unit != null) Text(unit, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
            compare()
            side?.invoke()
        }
        body()
    }
}

/** One line under the number (invoiced, on time), with its icon; [late] in the error colour. */
@Composable
fun StatsSide(text: String, late: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (late != null) {
            Text("·", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(late, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

/**
 * One bar split per part with a 2 dp gap, and the legend under it: each part's dot, name and value.
 * A tap on a part ([onPick]) filters the tab to it; [picked] is the one it shows alone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsParts(parts: List<StatsPart>, fmt: (Long) -> String, nameOf: @Composable (String) -> String, colorOf: (String) -> Color?, picked: String?, onPick: (String) -> Unit) {
    val total = parts.sumOf { it.value }
    if (total <= 0) return
    val other = stringResource(R.string.stats_other)
    val grey = STATS_GREY
    val color = { k: String -> if (k == Stats.OTHER) grey else colorOf(k) ?: grey }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEachIndexed { i, p ->
                val shape = when {
                    parts.size == 1 -> RoundedCornerShape(4.dp)
                    i == 0 -> RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp)
                    i == parts.lastIndex -> RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Box(Modifier.weight(p.value.toFloat() / total).height(10.dp).widthIn(min = 3.dp).clip(shape).background(color(p.key)))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            parts.forEach { p ->
                val name = if (p.key == Stats.OTHER) other else nameOf(p.key)
                val can = p.key != Stats.OTHER
                val on = picked == p.key
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                        .then(if (can) Modifier.clickable(role = Role.Button) { onPick(p.key) }.semantics { selected = on } else Modifier)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ColorDot(color(p.key), size = 8)
                    Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                    Text(fmt(p.value), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** A routine category's ring: the share done in the period, its name under it; a tap filters the tab to it. */
@Composable
fun StatsRing(value: Int, color: Color, label: String, on: Boolean, onPick: () -> Unit) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(
        Modifier
            .widthIn(min = 64.dp, max = 96.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
            .clickable(role = Role.Button, onClick = onPick)
            .semantics { selected = on; contentDescription = "$label: $value%" }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(48.dp)) {
                val w = 5.dp.toPx()
                val inset = w / 2
                val arc = Size(size.width - w, size.height - w)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
                if (value > 0) drawArc(color, -90f, 360f * value / 100f, false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
            }
            Text("$value%", style = MaterialTheme.typography.labelMedium)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The rings of the Routines summary, side by side (wrapping). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsRings(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}
