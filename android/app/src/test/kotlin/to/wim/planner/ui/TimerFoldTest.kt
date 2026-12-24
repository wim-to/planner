package to.wim.planner.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerFoldTest {
    @Test
    fun `the bar starts open, in Maand as a pill`() {
        assertEquals(false, TimerFold.start(month = false))
        assertEquals(true, TimerFold.start(month = true))
    }

    @Test
    fun `another view keeps the bar as it was, Maand always folds it`() {
        assertEquals(false, TimerFold.onView(folded = false, month = false))
        assertEquals(true, TimerFold.onView(folded = true, month = false))
        assertEquals(true, TimerFold.onView(folded = false, month = true))
    }

    @Test
    fun `only a finger that really scrolls folds the bar`() {
        var folds = 0
        val c = ScrollFolds { folds++ }
        // A pull at the top of a list, a sideways swipe and the app's own scrolling don't fold it.
        c.onPostScroll(Offset.Zero, Offset(0f, 30f), NestedScrollSource.UserInput)
        c.onPostScroll(Offset(20f, 0f), Offset.Zero, NestedScrollSource.UserInput)
        c.onPostScroll(Offset(0f, 20f), Offset.Zero, NestedScrollSource.SideEffect)
        assertEquals(0, folds)
        assertEquals(Offset.Zero, c.onPostScroll(Offset(0f, -20f), Offset.Zero, NestedScrollSource.UserInput))
        assertEquals(1, folds)
    }
}
