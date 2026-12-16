package to.wim.planner.ui.routines

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import to.wim.planner.R
import to.wim.planner.data.model.CountRoutine
import to.wim.planner.data.model.MomentState
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.RoutineLog
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutinesFilter
import to.wim.planner.data.model.Stats
import to.wim.planner.data.model.TodayRoutine
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.GroupCount
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.LoadFailed
import to.wim.planner.ui.components.LocalTileColor
import to.wim.planner.ui.components.StatsCompare
import to.wim.planner.ui.components.StatsDetail
import to.wim.planner.ui.components.StatsParts
import to.wim.planner.ui.components.StatsSide
import to.wim.planner.ui.components.StatsStrip
import to.wim.planner.ui.components.TileItem
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.statsPeriodDays
import to.wim.planner.ui.components.statsPeriodText
import to.wim.planner.ui.components.tile
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.watch.RoutineIcons
import java.time.LocalDate

/** How often a routine comes back, in words ("Elke dag · 08:00, 20:00"), as the PC's useRepeatText. */
@Composable
fun repeatText(r: Routine): String {
    val how = when (r.repeat) {
        "count" -> stringResource(
            when (r.period) {
                "week" -> R.string.routine_count_per_week
                "month" -> R.string.routine_count_per_month
                else -> R.string.routine_count_per_day
            },
            r.count,
        )
        "days" -> if (r.days.size == 7) stringResource(R.string.routine_repeat_daily) else r.days.joinToString(", ") { dayName(it) }
        "every" -> stringResource(R.string.routine_every_days, r.every)
        else -> stringResource(R.string.routine_repeat_daily)
    }
    return if (r.repeat != "count" && r.times.isNotEmpty()) "$how · ${r.times.joinToString(", ")}" else how
}

/** The short name of ISO weekday [d] (1 = Monday) in the app's language. */
fun dayName(d: Int): String = Format.dayShort(LocalDate.of(2024, 1, d))

/**
 * The Routines tab (docs/planner-spec.md, "Routines"), as the PC's RoutinesBoard: today's routines,
 * the counted ones by period and the paused ones, as list rows. A tap opens the routine.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun RoutinesBoard(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    onSetup: () -> Unit,
    onOpen: (Routine) -> Unit,
    onNew: () -> Unit,
    onFilter: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The list's scroll position (the tab's "+" shrinks while it is scrolled down). */
    listState: LazyListState = rememberLazyListState(),
) {
    val state by vm.routines.collectAsState()
    val ready = to.wim.planner.data.model.RoutineSources.any(settings) && vm.routinesReady()
    LaunchedEffect(ready, state.loaded) { if (ready && !state.loaded && !state.loading) vm.loadRoutines() }
    // Missed and open follow the clock: the list looks again every minute.
    var now by remember { mutableStateOf(vm.routineNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = vm.routineNow()
        }
    }
    if (!ready) {
        Column(modifier.verticalScroll(rememberScrollState())) {
            EmptyState(
                Icons.Outlined.Repeat,
                stringResource(R.string.routine_connect_notion),
                body = stringResource(if (vm.routinesNotionConnected()) R.string.routine_no_dbs else R.string.routine_no_notion),
            ) {
                Button(onClick = onSetup, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.time_open_settings)) }
            }
        }
        return
    }
    // The Routines filter (this device), as Taken's filter (docs/planner-spec.md, "Routines", "Filter").
    val view by vm.view.collectAsState()
    // Niet ingepland / Alle (Wim, 2026-12-14), as on Taken: the routines not planned yet in their period.
    val shown = remember(state.list, state.all, view.routinesFilter, view.routinesUnplanned, now, settings.weekStart) {
        Routines.filter(state.list, view.routinesFilter).filter { !view.routinesUnplanned || !Routines.plannedNow(it, state.all, now, settings.weekStart) }
    }
    // The summary follows the category filter but not Niet ingepland (Wim, 2026-12-15).
    val stripList = remember(state.list, view.routinesFilter) { Stats.routineStripList(state.list, view.routinesFilter) }
    val order = remember(settings.routineOrder, settings.routineCatOrder) { to.wim.planner.data.model.RoutineOrder.of(settings) }
    val overview = remember(shown, state.all, now, settings.weekStart, order) { Routines.overview(shown, state.all, now, settings.weekStart, order) }
    val error = state.error
    val listColor = MaterialTheme.colorScheme.surface
    // A load error over a list that is still shown (the offline copy).
    // The summary card is the list's first row, scrolling with it (Wim, 2026-12-16: the header that slid
    // away by itself scrolled oddly); the period row above the list stays.
    val stripItem: LazyListScope.() -> Unit = {
        item(key = "strip") { RoutinesOverview(vm, settings, stripList, state.all, now) }
    }
    val errorItem: LazyListScope.() -> Unit = {
        stripItem()
        if (error != null) {
            item(key = "error") {
                LoadFailed(stringResource(R.string.routine_load_failed, error.detail ?: error.label), onRetry = vm::loadRoutines, modifier = Modifier.padding(16.dp))
            }
        }
    }
    when {
        state.list.isEmpty() && error != null -> Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            LoadFailed(stringResource(R.string.routine_load_failed, error.detail ?: error.label), onRetry = vm::loadRoutines)
        }
        state.list.isEmpty() && state.loaded -> Column(modifier.verticalScroll(rememberScrollState())) {
            EmptyState(Icons.Outlined.Repeat, stringResource(R.string.routine_empty_title), body = stringResource(R.string.routine_none)) {
                Button(onClick = onNew, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.routine_new))
                }
            }
        }
        // The period, the summary and the list's row on top, sliding away with the list as on Taken and Tijd.
        else -> Column(modifier) {
            run {
                // The same top on every list (Wim, 2026-12-15): the period with the filter at its end, then the summary.
                to.wim.planner.ui.tasks.TabTop(
                    view.routinesPeriod.kind,
                    { vm.setRoutinesPeriod(to.wim.planner.data.model.TimePeriod(it)) },
                    onCustom = onFilter,
                    groups = listOf(to.wim.planner.ui.tasks.TabGroup(false, R.string.group_by_moment), to.wim.planner.ui.tasks.TabGroup(true, R.string.group_by_category)),
                    group = view.routinesByCategory,
                    onGroup = vm::setRoutinesByCategory,
                    filter = { RoutinesFilterButton(to.wim.planner.viewmodel.ListDefaults.differs(to.wim.planner.viewmodel.MainTab.ROUTINES, view, settings), onFilter) },
                )
            }
            when {
                // The first load: still rows, as Taken (audit A-5).
                state.list.isEmpty() -> to.wim.planner.ui.tasks.LoadingRows()
                shown.isEmpty() -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    stripItem()
                    item(key = "filtered") {
                        EmptyState(Icons.Outlined.FilterList, stringResource(R.string.routine_filtered)) {
                            OutlinedButton(onClick = { vm.setRoutinesFilter(RoutinesFilter()); vm.setRoutinesUnplanned(false) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.filter_clear)) }
                        }
                    }
                }
                // Per category: a sticky heading that folds, with the number of routines in it, as Taken's projects.
                view.routinesByCategory -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    errorItem()
                    Routines.categorySections(overview, order).forEach { sec ->
                        // A tap on a category's heading folds it shut or open (this device; Windows: Routines.jsx CategorySection).
                        val foldKey = to.wim.planner.data.model.Fold.categoryKey(sec.category)
                        val shut = foldKey in view.routinesCollapsed
                        val key = "cat-" + (sec.category ?: "\u0000paused")
                        stickyHeader(key = key) {
                            GroupHeading(
                                when {
                                    sec.category == null -> stringResource(R.string.routine_paused)
                                    sec.category.isEmpty() -> stringResource(R.string.routine_no_category)
                                    else -> sec.category
                                },
                                listColor,
                                folded = shut,
                                onFold = { vm.setFolded(to.wim.planner.data.model.FoldList.ROUTINES, foldKey, it) },
                                end = { GroupCount(sec.items.size) },
                            )
                        }
                        if (!shut) routineRows(key, sec.items, onOpen, vm)
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    errorItem()
                    stickyHeader(key = "today-h") {
                        GroupHeading(stringResource(R.string.routine_today), listColor, end = { if (overview.today.isNotEmpty()) GroupCount(overview.today.size) })
                    }
                    if (overview.today.isEmpty()) {
                        item(key = "today-none") {
                            Text(
                                stringResource(R.string.routine_none_today),
                                Modifier.padding(horizontal = 32.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        routineRows("today", overview.today, onOpen, vm)
                    }
                    countSection("day", R.string.routine_per_day, overview.day, onOpen, vm, listColor)
                    countSection("week", R.string.routine_this_week, overview.week, onOpen, vm, listColor)
                    countSection("month", R.string.routine_this_month, overview.month, onOpen, vm, listColor)
                    if (overview.paused.isNotEmpty()) {
                        stickyHeader(key = "paused-h") {
                            GroupHeading(stringResource(R.string.routine_paused), listColor, end = { GroupCount(overview.paused.size) })
                        }
                        routineRows("paused", overview.paused, onOpen, vm)
                    }
                }
            }
        }
    }
}

/** A group's routines, one lazy item per row, as tiles ([TileItem]); [group] keeps the keys apart. */
private fun LazyListScope.routineRows(group: String, rows: List<Any>, onOpen: (Routine) -> Unit, vm: PlannerViewModel) {
    itemsIndexed(rows, key = { _, x -> "$group:" + rowKey(x) }) { i, x ->
        TileItem(i, rows.size) {
            when (x) {
                is TodayRoutine -> TodayRow(x, onOpen, vm)
                is CountRoutine -> CountRow(x, onOpen, vm)
                is Routine -> PausedRow(x, onOpen, vm)
            }
        }
    }
}

/** The routine a row of the tab shows, for its list key. */
private fun rowKey(x: Any): String = when (x) {
    is TodayRoutine -> x.routine.id ?: x.hashCode().toString()
    is CountRoutine -> x.routine.id ?: x.hashCode().toString()
    is Routine -> x.id ?: x.hashCode().toString()
    else -> x.hashCode().toString()
}

/**
 * The summary on top of the tab (docs/planner-spec.md, "Overzicht bovenaan"; Wim, 2026-12-14): the
 * share of the moments done in the filter's period of the routines the category filter shows, planned
 * or not ([shown], [Stats.routineStripList]; Wim, 2026-12-15), compared with the stretch before, the
 * moments missed in red, a bar per category with "done of total" (a tap shows only that category, a
 * second tap all of them) and the routines running low. Windows: RoutinesOverview.
 */
@Composable
private fun RoutinesOverview(vm: PlannerViewModel, settings: PlannerSettings, shown: List<Routine>, logs: List<RoutineLog>, now: java.time.LocalDateTime) {
    val view by vm.view.collectAsState()
    val all by vm.routines.collectAsState()
    val period = view.routinesPeriod
    val s = remember(shown, logs, period, now, settings.weekStart) { Stats.routines(shown, logs, Stats.window(period, now, settings.weekStart), now, settings.weekStart) }
    val cats = remember(all.list) { all.list.map { it.category }.distinct() }
    val filter = view.routinesFilter
    val visible = cats.filter { it !in filter.hidden }
    val low = shown.filter { !it.paused && Routines.supplyLow(it) }.map { it.name }
    val primary = MaterialTheme.colorScheme.primary
    val noCategory = stringResource(R.string.routine_no_category)
    StatsStrip(
        statsPeriodText(stringResource(to.wim.planner.ui.tasks.periodLabel(period.kind)), statsPeriodDays(period, now.toLocalDate(), settings.weekStart)),
        s.value?.toString() ?: "–",
        stringResource(R.string.stats_done),
        small = if (s.value != null) "%" else null,
        compare = {
            StatsDetail(
                main = if (s.total > 0) stringResource(R.string.stats_moments, s.done, s.total) else null,
                red = if (s.missed > 0) stringResource(R.string.stats_missed, s.missed) else null,
            )
            if (s.value != null) StatsCompare(s.value.toLong(), s.prev?.toLong(), period.kind) { "$it%" }
        },
        side = if (low.isNotEmpty()) {
            { StatsSide(stringResource(R.string.stats_low_stock, low.joinToString(", ")), Icons.Outlined.Inventory2, error = true) }
        } else {
            null
        },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        folded = to.wim.planner.ui.components.STATS_FOLD_KEY in view.routinesCollapsed,
        onFold = { vm.setFolded(to.wim.planner.data.model.FoldList.ROUTINES, to.wim.planner.ui.components.STATS_FOLD_KEY, it) },
    ) {
        StatsParts(
            s.parts,
            { p -> stringResource(R.string.stats_of, p.value.toInt(), p.total) },
            nameOf = { k -> if (k.isEmpty()) noCategory else k },
            colorOf = { k -> settings.routines?.cats?.get(k)?.color?.let { hexColor(it, primary) } ?: primary },
            picked = visible.singleOrNull(),
        ) { k -> vm.setRoutinesFilter(filter.copy(hidden = Stats.pickOne(cats, filter.hidden, k).toSet())) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.countSection(key: String, title: Int, list: List<CountRoutine>, onOpen: (Routine) -> Unit, vm: PlannerViewModel, color: androidx.compose.ui.graphics.Color) {
    if (list.isEmpty()) return
    stickyHeader(key = "count-$key-h") { GroupHeading(stringResource(title), color, end = { GroupCount(list.size) }) }
    routineRows("count-$key", list, onOpen, vm)
}

/** A routine's icon in a round tonal container (the repeat arrows when it has none), in its category's colour. */
@Composable
fun RoutineBadge(routine: Routine, done: Boolean = false) {
    val cat = to.wim.planner.ui.calendar.routineCatColor(routine)
    val container = when {
        done -> MaterialTheme.colorScheme.surfaceContainerHighest
        cat != null -> androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.surfaceContainerHighest, cat, 0.18f)
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    Box(Modifier.size(40.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        Icon(RoutineIcons.of(routine.icon), null, tint = if (done) MaterialTheme.colorScheme.onSurfaceVariant else cat ?: MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** One list row of the tab: the icon, the name with a line under it, the actions at the end. */
@Composable
private fun RoutineRow(routine: Routine, done: Boolean, onOpen: (Routine) -> Unit, under: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tile(LocalTileColor.current).heightIn(min = 72.dp).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 72.dp).clickable(onClickLabel = routine.name, onClick = { onOpen(routine) }).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RoutineBadge(routine, done)
            Column(Modifier.weight(1f)) {
                Text(
                    routine.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                under()
                LowSupply(routine)
            }
        }
        actions()
    }
}

/** "Bijna op: nog 5 pil(len)" under a routine whose supply is low. */
@Composable
internal fun LowSupply(r: Routine) {
    val s = r.supply ?: return
    if (!Routines.supplyLow(r)) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
        Text(
            stringResource(R.string.routine_supply_low, Routines.stockText(s, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A routine with fixed moments: its moments, and Gedaan / Overslaan for the next one. */
@Composable
private fun TodayRow(item: TodayRoutine, onOpen: (Routine) -> Unit, vm: PlannerViewModel) {
    val r = item.routine
    val next = item.states.firstOrNull { it.state == "open" || it.state == "planned" } ?: item.states.firstOrNull { it.state == "missed" }
    val allDone = item.states.all { it.state == "done" || it.state == "skipped" }
    RoutineRow(r, allDone, onOpen, under = {
        FlowRowMoments(item.states)
    }) {
        if (next != null) {
            IconTooltip(stringResource(R.string.routine_skip)) { IconButton(onClick = { vm.tickRoutine(r, "skipped") }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.SkipNext, contentDescription = stringResource(R.string.routine_skip)) } }
            FilledTonalButton(onClick = { vm.tickRoutine(r) }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.routine_done))
            }
        } else {
            Icon(Icons.Rounded.CheckCircle, stringResource(R.string.routine_all_done), Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowMoments(states: List<MomentState>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        states.forEach { MomentLabel(it) }
    }
}

/** One moment of today: its time and how it went (a check, a cross, red when missed). */
@Composable
private fun MomentLabel(m: MomentState) {
    val what = stringResource(stateName(m.state))
    val time = m.time ?: stringResource(R.string.routine_today)
    val color = when (m.state) {
        "done" -> MaterialTheme.colorScheme.primary
        "missed" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(Modifier.semantics { contentDescription = "$time, $what" }, verticalAlignment = Alignment.CenterVertically) {
        when (m.state) {
            // Ticked off by Health Connect: a heart instead of the check.
            "done" -> Icon(if (m.log?.hc.isNullOrEmpty()) Icons.Rounded.Check else Icons.Rounded.Favorite, null, Modifier.size(14.dp), tint = color)
            "skipped" -> Icon(Icons.Rounded.Close, null, Modifier.size(14.dp), tint = color)
        }
        Text(
            time,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            textDecoration = if (m.state == "skipped") TextDecoration.LineThrough else null,
        )
    }
}

/** A moment's or log page's state in words. */
fun stateName(state: String): Int = when (state) {
    "done" -> R.string.routine_state_done
    "skipped" -> R.string.routine_state_skipped
    "missed" -> R.string.routine_state_missed
    "planned" -> R.string.routine_state_planned
    else -> R.string.routine_state_open
}

/** A "X keer per dag/week/maand" routine: its progress ("1 van 3") and +1. */
@Composable
private fun CountRow(item: CountRoutine, onOpen: (Routine) -> Unit, vm: PlannerViewModel) {
    val r = item.routine
    val p = item.progress
    val full = p.done >= p.target
    val state by vm.routines.collectAsState()
    // What Health Connect counted last in this period ("♥ Hardlopen, 32 min").
    val auto = state.all.firstOrNull { it.routine == r.key && it.hc.isNotEmpty() && it.label.isNotBlank() && it.day >= p.from && it.day <= p.to }
    RoutineRow(r, full, onOpen, under = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(
                progress = { (p.done.toFloat() / p.target.coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.weight(1f),
            )
            Text(stringResource(R.string.routine_progress, p.done, p.target), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (auto != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.Favorite, stringResource(R.string.hc_from_hc), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Text(auto.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }) {
        if (full) Icon(Icons.Rounded.CheckCircle, null, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.primary)
        val label = stringResource(R.string.routine_plus_one_label, r.name)
        OutlinedButton(onClick = { vm.tickRoutine(r) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = label }) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Text("1")
        }
    }
}

/** A paused routine: how often it would come back, and Hervatten. */
@Composable
private fun PausedRow(r: Routine, onOpen: (Routine) -> Unit, vm: PlannerViewModel) {
    RoutineRow(r, true, onOpen, under = {
        Text(repeatText(r), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }) {
        OutlinedButton(onClick = { vm.setRoutinePaused(r, false) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.routine_resume)) }
    }
}

/** A square of the 4-week grid. */
@Composable
internal fun GridCell(state: String, label: String) {
    val ok = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val fill = when (state) {
        "done" -> ok
        "partial", "open" -> ok.copy(alpha = 0.4f)
        "missed" -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
        "skipped" -> outline
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    // A symbol for done and skipped (Windows: .routine-grid .cell::after); missed has the error colour and border, no "!" (Wim, 2026-12-14).
    val mark = when (state) {
        "done" -> Icons.Rounded.Check to MaterialTheme.colorScheme.onPrimary
        "skipped" -> Icons.Rounded.Close to MaterialTheme.colorScheme.onSurfaceVariant
        else -> null
    }
    Box(
        Modifier.size(20.dp).clip(MaterialTheme.shapes.extraSmall).background(if (state == "skipped") MaterialTheme.colorScheme.surfaceContainerHighest else fill)
            .border(1.dp, when (state) { "done" -> ok; "missed" -> MaterialTheme.colorScheme.error; else -> outline }, MaterialTheme.shapes.extraSmall)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (mark != null) Icon(mark.first, null, tint = mark.second, modifier = Modifier.size(14.dp))
        else if (state == "partial") Text("½", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
