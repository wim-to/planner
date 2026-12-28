package to.wim.planner.ui.calendar

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import to.wim.planner.data.model.EventMove
import to.wim.planner.viewmodel.CalendarRange
import to.wim.planner.data.model.GtaskTimes
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.dragSource

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.selected
import to.wim.planner.data.model.CalMoment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.heading
import to.wim.planner.data.model.WidgetData
import to.wim.planner.ui.drag.DragEdgeScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.drag.DragController
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.hexColor
import java.time.LocalDate

/**
 * The list of days per week (Wim, 2026-12-28), without end either way: near its end four more weeks are added,
 * at its top four earlier ones ([onStartReached], false when it can't yet) and the list keeps its place. Every
 * day shows, also one with nothing on it; what lasts several days is a slim row on each of them ([ScheduleWeeks]).
 * It opens on the [chosen] day, and scrolled by hand the day at its top is the chosen one ([onTopDay]).
 * A tap on a date opens the hours of that day, a tap on an item opens the item.
 *
 * A task, routine or event you may move is dragged from here: held it is lifted and the hours come in under it;
 * let go without having moved, [onHeldStill] brings the list back. While the list shows it is itself a place to
 * drop on: a day (one planned at a time keeps that time, [DropHit.Day]) and, for a task, a slot or meeting
 * ([DropHit.Time] with its key). Held near the top or bottom edge, it scrolls on. Windows: ScheduleList in
 * components/Calendar.jsx.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScheduleView(
    days: List<LocalDate>,
    chosen: LocalDate,
    /** Counts the times the list must go to the chosen day. */
    jump: Int,
    onTopDay: (LocalDate) -> Unit,
    model: CalendarModel,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onEndReached: () -> Unit,
    onStartReached: () -> Boolean,
    modifier: Modifier = Modifier,
    /** Lets tasks, routines and events be held and dragged. */
    drag: DragController,
    onHeldStill: () -> Unit,
    /** What Planner can change of a task's planning: a day-only task skips slots and meetings, a read-only one doesn't drag. */
    planAccess: (Task) -> GtaskTimes.Access = { GtaskTimes.Access.ALL },
) {
    val access by rememberUpdatedState(planAccess)
    val listState = rememberLazyListState()
    // Near the end of the list, the next weeks are added (and loaded): it scrolls on without end.
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 4 } } }
    val today = Dates.dayOf(model.now, model.zone)
    // Worked out again only when the days or what they show change, not on every redraw or load status.
    val asked = remember(jump) { chosen }
    val weekStart = model.settings.weekStart
    val weeks = remember(model.content, model.viewSettings, days, today, weekStart) {
        val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
        ScheduleWeeks.weeks(Agenda.schedule(days, today, input, model.state.membership, model.viewSettings, model.zone) { model.eventsLoaded(it) }, weekStart, model.zone)
    }
    // The rows as the list lays them out: the head of a week (null), then its days.
    val rows = remember(weeks) { weeks.flatMap { w -> listOf(null) + w.days.map { it.day } } }
    val headH = WEEK_HEADING * LocalDensity.current.fontScale
    val headPx = with(LocalDensity.current) { headH.roundToPx() }
    // On the asked day until it is scrolled by hand: days loaded meanwhile above or under it don't move it.
    var byHand by remember(jump) { mutableStateOf(false) }
    val askedAt0 = rows.indexOf(asked)
    // Under the head of its week, which stays at the top.
    LaunchedEffect(jump, askedAt0, rows.size, headPx) { if (!byHand && askedAt0 >= 0) listState.scrollToItem(askedAt0, -headPx) }
    // It grows by itself to fill the screen, up to half a year. Further one scroll towards the end adds one
    // stretch, so it never goes on by itself for years.
    LaunchedEffect(nearEnd, days.size, model.state.loading) {
        if (nearEnd && !model.state.loading && days.size < CalendarRange.SCHEDULE_FILL) onEndReached()
    }
    val onward by remember { derivedStateOf { listState.isScrollInProgress && listState.lastScrolledForward } }
    var wants by remember(jump) { mutableStateOf(false) }
    LaunchedEffect(nearEnd, onward) { if (nearEnd && onward && byHand) wants = true }
    LaunchedEffect(wants, model.state.loading) {
        if (wants && !model.state.loading) {
            wants = false
            if (days.size >= CalendarRange.SCHEDULE_FILL) onEndReached()
        }
    }
    val rowsNow by rememberUpdatedState(rows)
    val reportTop by rememberUpdatedState(onTopDay)
    val almost = with(LocalDensity.current) { 8.dp.roundToPx() }
    LaunchedEffect(byHand, headPx) {
        if (byHand) snapshotFlow { topDay(listState, rowsNow, headPx + almost) }.collect { day -> day?.let { reportTop(it) } }
    }
    // Earlier weeks come in above; every row is keyed by its day, so the day at the top stays in
    // place. Asked at most once a second (a pull reports many scroll steps).
    var askedAt by remember { mutableLongStateOf(0L) }
    val earlier = {
        val now = System.currentTimeMillis()
        if (rows.isNotEmpty() && now - askedAt > 1000) {
            askedAt = now
            onStartReached()
        }
    }
    val askEarlier by rememberUpdatedState(earlier)
    // Pulled up at the very end (a list shorter than the screen never scrolls).
    var laterAt by remember { mutableLongStateOf(0L) }
    val askLater by rememberUpdatedState {
        val now = System.currentTimeMillis()
        if (now - laterAt > 1000) {
            laterAt = now
            wants = true
        }
    }
    // Scrolled up to the top, or pulled down while there (a scroll with nothing left to move).
    val nearTop by remember { derivedStateOf { listState.isScrollInProgress && listState.lastScrolledBackward && listState.firstVisibleItemIndex <= 2 } }
    LaunchedEffect(nearTop) { if (nearTop) earlier() }
    val touched by rememberUpdatedState { byHand = true }
    val pull = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) touched()
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput && !listState.canScrollBackward) askEarlier()
                if (available.y < 0f && source == NestedScrollSource.UserInput && !listState.canScrollForward) askLater()
                return Offset.Zero
            }
        }
    }
    // Drop targets: where each day row and each slot or meeting (with its task rows) is on screen.
    // A row scrolled out of the list is taken off: the list draws another day in its place, which would
    // give the old day that spot.
    val zone = model.zone
    val dayRows = remember { HashMap<LocalDate, LayoutCoordinates>() }
    val hosts = remember { HashMap<String, Pair<CalEvent, LayoutCoordinates>>() }
    val hostRows = remember { HashMap<String, MutableMap<Int, LayoutCoordinates>>() }
    val area = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(drag, model) {
        drag.register("schedule") { p ->
            val c = area[0]?.takeIf { it.isAttached } ?: return@register null
            if (!c.boundsInWindow().contains(p)) return@register null
            val task = (drag.item as? DragItem.TaskItem)?.task
            if (task != null && access(task).takesTime) {
                hosts.entries.firstOrNull { (key, h) ->
                    val (e, hc) = h
                    hc.isAttached && hc.boundsInWindow().contains(p) && model.takesTasks(e)
                }?.let { (key, h) ->
                    // The row it goes before: as many task rows as lie above the finger.
                    val rows = hostRows[key].orEmpty().entries.sortedBy { it.key }.map { it.value }.filter { it.isAttached }
                    val index = rows.count { r -> r.boundsInWindow().center.y < p.y }
                    return@register DropHit.Time(h.first.start, key, index)
                }
            }
            val day = dayRows.entries.firstOrNull { (_, rc) -> rc.isAttached && rc.boundsInWindow().contains(p) }?.key ?: return@register null
            DropHit.Day(drag.dropDay(day))
        }
        onDispose { drag.unregister("schedule") }
    }
    DragEdgeScroll(drag, { area[0] }, 56.dp, 12.dp) {
        // Scrolled on from here: a load must not take it back to the asked day.
        touched()
        listState.scrollBy(it) != 0f
    }
    val hitDay = (drag.hit as? DropHit.Day)?.day
    val hitHost = (drag.hit as? DropHit.Time)?.hostKey
    val reg = Registry(dayRows, hosts, hostRows, hitDay, hitHost, access)
    val load = rememberDayLoad(model)
    val thisWeek = Dates.weekStartOf(today, weekStart)
    LazyColumn(modifier.nestedScroll(pull).onGloballyPositioned { area[0] = it }, state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
        weeks.forEach { week ->
            stickyHeader(key = "w:${week.start}", contentType = "week") { WeekHeading(week, thisWeek, weekStart, load, Modifier.height(headH)) }
            itemsIndexed(week.days, key = { _, d -> "d:${d.day}" }, contentType = { _, _ -> "day" }) { i, d ->
                ScheduleDay(
                    d, today, chosen = d.day == chosen, first = i == 0, last = i == week.days.lastIndex, planned = load(d.day), model,
                    onOpenDay, onOpenEvent, onOpenTask, drag, onHeldStill, reg,
                )
            }
        }
    }
}

/** The head of a week in the list; it stays at the top while its days pass under it. */
private val WEEK_HEADING = 44.dp

/** The column of the dates, and the round behind a day's number. */
private val DATE_COLUMN = 64.dp
private val DATE_SIZE = 32.dp

/** The first day still on screen under the head of its week, of which more than [from] px from the top is left. */
private fun topDay(state: LazyListState, rows: List<LocalDate?>, from: Int): LocalDate? =
    state.layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size > from && rows.getOrNull(it.index) != null }?.let { rows[it.index] }

@Composable
private fun WeekHeading(week: ScheduleWeeks.Week, thisWeek: LocalDate, weekStart: Int, load: (LocalDate) -> Int, modifier: Modifier) {
    val name = when (week.start) {
        thisWeek -> stringResource(R.string.period_week)
        thisWeek.plusWeeks(1) -> stringResource(R.string.period_next_week)
        else -> stringResource(R.string.week_number, WidgetData.weekNumber(week.start, weekStart))
    }
    val colors = MaterialTheme.colorScheme
    val total = week.days.sumOf { load(it.day) }
    val time = Format.duration(total.toLong(), stringResource(R.string.hour_short))
    val spoken = stringResource(R.string.goal_part_planned, time)
    Row(
        modifier.fillMaxWidth().background(colors.surfaceContainer).semantics(mergeDescendants = true) { heading() }.padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = if (week.start == thisWeek) colors.primary else colors.onSurface, maxLines = 1)
        Text(
            Format.dayMonth(week.start) + " – " + Format.dayMonth(week.end), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (total > 0) Text(time, Modifier.semantics { contentDescription = spoken }, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant, maxLines = 1)
    }
}

/** One day of the list: its date at the left, and beside it what is on it. The days of a week stand together on one card. */
@Composable
private fun ScheduleDay(
    d: ScheduleWeeks.Day,
    today: LocalDate,
    chosen: Boolean,
    first: Boolean,
    last: Boolean,
    planned: Int,
    model: CalendarModel,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    drag: DragController,
    onHeldStill: () -> Unit,
    reg: Registry,
) {
    val day = d.day
    val past = day < today
    val colors = MaterialTheme.colorScheme
    // The day under a dragged item is tinted, as a day in the month is.
    val hovered = reg.hitDay == day
    val spot = remember(day) { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(day) { onDispose { if (reg.dayRows[day] === spot[0]) reg.dayRows.remove(day) } }
    val top = if (first) 20.dp else 0.dp
    val bottom = if (last) 20.dp else 0.dp
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = if (last) 8.dp else 0.dp)
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(colors.surfaceContainerLowest).background(weekendFill(day))
            .background(if (hovered) colors.primary.copy(alpha = 0.10f) else Color.Transparent)
            .onGloballyPositioned {
                spot[0] = it
                reg.dayRows[day] = it
            },
    ) {
        if (!first) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
        Row(Modifier.fillMaxWidth()) {
            val label = dateLabel(day, planned)
            Column(
                Modifier.width(DATE_COLUMN).heightIn(min = 60.dp).clickable(role = Role.Button) { onOpenDay(day) }
                    .semantics(mergeDescendants = true) { contentDescription = label; selected = chosen }.padding(top = 6.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WeekdayName(day, if (day == today) today else day.minusDays(1))
                DateTile(
                    day.dayOfMonth.toString(), filled = chosen, ring = day == today, CircleShape, MaterialTheme.typography.titleMedium,
                    Modifier.size(DATE_SIZE * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)), other = past,
                )
            }
            Column(Modifier.weight(1f).padding(top = 6.dp, bottom = 6.dp, end = 8.dp)) {
                d.long.orEmpty().forEach { a -> ScheduleItem(a, day, model, onOpenEvent, onOpenTask, drag, onHeldStill, reg, ScheduleWeeks.part(a, day, model.zone)) }
                // The day line on top (Wim, 2026-12-09); a day with only holidays or out of office is one line.
                val labels = d.labels.filter { it.event != null }.map { model.lineLabel(it.event!!, it.label!!) }
                DayLine(
                    labels, iconsOnly = false, rank = model.labelRank, past = past, onOpenEvent = onOpenEvent, onOpenDay = { onOpenDay(day) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                )
                val loaded = d.long != null
                // Routine moments planned on the day: the whole-day ones first, the others at their time.
                val rows = remember(d, model.content) { scheduleRows(d.items, if (loaded) model.routineMoments(day) else emptyList(), model::momentStart) }
                rows.forEach { row ->
                    when (row) {
                        is AgendaItem -> ScheduleItem(row, day, model, onOpenEvent, onOpenTask, drag, onHeldStill, reg, null)
                        is CalMoment -> RoutineScheduleRow(row, day, drag, onHeldStill)
                    }
                }
                // A day whose events aren't in yet isn't an empty one.
                if (rows.isEmpty() && labels.isEmpty() && d.long.isNullOrEmpty()) {
                    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                        Text(if (loaded) stringResource(R.string.schedule_nothing) else "…", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** A day's items ([AgendaItem]) and routine moments ([CalMoment]) in the order of the list: whole-day moments, then by time. */
internal fun scheduleRows(items: List<AgendaItem>, moments: List<CalMoment>, start: (CalMoment) -> Long?): List<Any> = buildList {
    addAll(moments.filter { it.time == null })
    val timed = ArrayDeque(moments.filter { it.time != null })
    items.forEach { a ->
        if (!a.allDay) while (timed.isNotEmpty() && (start(timed.first()) ?: 0L) < a.start) add(timed.removeFirst())
        add(a)
    }
    addAll(timed)
}

/**
 * One line of a day in the list: a bar in its colour (an outline for what is still to do: a task or a
 * routine), its title and its time. What belongs to it ([below]) stands under the title.
 */
@Composable
internal fun ScheduleRow(
    title: String,
    time: String,
    color: Color,
    outlined: Boolean,
    past: Boolean,
    modifier: Modifier = Modifier,
    mark: @Composable () -> Unit = {},
    below: (@Composable () -> Unit)? = null,
) {
    // With large text the time goes under the title, which would have no room beside it.
    val stacked = LocalDensity.current.fontScale > 1.3f
    val at = @Composable { Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).height(IntrinsicSize.Min).clip(ROW_SHAPE).then(modifier).padding(horizontal = 8.dp, vertical = 6.dp)) {
        val bar = RoundedCornerShape(2.dp)
        Box(Modifier.padding(vertical = 4.dp).width(5.dp).fillMaxHeight().then(if (outlined) Modifier.border(1.5.dp, color, bar) else Modifier.background(color, bar)))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, color = pastText(past), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (stacked && time.isNotEmpty()) at()
                }
                mark()
                if (!stacked && time.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    at()
                }
            }
            below?.invoke()
        }
    }
}

private val ROW_SHAPE = RoundedCornerShape(12.dp)

/** What lasts several days on one of them: a slim pale row, as in Google Calendar; still to do has a dashed edge. The place to tap is higher. */
@Composable
private fun LongRow(title: String, part: String, color: Color, outlined: Boolean, past: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).then(modifier).padding(horizontal = 8.dp, vertical = 5.dp)
            .clip(shape).background(blockFill(color, if (outlined) 0.4f else 0.8f)).then(if (outlined) Modifier.dashedBorder(color, BLOCK_RADIUS) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = pastText(past), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(part, style = MaterialTheme.typography.labelMedium, color = pastText(past), maxLines = 1)
    }
}

/** "day 2/5", with when it starts on its first day and ends on its last: "from 18:00 · day 1/3". Windows: partText. */
@Composable
internal fun partText(part: ScheduleWeeks.Part): String = listOfNotNull(
    part.from?.let { stringResource(R.string.from_time, Format.time(it)) },
    part.until?.let { stringResource(R.string.until_time, Format.time(it)) },
    stringResource(R.string.day_of, part.n, part.of),
).joinToString(" · ")

/** Where the Planning list's drop targets are, and what a drag is over now. */
class Registry(
    val dayRows: MutableMap<LocalDate, LayoutCoordinates>,
    val hosts: MutableMap<String, Pair<CalEvent, LayoutCoordinates>>,
    val hostRows: MutableMap<String, MutableMap<Int, LayoutCoordinates>>,
    val hitDay: LocalDate?,
    val hitHost: String?,
    val access: (Task) -> GtaskTimes.Access = { GtaskTimes.Access.ALL },
)

/** One item: its title and time, and a slot's or meeting's tasks. [part]: which day it is of an item of several days, a slim row. */
@Composable
private fun ScheduleItem(
    a: AgendaItem,
    day: LocalDate,
    model: CalendarModel,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    drag: DragController,
    onHeldStill: () -> Unit,
    reg: Registry,
    part: ScheduleWeeks.Part?,
) {
    // An open task keeps its colour after its time, until it is ticked off (Wim, 2026-12-08).
    val past = Agenda.past(a, model.now, model.zone)
    val color = pastColor(hexColor(a.color), past)
    val e = a.event
    // The same rules as a block in the day grid: what may move, and which events take tasks.
    val movable = when {
        a.task != null -> reg.access(a.task).canMove
        e != null -> EventMove.canDrag(e, model.data.calendars.firstOrNull { it.id == e.calendarId }?.writable == true)
        else -> false
    }
    val takes = e != null && model.takesTasks(e)
    val hostSpot = remember(e?.key) { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(e?.key) {
        onDispose {
            if (e != null && hostSpot[0] != null && reg.hosts[e.key]?.second === hostSpot[0]) {
                reg.hosts.remove(e.key)
                reg.hostRows.remove(e.key)
            }
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    // While a task is dragged, every slot or meeting that takes it is marked; the one under the finger stands out.
    val outline = when {
        takes && reg.hitHost == e!!.key -> Modifier.border(2.dp, primary, ROW_SHAPE)
        takes && drag.item is DragItem.TaskItem -> Modifier.border(1.5.dp, primary.copy(alpha = 0.7f), ROW_SHAPE)
        else -> Modifier
    }
    val below: (@Composable () -> Unit)? = if (a.tasks.isEmpty() && !a.overdue) null else ({
        if (a.overdue && a.task != null) {
            // Planned before today and not done (Wim, 2026-12-08): its old day and time in the error
            // colour (no slot name: Wim, 2026-12-12).
            Text(
                Format.overdueSince(a.task, withTime = true),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
            )
        }
        a.tasks.forEachIndexed { i, t ->
            // A whole row of 48dp opens the task, not only its small text. In a slot or meeting that
            // takes tasks it drags out, to another place in it or onto another one, as in the day grid.
            val rowDrag = if (takes) Modifier.onGloballyPositioned { reg.hostRows.getOrPut(e!!.key) { HashMap() }[i] = it }
                .dragSource(drag, onHold = onHeldStill, day = day) { DragItem.TaskItem(t, e!!.key) } else Modifier
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpenTask(t) }.then(rowDrag),
                contentAlignment = Alignment.CenterStart,
            ) {
                // In a slot: the time the task has of its own there, before its title (Wim, 2026-12-19).
                Text("· " + listOfNotNull(Format.slotOwnTime(a, t), t.title).joinToString(" "), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    })
    val touch = outline
        .then(if (takes) Modifier.onGloballyPositioned {
            hostSpot[0] = it
            reg.hosts[e!!.key] = e to it
        } else Modifier)
        .clickable { a.event?.let(onOpenEvent) ?: a.task?.let(onOpenTask) }
        .then(
            if (!movable) Modifier
            else if (a.task != null) Modifier.dragSource(drag, onHold = onHeldStill, day = day) { DragItem.TaskItem(a.task, null) }
            // An all-day event of several days keeps how far into it it was picked up (the day of this row).
            else Modifier.dragSource(drag, { _ -> if (e!!.allDay) EventMove.grabMinutes(e, day, 0f, 1f, 1, model.zone) else 0.0 }, onHeldStill, day) { DragItem.EventItem(e!!) },
        )
    val title = shownTitle(a.event, a.title)
    if (part != null) return LongRow(title, partText(part), color, outlined = a.task != null, past = past, modifier = touch)
    ScheduleRow(
        title, if (a.allDay) stringResource(R.string.all_day) else if (a.overdue) "" else Format.range(a),
        color, outlined = a.task != null, past = past, modifier = touch, below = below,
    )
}
