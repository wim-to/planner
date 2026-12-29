package to.wim.planner.ui.calendar

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import to.wim.planner.data.model.ScheduleItemSize
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import to.wim.planner.data.model.EventMove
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.Dp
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
import to.wim.planner.viewmodel.CalendarRange
import java.time.LocalDate
import to.wim.planner.ui.drag.EdgeScroll

/**
 * "Planning": one list without end either way, as Google Calendar's schedule: near its end four
 * more weeks are added, at its top
 * four earlier ones ([onStartReached], false when it can't yet) and the list keeps its place.
 * Each item is as high as its length asks ([ScheduleItemSize]). A day with nothing on it is left out (today always shows); a month heading starts
 * each new month. A tap on a date opens that day, a tap on an item opens it.
 *
 * Dragging works as in Dag and Week (Wim, 2026-12-14): a task, routine or event you may move goes
 * to another day (one planned at a time keeps that time, [DropHit.Day]), back to Taken or Routines,
 * and a task into a slot or meeting ([DropHit.Time] with its key). Held near the top or bottom
 * edge, the list scrolls on. Windows: ScheduleList in components/Calendar.jsx.
 */
@Composable
fun ScheduleView(
    days: List<LocalDate>,
    model: CalendarModel,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onEndReached: () -> Unit,
    onStartReached: () -> Boolean,
    /** Goes up when a day is asked for (Vandaag, the arrows, the fold-out month): the list then goes to the first of [days]. */
    toDay: Int = 0,
    modifier: Modifier = Modifier,
    /** Lets tasks, routines and events be held and dragged (null: nothing drags, nothing drops). */
    drag: DragController? = null,
    /** What Planner can change of a task's planning: a day-only task skips slots and meetings, a read-only one doesn't drag. */
    planAccess: (Task) -> GtaskTimes.Access = { GtaskTimes.Access.ALL },
    /** Whether today's row is on screen, so Vandaag shows only while it is not. */
    onTodayShown: (Boolean) -> Unit = {},
    /** The day on top of the screen. */
    onTopDay: (LocalDate) -> Unit = {},
    /** Room under the last row, for what floats over the list's bottom. */
    bottomRoom: Dp = 88.dp,
) {
    val access by rememberUpdatedState(planAccess)
    val listState = rememberLazyListState()
    // Near the end of the list, the next weeks are added (and loaded): it scrolls on without end.
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 4 } } }
    // With few items it grows by itself to fill the screen, up to half a year. Further one scroll towards
    // the end adds one stretch: with nothing planned there, the end stays near and it would go on for years.
    LaunchedEffect(nearEnd, days.size, model.state.loading) {
        if (nearEnd && !model.state.loading && days.size < CalendarRange.SCHEDULE_FILL) onEndReached()
    }
    val onward by remember { derivedStateOf { listState.isScrollInProgress && listState.lastScrolledForward } }
    var wants by remember { mutableStateOf(false) }
    LaunchedEffect(nearEnd, onward) { if (nearEnd && onward) wants = true }
    LaunchedEffect(wants, model.state.loading) {
        if (wants && !model.state.loading) {
            wants = false
            if (days.size >= CalendarRange.SCHEDULE_FILL) onEndReached()
        }
    }
    val today = Dates.dayOf(model.now, model.zone)
    // Worked out again only when the days or what they show change, not on every redraw or load status.
    val list = remember(model.content, model.viewSettings, days, today) {
        val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
        Agenda.schedule(days, today, input, model.state.membership, model.viewSettings, model.zone) { model.eventsLoaded(it) }
    }
    // Another day asked for: its row on top, and once more when its weeks are in (rows that come in
    // above the first one would stay out of sight). A request seen before the list was shown is not
    // repeated, so turning the phone keeps its place.
    var dayDone by rememberSaveable { mutableIntStateOf(toDay) }
    val from = days.first()
    val fromAt = ScheduleJump.index(list.map { it.first }, from)
    val fromLoaded = model.eventsLoaded(from)
    LaunchedEffect(toDay, fromAt, fromLoaded) {
        if (toDay != dayDone) {
            if (fromAt >= 0) listState.scrollToItem(fromAt)
            if (fromLoaded) dayDone = toDay
        }
    }
    // Today's row on screen or not (a list without today counts as not).
    val todayRow = list.indexOfFirst { it.first == today }
    val todayShown by remember(todayRow) { derivedStateOf { todayRow >= 0 && listState.layoutInfo.visibleItemsInfo.any { it.index == todayRow } } }
    val reportToday by rememberUpdatedState(onTodayShown)
    LaunchedEffect(todayShown) { reportToday(todayShown) }
    val rows by rememberUpdatedState(list)
    val topDay by remember { derivedStateOf { rows.getOrNull(listState.firstVisibleItemIndex)?.first } }
    val reportTop by rememberUpdatedState(onTopDay)
    LaunchedEffect(topDay) { topDay?.let { reportTop(it) } }
    // Earlier weeks come in above; every row is keyed by its day, so the day at the top stays in
    // place. Asked at most once a second (a pull reports many scroll steps).
    var askedAt by remember { mutableLongStateOf(0L) }
    val earlier = {
        val now = System.currentTimeMillis()
        if (list.isNotEmpty() && now - askedAt > 1000) {
            askedAt = now
            // The list starts earlier from here on: a day still asked for isn't its first one any more.
            if (onStartReached()) dayDone = toDay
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
    val nearTop by remember { derivedStateOf { listState.isScrollInProgress && listState.lastScrolledBackward && listState.firstVisibleItemIndex <= 1 } }
    LaunchedEffect(nearTop) { if (nearTop) earlier() }
    val pull = remember {
        object : NestedScrollConnection {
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
    if (drag != null) {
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
                // An all-day event lands on the day it would start on, as far from the finger as where it was picked up.
                DropHit.Day(if ((drag.item as? DragItem.EventItem)?.event?.allDay == true) EventMove.startDay(day, drag.grabMinutes) else day)
            }
            onDispose { drag.unregister("schedule") }
        }
        // Held near the top or bottom edge of the list, it scrolls on, so a later or earlier day can be
        // reached; faster the closer to the edge. On a phone the folded list over the calendar's
        // bottom is where the edge lies.
        val edge = with(LocalDensity.current) { 56.dp.toPx() }
        val step = with(LocalDensity.current) { 12.dp.toPx() }
        val probe = with(LocalDensity.current) { 4.dp.toPx() }
        LaunchedEffect(drag.dragging) {
            var moved = false
            // When the finger came into an edge: passing through it doesn't scroll, only staying there a moment does.
            var since = -1L
            while (drag.dragging) {
                val now = withFrameNanos { it }
                // The days moved under a finger held still: what lies under it now.
                if (moved) drag.refresh()
                moved = false
                val by = run {
                    val c = area[0]?.takeIf { it.isAttached } ?: return@run 0f
                    val b = c.boundsInWindow()
                    val p = drag.position
                    if (p.x !in b.left..b.right) return@run 0f
                    val bottom = EdgeScroll.coveredBottom(p.y, b.bottom, probe, edge) { y -> drag.covered(Offset(p.x, y)) } ?: return@run 0f
                    EdgeScroll.step(p.y, b.top, bottom, edge, step)
                }
                if (by == 0f) since = -1L else if (since < 0L) since = now
                if (by != 0f && EdgeScroll.dwelt(since, now)) moved = listState.scrollBy(by) != 0f
            }
        }
    }
    val hitDay = (drag?.hit as? DropHit.Day)?.day
    val hitHost = (drag?.hit as? DropHit.Time)?.hostKey
    val reg = Registry(dayRows, hosts, hostRows, hitDay, hitHost, access)
    LazyColumn(modifier.nestedScroll(pull).onGloballyPositioned { area[0] = it }, state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = bottomRoom)) {
        list.forEachIndexed { i, (d, items) ->
            // A month heading starts each new month, inside the day's row so every row keeps its day as key.
            val month = i == 0 || d.month != list[i - 1].first.month
            item(key = "d:$d") {
                Column {
                    if (month) {
                        Text(
                            Format.monthYear(d),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (i == 0) 4.dp else 16.dp, bottom = 8.dp),
                        )
                    }
                    ScheduleDay(d, d == today, d < today, items, model, onOpenDay, onOpenEvent, onOpenTask, drag, reg)
                }
            }
        }
    }
}

@Composable
private fun ScheduleDay(
    day: LocalDate,
    isToday: Boolean,
    past: Boolean,
    items: List<AgendaItem>,
    model: CalendarModel,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    drag: DragController?,
    reg: Registry,
) {
    // The day under a dragged item is tinted, as a day in the month is.
    val hovered = reg.hitDay == day
    val spot = remember(day) { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(day) { onDispose { if (reg.dayRows[day] === spot[0]) reg.dayRows.remove(day) } }
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, bottom = 8.dp).clip(RoundedCornerShape(12.dp))
            .background(if (hovered) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
            .onGloballyPositioned {
                spot[0] = it
                reg.dayRows[day] = it
            }
            .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // The date: weekday over the day number, today in a filled circle.
        Column(
            Modifier.width(56.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenDay(day) }
                .semantics { contentDescription = Format.dayLong(day) }.padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val accent = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Text(Format.dayShort(day), style = MaterialTheme.typography.labelMedium, color = accent)
            Box(Modifier.size(36.dp).background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                Text(
                    day.dayOfMonth.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // The day line on top (Wim, 2026-12-09); a day with only holidays or out of office is one line.
        val labels = items.filter { it.label != null && it.event != null }
            .map { model.lineLabel(it.event!!, it.label!!) }
        val rest = Agenda.unlabelled(items)
        Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DayLine(labels, iconsOnly = false, rank = model.labelRank, past = past, onOpenEvent = onOpenEvent, onOpenDay = { onOpenDay(day) }, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
            // Routine moments planned on the day: the whole-day ones first, the others at their time.
            val moments = if (model.eventsLoaded(day)) model.routineMoments(day) else emptyList()
            if (items.isEmpty() && moments.isEmpty()) {
                Text(
                    stringResource(R.string.schedule_nothing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
            moments.filter { it.time == null }.forEach { RoutineScheduleRow(it, drag) }
            val timed = moments.filter { it.time != null }.toMutableList()
            rest.forEach { a ->
                if (!a.allDay) while (timed.isNotEmpty() && (model.momentStart(timed[0]) ?: 0L) < a.start) RoutineScheduleRow(timed.removeAt(0), drag)
                ScheduleItem(a, day, model, onOpenEvent, onOpenTask, drag, reg)
            }
            timed.forEach { RoutineScheduleRow(it, drag) }
        }
    }
}

/** Where the Planning list's drop targets are, and what a drag is over now. */
class Registry(
    val dayRows: MutableMap<LocalDate, LayoutCoordinates>,
    val hosts: MutableMap<String, Pair<CalEvent, LayoutCoordinates>>,
    val hostRows: MutableMap<String, MutableMap<Int, LayoutCoordinates>>,
    val hitDay: LocalDate?,
    val hitHost: String?,
    val access: (Task) -> GtaskTimes.Access = { GtaskTimes.Access.ALL },
)

/** One item as a card in its colour, like a block in the day view: title, time and the slot's or meeting's tasks. */
@Composable
private fun ScheduleItem(a: AgendaItem, day: LocalDate, model: CalendarModel, onOpenEvent: (CalEvent) -> Unit, onOpenTask: (Task) -> Unit, drag: DragController?, reg: Registry) {
    // An open task keeps its colour after its time, until it is ticked off (Wim, 2026-12-08).
    val past = Agenda.past(a, model.now, model.zone)
    val color = pastColor(hexColor(a.color), past)
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    val icon = statusIcon(a.event) ?: when {
        a.task != null -> Icons.Outlined.CheckCircleOutline
        a.slot -> Icons.AutoMirrored.Outlined.ListAlt
        a.event?.withOthers == true -> Icons.Outlined.Groups
        else -> Icons.Outlined.Event
    }
    val e = a.event
    // The same rules as a block in the day grid: what may move, and which events take tasks.
    val movable = drag != null && when {
        a.task != null -> reg.access(a.task).canMove
        e != null -> EventMove.canDrag(e, model.data.calendars.firstOrNull { it.id == e.calendarId }?.writable == true)
        else -> false
    }
    val takes = drag != null && e != null && model.takesTasks(e)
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
        takes && reg.hitHost == e!!.key -> Modifier.border(2.dp, primary, shape)
        takes && drag!!.item is DragItem.TaskItem -> Modifier.border(1.5.dp, primary.copy(alpha = 0.7f), shape)
        else -> Modifier
    }
    Column(
        Modifier.fillMaxWidth().heightIn(min = maxOf(48, ScheduleItemSize.height(if (a.allDay) null else (a.end - a.start) / Dates.MINUTE)).dp)
            // A planned task is outlined, as in every other view (Wim, 2026-12-18); events and slots are filled.
            .then(if (a.task != null) Modifier.plannedLook(color, MaterialTheme.colorScheme.surfaceContainerLowest, shape) else Modifier.clip(shape).background(blockFill(color, if (a.slot) 0.45f else 1f)))
            .then(outline)
            .then(if (takes) Modifier.onGloballyPositioned {
                hostSpot[0] = it
                reg.hosts[e!!.key] = e to it
            } else Modifier)
            .clickable { a.event?.let(onOpenEvent) ?: a.task?.let(onOpenTask) }
            .then(
                if (!movable) Modifier
                else if (a.task != null) Modifier.dragSource(drag!!) { DragItem.TaskItem(a.task, null) }
                // An all-day event of several days keeps how far into it it was picked up (the day of this row).
                else Modifier.dragSource(drag!!, { _ -> if (e!!.allDay) EventMove.grabMinutes(e, day, 0f, 1f, 1, model.zone) else 0.0 }) { DragItem.EventItem(e!!) },
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = blockAccent(color), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                shownTitle(a.event, a.title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = pastText(past),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (a.overdue && a.task != null) {
            // Planned before today and not done (Wim, 2026-12-08): its old day and time in the error
            // colour (no slot name: Wim, 2026-12-12).
            Row(Modifier.padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Format.overdueSince(a.task, withTime = true),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            }
        } else {
            Text(
                if (a.allDay) stringResource(R.string.all_day) else Format.range(a),
                style = MaterialTheme.typography.bodySmall,
                color = if (past) pastText(true) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp),
            )
        }
        a.tasks.forEachIndexed { i, t ->
            // A whole row of 48dp opens the task, not only its small text. In a slot or meeting that
            // takes tasks it drags out, to another place in it or onto another one, as in the day grid.
            val rowDrag = if (takes) Modifier.onGloballyPositioned { reg.hostRows.getOrPut(e!!.key) { HashMap() }[i] = it }
                .dragSource(drag!!) { DragItem.TaskItem(t, e!!.key) } else Modifier
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpenTask(t) }.then(rowDrag).padding(start = 24.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                // In a slot: the time the task has of its own there, before its title (Wim, 2026-12-19).
                Text("· " + listOfNotNull(Format.slotOwnTime(a, t), t.title).joinToString(" "), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}


/** Where Vandaag scrolls the Planning list to (plain, so it is unit tested). */
object ScheduleJump {
    /** The row of [day] in the list's [days], or of the first day after it; -1 when the list has neither. */
    fun index(days: List<LocalDate>, day: LocalDate): Int = days.indexOfFirst { !it.isBefore(day) }
}
