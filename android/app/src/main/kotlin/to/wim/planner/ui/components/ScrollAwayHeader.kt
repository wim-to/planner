package to.wim.planner.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * The one top of Taken, Routines and Tijd: [header] (the period, the summary card and the filter)
 * over [content] (the list). They scroll as one page (Wim, 2026-12-16): scrolling down slides the
 * header away first, and it comes back only once the list is at its top again. Pull to refresh
 * keeps working: at the top a pull first brings the header back, then reaches the refresh around it.
 */
@Composable
fun ScrollAwayHeader(header: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // The header's height (not observed: only the scroll needs it) and how far it is slid away.
    val height = remember { FloatArray(1) }
    var offset by remember { mutableFloatStateOf(0f) }
    val connection = remember {
        object : NestedScrollConnection {
            // Down: the header goes first. Up: the list first, the header with what is left at its top.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (available.y < 0f) take(available.y) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (available.y > 0f) take(available.y) else Offset.Zero

            private fun take(dy: Float): Offset {
                val used = HeaderScroll.used(offset, height[0], dy)
                if (used == 0f) return Offset.Zero
                offset += used
                return Offset(0f, used)
            }
        }
    }
    Layout(
        contents = listOf(header, content),
        modifier = modifier.clipToBounds().nestedScroll(connection),
    ) { (headerParts, contentParts), constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val top = headerParts.map { it.measure(loose) }
        val h = top.maxOfOrNull { it.height } ?: 0
        height[0] = h.toFloat()
        val shift = offset.coerceIn(-h.toFloat(), 0f).roundToInt()
        val bounded = constraints.hasBoundedHeight
        val rest = if (bounded) (constraints.maxHeight - h - shift).coerceAtLeast(0) else Constraints.Infinity
        val body = contentParts.map { it.measure(constraints.copy(minHeight = if (bounded) rest else 0, maxHeight = rest)) }
        val width = constraints.maxWidth.takeIf { constraints.hasBoundedWidth } ?: (top + body).maxOfOrNull { it.width } ?: 0
        val total = if (bounded) constraints.maxHeight else h + shift + (body.maxOfOrNull { it.height } ?: 0)
        layout(width, total) {
            top.forEach { it.place(0, shift) }
            body.forEach { it.place(0, h + shift) }
        }
    }
}
