package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.Format
import to.wim.planner.ui.rememberBuzz
import java.time.LocalDate

/** Which days the week row on a phone shows (Wim, 2026-12-28). Plain, so it is unit tested. */
object WeekDays {
    const val COUNT = 7

    /** The day under [x] in a row [width] wide. */
    fun at(x: Float, width: Float, days: List<LocalDate>): LocalDate? =
        if (width <= 0f || x < 0f || x >= width) null else days[(x / width * days.size).toInt().coerceIn(0, days.size - 1)]
}

/** A date's tap and hold, lit while pressed so a hold shows which date it is for, and its name for screen readers. */
@Composable
internal fun Modifier.dayGestures(day: LocalDate, chosen: Boolean, onTap: () -> Unit, onHold: () -> Unit, isToday: Boolean = false): Modifier {
    val spoken = spokenDay(day, isToday)
    val buzz = rememberBuzz()
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val newLabel = stringResource(R.string.action_new)
    var pressed by remember { mutableStateOf(false) }
    return this.background(if (pressed) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
        .pointerInput(Unit) {
            detectTapGestures(
                onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                onTap = { tap() },
                onLongPress = { buzz(Buzz.LIFT); hold() },
            )
        }
        .semantics(mergeDescendants = true) {
            contentDescription = spoken
            role = Role.Button
            selected = chosen
            onClick { tap(); true }
            onLongClick(newLabel) { hold(); true }
        }
}

/** How much of its colour the number of a day outside the month keeps: calmer, but still readable. */
internal const val OUTSIDE_ALPHA = 0.8f

/** A date as a screen reader says it, today named as such. */
@Composable
internal fun spokenDay(day: LocalDate, isToday: Boolean): String = Format.dayLong(day) + if (isToday) ", " + stringResource(R.string.today) else ""

/** How high a [DateStack] is, before the text size. */
internal val DATE_STACK = 52.dp

/**
 * A date with its day over the number, today in a filled circle (Wim, 2026-12-29): above the columns of 3 dagen and
 * Week, and in the hour column of Dag. [most]: the widest it may get with a large text size.
 */
@Composable
internal fun DateStack(day: LocalDate, isToday: Boolean, onTap: () -> Unit, onHold: () -> Unit, modifier: Modifier = Modifier, most: Dp = 48.dp) {
    val scheme = MaterialTheme.colorScheme
    val circle = textHeight(30.dp).coerceAtMost(most - 4.dp)
    // Past the widest the text no longer fits its circle, so it stops growing there too.
    val fit = (circle / 30.dp / LocalDensity.current.fontScale).coerceAtMost(1f)
    val number = MaterialTheme.typography.titleMedium.let { it.copy(fontSize = it.fontSize * fit) }
    val name = MaterialTheme.typography.labelMedium.let { it.copy(fontSize = it.fontSize * fit) }
    Column(
        modifier.widthIn(min = minOf(most, 48.dp)).height(textHeight(DATE_STACK)).clip(RoundedCornerShape(12.dp)).dayGestures(day, false, onTap, onHold, isToday),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(Format.dayShort(day), style = name, color = if (isToday) scheme.primary else scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        Box(Modifier.size(circle).background(if (isToday) scheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            Text(day.dayOfMonth.toString(), style = number, color = if (isToday) scheme.onPrimary else scheme.onSurface, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * The date over a column of 3 dagen and Week on a phone. [narrow]: Week's columns, where the date takes the whole width.
 * A tap on the free room beside the date makes something for that whole day, as in the all-day row under it (Wim, 2026-12-29).
 */
@Composable
internal fun ColumnDate(day: LocalDate, isToday: Boolean, narrow: Boolean, onTap: () -> Unit, onNew: () -> Unit, modifier: Modifier = Modifier) {
    val new by rememberUpdatedState(onNew)
    Box(modifier.pointerInput(Unit) { detectTapGestures { new() } }, contentAlignment = Alignment.TopCenter) {
        DateStack(day, isToday, onTap, onNew, if (narrow) Modifier.fillMaxWidth() else Modifier)
    }
}

/** The panel Planning's list lies on under the tinted top of a phone, round at its top corners (Wim, 2026-12-28). */
@Composable
internal fun Modifier.calendarPanel(): Modifier =
    this.clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(calendarTones().panel)
