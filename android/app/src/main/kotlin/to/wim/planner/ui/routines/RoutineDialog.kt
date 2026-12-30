package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.PlanFields
import to.wim.planner.data.model.Weather
import to.wim.planner.data.model.PlanForm
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.Supply
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.AddRow
import to.wim.planner.ui.components.ChoiceField
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.ConnectedRow
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.DiscardDialog
import to.wim.planner.ui.components.ErrorText
import to.wim.planner.ui.components.FormIndent
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.IconPicker
import to.wim.planner.ui.components.IconTooltip
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.WeatherTag
import to.wim.planner.ui.components.rememberWeather
import to.wim.planner.ui.components.TimeText
import to.wim.planner.ui.components.WhenRow
import to.wim.planner.ui.components.openWeb
import to.wim.planner.ui.components.rememberKept
import to.wim.planner.ui.components.requiredLabel
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.watch.IconSearch
import java.time.LocalDate

/** A new routine can be saved once it has a name, and "Bepaalde dagen" at least one day. */
internal fun routineValid(r: Routine): Boolean = r.name.isNotBlank() && (r.repeat != "days" || r.days.isNotEmpty()) && (r.supply == null || r.supply.stock.isFinite())

/**
 * A routine, as the PC's RoutinePanel / NewRoutineForm. An existing one opens on its planning card
 * and history, with Pauzeren / Hervatten; the pencil opens its fields on a page of their own, with
 * Verwijderen (which asks first: the whole history goes too). A new one ([id] null) opens on its fields.
 */
@Composable
fun RoutineDialog(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    id: String?,
    onDismiss: () -> Unit,
    /** Opened from this moment in the calendar: it is in the planning card. */
    moment: CalMoment? = null,
    /** Opened with the calendar button: the planning picker opens at once. */
    planFirst: Boolean = false,
    /** A new routine made at a time picked in the calendar: "yyyy-MM-dd HH:mm" (or the day alone), planned there once made. */
    newAt: String? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by vm.routines.collectAsState()
    val stored = id?.let { k -> state.list.firstOrNull { it.id == k } }
    val start = remember(id) { stored ?: Routine(times = listOf(Routines.FIRST_TIME)) }
    var r by rememberKept(id) { mutableStateOf(start) }
    // The routine as the fields opened with it: only what differs from it is saved.
    var opened by rememberKept(id) { mutableStateOf(start) }
    var saving by rememberKept { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    if (id != null && stored == null) {
        // Deleted elsewhere (or just now): nothing left to show.
        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val fieldsDirty = Routines.normalize(r) != Routines.normalize(if (stored == null) start else opened)
    // An existing routine opens on its planning and history; its fields are on a page of their own
    // behind the pencil (Wim, 2026-12-14). A new one opens on its fields.
    var editing by rememberKept(id) { mutableStateOf(id == null) }
    val save: () -> Unit = {
        saving = true
        val done = { saved: Routine? ->
            saving = false
            if (saved != null) {
                if (stored == null) onDismiss() else editing = false
            }
        }
        val named = r.copy(name = r.name.trim())
        val on = newAt?.takeIf { stored == null }?.let { at -> runCatching { LocalDate.parse(at.take(10)) }.getOrNull() }
        if (on != null) vm.createRoutineAt(named, on, newAt.drop(11).ifEmpty { null }, done) else vm.saveRoutine(named, opened.takeIf { stored != null }, done)
    }
    if (stored != null && !editing) RoutinePanel(vm, settings, stored, moment, planFirst, saving, onEdit = { r = stored; opened = stored; editing = true }, onDelete = { askDelete = true }, onDismiss = onDismiss)
    if (editing) {
        FullScreenDialog(
            title = if (stored == null) "" else stringResource(R.string.routine_edit_title),
            confirm = stringResource(if (stored == null) R.string.action_create else R.string.action_save),
            confirmEnabled = routineValid(r) && !saving && (stored == null || fieldsDirty),
            dirty = fieldsDirty,
            saving = saving,
            back = stored != null,
            onDismiss = { if (stored == null) onDismiss() else { r = stored; editing = false } },
            onConfirm = save,
            onDelete = if (stored != null) ({ askDelete = true }) else null,
            deleteLabel = stringResource(R.string.action_delete),
        ) {
            Column {
                PlainField(
                    r.name,
                    { r = r.copy(name = it) },
                    requiredLabel(stringResource(R.string.routine_name)),
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                    style = MaterialTheme.typography.headlineSmall,
                )
                // Where it belongs first, then how often and when, its reminders, supply, Health
                // Connect and last the (large) icon picker (Wim, 2026-12-17: a logical order).
                // A new routine goes into one of the projects' routine databases (Wim, 2026-12-16).
                TileGroup {
                    if (stored == null) SourceRow(vm, r) { r = it }
                    CategoryRow(vm, r.category) { r = r.copy(category = it) }
                }
                RoutineFields(r, usedIcons(vm), vm.routinePlace(r.copy(minutes = null)).minutes) { r = it }
            }
        }
    }
    if (askDelete && stored != null) {
        ConfirmDialog(
            title = stringResource(R.string.routine_delete_q, stored.name),
            text = stringResource(R.string.routine_delete_body),
            confirm = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                askDelete = false
                saving = true
                vm.deleteRoutine(stored)
                onDismiss()
            },
            onDismiss = { askDelete = false },
        )
    }
}

private var rowSeq = 0

/** A new, empty row of the Planning card (Moment toevoegen), busy or free as the category says. Windows: emptyRow. */
private fun emptyRow(free: Boolean) = to.wim.planner.data.model.RoutinePlanRow("new${++rowSeq}", null, PlanFields(null, null, null), free)

/**
 * The rows of a routine's Planning card: the moment it was opened from, then every moment planned
 * from today, and an empty row when none is planned or the calendar button opened it ([another]).
 * Windows: planRows.
 */
private fun planRows(r: Routine, moment: CalMoment?, logs: List<to.wim.planner.data.model.RoutineLog>, today: LocalDate, free: Boolean, another: Boolean): List<to.wim.planner.data.model.RoutinePlanRow> {
    val moments = (listOfNotNull(moment) + Routines.plannedAhead(r, logs, today, 20)).distinctBy { it.id }
    val rows = moments.map { m -> to.wim.planner.data.model.RoutinePlanRow(m.id, m, whenOf(m), m.log?.event?.free ?: free) }
    return if (rows.isEmpty() || another) rows + emptyRow(free) else rows
}

/** The Planning fields of a moment (day, start and end as a task's). Windows: whenOf. */
private fun whenOf(m: CalMoment?): PlanFields {
    if (m == null) return PlanFields(null, null, null)
    val start = m.time?.let { toMinute(it) } ?: return PlanFields(LocalDate.parse(m.day), null, null)
    val min = m.log?.event?.minutes ?: return PlanFields(LocalDate.parse(m.day), start, null)
    return PlanFields(LocalDate.parse(m.day), start, start + min)
}

/**
 * A routine's own screen (Wim, 2026-12-29: a recurring thing has no status of its own): its title and
 * category, the next occurrence to tick off, or the one it was opened from ([OccurrenceCard]), the Planning
 * card exactly as a task's (clearing the day takes it out of the calendar), its history with a status per
 * occurrence, and Voorraad. A status is saved at once, with Ongedaan maken; the name and the planning are a
 * draft until Opslaan. The pencil opens its fields on a page of their own. Windows: Routines.jsx RoutinePanel.
 */
@Composable
private fun RoutinePanel(
    vm: PlannerViewModel,
    settings: PlannerSettings,
    stored: Routine,
    moment: CalMoment?,
    planFirst: Boolean,
    saving: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by vm.routines.collectAsState()
    val now = remember { vm.routineNow() }
    val place = vm.routinePlace(stored)
    // The Planning card: the moment it was opened from and every one planned from today (Wim, 2026-12-14: several per routine).
    var startRows by rememberKept(stored.id, moment?.id) { mutableStateOf(planRows(stored, moment, state.all, now.toLocalDate(), place.free, planFirst && moment == null)) }
    var rows by rememberKept(stored.id, moment?.id) { mutableStateOf(startRows) }
    var title by rememberSaveable(stored.id) { mutableStateOf(stored.name) }
    // The name the field was filled with: a name not changed here follows one changed elsewhere, and is not saved.
    var title0 by rememberSaveable(stored.id) { mutableStateOf(stored.name) }
    LaunchedEffect(stored.name) {
        title = to.wim.planner.data.model.TimeTracking.follow(title, title0, stored.name)
        title0 = stored.name
    }
    val renamed = title.isNotBlank() && title.trim() != title0
    val changes = Routines.planChanges(startRows, rows)
    val planDirty = changes.isNotEmpty()
    // Ticking an occurrence off takes it out of what is planned: the card follows, unless it was changed here.
    LaunchedEffect(state.all) {
        if (planDirty) return@LaunchedEffect
        val fresh = planRows(stored, moment, state.all, now.toLocalDate(), place.free, false)
        if (fresh.mapNotNull { it.m?.id } != rows.mapNotNull { it.m?.id }) {
            startRows = fresh
            rows = fresh
        }
    }
    val dirty = planDirty || renamed
    // The pencil's page replaces this one, so changes that are not saved are asked about first.
    var askEdit by rememberSaveable { mutableStateOf(false) }
    if (askEdit) DiscardDialog(onDiscard = { askEdit = false; onEdit() }, onKeep = { askEdit = false })
    // A moment whose end is at or before its start can't be saved, as on the PC (audit B3).
    val plansValid = to.wim.planner.data.model.RoutineSave.plansValid(rows)
    FullScreenDialog(
        title = "",
        confirm = stringResource(R.string.action_save),
        confirmEnabled = dirty && !saving && plansValid,
        dirty = dirty,
        saving = saving,
        onDismiss = onDismiss,
        onConfirm = {
            // One after the other, stopping at the first that fails, as the PC (audit B4).
            vm.saveRoutineSteps(to.wim.planner.data.model.RoutineSave.steps(stored, if (renamed) title else stored.name, changes))
            onDismiss()
        },
        onDelete = onDelete,
        deleteLabel = stringResource(R.string.action_delete),
        actions = {
            IconTooltip(stringResource(R.string.action_edit)) { IconButton(onClick = { if (dirty) askEdit = true else onEdit() }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.action_edit)) } }
            // Openen in Notion, as on a task (Wim, 2026-12-14).
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { context.openWeb("https://www.notion.so/" + stored.id.orEmpty().replace("-", "")) }) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_in_notion))
            }
        },
        secondary = PanelAction(stringResource(if (stored.paused) R.string.routine_resume else R.string.routine_pause), enabled = !saving) {
            vm.setRoutinePaused(stored, !stored.paused)
        },
    ) {
        Column {
            PlainField(
                title,
                { title = it.replace('\n', ' ') },
                requiredLabel(stringResource(R.string.routine_name)),
                Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                style = MaterialTheme.typography.headlineSmall,
            )
            val cat = vm.routinePlace(stored).color
            if (stored.category.isNotEmpty()) to.wim.planner.ui.components.ProjectLine(to.wim.planner.ui.components.hexColor(cat), stored.category, null)
            OccurrenceCard(vm, settings, stored, moment, state.all, now)
            if (!stored.paused) {
                SectionTitle(stringResource(R.string.task_planning))
                val showWeather = Weather.categoryHas(settings, stored.category)
                TileGroup {
                    rows.forEachIndexed { i, row ->
                        val item = if (showWeather && PlanForm.valid(row.plan)) Weather.moment(row.plan, place.minutes, java.time.ZoneId.systemDefault()) else null
                        // By its moment: a row taken away never leaves its weather on the next one.
                        val weather = androidx.compose.runtime.key(row.key) { rememberWeather(vm, item, settings.home) }
                        FormRow(Icons.Outlined.EventAvailable) {
                            // The day and times say what they are; their weather is at the end of the row, or
                            // under them when it doesn't fit (Wim, 2026-12-26).
                            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                            WhenRow(
                                null,
                                row.plan,
                                empty = stringResource(R.string.not_planned),
                                clearLabel = stringResource(R.string.action_clear),
                                withStart = true,
                                withEnd = true,
                                noStart = stringResource(R.string.all_day),
                                onPick = { p -> rows = rows.mapIndexed { j, x -> if (j == i) x.copy(plan = p) else x } },
                                // Wissen in the picker takes the moment away; with several its row goes (clearPlanRow).
                                onClear = { rows = Routines.clearPlanRow(rows, i) },
                                today = now.toLocalDate(),
                                startOpen = planFirst && i == rows.lastIndex && row.m == null,
                            )
                            if (weather != null && item != null) WeatherTag(weather, item)
                            }
                        }
                        if (!PlanForm.valid(row.plan)) {
                            Tile(padding = PaddingValues(start = FormIndent, end = 16.dp, top = 4.dp, bottom = 12.dp)) { ErrorText(stringResource(R.string.error_end_before_start)) }
                        }
                    }
                    if (rows.any { it.plan.day != null } && place.cal == null) {
                        Tile { Text(stringResource(R.string.routine_no_calendar), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    }
                    if (rows.all { it.plan.day != null }) {
                        AddRow(stringResource(R.string.routine_add_moment)) { rows = rows + emptyRow(place.free) }
                    }
                }
            }
            RoutineStats(vm, settings, stored)
            SupplyCard(vm, stored)
        }
    }
}

/** "Vandaag · 20:00", "Morgen · 08:00", "vr 1 jan · 08:00". */
@Composable
private fun occurrenceName(m: CalMoment, today: LocalDate): String {
    val day = LocalDate.parse(m.day)
    val name = when (day) {
        today -> stringResource(R.string.routine_today)
        today.plusDays(1) -> stringResource(R.string.group_tomorrow)
        else -> Format.dayMedium(day)
    }
    return name + (m.time?.let { " · $it" } ?: "")
}

/** The status of one occurrence as a menu: Gedaan, Overgeslagen, or what it is without either ([other]: missed, or still to do). */
@Composable
private fun OccurrenceStatus(m: CalMoment, other: String, name: String, onChoose: (String) -> Unit) {
    val names = listOf("done", "skipped", other).associateWith { stringResource(stateName(it)) }
    val colors = mapOf("done" to "green", "skipped" to "gray", "missed" to "red", "open" to "default")
    val at = m.log?.let { Routines.doneTime(it, java.time.ZoneId.systemDefault()) }?.takeIf { m.state == "done" }
    val shown = names[m.state] ?: stringResource(stateName(m.state))
    to.wim.planner.ui.components.StatusButton(
        shown,
        names.map { (k, n) -> to.wim.planner.ui.components.StatusChoice(n, colors[k]) },
        label = stringResource(R.string.field_status) + ", " + name,
        shown = if (at != null) stringResource(R.string.routine_state_at, shown, at) else shown,
    ) { chosen -> names.entries.firstOrNull { it.value == chosen }?.key?.takeIf { it != m.state }?.let(onChoose) }
}

/**
 * What there is to do now, on top of a routine's screen: its next occurrence, or the one it was opened from
 * in the calendar, with Gedaan and Overslaan, or its status once it has one. A counted routine: how far
 * its day, week or month is, with +1. Windows: OccurrenceCard in Routines.jsx.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OccurrenceCard(vm: PlannerViewModel, settings: PlannerSettings, r: Routine, moment: CalMoment?, logs: List<to.wim.planner.data.model.RoutineLog>, now: java.time.LocalDateTime) {
    val today = now.toLocalDate()
    if (r.isCount) {
        val p = remember(logs, r) { Routines.countProgress(r, today, logs, settings.weekStart) }
        SectionTitle(stringResource(when (r.period) { "week" -> R.string.routine_this_week; "month" -> R.string.routine_this_month; else -> R.string.routine_today }))
        TileGroup {
            Tile {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.routine_progress, p.done, p.target), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    val label = stringResource(R.string.routine_plus_one_label, r.name)
                    OutlinedButton(onClick = { vm.tickRoutine(r, moment = moment) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.semantics { contentDescription = label }) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Text("1")
                    }
                }
            }
        }
        return
    }
    val m = remember(logs, r, moment) { if (moment != null) Routines.momentNow(moment.copy(routine = r), logs, now) else Routines.nextOccurrence(r, logs, now) } ?: return
    val ticked = m.state == "done" || m.state == "skipped"
    val name = occurrenceName(m, today)
    SectionTitle(stringResource(if (moment != null) R.string.routine_this_one else R.string.routine_next))
    TileGroup {
        Tile {
            NameAndStatus({ Text(name, it, style = MaterialTheme.typography.titleLarge) }) {
                if (m.state == "missed") Text(stringResource(R.string.routine_state_missed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                // What Health Connect ticked off stays as it was counted, as in the history.
                if (ticked && m.log?.let(Routines::canDelete) == false) Text(stringResource(stateName(m.state)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (ticked) OccurrenceStatus(m, Routines.untickedState(m, logs, now), name) { vm.setRoutineState(r, m, if (it == "missed") "open" else it) }
            }
            if (!ticked) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.setRoutineState(r, m, "done") }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.routine_done))
                    }
                    OutlinedButton(onClick = { vm.setRoutineState(r, m, "skipped") }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Outlined.SkipNext, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.routine_skip))
                    }
                }
            }
        }
    }
}

private fun toMinute(hhmm: String) = hhmm.take(2).toIntOrNull()?.times(60)?.plus(hhmm.substring(3).toIntOrNull() ?: 0) ?: 480

private fun toHhmm(minute: Int) = "%02d:%02d".format(java.util.Locale.ROOT, minute / 60, minute % 60)

/**
 * The fields of a routine after its name, project and category, as the PC's RoutineFields: how often,
 * its times with how long a planned moment lasts, reminders, supply, Health Connect, icon.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineFields(r: Routine, used: List<String>, minutesHint: Int, onChange: (Routine) -> Unit) {
    SectionTitle(stringResource(R.string.routine_repeat_title))
    TileGroup {
        ChoiceField(
            label = stringResource(R.string.routine_repeat_label),
            value = repeatName(r.repeat),
            options = Routines.REPEATS,
            optionLabel = { repeatName(it) },
            onChoose = { v -> onChange(Routines.withRepeat(r, v)) },
            icon = Icons.Outlined.Repeat,
        )
        when (r.repeat) {
            "days" -> Tile {
                val label = stringResource(R.string.routine_days)
                FlowRow(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..7).forEach { d ->
                        val on = d in r.days
                        FilterChip(selected = on, onClick = { onChange(r.copy(days = if (on) r.days - d else (r.days + d).sorted())) }, label = { Text(dayName(d)) })
                    }
                }
            }
            "every" -> {
                Stepper(stringResource(R.string.routine_every), r.every, 2..365) { onChange(r.copy(every = it)) }
                val from = r.from?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
                val label = stringResource(R.string.routine_from)
                FormRow(Icons.Outlined.Event) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    DateText(label, from, Format.date(from), { onChange(r.copy(from = it.toString())) }, end = true)
                }
            }
            "count" -> {
                Stepper(stringResource(R.string.routine_count), r.count, 1..99) { onChange(r.copy(count = it)) }
                ConnectedRow(
                    title = stringResource(R.string.routine_per),
                    options = Routines.PERIODS,
                    optionLabel = { periodName(it) },
                    onChoose = { onChange(r.copy(period = it)) },
                    selected = r.period,
                )
            }
        }
    }
    // Its times and how long a planned moment lasts in one card (Wim, 2026-12-17); a "X keer per"
    // routine has no times, so only the length, under Planning.
    SectionTitle(stringResource(if (r.repeat != "count") R.string.routine_times else R.string.task_planning))
    TileGroup {
        if (r.repeat != "count") {
            val label = stringResource(R.string.routine_time)
            r.times.forEachIndexed { i, tm ->
                FormRow(Icons.Outlined.Schedule) {
                    TimeText(label, toMinute(tm), { m -> onChange(r.copy(times = r.times.mapIndexed { j, x -> if (j == i) toHhmm(m) else x })) }, Modifier.weight(1f))
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onChange(r.copy(times = r.times.filterIndexed { j, _ -> j != i })) }) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.routine_remove_time))
                    }
                }
            }
            if (r.times.isEmpty()) {
                Tile { Text(stringResource(R.string.routine_no_times), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            AddRow(stringResource(R.string.routine_add_time)) { onChange(r.copy(times = r.times + (r.times.lastOrNull() ?: Routines.FIRST_TIME))) }
        }
        if (r.repeat != "count" && r.times.isNotEmpty()) {
            SwitchRow(stringResource(R.string.routine_always), r.always, { onChange(r.copy(always = it)) }, subtitle = stringResource(R.string.routine_always_hint))
        }
        // How long a moment lasts when it is planned; empty: its category's.
        FormRow(Icons.Outlined.Timer) {
            NamedField(
                stringResource(R.string.routine_default_duration),
                r.minutes?.toString().orEmpty(),
                { v -> onChange(r.copy(minutes = v.filter(Char::isDigit).take(4).toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(1440))) },
                Modifier.weight(1f),
                placeholder = minutesHint.toString(),
                keyboardType = KeyboardType.Number,
            )
        }
    }
    SectionTitle(stringResource(R.string.routine_remind_title))
    TileGroup {
        SwitchRow(stringResource(R.string.routine_remind), r.remind, { onChange(r.copy(remind = it)) })
        // Only while Herinneren is on (Wim, 2026-12-18), as Voorraad's fields under Voorraad bijhouden.
        if (r.repeat != "count" && r.remind) {
            SwitchRow(stringResource(R.string.routine_keep), r.keep, { onChange(r.copy(keep = it)) }, subtitle = stringResource(R.string.routine_keep_hint))
        }
        if (r.repeat == "count" && r.remind) {
            // One reminder, only when behind on the period's last day (Routines.countBehind).
            FormRow(Icons.Outlined.Schedule) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.routine_remind_at), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.routine_remind_at_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TimeText(stringResource(R.string.routine_remind_at), toMinute(r.times.firstOrNull() ?: Routines.COUNT_REMIND_AT), { m -> onChange(r.copy(times = listOf(toHhmm(m)))) })
            }
        }
    }
    SupplyFields(r, onChange)
    HealthFields(r, onChange)
    SectionTitle(stringResource(R.string.routine_icon))
    TileGroup {
        Tile { IconPicker(r.icon, { onChange(r.copy(icon = it)) }, used, stringResource(R.string.routine_icon), clearable = true) }
    }
    Spacer(Modifier.padding(bottom = 24.dp))
}

/** Voorraad: how much is left, its unit, what one tick-off uses (decimals), a pack and when to warn. As the PC's SupplyFields. */
@Composable
private fun SupplyFields(r: Routine, onChange: (Routine) -> Unit) {
    val s = r.supply
    fun set(next: Supply) = onChange(r.copy(supply = next))
    SectionTitle(stringResource(R.string.routine_supply))
    TileGroup {
        SwitchRow(stringResource(R.string.routine_supply_on), s != null, { on -> onChange(r.copy(supply = if (on) Supply(stock = Double.NaN) else null)) })
        if (s != null) {
            FormRow(Icons.Outlined.Inventory2) {
                DecimalField(requiredLabel(stringResource(R.string.routine_stock)), s.stock.takeIf { it.isFinite() }, { set(s.copy(stock = it ?: Double.NaN)) }, Modifier.weight(1f))
                Spacer(Modifier.width(16.dp))
                NamedField(stringResource(R.string.routine_unit), s.unit, { set(s.copy(unit = it.take(40))) }, Modifier.weight(1f), placeholder = stringResource(R.string.routine_unit_hint))
            }
            FormRow(null) {
                DecimalField(stringResource(R.string.routine_per_use), s.per, { set(s.copy(per = it ?: 1.0)) }, Modifier.weight(1f))
                Spacer(Modifier.width(16.dp))
                DecimalField(stringResource(R.string.routine_pack), s.pack, { set(s.copy(pack = it)) }, Modifier.weight(1f))
            }
            val warn = when {
                s.warnLeft != null -> "left"
                s.warnDays != null -> "days"
                else -> "none"
            }
            val warnNames = mapOf("none" to R.string.routine_warn_none, "left" to R.string.routine_warn_left, "days" to R.string.routine_warn_days)
            ConnectedRow(
                title = stringResource(R.string.routine_warn),
                options = warnNames.keys.toList(),
                optionLabel = { stringResource(warnNames.getValue(it)) },
                onChoose = { v -> set(s.copy(warnLeft = if (v == "left") s.warnLeft ?: 10.0 else null, warnDays = if (v == "days") s.warnDays ?: 7 else null)) },
                selected = warn,
            )
            when (warn) {
                "left" -> FormRow(null) { DecimalField(stringResource(R.string.routine_warn_left_n), s.warnLeft, { set(s.copy(warnLeft = it ?: 0.0)) }, Modifier.weight(1f)) }
                "days" -> Stepper(stringResource(R.string.routine_warn_days_n), s.warnDays ?: 7, 0..365) { set(s.copy(warnDays = it)) }
            }
        }
    }
}

/** A number field that takes decimals ("1,5" or "1.5"); [onChange] gets null while it is empty or not a number. */
@Composable
private fun DecimalField(label: String, value: Double?, onChange: (Double?) -> Unit, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf(value?.let { Routines.formatStock(it, java.util.Locale.ROOT).replace(",", "") } ?: "") }
    NamedField(
        label,
        text,
        { t ->
            text = t.filter { it.isDigit() || it == ',' || it == '.' }.take(10)
            onChange(text.replace(',', '.').toDoubleOrNull())
        },
        modifier,
        keyboardType = KeyboardType.Decimal,
    )
}

/** A text or number in a form's row: its name small above it, without a box (docs/ui-rules.md, "Android forms are flat rows"). */
@Composable
private fun NamedField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", keyboardType: KeyboardType = KeyboardType.Text) {
    val name = MaterialTheme.typography.bodySmall
    val above = with(LocalDensity.current) { name.lineHeight.toDp() } + 6.dp
    Box(modifier) {
        Text(label, Modifier.padding(top = 6.dp).clearAndSetSemantics {}, style = name, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        PlainField(value, onChange, placeholder, Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = keyboardType), label = label, inset = PaddingValues(top = above, bottom = 10.dp))
    }
}

/** A routine's supply on its page: what is left, about how many days that lasts, and Aangevuld. As the PC's SupplyCard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupplyCard(vm: PlannerViewModel, r: Routine) {
    val s = r.supply ?: return
    var other by remember { mutableStateOf(false) }
    val days = Routines.daysLeft(r)
    SectionTitle(stringResource(R.string.routine_supply))
    TileGroup {
        Tile {
            // What is left on top, the actions in a row under it, as on the PC (Wim, 2026-12-18:
            // Ander aantal hung indented under the text).
            Text(Routines.stockText(s, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]), style = MaterialTheme.typography.titleMedium)
            if (days != null) Text(pluralStringResource(R.plurals.routine_days_left, days, days), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (Routines.supplyLow(r)) Text(stringResource(R.string.routine_supply_low_short), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.pack != null) {
                    OutlinedButton(onClick = { vm.restockRoutine(r) }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.routine_restock, Routines.formatStock(s.pack, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])))
                    }
                }
                // Ander aantal: a number of its own instead of one pack (Wim, 2026-12-14).
                OutlinedButton(onClick = { other = true }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.routine_restock_other)) }
            }
        }
    }
    if (other) {
        var amount by remember { mutableStateOf<Double?>(null) }
        AlertDialog(
            onDismissRequest = { other = false },
            title = { Text(stringResource(R.string.routine_restock_other)) },
            text = { DecimalField(stringResource(R.string.routine_restock_amount), null, { amount = it }, Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = { amount?.let { vm.restockRoutine(r, it) }; other = false }, enabled = (amount ?: 0.0) > 0) {
                    Text(stringResource(R.string.routine_restock_add))
                }
            },
            dismissButton = { TextButton(onClick = { other = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** A whole number with − and + (Om de … dagen, Aantal keer). */
@Composable
private fun Stepper(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    FormRow(Icons.Outlined.CalendarMonth) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onChange((value - 1).coerceIn(range)) }, enabled = value > range.first) {
            Icon(Icons.Rounded.Remove, stringResource(R.string.routine_less, title))
        }
        Text(value.toString(), Modifier.widthIn(min = 32.dp).semantics { contentDescription = "$title: $value" }, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onChange((value + 1).coerceIn(range)) }, enabled = value < range.last) {
            Icon(Icons.Rounded.Add, stringResource(R.string.routine_more, title))
        }
    }
}

@Composable
private fun repeatName(k: String) = stringResource(
    when (k) {
        "days" -> R.string.routine_repeat_days
        "every" -> R.string.routine_repeat_every
        "count" -> R.string.routine_repeat_count
        else -> R.string.routine_repeat_daily
    },
)

@Composable
private fun periodName(k: String) = stringResource(
    when (k) {
        "week" -> R.string.routine_period_week
        "month" -> R.string.routine_period_month
        else -> R.string.routine_period_day
    },
)

/** What happened lately: the streak, the share done in 30 days, a 4-week grid and the last entries. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineStats(vm: PlannerViewModel, settings: PlannerSettings, r: Routine) {
    val state by vm.routines.collectAsState()
    val now = remember { vm.routineNow() }
    // The stats look back up to 120 days: the app loads only a few weeks until they are shown.
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.needRoutineHistory() }
    // This routine's rows, indexed once: the streak looks at up to 120 days.
    val logs = remember(state.logs, r.id) { to.wim.planner.data.model.RoutineLogList.of(Routines.logsOf(r, state.logs)) }
    val streak = Routines.streak(r, logs, now, settings.weekStart)
    val (done, total) = Routines.rate(r, logs, now, 30, settings.weekStart)
    val cells = Routines.grid(r, logs, now)
    val from = vm.routineHistoryFrom()
    val history = if (r.isCount) Routines.history(r, logs) else emptyList()
    val past = remember(logs, r, from) { if (r.isCount) emptyList() else Routines.pastOccurrences(r, logs, now, from) }
    val unit = if (r.isCount) r.period else "day"
    SectionTitle(stringResource(R.string.routine_history))
    TileGroup {
        Tile {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column {
                    Text(streak.toString(), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(
                            when (unit) {
                                "week" -> if (streak == 1) R.string.routine_streak_one_week else R.string.routine_streak_week
                                "month" -> if (streak == 1) R.string.routine_streak_one_month else R.string.routine_streak_month
                                else -> if (streak == 1) R.string.routine_streak_one_day else R.string.routine_streak_day
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column {
                    Text(if (total > 0) "${Math.round(done * 100.0 / total)}%" else "–", style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.routine_rate30), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.routine_last4), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.padding(top = 4.dp))
            FlowRow(maxItemsInEachRow = 7, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // The columns are days of the week, the last cell is today. Each cell names its own day to a screen reader.
                cells.take(7).forEach { c ->
                    Text(
                        Format.dayLetter(LocalDate.parse(c.day)),
                        Modifier.width(20.dp).clearAndSetSemantics {},
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                cells.forEach { c ->
                    val day = LocalDate.parse(c.day)
                    GridCell(c.state, "${Format.date(day)}: ${stringResource(dayStateName(c.state))}")
                }
            }
        }
        if (history.isEmpty() && past.isEmpty()) {
            Tile { Text(stringResource(R.string.routine_no_history), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        // A counted routine: how many times each day, with a bin; any other: each occurrence with its own status.
        history.forEach { l ->
            HistoryRow(l.day, l.time, l) {
                Text(stringResource(R.string.routine_times_done, l.count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (Routines.canDelete(l)) {
                    val label = stringResource(R.string.action_delete) + ": " + historyName(l.day, l.time)
                    IconTooltip(stringResource(R.string.action_delete)) {
                        IconButton(onClick = { vm.deleteRoutineEntry(r, l) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Outlined.Delete, contentDescription = label) }
                    }
                }
            }
        }
        past.forEach { m ->
            HistoryRow(m.day, m.time, m.log) {
                // What Health Connect ticked off stays as it was counted.
                if (m.log?.let(Routines::canDelete) == false) Text(stringResource(stateName(m.state)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else OccurrenceStatus(m, "missed", historyName(m.day, m.time)) { vm.changeRoutineEntry(m, it) }
            }
        }
    }
}

private fun historyName(day: String, time: String?): String = Format.dayMedium(LocalDate.parse(day)) + (time?.let { " · $it" } ?: "")

/** A line of a routine's history: the day and time, what Health Connect logged, and [end]. */
@Composable
private fun HistoryRow(day: String, time: String?, log: to.wim.planner.data.model.RoutineLog?, end: @Composable () -> Unit) {
    Tile {
        NameAndStatus({
            Column(it) {
                Text(historyName(day, time), style = MaterialTheme.typography.bodyLarge)
                // Only a tick from Health Connect says where it came from (Wim, 2026-12-18: "Zelf" said nothing).
                if (log != null && log.state == "done" && log.hc.isNotEmpty()) LogSource(log)
            }
        }, end)
    }
}

/** From this text size a date and its status no longer fit beside each other. */
private const val LARGE_TEXT = 1.3f

/** An occurrence's [name] with its status or buttons ([end]) beside it, or under it with a large text size. */
@Composable
private fun NameAndStatus(name: @Composable (Modifier) -> Unit, end: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale >= LARGE_TEXT) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        name(Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { end() }
    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        name(Modifier.weight(1f))
        end()
    }
}

private fun dayStateName(s: String): Int = when (s) {
    "none" -> R.string.routine_day_state_none
    "future" -> R.string.routine_day_state_future
    "done" -> R.string.routine_day_state_done
    "partial" -> R.string.routine_day_state_partial
    "skipped" -> R.string.routine_day_state_skipped
    "missed" -> R.string.routine_day_state_missed
    else -> R.string.routine_day_state_open
}

/** The icons the routines already have (the picker's "In gebruik"). */
@Composable
internal fun usedIcons(vm: PlannerViewModel): List<String> {
    val state by vm.routines.collectAsState()
    return remember(state.list) { IconSearch.used(state.list.map { it.icon }) }
}

/** Who ticked a log page off: Health Connect (with what it logged) or the person. */
@Composable
private fun LogSource(l: to.wim.planner.data.model.RoutineLog) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Rounded.Favorite, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
        val source = stringResource(R.string.hc_source)
        Text(if (l.label.isBlank()) source else "$source · ${l.label}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Marks "Nieuwe categorie" among the category choices. */
private const val NEW_CATEGORY = "\u0000new"

/** Project: which project's routine database a new routine goes into; only when there is more than one. */
@Composable
private fun SourceRow(vm: PlannerViewModel, r: Routine, onChange: (Routine) -> Unit) {
    val settings by vm.settings.collectAsState()
    val sources = remember(settings) { to.wim.planner.data.model.RoutineSources.of(settings).filter { it.source.ready } }
    if (sources.size < 2) return
    val chosen = sources.firstOrNull { it.source.key == r.source && it.project.id == r.projectId } ?: sources.first()
    val several = sources.groupBy { it.project.id }.filterValues { it.size > 1 }.keys
    ChoiceField(
        label = stringResource(R.string.field_project),
        value = chosen.project.name,
        options = sources,
        optionLabel = { if (it.project.id in several) "${it.project.name} \u00b7 ${it.source.dbTitle}" else it.project.name },
        onChoose = { onChange(r.copy(source = it.source.key, projectId = it.project.id)) },
        icon = Icons.Outlined.Folder,
    )
}

/**
 * Categorie (optional), as the PC's CategoryField: none, one of the categories in use, or a new
 * one typed in a small dialog.
 */
@Composable
private fun CategoryRow(vm: PlannerViewModel, value: String, onChange: (String) -> Unit) {
    val state by vm.routines.collectAsState()
    val cats = remember(state.list, value) { (Routines.categories(state.list, to.wim.planner.data.model.RoutineOrder.of(vm.settings.value)) + listOf(value)).filter { it.isNotEmpty() }.distinct() }
    var typing by remember { mutableStateOf(false) }
    val none = stringResource(R.string.routine_no_category)
    val newLabel = stringResource(R.string.routine_new_category)
    ChoiceField(
        label = stringResource(R.string.routine_category),
        value = value.ifEmpty { none },
        options = listOf("") + cats + NEW_CATEGORY,
        optionLabel = { when (it) { "" -> none; NEW_CATEGORY -> newLabel; else -> it } },
        onChoose = { if (it == NEW_CATEGORY) typing = true else onChange(it) },
        icon = Icons.AutoMirrored.Outlined.Label,
    )
    if (typing) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(newLabel) },
            text = {
                OutlinedTextField(text, { text = it.replace(",", " ") }, label = { Text(stringResource(R.string.routine_category)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = { onChange(text.trim().take(100)); typing = false }, shapes = ButtonDefaults.shapes(), enabled = text.isNotBlank()) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { typing = false }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
