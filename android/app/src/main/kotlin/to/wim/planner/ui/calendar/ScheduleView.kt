package to.wim.planner.ui.calendar

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalResources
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import to.wim.planner.data.model.ItemKind
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.hexColor
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.interaction.DragInteraction
import to.wim.planner.data.model.CalMoment
import to.wim.planner.viewmodel.PlanWeeks
import to.wim.planner.ui.drag.EdgeScroll

/**
 * "Planning": one list without end either way, as Google Calendar's schedule. More weeks are fetched long
 * before either end is on screen ([PlanWeeks.wants]) and the rows are worked out beside the screen
 * ([PlanRows]), so scrolling never waits (Wim, 2026-12-29).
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
    /** Fetches more weeks below (true) or above; false when it can't now. */
    onMore: suspend (Boolean) -> Boolean,
    /** The day the list is on, and a count that goes up each time it is asked for (Vandaag, the week row, the fold-out month). */
    day: LocalDate,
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
    val today = Dates.dayOf(model.now, model.zone)
    // Worked out again only when the days or what they show change, off the main thread: what was there
    // stays on screen until the new rows are ready.
    var rows by remember { mutableStateOf(PlanRows.of(days, model, today)) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(model.content, model.viewSettings, days, today) {
        if (first[0]) first[0] = false else rows = withContext(Dispatchers.Default) { PlanRows.of(days, model, today) }
    }
    // More weeks on either side, long before they are needed.
    val scrolling by remember { derivedStateOf { listState.isScrollInProgress } }
    val later by remember { derivedStateOf { rows.wants(listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0, true, scrolling && listState.lastScrolledForward) } }
    val earlier by remember { derivedStateOf { rows.wants(listState.firstVisibleItemIndex, false, scrolling && listState.lastScrolledBackward) } }
    val more by rememberUpdatedState(onMore)
    LaunchedEffect(later, rows) { while (later && !more(true)) delay(RETRY_MS) }
    LaunchedEffect(earlier, later, rows) { if (!later) while (earlier && !more(false)) delay(RETRY_MS) }
    // Another day asked for: its row on top, once its week is in. A request seen before the list was shown is
    // not repeated, so turning the phone keeps its place.
    var dayDone by rememberSaveable { mutableIntStateOf(toDay) }
    // The day asked for counts as the one on top until the list is scrolled: with nothing planned on it a later day is.
    var held by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(toDay, day, rows) {
        if (toDay == dayDone || !rows.holds(day)) return@LaunchedEffect
        dayDone = toDay
        held = day
        val at = rows.index(day)
        if (at >= 0) listState.scrollToItem(at)
    }
    LaunchedEffect(listState) { listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) held = null } }
    // Today's row on screen or not (a list without today counts as not).
    val todayShown by remember(today) { derivedStateOf { rows.todayRow.let { at -> at >= 0 && listState.layoutInfo.visibleItemsInfo.any { it.index == at } } } }
    val reportToday by rememberUpdatedState(onTodayShown)
    LaunchedEffect(todayShown) { reportToday(todayShown) }
    val topDay by remember { derivedStateOf { held ?: rows.list.getOrNull(listState.firstVisibleItemIndex)?.day } }
    val reportTop by rememberUpdatedState(onTopDay)
    LaunchedEffect(topDay) { topDay?.let { reportTop(it) } }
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
    val reg = remember(drag) { Registry(dayRows, hosts, hostRows, drag) { access(it) } }
    LazyColumn(modifier.onGloballyPositioned { area[0] = it }, state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = bottomRoom)) {
        // The weeks above come in without moving what is on screen: every row is keyed by its day.
        items(rows.list.size, key = { "d:${rows.list[it].day}" }, contentType = { "day" }) { i ->
            val row = rows.list[i]
            Column {
                if (row.month) {
                    Text(
                        Format.monthYear(row.day),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (i == 0) 4.dp else 16.dp, bottom = 8.dp),
                    )
                }
                ScheduleDay(row, row.day == today, model, onOpenDay, onOpenEvent, onOpenTask, drag, reg)
            }
        }
    }
}

/** How long to wait before asking for weeks that couldn't be loaded again. */
private const val RETRY_MS = 3000L

/** One day of the Planning list: its items, its routine moments and whether a month starts with it. */
data class PlanRow(val day: LocalDate, val items: List<AgendaItem>, val moments: List<CalMoment>, val month: Boolean)

/** The rows of the Planning list. Plain, so it is unit tested. */
class PlanRows(val list: List<PlanRow>, private val from: LocalDate?, private val to: LocalDate?, today: LocalDate) {
    val todayRow: Int = list.indexOfFirst { it.day == today }

    /** Whether [day]'s week is in, so the list can go to it. */
    fun holds(day: LocalDate): Boolean = from != null && to != null && day in from..to

    /** The row of [day], or of the first day after it; -1 when there is neither. */
    fun index(day: LocalDate): Int = list.indexOfFirst { !it.day.isBefore(day) }

    /** Whether more weeks are wanted below ([later]) or above the row at [at], the outermost on screen ([PlanWeeks.wants]). */
    fun wants(at: Int, later: Boolean, scrolling: Boolean): Boolean {
        val edge = (if (later) to else from) ?: return false
        val left = if (later) list.size - 1 - at else at
        val day = list.getOrNull(at)?.day ?: edge
        return PlanWeeks.wants(left, abs(ChronoUnit.DAYS.between(day, edge)), scrolling)
    }

    companion object {
        /** The rows of [days] whose events are loaded, worked out four weeks at a time so no day looks through everything. */
        fun of(days: List<LocalDate>, model: CalendarModel, today: LocalDate): PlanRows {
            val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
            val shown = days.filter(model::eventsLoaded)
            var before: LocalDate? = null
            val rows = shown.chunked(28).flatMap { part ->
                Agenda.schedule(part, today, input, model.state.membership, model.viewSettings, model.zone).map { (d, items) ->
                    PlanRow(d, items, model.routineMoments(d), before?.let { it.month != d.month } ?: true).also { before = d }
                }
            }
            return PlanRows(rows, shown.firstOrNull(), shown.lastOrNull(), today)
        }
    }
}

@Composable
private fun ScheduleDay(
    row: PlanRow,
    isToday: Boolean,
    model: CalendarModel,
    onOpenDay: (LocalDate) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    drag: DragController?,
    reg: Registry,
) {
    val (day, items, moments) = row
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
        Column(Modifier.weight(1f).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Routine moments planned on the day: the whole-day ones after the other whole-day items, the others at their time.
            if (items.isEmpty() && moments.isEmpty()) {
                Text(
                    stringResource(R.string.schedule_nothing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
            val (whole, hours) = items.partition { it.allDay }
            whole.forEach { ScheduleItem(it, day, model, onOpenEvent, onOpenTask, drag, reg) }
            moments.filter { it.time == null }.forEach { RoutineScheduleRow(it, drag) }
            val timed = moments.filter { it.time != null }.toMutableList()
            hours.forEach { a ->
                while (timed.isNotEmpty() && (model.momentStart(timed[0]) ?: 0L) < a.start) RoutineScheduleRow(timed.removeAt(0), drag)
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
    private val drag: DragController?,
    val access: (Task) -> GtaskTimes.Access,
) {
    val hitDay: LocalDate? get() = (drag?.hit as? DropHit.Day)?.day
    val hitHost: String? get() = (drag?.hit as? DropHit.Time)?.hostKey
}

/** One item as a card in its colour, like a block in the day view: title, time and the slot's or meeting's tasks. */
@Composable
private fun ScheduleItem(a: AgendaItem, day: LocalDate, model: CalendarModel, onOpenEvent: (CalEvent) -> Unit, onOpenTask: (Task) -> Unit, drag: DragController?, reg: Registry) {
    // An open task keeps its colour after its time, until it is ticked off (Wim, 2026-12-08).
    val past = Agenda.past(a, model.now, model.zone)
    val color = pastColor(hexColor(a.color), past)
    // Over several days: one slim line on each, with what that day tells of it (Wim, 2026-12-29).
    val part = a.part(day, model.zone)
    val res = LocalResources.current
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    val icon = ItemMark.icon(ItemKind.of(a), narrow = false)
    val inset = if (icon != null) 24.dp else 0.dp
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
        Modifier.fillMaxWidth().heightIn(min = (if (a.allDay || part != null) ScheduleItemSize.ALL_DAY else maxOf(48, ScheduleItemSize.height((a.end - a.start) / Dates.MINUTE))).dp)
            // A planned task is outlined, as in every other view (Wim, 2026-12-18); events and slots are filled.
            .then(if (a.task != null) Modifier.plannedLook(color, calendarTones().panel, shape) else Modifier.clip(shape).background(blockFill(hexColor(a.color), if (past) PAST_FILL else 1f)))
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
            if (icon != null) {
                Icon(icon, null, tint = blockAccent(color), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                shownTitle(a.event, a.title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = pastText(past),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (part != null) {
                Text(
                    Format.range(res, a, day),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (past) pastText(true) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (a.overdue && a.task != null) {
            // Planned before today and not done (Wim, 2026-12-08): its old day and time in the error
            // colour (no slot name: Wim, 2026-12-12).
            Row(Modifier.padding(start = inset), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Format.overdueSince(a.task, withTime = true),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            }
        } else if (!a.allDay && part == null) {
            Text(
                Format.range(a),
                style = MaterialTheme.typography.bodySmall,
                color = if (past) pastText(true) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = inset),
            )
        }
        a.tasks.forEachIndexed { i, t ->
            // A whole row of 48dp opens the task, not only its small text. In a slot or meeting that
            // takes tasks it drags out, to another place in it or onto another one, as in the day grid.
            val rowDrag = if (takes) Modifier.onGloballyPositioned { reg.hostRows.getOrPut(e!!.key) { HashMap() }[i] = it }
                .dragSource(drag!!) { DragItem.TaskItem(t, e!!.key) } else Modifier
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpenTask(t) }.then(rowDrag).padding(start = inset),
                contentAlignment = Alignment.CenterStart,
            ) {
                // In a slot: the time the task has of its own there, before its title (Wim, 2026-12-19).
                Text("· " + listOfNotNull(Format.slotOwnTime(a, t), t.title).joinToString(" "), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
