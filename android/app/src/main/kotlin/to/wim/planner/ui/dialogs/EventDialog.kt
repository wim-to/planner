package to.wim.planner.ui.dialogs

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import to.wim.planner.R
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.SeriesScope
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.Task
import to.wim.planner.ui.Format
import to.wim.planner.ui.calendar.CalendarModel
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ColorDot
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.DatePickerButton
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.Place
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.TimePickerButton
import to.wim.planner.ui.components.hexColor
import to.wim.planner.viewmodel.PlannerViewModel
import androidx.compose.foundation.selection.toggleable

/** What the event dialog edits: an existing event, or a new Afspraak or Tijdslot at [start]. */
sealed interface EventTarget {
    data class Existing(val event: CalEvent) : EventTarget

    data class New(val start: Long, val slot: Boolean) : EventTarget
}

/**
 * Afspraak and Tijdslot: title, time, calendar, free/busy (Afspraak) or project and ordered
 * tasks (Tijdslot). For an invitation: Ja / Nee / Misschien and Deelnemen.
 */
@Composable
fun EventDialog(target: EventTarget, model: CalendarModel, vm: PlannerViewModel, onOpenTask: (Task) -> Unit, onDismiss: () -> Unit) {
    val zone = model.zone
    val existing = (target as? EventTarget.Existing)?.event
    val isSlot = existing?.let(model::isSlot) ?: (target as EventTarget.New).slot
    val start0 = existing?.start ?: (target as EventTarget.New).start
    val end0 = existing?.end ?: (start0 + Dates.HOUR)
    val slotInfo = existing?.let { Slots.parse(it.description, it.title, model.settings) }
    val writable = model.data.calendars.filter { it.writable }
    val canEdit = existing == null || (model.data.calendars.firstOrNull { it.id == existing.calendarId }?.writable == true && existing.organizerSelf)
    val context = LocalContext.current

    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(Dates.dayOf(start0, zone).toString()) }
    var startMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(start0, zone)) }
    var endMin by rememberSaveable { mutableIntStateOf(Dates.minuteOfDay(end0, zone).let { if (it == 0 && end0 > start0) 24 * 60 else it }) }
    var allDay by rememberSaveable { mutableStateOf(existing?.allDay ?: false) }
    var cal by rememberSaveable {
        mutableStateOf(existing?.calendarId ?: if (isSlot) model.settings.slotCal.orEmpty() else (writable.firstOrNull { it.primary } ?: writable.firstOrNull())?.id.orEmpty())
    }
    var free by rememberSaveable { mutableStateOf(existing?.free ?: false) }
    var location by rememberSaveable { mutableStateOf(existing?.location.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(existing?.description.orEmpty()) }
    var project by rememberSaveable { mutableStateOf(slotInfo?.projectId ?: model.settings.projects.firstOrNull { !it.hidden }?.id) }
    val slotTasks = remember { mutableStateListOf<Task>().apply { existing?.let { addAll(model.state.membership.members[it.key].orEmpty()) } } }
    var picking by remember { mutableStateOf(false) }
    var askNotify by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var askScope by remember { mutableStateOf<((SeriesScope) -> Unit)?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val d = java.time.LocalDate.parse(day)
    val startMs = if (allDay) Dates.startOfDay(d, zone) else Dates.at(d, startMin, zone)
    val endMs = if (allDay) Dates.startOfDay(d.plusDays(1), zone) else Dates.at(d, endMin, zone)
    val valid = endMs > startMs && cal.isNotEmpty()

    // A change to an event with guests asks whether to tell them; a repeating one asks which part.
    fun withChoices(action: (notify: Boolean, scope: SeriesScope) -> Unit) {
        val guests = existing?.guests?.isNotEmpty() == true
        val run = { scope: SeriesScope -> if (guests) askNotify = { n -> action(n, scope) } else action(false, scope) }
        if (existing?.recurringEventId != null) askScope = run else run(SeriesScope.THIS)
    }

    fun save() {
        val draft = EventDraft(
            title = title.ifBlank { if (isSlot) model.settings.project(project)?.name.orEmpty() else "" },
            start = startMs,
            end = endMs,
            allDay = allDay,
            description = if (isSlot) null else description.takeIf { existing == null || it != existing.description },
            location = location.takeIf { existing == null || it != existing.location },
            free = free,
        )
        withChoices { notify, scope ->
            saving = true
            vm.saveEvent(existing, cal, draft, notify, if (isSlot) project else null, if (isSlot) slotTasks.toList() else null, scope) { ok ->
                saving = false
                if (ok) onDismiss()
            }
        }
    }

    val dialogTitle = stringResource(
        when {
            existing == null && isSlot -> R.string.new_slot
            existing == null -> R.string.new_event
            isSlot -> R.string.kind_slot
            else -> R.string.kind_event
        },
    )
    FullScreenDialog(
        title = dialogTitle,
        confirm = if (canEdit) stringResource(R.string.action_save) else null,
        confirmEnabled = valid && !saving,
        onDismiss = onDismiss,
        onConfirm = ::save,
        actions = {
            if (existing != null && canEdit) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
            existing?.htmlLink?.let { link ->
                IconButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri())) }) { Icon(Icons.Outlined.OpenInNew, stringResource(R.string.open_in_google)) }
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!isSlot) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.field_title)) }, enabled = canEdit, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DatePickerButton(stringResource(R.string.field_date), d, Format.dayMedium(d), { day = it.toString() })
                if (!allDay) {
                    TimePickerButton(stringResource(R.string.field_start), startMin, { m ->
                        val len = endMin - startMin
                        startMin = m
                        endMin = (m + len).coerceAtMost(24 * 60)
                    })
                    TimePickerButton(stringResource(R.string.field_end), endMin.coerceAtMost(24 * 60 - 1), { endMin = it })
                }
            }
            if (!isSlot) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(allDay, enabled = canEdit, role = Role.Switch) { allDay = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.all_day), Modifier.weight(1f))
                    Switch(allDay, onCheckedChange = null, enabled = canEdit)
                }
            }
            if (!valid && cal.isNotEmpty()) Text(stringResource(R.string.error_end_before_start), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (isSlot) {
            ChoiceField(
                label = stringResource(R.string.field_project),
                value = model.settings.project(project)?.name ?: stringResource(R.string.none),
                options = model.settings.projects,
                optionLabel = { it.name },
                onChoose = { project = it.id },
                leading = { ColorDot(hexColor(it.color)) },
            )
            SectionTitle(stringResource(R.string.slot_tasks))
            if (slotTasks.isEmpty()) Text(stringResource(R.string.slot_no_tasks), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            slotTasks.forEachIndexed { i, t ->
                ListItem(
                    headlineContent = { Text("${i + 1}. ${t.title}") },
                    modifier = Modifier.selectable(false, onClick = { onOpenTask(t) }, role = Role.Button),
                    trailingContent = {
                        Row {
                            IconButton(onClick = { slotTasks.add(i - 1, slotTasks.removeAt(i)) }, enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.move_up)) }
                            IconButton(onClick = { slotTasks.add(i + 1, slotTasks.removeAt(i)) }, enabled = i < slotTasks.size - 1) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.move_down)) }
                            IconButton(onClick = { slotTasks.removeAt(i) }) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.remove_from_slot)) }
                        }
                    },
                )
            }
            TextButton(onClick = { picking = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.slot_add_task)) }
        } else {
            if (writable.isNotEmpty() && (existing == null || canEdit)) {
                ChoiceField(
                    label = stringResource(R.string.field_calendar),
                    value = model.data.calendars.firstOrNull { it.id == cal }?.name ?: stringResource(R.string.none),
                    options = if (existing == null) writable else writable.filter { it.id == existing.calendarId },
                    optionLabel = { it.name },
                    onChoose = { cal = it.id },
                    enabled = existing == null,
                    leading = { ColorDot(hexColor(model.settings.cal[it.id]?.color ?: it.color)) },
                )
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(free, enabled = canEdit, role = Role.Switch) { free = it }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.field_show_as_free), Modifier.weight(1f))
                Switch(free, onCheckedChange = null, enabled = canEdit)
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(location, { location = it }, label = { Text(stringResource(R.string.field_location)) }, enabled = canEdit, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.field_description)) }, enabled = canEdit, minLines = 3, modifier = Modifier.fillMaxWidth())
            }
            if (existing != null) Invitation(existing, vm, context)
            if (existing != null && existing.guests.isNotEmpty()) {
                // The tasks linked to this meeting live in Planner's own synced storage.
                SectionTitle(stringResource(R.string.meeting_tasks), place = Place.PLANNER)
                val kids = model.state.membership.members[existing.key].orEmpty()
                if (kids.isEmpty()) Text(stringResource(R.string.meeting_no_tasks), Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                kids.forEach { t ->
                    ListItem(
                        headlineContent = { Text(t.title) },
                        modifier = Modifier.selectable(false, onClick = { onOpenTask(t) }, role = Role.Button),
                        trailingContent = { IconButton(onClick = { vm.leaveMeeting(t) }) { Icon(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.remove_from_meeting)) } },
                    )
                }
            }
        }
    }

    if (picking) {
        TaskPicker(
            tasks = model.data.tasks.filter { t -> model.taskVisible(t) && slotTasks.none { it.id == t.id } && (project == null || t.projectId == project) },
            onPick = { slotTasks.add(it); picking = false },
            onDismiss = { picking = false },
        )
    }
    askNotify?.let { go ->
        AlertDialog(
            onDismissRequest = { askNotify = null },
            title = { Text(stringResource(R.string.notify_guests_title)) },
            text = { Text(stringResource(R.string.notify_guests_body)) },
            confirmButton = { Button(onClick = { askNotify = null; go(false) }) { Text(stringResource(R.string.notify_guests_no)) } },
            dismissButton = { TextButton(onClick = { askNotify = null; go(true) }) { Text(stringResource(R.string.notify_guests_yes)) } },
        )
    }
    askScope?.let { go -> ScopeDialog(onPick = { askScope = null; go(it) }, onDismiss = { askScope = null }) }
    if (confirmDelete && existing != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_event_title),
            text = existing.title,
            confirm = stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                withChoices { notify, scope -> vm.deleteEvent(existing, notify, scope) { ok -> if (ok) onDismiss() } }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Ja / Nee / Misschien for an invitation, and Deelnemen for a video call. */
@Composable
private fun Invitation(e: CalEvent, vm: PlannerViewModel, context: android.content.Context) {
    val me = e.selfAttendee
    if (me == null && e.joinUrl == null) return
    SectionTitle(stringResource(R.string.invitation))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (me != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("accepted" to R.string.rsvp_yes, "declined" to R.string.rsvp_no, "tentative" to R.string.rsvp_maybe).forEach { (value, label) ->
                    FilterChip(selected = me.response == value, onClick = { vm.respond(e, value) }, label = { Text(stringResource(label)) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        e.joinUrl?.let { url ->
            OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Videocam, null)
                Text(stringResource(R.string.join_call), Modifier.padding(start = 8.dp))
            }
        }
        if (e.guests.isNotEmpty()) {
            Text(
                stringResource(R.string.guests, e.guests.joinToString(", ") { it.name ?: it.email }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Deze afspraak / Deze en volgende / Alle afspraken" for a repeating event. */
@Composable
fun ScopeDialog(onPick: (SeriesScope) -> Unit, onDismiss: () -> Unit) {
    var scope by remember { mutableStateOf(SeriesScope.THIS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scope_title)) },
        text = {
            Column {
                listOf(SeriesScope.THIS to R.string.scope_this, SeriesScope.FOLLOWING to R.string.scope_following, SeriesScope.ALL to R.string.scope_all).forEach { (s, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(scope == s, onClick = { scope = s }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(scope == s, null)
                        Text(stringResource(label), Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(scope) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Choose a task (for a slot): open tasks first, by title. */
@Composable
fun TaskPicker(tasks: List<Task>, onPick: (Task) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.slot_add_task)) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val list = tasks.filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }.sortedBy { it.title.lowercase() }.take(40)
                if (list.isEmpty()) Text(stringResource(R.string.tasks_empty), Modifier.padding(top = 12.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(list.size) { i ->
                        val t = list[i]
                        ListItem(headlineContent = { Text(t.title) }, supportingContent = { Text(Format.value(t.ps).ifEmpty { stringResource(R.string.not_planned) }) }, modifier = Modifier.selectable(false, onClick = { onPick(t) }, role = Role.Button))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
