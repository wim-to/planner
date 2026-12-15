package to.wim.planner.ui.places

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.PlaceViews
import to.wim.planner.data.model.PlacePage
import to.wim.planner.data.model.Project
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.DatePickerButton
import to.wim.planner.ui.components.GroupHeading
import to.wim.planner.ui.components.SettingRow
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.tasks.periodLabel
import to.wim.planner.ui.theme.tileShape
import to.wim.planner.ui.time.GoalBar
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.viewmodel.ViewState

/** Overzicht's data (docs/redesign/step4-6.md 1.3), its period loaded apart from Tijd's. */
@Composable
internal fun rememberOverview(model: CalendarModel, vm: PlannerViewModel, view: ViewState): PlaceViews.Overview {
    val board by vm.overviewBoard.collectAsState()
    val routines by vm.routines.collectAsState()
    LaunchedEffect(view.overviewPeriod, model.data.recent, model.settings.weekStart) { vm.loadOverviewBoard(force = true) }
    val ready = vm.routinesReady()
    return remember(board, model.state, model.settings, model.now / 60_000, routines.list, routines.all, view.overviewPeriod, ready) {
        // What this device just changed (the calendar's entries, Toggl's list) wins over the period's copy.
        val byId = LinkedHashMap<String, TimeEntry>()
        board.entries.forEach { byId[it.id] = it }
        (model.data.entries + model.state.toggl).forEach { e -> if (e.id in byId || e.running) byId[e.id] = e }
        PlaceViews.overview(
            view.overviewPeriod, model.now, model.data.tasks.filter { !it.calendarOnly }, if (ready) routines.list else emptyList(), routines.all,
            byId.values.toList(), model.settings, model.zone, model.data.events, model.data.rangeFrom, model.data.rangeTo,
        )
    }
}

/**
 * Overzicht (docs/redesign/step4-6.md section 5): the period (Week, Maand, Aangepast), the totals
 * in the app's order (Taken, Routines, Tijd), a card per project (it opens the project's page), then
 * Alle taken, Alle routines and Alle registraties.
 */
@Composable
fun OverviewScreen(model: CalendarModel, vm: PlannerViewModel, view: ViewState, onOpen: (PlacePage) -> Unit, modifier: Modifier = Modifier) {
    val o = rememberOverview(model, vm, view)
    val hour = stringResource(R.string.hour_short)
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 96.dp)) {
        item(key = "period") { PeriodRow(view.overviewPeriod, model, vm) }
        item(key = "totals") { Totals(o, hour) }
        if (o.cards.isNotEmpty()) {
            item(key = "projects") { GroupHeading(stringResource(R.string.settings_projects), MaterialTheme.colorScheme.surface) }
            itemsIndexed(o.cards, key = { _, c -> "c:" + c.project.id }) { i, c ->
                ProjectCard(c, hour, tileShape(i, o.cards.size)) { onOpen(PlacePage.ProjectPage(c.project.id)) }
            }
        }
        item(key = "rows") {
            Column(Modifier.padding(top = 16.dp)) {
                TileGroup {
                    SettingRow(
                        stringResource(R.string.all_tasks),
                        listOfNotNull(stringResource(R.string.overview_open, o.rows.tasks.open), lateText(o.rows.tasks.late)).joinToString(" · "),
                        icon = Icons.Outlined.Checklist, onClick = { onOpen(PlacePage.All(PlacePage.Kind.TASKS)) },
                    ) { Icon(Icons.Rounded.ChevronRight, null) }
                    SettingRow(
                        stringResource(R.string.all_routines),
                        listOfNotNull(
                            stringResource(R.string.overview_routines, o.rows.routines),
                            if (o.rows.paused > 0) stringResource(R.string.overview_paused, o.rows.paused) else null,
                        ).joinToString(" · "),
                        icon = Icons.Outlined.Repeat, onClick = { onOpen(PlacePage.All(PlacePage.Kind.ROUTINES)) },
                    ) { Icon(Icons.Rounded.ChevronRight, null) }
                    SettingRow(
                        stringResource(R.string.all_time),
                        o.rows.minutes?.let { Format.duration(it, hour) },
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong, onClick = { onOpen(PlacePage.All(PlacePage.Kind.TIME)) },
                    ) { Icon(Icons.Rounded.ChevronRight, null) }
                }
            }
        }
    }
}

@Composable
private fun lateText(n: Int): String? = if (n > 0) stringResource(R.string.stats_overdue, n) else null

/** Week, Maand, Aangepast (with its two days). */
@Composable
private fun PeriodRow(period: TimePeriod, model: CalendarModel, vm: PlannerViewModel) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ConnectedChoice(
            options = PlaceViews.PERIODS,
            selected = period.kind,
            optionLabel = { stringResource(periodLabel(it)) },
            onChoose = { k ->
                if (k == TimePeriod.Kind.CUSTOM) {
                    // Aangepast starts on the last 7 days (as the PC).
                    val today = to.wim.planner.data.model.Dates.dayOf(model.now, model.zone)
                    vm.setOverviewPeriod(TimePeriod(k, today.minusDays(6), today))
                } else {
                    vm.setOverviewPeriod(TimePeriod(k))
                }
            },
        )
        if (period.kind == TimePeriod.Kind.CUSTOM) {
            val from = period.from
            val to = period.to
            val none = stringResource(R.string.none)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerButton(stringResource(R.string.period_from), from, from?.let { Format.dayMedium(it) } ?: none, { d -> vm.setOverviewPeriod(TimePeriod(TimePeriod.Kind.CUSTOM, d, to ?: d)) })
                DatePickerButton(stringResource(R.string.period_to), to, to?.let { Format.dayMedium(it) } ?: none, { d -> vm.setOverviewPeriod(TimePeriod(TimePeriod.Kind.CUSTOM, from ?: d, d)) })
            }
        }
    }
}

/** The totals: Taken (open, late), Routines (done %, missed), Gewerkt (with the difference to before). */
@Composable
private fun Totals(o: PlaceViews.Overview, hour: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Kpi(stringResource(R.string.tasks), o.totals.tasks.open.toString(), stringResource(R.string.stats_open), lateText(o.totals.tasks.late), true, Modifier.weight(1f))
        o.totals.routines?.let { r ->
            Kpi(stringResource(R.string.main_routines), r.pct?.toString() ?: "–", if (r.pct != null) "%" else "", if (r.missed > 0) stringResource(R.string.stats_missed, r.missed) else null, true, Modifier.weight(1f))
        }
        o.totals.time?.let { t ->
            val diff = t.diff?.takeIf { it != 0L }?.let { d -> (if (d > 0) "↑ " else "↓ ") + Format.duration(kotlin.math.abs(d), hour) }
            Kpi(stringResource(R.string.overview_worked), Format.duration(t.minutes, hour), "", diff, false, Modifier.weight(1.25f))
        }
    }
}

@Composable
private fun Kpi(label: String, big: String, unit: String, note: String?, noteIsBad: Boolean, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(big, style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), maxLines = 1)
                if (unit.isNotEmpty()) {
                    Spacer(Modifier.width(2.dp))
                    Text(unit, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = if (noteIsBad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** A project's card: only what the project has; a tap opens its page. */
@Composable
private fun ProjectCard(c: PlaceViews.Card, hour: String, shape: androidx.compose.ui.graphics.Shape, onOpen: () -> Unit) {
    val p: Project = c.project
    val color = hexColor(p.color)
    val scheme = MaterialTheme.colorScheme
    val value = when {
        c.goal != null -> stringResource(R.string.goal_of, Format.duration(c.tracked ?: 0, hour), Format.duration(c.goal.goal, hour))
        c.tracked != null -> Format.duration(c.tracked, hour)
        c.routines != null -> stringResource(R.string.overview_routines_done, c.routines.done, c.routines.total)
        else -> null
    }
    val facts = listOfNotNull(
        c.tasks?.let { t -> if (t.late > 0) stringResource(R.string.stats_overdue, t.late) to true else null },
        c.tasks?.let { t -> stringResource(R.string.overview_open, t.open) to false },
        c.routines?.let { r -> if (r.missed > 0) stringResource(R.string.stats_missed, r.missed) to true else null },
        c.routines?.low?.takeIf { it > 0 }?.let { n -> stringResource(R.string.overview_low, n) to true },
        c.goal?.let { g -> to.wim.planner.ui.time.goalText(g, hour) to false },
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp)
            .clip(shape).background(scheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onOpen).heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorDot(color, size = 12)
            Spacer(Modifier.width(10.dp))
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = scheme.onSurfaceVariant)
            Icon(Icons.Rounded.ChevronRight, null, tint = scheme.onSurfaceVariant)
        }
        if (c.goal != null) GoalBar(c.goal, color)
        if (facts.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                facts.forEach { (text, bad) ->
                    Text(text, style = MaterialTheme.typography.bodySmall, color = if (bad) scheme.error else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
