package to.wim.planner.wear.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.wear.compose.foundation.ScrollInfoProvider
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.delay
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchRoutine
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTask
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchView
import to.wim.planner.watch.CompactIcons
import to.wim.planner.watch.RoutineIcons

/** Now, ticking every second while a screen shows it. */
@Composable
private fun now(): Long {
    val value by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    return value
}

/** The phone's clock format ([WatchSnapshot.timeFormat]), for every time on screen. */
val LocalTimeFormat = staticCompositionLocalOf<String?> { null }

@Composable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

@Composable
internal fun clock(ms: Long): String = WatchView.clock(ms, ZoneId.systemDefault(), LocalTimeFormat.current)

@Composable
private fun range(start: Long, end: Long, noEnd: Boolean = false): String = WatchView.range(start, end, noEnd, ZoneId.systemDefault(), LocalTimeFormat.current)

@Composable
private fun span(item: WatchItem): String =
    if (item.allDay) stringResource(R.string.all_day) else range(item.start, item.end, item.noEnd)

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/** A day as the phone's lists write it: "za 5 dec". */
@Composable
internal fun dayMedium(date: LocalDate): String = WatchView.dayMedium(date, locale())

/** A day heading as the phone's widgets write it: "Vandaag", "Morgen", "Za 5 dec". */
@Composable
internal fun dayHeader(date: String): String {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val today = LocalDate.now(ZoneId.systemDefault())
    return when (day) {
        today -> stringResource(R.string.today)
        today.plusDays(1) -> stringResource(R.string.tomorrow)
        else -> WatchView.dayHeading(day, locale())
    }
}

@Composable
private fun groupLabel(group: String): String = stringResource(
    when (group) {
        "Late" -> R.string.group_late
        "Today" -> R.string.group_today
        "Tomorrow" -> R.string.group_tomorrow
        "RestOfWeek" -> R.string.group_rest_of_week
        "NextWeek" -> R.string.group_next_week
        "WeekAfter" -> R.string.group_week_after
        "RestOfMonth" -> R.string.group_rest_of_month
        "NextMonth" -> R.string.group_next_month
        "Later" -> R.string.group_later
        "Done" -> R.string.group_done
        else -> R.string.group_none
    },
)

private fun colorOf(hex: String?) = Color(WatchView.color(hex))

/** A project's or calendar's colour as a dot, as the phone's ColorDot. */
@Composable
internal fun Dot(hex: String?, size: Int = 10) {
    Box(Modifier.size(size.dp).background(colorOf(hex), CircleShape))
}

/** The status circle the phone's task rows start with (open, busy, done), in the project's colour. */
private fun statusIcon(mark: WatchView.Mark): ImageVector = when (mark) {
    WatchView.Mark.BUSY -> Icons.Outlined.Contrast
    WatchView.Mark.DONE -> Icons.Outlined.TaskAlt
    WatchView.Mark.OPEN -> Icons.Outlined.RadioButtonUnchecked
}

@Composable
private fun TaskMark(task: WatchTask?, hex: String?) {
    Icon(statusIcon(WatchView.mark(task?.statusGroup)), contentDescription = task?.status, tint = colorOf(hex), modifier = Modifier.size(ButtonDefaults.IconSize))
}

/** The list's scroll morph: items shrink and round off near the top and bottom edge of a round screen. */
private val LocalSpec = staticCompositionLocalOf<TransformationSpec?> { null }

/** Full width, with the height the morph gives this item at its place on screen. */
@Composable
internal fun TransformingLazyColumnItemScope.fit(): Modifier =
    LocalSpec.current?.let { Modifier.fillMaxWidth().transformedHeight(this, it) } ?: Modifier.fillMaxWidth()

/** The card's or button's shape morphing with the scroll, so nothing is cut off by the round edge. */
@Composable
internal fun TransformingLazyColumnItemScope.morph(): SurfaceTransformation? = LocalSpec.current?.let { SurfaceTransformation(it) }

/** [fraction] of the screen's width, for side room that grows with the watch. */
@Composable
private fun screenWidthFraction(fraction: Float) = (LocalConfiguration.current.screenWidthDp * fraction).dp

/** Side room for plain text in a list, so lines near the top and bottom stay inside the round screen. */
@Composable
private fun textPadding(): Modifier = Modifier.fillMaxWidth().padding(horizontal = screenWidthFraction(0.12f))

/** A detail page's title: centred, with the extra side room a title right under the time needs. */
private fun TransformingLazyColumnScope.title(text: String) {
    item {
        Text(
            text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = screenWidthFraction(0.12f)),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The project line under a task's title, as the phone's ProjectLine: its colour dot and name. */
private fun TransformingLazyColumnScope.projectLine(name: String, hex: String?) {
    item {
        Row(textPadding(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Dot(hex)
            Spacer(Modifier.width(8.dp))
            Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A detail as the phone shows one: the icon of its concept and the value, never a sentence
 * (docs/ui-rules.md, "Row details are an icon and a value").
 */
private fun TransformingLazyColumnScope.detail(
    icon: ImageVector,
    description: @Composable () -> String?,
    text: @Composable () -> String,
    color: @Composable () -> Color = { MaterialTheme.colorScheme.onSurfaceVariant },
    iconTint: @Composable () -> Color = color,
    maxLines: Int = 2,
    onClick: (() -> Unit)? = null,
    onClickLabel: @Composable () -> String? = { null },
) {
    item {
        val label = onClickLabel()
        val tap = if (onClick != null) Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick) else Modifier
        Row(textPadding().then(tap), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = description(), tint = iconTint(), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text(), style = MaterialTheme.typography.bodyMedium, color = color(), textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A detail whose mark is a colour, as the phone's calendar row: the colour dot and the name. */
private fun TransformingLazyColumnScope.colorDetail(hex: String?, description: @Composable () -> String, text: String) {
    item {
        val label = description()
        Row(
            textPadding().semantics(mergeDescendants = true) { contentDescription = "$label: $text" },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(hex, size = 12)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The answers the watch offers, in the phone's order, with their button text. */
private val ANSWERS = listOf(
    WatchItem.ACCEPTED to R.string.rsvp_yes,
    WatchItem.DECLINED to R.string.rsvp_no,
    WatchItem.TENTATIVE to R.string.rsvp_maybe,
)

/**
 * An appointment as the phone's calendar draws one: tinted with its calendar's colour (38% in the
 * dark, as the phone's blocks) with a thin border in it, the time on top and the title under it. A
 * time slot has the same colour and shows the time slot's list icon, as on the phone.
 */
@Composable
private fun TransformingLazyColumnItemScope.EventCard(item: WatchItem, extra: String?, onClick: () -> Unit) {
    val accent = colorOf(item.color)
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Card(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        border = BorderStroke(1.dp, accent),
        colors = CardDefaults.cardColors(
            containerColor = lerp(surface, accent, 0.38f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.slot) {
                Icon(Icons.AutoMirrored.Outlined.ListAlt, contentDescription = stringResource(R.string.kind_block), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(span(item), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(item.title.ifBlank { stringResource(R.string.no_title) }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        extra?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/**
 * A list screen with the time on top, the scroll indicator and, when given, an edge button.
 * [centered]: content shorter than the round screen sits in its middle instead of right under the
 * time (detail pages and empty lists); longer content still starts at the top and scrolls.
 */
@Composable
internal fun ListScreen(edge: (@Composable () -> Unit)? = null, centered: Boolean = false, content: TransformingLazyColumnScope.() -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val arrangement = Arrangement.spacedBy(4.dp, if (centered) Alignment.CenterVertically else Alignment.Top)
    CompositionLocalProvider(LocalSpec provides rememberTransformationSpec()) {
        if (edge != null) {
            ScreenScaffold(scrollState = state, edgeButton = { edge() }) { padding ->
                TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = arrangement, modifier = Modifier.fillMaxSize(), content = content)
            }
        } else {
            ScreenScaffold(scrollState = state) { padding ->
                TransformingLazyColumn(state = state, contentPadding = padding, verticalArrangement = arrangement, modifier = Modifier.fillMaxSize(), content = content)
            }
        }
    }
}

internal fun TransformingLazyColumnScope.header(maxLines: Int = 1, text: @Composable () -> String) {
    item { ListHeader { Text(text(), maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) } }
}

internal fun TransformingLazyColumnScope.note(res: Int) {
    item {
        Text(
            stringResource(res),
            modifier = textPadding().padding(vertical = 8.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A task as on every other screen of Planner: the status circle in its project's colour, the
 * title, and under it the project ([secondary] replaces it, e.g. its time on Kalender).
 */
@Composable
private fun TransformingLazyColumnItemScope.TaskButton(task: WatchTask, secondary: String? = task.project, secondaryColor: Color? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = { TaskMark(task, task.color) },
        secondaryLabel = secondary?.let { { Text(it, color = secondaryColor ?: Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(task.title.ifBlank { stringResource(R.string.no_title) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

/** "+" at the foot of Kalender and Taken: a new appointment or task. Only when the phone sent where it can go. */
private fun newButton(show: Boolean, description: Int, onClick: () -> Unit): (@Composable () -> Unit)? =
    if (!show) null else {
        {
            EdgeButton(onClick = onClick) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(description))
            }
        }
    }

/**
 * Vandaag, Agenda and Overzicht as three pages (docs/redesign/desktop-watch-widgets.md 2.1): the
 * watch is for doing, so it follows Vandaag closely and keeps the coming days for a glance.
 */
@Composable
fun HomePager(snapshot: WatchSnapshot?, page: MutableIntState, notifications: NotificationsPrompt, open: (String) -> Unit) {
    val pager = rememberPagerState(initialPage = page.intValue) { Pages.COUNT }
    LaunchedEffect(page.intValue) { pager.scrollToPage(page.intValue) }
    LaunchedEffect(pager.currentPage) { page.intValue = pager.currentPage }
    HorizontalPagerScaffold(pagerState = pager) {
        HorizontalPager(state = pager) { index ->
            when (index) {
                Pages.TODAY -> TodayPage(snapshot, notifications, open)
                Pages.AGENDA -> CalendarPage(snapshot, open)
                else -> OverviewPage(snapshot, open)
            }
        }
    }
}

/**
 * Vandaag (the phone's, [WatchSnapshot.today]): Nu (the current block or the running timer, with
 * its tasks and routines), then today in time order, Nog te doen and Te laat. A tap opens the task,
 * routine or appointment; the edge button the timer.
 */
@Composable
private fun TodayPage(snapshot: WatchSnapshot?, notifications: NotificationsPrompt, open: (String) -> Unit) {
    val t = snapshot?.today
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    val routines = snapshot?.routines.orEmpty().associateBy { it.key }
    val running = snapshot?.running
    val now = now()
    val empty = t == null || (t.now == null && t.later.isEmpty() && t.todo.isEmpty() && t.late.isEmpty())
    ListScreen(
        edge = {
            EdgeButton(onClick = { open(if (running != null) Routes.TIMER else Routes.START) }) {
                Icon(
                    if (running != null) Icons.Outlined.Timer else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (running != null) R.string.timer else R.string.timer_start),
                )
            }
        },
        centered = empty && running == null,
    ) {
        if (notifications.off.value) notificationsRow(notifications)
        header { stringResource(R.string.today) }
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            t == null -> note(R.string.nothing_planned)
        }
        // Nu: the running timer, then the block or appointment going on with its tasks and routines.
        if (running != null) item { RunningButton(running, now) { open(Routes.TIMER) } }
        t?.now?.item?.let { key ->
            val item = t.later.firstOrNull { it.key == key } ?: snapshot.days.flatMap { it.items }.firstOrNull { it.key == key }
            if (item != null) item { EventCard(item, extra = stringResource(R.string.now), onClick = { open(Routes.item(item.key)) }) }
            t.now.taskIds.mapNotNull { tasks[it] }.forEach { task -> item { TaskButton(task) { open(Routes.task(task.id)) } } }
            t.now.routines.mapNotNull { routines[it] }.forEach { r -> item { RoutineButton(r) { open(Routes.routine(r.key)) } } }
        }
        if (t != null && t.now == null && running == null) {
            val next = t.next?.let { k -> t.later.firstOrNull { it.key == k } }
            header { stringResource(R.string.today_next) }
            if (next == null) note(R.string.nothing_planned)
        }
        t?.later?.takeIf { it.isNotEmpty() }?.let { later ->
            if (t.now != null || running != null) header { stringResource(R.string.today_later) }
            later.forEach { i -> laterRow(i, tasks, routines, open) }
        }
        if (t != null && t.todo.isNotEmpty()) {
            header { stringResource(R.string.today_todo) }
            t.todo.forEach { r ->
                r.task?.let { tasks[it] }?.let { task -> item { TaskButton(task) { open(Routes.task(task.id)) } } }
                r.routine?.let { routines[it] }?.let { rt -> item { RoutineButton(rt) { open(Routes.routine(rt.key)) } } }
            }
        }
        if (t != null && t.late.isNotEmpty()) {
            item {
                ListHeader { Text(groupLabel("Late"), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            t.late.mapNotNull { tasks[it] }.forEach { task -> item { TaskButton(task) { open(Routes.task(task.id)) } } }
        }
        filterButton(snapshot, open)
    }
}

/** One item of today: a routine moment (its routine), a planned task, or an appointment's card. */
private fun TransformingLazyColumnScope.laterRow(i: WatchItem, tasks: Map<String, WatchTask>, routines: Map<String, WatchRoutine>, open: (String) -> Unit) {
    val routine = i.routine?.let { routines[it] }
    val task = i.taskId?.let { tasks[it] }
    item {
        when {
            routine != null -> RoutineButton(routine, time = clock(i.start)) { open(Routes.routine(routine.key)) }
            task != null -> TaskButton(task.copy(color = task.color ?: i.color), secondary = span(i)) { open(Routes.task(task.id)) }
            else -> EventCard(i, extra = listOfNotNull(where(i), i.taskIds.size.takeIf { it > 0 }?.let { n -> pluralTasks(n) }).joinToString(" · ").ifEmpty { null }, onClick = { open(Routes.item(i.key)) })
        }
    }
}

/** The running timer as the phone's timer bar: primaryContainer, the project's dot, the time so far. */
@Composable
private fun TransformingLazyColumnItemScope.RunningButton(running: to.wim.planner.watch.WatchTimer, now: Long, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            secondaryContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        icon = { Dot(running.color, size = 12) },
        secondaryLabel = { Text(WatchView.elapsed(now - running.start)) },
        label = { Text(running.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

/** A routine as on the phone: its icon in its project's colour, its name and what is left ([time]: a moment's time first). */
@Composable
private fun TransformingLazyColumnItemScope.RoutineButton(r: WatchRoutine, time: String? = null, onClick: () -> Unit) {
    val detail = listOfNotNull(time, r.detail.takeIf { it.isNotEmpty() }).joinToString(" · ")
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = if (r.finished) ButtonDefaults.outlinedButtonColors() else ButtonDefaults.filledTonalButtonColors(),
        border = if (r.finished) ButtonDefaults.outlinedButtonBorder(enabled = true) else null,
        icon = { RoutineIcon(r.icon, if (r.finished) null else r.color) },
        secondaryLabel = detail.takeIf { it.isNotEmpty() }?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (r.late) MaterialTheme.colorScheme.error else Color.Unspecified) } },
        label = { Text(r.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

/** Without notifications the phone's reminders can't open here: a tap allows them. */
private fun TransformingLazyColumnScope.notificationsRow(notifications: NotificationsPrompt) {
    item {
        Button(
            onClick = notifications.allow,
            modifier = fit(),
            transformation = morph(),
            colors = ButtonDefaults.filledTonalButtonColors(),
            icon = { Icon(Icons.Outlined.NotificationsOff, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize)) },
            label = { Text(stringResource(R.string.notifications_off), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        )
    }
}

/**
 * Overzicht: Alle taken (the open count; it opens the tasks by deadline), routines done this week,
 * worked today and this week, and per project with a weekly goal "6 u 30 van 20 u" with a thin bar.
 */
@Composable
private fun OverviewPage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val o = snapshot?.overview
    val running = snapshot?.running
    val now = now()
    ListScreen(
        edge = {
            EdgeButton(onClick = { open(if (running != null) Routes.TIMER else Routes.START) }) {
                Icon(
                    if (running != null) Icons.Outlined.Timer else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (running != null) R.string.timer else R.string.timer_start),
                )
            }
        },
    ) {
        header { stringResource(R.string.overview) }
        if (snapshot == null || !snapshot.signedIn) note(R.string.open_phone)
        if (snapshot != null) {
            val count = o?.openTasks ?: snapshot.groups.sumOf { it.ids.size }
            item {
                Button(
                    onClick = { open(Routes.TASKS) },
                    modifier = fit(),
                    transformation = morph(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    secondaryLabel = { Text(pluralTasks(count), maxLines = 1) },
                    label = { Text(stringResource(R.string.all_tasks), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            val done = o?.routinesDone
            val due = o?.routinesDue
            if (done != null && due != null) item { Line(stringResource(R.string.routines_done, done, due)) }
            val runningMinutes = running?.let { (now - it.start).coerceAtLeast(0) / 60_000 } ?: 0
            item { Line(stringResource(R.string.worked_today, WatchView.duration(snapshot.workedMinutes + runningMinutes, hourShort()))) }
            snapshot.weekMinutes?.let { week -> item { Line(stringResource(R.string.worked_week, WatchView.duration(week + runningMinutes, hourShort()))) } }
            if (running != null) item { RunningButton(running, now) { open(Routes.TIMER) } }
            o?.goals.orEmpty().forEach { g -> item { GoalLine(g) } }
        }
    }
}

/** A quiet centred line of Overzicht. */
@Composable
private fun Line(text: String) {
    Text(
        text,
        modifier = textPadding(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A project's weekly goal: its dot and name, "6 u 30 van 20 u" and a thin bar in its colour. */
@Composable
private fun GoalLine(g: to.wim.planner.watch.WatchGoal) {
    val hour = hourShort()
    Column(textPadding().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(g.color, size = 8)
            Spacer(Modifier.width(6.dp))
            Text(g.project, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            stringResource(R.string.goal_of, WatchView.duration(g.tracked, hour), WatchView.duration(g.goal, hour)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Box(Modifier.fillMaxWidth(WatchView.goalShare(g.tracked, g.goal)).height(4.dp).clip(CircleShape).background(colorOf(g.color)))
        }
    }
}

/** Where an appointment is: its place, or "Videogesprek" for a call, as the phone's widgets. */
@Composable
private fun where(item: WatchItem): String? = item.place ?: if (item.call) stringResource(R.string.video_call) else null

/** Agenda: the coming days from tomorrow on (today is on Vandaag), "+" a new appointment at the foot. */
@Composable
private fun CalendarPage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    val today = LocalDate.now(ZoneId.systemDefault())
    // A phone that sends no Vandaag: today stays here.
    val days = snapshot?.days.orEmpty().filter { snapshot?.today == null || it.date > today.toString() }
    ListScreen(
        edge = newButton(snapshot?.calendars.orEmpty().isNotEmpty(), R.string.new_event) { open(Routes.NEW_EVENT) },
        centered = days.all { it.items.isEmpty() },
    ) {
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            days.all { it.items.isEmpty() } -> note(R.string.nothing_planned)
        }
        days.filter { it.items.isNotEmpty() }.forEach { day ->
            header { dayHeader(day.date) }
            // Holidays, birthdays, out of office and the working location: one short line, not cards.
            WatchView.labelLine(day.items).let { (shown, more) -> if (shown.isNotEmpty()) item { DayLabelLine(shown, more) } }
            WatchView.listed(day.items).forEach { item ->
                val task = item.taskId?.let { tasks[it] }
                item {
                    if (task != null) {
                        // A planned task is a task row, never an appointment's card (docs/ui-rules.md).
                        // Planned on a day that has passed and still open: on today, with that day in red (as on the phone).
                        val since = WatchView.overdueSince(item, task, ZoneId.systemDefault(), today)
                        TaskButton(
                            task.copy(color = task.color ?: item.color),
                            secondary = since?.let { dayMedium(it) } ?: span(item),
                            secondaryColor = if (since != null) MaterialTheme.colorScheme.error else null,
                        ) { open(Routes.task(task.id)) }
                    } else {
                        EventCard(
                            item,
                            extra = listOfNotNull(where(item), item.taskIds.size.takeIf { it > 0 }?.let { n -> pluralTasks(n) }).joinToString(" · ").ifEmpty { null },
                            onClick = { open(Routes.item(item.key)) },
                        )
                    }
                }
            }
        }
        filterButton(snapshot, open)
    }
}

/**
 * The day line under a day's heading (Wim, 2026-12-09; 2026-12-10): one entry as its icon and name,
 * several as icons only ([WatchView.labelLine]: at most four, then a small dot for the rest), each in its
 * calendar's colour. Quiet supporting text, centred like the heading; nothing to tap (the phone has
 * the rest).
 */
@Composable
private fun DayLabelLine(shown: List<WatchItem>, more: Int) {
    val icon = @Composable { l: WatchItem ->
        Icon(labelIcon(l), contentDescription = null, modifier = Modifier.size(14.dp), tint = colorOf(l.labelColor ?: l.color))
    }
    val text = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        textPadding().semantics(mergeDescendants = true) { contentDescription = shown.joinToString(", ") { it.title } },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (shown.size == 1 && more == 0) {
            val l = shown[0]
            val name = l.title.ifBlank {
                stringResource(if (l.label == WatchItem.AWAY) R.string.kind_away else if (l.label == WatchItem.LOCATION) R.string.kind_location else R.string.no_title)
            }
            icon(l)
            Text(name, style = MaterialTheme.typography.labelSmall, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            shown.forEach { icon(it) }
            // The dot: there are more than fit (Wim, 2026-12-12, instead of "+n").
            if (more > 0) Box(Modifier.size(4.dp).background(text, CircleShape))
        }
    }
}

/** A label's icon: its calendar's own, a plane for out of office, a place for a working location. */
private fun labelIcon(l: WatchItem): ImageVector = when (l.label) {
    WatchItem.CALENDAR -> CompactIcons.of(l.labelIcon)
    WatchItem.HOLIDAY -> Icons.Outlined.Flag
    WatchItem.BIRTHDAY -> Icons.Outlined.Cake
    WatchItem.AWAY -> Icons.Outlined.FlightTakeoff
    else -> Icons.Outlined.Place
}

@Composable
private fun pluralTasks(n: Int): String = LocalResources.current.getQuantityString(R.plurals.tasks_count, n, n)

/** Overzicht › Alle taken: the open tasks by deadline group, as the phone's Taken, "+" a new task at the foot. */
@Composable
fun TasksScreen(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    ListScreen(
        edge = newButton(snapshot?.targets.orEmpty().isNotEmpty(), R.string.new_task) { open(Routes.NEW_TASK) },
        centered = snapshot?.groups.orEmpty().all { it.ids.isEmpty() },
    ) {
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            snapshot.groups.all { it.ids.isEmpty() } -> note(R.string.no_tasks)
        }
        snapshot?.groups.orEmpty().filter { it.ids.isNotEmpty() }.forEach { group ->
            item {
                // The group's name in the colour the phone gives it: primary, overdue in the error colour.
                ListHeader {
                    Text(
                        groupLabel(group.group),
                        color = if (group.group == "Late") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            group.ids.mapNotNull { tasks[it] }.forEach { task ->
                item { TaskButton(task) { open(Routes.task(task.id)) } }
            }
        }
        filterButton(snapshot, open)
    }
}

/**
 * A routine's icon as on the phone (docs/redesign/visual.md, rule 4): in a circle of its colour at
 * 30 %, the icon in a shade of it pulled toward onSurface (the phone's Tint.circle and Tint.shade).
 * Without a colour (or once finished) the plain icon.
 */
@Composable
private fun RoutineIcon(icon: String?, color: String?) {
    if (color == null) {
        Icon(RoutineIcons.of(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize), tint = LocalContentColor.current)
        return
    }
    val c = colorOf(color)
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(32.dp).clip(CircleShape).background(lerp(scheme.surfaceContainer, c, 0.30f)), contentAlignment = Alignment.Center) {
        Icon(RoutineIcons.of(icon), contentDescription = null, modifier = Modifier.size(20.dp), tint = lerp(scheme.onSurface, c, 0.55f))
    }
}

@Composable
private fun hourShort() = stringResource(R.string.hour_short)

/** A deadline's time of day (minutes) in the phone's clock format. */
@Composable
private fun minuteClock(minute: Int): String =
    clock(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).plusMinutes(minute.toLong()).toInstant().toEpochMilli())

/** A task's planning as the phone's task rows write it: "za 5 dec 10:00–11:00", the start alone when it keeps no end. */
@Composable
private fun planText(task: WatchTask): String? {
    val start = task.planStart ?: return null
    val day = dayMedium(dayOf(start))
    return when {
        task.planAllDay -> day
        task.planNoEnd || task.planEnd == null -> "$day ${clock(start)}"
        else -> "$day ${range(start, task.planEnd)}"
    }
}

/** One routine of today: its name and what is left; Gedaan (the next moment) or +1, as the phone's buttons. */
@Composable
fun RoutineScreen(snapshot: WatchSnapshot?, key: String, phone: Phone) {
    val r = snapshot?.routines?.firstOrNull { it.key == key }
    ListScreen(centered = true) {
        if (r == null) {
            note(R.string.problem_gone)
            return@ListScreen
        }
        title(r.name)
        if (r.detail.isNotEmpty()) detail(RoutineIcons.of(r.icon), { null }, { r.detail })
        if (!r.finished) {
            item {
                Button(
                    onClick = { phone.routine(r.key) },
                    enabled = !phone.busy,
                    modifier = fit(),
                    transformation = morph(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(if (r.count) Icons.Rounded.Add else Icons.Rounded.Check, contentDescription = null) },
                    label = { Text(stringResource(if (r.count) R.string.plus_one else R.string.done_routine)) },
                )
            }
        }
    }
}

/** One task: its project, planning, deadline and status; Voltooien asks first, Starten starts a timer on it. */
@Composable
fun TaskScreen(snapshot: WatchSnapshot?, id: String, phone: Phone) {
    val task = snapshot?.tasks?.firstOrNull { it.id == id }
    ListScreen(
        edge = task?.takeIf { it.canTime }?.let {
            {
                EdgeButton(onClick = { phone.start(snapshot, StartRequest(WatchStart.TASK, it.id, it.title)) }, enabled = !phone.busy) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.start))
                }
            }
        },
        centered = true,
    ) {
        if (task == null) {
            note(R.string.problem_gone)
            return@ListScreen
        }
        title(task.title)
        task.project?.let { projectLine(it, task.color) }
        if (task.planStart != null) {
            detail(Icons.Outlined.EventAvailable, { stringResource(R.string.task_planned) }, { planText(task).orEmpty() })
        }
        task.deadline?.let { deadline ->
            val day = runCatching { LocalDate.parse(deadline) }.getOrNull()
            detail(
                Icons.Outlined.Flag,
                { stringResource(R.string.field_deadline) },
                { (day?.let { dayMedium(it) } ?: deadline) + (task.deadlineMinute?.let { m -> ", " + minuteClock(m) } ?: "") },
                color = { if (task.late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant },
            )
        }
        task.status?.let { status ->
            detail(statusIcon(WatchView.mark(task.statusGroup)), { stringResource(R.string.field_status) }, { status }, iconTint = { colorOf(task.color) })
        }
        if (task.people.isNotEmpty()) {
            detail(Icons.Outlined.Person, { stringResource(R.string.field_people) }, { task.people.joinToString(", ") })
        }
        task.notes?.let { notes ->
            item {
                Text(
                    notes,
                    modifier = textPadding().padding(vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (task.canComplete) {
            item {
                Button(
                    onClick = { phone.completing = task.id to task.title },
                    enabled = !phone.busy,
                    modifier = fit(),
                    transformation = morph(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(Icons.Outlined.TaskAlt, contentDescription = null) },
                    label = { Text(stringResource(R.string.complete)) },
                )
            }
        }
    }
}

/**
 * An appointment or time slot as the phone's event screen shows it: its project, day and time,
 * calendar, free, place, video call, your answer to the invitation, description, guests and the
 * tasks in it.
 */
@Composable
fun ItemScreen(snapshot: WatchSnapshot?, key: String, phone: Phone, open: (String) -> Unit) {
    val item = snapshot?.days?.flatMap { it.items }?.firstOrNull { it.key == key }
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    val noTitle = stringResource(R.string.no_title)
    val context = LocalContext.current
    // The place opens in Google Maps on the watch, only when the watch has an app for it.
    val maps = remember(item?.place) { item?.place?.let { mapsIntent(context, it) } }
    ListScreen(
        // Starten for an appointment or slot of a project that keeps time (Wim, 2026-12-10), as on a task.
        edge = item?.takeIf { it.canTime }?.let {
            {
                EdgeButton(onClick = { phone.start(snapshot, StartRequest(WatchStart.EVENT, it.key, it.title.ifBlank { noTitle })) }, enabled = !phone.busy) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.start))
                }
            }
        },
        centered = true,
    ) {
        if (item == null) {
            note(R.string.problem_gone)
            return@ListScreen
        }
        title(item.title.ifBlank { noTitle })
        item.project?.let { projectLine(it, item.projectColor) }
        if (item.slot) {
            detail(Icons.AutoMirrored.Outlined.ListAlt, { null }, { stringResource(R.string.kind_block) })
        }
        detail(Icons.Outlined.Schedule, { null }, { dayMedium(dayOf(item.start)) + if (item.allDay) "" else " " + range(item.start, item.end, item.noEnd) })
        item.calendar?.let { name -> colorDetail(item.calendarColor, { stringResource(R.string.field_calendar) }, name) }
        if (item.free) detail(Icons.Outlined.WorkOutline, { null }, { stringResource(R.string.availability_free) })
        item.place?.let { place ->
            detail(
                Icons.Outlined.Place,
                { null },
                { place },
                color = { if (maps != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant },
                onClick = maps?.let { intent -> { runCatching { context.startActivity(intent) } } },
                onClickLabel = { stringResource(R.string.open_maps) },
            )
        }
        if (item.call) detail(Icons.Outlined.Videocam, { null }, { stringResource(R.string.video_call) })
        item.response?.let { response ->
            // Ja / Nee / Misschien as on the phone, the current answer chosen; a tap asks "Antwoord versturen?" first.
            header { stringResource(R.string.invitation) }
            ANSWERS.forEach { (answer, label) ->
                item {
                    val text = stringResource(label)
                    Choice(text, response == answer) { if (response != answer && !phone.busy) phone.responding = Answer(item.key, answer, text) }
                }
            }
        }
        item.notes?.let { notes -> detail(Icons.AutoMirrored.Outlined.Notes, { stringResource(R.string.field_description) }, { notes }, maxLines = 8) }
        if (item.guestCount > 0) {
            header { stringResource(R.string.guests) }
            item {
                val more = item.guestCount - item.guests.size
                Text(
                    (item.guests + listOfNotNull(if (more > 0) "+$more" else null)).joinToString("\n"),
                    modifier = textPadding(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val inside = item.taskIds.mapNotNull { tasks[it] }
        if (inside.isNotEmpty()) {
            header(maxLines = 2) { stringResource(if (item.slot) R.string.slot_tasks else R.string.meeting_tasks) }
            inside.forEach { task ->
                item { TaskButton(task) { open(Routes.task(task.id)) } }
            }
        }
    }
}

/**
 * An intent that shows [place] in a maps app on the watch (Google Maps), or null when the watch
 * has none or the place is a web address (a call link): then it stays plain text.
 */
private fun mapsIntent(context: Context, place: String): Intent? {
    val text = place.trim()
    if (text.isEmpty() || text.startsWith("https://", ignoreCase = true) || text.startsWith("http://", ignoreCase = true)) return null
    val intent = Intent(Intent.ACTION_VIEW, ("geo:0,0?q=" + Uri.encode(text)).toUri())
    return intent.takeIf { it.resolveActivity(context.packageManager) != null }
}

/** The running timer: a ring for the task's planned time, the time so far, Stoppen. */
@Composable
fun TimerScreen(snapshot: WatchSnapshot?, phone: Phone, open: (String) -> Unit) {
    val running = snapshot?.running
    val now = now()
    ScreenScaffold(
        scrollInfoProvider = ScrollInfoProvider(rememberScrollState()),
        edgeButton = {
            if (running != null) {
                EdgeButton(onClick = { phone.stop(running.entryId) }, enabled = !phone.busy) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Text(stringResource(R.string.timer_stop))
                }
            } else {
                EdgeButton(onClick = { open(Routes.START) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Text(stringResource(R.string.start))
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (running != null) {
                WatchView.progress(running.start, running.plannedMs, now)?.let { progress ->
                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize())
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 28.dp).padding(bottom = 40.dp)) {
                    running.project?.let { project ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(running.color)
                            Spacer(Modifier.width(6.dp))
                            Text(project, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(WatchView.elapsed(now - running.start), style = MaterialTheme.typography.displaySmall, maxLines = 1)
                    Text(running.title, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            } else {
                Text(stringResource(R.string.no_timer), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 28.dp).padding(bottom = 40.dp))
            }
        }
    }
}

/** Timer starten: today's and late tasks (their status circle), then the last things timed (their project's dot). */
@Composable
fun StartScreen(snapshot: WatchSnapshot?, phone: Phone) {
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    ListScreen {
        header { stringResource(R.string.timer_start) }
        val starts = snapshot?.starts.orEmpty()
        if (starts.isEmpty()) note(if (snapshot == null) R.string.open_phone else R.string.nothing_to_start)
        starts.forEach { start ->
            item {
                Button(
                    onClick = { phone.start(snapshot, StartRequest(start.kind, start.id, start.title)) },
                    enabled = !phone.busy,
                    modifier = fit(),
                    transformation = morph(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = {
                        if (start.kind == WatchStart.TASK) TaskMark(tasks[start.id], start.color)
                        else Box(Modifier.size(ButtonDefaults.IconSize), contentAlignment = Alignment.Center) { Dot(start.color, size = 12) }
                    },
                    secondaryLabel = start.project?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    label = { Text(start.title.ifBlank { stringResource(R.string.no_title) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}
