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

    @Test
    fun `a swipe counts at once and the columns stay where they are on screen`() {
        val col = 100f
        // A week swipe ended at -650 px (the columns still gliding to -700): the base moves a week
        // and the offset becomes +50, the same place measured from the new first day.
        assertEquals(50f, SwipeBase.offsetAfterCommit(-650f, 7, col), 0.001f)
        assertEquals(-30f, SwipeBase.offsetAfterCommit(670f, -7, col), 0.001f)
    }

    @Test
    fun `ten quick swipes in a row move ten weeks`() {
        // Wim's Pixel 9a, 1.3.4: swipes 0.4 s apart came while the last one still glided, and each
        // one undid the one before. Committing each swipe at once keeps every one of them.
        val col = 100f
        var base = LocalDate.of(2026, 12, 28)
        var offset = 0f
        repeat(10) {
            offset -= 650f // the finger moves the columns most of a week to the left
            base = SwipeBase.afterSettle(base, 7)
            offset = SwipeBase.offsetAfterCommit(offset, 7, col)
            offset *= 0.3f // the next swipe starts while the columns still glide back to 0
        }
        assertEquals(LocalDate.of(2027, 3, 8), base)
    }

    /** The grid as [TimeGrid] drives it: a swipe commits and tells, the view model answers later. */
    private class Grid(var base: LocalDate) {
        val echoes = SwipeEchoes()

        fun swipe(columns: Int) {
            base = SwipeBase.afterSettle(base, columns)
            echoes.told(base)
        }

        fun answer(first: LocalDate, gliding: Boolean) {
            if (echoes.own(first)) return
            SwipeBase.follow(base, first, gliding)?.let { base = it }
        }
    }

    @Test
    fun `an answer to an earlier swipe that arrives during the next drag pulls nothing back`() {
        // The emulator run of 2026-12-04: five quick swipes moved four weeks. The view model's
        // answer to swipe 1 came while the finger dragged swipe 3 (no glide runs then).
        val start = LocalDate.of(2026, 12, 28)
        val grid = Grid(start)
        grid.swipe(7)
        grid.swipe(7)
        grid.answer(start.plusDays(7), gliding = false)
        assertEquals(start.plusDays(14), grid.base)
        grid.swipe(7)
        grid.swipe(7)
        grid.swipe(7)
        // The view model skipped a few and answers with the last one.
        grid.answer(start.plusDays(35), gliding = false)
        assertEquals(LocalDate.of(2027, 2, 1), grid.base)
    }

    @Test
    fun `back and forth over the same week still ends where the last swipe went`() {
        val start = LocalDate.of(2026, 12, 28)
        val grid = Grid(start)
        grid.swipe(7)
        grid.swipe(-7)
        grid.swipe(7)
        grid.answer(start.plusDays(7), gliding = false)
        grid.answer(start, gliding = false)
        grid.answer(start.plusDays(7), gliding = false)
        assertEquals(start.plusDays(7), grid.base)
    }

    @Test
    fun `a day picked elsewhere still takes over after swipes`() {
        val start = LocalDate.of(2026, 12, 28)
        val today = LocalDate.of(2026, 12, 3)
        val grid = Grid(start)
        grid.swipe(7)
        grid.answer(start.plusDays(7), gliding = false)
        grid.answer(today, gliding = false)
        assertEquals(today, grid.base)
        // And one picked while an answer was still expected.
        grid.swipe(7)
        grid.answer(start, gliding = false)
        assertEquals(start, grid.base)
    }
}
