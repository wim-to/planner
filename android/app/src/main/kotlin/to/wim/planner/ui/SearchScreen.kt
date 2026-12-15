package to.wim.planner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import to.wim.planner.R
import androidx.compose.material.icons.outlined.Folder
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.calendar.blockAccent
import to.wim.planner.ui.calendar.blockFill
import to.wim.planner.ui.components.DialogBarsFollowTheme
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.theme.EmptyState
import to.wim.planner.ui.theme.readableWidth
import to.wim.planner.ui.theme.tileShape

/**
 * Search tasks and loaded events by title (spec: "Also in this release" 1), then projects (they
 * open the project's page) and routines (they open the routine; redesign step 4).
 */
@Composable
fun SearchScreen(
    model: CalendarModel,
    routines: List<to.wim.planner.data.model.Routine>,
    onOpenTask: (Task) -> Unit,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenProject: (to.wim.planner.data.model.Project) -> Unit,
    onOpenRoutine: (to.wim.planner.data.model.Routine) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
    val (tasks, events) = Agenda.search(query, input, model.settings)
    val (projects, routineHits) = to.wim.planner.data.model.Navigation.search(query, model.settings.projects, routines)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogBarsFollowTheme()
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().readableWidth()) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    leadingIcon = { IconTooltip(stringResource(R.string.action_back)) { IconButton(onClick = onDismiss, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back)) } } },
                    trailingIcon = { if (query.isNotEmpty()) IconTooltip(stringResource(R.string.action_clear)) { IconButton(onClick = { query = "" }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear)) } } },
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 56.dp).focusRequester(focus),
                )
                if (query.isBlank()) {
                    EmptyState(Icons.Outlined.Search, stringResource(R.string.search_start))
                } else if (tasks.isEmpty() && events.isEmpty() && projects.isEmpty() && routineHits.isEmpty()) {
                    EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.search_none, query))
                }
                // The results are tiles, as the task list: a group per kind.
                val tileColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                // Clear of the navigation bar with the keyboard closed (audit A-7); the keyboard's padding above already covers it while open.
                LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (tasks.isNotEmpty()) item { SectionTitle(stringResource(R.string.tasks)) }
                    itemsIndexed(tasks, key = { _, t -> "t" + t.id }) { i, t ->
                        ListItem(
                            headlineContent = { Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = {
                                // The deadline with its flag, as in the task list (Wim, 2026-12-05).
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    model.settings.project(t.projectId)?.name?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                                    (t.deadlineFull ?: t.deadline)?.let { d ->
                                        if (model.settings.project(t.projectId) != null) Text(" · ")
                                        Icon(Icons.Outlined.Flag, stringResource(R.string.field_deadline), Modifier.size(14.dp))
                                        Spacer(Modifier.width(2.dp))
                                        Text(Format.value(d), maxLines = 1)
                                    }
                                }
                            },
                            leadingContent = { ResultTile(Icons.Outlined.TaskAlt, hexColor(model.settings.project(t.projectId)?.color)) },
                            colors = tileColors,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(tileShape(i, tasks.size)).heightIn(min = 56.dp).clickable { onOpenTask(t) },
                        )
                    }
                    if (events.isNotEmpty()) item { SectionTitle(stringResource(R.string.events)) }
                    itemsIndexed(events, key = { _, e -> "e" + e.key }) { i, e ->
                        ListItem(
                            headlineContent = { Text(e.title.ifBlank { stringResource(R.string.no_title) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(Format.dayMedium(Dates.dayOf(e.start, model.zone)) + if (e.allDay) "" else ", " + Format.range(e.start, e.end)) },
                            leadingContent = { ResultTile(Icons.Outlined.Event, model.eventColor(e)) },
                            colors = tileColors,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(tileShape(i, events.size)).heightIn(min = 56.dp).clickable { onOpenEvent(e) },
                        )
                    }
                    if (projects.isNotEmpty()) item { SectionTitle(stringResource(R.string.settings_projects)) }
                    itemsIndexed(projects, key = { _, p -> "p" + p.id }) { i, p ->
                        ListItem(
                            headlineContent = { Text(p.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            leadingContent = { ResultTile(Icons.Outlined.Folder, hexColor(p.color)) },
                            colors = tileColors,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(tileShape(i, projects.size)).heightIn(min = 56.dp).clickable { onOpenProject(p) },
                        )
                    }
                    if (routineHits.isNotEmpty()) item { SectionTitle(stringResource(R.string.main_routines)) }
                    itemsIndexed(routineHits, key = { _, r -> "r" + r.id }) { i, r ->
                        val project = to.wim.planner.data.model.Routines.projectOf(r, model.settings.projects)
                        ListItem(
                            headlineContent = { Text(r.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = project?.let { { Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                            leadingContent = { ResultTile(to.wim.planner.watch.RoutineIcons.of(r.icon), hexColor(project?.color)) },
                            colors = tileColors,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(tileShape(i, routineHits.size)).heightIn(min = 56.dp).clickable { onOpenRoutine(r) },
                        )
                    }
                }
            }
        }
    }
}

/** A 40dp rounded tile in the item's colour, with what kind of result it is. */
@Composable
private fun ResultTile(icon: ImageVector, color: Color) {
    Box(Modifier.size(40.dp).background(blockFill(color), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = blockAccent(color))
    }
}
