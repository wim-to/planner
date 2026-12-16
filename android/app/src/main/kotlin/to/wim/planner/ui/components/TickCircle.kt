package to.wim.planner.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/**
 * The one way to tick something off (Wim, 2026-12-16), for tasks and routines alike: a ring in the
 * item's colour on a 48dp tap target. [progress] (0..1) fills it as a pie (a task in progress, a
 * routine's moments, a count routine's +1s), [done] fills it with a check. [inner] (a routine's icon)
 * sits in the ring while it isn't done. Without [onClick] it only shows the state.
 */
@Composable
fun TickCircle(
    color: Color,
    progress: Float,
    done: Boolean,
    label: String,
    state: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    inner: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier.size(48.dp).clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick) else Modifier)
            .semantics {
                contentDescription = label
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp)) {
            val stroke = 2.dp.toPx()
            val r = size.minDimension / 2f
            if (done) {
                drawCircle(color, r)
            } else {
                if (progress > 0f) {
                    drawArc(color.copy(alpha = 0.35f), -90f, 360f * progress.coerceIn(0f, 1f), useCenter = true, topLeft = Offset.Zero, size = Size(size.width, size.height))
                }
                drawCircle(color, r - stroke / 2f, style = Stroke(stroke))
            }
        }
        if (done) {
            Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = if (color.luminance() > 0.5f) Color.Black else Color.White)
        } else {
            inner?.invoke()
        }
    }
}
