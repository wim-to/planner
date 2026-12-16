package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.Stats
import to.wim.planner.data.model.TaskDateRange
import to.wim.planner.data.model.TaskGrouping
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.StatsDetail
import to.wim.planner.ui.components.StatsParts
import to.wim.planner.ui.components.StatsSide
import to.wim.planner.ui.components.StatsStrip
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.statsPeriodDays
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * The summary on top of Taken (docs/planner-spec.md, "Overzicht bovenaan"; Wim, 2026-12-14): it
 * sums up the list under it in its own period (a menu on the summary, Wim 2026-12-16; not the list's
 * date filter), with every filter but Niet ingepland (Wim, 2026-12-15: the scope only narrows the list, [Stats.taskStripFilter]): the open
 * tasks, how many of the period's tasks are done, how many are late, planned against not yet, and a
 * bar per project (a project's tap shows only that project). Windows: TaskStats.
 */
@Composable
fun TaskOverview(model: CalendarModel, vm: PlannerViewModel) {
    val settings = model.settings
    val view by vm.view.collectAsState()
    val done by vm.doneTasks.collectAsState()
    // The summary's own period (Wim, 2026-12-16), on the date field of Taken's filter.
    val dates = Stats.taskDates(view.tasksStatsPeriod, view.tasksDates)
    val zone = model.zone
    val today = Dates.dayOf(model.now, zone)
    val bounded = when (dates.range) {
        TaskDateRange.ANY, TaskDateRange.OVERDUE, TaskDateRange.NONE -> false
        TaskDateRange.CUSTOM -> dates.from != null || dates.to != null
        else -> true
    }
    val since = remember(dates, today, settings.weekStart) {
        Stats.taskDoneSince(dates, today, settings.weekStart).atStartOfDay(zone).toInstant().toEpochMilli()
    }
    LaunchedEffect(bounded, since) { if (bounded) vm.loadDoneTasks(since) }
    val filter = Stats.taskStripFilter(view.tasksPanelFilter).copy(dates = dates)
    val s = remember(done.list, model.data.tasks, filter, settings.projects, today, settings.weekStart) {
        val open = model.data.tasks.filter { !it.done && TaskGrouping.inPanel(it, filter, today, settings.weekStart, zone) }
        // What Taken itself has now wins: a task ticked off and back again here is open.
        val loaded = model.data.tasks.associateBy { it.id }
        val finished = done.list.filter { d -> loaded[d.id]?.done != false && d.projectId !in filter.hidden }
        Stats.taskOverview(open, finished, settings.projects, dates, today, settings.weekStart, zone)
    }
    val hidden = view.tasksHidden
    val ids = settings.projects.map { it.id }
    val shown = ids.filter { it !in hidden }
    val noProject = stringResource(R.string.time_no_project)
    val period = view.tasksStatsPeriod
    StatsStrip(
        period.kind,
        vm::setTasksStatsPeriod,
        statsPeriodDays(period, today, settings.weekStart),
        s.value.toString(),
        stringResource(R.string.stats_open),
        compare = {
            StatsDetail(
                main = if (s.done != null && (s.total ?: 0) > 0) stringResource(R.string.stats_done_of, s.done, s.total ?: 0) else null,
                red = if (s.late > 0) stringResource(R.string.stats_overdue, s.late) else null,
            )
        },
        side = if (s.value > 0) {
            { StatsSide(stringResource(R.string.stats_planned, s.planned, s.unplanned), Icons.Outlined.CalendarToday) }
        } else {
            null
        },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        folded = to.wim.planner.ui.components.STATS_FOLD_KEY in view.tasksCollapsed,
        onFold = { vm.setFolded(to.wim.planner.data.model.FoldList.TASKS, to.wim.planner.ui.components.STATS_FOLD_KEY, it) },
    ) {
        StatsParts(
            s.parts,
            { it.value.toString() },
            nameOf = { k -> settings.projects.firstOrNull { it.id == k }?.name ?: noProject },
            colorOf = { k -> settings.projects.firstOrNull { it.id == k }?.color?.let { hexColor(it) } },
            picked = shown.singleOrNull(),
        ) { k -> if (k.isNotEmpty()) vm.setTasksHidden(Stats.pickOne(ids, hidden, k).toSet()) }
    }
}
