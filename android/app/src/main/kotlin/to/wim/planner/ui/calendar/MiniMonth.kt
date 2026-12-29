package to.wim.planner.ui.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import to.wim.planner.ui.Format
import java.time.LocalDate

/**
 * The months that fold out under the title on a tablet, as many side by side as the width allows (2026-12-06,
 * [MiniMonthLayout]), the first one the chosen day's month; a phone has [MonthStrip]. Their lines are the
 * same ([MonthLines]). A tap on a day goes there, a sideways swipe shows other months; no arrows, as the
 * months' names slid under them (Wim, 2026-12-29).
 */
@Composable
internal fun MiniMonth(
    selected: LocalDate,
    today: LocalDate,
    weekStart: Int,
    onPick: (LocalDate) -> Unit,
    onHold: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    range: Set<LocalDate> = emptySet(),
    dots: (LocalDate) -> List<Color> = { emptyList() },
) {
    val start = selected.withDayOfMonth(1)
    val pager = key(start) { rememberPagerState(initialPage = CENTER) { CENTER * 2 + 1 } }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp), contentAlignment = Alignment.TopCenter) {
        val gap = MiniMonthLayout.MONTH_GAP.dp
        val count = MiniMonthLayout.monthsThatFit(maxWidth.value)
        val monthWidth = minOf(420.dp, (maxWidth - gap * (count - 1)) / count)
        HorizontalPager(
            pager,
            Modifier.width(monthWidth * count + gap * (count - 1)),
            pageSize = PageSize.Fixed(monthWidth),
            pageSpacing = gap,
            verticalAlignment = Alignment.Top,
        ) { page ->
            val month = start.plusMonths((page - CENTER).toLong())
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                    Text(Format.monthYear(month), style = MaterialTheme.typography.titleSmall)
                }
                DayLetters(weekStart, today, Modifier.height(textHeight(24.dp)))
                MonthLines(month, selected, today, weekStart, range, onPick, onHold, dots)
            }
        }
    }
}

/** Months either side of the chosen one the swipe reaches (a hundred years). */
private const val CENTER = 1200
