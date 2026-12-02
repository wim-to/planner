package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SwipeExpectTest {
    private val d1 = LocalDate.of(2026, 12, 1)
    private val d4 = LocalDate.of(2026, 12, 4)
    private val d7 = LocalDate.of(2026, 12, 7)

    @Test
    fun `the settled offset only counts once its days are shown`() {
        val p = SwipeExpect.Pending(d4, 300f)
        assertEquals(0f, SwipeExpect.extra(p, d1))
        assertEquals(300f, SwipeExpect.extra(p, d4))
        assertEquals(0f, SwipeExpect.extra(null, d4))
    }

    @Test
    fun `other days always reset the offset, also when another day was expected`() {
        // A swipe that expected the wrong day (stale days) must not keep the offset stuck.
        assertTrue(SwipeExpect.resets(d1, d7, SwipeExpect.Pending(d4, 300f), running = false))
        assertTrue(SwipeExpect.resets(d1, d4, SwipeExpect.Pending(d4, 300f), running = false))
    }

    @Test
    fun `the same days keep a waiting or moving swipe`() {
        assertFalse(SwipeExpect.resets(d1, d1, SwipeExpect.Pending(d4, 300f), running = false))
        assertFalse(SwipeExpect.resets(d1, d1, null, running = true))
        assertTrue(SwipeExpect.resets(d1, d1, null, running = false))
    }

    @Test
    fun `many swipes in a row each start from zero`() {
        // Ten 3-day swipes forward: every arrival resets, so the offset never adds up to the clamp.
        var shown = d1
        repeat(10) {
            val next = shown.plusDays(3)
            val p = SwipeExpect.Pending(next, -300f)
            assertTrue(SwipeExpect.resets(shown, next, p, running = false))
            shown = next
        }
        assertEquals(d1.plusDays(30), shown)
    }
}
