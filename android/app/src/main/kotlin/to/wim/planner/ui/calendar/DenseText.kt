package to.wim.planner.ui.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * The largest text size in a calendar grid with several days side by side (week, month): with the
 * phone's text at 1.3x or more, day numbers, sums and titles in columns of a few millimetres no
 * longer fit and become unreadable (AI testers, 2026-12-19). Google Calendar limits them the same way.
 * The day view, lists, forms and settings keep the phone's full text size.
 */
const val DENSE_MAX_FONT_SCALE = 1.15f

/** [content] with the text size limited to [DENSE_MAX_FONT_SCALE] when [dense]. */
@Composable
fun DenseText(dense: Boolean, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    if (!dense || d.fontScale <= DENSE_MAX_FONT_SCALE) content()
    else CompositionLocalProvider(LocalDensity provides Density(d.density, DENSE_MAX_FONT_SCALE), content = content)
}
