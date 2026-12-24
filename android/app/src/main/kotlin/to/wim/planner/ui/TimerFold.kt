package to.wim.planner.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * When the phone's timer bar is folded to a pill beside "+" (Wim, 2026-12-24): scrolling folds it, so
 * the calendar and the lists stay in view, and only a tap on the pill opens it again. Maand doesn't
 * scroll, so there it starts as a pill, and a touch on the month folds an opened bar.
 * Plain, so it is unit tested.
 */
object TimerFold {
    /** How the bar shows for a timer that has just started, or when the app opens. */
    fun start(month: Boolean): Boolean = month

    /** After going to another view or tab: Maand always starts with the pill, elsewhere it stays as it was. */
    fun onView(folded: Boolean, month: Boolean): Boolean = folded || month
}

/** Calls [onScroll] when a finger really scrolls what is inside, not for a pull at the end of a list. */
class ScrollFolds(private val onScroll: () -> Unit) : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f && source == NestedScrollSource.UserInput) onScroll()
        return Offset.Zero
    }
}
