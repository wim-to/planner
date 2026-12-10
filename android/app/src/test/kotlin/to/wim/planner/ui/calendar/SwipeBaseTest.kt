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
        val follow = SwipeFollow()

        fun swipe(columns: Int) {
            base = SwipeBase.afterSettle(base, columns)
            follow.swiped(base)
        }

        fun answer(first: LocalDate, gliding: Boolean) {
            follow.answer(base, first, gliding)?.let { base = it }
        }

        fun glideStopped() {
            follow.settled(base)?.let { base = it }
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

    @Test
    fun `Vandaag pressed while the week still glides is not lost`() {
        // Up to 1.49.8 a day from elsewhere during the glide was dropped and the week stayed put.
        val start = LocalDate.of(2026, 12, 28)
        val thisWeek = LocalDate.of(2026, 12, 7)
        val grid = Grid(start)
        grid.swipe(7)
        grid.answer(start.plusDays(7), gliding = true)
        grid.answer(thisWeek, gliding = true)
        assertEquals(start.plusDays(7), grid.base)
        grid.glideStopped()
        assertEquals(thisWeek, grid.base)
    }

    @Test
    fun `the week view opened while a day swipe glides starts on its first day`() {
        // Dag on Thursday 10 December, a swipe to Friday, then Week before the glide stopped: the
        // week must start on Monday 7 December, never on Friday.
        val thu = LocalDate.of(2026, 12, 10)
        val monday = LocalDate.of(2026, 12, 7)
        val grid = Grid(thu)
        grid.swipe(1)
        grid.answer(thu.plusDays(1), gliding = true)
        grid.answer(monday, gliding = true)
        grid.glideStopped()
        assertEquals(monday, grid.base)
    }

    @Test
    fun `a swipe after a waiting day wins`() {
        val start = LocalDate.of(2026, 12, 28)
        val grid = Grid(start)
        grid.answer(LocalDate.of(2026, 12, 7), gliding = true)
        grid.swipe(7)
        grid.glideStopped()
        assertEquals(start.plusDays(7), grid.base)
    }

    @Test
    fun `nothing waits when no glide runs`() {
        val start = LocalDate.of(2026, 12, 28)
        val grid = Grid(start)
        grid.glideStopped()
        assertEquals(start, grid.base)
    }
}
