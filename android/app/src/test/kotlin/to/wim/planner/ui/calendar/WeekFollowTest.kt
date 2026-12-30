package to.wim.planner.ui.calendar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The week row picks a week the person swiped to, never one it passes on its own way. */
class WeekFollowTest {
    @Test
    fun `a swipe chooses the week it settles on`() {
        val f = WeekFollow(10)
        assertFalse(f.picks(10, shown = 10))
        f.touched()
        assertTrue(f.picks(11, shown = 10))
    }

    @Test
    fun `cut off on its own way to a week, the week it stands on is not chosen`() {
        val f = WeekFollow(10)
        f.to(12, moves = true)
        assertFalse(f.picks(11, shown = 13))
        f.to(13, moves = true)
        assertFalse(f.picks(11, shown = 13))
        assertFalse(f.picks(13, shown = 13))
        f.touched()
        assertTrue(f.picks(14, shown = 13))
    }

    @Test
    fun `after a chosen week the row can be moved on without a finger`() {
        val f = WeekFollow(10)
        f.touched()
        assertTrue(f.picks(11, shown = 10))
        f.to(11, moves = false)
        assertTrue(f.picks(12, shown = 11))
    }
}
