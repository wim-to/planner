package to.wim.planner.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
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
 * "Za 6 dec, 10:00–11:00": a day with its optional start and end, as the Wanneer rows show it.
 * [noEnd]: the end is not shown (a service that keeps only a start).
 */
fun whenText(f: PlanFields, empty: String, noEnd: Boolean = false): String {
    val day = f.day ?: return empty
    val start = f.start ?: return Format.dayMedium(day)
    val end = f.end?.takeIf { !noEnd }?.let { "–" + Format.minuteLabel(it % DAY_END) } ?: ""
    return Format.dayMedium(day) + ", " + Format.minuteLabel(start) + end
}

/**
 * One compact row for a day with an optional time (Wim, 2026-12-05: the Wanneer card took too much
 * room): the label and a button with the day and times that opens [WhenPickerDialog]; that
 * dialog's [clearLabel] button clears it (Wim, 2026-12-05: no cross next to the button). [withStart]/[withEnd]: whether the picker offers a start and an end.
 */
@Composable
fun WhenRow(
    label: String,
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
) {
    var open by remember { mutableStateOf(false) }
    val text = whenText(f, empty, noEnd)
    val button: @Composable () -> Unit = {
        OutlinedButton(
            onClick = { open = true },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 16.dp),
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$label: $text" },
        ) {
            Icon(Icons.Outlined.Event, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (LocalDensity.current.fontScale > LARGE_TEXT) {
        // With large text the label gets a line of its own above the button, instead of being cut to "Deadli…".
        Column(modifier) {
            Text(label, Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                button()
            }
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            button()
        }
    }
    if (open) {
        WhenPickerDialog(f, withStart, withEnd && !noEnd, noStart, today, onPick = onPick, onDismiss = { open = false }, clear = if (f.day != null) clearLabel to onClear else null)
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
) {
    var f by remember { mutableStateOf(initial.copy(day = initial.day ?: today)) }
    var part by remember { mutableStateOf(WhenPart.DAY) }
    // The picker takes its first weekday from the locale; the "fw" keyword sets Planner's own.
    val base = LocalConfiguration.current.locales[0]
    val weekStart = LocalWeekStart.current
    val locale = remember(base, weekStart) {
        Locale.Builder().setLocale(base).setUnicodeLocaleKeyword("fw", FIRST_WEEKDAY[(weekStart - 1).coerceIn(0, 6)]).build()
    }
    val dateState = remember(locale) {
        DatePickerState(locale = locale, initialSelectedDateMillis = f.day!!.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    }
    LaunchedEffect(dateState.selectedDateMillis) {
        dateState.selectedDateMillis?.let { ms -> f = f.copy(day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
    }
    val parts = listOfNotNull(WhenPart.DAY, WhenPart.START.takeIf { withStart }, WhenPart.END.takeIf { withStart && withEnd && f.start != null })
    val select = { p: WhenPart ->
        if (p == WhenPart.START && f.start == null) f = PlanForm.withStart(f, 9 * 60)
        if (p == WhenPart.END && f.end == null) f.start?.let { s -> f = f.copy(end = (s + PlanForm.DEFAULT_MINUTES).coerceAtMost(DAY_END)) }
        part = p
    }
    val valid = PlanForm.valid(f)
    // On a time tab the button that takes the time away again sits left in the action row, as
    // Material's dialogs place a third action, instead of under the dial where it got cut off.
    // On the day tab: take the whole date away ("Verwijderen"), for a date that is set.
    val clearAction: Pair<String, () -> Unit>? = when (part) {
        WhenPart.DAY -> clear?.let { (label, action) -> label to { action(); onDismiss() } }
        WhenPart.START -> noStart to {
            f = PlanForm.withStart(f, null)
            part = WhenPart.DAY
        }
        WhenPart.END -> stringResource(R.string.no_end) to {
            f = f.copy(end = null)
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
                    WhenPickerContent(f, part, parts, valid, noStart, dateState, select = select, onChange = { f = it })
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
            TextButton(onClick = clear.second) { Text(clear.first) }
            Spacer(Modifier.weight(1f))
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        TextButton(onClick = onOk, enabled = valid) { Text(stringResource(R.string.action_ok)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhenPickerContent(
    f: PlanFields,
    part: WhenPart,
    parts: List<WhenPart>,
    valid: Boolean,
    noStart: String,
    dateState: DatePickerState,
    select: (WhenPart) -> Unit,
    onChange: (PlanFields) -> Unit,
) {
    if (parts.size > 1) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            parts.forEachIndexed { i, p ->
                val text = when (p) {
                    WhenPart.DAY -> Format.dayMedium(f.day!!)
                    WhenPart.START -> f.start?.let(Format::minuteLabel) ?: noStart
                    WhenPart.END -> f.end?.let { Format.minuteLabel(it % DAY_END) } ?: stringResource(R.string.no_end)
                }
                SegmentedButton(
                    selected = part == p,
                    onClick = { select(p) },
                    shape = SegmentedButtonDefaults.itemShape(i, parts.size),
                    icon = {},
                    label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        // The end tab only while there is a start; an end that is not after the start can't be saved.
        if (!valid) ErrorText(stringResource(R.string.error_end_before_start), Modifier.padding(top = 8.dp))
    }
    when (part) {
        WhenPart.DAY -> DatePicker(dateState, title = null, headline = null, showModeToggle = false)
        WhenPart.START -> key(WhenPart.START) {
            val m = f.start ?: (9 * 60)
            val ts = rememberTimePickerState(m / 60, m % 60, is24Hour = Format.timeFormat != "12h")
            LaunchedEffect(ts.hour, ts.minute) {
                val v = ts.hour * 60 + ts.minute
                if (f.start != null && v != f.start) onChange(PlanForm.withStart(f, v))
            }
            TimePicker(ts, Modifier.padding(top = 16.dp))
        }
        WhenPart.END -> key(WhenPart.END) {
            val m = (f.end ?: DAY_END) % DAY_END
            val ts = rememberTimePickerState(m / 60, m % 60, is24Hour = Format.timeFormat != "12h")
            LaunchedEffect(ts.hour, ts.minute) {
                val v = (ts.hour * 60 + ts.minute).let { if (it == 0) DAY_END else it }
                if (f.end != null && v != f.end) onChange(f.copy(end = v))
            }
            TimePicker(ts, Modifier.padding(top = 16.dp))
        }
    }
}
