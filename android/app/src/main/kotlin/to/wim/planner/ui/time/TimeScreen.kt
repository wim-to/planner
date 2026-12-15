package to.wim.planner.ui.time

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Facets
import to.wim.planner.data.model.GoalRow
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.Stats
import to.wim.planner.data.model.TimeBucket
import to.wim.planner.data.model.TimeColumn
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimeGrouping
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.data.model.WeekGoal
import to.wim.planner.data.model.WeekGoals
import to.wim.planner.ui.FilterButton
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.LoadFailed
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.ScrollAwayHeader
import to.wim.planner.ui.components.StatsCompare
import to.wim.planner.ui.components.StatsParts
import to.wim.planner.ui.components.StatsSide
import to.wim.planner.ui.components.StatsStrip
import to.wim.planner.ui.components.TileItem
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.statsPeriodDays
import to.wim.planner.ui.components.statsPeriodText
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.dialogs.DeleteEntryConfirm
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.dragSource
import to.wim.planner.ui.tasks.TabTop
import to.wim.planner.ui.tasks.periodLabel
import to.wim.planner.ui.theme.AppShapes
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.viewmodel.PanelFilter
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.ViewState

/**
 * The Tijd tab (as the PC's Tijd tab): a period (this week, this month or two chosen days, this
 * device only), its grand total and a block per project with time tracking, each with its total
 * and its entries, newest first (a running one first). [view] carries Tijd's own project filter
 * and the period. "Lopende timers" shows on top when more than one runs (stop, continue here).
 */
@Composable
fun TimeBoard(
    model: CalendarModel,
    vm: PlannerViewModel,
    view: ViewState,
    onOpenEntry: (TimeEntry) -> Unit,
    onSetup: () -> Unit,
    onFilter: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The list's scroll position (the tab's "+" shrinks while it is scrolled down). */
    listState: LazyListState = rememberLazyListState(),
) {
    val res = LocalResources.current
    val board by vm.timeBoard.collectAsState()
    val settings = model.settings
    val time = rememberTimeData(model, vm, view)
    val from = time.from
    val to = time.to
    val pool = time.pool
    // The list: also Niet gefactureerd / Alle (this device).
    val merged = remember(pool, view.timeInvoiced) { TimeTracking.withoutInvoiced(pool, view.timeInvoiced) }
    val result = if (view.timeGroup == TimeGrouping.DATE) {
        TimePeriods.dateColumns(merged, settings.projects, view.timeHidden, from, to, model.now, model.zone, settings.weekStart)
    } else {
        TimePeriods.columns(merged, settings.projects, view.timeHidden, from, to, model.now)
    }
    val hour = stringResource(R.string.hour_short)
    var confirmDelete by rememberKept { mutableStateOf<TimeEntry?>(null) }
    // No project keeps time yet: say what to do and where, instead of an empty period.
    if (settings.projects.none(TimePeriods::tracks)) {
        Column(modifier.verticalScroll(rememberScrollState())) {
            EmptyState(Icons.Outlined.Timer, stringResource(R.string.time_not_set_up_title), body = stringResource(R.string.time_not_set_up)) {
                Button(onClick = onSetup, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.time_open_settings)) }
            }
        }
        return
    }
    val listColor = MaterialTheme.colorScheme.surface
    // Every entry hidden by a filter: say so, with Filter wissen, as Taken, Routines and the PC (audit A-4).
    val filteredAway = PanelFilter.timeFilteredAway(
        result.columns.any { it.entries.isNotEmpty() }, board.loading, view.timeHidden, view.timeFilter, view.timeInvoiced, settings.projects.map { it.id },
    )
    // The period, the summary and the list's row on top, sliding away with the list as on Taken and Routines.
    ScrollAwayHeader(
        header = {
            // The same top on every list (Wim, 2026-12-15): the period with the filter at its end, then the summary.
            TabTop(
                view.timePeriod.kind,
                { vm.setTimePeriod(TimePeriod(it)) },
                strip = {
                    if (settings.showStats) TimeOverview(model, vm, view, pool, hour)
                    // Only with several goals: one project's own line already says it.
                    val total = time.goals.total
                    if (total != null && time.goals.rows.size > 1 && total.left > 0) {
                        Text(
                            goalText(WeekGoal.row(total.left, 0, total.toPlan?.let { total.left - it }, total.past), hour),
                            Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                filter = { FilterButton(true, view, settings, onFilter) },
            )
        },
        modifier = modifier,
    ) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
            val errors = board.errors.values.toList()
            if (errors.isNotEmpty()) {
                item(key = "errors") {
                    LoadFailed(errors.map { Format.loadError(res, it) }.distinct().joinToString("\n"), onRetry = { vm.loadTimeBoard(force = true) }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
            val running = TimeTracking.runningTimers(model.data.entries)
            if (running.size > 1) {
                item(key = "running") { RunningTimers(model, vm, running, onDelete = { confirmDelete = it }) }
            }
            if (filteredAway) {
                item(key = "filtered") {
                    EmptyState(Icons.Outlined.FilterList, stringResource(R.string.time_filtered)) {
                        OutlinedButton(onClick = { vm.setTimeHidden(emptySet()); vm.setTimeFilter(emptyMap()); vm.setTimeInvoiced(true) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.filter_clear)) }
                    }
                }
            } else {
                result.columns.forEach { c -> timeBlock(c, model, vm, board.loading, hour, collapsed = c.key in view.timeCollapsed, listColor, onOpenEntry, onDelete = { confirmDelete = it }, goal = c.project?.takeIf { c.bucket == null }?.let { time.goals.rows[it.id] }) }
            }
        }
    }
    confirmDelete?.let { e ->
        if (e.readOnly) {
            ConfirmDialog(
                stringResource(R.string.toggl_delete_title),
                stringResource(R.string.toggl_delete_text),
                stringResource(R.string.action_delete),
                onConfirm = { confirmDelete = null; vm.deleteTogglEntry(e) {} },
                onDismiss = { confirmDelete = null },
                destructive = true,
            )
        } else {
            DeleteEntryConfirm(e, onConfirm = { confirmDelete = null; vm.deleteEntry(e) {} }, onDismiss = { confirmDelete = null })
        }
    }
}

/** Rows of one block as tiles: large outer corners, a 2dp gap between the rows. */
@Composable
private fun Tiles(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(AppShapes.Tiles), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

/**
 * A block of Tijd: a project (colour dot, name) or a stretch of days (by date) as the shared sticky
 * heading with its total, then its entries of the period, one list item each (as Taken and Routines;
 * audit S-2, S-3). A tap on the heading folds it shut or open (this device, #170).
 */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.timeBlock(
    c: TimeColumn,
    model: CalendarModel,
    vm: PlannerViewModel,
    loading: Boolean,
    hour: String,
    collapsed: Boolean,
    color: androidx.compose.ui.graphics.Color,
    onOpenEntry: (TimeEntry) -> Unit,
    onDelete: (TimeEntry) -> Unit,
    /** The project's weekly goal in a week period: its total reads "6 u 30 / 20 u 00", with the bar and what is left under it. */
    goal: GoalRow? = null,
) {
    stickyHeader(key = "h:" + c.key, contentType = "heading") {
        val name = c.bucket?.let { stringResource(bucketLabel(it)) } ?: c.project?.name ?: stringResource(R.string.time_no_project)
        val total = Format.duration(c.minutes, hour)
        Column {
            GroupHeading(
                name,
                color,
                dot = if (c.bucket == null) hexColor(c.project?.color) else null,
                folded = collapsed,
                onFold = { vm.setTimeCollapsed(c.key, it) },
                end = {
                    Text(
                        if (goal != null) stringResource(R.string.goal_of, total, Format.duration(goal.goal, hour)) else total,
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    )
                },
            )
            if (goal != null) {
                Surface(color = color, modifier = Modifier.fillMaxWidth()) {
                    GoalLine(goal, hexColor(c.project?.color), hour, Modifier.padding(start = 32.dp, end = 32.dp, bottom = 8.dp))
                }
            }
        }
    }
    if (collapsed) return
    if (c.entries.isEmpty()) {
        item(key = "none:" + c.key, contentType = "none") {
            TileItem(0, 1) {
                Text(
                    stringResource(if (loading) R.string.loading else R.string.period_none),
                    Modifier.fillMaxWidth().padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    itemsIndexed(c.entries, key = { _, e -> c.key + ":" + e.id }, contentType = { _, _ -> "entry" }) { i, e ->
        TileItem(i, c.entries.size) { EntryCard(e, model, vm, hour, onOpenEntry, onDelete, showProject = c.bucket != null) }
    }
}

/** One entry: title, where it is kept, date and times ("nu" while running), duration and its actions. */
@Composable
private fun EntryCard(e: TimeEntry, model: CalendarModel, vm: PlannerViewModel, hour: String, onOpenEntry: (TimeEntry) -> Unit, onDelete: (TimeEntry) -> Unit, showProject: Boolean = false) {
    val context = LocalContext.current
    val title = e.description.ifBlank { stringResource(R.string.no_title) }
    val end = e.end ?: if (e.running) model.now else null
    val minutes = end?.let { ((it - e.start).coerceAtLeast(0)) / Dates.MINUTE } ?: 0
    val times = Format.time(e.start) + "–" + (if (e.running) stringResource(R.string.time_now) else e.end?.let(Format::time).orEmpty())
    val project = model.settings.project(e.projectId)
    Row(Modifier.fillMaxWidth().tile(MaterialTheme.colorScheme.surfaceContainer).heightIn(min = 64.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 64.dp).clickable(onClickLabel = stringResource(R.string.action_edit)) { onOpenEntry(e) }.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // With large text the three buttons leave the title too little room: the length joins the line under it.
            val large = LocalDensity.current.fontScale > LARGE_TEXT
            val length = Format.duration(minutes, hour)
            // By date a block mixes projects: each entry shows its project's colour (#170).
            if (showProject) {
                ColorDot(hexColor(project?.color), size = 12)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlaceIcon(if (e.readOnly) Place.TOGGL else Place.NOTION, Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        Format.dayMedium(Dates.dayOf(e.start, model.zone)) + " " + times + if (large) " · $length" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (large) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!large) {
                Spacer(Modifier.width(8.dp))
                Text(length, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
            }
        }
        if (model.settings.showNotionLink) {
            val url = if (e.readOnly) Toggl.TIMER_URL else e.url
            if (url != null) {
                IconButton(onClick = { context.openWeb(url) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(if (e.readOnly) R.string.toggl_edit else R.string.open_in_notion))
                }
            }
        }
        if (model.settings.showArchiveAction) {
            IconButton(onClick = { onDelete(e) }) {
                Icon(Icons.Outlined.Delete, stringResource(if (e.running && !e.readOnly) R.string.timer_discard else R.string.action_delete))
            }
        }
        if (e.running) {
            IconTooltip(stringResource(R.string.timer_stop_this, title)) { IconButton(onClick = { if (e.readOnly) vm.stopTogglTimer(e) else vm.stopTimer(e) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.timer_stop_this, title)) } }
        } else if (!e.readOnly) {
            IconTooltip(stringResource(R.string.timer_restart)) { IconButton(onClick = { vm.restartEntry(e) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.timer_restart)) } }
        } else if (project?.toggl != null) {
            // A Toggl entry starts again in Toggl, on the same Toggl project.
            IconTooltip(stringResource(R.string.timer_restart)) { IconButton(onClick = { vm.startTogglTimer(e.projectId, e.description, from = e) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.timer_restart)) } }
        }
    }
}

/** The heading of a block of Tijd by date. */
private fun bucketLabel(b: TimeBucket): Int = when (b) {
    TimeBucket.TODAY -> R.string.time_bucket_today
    TimeBucket.YESTERDAY -> R.string.time_bucket_yesterday
    TimeBucket.EARLIER_THIS_WEEK -> R.string.time_bucket_earlier_this_week
    TimeBucket.LAST_WEEK -> R.string.time_bucket_last_week
    TimeBucket.EARLIER_THIS_MONTH -> R.string.time_bucket_earlier_this_month
    TimeBucket.LAST_MONTH -> R.string.time_bucket_last_month
    TimeBucket.EARLIER -> R.string.time_bucket_earlier
}

/** Text scaled up more than this (Android's font size setting) counts as large: rows give the title more room. */
private const val LARGE_TEXT = 1.3f

/** "Lopende timers": every running entry when more than one runs, as Time Tracker; a tap continues it here. */
@Composable
private fun RunningTimers(model: CalendarModel, vm: PlannerViewModel, running: List<TimeEntry>, onDelete: (TimeEntry) -> Unit) {
    val here = model.data.running?.id
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.time_running_list),
            Modifier.padding(horizontal = 32.dp, vertical = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Tiles {
            running.forEach { e ->
                val project = model.settings.project(e.projectId)
                val title = e.description.ifBlank { project?.name.orEmpty() }
                val subtitle = listOfNotNull(project?.name, Format.dayMedium(Dates.dayOf(e.start, model.zone)) + " " + Format.time(e.start), if (e.id == here) stringResource(R.string.timer_this_device) else null).joinToString(" · ")
                Row(Modifier.fillMaxWidth().tile(MaterialTheme.colorScheme.surfaceContainer).heightIn(min = 64.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 64.dp).clickable(onClickLabel = stringResource(R.string.timer_continue_here)) { vm.continueHere(e) }.padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ColorDot(hexColor(project?.color), size = 12)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (model.settings.showArchiveAction) {
                        IconTooltip(stringResource(R.string.timer_discard)) { IconButton(onClick = { onDelete(e) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.timer_discard)) } }
                    }
                    IconTooltip(stringResource(R.string.timer_stop_this, title)) { IconButton(onClick = { vm.stopTimer(e) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.timer_stop_this, title)) } }
                }
            }
        }
    }
}

/**
 * The summary on top of Tijd (docs/planner-spec.md, "Overzicht bovenaan"; Wim, 2026-12-14): the time
 * of the list under it in the filter's period, invoiced or not (Wim, 2026-12-15: Niet gefactureerd
 * only narrows the list, [Stats.timeStripEntries]), compared with the same stretch before, invoiced
 * against not yet (with invoicing) and a bar per project; a project's tap shows only that project.
 * Windows: TimeStats.
 */
@Composable
private fun TimeOverview(model: CalendarModel, vm: PlannerViewModel, view: ViewState, entries: List<TimeEntry>, hour: String) {
    val settings = model.settings
    val period = view.timePeriod
    val now = model.now
    val s = remember(entries, view.timeHidden, settings.projects, period, now, settings.weekStart) {
        val at = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), model.zone)
        Stats.time(Stats.timeStripEntries(entries, view.timeHidden), settings.projects, Stats.window(period, at, settings.weekStart), now, model.zone)
    }
    val dur = { m: Long -> Format.duration(m, hour) }
    val ids = settings.projects.map { it.id }
    val shown = ids.filter { it !in view.timeHidden }
    val noProject = stringResource(R.string.time_no_project)
    val today = Dates.dayOf(now, model.zone)
    StatsStrip(
        statsPeriodText(stringResource(periodLabel(period.kind)), statsPeriodDays(period, today, settings.weekStart)),
        dur(s.value),
        null,
        compare = { StatsCompare(s.value, s.prev, period.kind, dur) },
        side = if (TimeTracking.invoicingUsed(settings.projects) && s.value > 0) {
            { StatsSide(stringResource(R.string.stats_invoiced, dur(s.invoiced), dur(s.value - s.invoiced)), icon = Icons.AutoMirrored.Outlined.ReceiptLong) }
        } else {
            null
        },
        // The same margins as the summary on Taken and Routines (audit A-9).
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        StatsParts(
            s.parts,
            { dur(it.value) },
            nameOf = { k -> settings.projects.firstOrNull { it.id == k }?.name ?: noProject },
            colorOf = { k -> settings.projects.firstOrNull { it.id == k }?.color?.let { hexColor(it) } },
            picked = shown.singleOrNull(),
        ) { k -> if (k.isNotEmpty()) vm.setTimeHidden(Stats.pickOne(ids, view.timeHidden, k).toSet()) }
    }
}

/** What Tijd shows of its period, for the full list and the short one beside the calendar. */
internal class TimeData(
    val from: Long,
    val to: Long,
    /** The period's entries that pass Tijd's property filter (not yet Niet gefactureerd). */
    val pool: List<TimeEntry>,
    /** Tracked minutes per project in the period, whatever the filters say: a goal counts all of it. */
    val minutes: Map<String, Long>,
    val goals: WeekGoals,
)

/**
 * Tijd's period loaded and read once for both lists (Windows: useTimeData): the entries, the
 * minutes per project and the weekly goals ([WeekGoal]) of a week period.
 */
@Composable
internal fun rememberTimeData(model: CalendarModel, vm: PlannerViewModel, view: ViewState): TimeData {
    val board by vm.timeBoard.collectAsState()
    val settings = model.settings
    // A start, stop, edit or delete reloads "Recent": the period follows (as on the PC).
    LaunchedEffect(model.data.recent, view.timePeriod, settings.projects, settings.weekStart) { vm.loadTimeBoard() }
    val (firstDay, endDay) = TimePeriods.range(view.timePeriod, Dates.dayOf(model.now, model.zone), settings.weekStart)
    val from = Dates.startOfDay(firstDay, model.zone)
    val to = Dates.startOfDay(endDay, model.zone)
    // What this device just changed (the calendar's entries, Toggl's list) wins over the period's copy.
    val all = remember(board.entries, model.data.entries, model.state.toggl, from, to) {
        val byId = LinkedHashMap<String, TimeEntry>()
        board.entries.forEach { byId[it.id] = it }
        (model.data.entries + model.state.toggl).forEach { e -> if (e.id in byId || e.running || e.start in from until to) byId[e.id] = e }
        byId.values.toList()
    }
    val linked = remember(model.data.tasks, board.linked) { Facets.linkedMap(model.data.tasks, board.linked) }
    // Tijd's property filter (this device): the summary follows it, not Niet gefactureerd (Wim, 2026-12-15).
    val pool = remember(all, view.timeFilter, settings, linked) {
        all.filter { e -> Facets.passes(e, view.timeFilter) { Facets.entryFacets(it, settings::extraType, linked) } }
    }
    val minutes = remember(all, settings.projects, from, to, model.now) {
        TimePeriods.columns(all, settings.projects, emptySet(), from, to, model.now).columns.mapNotNull { c -> c.project?.let { it.id to c.minutes } }.toMap()
    }
    val goals = remember(minutes, settings, model.data.events, view.timePeriod, from, to, model.now, model.data.rangeFrom, model.data.rangeTo) {
        WeekGoal.week(settings, minutes, model.data.events, view.timePeriod, from, to, model.now, model.data.rangeFrom, model.data.rangeTo)
    }
    return TimeData(from, to, pool, minutes, goals)
}

/** A goal in words: "13 u 30 te presteren · 4 u 30 in te plannen", "… · alles ingepland" or "Doel gehaald · 30 min extra". */
@Composable
internal fun goalText(row: GoalRow, hour: String): String {
    if (row.state == GoalRow.State.DONE) {
        return listOfNotNull(stringResource(R.string.goal_done), if (row.extra >= 1) stringResource(R.string.goal_extra, Format.duration(row.extra, hour)) else null).joinToString(" · ")
    }
    val left = stringResource(R.string.goal_left, Format.duration(row.left, hour))
    val toPlan = row.toPlan
    if (row.past || toPlan == null) return left
    return left + " · " + if (row.state == GoalRow.State.PLANNED) stringResource(R.string.goal_all_planned) else stringResource(R.string.goal_to_plan, Format.duration(toPlan, hour))
}

/** The goal's bar: tracked (solid), planned in time slots (striped), the rest still to plan. */
@Composable
internal fun GoalBar(row: GoalRow, color: Color, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(track)) {
        val h = size.height
        val done = size.width * row.barDone.coerceIn(0f, 1f)
        val planned = (size.width * row.barPlanned.coerceIn(0f, 1f)).coerceAtMost(size.width - done)
        if (done > 0f) drawRect(color, size = Size(done, h))
        if (planned > 0f) {
            drawRect(color.copy(alpha = 0.3f), topLeft = Offset(done, 0f), size = Size(planned, h))
            clipRect(done, 0f, done + planned, h) {
                val step = 5.dp.toPx()
                var x = done - h
                while (x < done + planned) {
                    drawLine(color, Offset(x, h), Offset(x + h, 0f), strokeWidth = 1.5.dp.toPx())
                    x += step
                }
            }
        }
    }
}

/** A goal's bar with what is left under it. */
@Composable
internal fun GoalLine(row: GoalRow, color: Color, hour: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GoalBar(row, color)
        Text(goalText(row, hour), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Tijd under (phone) or beside (tablet) the calendar: a card per project that tracks time, has a
 * time slot calendar or a weekly goal, with its time in Tijd's period and its goal. The card is
 * as a task's and a routine's there: drag handle, the row itself, the plan button. Dragged onto an
 * hour it becomes a time slot of that project; the plan button opens Nieuw tijdslot with the
 * project filled in; a tap opens Tijd in full. Most still to plan first. Windows: TimePlanList.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimePlanList(
    model: CalendarModel,
    vm: PlannerViewModel,
    view: ViewState,
    drag: DragController,
    onOpen: () -> Unit,
    onPlan: (Project) -> Unit,
    onSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val board by vm.timeBoard.collectAsState()
    val time = rememberTimeData(model, vm, view)
    val hour = stringResource(R.string.hour_short)
    val rows = remember(model.settings.projects, view.timeHidden, time.goals, time.minutes) {
        model.settings.projects
            .filter { p -> p.id !in view.timeHidden && (TimePeriods.tracks(p) || p.slotCal != null || time.goals.rows[p.id] != null) }
            // Most still to plan first, then the projects in their own order.
            .sortedByDescending { time.goals.rows[it.id]?.toPlan ?: 0 }
    }
    if (rows.isEmpty()) {
        Column(modifier.verticalScroll(rememberScrollState())) {
            EmptyState(Icons.Outlined.Timer, stringResource(R.string.time_not_set_up_title), body = stringResource(if (board.loading) R.string.loading else R.string.time_plan_none)) {
                Button(onClick = onSetup, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.time_open_settings)) }
            }
        }
        return
    }
    val headingColor = MaterialTheme.colorScheme.surfaceContainerLow
    val period = stringResource(periodLabel(view.timePeriod.kind))
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 4.dp)) {
        stickyHeader(key = "period", contentType = "title") { GroupHeading(period, headingColor) }
        itemsIndexed(rows, key = { _, p -> p.id }, contentType = { _, _ -> "project" }) { i, p ->
            ProjectRow(p, time.goals.rows[p.id], time.minutes[p.id] ?: 0, hour, drag, to.wim.planner.ui.theme.tileShape(i, rows.size), onOpen, onPlan)
        }
    }
}

/** One project in the list beside the calendar, as a task's and a routine's row there. */
@Composable
private fun ProjectRow(p: Project, goal: GoalRow?, minutes: Long, hour: String, drag: DragController, shape: androidx.compose.ui.graphics.Shape, onOpen: () -> Unit, onPlan: (Project) -> Unit) {
    val color = hexColor(p.color)
    val tracked = Format.duration(minutes, hour)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(min = 64.dp)
            .clickable(onClickLabel = stringResource(R.string.side_wide)) { onOpen() }
            // A long press let go without moving makes nothing (no slot behind the list).
            .dragSource(drag, onHold = {}) { DragItem.ProjectItem(p, WeekGoal.dragSlotMinutes(goal)) }
            .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.DragIndicator, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { ColorDot(color, size = 12) }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (goal != null) stringResource(R.string.goal_of, tracked, Format.duration(goal.goal, hour)) else tracked,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (goal != null) GoalLine(goal, color, hour)
        }
        IconTooltip(stringResource(R.string.plan_for, p.name)) { IconButton(onClick = { onPlan(p) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.EditCalendar, contentDescription = stringResource(R.string.plan_for, p.name)) } }
    }
}
