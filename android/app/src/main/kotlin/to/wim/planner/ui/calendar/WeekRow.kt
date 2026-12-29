package to.wim.planner.ui.calendar

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Shape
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
import to.wim.planner.data.model.Dates
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.Format
import to.wim.planner.ui.rememberBuzz
import java.time.LocalDate

/** Which days the week row on a phone shows (Wim, 2026-12-28). Plain, so it is unit tested. */
object WeekDays {
    const val COUNT = 7

    /**
     * The week of [first], the first day on screen. It always starts on the first day of the week from
     * Instellingen, also when 3 dagen runs into the next week (Wim, 2026-12-29).
     */
    fun of(first: LocalDate, weekStart: Int): List<LocalDate> =
        Dates.weekStartOf(first, weekStart).let { week -> (0L until COUNT).map(week::plusDays) }

    /** The day under [x] in a row [width] wide. */
    fun at(x: Float, width: Float, days: List<LocalDate>): LocalDate? =
        if (width <= 0f || x < 0f || x >= width) null else days[(x / width * days.size).toInt().coerceIn(0, days.size - 1)]
}

/** The look of one day in the week row. */
internal enum class DayLook {
    /** A plain tile. */
    PLAIN,

    /** The one day shown (Dag). */
    CHOSEN,

    /** One of the days shown together (3 dagen). */
    RANGE,
}

/** The shape of tile [i] of [n] joined ones: round at the ends of the row, or of the days shown ([look], [first], [last]). */
internal fun dayTileShape(i: Int, n: Int, look: DayLook, first: Boolean, last: Boolean): Shape = when (look) {
    DayLook.CHOSEN -> RoundedCornerShape(22.dp)
    DayLook.RANGE -> RoundedCornerShape(topStart = if (first) 22.dp else 4.dp, bottomStart = if (first) 22.dp else 4.dp, topEnd = if (last) 22.dp else 4.dp, bottomEnd = if (last) 22.dp else 4.dp)
    DayLook.PLAIN -> RoundedCornerShape(topStart = if (i == 0) 20.dp else 8.dp, bottomStart = if (i == 0) 20.dp else 8.dp, topEnd = if (i == n - 1) 20.dp else 8.dp, bottomEnd = if (i == n - 1) 20.dp else 8.dp)
}

/** The height of a day tile. */
internal val DAY_TILE = 48.dp

/**
 * One day of the week row: its weekday and number, today's in a filled circle, nothing else (Wim,
 * 2026-12-28). A tap does [onTap], holding it starts something new for that whole day.
 */
@Composable
internal fun DayTile(day: LocalDate, today: LocalDate, look: DayLook, shape: Shape, hovered: Boolean, onTap: () -> Unit, onHold: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isToday = day == today
    val (fill, text) = when {
        hovered -> scheme.primaryContainer to scheme.onPrimaryContainer
        look == DayLook.CHOSEN -> scheme.primary to scheme.onPrimary
        look == DayLook.RANGE -> scheme.primaryContainer to scheme.onPrimaryContainer
        else -> calendarTones().tile to scheme.onSurface
    }
    val shown by animateColorAsState(fill, MaterialTheme.motionScheme.fastEffectsSpec(), label = "day")
    // On the chosen day today's circle turns round: the tile already is in the accent colour.
    val inverse = look == DayLook.CHOSEN && !hovered
    val weekday = when {
        look != DayLook.PLAIN || hovered -> text
        isToday -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    Column(
        modifier.height(textHeight(DAY_TILE)).clip(shape).background(shown).dayGestures(day, look != DayLook.PLAIN, onTap, onHold, if (isToday) ", " + stringResource(R.string.today) else "").padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(Format.dayShort(day), style = MaterialTheme.typography.labelMedium, color = weekday, maxLines = 1, softWrap = false)
        Box(
            Modifier.size(textHeight(24.dp)).background(if (!isToday) Color.Transparent else if (inverse) scheme.onPrimary else scheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                color = if (!isToday) text else if (inverse) scheme.primary else scheme.onPrimary,
            )
        }
    }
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
 * The week over the hours on a phone (Wim, 2026-12-28), the [viewed] days highlighted: a tap on a
 * day goes there. [hovered]: the day a dragged item would land on.
 */
@Composable
internal fun WeekRow(days: List<LocalDate>, viewed: List<LocalDate>, today: LocalDate, hovered: LocalDate?, onTap: (LocalDate) -> Unit, onHold: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        days.forEachIndexed { i, day ->
            val at = viewed.indexOf(day)
            // In Week every day is shown, so none stands out.
            val look = if (at < 0 || viewed.size >= WeekDays.COUNT) DayLook.PLAIN else if (viewed.size == 1) DayLook.CHOSEN else DayLook.RANGE
            // The days shown together lie against each other, the others 3 dp apart.
            val before = if (look == DayLook.RANGE && at > 0) 0.dp else 1.5.dp
            val after = if (look == DayLook.RANGE && at < viewed.size - 1) 0.dp else 1.5.dp
            DayTile(
                day, today, look, dayTileShape(i, days.size, look, at == 0, at == viewed.size - 1), hovered == day,
                onTap = { onTap(day) }, onHold = { onHold(day) }, modifier = Modifier.weight(1f).padding(start = before, end = after),
            )
        }
    }
}

/**
 * The date over a column on a phone, "ma 28", the same in Dag, 3 dagen and Week (Wim, 2026-12-29), with
 * what is compact that day beside it ([labels]). [narrow]: Week's columns, only the date in the middle.
 */
@Composable
internal fun ColumnDate(day: LocalDate, isToday: Boolean, logged: String, narrow: Boolean, onTap: () -> Unit, onHold: () -> Unit, modifier: Modifier = Modifier, labels: (@Composable RowScope.(Modifier) -> Unit)?) {
    val color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(modifier.height(textHeight(36.dp)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            (if (narrow) Modifier.weight(1f) else Modifier).height(textHeight(36.dp)).clip(RoundedCornerShape(10.dp)).dayGestures(day, false, onTap, onHold, logged).padding(horizontal = if (narrow) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (narrow) Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(3.dp),
        ) {
            Text(Format.dayShort(day), style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, color = if (isToday) color else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            Text(day.dayOfMonth.toString(), style = if (narrow) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, color = color, maxLines = 1, softWrap = false)
        }
        labels?.invoke(this, Modifier.weight(1f))
    }
}

/** The panel the calendar lies on under the tinted top of a phone, round at its top corners (Wim, 2026-12-28). */
@Composable
internal fun Modifier.calendarPanel(): Modifier =
    this.clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(calendarTones().panel)
