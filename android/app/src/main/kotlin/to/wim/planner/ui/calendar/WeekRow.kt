package to.wim.planner.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
internal fun Modifier.dayGestures(day: LocalDate, chosen: Boolean, onTap: () -> Unit, onHold: () -> Unit, extra: String = ""): Modifier {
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
            contentDescription = Format.dayLong(day) + extra
            role = Role.Button
            selected = chosen
            onClick { tap(); true }
            onLongClick(newLabel) { hold(); true }
        }
}

/**
 * The date over a column on a phone, "ma 28", the same in Dag, 3 dagen and Week (Wim, 2026-12-29). [narrow]: Week's columns, the date in
 * the middle. Today is in a filled circle (Wim, 2026-12-29).
 * A tap on the free room beside the date makes something for that whole day, as in the all-day row under it (Wim, 2026-12-29).
 */
@Composable
internal fun ColumnDate(day: LocalDate, isToday: Boolean, narrow: Boolean, onTap: () -> Unit, onNew: () -> Unit, modifier: Modifier = Modifier) {
    val color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    val new by rememberUpdatedState(onNew)
    Row(modifier.height(textHeight(36.dp)).pointerInput(Unit) { detectTapGestures { new() } }) {
        Row(
            (if (narrow) Modifier.weight(1f) else Modifier).height(textHeight(36.dp)).clip(RoundedCornerShape(10.dp)).dayGestures(day, false, onTap, onNew).padding(horizontal = if (narrow) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (narrow) Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(3.dp),
        ) {
            Text(Format.dayShort(day), style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, color = if (isToday) color else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            val number = @Composable { c: Color -> Text(day.dayOfMonth.toString(), style = if (narrow) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, color = c, maxLines = 1, softWrap = false) }
            if (isToday) Box(Modifier.requiredSize(textHeight(if (narrow) 24.dp else 28.dp)).background(color, CircleShape), contentAlignment = Alignment.Center) { number(MaterialTheme.colorScheme.onPrimary) }
            else number(color)
        }
    }
}

/** The panel the calendar lies on under the tinted top of a phone, round at its top corners (Wim, 2026-12-28). */
@Composable
internal fun Modifier.calendarPanel(): Modifier =
    this.clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(calendarTones().panel)
