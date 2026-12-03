package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SwipeBaseTest {
    private val dec7 = LocalDate.of(2026, 12, 7)

    @Test
    fun `a settled swipe moves the grid at once`() {
        assertEquals(LocalDate.of(2026, 12, 14), SwipeBase.afterSettle(dec7, 7))
        assertEquals(LocalDate.of(2026, 12, 4), SwipeBase.afterSettle(dec7, -3))
        assertEquals(dec7, SwipeBase.afterSettle(dec7, 0))
    }

    @Test
    fun `the view model catching up changes nothing`() {
        assertNull(SwipeBase.follow(dec7, dec7, swiping = false))
    }

    @Test
    fun `another day from outside takes over, but not in the middle of a swipe`() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals(today, SwipeBase.follow(dec7, today, swiping = false))
        assertNull(SwipeBase.follow(dec7, today, swiping = true))
    }

    @Test
    fun `week after week across the new year, also while a reload runs`() {
        // 1.3.1 stopped at the week of 28 December, when the next weeks were loaded: the grid now
        // keeps its own day, so every swipe moves on whatever the view model is doing.
        var base = LocalDate.of(2026, 11, 30)
        var vmFirst = base
        repeat(12) {
            base = SwipeBase.afterSettle(base, 7)
            // The view model may lag behind (reload); following it must never pull the grid back.
            SwipeBase.follow(base, vmFirst, swiping = true)?.let { base = it }
            vmFirst = base
            SwipeBase.follow(base, vmFirst, swiping = false)?.let { base = it }
        }
        assertEquals(LocalDate.of(2027, 2, 22), base)
    }
}
