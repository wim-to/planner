package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OneRefreshTest {
    private fun OneRefresh.shows(running: Boolean) = inList(running) to inBar(running)

    @Test
    fun `only one place shows a refresh (Wim, 2026-12-29)`() {
        val one = OneRefresh()
        assertEquals(false to false, one.shows(false))
        // The load when the app opens: the button.
        assertEquals(false to true, one.shows(true))
        one.pull()
        assertEquals(true to false, one.shows(true))
        assertEquals(false to false, one.shows(false))
        // Over, then the button.
        one.reset()
        assertEquals(false to true, one.shows(true))
    }
}
