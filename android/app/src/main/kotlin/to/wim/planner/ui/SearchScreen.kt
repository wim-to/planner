package to.wim.planner.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import to.wim.planner.R
import to.wim.planner.data.model.Agenda
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.ScheduleInput
import to.wim.planner.data.model.Task
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.hexColor

/** Search tasks and loaded events by title (spec: "Also in this release" 1). */
@Composable
fun SearchScreen(model: CalendarModel, onOpenTask: (Task) -> Unit, onOpenEvent: (CalEvent) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val input = ScheduleInput(model.data.calendars, model.data.events, model.data.tasks, model.data.entries)
    val (tasks, events) = Agenda.search(query, input, model.settings)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    leadingIcon = { IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) } },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_clear)) } },
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                when {
                    query.isBlank() -> Text(stringResource(R.string.search_help), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    tasks.isEmpty() && events.isEmpty() -> Text(stringResource(R.string.search_none, query), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    if (tasks.isNotEmpty()) item { SectionTitle(stringResource(R.string.tasks)) }
                    items(tasks, key = { "t" + it.id }) { t ->
                        ListItem(
                            headlineContent = { Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(listOfNotNull(model.settings.project(t.projectId)?.name, t.deadline?.let { Format.value(it) }).joinToString(" · ")) },
                            leadingContent = { ColorDot(hexColor(model.settings.project(t.projectId)?.color)) },
                            modifier = Modifier.heightIn(min = 56.dp).clickable { onOpenTask(t) },
                        )
                    }
                    if (events.isNotEmpty()) item { SectionTitle(stringResource(R.string.events)) }
                    items(events, key = { "e" + it.key }) { e ->
                        ListItem(
                            headlineContent = { Text(e.title.ifBlank { stringResource(R.string.no_title) }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(Format.dayMedium(Dates.dayOf(e.start, model.zone)) + if (e.allDay) "" else ", " + Format.range(e.start, e.end)) },
                            leadingContent = { ColorDot(model.eventColor(e)) },
                            modifier = Modifier.heightIn(min = 56.dp).clickable { onOpenEvent(e) },
                        )
                    }
                }
            }
        }
    }
}
