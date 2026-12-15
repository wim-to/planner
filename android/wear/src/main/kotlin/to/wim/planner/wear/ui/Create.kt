package to.wim.planner.wear.ui

import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.edit
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimePicker
import androidx.wear.compose.material3.TimePickerType
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.wear.NewItem
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/**
 * What a new appointment or task holds while its form and its pickers are open. Kept by the app,
 * so a picker can change it and go back to the form. The calendar and task list chosen last are
 * remembered on this watch only.
 */
class Draft {
    var title by mutableStateOf("")
    var day by mutableStateOf<LocalDate?>(null)
    var time by mutableStateOf(LocalTime.of(9, 0))
    var minutes by mutableIntStateOf(NewItem.DEFAULT_MINUTES)
    var calendar by mutableStateOf<String?>(null)
    /** A new appointment's project ([to.wim.planner.watch.WatchOption.id]): it is then a block. */
    var project by mutableStateOf<String?>(null)
    var target by mutableStateOf<String?>(null)
    /** The title was asked for once when the form opened; cancelling it doesn't ask again. */
    var asked = false

    fun newEvent(context: Context, snapshot: WatchSnapshot?) {
        val (day, time) = NewItem.defaultStart(System.currentTimeMillis(), ZoneId.systemDefault())
        reset()
        this.day = day
        this.time = time
        calendar = NewItem.calendar(snapshot?.calendars.orEmpty(), prefs(context).getString(LAST_CALENDAR, null))?.id
    }

    fun newTask(context: Context, snapshot: WatchSnapshot?) {
        reset()
        target = NewItem.target(snapshot?.targets.orEmpty(), prefs(context).getString(LAST_TARGET, null))?.key
    }

    private fun reset() {
        title = ""
        day = null
        minutes = NewItem.DEFAULT_MINUTES
        calendar = null
        project = null
        target = null
        asked = false
    }

    /** After it was made: start from this calendar or task list next time. */
    fun remember(context: Context) {
        prefs(context).edit {
            calendar?.let { putString(LAST_CALENDAR, it) }
            target?.let { putString(LAST_TARGET, it) }
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private companion object {
        const val PREFS = "new_item"
        const val LAST_CALENDAR = "calendar"
        const val LAST_TARGET = "target"
    }
}

/** Wear OS's own input for a line of text: speech, the keyboard or handwriting, as the watch offers. */
@Composable
private fun rememberTitleInput(label: String, onText: (String) -> Unit): () -> Unit {
    val current by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val text = RemoteInput.getResultsFromIntent(data)?.getCharSequence(INPUT_KEY)?.toString()?.trim()
        if (!text.isNullOrEmpty()) current(text)
    }
    return {
        val input = RemoteInput.Builder(INPUT_KEY).setLabel(label).setAllowFreeFormInput(true).build()
        // The action and extra AndroidX's wear-input library (RemoteInputIntentHelper) sends; Wear OS answers it itself.
        val intent = Intent(ACTION_REMOTE_INPUT).putExtra(EXTRA_REMOTE_INPUTS, arrayOf(input))
        runCatching { launcher.launch(intent) }
    }
}

private const val INPUT_KEY = "title"
private const val ACTION_REMOTE_INPUT = "android.support.wearable.input.action.REMOTE_INPUT"
private const val EXTRA_REMOTE_INPUTS = "android.support.wearable.input.extra.REMOTE_INPUTS"

/** A form row as the phone's settings rows: what it is, and under it its current value. */
@Composable
private fun TransformingLazyColumnItemScope.FieldRow(icon: @Composable BoxScope.() -> Unit, label: String, value: String?, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = icon,
        secondaryLabel = value?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
}

/** A colour dot the size of a row's icon. */
@Composable
internal fun DotIcon(hex: String?) {
    Box(Modifier.size(ButtonDefaults.IconSize), contentAlignment = Alignment.Center) { Dot(hex, size = 12) }
}

@Composable
private fun CreateButton(enabled: Boolean, onClick: () -> Unit) {
    EdgeButton(onClick = onClick, enabled = enabled) {
        Text(stringResource(R.string.create))
    }
}

/** An appointment's length as the phone writes one, or "Hele dag". */
@Composable
private fun lengthLabel(minutes: Int): String =
    if (minutes == NewItem.ALL_DAY) stringResource(R.string.all_day) else WatchView.duration(minutes.toLong(), stringResource(R.string.hour_short))

/**
 * Nieuwe afspraak: the title (asked at once, spoken or typed), the project (optional: with one it
 * is a block, which the phone saves in the project's calendar), the day, the start, how long and
 * the calendar. Each starts as the phone's own form does: no project, the next whole hour, an hour
 * long, the calendar chosen last on this watch or else the phone's first. Maken sends it to the phone.
 */
@Composable
fun NewEventScreen(snapshot: WatchSnapshot?, draft: Draft, phone: Phone, open: (String) -> Unit, done: () -> Unit) {
    val ask = rememberTitleInput(stringResource(R.string.new_event)) { draft.title = it }
    LaunchedEffect(Unit) {
        if (!draft.asked && draft.title.isEmpty()) {
            draft.asked = true
            ask()
        }
    }
    val calendar = snapshot?.calendars.orEmpty().firstOrNull { it.id == draft.calendar }
    val project = snapshot?.projects.orEmpty().firstOrNull { it.id == draft.project }
    val day = draft.day
    val canCreate = draft.title.isNotBlank() && calendar != null && day != null && !phone.busy
    val context = LocalContext.current
    ListScreen(edge = {
        CreateButton(canCreate) {
            if (day == null || calendar == null) return@CreateButton
            val action = NewItem.event(WatchStore.newId(), draft.title, calendar.id, day, draft.time, draft.minutes, ZoneId.systemDefault(), project?.id)
            phone.create(action, R.string.done_event_created) {
                draft.remember(context)
                done()
            }
        }
    }) {
        header { stringResource(R.string.new_event) }
        item { FieldRow({ RowIcon(Icons.Outlined.Edit) }, stringResource(R.string.pick_title), draft.title.ifBlank { null }, ask) }
        if (snapshot?.projects.orEmpty().isNotEmpty()) {
            item { FieldRow({ DotIcon(project?.color) }, stringResource(R.string.pick_project), project?.name ?: stringResource(R.string.pick_no_project)) { open(Routes.PICK_EVENT_PROJECT) } }
        }
        item { FieldRow({ RowIcon(Icons.Outlined.CalendarToday) }, stringResource(R.string.pick_date), day?.let { dayHeader(it.toString()) }) { open(Routes.PICK_DAY) } }
        if (draft.minutes != NewItem.ALL_DAY) {
            item { FieldRow({ RowIcon(Icons.Outlined.Schedule) }, stringResource(R.string.pick_start), timeLabel(draft.time)) { open(Routes.PICK_TIME) } }
        }
        item { FieldRow({ RowIcon(Icons.Outlined.Timelapse) }, stringResource(R.string.pick_duration), lengthLabel(draft.minutes)) { open(Routes.PICK_LENGTH) } }
        // A block goes into its project's calendar on the phone.
        if (!NewItem.isBlock(project?.id, draft.minutes)) {
            item { FieldRow({ DotIcon(calendar?.color) }, stringResource(R.string.pick_calendar), calendar?.name) { open(Routes.PICK_CALENDAR) } }
        }
    }
}

/** A time of day in the phone's clock format. */
@Composable
private fun timeLabel(time: LocalTime): String =
    clock(LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

/**
 * Nieuwe taak: the title (asked at once), the project's database or list (the one chosen last on
 * this watch, else the phone's first) and a day. The phone makes it its deadline, or plans it for
 * that day where the list keeps only one date.
 */
@Composable
fun NewTaskScreen(snapshot: WatchSnapshot?, draft: Draft, phone: Phone, open: (String) -> Unit, done: () -> Unit) {
    val ask = rememberTitleInput(stringResource(R.string.new_task)) { draft.title = it }
    LaunchedEffect(Unit) {
        if (!draft.asked && draft.title.isEmpty()) {
            draft.asked = true
            ask()
        }
    }
    val target = snapshot?.targets.orEmpty().firstOrNull { it.key == draft.target }
    val canCreate = draft.title.isNotBlank() && target != null && !phone.busy
    val context = LocalContext.current
    ListScreen(edge = {
        CreateButton(canCreate) {
            if (target == null) return@CreateButton
            phone.create(NewItem.task(WatchStore.newId(), draft.title, target, draft.day), R.string.done_task_created) {
                draft.remember(context)
                done()
            }
        }
    }) {
        header { stringResource(R.string.new_task) }
        item { FieldRow({ RowIcon(Icons.Outlined.Edit) }, stringResource(R.string.pick_title), draft.title.ifBlank { null }, ask) }
        item {
            FieldRow({ DotIcon(target?.color) }, stringResource(R.string.pick_project), target?.let { t -> listOfNotNull(t.name, t.list).joinToString(" · ") }) { open(Routes.PICK_TARGET) }
        }
        item {
            FieldRow({ RowIcon(Icons.Outlined.CalendarToday) }, stringResource(R.string.pick_date), draft.day?.let { dayHeader(it.toString()) } ?: stringResource(R.string.pick_no_date)) { open(Routes.PICK_DAY) }
        }
    }
}

/** One choice in a picker: the chosen one filled and with a check, the others tonal. */
@Composable
internal fun TransformingLazyColumnItemScope.Choice(label: String, chosen: Boolean, secondary: String? = null, icon: (@Composable BoxScope.() -> Unit)? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = fit(),
        transformation = morph(),
        colors = if (chosen) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        icon = icon ?: checkIcon(chosen),
        secondaryLabel = secondary?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

private fun checkIcon(chosen: Boolean): (@Composable BoxScope.() -> Unit)? = if (chosen) CheckIcon else null

private val CheckIcon: @Composable BoxScope.() -> Unit = { RowIcon(Icons.Outlined.Check) }

/** The day: today and the next two weeks; for a task also no date at all. */
@Composable
fun PickDayScreen(draft: Draft, task: Boolean, back: () -> Unit) {
    val today = LocalDate.now(ZoneId.systemDefault())
    ListScreen {
        header { stringResource(R.string.pick_date) }
        if (task) {
            item { Choice(stringResource(R.string.pick_no_date), draft.day == null) { draft.day = null; back() } }
        }
        NewItem.days(today).forEach { day ->
            item { Choice(dayHeader(day.toString()), draft.day == day) { draft.day = day; back() } }
        }
    }
}

/** The start, on Wear OS's own time picker in the phone's clock format. */
@Composable
fun PickTimeScreen(draft: Draft, back: () -> Unit) {
    TimePicker(
        initialTime = draft.time,
        onTimePicked = { draft.time = it; back() },
        timePickerType = if (LocalTimeFormat.current == "12h") TimePickerType.HoursMinutesAmPm12H else TimePickerType.HoursMinutes24H,
    )
}

@Composable
fun PickLengthScreen(draft: Draft, back: () -> Unit) {
    ListScreen {
        header { stringResource(R.string.pick_duration) }
        (NewItem.DURATIONS + NewItem.ALL_DAY).forEach { minutes ->
            item { Choice(lengthLabel(minutes), draft.minutes == minutes) { draft.minutes = minutes; back() } }
        }
    }
}

@Composable
fun PickCalendarScreen(snapshot: WatchSnapshot?, draft: Draft, back: () -> Unit) {
    ListScreen {
        header { stringResource(R.string.pick_calendar) }
        snapshot?.calendars.orEmpty().forEach { cal ->
            item { Choice(cal.name, draft.calendar == cal.id, icon = { DotIcon(cal.color) }) { draft.calendar = cal.id; back() } }
        }
    }
}

/** A new appointment's project: none, or one of the phone's projects (it is then a block). */
@Composable
fun PickEventProjectScreen(snapshot: WatchSnapshot?, draft: Draft, back: () -> Unit) {
    ListScreen {
        header { stringResource(R.string.pick_project) }
        item { Choice(stringResource(R.string.pick_no_project), draft.project == null) { draft.project = null; back() } }
        snapshot?.projects.orEmpty().forEach { p ->
            item { Choice(p.name, draft.project == p.id, icon = { DotIcon(p.color) }) { draft.project = p.id; back() } }
        }
    }
}

@Composable
fun PickTargetScreen(snapshot: WatchSnapshot?, draft: Draft, back: () -> Unit) {
    ListScreen {
        header { stringResource(R.string.pick_project) }
        snapshot?.targets.orEmpty().forEach { t ->
            item { Choice(t.name, draft.target == t.key, secondary = t.list, icon = { DotIcon(t.color) }) { draft.target = t.key; back() } }
        }
    }
}
