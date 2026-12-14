package to.wim.planner.ui.tasks

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDateTime
import to.wim.planner.R
import to.wim.planner.data.model.Stats
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.StatsCompare
import to.wim.planner.ui.components.StatsParts
import to.wim.planner.ui.components.StatsSide
import to.wim.planner.ui.components.StatsStrip
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.components.statsPeriodName
import to.wim.planner.viewmodel.PlannerViewModel

/**
 * The summary on top of Taken (docs/planner-spec.md, "Overzicht bovenaan"): the tasks done in the
 * period of Taken's date filter, compared with the same stretch before, on time against after the
 * deadline and a bar per project; a project's tap shows only that project. Windows: TaskStats.
 */
@Composable
fun TaskOverview(model: CalendarModel, vm: PlannerViewModel) {
    val settings = model.settings
    if (!settings.showStats) return
    val view by vm.view.collectAsState()
    val done by vm.doneTasks.collectAsState()
    val period = remember(view.tasksDates) { Stats.taskPeriod(view.tasksDates) }
    val now = model.now
    val nowAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), model.zone)
    val win = remember(period, nowAt.toLocalDate(), settings.weekStart) { Stats.window(period, nowAt, settings.weekStart) }
    val since = Stats.since(win).atZone(model.zone).toInstant().toEpochMilli()
    LaunchedEffect(since) { vm.loadDoneTasks(since) }
    val hidden = view.tasksHidden
    val s = remember(done.list, model.data.tasks, hidden, settings.projects, win, now) {
        // What Taken itself has now wins: a task ticked off and back again here is open.
        val open = model.data.tasks.filter { !it.done }.map { it.id }.toSet()
        val list = done.list.filter { it.id !in open && it.projectId !in hidden }
        Stats.tasks(list, settings.projects, win, now, model.zone)
    }
    if (s.value == 0 && (s.prev ?: 0) == 0) return
    val ids = settings.projects.map { it.id }
    val shown = ids.filter { it !in hidden }
    val noProject = stringResource(R.string.time_no_project)
    StatsStrip(
        statsPeriodName(period.kind),
        s.value.toString(),
        stringResource(R.string.stats_finished),
        compare = { StatsCompare(s.value.toLong(), s.prev?.toLong(), period.kind) { it.toString() } },
        side = if (s.onTime + s.late > 0) {
            {
                StatsSide(
                    stringResource(R.string.stats_on_time, s.onTime),
                    late = if (s.late > 0) stringResource(R.string.stats_late, s.late) else null,
                    icon = Icons.Outlined.Schedule,
                )
            }
        } else {
            null
        },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        StatsParts(
            s.parts,
            { it.toString() },
            nameOf = { k -> settings.projects.firstOrNull { it.id == k }?.name ?: noProject },
            colorOf = { k -> settings.projects.firstOrNull { it.id == k }?.color?.let { hexColor(it) } },
            picked = shown.singleOrNull(),
        ) { k -> if (k.isNotEmpty()) vm.setTasksHidden(Stats.pickOne(ids, hidden, k).toSet()) }
    }
}
