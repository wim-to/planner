package to.wim.planner.wear.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Flag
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
import androidx.compose.material.icons.rounded.Close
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
import androidx.wear.compose.material3.LocalTextStyle
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.delay
import to.wim.planner.watch.DayPart
import to.wim.planner.watch.WatchEntry
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchRoutine
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTask
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchView
import to.wim.planner.watch.RoutineIcons

/** Now, ticking every second (or [everyMs]) while a screen shows it. */
@Composable
private fun now(everyMs: Long = 1_000): Long {
    val value by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(everyMs)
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
private fun span(item: WatchItem, day: LocalDate = dayOf(item.start)): String =
    if (item.allDay) stringResource(R.string.all_day) else when (WatchView.part(item, day, ZoneId.systemDefault())) {
        null -> range(item.start, item.end, item.noEnd)
        DayPart.FIRST -> stringResource(R.string.time_from, clock(item.start))
        DayPart.MIDDLE -> dayMonth(dayOf(item.start)) + " – " + dayMonth(DayPart.lastDay(item.start, item.end, ZoneId.systemDefault()))
        DayPart.LAST -> stringResource(R.string.time_until, clock(item.end))
    }

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/** "5 dec", as the phone's Format.dayMonth. */
@Composable
private fun dayMonth(date: LocalDate): String = WatchView.dayMonth(date, locale())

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

/** [color] for a thin mark (a ring, an icon) on the black watch: lightened, as the phone does in the dark. */
internal fun lightened(color: Color) = lerp(color, Color.White, 0.4f)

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

/** A task's mark: the phone's tick circle in its colour (half while in progress, checked when done). Ticking off stays on its page, after a question. */
@Composable
private fun TaskMark(task: WatchTask?, hex: String?) {
    TickMark(colorOf(hex), WatchView.taskTick(task?.statusGroup), Modifier.semantics { task?.status?.let { contentDescription = it } })
}

/**
 * The phone's tick circle (TickCircle) in a button's icon slot, so rows stay aligned: a ring in
 * [color], a pie at 35% for the progress, filled with a check when done, [inner] (a routine's icon)
 * in the ring while it isn't.
 */
@Composable
private fun TickMark(color: Color, tick: WatchView.Tick, modifier: Modifier = Modifier, inner: ImageVector? = null) {
    Box(modifier.size(ButtonDefaults.IconSize), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(ButtonDefaults.IconSize)) {
            val r = size.minDimension / 2f
            if (tick.done) {
                drawCircle(color, r)
            } else {
                // The phone's 2dp ring on a 26dp circle.
                val stroke = size.minDimension * 2f / 26f
                if (tick.progress > 0f) drawArc(color.copy(alpha = 0.35f), -90f, 360f * tick.progress, useCenter = true, topLeft = Offset.Zero, size = Size(size.width, size.height))
                drawCircle(lightened(color), r - stroke / 2f, style = Stroke(stroke))
            }
        }
        if (tick.done) {
            Icon(if (tick.skipped) Icons.Rounded.Close else Icons.Rounded.Check, contentDescription = null, tint = if ((color.luminance() + 0.05f).let { it * it } > 0.0525f) Color.Black else Color.White, modifier = Modifier.size(ButtonDefaults.IconSize * 18f / 26f))
        } else if (inner != null) {
            Icon(inner, contentDescription = null, tint = lightened(color), modifier = Modifier.size(ButtonDefaults.IconSize * 14f / 26f))
        }
    }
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

/**
 * The words of the button along the bottom edge, on one line. A small watch leaves out the icon: with
 * it the button broke its word in two. Where large text leaves no room for the word itself, the icon
 * stands alone ("Stopp…" said less).
 */
@Composable
internal fun EdgeLabel(text: String, icon: ImageVector? = null) {
    val style = LocalTextStyle.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val fits = remember(text, style, constraints.maxWidth) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth }
        // A row of its own: the edge button puts what is in it at the top, so the icon sat lower than the word.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null && (!fits || LocalConfiguration.current.screenWidthDp >= 210)) {
                Icon(icon, contentDescription = if (fits) null else text)
            }
            if (fits || icon == null) Text(text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Side room for plain text in a list, so lines near the top and bottom stay inside the round screen. */
@Composable
private fun textPadding(): Modifier = Modifier.fillMaxWidth().padding(horizontal = screenWidthFraction(0.12f))

/** A detail page's title: centred, with the extra side room a title right under the time needs. */
private fun TransformingLazyColumnScope.title(text: String) {
    item {
        Text(
            text,
            // Clear of the clock above it, also with large text.
            modifier = textPadding().padding(top = 8.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            // The one place on the watch to read a long title in full.
            maxLines = 6,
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
 * Text only as wide as its longest line. A text that breaks over two lines takes all the width it
 * may have, which left the icon before it far away at the edge.
 */
@Composable
private fun HugText(text: String, color: Color, maxLines: Int) {
    val style = MaterialTheme.typography.bodyMedium
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val max = constraints.maxWidth
        val lines = remember(text, style, max, maxLines) {
            measurer.measure(text, style, overflow = TextOverflow.Ellipsis, maxLines = maxLines, constraints = Constraints(maxWidth = max))
        }
        val widest = (0 until lines.lineCount).maxOfOrNull { lines.getLineRight(it) - lines.getLineLeft(it) } ?: 0f
        val width = with(LocalDensity.current) { (ceil(widest).toInt() + 1).coerceAtMost(max).toDp() }
        Text(text, modifier = Modifier.width(width), style = style, color = color, textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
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
            HugText(text(), color(), maxLines)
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
private fun TransformingLazyColumnItemScope.EventCard(item: WatchItem, day: LocalDate, extra: String?, onClick: () -> Unit) {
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
        // Two lines are lower than a card may be: in its middle, not against its top.
        Column(Modifier.heightIn(min = 40.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.slot) {
                    Icon(Icons.AutoMirrored.Outlined.ListAlt, contentDescription = stringResource(R.string.kind_slot), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(span(item, day), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(item.title.ifBlank { stringResource(R.string.no_title) }, style = MaterialTheme.typography.titleSmall, maxLines = if (WatchView.part(item, day, ZoneId.systemDefault()) != null) 1 else 2, overflow = TextOverflow.Ellipsis)
            extra?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Around the one line of a [SlimRow]: 32dp high at the normal font size, Material's compact button. */
private val SlimPadding = 8.dp

/**
 * Something for a whole day: one slim line with its name, half as high as an appointment (Wim,
 * 2026-12-30: "too tall"). A card is never lower than 64dp and a normal button never lower than 52dp,
 * whatever least height they are given, so this is a button with a height of its own, which grows with the
 * font size. [mark]: a task's or routine's tick circle; without one, an appointment in [color].
 */
@Composable
private fun TransformingLazyColumnItemScope.SlimRow(title: String, color: String?, mark: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val style = MaterialTheme.typography.titleSmall
    val height = with(LocalDensity.current) { style.lineHeight.toDp() } + SlimPadding * 2
    val accent = colorOf(color)
    Button(
        onClick = onClick,
        modifier = fit().height(height),
        transformation = morph(),
        border = if (mark == null) BorderStroke(1.dp, accent) else null,
        colors = if (mark != null) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(
            containerColor = lerp(MaterialTheme.colorScheme.surfaceContainer, accent, 0.38f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        // The text starts where a card's or a task's does.
        contentPadding = PaddingValues(horizontal = if (mark == null) 12.dp else 14.dp),
        icon = mark?.let { { it() } },
        label = { Text(title.ifBlank { stringResource(R.string.no_title) }, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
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
    item { ListHeader(fit(), transformation = morph()) { Text(text(), maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) } }
}

/** The name of a part of a list (a day, a deadline group, a section): in primary, [late] in the error colour, as on the phone. */
internal fun TransformingLazyColumnScope.sectionHeader(late: Boolean = false, text: @Composable () -> String) {
    item {
        ListHeader(fit(), transformation = morph()) {
            Text(text(), color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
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

/** Calendar, Tasks, Routines and Time as four pages, in the order of the phone's four places ([WatchView.PAGES]). */
@Composable
fun HomePager(snapshot: WatchSnapshot?, page: MutableIntState, notifications: NotificationsPrompt, open: (String) -> Unit) {
    val pager = rememberPagerState(initialPage = page.intValue) { WatchView.PAGES.size }
    LaunchedEffect(page.intValue) { pager.scrollToPage(page.intValue) }
    LaunchedEffect(pager.currentPage) { page.intValue = pager.currentPage }
    HorizontalPagerScaffold(pagerState = pager) {
        HorizontalPager(state = pager) { index ->
            when (WatchView.PAGES.getOrNull(index)) {
                MainActivity.SCREEN_TASKS -> TasksPage(snapshot, open)
                MainActivity.SCREEN_ROUTINES -> RoutinesPage(snapshot, open)
                MainActivity.SCREEN_TIME -> TimePage(snapshot, open)
                else -> CalendarPage(snapshot, notifications, open)
            }
        }
    }
}

/** Where an appointment is: its place, or "Videogesprek" for a call, as the phone's widgets. */
@Composable
private fun where(item: WatchItem): String? = item.place ?: if (item.call) stringResource(R.string.video_call) else null

@Composable
private fun CalendarPage(snapshot: WatchSnapshot?, notifications: NotificationsPrompt, open: (String) -> Unit) {
    val tasks = snapshot?.tasks.orEmpty().associateBy { it.id }
    val off = notifications.off.value
    val now = now(everyMs = 60_000)
    val today = dayOf(now)
    val days = remember(snapshot, now) { WatchView.days(snapshot, ZoneId.systemDefault(), now) }
    ListScreen(
        edge = newButton(snapshot?.calendars.orEmpty().isNotEmpty(), R.string.new_event) { open(Routes.NEW_EVENT) },
        centered = days.isEmpty(),
    ) {
        // Without notifications the phone's reminders can't open here: a tap allows them.
        if (off) {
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
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            days.isEmpty() -> note(R.string.nothing_planned)
        }
        days.forEach { (day, items) ->
            sectionHeader { dayHeader(day.toString()) }
            items.forEach { item ->
                val task = item.taskId?.let { tasks[it] }
                item {
                    if (item.routine != null) {
                        // A planned routine is the routine's row with its time, never an appointment's card (Wim, 2026-12-17).
                        val tick = WatchView.momentTick(item.routineState)
                        val show = { open(Routes.routine(item.routine)) }
                        if (item.allDay) SlimRow(item.title, item.color, { RoutineMark(item.color, item.routineIcon, tick) }, show)
                        else RoutineButton(item.title, item.color, item.routineIcon, tick, span(item), onClick = show)
                    } else if (task != null) {
                        // A planned task is a task row, never an appointment's card (docs/ui-rules.md).
                        // Planned on a day that has passed and still open: on today, with that day in red (as on the phone).
                        val since = WatchView.overdueSince(item, task, ZoneId.systemDefault(), today)
                        if (item.allDay && since == null) SlimRow(task.title, null, { TaskMark(task, task.color ?: item.color) }) { open(Routes.task(task.id)) }
                        else TaskButton(
                            task.copy(color = task.color ?: item.color),
                            secondary = since?.let { dayMedium(it) } ?: span(item, day),
                            secondaryColor = if (since != null) MaterialTheme.colorScheme.error else null,
                        ) { open(Routes.task(task.id)) }
                    } else if (item.allDay) {
                        SlimRow(item.title, item.color) { open(Routes.item(item.key)) }
                    } else {
                        EventCard(
                            item,
                            day,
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

@Composable
private fun pluralTasks(n: Int): String = LocalResources.current.getQuantityString(R.plurals.tasks_count, n, n)

@Composable
private fun TasksPage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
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
            sectionHeader(late = group.group == "Late") { groupLabel(group.group) }
            group.ids.mapNotNull { tasks[it] }.forEach { task ->
                item { TaskButton(task) { open(Routes.task(task.id)) } }
            }
        }
        filterButton(snapshot, open)
    }
}

/** A section of the Routines page ([to.wim.planner.watch.WatchRoutine.group]) as the phone's Routines tab names it. */
@Composable
private fun routineSection(group: String): String = stringResource(
    when (group) {
        WatchRoutine.DAY -> R.string.routine_per_day
        WatchRoutine.WEEK -> R.string.routine_this_week
        WatchRoutine.MONTH -> R.string.routine_this_month
        else -> R.string.group_today
    },
)

/**
 * Today's routines and the counted ones (docs/planner-spec.md, "Routines") under the Routines
 * tab's headings, as Taken's groups (Wim, 2026-12-17): a tap opens the routine, as a tap on a task
 * opens the task; Gedaan or +1 is there. Filter at the foot, as on Kalender and Taken.
 */
@Composable
private fun RoutinesPage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val list = snapshot?.routines
    ListScreen(centered = list.isNullOrEmpty()) {
        when {
            snapshot == null || !snapshot.signedIn -> note(R.string.open_phone)
            list == null -> note(R.string.routines_off)
            list.isEmpty() -> note(R.string.routines_none_today)
        }
        WatchView.routineSections(list.orEmpty()).forEach { (group, rows) ->
            if (group != null) sectionHeader { routineSection(group) }
            rows.forEach { r ->
                item {
                    RoutineButton(
                        name = r.name,
                        color = r.color,
                        icon = r.icon,
                        tick = WatchView.routineTick(r),
                        secondary = (r.line ?: r.detail).takeIf { it.isNotEmpty() },
                        secondaryColor = if (r.late) MaterialTheme.colorScheme.error else null,
                    ) { open(Routes.routine(r.key)) }
                }
            }
        }
        if (list != null) filterButton(snapshot, open)
    }
}

/** A routine's mark: its tick circle in its colour with its icon inside. */
@Composable
private fun RoutineMark(color: String?, icon: String?, tick: WatchView.Tick) =
    TickMark(if (color != null) colorOf(color) else LocalContentColor.current, tick, inner = RoutineIcons.of(icon))

/**
 * A routine as a task row (TaskButton): the phone's tick circle in the routine's colour with its
 * icon inside, the name, and under it [secondary] (what is left today, or its planned time).
 */
@Composable
private fun TransformingLazyColumnItemScope.RoutineButton(name: String, color: String?, icon: String?, tick: WatchView.Tick, secondary: String?, secondaryColor: Color? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = { RoutineMark(color, icon, tick) },
        secondaryLabel = secondary?.let { { Text(it, color = secondaryColor ?: Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(name.ifBlank { stringResource(R.string.no_title) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun hourShort() = stringResource(R.string.hour_short)

@Composable
private fun TimePage(snapshot: WatchSnapshot?, open: (String) -> Unit) {
    val running = snapshot?.running
    val now = now()
    // The phone's last news can be from yesterday when it is out of reach: that is not today's time.
    val today = snapshot != null && WatchView.fromToday(snapshot, ZoneId.systemDefault(), now)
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
        if (snapshot == null || !snapshot.signedIn) note(R.string.open_phone)
        if (snapshot != null) {
            val midnight = dayOf(now).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val worked = (if (today) snapshot.workedMinutes else 0) + (running?.let { WatchView.runningMinutes(it.start, midnight, now) } ?: 0)
            item {
                // One heading: today's time and the week's right under it.
                ListHeader(fit(), transformation = morph()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.worked_today, WatchView.duration(worked, hourShort())), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        snapshot.weekMinutes?.let { week ->
                            Text(
                                stringResource(R.string.worked_week, WatchView.duration(week + (running?.let { WatchView.runningMinutes(it.start, snapshot.weekFrom ?: 0, now) } ?: 0), hourShort())),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                // Large text on a small watch: on a second line rather than without the time.
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        if (running != null) {
            item {
                Button(
                    onClick = { open(Routes.TIMER) },
                    modifier = fit(),
                    transformation = morph(),
                    // The phone's running timer bar: primaryContainer, the project's dot, the time so far.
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
        }
        snapshot?.entries.orEmpty().takeIf { today }.orEmpty().forEach { entry ->
            item { EntryCard(entry) }
        }
    }
}

/**
 * A logged entry as on the phone's Tijd: the title, its times and length, and the project's dot
 * and name. Only shown: changing it is done on the phone.
 */
@Composable
private fun TransformingLazyColumnItemScope.EntryCard(entry: WatchEntry) {
    Card(
        onClick = {},
        enabled = false,
        modifier = fit(),
        transformation = morph(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(entry.title.ifBlank { stringResource(R.string.no_title) }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            range(entry.start, entry.end) + " · " + WatchView.duration((entry.end - entry.start).coerceAtLeast(0) / 60_000, hourShort()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        entry.project?.let { project ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(entry.color, size = 8)
                Spacer(Modifier.width(6.dp))
                Text(project, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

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
            // Planned on a day it is not one of today's: its name and that moment, ticked off on the phone.
            val planned = WatchView.plannedRoutine(snapshot, key)
            if (planned == null) {
                note(R.string.problem_gone)
            } else {
                title(planned.title)
                detail(RoutineIcons.of(planned.routineIcon), { null }, { WatchView.daysAndTimes(planned, ZoneId.systemDefault(), LocalTimeFormat.current, locale()) })
            }
            return@ListScreen
        }
        title(r.name)
        if (r.detail.isNotEmpty()) detail(RoutineIcons.of(r.icon), { null }, { r.detail }, maxLines = 3)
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
                    EdgeLabel(stringResource(R.string.start), Icons.Rounded.PlayArrow)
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
            detail(statusIcon(WatchView.mark(task.statusGroup)), { stringResource(R.string.field_status) }, { status }, iconTint = { lightened(colorOf(task.color)) })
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
                    EdgeLabel(stringResource(R.string.start), Icons.Rounded.PlayArrow)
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
            detail(Icons.AutoMirrored.Outlined.ListAlt, { null }, { stringResource(R.string.kind_slot) })
        }
        detail(Icons.Outlined.Schedule, { null }, {
            WatchView.daysAndTimes(item, ZoneId.systemDefault(), LocalTimeFormat.current, locale())
        })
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
                // In a slot: its own time there before its project (Wim, 2026-12-19).
                val slotItem = item
                item {
                    val own = WatchView.slotOwnTime(slotItem, task, ZoneId.systemDefault(), LocalTimeFormat.current)
                    TaskButton(task, secondary = listOfNotNull(own, task.project).joinToString(" · ").ifEmpty { null }) { open(Routes.task(task.id)) }
                }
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
    ScreenScaffold {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (running != null) {
                WatchView.progress(running.start, running.plannedMs, now)?.let { progress ->
                    // Open at the bottom, where the button is: a full ring ran on behind it.
                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize(), startAngle = 135f, endAngle = 45f)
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
            // In the box itself: the scaffold's own place for it follows a list's scrolling, and here,
            // where nothing scrolls, it gave the button no height.
            val bottom = Modifier.align(Alignment.BottomCenter)
            if (running != null) {
                EdgeButton(onClick = { phone.stop(running.entryId) }, modifier = bottom, enabled = !phone.busy) {
                    EdgeLabel(stringResource(R.string.timer_stop), Icons.Rounded.Stop)
                }
            } else {
                EdgeButton(onClick = { open(Routes.START) }, modifier = bottom) {
                    EdgeLabel(stringResource(R.string.start), Icons.Rounded.PlayArrow)
                }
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
        if (starts.isEmpty()) note(if (snapshot == null || !snapshot.signedIn) R.string.open_phone else R.string.nothing_to_start)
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
