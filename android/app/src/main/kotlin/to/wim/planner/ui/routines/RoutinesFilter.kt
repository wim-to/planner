package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import to.wim.planner.R
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.RoutinesFilter
import to.wim.planner.data.model.TimePeriod
import to.wim.planner.data.model.TimePeriods
import to.wim.planner.ui.tasks.TimePeriodChoice
import to.wim.planner.ui.components.CheckRow
import to.wim.planner.ui.components.ConnectedChoice
import to.wim.planner.ui.components.FilterSection
import to.wim.planner.ui.components.InputSheet
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.viewmodel.PlannerViewModel

/** The Routines filter button, with a dot while the filter leaves something out (as Taken's). */
@Composable
fun RoutinesFilterButton(filter: RoutinesFilter, onClick: () -> Unit, unplanned: Boolean = false) {
    // Niet ingepland is a filter too (Wim, 2026-12-15: it left the list's top).
    val on = filter.on || unplanned
    val label = stringResource(R.string.filter_routines)
    val activeLabel = stringResource(R.string.filter_active)
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (on) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
            Icon(Icons.Outlined.FilterList, if (on) "$label, $activeLabel" else label)
        }
    }
}

/**
 * The Routines filter (this device, docs/planner-spec.md, "Routines", "Filter"), as Taken's:
 * grouping, the summary's period, paused routines, one checkbox per project with routines (redesign
 * step 3: the project filter), Wissen and Klaar.
 * It also filters the calendar's Routines side list.
 */
@Composable
fun RoutinesFilterSheet(vm: PlannerViewModel, onDismiss: () -> Unit) {
    val view by vm.view.collectAsState()
    val state by vm.routines.collectAsState()
    val settings by vm.settings.collectAsState()
    val f = view.routinesFilter
    // The projects that have routines, in the project order (redesign step 3: the project filter).
    val projects = remember(state.list, settings.projects) { Routines.projectsWithRoutines(state.list, settings.projects) }
    val hasNone = remember(state.list, settings.projects) { Routines.anyWithoutProject(state.list, settings.projects) }
    InputSheet(
        title = stringResource(R.string.filter_routines),
        onDismiss = onDismiss,
        primary = PanelAction(stringResource(R.string.action_done), onClick = onDismiss),
        // Wissen puts the filters back (Niet ingepland too) and a period beyond the bar's buttons to Deze week; the grouping stays (as Taken's).
        secondary = PanelAction(stringResource(R.string.action_clear), enabled = f.on || view.routinesUnplanned || TimePeriods.changed(view.routinesPeriod), onClick = {
            vm.setRoutinesFilter(RoutinesFilter())
            vm.setRoutinesUnplanned(false)
            if (TimePeriods.changed(view.routinesPeriod)) vm.setRoutinesPeriod(TimePeriod())
        }),
    ) {
        FilterSection(stringResource(R.string.filter_group)) {
            ConnectedChoice(
                options = listOf(false, true),
                selected = view.routinesByCategory,
                optionLabel = { stringResource(if (it) R.string.filter_group_project else R.string.filter_group_period) },
                onChoose = vm::setRoutinesByCategory,
            )
        }
        // Niet ingepland / Alle and the period, as Taken's and Tijd's.
        to.wim.planner.ui.tasks.TaskScopeChoice(view.routinesUnplanned, vm::setRoutinesUnplanned)
        TimePeriodChoice(view.routinesPeriod, settings.weekStart, vm.routineNow().toLocalDate(), onChange = vm::setRoutinesPeriod)
        CheckRow(
            title = stringResource(R.string.routine_show_paused),
            checked = f.paused,
            onChange = { vm.setRoutinesFilter(f.copy(paused = it)) },
            padding = PaddingValues(),
        )
        if (projects.isNotEmpty()) {
            FilterSection(stringResource(R.string.settings_projects), list = true) {
                (projects.map { it.id to it.name } + if (hasNone) listOf("" to null) else emptyList()).forEach { (id, name) ->
                    CheckRow(
                        title = name ?: stringResource(R.string.time_no_project),
                        checked = id !in f.hidden,
                        onChange = { on -> vm.setRoutinesFilter(f.copy(hidden = if (on) f.hidden - id else f.hidden + id)) },
                        padding = PaddingValues(),
                    )
                }
            }
        }
    }
}
