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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.selected
import to.wim.planner.data.model.CalMoment
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import to.wim.planner.ui.drag.EdgeScroll

/**
 * The list of days, without end either way: near its end four more weeks are added, at its top four
 * earlier ones ([onStartReached], false when it can't yet) and the list keeps its place. It opens on the
 * [chosen] day, and scrolled by hand the day at its top is the chosen one ([onTopDay], Wim, 2026-12-28).
 * Each item is as high as its length asks ([ScheduleItemSize]). A day with nothing on it is left out;
 * today and a day that was asked for always show. A tap on a date chooses that day, a tap on an item opens it.
 *
 * Dragging works as in the week (Wim, 2026-12-14): a task, routine or event you may move goes
 * to another day (one planned at a time keeps that time, [DropHit.Day]), back to Taken or Routines,
 * and a task into a slot or meeting ([DropHit.Time] with its key). Held near the top or bottom
 * edge, the list scrolls on. Windows: ScheduleList in components/Calendar.jsx.
 */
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
    /** Lets tasks, routines and events be held and dragged (null: nothing drags, nothing drops). */
    drag: DragController? = null,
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
    val list = remember(model.content, model.viewSettings, days, today, asked) {
        val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
        Agenda.schedule(days, today, input, model.state.membership, model.viewSettings, model.zone, asked) { model.eventsLoaded(it) }
    }
    // On the asked day until it is scrolled by hand: days loaded meanwhile above or under it don't move it.
    var byHand by remember(jump) { mutableStateOf(false) }
    val askedAt0 = list.indexOfFirst { it.first == asked }
    LaunchedEffect(jump, askedAt0, list.size) { if (!byHand && askedAt0 >= 0) listState.scrollToItem(askedAt0) }
    // With few items it grows by itself to fill the screen, up to half a year. Further one scroll towards
    // the end adds one stretch: with nothing planned there, the end stays near and it would go on for years.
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
    val listNow by rememberUpdatedState(list)
    val reportTop by rememberUpdatedState(onTopDay)
    val almost = with(LocalDensity.current) { 8.dp.roundToPx() }
    LaunchedEffect(byHand) {
        if (byHand) snapshotFlow { topDay(listState, almost)?.let { listNow.getOrNull(it)?.first } }.collect { day -> day?.let { reportTop(it) } }
    }
    // Earlier weeks come in above; every row is keyed by its day, so the day at the top stays in
    // place. Asked at most once a second (a pull reports many scroll steps).
    var askedAt by remember { mutableLongStateOf(0L) }
    val earlier = {
        val now = System.currentTimeMillis()
        if (list.isNotEmpty() && now - askedAt > 1000) {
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
    val nearTop by remember { derivedStateOf { listState.isScrollInProgress && listState.lastScrolledBackward && listState.firstVisibleItemIndex <= 1 } }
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
                DropHit.Day(drag.dropDay(day))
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
                if (by != 0f && EdgeScroll.dwelt(since, now)) {
                    // Scrolled on from here: a load must not take it back to the asked day.
                    touched()
                    moved = listState.scrollBy(by) != 0f
                }
            }
        }
    }
    val hitDay = (drag?.hit as? DropHit.Day)?.day
    val hitHost = (drag?.hit as? DropHit.Time)?.hostKey
    val reg = Registry(dayRows, hosts, hostRows, hitDay, hitHost, access)
    val load = rememberDayLoad(model)
    LazyColumn(modifier.nestedScroll(pull).onGloballyPositioned { area[0] = it }, state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
        items(list, key = { "d:${it.first}" }) { (d, items) ->
            ScheduleDay(d, d == today, d == chosen, d < today, load(d), items, model, onOpenDay, onOpenEvent, onOpenTask, drag, reg)
        }
    }
}

/** The day at the top of the list: the first one on screen, or the next when only [almost] pixels of it are left. */
private fun topDay(state: androidx.compose.foundation.lazy.LazyListState, almost: Int): Int? {
    val rows = state.layoutInfo.visibleItemsInfo
    return (rows.firstOrNull { it.offset + it.size > almost } ?: rows.firstOrNull())?.index
}

@Composable
private fun ScheduleDay(
    day: LocalDate,
    isToday: Boolean,
    chosen: Boolean,
    past: Boolean,
    planned: Int,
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
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp).clip(RoundedCornerShape(20.dp))
            .background(if (hovered) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
            .onGloballyPositioned {
                spot[0] = it
                reg.dayRows[day] = it
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // The date with the time planned on it.
        val label = dateLabel(day, planned)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { onOpenDay(day) }
                .semantics(mergeDescendants = true) { contentDescription = label; selected = chosen }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                Format.dayLong(day).replaceFirstChar { it.titlecase() },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = if (isToday || chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (planned > 0) {
                Text(Format.duration(planned.toLong(), stringResource(R.string.hour_short)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        // The day line on top (Wim, 2026-12-09); a day with only holidays or out of office is one line.
        val labels = items.filter { it.label != null && it.event != null }
            .map { model.lineLabel(it.event!!, it.label!!) }
        DayLine(labels, iconsOnly = false, rank = model.labelRank, past = past, onOpenEvent = onOpenEvent, onOpenDay = { onOpenDay(day) }, modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp))
        // Routine moments planned on the day: the whole-day ones first, the others at their time.
        val loaded = model.eventsLoaded(day)
        val rows = remember(items, model.content, day) { scheduleRows(Agenda.unlabelled(items), if (loaded) model.routineMoments(day) else emptyList(), model::momentStart) }
        // A day whose events aren't in yet isn't an empty one.
        if (loaded && rows.isEmpty() && items.isEmpty()) {
            Text(
                stringResource(R.string.schedule_nothing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            )
        }
        rows.forEachIndexed { i, row ->
            val shape = rowShape(i, rows.size)
            when (row) {
                is AgendaItem -> ScheduleItem(row, day, model, onOpenEvent, onOpenTask, drag, reg, shape)
                is CalMoment -> RoutineScheduleRow(row, drag, shape)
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

/** Row [i] of [n] in a group: round on the outside of the group, nearly square between its rows. */
private fun rowShape(i: Int, n: Int): RoundedCornerShape {
    val top = if (i == 0) 20.dp else 4.dp
    val bottom = if (i == n - 1) 20.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/**
 * One line of a day in the list: a bar in its colour (an outline for what is still to do: a task or a
 * routine), its title and the time it starts. What belongs to it ([below]) stands under the title.
 */
@Composable
internal fun ScheduleRow(
    title: String,
    time: String,
    color: Color,
    outlined: Boolean,
    past: Boolean,
    shape: Shape,
    minutes: Long?,
    modifier: Modifier = Modifier,
    mark: @Composable () -> Unit = {},
    below: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = maxOf(48, ScheduleItemSize.height(minutes)).dp).height(IntrinsicSize.Min).clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest).then(modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val bar = RoundedCornerShape(4.dp)
        Box(Modifier.width(7.dp).fillMaxHeight().then(if (outlined) Modifier.border(2.dp, color, bar) else Modifier.background(color, bar)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = pastText(past),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                mark()
                Spacer(Modifier.width(8.dp))
                Text(time, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            below?.invoke()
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

/** One item: its title and time, and a slot's or meeting's tasks. */
@Composable
private fun ScheduleItem(a: AgendaItem, day: LocalDate, model: CalendarModel, onOpenEvent: (CalEvent) -> Unit, onOpenTask: (Task) -> Unit, drag: DragController?, reg: Registry, shape: Shape) {
    // An open task keeps its colour after its time, until it is ticked off (Wim, 2026-12-08).
    val past = Agenda.past(a, model.now, model.zone)
    val color = pastColor(hexColor(a.color), past)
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
                .dragSource(drag!!) { DragItem.TaskItem(t, e!!.key) } else Modifier
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpenTask(t) }.then(rowDrag),
                contentAlignment = Alignment.CenterStart,
            ) {
                // In a slot: the time the task has of its own there, before its title (Wim, 2026-12-19).
                Text("· " + listOfNotNull(Format.slotOwnTime(a, t), t.title).joinToString(" "), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    })
    ScheduleRow(
        shownTitle(a.event, a.title), if (a.allDay) stringResource(R.string.all_day) else if (a.overdue) "" else Format.time(a.start),
        color, outlined = a.task != null, past = past, shape = shape, minutes = if (a.allDay) null else (a.end - a.start) / Dates.MINUTE,
        modifier = outline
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
            ),
        below = below,
    )
}
