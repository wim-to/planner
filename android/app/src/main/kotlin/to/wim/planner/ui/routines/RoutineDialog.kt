package to.wim.planner.ui.routines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.PlannerSettings
import to.wim.planner.data.model.Routine
import to.wim.planner.data.model.Routines
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.AddRow
import to.wim.planner.ui.components.ChoiceRow
import to.wim.planner.ui.components.ConfirmDialog
import to.wim.planner.ui.components.DateText
import to.wim.planner.ui.components.FormRow
import to.wim.planner.ui.components.FullScreenDialog
import to.wim.planner.ui.components.PanelAction
import to.wim.planner.ui.components.PlainField
import to.wim.planner.ui.components.SectionTitle
import to.wim.planner.ui.components.SwitchRow
import to.wim.planner.ui.components.Tile
import to.wim.planner.ui.components.TileGroup
import to.wim.planner.ui.components.TimeText
import to.wim.planner.ui.components.requiredLabel
import to.wim.planner.viewmodel.PlannerViewModel
import to.wim.planner.watch.RoutineIcons
import java.time.LocalDate

/** A new routine can be saved once it has a name, and "Bepaalde dagen" at least one day. */
internal fun routineValid(r: Routine): Boolean = r.name.isNotBlank() && (r.repeat != "days" || r.days.isNotEmpty())

/**
 * A routine's form, new ([id] null) or existing: as the PC's RoutinePanel / NewRoutineForm. An
 * existing one shows what happened lately first, and has Pauzeren / Hervatten and Verwijderen
 * (which asks first: the whole history goes too).
 */
@Composable
fun RoutineDialog(vm: PlannerViewModel, settings: PlannerSettings, id: String?, onDismiss: () -> Unit) {
    val state by vm.routines.collectAsState()
    val stored = id?.let { k -> state.list.firstOrNull { it.id == k } }
    val start = remember(id) { stored ?: Routine(times = listOf("08:00")) }
    var r by remember(id) { mutableStateOf(start) }
    var saving by remember { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    if (id != null && stored == null) {
        // Deleted elsewhere (or just now): nothing left to show.
        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val dirty = Routines.normalize(r) != Routines.normalize(start)
    FullScreenDialog(
        title = "",
        confirm = stringResource(if (id == null) R.string.action_create else R.string.action_save),
        confirmEnabled = routineValid(r) && !saving && (id == null || dirty),
        dirty = dirty,
        saving = saving,
        onDismiss = onDismiss,
        onConfirm = {
            saving = true
            vm.saveRoutine(r.copy(name = r.name.trim())) { saved ->
                saving = false
                if (saved != null) onDismiss()
            }
        },
        onDelete = if (stored != null) ({ askDelete = true }) else null,
        deleteLabel = stringResource(R.string.action_delete),
        secondary = stored?.let { s ->
            PanelAction(stringResource(if (s.paused) R.string.routine_resume else R.string.routine_pause), enabled = !saving) {
                vm.setRoutinePaused(s, !s.paused)
                r = r.copy(paused = !s.paused)
            }
        },
    ) {
        Column {
            PlainField(
                r.name,
                { r = r.copy(name = it) },
                requiredLabel(stringResource(R.string.routine_name)),
                Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                style = MaterialTheme.typography.headlineSmall,
            )
            if (stored != null) RoutineStats(vm, settings, stored)
            RoutineFields(r) { r = it }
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

private fun toMinute(hhmm: String) = hhmm.take(2).toIntOrNull()?.times(60)?.plus(hhmm.substring(3).toIntOrNull() ?: 0) ?: 480

private fun toHhmm(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

/** The fields of a routine (everything but its name), in cards as the PC's RoutineFields. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineFields(r: Routine, onChange: (Routine) -> Unit) {
    SectionTitle(stringResource(R.string.routine_repeat_title))
    TileGroup {
        ChoiceRow(
            title = stringResource(R.string.routine_repeat_label),
            value = repeatName(r.repeat),
            options = Routines.REPEATS,
            optionLabel = { repeatName(it) },
            onChoose = { v -> onChange(r.copy(repeat = v, days = if (v == "days" && r.days.isEmpty()) listOf(1, 2, 3, 4, 5) else r.days)) },
            selected = r.repeat,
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
                ChoiceRow(
                    title = stringResource(R.string.routine_per),
                    value = periodName(r.period),
                    options = Routines.PERIODS,
                    optionLabel = { periodName(it) },
                    onChoose = { onChange(r.copy(period = it)) },
                    selected = r.period,
                )
            }
        }
    }
    if (r.repeat != "count") {
        SectionTitle(stringResource(R.string.routine_times))
        TileGroup {
            val label = stringResource(R.string.routine_time)
            r.times.forEachIndexed { i, tm ->
                FormRow(Icons.Outlined.Schedule) {
                    TimeText(label, toMinute(tm), { m -> onChange(r.copy(times = r.times.mapIndexed { j, x -> if (j == i) toHhmm(m) else x })) }, Modifier.weight(1f))
                    IconButton(onClick = { onChange(r.copy(times = r.times.filterIndexed { j, _ -> j != i })) }) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.routine_remove_time))
                    }
                }
            }
            if (r.times.isEmpty()) {
                Tile { Text(stringResource(R.string.routine_no_times), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            AddRow(stringResource(R.string.routine_add_time)) { onChange(r.copy(times = r.times + (r.times.lastOrNull() ?: "08:00"))) }
            if (r.times.isNotEmpty()) {
                SwitchRow(stringResource(R.string.routine_always), r.always, { onChange(r.copy(always = it)) }, subtitle = stringResource(R.string.routine_always_hint))
            }
        }
    }
    SectionTitle(stringResource(R.string.routine_remind_title))
    TileGroup {
        SwitchRow(stringResource(R.string.routine_remind), r.remind, { onChange(r.copy(remind = it)) })
        if (r.repeat != "count") {
            SwitchRow(stringResource(R.string.routine_keep), r.keep, { onChange(r.copy(keep = it)) }, subtitle = stringResource(R.string.routine_keep_hint), enabled = r.remind)
        }
    }
    SectionTitle(stringResource(R.string.routine_icon))
    TileGroup {
        Tile {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Routines.ICONS.forEach { k ->
                    val name = stringResource(iconName(k))
                    FilledIconToggleButton(
                        checked = r.icon == k,
                        onCheckedChange = { onChange(r.copy(icon = if (r.icon == k) "" else k)) },
                        modifier = Modifier.semantics { contentDescription = name },
                    ) { Icon(RoutineIcons.of(k), null) }
                }
            }
        }
    }
    Spacer(Modifier.padding(bottom = 24.dp))
}

/** A whole number with − and + (Om de … dagen, Aantal keer). */
@Composable
private fun Stepper(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    FormRow(Icons.Outlined.CalendarMonth) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = { onChange((value - 1).coerceIn(range)) }, enabled = value > range.first) {
            Icon(Icons.Rounded.Remove, stringResource(R.string.routine_less, title))
        }
        Text(value.toString(), Modifier.width(32.dp).semantics { contentDescription = "$title: $value" }, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconButton(onClick = { onChange((value + 1).coerceIn(range)) }, enabled = value < range.last) {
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

/** The name of icon [k], read out instead of the icon. */
fun iconName(k: String): Int = when (k) {
    "pill" -> R.string.routine_icon_pill
    "drop" -> R.string.routine_icon_drop
    "health" -> R.string.routine_icon_health
    "fitness" -> R.string.routine_icon_fitness
    "run" -> R.string.routine_icon_run
    "food" -> R.string.routine_icon_food
    "bed" -> R.string.routine_icon_bed
    "moon" -> R.string.routine_icon_moon
    "plant" -> R.string.routine_icon_plant
    "leaf" -> R.string.routine_icon_leaf
    "pets" -> R.string.routine_icon_pets
    "broom" -> R.string.routine_icon_broom
    "trash" -> R.string.routine_icon_trash
    "recycle" -> R.string.routine_icon_recycle
    "book" -> R.string.routine_icon_book
    "money" -> R.string.routine_icon_money
    "save" -> R.string.routine_icon_save
    "car" -> R.string.routine_icon_car
    "heart" -> R.string.routine_icon_heart
    "star" -> R.string.routine_icon_star
    "people" -> R.string.routine_icon_people
    "music" -> R.string.routine_icon_music
    "event" -> R.string.routine_icon_event
    else -> R.string.routine_icon_repeat
}

/** What happened lately: the streak, the share done in 30 days, a 4-week grid and the last entries. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineStats(vm: PlannerViewModel, settings: PlannerSettings, r: Routine) {
    val state by vm.routines.collectAsState()
    val now = remember { vm.routineNow() }
    val logs = state.logs
    val streak = Routines.streak(r, logs, now, settings.weekStart)
    val (done, total) = Routines.rate(r, logs, now, 30, settings.weekStart)
    val cells = Routines.grid(r, logs, now)
    val history = logs.filter { it.routine == r.key && it.state != "planned" }.take(8)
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
                cells.forEach { c ->
                    val day = LocalDate.parse(c.day)
                    GridCell(c.state, "${Format.date(day)}: ${stringResource(dayStateName(c.state))}")
                }
            }
        }
        if (history.isEmpty()) {
            Tile { Text(stringResource(R.string.routine_no_history), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            history.forEach { l ->
                Tile {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Format.date(LocalDate.parse(l.day)) + (l.time?.let { " · $it" } ?: ""), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (r.isCount) stringResource(R.string.routine_times_done, l.count) else stringResource(stateName(l.state)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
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
