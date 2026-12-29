package to.wim.planner.ui.calendar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import to.wim.planner.R
import to.wim.planner.ui.Format
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.theme.Motion
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import java.time.LocalDate
import java.time.ZoneId

/** One line of days in the week row and the fold-out month. */
internal val DAY_LINE: Dp @Composable get() = textHeight(44.dp)

/** Which page and line of the week row and the fold-out month show a day. Plain, so it is unit tested. */
object StripPages {
    /** The line of [day] in its own month's six ([CalendarRange.days] in Maand). */
    fun line(day: LocalDate, weekStart: Int): Int =
        CalendarRange.days(CalView.MONTH, day, weekStart).indexOf(day) / WeekDays.COUNT

    /** The day a swipe to week [page] goes to: the same day of the week as [day]. */
    fun day(page: Int, day: LocalDate, weekStart: Int): LocalDate =
        day.plusWeeks((page - MonthGrid.indexOf(day, weekStart)).toLong())
}

/**
 * The week over Dag and Planning on a phone and the month under the title are one thing (Wim, 2026-12-29):
 * the week row is the month folded to the chosen day's line, with the same letters, numbers, columns and
 * marks. [open] unfolds the other weeks around it; choosing a day folds them again. A sideways swipe goes a
 * week further when folded, a month when open; no arrows. [weekRow] false (Week, 3 dagen): folded there is
 * nothing. [onMonth]: the month on screen while open, for the title; null when folded.
 */
@Composable
internal fun MonthStrip(
    selected: LocalDate,
    today: LocalDate,
    weekStart: Int,
    open: Boolean,
    weekRow: Boolean,
    drag: DragController,
    onPick: (LocalDate) -> Unit,
    onHold: (LocalDate) -> Unit,
    onMonth: (LocalDate?) -> Unit,
    /** The most the open month may take; lower than its six lines it scrolls. */
    maxHeight: Dp,
    range: Set<LocalDate>,
    dots: (LocalDate) -> List<Color>,
    modifier: Modifier = Modifier,
) {
    val unfolded by animateFloatAsState(if (open) 1f else 0f, Motion.enter(), label = "month")
    val p = unfolded.coerceIn(0f, 1f)
    val report by rememberUpdatedState(onMonth)
    if (p == 0f && !weekRow) {
        LaunchedEffect(Unit) { report(null) }
        return
    }
    val line = DAY_LINE
    val head = textHeight(24.dp)
    val folded = if (weekRow) line else 0.dp
    val full = minOf(line * MONTH_LINES, (maxHeight - head).coerceAtLeast(line))
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = if (weekRow) 6.dp else 6.dp * p)) {
        DayLetters(weekStart, today, Modifier.height(if (weekRow) head else head * p).clipToBounds())
        Box(Modifier.fillMaxWidth().height(folded + (full - folded) * p).clipToBounds()) {
            if (p > 0f) {
                val first = selected.withDayOfMonth(1)
                key(first) {
                    val pager = rememberPagerState(initialPage = CENTER) { CENTER * 2 + 1 }
                    LaunchedEffect(pager, open) {
                        // Folding again on another month: back to the chosen day's, whose week stays.
                        if (!open && pager.currentPage != CENTER) pager.scrollToPage(CENTER)
                        snapshotFlow { pager.currentPage }.collect { report(if (open) first.plusMonths((it - CENTER).toLong()) else null) }
                    }
                    // Around the chosen day's line: that one stays in its place while the others unfold.
                    val up = line * StripPages.line(selected, weekStart) * (1f - p)
                    Box(Modifier.offset(y = -up).wrapContentHeight(Alignment.Top, unbounded = true)) {
                        HorizontalPager(
                            pager, Modifier.fillMaxWidth().then(if (p == 1f) Modifier.height(full).verticalScroll(rememberScrollState()) else Modifier.requiredHeight(line * MONTH_LINES)),
                            verticalAlignment = Alignment.Top,
                        ) { page ->
                            MonthLines(first.plusMonths((page - CENTER).toLong()), selected, today, weekStart, range, onPick, onHold, dots, p)
                        }
                    }
                }
            } else WeekPager(selected, today, weekStart, drag, onPick, onHold)
        }
    }
}

/**
 * Tells a week the person swiped the row to from one the row went to by itself, behind the calendar. Its own way there can
 * be cut off half way (Planning scrolls on to the next week); picking the week it stood on then pulled the calendar back.
 */
internal class WeekFollow(private var target: Int) {
    private var own = false

    /** The calendar is on [page]; [moves]: the row still has to go there. */
    fun to(page: Int, moves: Boolean) {
        own = moves
        target = page
    }

    /** A finger took the row: where it settles is a choice again. */
    fun touched() {
        own = false
    }

    /** Whether the row settling on [page] chooses that week; [shown]: the week the calendar is on. */
    fun picks(page: Int, shown: Int): Boolean {
        if (page == target) own = false
        return page != shown && page != target && !own
    }
}

/** Six weeks, so an unfolded month never changes height. */
private const val MONTH_LINES = 6

/** Months either side of the chosen one the swipe reaches (a hundred years). */
private const val CENTER = 1200

/** The folded month: one week, a swipe goes to the same day a week further. */
@Composable
private fun WeekPager(selected: LocalDate, today: LocalDate, weekStart: Int, drag: DragController, onPick: (LocalDate) -> Unit, onHold: (LocalDate) -> Unit) {
    val at = MonthGrid.indexOf(selected, weekStart)
    val pager = rememberPagerState(initialPage = at) { MonthGrid.COUNT }
    val day by rememberUpdatedState(selected)
    val pick by rememberUpdatedState(onPick)
    // The calendar went to another week: the row follows, once the finger has let go of it.
    val follow = remember(pager) { WeekFollow(at) }
    LaunchedEffect(pager) { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow.touched() } }
    LaunchedEffect(pager, at) {
        snapshotFlow { pager.isScrollInProgress }.first { !it }
        // Also when it stopped between two weeks: a new day while it was moving ends the move.
        val away = pager.settledPage != at || pager.currentPageOffsetFraction != 0f
        follow.to(at, moves = away)
        if (away) pager.animateScrollToPage(at)
    }
    LaunchedEffect(pager, weekStart) {
        snapshotFlow { pager.settledPage }.collect { page -> if (follow.picks(page, MonthGrid.indexOf(day, weekStart))) pick(StripPages.day(page, day, weekStart)) }
    }
    // A day of the week takes a dragged item for that whole day, also one that isn't on screen.
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(drag, weekStart) {
        drag.register("weekrow") { p ->
            val c = area[0]?.takeIf { it.isAttached } ?: return@register null
            val local = c.windowToLocal(p)
            if (local.y < 0f || local.y > c.size.height) return@register null
            val to = WeekDays.at(local.x, c.size.width.toFloat(), MonthGrid.week(pager.currentPage, weekStart)) ?: return@register null
            DropHit.AllDay(drag.wholeDay(to, ZoneId.systemDefault()))
        }
        onDispose { drag.unregister("weekrow") }
    }
    val hovered by remember(drag) { derivedStateOf { (drag.hit as? DropHit.AllDay)?.day } }
    HorizontalPager(pager, Modifier.fillMaxWidth().onGloballyPositioned { area[0] = it }) { page ->
        Row(Modifier.fillMaxWidth()) {
            MonthGrid.week(page, weekStart).forEach { d ->
                key(d) { DayCell(d, d.month == selected.month, d == selected, d == today, hovered = d == hovered, onPick = { onPick(d) }, onHold = { onHold(d) }) }
            }
        }
    }
}

/** The weekdays over the days, as Maand names them. */
@Composable
internal fun DayLetters(weekStart: Int, today: LocalDate, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MonthGrid.week(0, weekStart).forEach { d ->
            Text(
                Format.dayShort(d), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false,
                color = if (d.dayOfWeek == today.dayOfWeek) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The six weeks of [month], a line each. [marks]: how much the dots show, as they come in while the month unfolds. */
@Composable
internal fun MonthLines(
    month: LocalDate,
    selected: LocalDate,
    today: LocalDate,
    weekStart: Int,
    range: Set<LocalDate>,
    onPick: (LocalDate) -> Unit,
    onHold: (LocalDate) -> Unit,
    dots: (LocalDate) -> List<Color>,
    marks: Float = 1f,
) {
    val days = remember(month, weekStart) { CalendarRange.days(CalView.MONTH, month, weekStart) }
    Column(Modifier.fillMaxWidth()) {
        days.chunked(WeekDays.COUNT).forEachIndexed { row, week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEachIndexed { col, d ->
                    DayCell(
                        d, d.month == month.month, d == selected, d == today, band = MiniMonthLayout.band(days, row * WeekDays.COUNT + col, range),
                        dots = remember(d, dots) { dots(d) }, marks = marks, onPick = { onPick(d) }, onHold = { onHold(d) },
                    )
                }
            }
        }
    }
}

/**
 * One day of the week row and the fold-out month: its number, today in a circle in the primary colour, the chosen
 * day in a soft one (Wim, 2026-12-29: as Google Calendar); today chosen keeps its own; the days the calendar shows on a band. Up to
 * three dots under it show the colours of what is on it. Holding it starts something new for that whole day.
 */
@Composable
private fun RowScope.DayCell(
    d: LocalDate,
    inMonth: Boolean,
    chosen: Boolean,
    isToday: Boolean,
    onPick: () -> Unit,
    onHold: () -> Unit,
    band: MiniMonthLayout.Band? = null,
    hovered: Boolean = false,
    dots: List<Color> = emptyList(),
    marks: Float = 0f,
) {
    val scheme = MaterialTheme.colorScheme
    val bandColor = scheme.secondaryContainer
    Column(
        Modifier.weight(1f).height(DAY_LINE)
            .then(if (band != null) Modifier.drawBehind { drawBand(band, bandColor) } else Modifier)
            .clip(CircleShape)
            .dayGestures(d, chosen, onPick, onHold, isToday),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.padding(top = 2.dp).size(32.dp)
                .background(if (isToday) scheme.primary else if (chosen || hovered) scheme.primaryContainer else Color.Transparent, CircleShape)
                // A dragged item over it.
                .then(if (hovered) Modifier.border(2.dp, if (isToday) scheme.onSurface else scheme.primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                d.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    isToday -> scheme.onPrimary
                    chosen || hovered -> scheme.onPrimaryContainer
                    band != null -> scheme.onSecondaryContainer
                    inMonth -> scheme.onSurface
                    else -> scheme.onSurfaceVariant.copy(alpha = OUTSIDE_ALPHA)
                },
            )
        }
        Row(Modifier.padding(top = 2.dp).alpha(marks), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            dots.forEach { c -> Box(Modifier.size(5.dp).background(if (inMonth) c else c.copy(alpha = 0.5f), CircleShape)) }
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
