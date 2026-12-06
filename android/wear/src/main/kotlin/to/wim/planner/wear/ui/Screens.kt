package to.wim.planner.wear.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.foundation.ScrollInfoProvider
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.TitleCard
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlinx.coroutines.delay
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTask
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchView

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

@Composable
private fun clock(ms: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(ms))

@Composable
private fun span(item: WatchItem): String =
    if (item.allDay) stringResource(R.string.all_day) else "${clock(item.start)} – ${clock(item.end)}"

@Composable
private fun dayLabel(date: String): String {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val today = LocalDate.now(ZoneId.systemDefault())
    return when (day) {
        today -> stringResource(R.string.today)
        today.plusDays(1) -> stringResource(R.string.tomorrow)
        else -> day.format(DateTimeFormatter.ofPattern("EEE d MMM", LocalConfiguration.current.locales[0]))
    }
}

/** A day in the calendar list as Google's watch calendar writes it: "Vandaag zo 6", "Morgen ma 7", "di 8 dec". */
@Composable
private fun dayHeader(date: String): String {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    val today = LocalDate.now(ZoneId.systemDefault())
    val locale = LocalConfiguration.current.locales[0]
    return when (day) {
        today -> "${stringResource(R.string.today)} ${day.format(DateTimeFormatter.ofPattern("EEE d", locale))}"
        today.plusDays(1) -> "${stringResource(R.string.tomorrow)} ${day.format(DateTimeFormatter.ofPattern("EEE d", locale))}"
        else -> day.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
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

/** The calendar's or project's colour as a dot. */
@Composable
private fun Dot(hex: String?) {
    val color = WatchView.color(hex)?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Box(Modifier.size(10.dp).background(color, CircleShape))
}

/** The list's scroll morph: items shrink and round off near the top and bottom edge of a round screen. */
private val LocalSpec = staticCompositionLocalOf<TransformationSpec?> { null }

/** Full width, with the height the morph gives this item at its place on screen. */
@Composable
private fun TransformingLazyColumnItemScope.fit(): Modifier =
    LocalSpec.current?.let { Modifier.fillMaxWidth().transformedHeight(this, it) } ?: Modifier.fillMaxWidth()

/** The card's or button's shape morphing with the scroll, so nothing is cut off by the round edge. */
@Composable
private fun TransformingLazyColumnItemScope.morph(): SurfaceTransformation? = LocalSpec.current?.let { SurfaceTransformation(it) }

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

/** A line under a detail page's title. */
private fun TransformingLazyColumnScope.line(text: String, maxLines: Int = 2, color: @Composable () -> Color = { MaterialTheme.colorScheme.onSurfaceVariant }) {
    item {
        Text(text, modifier = textPadding(), textAlign = TextAlign.Center, color = color(), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * An appointment or a time entry as a card tinted with its calendar's or project's colour, the time
 * on top, as Google's watch calendar shows them. [onClick] null: not tappable.
 */
@Composable
private fun TransformingLazyColumnItemScope.EventCard(time: String, title: String, extra: String?, hex: String?, onClick: (() -> Unit)?) {
    val accent = WatchView.color(hex)?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Card(
        onClick = onClick ?: {},
        enabled = onClick != null,
        modifier = fit(),
        transformation = morph(),
        colors = CardDefaults.cardColors(
            containerColor = lerp(MaterialTheme.colorScheme.surfaceContainer, accent, 0.28f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(time, style = MaterialTheme.typography.labelMedium, color = lerp(accent, Color.White, 0.35f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        extra?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** A list screen with the time on top, the scroll indicator and, when given, an edge button. */
@Composable
private fun ListScreen(edge: (@Composable () -> Unit)? = null, content: TransformingLazyColumnScope.() -> Unit) {
    val state = rememberTransformingLazyColumnState()
    CompositionLocalProvider(LocalSpec provides rememberTransformationSpec()) {
        if (edge != null) {
            ScreenScaffold(scrollState = state, edgeButton = { edge() }) { padding ->
                TransformingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize(), content = content)
            }
        } else {
            ScreenScaffold(scrollState = state) { padding ->
                TransformingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize(), content = content)
            }
        }
    }
}

private fun TransformingLazyColumnScope.header(text: @Composable () -> String) {
    item { ListHeader { Text(text(), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
}

private fun TransformingLazyColumnScope.note(res: Int) {
    item {
        Text(
            stringResource(res),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TransformingLazyColumnItemScope.TaskButton(task: WatchTask, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = { Dot(task.color) },
        secondaryLabel = task.project?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

/** Kalender, Taken and Tijd as three pages, swiped as the phone's tabs. */
@Composable
fun HomePager(snapshot: WatchSnapshot?, page: MutableIntState, open: (String) -> Unit) {
    val pager = rememberPagerState(initialPage = page.intValue) { 3 }
    LaunchedEffect(page.intValue) { pager.scrollToPage(page.intValue) }
    LaunchedEffect(pager.currentPage) { page.intValue = pager.currentPage }
    HorizontalPagerScaffold(pagerState = pager) {
        HorizontalPager(state = pager) { index ->
            when (index) {
                0 -> CalendarPage(snapshot, open)
                1 -> TasksPage(snapshot, open)
                else -> TimePage(snapshot, open)
            }
        }
    }
}

@Composable
private fun CalendarPage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    ListScreen {
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            snapshot.days.all { it.items.isEmpty() } -> note(R.string.nothing_planned)
        }
        snapshot?.days.orEmpty().filter { it.items.isNotEmpty() }.forEach { day ->
            header { dayHeader(day.date) }
            day.items.forEach { item ->
                item {
                    EventCard(
                        time = span(item),
                        title = item.taskId?.let { tasks[it]?.title } ?: item.title,
                        extra = listOfNotNull(item.place, item.taskIds.size.takeIf { it > 0 }?.let { n -> pluralTasks(n) }).joinToString(" · ").ifEmpty { null },
                        hex = item.color,
                        onClick = { open(item.taskId?.let { Routes.task(it) } ?: Routes.item(item.key)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun pluralTasks(n: Int): String = LocalResources.current.getQuantityString(R.plurals.tasks_count, n, n)

@Composable
private fun TasksPage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    ListScreen {
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            snapshot.groups.all { it.ids.isEmpty() } -> note(R.string.no_tasks)
        }
        snapshot?.groups.orEmpty().filter { it.ids.isNotEmpty() }.forEach { group ->
            header { groupLabel(group.group) }
            group.ids.mapNotNull { tasks[it] }.forEach { task ->
                item { TaskButton(task) { open(Routes.task(task.id)) } }
            }
        }
    }
}

@Composable
private fun TimePage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val running = snapshot?.running
    val now = now()
    ListScreen(
        edge = {
            EdgeButton(onClick = { open(if (running != null) Routes.TIMER else Routes.START) }) {
                Icon(
                    painterResource(if (running != null) R.drawable.ic_w_timer else R.drawable.ic_w_play),
                    contentDescription = stringResource(if (running != null) R.string.timer else R.string.timer_start),
                )
            }
        },
    ) {
        if (snapshot == null || !snapshot.signedIn) note(R.string.open_phone)
        if (snapshot != null) {
            val worked = snapshot.workedMinutes * 60_000 + (running?.let { now - it.start } ?: 0)
            header { stringResource(R.string.worked_today, WatchView.hm(worked)) }
        }
        if (running != null) {
            item {
                Button(
                    onClick = { open(Routes.TIMER) },
                    modifier = fit(),
                    transformation = morph(),
                    icon = { Dot(running.color) },
                    secondaryLabel = { Text(WatchView.hm(now - running.start)) },
                    label = { Text(running.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        snapshot?.entries.orEmpty().forEach { entry ->
            item {
                EventCard(
                    time = "${clock(entry.start)} – ${clock(entry.end)}",
                    title = entry.title,
                    extra = entry.project,
                    hex = entry.color,
                    onClick = null,
                )
            }
        }
    }
}

/** One task: its project, deadline and plan; Voltooien asks first, Starten starts a timer on it. */
@Composable
fun TaskScreen(snapshot: WatchSnapshot?, id: String, phone: Phone) {
    val task = snapshot?.tasks?.firstOrNull { it.id == id }
    ListScreen(
        edge = task?.takeIf { it.canTime }?.let {
            {
                EdgeButton(onClick = { phone.start(snapshot, StartRequest(WatchStart.TASK, it.id, it.title)) }, enabled = !phone.busy) {
                    Icon(painterResource(R.drawable.ic_w_play), contentDescription = null)
                    Text(stringResource(R.string.start))
                }
            }
        },
    ) {
        if (task == null) {
            note(R.string.problem_gone)
            return@ListScreen
        }
        title(task.title)
        task.project?.let { line(it, maxLines = 1) }
        task.planStart?.let { start -> item { Text(planText(start, task.planEnd, task.planAllDay), modifier = textPadding(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        task.deadline?.let { deadline ->
            item {
                Text(
                    stringResource(R.string.deadline, dayLabel(deadline)),
                    modifier = textPadding(),
                    textAlign = TextAlign.Center,
                    color = if (task.late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        task.status?.let { line(it) { MaterialTheme.colorScheme.tertiary } }
        if (task.canComplete) {
            item {
                Button(
                    onClick = { phone.completing = task.id to task.title },
                    enabled = !phone.busy,
                    modifier = fit(),
                    transformation = morph(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(painterResource(R.drawable.ic_notify_task), contentDescription = null) },
                    label = { Text(stringResource(R.string.complete)) },
                )
            }
        }
    }
}

@Composable
private fun planText(start: Long, end: Long?, allDay: Boolean): String {
    val date = dayLabel(Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate().toString())
    return when {
        allDay -> date
        end != null -> "$date, ${clock(start)} – ${clock(end)}"
        else -> "$date, ${clock(start)}"
    }
}

/** An appointment or time slot: its time and place, and the tasks in it. */
@Composable
fun ItemScreen(snapshot: WatchSnapshot?, key: String, open: (String) -> Unit) {
    val item = snapshot?.days?.flatMap { it.items }?.firstOrNull { it.key == key }
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    ListScreen {
        if (item == null) {
            note(R.string.problem_gone)
            return@ListScreen
        }
        title(item.title)
        item { Text(span(item), modifier = textPadding(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item.place?.let { line(it) }
        item.taskIds.mapNotNull { tasks[it] }.forEach { task ->
            item { TaskButton(task) { open(Routes.task(task.id)) } }
        }
    }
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
                    Icon(painterResource(R.drawable.ic_w_stop), contentDescription = null)
                    Text(stringResource(R.string.timer_stop))
                }
            } else {
                EdgeButton(onClick = { open(Routes.START) }) {
                    Icon(painterResource(R.drawable.ic_w_play), contentDescription = null)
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
                    running.project?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text(WatchView.hm(now - running.start), style = MaterialTheme.typography.displayMedium)
                    Text(running.title, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            } else {
                Text(stringResource(R.string.no_timer), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 40.dp))
            }
        }
    }
}

/** Timer starten: today's and late tasks, then the last things timed. */
@Composable
fun StartScreen(snapshot: WatchSnapshot?, phone: Phone) {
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
                    icon = { Dot(start.color) },
                    secondaryLabel = start.project?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    label = { Text(start.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}
