package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshGateTest {
    @Test
    fun `a change while nothing runs schedules a refresh`() {
        assertTrue(RefreshGate().request(toggl = false))
    }

    @Test
    fun `changes during a run are loaded once more right after, Toggl included when one asked`() {
        val g = RefreshGate()
        g.start()
        assertFalse(g.request(toggl = false))
        assertFalse(g.request(toggl = true))
        assertEquals(true, g.next())
        assertNull(g.next())
        // Done: the next change schedules again.
        assertTrue(g.request(toggl = false))
    }

    @Test
    fun `a failed run lets the next change through`() {
        val g = RefreshGate()
        g.start()
        g.done()
        assertTrue(g.request(toggl = false))
    }
}
