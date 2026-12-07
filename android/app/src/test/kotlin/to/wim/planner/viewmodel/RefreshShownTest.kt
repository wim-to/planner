package to.wim.planner.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshShownTest {
    @Test
    fun hiddenUntilAskedFor() {
        assertFalse(RefreshShown().shown)
    }

    @Test
    fun showsWhileAskedRefreshRuns() {
        val r = RefreshShown()
        r.start()
        assertTrue(r.shown)
        assertFalse(r.end())
        assertFalse(r.shown)
    }

    @Test
    fun staysUntilTheLastOneEnds() {
        val r = RefreshShown()
        r.start()
        r.start()
        assertTrue(r.end())
        assertTrue(r.shown)
        assertFalse(r.end())
    }

    @Test
    fun anEndTooManyStaysHidden() {
        val r = RefreshShown()
        assertFalse(r.end())
        r.start()
        assertFalse(r.end())
        assertFalse(r.shown)
    }
}
