package to.wim.planner.ui.calendar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Place
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import to.wim.planner.R
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.StatusEvents

/*
 * How the calendar shows Google's status events ([StatusEvents]), as Google Calendar does: out of
 * office striped with a plane, focus time with headphones, a working location above the day with
 * its place. Windows: eventTitle and placeIcon in Calendar.jsx.
 */

/** The words for a working location's places. */
@Composable
fun placeWords(): Map<String, String> = mapOf(
    StatusEvents.HOME to stringResource(R.string.place_home),
    StatusEvents.OFFICE to stringResource(R.string.place_office),
    StatusEvents.CUSTOM to stringResource(R.string.place_custom),
)

/** The kind of a status event in words, or null for any other event. */
@Composable
fun statusKindName(e: CalEvent?): String? = when (e?.eventType) {
    StatusEvents.AWAY -> stringResource(R.string.kind_away)
    StatusEvents.FOCUS -> stringResource(R.string.kind_focus)
    StatusEvents.WORK_LOCATION -> stringResource(R.string.kind_location)
    else -> null
}

/**
 * What a calendar item is called: a working location its place, out of office and focus time
 * without a title their kind, anything else its [title] or "no title".
 */
@Composable
fun shownTitle(e: CalEvent?, title: String): String {
    if (e?.eventType == StatusEvents.WORK_LOCATION) return StatusEvents.placeName(e.place, e.placeLabel, e.title, placeWords())
    return title.ifBlank { statusKindName(e) ?: stringResource(R.string.no_title) }
}

/** The icon of a status event (its place for a working location), or null. */
fun statusIcon(e: CalEvent?): ImageVector? = when (e?.eventType) {
    StatusEvents.AWAY -> Icons.Outlined.FlightTakeoff
    StatusEvents.FOCUS -> Icons.Outlined.Headphones
    StatusEvents.WORK_LOCATION -> when (e.place) {
        StatusEvents.OFFICE -> Icons.Outlined.Business
        StatusEvents.CUSTOM -> Icons.Outlined.Place
        else -> Icons.Outlined.Home
    }
    else -> null
}

/** Diagonal stripes over an out-of-office block. */
fun Modifier.awayStripes(e: CalEvent?, color: Color): Modifier =
    if (e?.eventType != StatusEvents.AWAY) this else drawBehind {
        val gap = 8.dp.toPx()
        val stroke = 3.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(color.copy(alpha = 0.18f), Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = stroke)
            x += gap
        }
    }
