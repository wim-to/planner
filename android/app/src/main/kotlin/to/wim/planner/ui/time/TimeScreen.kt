package to.wim.planner.ui.time

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import to.wim.planner.ui.components.LoadFailed
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.theme.EmptyState
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import to.wim.planner.data.model.TimeBucket
import to.wim.planner.data.model.TimeColumn
import to.wim.planner.data.model.TimeGrouping
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.data.model.TimeTracking
import to.wim.planner.data.model.Toggl
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.tasks.periodLabel
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.theme.AppShapes
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.ColumnScope
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.PlaceIcon
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.StatsCompare
import to.wim.planner.ui.components.StatsParts
import to.wim.planner.ui.components.StatsSide
import to.wim.planner.ui.components.StatsStrip
import to.wim.planner.ui.components.statsPeriodName
import to.wim.planner.data.model.Stats
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import to.wim.planner.ui.dialogs.DeleteEntryConfirm
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.ViewState

/**
 * The Tijd tab (as the PC's Tijd tab): a period (this week, this month or two chosen days, this
 * device only), its grand total and a block per project with time tracking, each with its total
 * and its entries, newest first (a running one first). [view] carries Tijd's own project filter
 * and the period. "Lopende timers" shows on top when more than one runs (stop, continue here).
 */
@Composable
fun TimeBoard(model: CalendarModel, vm: PlannerViewModel, view: ViewState, onOpenEntry: (TimeEntry) -> Unit, onSetup: () -> Unit, modifier: Modifier = Modifier) {
    val res = LocalResources.current
    val board by vm.timeBoard.collectAsState()
    val settings = model.settings
    // A start, stop, edit or delete reloads "Recent": the period follows (as on the PC).
    LaunchedEffect(model.data.recent, view.timePeriod, settings.projects, settings.weekStart) { vm.loadTimeBoard() }
    val (firstDay, endDay) = TimePeriods.range(view.timePeriod, Dates.dayOf(model.now, model.zone), settings.weekStart)
    val from = Dates.startOfDay(firstDay, model.zone)
    val to = Dates.startOfDay(endDay, model.zone)
    // What this device just changed (the calendar's entries, Toggl's list) wins over the period's copy.
    val linked = remember(model.data.tasks, board.linked) { Facets.linkedMap(model.data.tasks, board.linked) }
    val merged = remember(board.entries, model.data.entries, model.state.toggl, from, to, view.timeFilter, view.timeInvoiced, settings, linked) {
        val byId = LinkedHashMap<String, TimeEntry>()
        board.entries.forEach { byId[it.id] = it }
        (model.data.entries + model.state.toggl).forEach { e -> if (e.id in byId || e.running || e.start in from until to) byId[e.id] = e }
        // Tijd's property filter (this device).
        // Tijd's property filter and "Gefactureerd" (this device).
        TimeTracking.withoutInvoiced(byId.values.toList(), view.timeInvoiced).filter { e -> Facets.passes(e, view.timeFilter) { Facets.entryFacets(it, settings::extraType, linked) } }
    }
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
                Button(onClick = onSetup) { Text(stringResource(R.string.time_open_settings)) }
            }
        }
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "period") {
            PeriodBar(view.timePeriod, firstDay, endDay.minusDays(1), Format.duration(result.total, hour), vm::setTimePeriod)
        }
        val errors = board.errors.values.toList()
        if (errors.isNotEmpty()) {
            item(key = "errors") {
                LoadFailed(errors.map { Format.loadError(res, it) }.distinct().joinToString("\n"), onRetry = { vm.loadTimeBoard(force = true) })
            }
        }
        val running = TimeTracking.runningTimers(model.data.entries)
        if (running.size > 1) {
            item(key = "running") { RunningTimers(model, vm, running, onDelete = { confirmDelete = it }) }
        }
        if (settings.showStats) item(key = "stats") { TimeOverview(model, vm, view, merged, hour) }

        items(result.columns, key = { it.key }) { c ->
            ProjectBlock(c, model, vm, board.loading, hour, collapsed = c.key in view.timeCollapsed, onOpenEntry, onDelete = { confirmDelete = it })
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

/**
 * The grand total, the days it covers and the toggles Deze week, Deze maand, Altijd (Wim, 2026-12-06).
 * Aangepast, two chosen days, is set in Tijd's filter; then no toggle is on.
 */
@Composable
private fun PeriodBar(period: TimePeriod, first: java.time.LocalDate, last: java.time.LocalDate, total: String, onChange: (TimePeriod) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // The total leads: it is what this screen is opened for. The days it covers sit under it.
        val totalLabel = stringResource(R.string.period_total)
        Column(Modifier.padding(start = 16.dp, top = 8.dp)) {
            Text(
                total,
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.semantics { contentDescription = "$totalLabel: $total" },
            )
            if (period.kind != TimePeriod.Kind.ALL) {
                Text(
                    Format.dayMedium(first) + " – " + Format.dayMedium(last),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ConnectedChoice(
            options = TimePeriods.QUICK,
            selected = period.kind,
            optionLabel = { stringResource(periodLabel(it)) },
            onChoose = { onChange(TimePeriod(it)) },
        )
    }
}

/** Rows of one block as tiles: large outer corners, a 2dp gap between the rows. */
@Composable
private fun Tiles(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(AppShapes.Tiles), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

/**
 * A block of Tijd: a project (colour dot, name) or a stretch of days (by date), its total, then
 * its entries of the period. A tap on the heading folds it shut or open (this device, #170).
 */
@Composable
private fun ProjectBlock(
    c: TimeColumn,
    model: CalendarModel,
    vm: PlannerViewModel,
    loading: Boolean,
    hour: String,
    collapsed: Boolean,
    onOpenEntry: (TimeEntry) -> Unit,
    onDelete: (TimeEntry) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        val name = c.bucket?.let { stringResource(bucketLabel(it)) } ?: c.project?.name ?: stringResource(R.string.time_no_project)
        val total = Format.duration(c.minutes, hour)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = stringResource(if (collapsed) R.string.action_expand else R.string.action_collapse)) { vm.setTimeCollapsed(c.key, !collapsed) }
                .padding(start = 16.dp, end = 8.dp)
                .semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (c.bucket == null) {
                ColorDot(hexColor(c.project?.color), size = 12)
                Spacer(Modifier.width(12.dp))
            }
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(total, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
            Spacer(Modifier.width(8.dp))
            Icon(if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!collapsed) Tiles {
            if (c.entries.isEmpty()) {
                Text(
                    stringResource(if (loading) R.string.loading else R.string.period_none),
                    Modifier.fillMaxWidth().tile(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            c.entries.forEach { e -> EntryCard(e, model, vm, hour, onOpenEntry, onDelete, showProject = c.bucket != null) }
        }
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
            IconButton(onClick = { if (e.readOnly) vm.stopTogglTimer(e) else vm.stopTimer(e) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop_this, title)) }
        } else if (!e.readOnly) {
            IconButton(onClick = { vm.restartEntry(e) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_restart)) }
        } else if (project?.toggl != null) {
            // A Toggl entry starts again in Toggl, on the same Toggl project.
            IconButton(onClick = { vm.startTogglTimer(e.projectId, e.description, from = e) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.timer_restart)) }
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
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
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
                        IconButton(onClick = { onDelete(e) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.timer_discard)) }
                    }
                    IconButton(onClick = { vm.stopTimer(e) }) { Icon(Icons.Rounded.Stop, stringResource(R.string.timer_stop_this, title)) }
                }
            }
        }
    }
}

/**
 * The summary on top of Tijd (docs/planner-spec.md, "Overzicht bovenaan"): the hours of the
 * period, compared with the same stretch before, invoiced against not yet (only with invoicing
 * set up) and a bar per project; a project's tap shows only that project. Windows: TimeStats.
 */
@Composable
private fun TimeOverview(model: CalendarModel, vm: PlannerViewModel, view: ViewState, entries: List<TimeEntry>, hour: String) {
    val settings = model.settings
    val period = Stats.of(view.timePeriod)
    val now = model.now
    val s = remember(entries, settings.projects, period, now, settings.weekStart) {
        val at = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), model.zone)
        Stats.time(entries, settings.projects, Stats.window(period, at, settings.weekStart), now, model.zone)
    }
    if (s.value == 0L && (s.prev ?: 0L) == 0L) return
    val dur = { m: Long -> Stats.hm(m) }
    val ids = settings.projects.map { it.id }
    val shown = ids.filter { it !in view.timeHidden }
    val noProject = stringResource(R.string.time_no_project)
    StatsStrip(
        statsPeriodName(period.kind),
        Stats.hoursBig(s.value),
        stringResource(R.string.stats_hours),
        compare = { StatsCompare(s.value, s.prev, period.kind, dur) },
        side = if (TimeTracking.invoicingUsed(settings.projects) && s.value > 0) {
            { StatsSide(stringResource(R.string.stats_invoiced, dur(s.invoiced), dur(s.value - s.invoiced)), icon = Icons.AutoMirrored.Outlined.ReceiptLong) }
        } else {
            null
        },
    ) {
        StatsParts(
            s.parts,
            dur,
            nameOf = { k -> settings.projects.firstOrNull { it.id == k }?.name ?: noProject },
            colorOf = { k -> settings.projects.firstOrNull { it.id == k }?.color?.let { hexColor(it) } },
            picked = shown.singleOrNull(),
        ) { k -> if (k.isNotEmpty()) vm.setTimeHidden(Stats.pickOne(ids, view.timeHidden, k).toSet()) }
    }
}
