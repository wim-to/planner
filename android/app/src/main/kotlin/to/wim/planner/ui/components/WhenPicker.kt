package to.wim.planner.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import to.wim.planner.R
import to.wim.planner.data.model.PlanFields
import to.wim.planner.data.model.PlanForm
import to.wim.planner.ui.Format
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private const val DAY_END = 24 * 60

/** The part of [WhenPickerDialog] on screen. */
private enum class WhenPart { DAY, START, END }

/**
 * "Za 6 dec, 10:00–11:00": a day with its optional start and end, as the Wanneer rows show it. One
 * that ends on a later day names that day too: "Za 6 dec – ma 8 dec", "Za 6 dec, 23:00 – zo 7 dec, 01:00".
 * [noEnd]: the end is not shown (a service that keeps only a start).
 */
fun whenText(f: PlanFields, empty: String, noEnd: Boolean = false): String {
    val day = f.day ?: return empty
    val last = f.lastDay?.takeIf { !noEnd }?.let { " – " + Format.dayMedium(it) } ?: ""
    val start = f.start ?: return Format.dayMedium(day) + last
    if (last.isNotEmpty() && f.end != null) return Format.dayMedium(day) + ", " + Format.minuteLabel(start) + last + ", " + Format.minuteLabel(f.end % DAY_END)
    val end = f.end?.takeIf { !noEnd }?.let { "–" + Format.minuteLabel(it % DAY_END) } ?: ""
    return Format.dayMedium(day) + ", " + Format.minuteLabel(start) + end
}

/**
 * What a timer asks of [WhenPickerDialog] (Wim, 2026-12-06: timers pick their day and times the
 * same way as tasks): [dayRequired]/[startRequired]/[endRequired] hide the button that takes
 * that part away; [noEnd] names the button that does take the end away ("Geen einde" by
 * default); [defaultStart]/[defaultEnd] are the times a new start or end begins at (minutes);
 * [maxDay] is the last day that can be picked; [endNextDay]: an end before the start means the
 * next day (a running timer's stop time), so it is not refused.
 */
data class WhenRules(
    val dayRequired: Boolean = false,
    val startRequired: Boolean = false,
    val endRequired: Boolean = false,
    val noEnd: String? = null,
    val defaultStart: Int = 9 * 60,
    val defaultEnd: Int? = null,
    val maxDay: LocalDate? = null,
    val endNextDay: Boolean = false,
) {
    /** The fields may be picked: an end after the start, unless it may be on the next day. */
    fun valid(f: PlanFields): Boolean = endNextDay || PlanForm.valid(f)
}

/**
 * One compact row for a day with an optional time (Wim, 2026-12-05: the Wanneer card took too much
 * room): the label and a button with the day and times that opens [WhenPickerDialog]; that
 * dialog's [clearLabel] button clears it (Wim, 2026-12-05: no cross next to the button). [withStart]/[withEnd]: whether the picker offers a start and an end.
 */
@Composable
fun WhenRow(
    label: String?,
    f: PlanFields,
    empty: String,
    clearLabel: String,
    withStart: Boolean,
    withEnd: Boolean,
    noStart: String,
    onPick: (PlanFields) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    noEnd: Boolean = false,
    today: LocalDate = LocalDate.now(),
    rules: WhenRules = WhenRules(),
    /** Opens the picker at once: the calendar button (Inplannen) on a task or routine row. */
    startOpen: Boolean = false,
) {
    var open by remember { mutableStateOf(startOpen) }
    val text = whenText(f, empty, noEnd)
    // The value as text at the end of the row, as every date and time in a form (docs/ui-rules.md).
    val button: @Composable () -> Unit = {
        Box(
            Modifier.heightIn(min = 48.dp).clickable(onClickLabel = label) { open = true }.padding(start = if (label == null) 0.dp else 8.dp).semantics { contentDescription = if (label == null) text else "$label: $text" },
            contentAlignment = if (label == null) Alignment.CenterStart else Alignment.CenterEnd,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (f.day == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (label == null) {
        // No label: the value itself at the start of the row, as an appointment's date and times
        // (Wim, 2026-12-06: no question-word labels such as "Wanneer").
        Row(modifier, verticalAlignment = Alignment.CenterVertically) { button() }
    } else if (LocalDensity.current.fontScale > LARGE_TEXT) {
        // With large text the label gets a line of its own above the button, instead of being cut to "Deadli…".
        Column(modifier) {
            Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                button()
            }
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            button()
        }
    }
    if (open) {
        WhenPickerDialog(f, withStart, withEnd && !noEnd, noStart, today, onPick = onPick, onDismiss = { open = false }, clear = if (f.day != null && !rules.dayRequired) clearLabel to onClear else null, rules = rules)
    }
}

/**
 * The day and its times in one picker (Wim, 2026-12-05): segmented tabs for the day, the start and
 * (for a planning) the end, each showing its value, with Material's date picker or time dial below.
 * Choosing the start or end tab sets that time (a start keeps the planning's length, PlanForm); the
 * button on the left of the action row takes it away again ([noStart]: "Hele dag" for a planning, "Geen" for a
 * deadline; "Geen einde" for the end). OK applies everything at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhenPickerDialog(
    initial: PlanFields,
    withStart: Boolean,
    withEnd: Boolean,
    noStart: String,
    today: LocalDate,
    onPick: (PlanFields) -> Unit,
    onDismiss: () -> Unit,
    clear: Pair<String, () -> Unit>? = null,
    rules: WhenRules = WhenRules(),
) {
    HideKeyboard()
    var f by remember { mutableStateOf(initial.copy(day = initial.day ?: today)) }
    var part by remember { mutableStateOf(WhenPart.DAY) }
    // The picker takes its first weekday from the locale; the "fw" keyword sets Planner's own.
    val base = LocalConfiguration.current.locales[0]
    val weekStart = LocalWeekStart.current
    val locale = remember(base, weekStart) {
        Locale.Builder().setLocale(base).setUnicodeLocaleKeyword("fw", FIRST_WEEKDAY[(weekStart - 1).coerceIn(0, 6)]).build()
    }
    val dateState = remember(locale) {
        DatePickerState(
            locale = locale,
            initialSelectedDateMillis = f.day!!.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = rules.maxDay?.let { last ->
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(last)
                    override fun isSelectableYear(year: Int) = year <= last.year
                }
            } ?: DatePickerDefaults.AllDates,
        )
    }
    LaunchedEffect(dateState.selectedDateMillis) {
        dateState.selectedDateMillis?.let { ms -> f = f.copy(day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
    }
    val parts = listOfNotNull(WhenPart.DAY, WhenPart.START.takeIf { withStart }, WhenPart.END.takeIf { withStart && withEnd && f.start != null })
    val select = { p: WhenPart ->
        if (p == WhenPart.START && f.start == null) f = PlanForm.withStart(f, rules.defaultStart)
        if (p == WhenPart.END && f.end == null) f.start?.let { s -> f = f.copy(end = rules.defaultEnd ?: (s + PlanForm.DEFAULT_MINUTES).coerceAtMost(DAY_END)) }
        part = p
    }
    val valid = rules.valid(f)
    // On a time tab the button that takes the time away again sits left in the action row, as
    // Material's dialogs place a third action, instead of under the dial where it got cut off.
    // On the day tab: take the whole date away ("Verwijderen"), for a date that is set.
    val clearAction: Pair<String, () -> Unit>? = when (part) {
        WhenPart.DAY -> clear?.let { (label, action) -> label to { action(); onDismiss() } }
        WhenPart.START -> if (rules.startRequired) null else noStart to {
            f = PlanForm.withStart(f, null)
            part = WhenPart.DAY
        }
        WhenPart.END -> if (rules.endRequired) null else (rules.noEnd ?: stringResource(R.string.no_end)) to {
            f = PlanForm.withEnd(f, null)
            part = WhenPart.START
        }
    }
    BasicAlertDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            // Material's date picker needs its full width; the height follows the window, and the
            // content scrolls above a fixed action row on a short screen or with large text.
            Modifier.requiredWidth(DialogWidth).padding(vertical = 24.dp),
            shape = DatePickerDefaults.shape,
            color = DatePickerDefaults.colors().containerColor,
            tonalElevation = DatePickerDefaults.TonalElevation,
        ) {
            Column {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WhenPickerContent(f, part, parts, valid, rules.noEnd ?: stringResource(R.string.no_end), dateState, select = select, onChange = { f = it })
                }
                WhenActions(
                    clear = clearAction,
                    valid = valid,
                    onCancel = onDismiss,
                    onOk = {
                        onPick(f)
                        onDismiss()
                    },
                )
            }
        }
    }
}

/**
 * A date picker's colours, as the calendar marks its days (Wim, 2026-12-29): the chosen day in a soft circle, today chosen in
 * the primary one. Material's picker can't fill today while another day is chosen; it keeps its primary ring.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun dayMarkColors(state: DatePickerState): DatePickerColors {
    val today = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val scheme = MaterialTheme.colorScheme
    return if (state.selectedDateMillis == today) DatePickerDefaults.colors()
    else DatePickerDefaults.colors(selectedDayContainerColor = scheme.primaryContainer, selectedDayContentColor = scheme.onPrimaryContainer)
}

/** Text scaled up more than this (Android's font size setting) counts as large. */
private const val LARGE_TEXT = 1.3f

/** Material's date picker dialog width. */
private val DialogWidth = 360.dp

/** Cancel and OK on the right; [clear] ("Hele dag", "Geen einde") on the left, on its own line when the text is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhenActions(clear: Pair<String, () -> Unit>?, valid: Boolean, onCancel: () -> Unit, onOk: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (clear != null) {
            TextButton(onClick = clear.second, shapes = ButtonDefaults.shapes()) { Text(clear.first) }
            Spacer(Modifier.weight(1f))
        }
        TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_cancel)) }
        TextButton(onClick = onOk, shapes = ButtonDefaults.shapes(), enabled = valid) { Text(stringResource(R.string.action_ok)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhenPickerContent(
    f: PlanFields,
    part: WhenPart,
    parts: List<WhenPart>,
    valid: Boolean,
    noEnd: String,
    dateState: DatePickerState,
    select: (WhenPart) -> Unit,
    onChange: (PlanFields) -> Unit,
) {
    if (parts.size > 1) {
        // Without a start the tab invites one ("Tijd toevoegen"): "Hele dag" there read as a state,
        // not as the way to pick an hour (AI testers, 2026-12-11). [noStart] stays the button that clears it.
        val addTime = stringResource(R.string.add_time)
        ConnectedChoice(
            options = parts,
            selected = part,
            optionLabel = { p ->
                when (p) {
                    WhenPart.DAY -> Format.dayMedium(f.day!!)
                    WhenPart.START -> f.start?.let(Format::minuteLabel) ?: addTime
                    WhenPart.END -> f.end?.let { Format.minuteLabel(it % DAY_END) } ?: noEnd
                }
            },
            onChoose = select,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )
        // The end tab only while there is a start; an end that is not after the start can't be saved.
        if (!valid) ErrorText(stringResource(R.string.error_end_before_start), Modifier.padding(top = 8.dp))
    }
    when (part) {
        WhenPart.DAY -> DatePicker(dateState, title = null, headline = null, showModeToggle = false, colors = dayMarkColors(dateState))
        WhenPart.START -> key(WhenPart.START) {
            val m = f.start ?: (9 * 60)
            val ts = rememberTimePickerState(m / 60, m % 60, is24Hour = Format.timeFormat != "12h")
            LaunchedEffect(ts.hour, ts.minute) {
                val v = ts.hour * 60 + ts.minute
                if (f.start != null && v != f.start) onChange(PlanForm.withStart(f, v))
            }
            // Vertical also in landscape: the side-by-side layout is wider than this dialog (AI testers, 2026-12-11).
            TimePicker(ts, Modifier.padding(top = 16.dp), layoutType = TimePickerLayoutType.Vertical)
        }
        WhenPart.END -> key(WhenPart.END) {
            val m = (f.end ?: DAY_END) % DAY_END
            val ts = rememberTimePickerState(m / 60, m % 60, is24Hour = Format.timeFormat != "12h")
            LaunchedEffect(ts.hour, ts.minute) {
                val v = (ts.hour * 60 + ts.minute).let { if (it == 0) DAY_END else it }
                if (f.end != null && v != f.end) onChange(PlanForm.withEnd(f, v))
            }
            TimePicker(ts, Modifier.padding(top = 16.dp), layoutType = TimePickerLayoutType.Vertical)
        }
    }
}

/**
 * The day and times of a timer or time entry: one row without a label (the value says what it is,
 * as an appointment's date and times) and the same picker as a task's
 * planning and an appointment (Wim, 2026-12-06). The day and start are always there; [end] is
 * required for a logged entry ([endRequired]), optional for a new timer (none = it runs) and the
 * stop time of a running timer ([noEnd] names the button that clears it, [endNextDay]: an end
 * before the start is the next day). [maxDay]: the last day that can be picked. Without [withEnd]
 * (a running Toggl timer) only the day and start are picked.
 */
@Composable
fun TimerWhenRow(
    day: LocalDate,
    start: Int,
    end: Int?,
    today: LocalDate,
    onPick: (day: LocalDate, start: Int, end: Int?) -> Unit,
    modifier: Modifier = Modifier,
    endRequired: Boolean = false,
    noEnd: String? = null,
    defaultEnd: Int? = null,
    endNextDay: Boolean = false,
    maxDay: LocalDate? = today,
    withEnd: Boolean = true,
) {
    WhenRow(
        null,
        PlanFields(day, start, end),
        empty = "",
        clearLabel = "",
        withStart = true,
        withEnd = withEnd,
        noStart = "",
        onPick = { p -> onPick(p.day ?: day, p.start ?: start, p.end) },
        onClear = {},
        modifier = modifier,
        today = today,
        rules = WhenRules(dayRequired = true, startRequired = true, endRequired = endRequired, noEnd = noEnd, defaultStart = start, defaultEnd = defaultEnd, maxDay = maxDay, endNextDay = endNextDay),
    )
}
