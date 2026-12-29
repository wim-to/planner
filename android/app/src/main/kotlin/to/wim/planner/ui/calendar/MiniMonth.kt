package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PageSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.Format
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import java.time.LocalDate

/**
 * The months that fold out under the title, as in Google Calendar (Wim, 2026-11-29): a tap on a
 * day goes there, a sideways swipe or the arrows show another month (2026-12-02). As many months
 * side by side as the width allows, one on a phone (2026-12-06, [MiniMonthLayout]), the first one
 * the chosen day's month. Six weeks, so it never changes height. The chosen day is a filled circle,
 * today a ring, so they never look alike, and the days the calendar shows lie on a band ([range]).
 * Up to three dots under a day show the colours of what is on it.
 */
@Composable
fun MiniMonth(
    selected: LocalDate,
    today: LocalDate,
    weekStart: Int,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    range: Set<LocalDate> = emptySet(),
    dots: (LocalDate) -> List<Color> = { emptyList() },
) {
    val start = selected.withDayOfMonth(1)
    val pager = key(start) { rememberPagerState(initialPage = CENTER) { CENTER * 2 + 1 } }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp), contentAlignment = Alignment.TopCenter) {
        val gap = MiniMonthLayout.MONTH_GAP.dp
        val count = MiniMonthLayout.monthsThatFit(maxWidth.value)
        val monthWidth = minOf(420.dp, (maxWidth - gap * (count - 1)) / count)
        Box(Modifier.width(monthWidth * count + gap * (count - 1))) {
            HorizontalPager(
                pager,
                Modifier.fillMaxWidth(),
                pageSize = PageSize.Fixed(monthWidth),
                pageSpacing = gap,
                verticalAlignment = Alignment.Top,
            ) { page ->
                MonthPage(start.plusMonths((page - CENTER).toLong()), selected, today, weekStart, range, onPick, dots)
            }
            // The arrows sit on the title line of the last month, as on Windows and the website.
            Row(Modifier.align(Alignment.TopEnd)) {
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.previous)) }
                IconButton(shapes = IconButtonDefaults.shapes(), onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.next)) }
            }
        }
    }
}

/** Months either side of the chosen one the swipe reaches (a hundred years). */
private const val CENTER = 1200

@Composable
private fun MonthPage(month: LocalDate, selected: LocalDate, today: LocalDate, weekStart: Int, range: Set<LocalDate>, onPick: (LocalDate) -> Unit, dots: (LocalDate) -> List<Color>) {
    val days = CalendarRange.days(CalView.MONTH, month, weekStart)
    val bandColor = MaterialTheme.colorScheme.secondaryContainer
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(48.dp).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
            Text(Format.monthYear(month), style = MaterialTheme.typography.titleSmall)
        }
        Row(Modifier.fillMaxWidth()) {
            days.take(7).forEach { d ->
                Text(
                    Format.dayShort(d).take(1).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                )
            }
        }
        days.chunked(7).forEachIndexed { row, week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEachIndexed { col, d ->
                    val band = MiniMonthLayout.band(days, row * 7 + col, range)
                    val isSelected = d == selected
                    val isToday = d == today
                    val inMonth = d.month == month.month
                    val primary = MaterialTheme.colorScheme.primary
                    Column(
                        Modifier.weight(1f).height(48.dp)
                            .then(if (band != null) Modifier.drawBehind { drawBand(band, bandColor) } else Modifier)
                            .clickable(role = Role.Button) { onPick(d) }
                            .semantics {
                                contentDescription = Format.dayLong(d)
                                this.selected = isSelected
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.padding(top = 2.dp).size(32.dp)
                                .background(if (isSelected) primary else Color.Transparent, CircleShape)
                                .then(if (isToday && !isSelected) Modifier.border(1.5.dp, primary, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                d.dayOfMonth.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                    isToday -> primary
                                    band != null -> MaterialTheme.colorScheme.onSecondaryContainer
                                    inMonth -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                },
                            )
                        }
                        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            dots(d).forEach { c -> Box(Modifier.size(5.dp).background(if (inMonth) c else c.copy(alpha = 0.5f), CircleShape)) }
                        }
                    }
                }
            }
        }
    }
}

/** The band behind the 32dp circle (2dp from the top), with round caps where it starts and ends. */
private fun DrawScope.drawBand(band: MiniMonthLayout.Band, color: Color) {
    val r = 16.dp.toPx()
    val cy = 2.dp.toPx() + r
    val cx = size.width / 2
    val left = if (band.start) cx else 0f
    val right = if (band.end) cx else size.width
    drawRect(color, Offset(left, cy - r), Size(right - left, r * 2))
    if (band.start) drawCircle(color, r, Offset(cx, cy))
    if (band.end) drawCircle(color, r, Offset(cx, cy))
}
