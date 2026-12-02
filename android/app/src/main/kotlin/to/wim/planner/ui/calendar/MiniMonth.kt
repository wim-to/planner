package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
 * The month that folds out under the title, as in Google Calendar (Wim, 2026-11-29): a tap on a
 * day goes there, a sideways swipe or the arrows show another month (2026-12-02). Six weeks, so it
 * never changes height. The chosen day is a filled circle, today a ring, so they never look alike;
 * up to three dots under a day show the colours of what is on it.
 */
@Composable
fun MiniMonth(
    selected: LocalDate,
    today: LocalDate,
    weekStart: Int,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    dots: (LocalDate) -> List<Color> = { emptyList() },
) {
    val start = selected.withDayOfMonth(1)
    val pager = key(start) { rememberPagerState(initialPage = CENTER) { CENTER * 2 + 1 } }
    val scope = rememberCoroutineScope()
    val shownMonth = start.plusMonths((pager.currentPage - CENTER).toLong())
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 420.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Format.monthYear(shownMonth), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) { Icon(Icons.Rounded.ChevronLeft, stringResource(R.string.previous)) }
                IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.next)) }
            }
            HorizontalPager(pager, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
                MonthPage(start.plusMonths((page - CENTER).toLong()), selected, today, weekStart, onPick, dots)
            }
        }
    }
}

/** Months either side of the chosen one the swipe reaches (a hundred years). */
private const val CENTER = 1200

@Composable
private fun MonthPage(month: LocalDate, selected: LocalDate, today: LocalDate, weekStart: Int, onPick: (LocalDate) -> Unit, dots: (LocalDate) -> List<Color>) {
    val days = CalendarRange.days(CalView.MONTH, month, weekStart)
    Column(Modifier.fillMaxWidth()) {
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
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { d ->
                    val isSelected = d == selected
                    val isToday = d == today
                    val inMonth = d.month == month.month
                    val primary = MaterialTheme.colorScheme.primary
                    Column(
                        Modifier.weight(1f).height(48.dp).clickable(role = Role.Button) { onPick(d) }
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
