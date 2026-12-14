package to.wim.planner.ui.calendar

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import to.wim.planner.data.model.ScheduleItemSize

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
 * "Planning": one list without end either way, as Google Calendar's schedule: near its end four
 * more weeks are added, at its top
 * four earlier ones ([onStartReached], false when it can't yet) and the list keeps its place.
 * Each item is as high as its length asks ([ScheduleItemSize]). A day with nothing on it is left out (today always shows); a month heading starts
 * each new month. A tap on a date opens that day, a tap on an item opens it.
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
    toToday: Int = 0,
    modifier: Modifier = Modifier,
    /** Lets a routine moment be held and dragged back to the Routines list. */
    drag: DragController? = null,
) {
    val listState = rememberLazyListState()
    // Near the end of the list, the next weeks are added (and loaded): it scrolls on without end.
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.run { totalItemsCount > 0 && (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 4 } } }
    LaunchedEffect(nearEnd, days.size, model.state.loading) { if (nearEnd && !model.state.loading) onEndReached() }
    val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
    val today = Dates.dayOf(model.now, model.zone)
    val list = Agenda.schedule(days, today, input, model.state.membership, model.viewSettings, model.zone) { model.eventsLoaded(it) }
    // Vandaag tapped: back to today's row once it is in the list (its days may still be loading).
    // A tap seen before the list was shown is not repeated, so turning the phone keeps its place.
    var todayDone by rememberSaveable { mutableIntStateOf(toToday) }
    val todayAt = ScheduleJump.index(list.map { it.first }, today)
    LaunchedEffect(toToday, todayAt) {
        if (toToday != todayDone && todayAt >= 0) {
            listState.scrollToItem(todayAt)
            todayDone = toToday
        }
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
    // Scrolled up to the top, or pulled down while there (a scroll with nothing left to move).
    val nearTop by remember { derivedStateOf { listState.isScrollInProgress && listState.lastScrolledBackward && listState.firstVisibleItemIndex <= 1 } }
    LaunchedEffect(nearTop) { if (nearTop) earlier() }
    val pull = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput && !listState.canScrollBackward) askEarlier()
                return Offset.Zero
            }
        }
    }
    LazyColumn(modifier.nestedScroll(pull), state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)) {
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
                    ScheduleDay(d, d == today, d < today, items, model, onOpenDay, onOpenEvent, onOpenTask, drag)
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
) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.Top) {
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
                ScheduleItem(a, model, onOpenEvent, onOpenTask)
            }
            timed.forEach { RoutineScheduleRow(it, drag) }
        }
    }
}

/** One item as a card in its colour, like a block in the day view: title, time and the slot's or meeting's tasks. */
@Composable
private fun ScheduleItem(a: AgendaItem, model: CalendarModel, onOpenEvent: (CalEvent) -> Unit, onOpenTask: (Task) -> Unit) {
    // An open task keeps its colour after its time, until it is ticked off (Wim, 2026-12-08).
    val past = Agenda.past(a, model.now, model.zone)
    val color = pastColor(hexColor(a.color), past)
    val shape = RoundedCornerShape(BLOCK_RADIUS)
    val icon = statusIcon(a.event) ?: when {
        a.task != null -> Icons.Outlined.CheckCircleOutline
        a.slot -> Icons.AutoMirrored.Outlined.ListAlt
        a.event?.guests?.isNotEmpty() == true -> Icons.Outlined.Groups
        else -> Icons.Outlined.Event
    }
    Column(
        Modifier.fillMaxWidth().heightIn(min = maxOf(48, ScheduleItemSize.height(if (a.allDay) null else (a.end - a.start) / Dates.MINUTE)).dp).clip(shape).background(blockFill(color, if (a.slot) 0.45f else 1f))
            .clickable { a.event?.let(onOpenEvent) ?: a.task?.let(onOpenTask) }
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
        a.tasks.forEach { t ->
            // A whole row of 48dp opens the task, not only its small text.
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onOpenTask(t) }.padding(start = 24.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("· " + t.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}


/** Where Vandaag scrolls the Planning list to (plain, so it is unit tested). */
object ScheduleJump {
    /** The row of [today] in the list's [days], or of the first day after it; -1 when the list has neither. */
    fun index(days: List<LocalDate>, today: LocalDate): Int = days.indexOfFirst { !it.isBefore(today) }
}
