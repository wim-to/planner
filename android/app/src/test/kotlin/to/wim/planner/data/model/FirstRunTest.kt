package to.wim.planner.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunTest {
    private val returning = PlannerSettings(projects = listOf(Project("p1", "Werk", "#039BE5")))
    private val fresh = PlannerSettings()

    @Test
    fun `signing in with an account that already has projects skips the setup`() {
        assertTrue(FirstRun.returningUser(returning))
        assertFalse(FirstRun.returningUser(fresh))
        assertTrue(FirstRun.skipSetup(googleConnected = true, stepsTaken = 0, settings = returning))
    }

    @Test
    fun `not before the sign-in, not for a new account and not halfway a new setup`() {
        assertFalse(FirstRun.skipSetup(googleConnected = false, stepsTaken = 0, settings = returning))
        assertFalse(FirstRun.skipSetup(googleConnected = true, stepsTaken = 0, settings = fresh))
        assertFalse(FirstRun.skipSetup(googleConnected = true, stepsTaken = 3, settings = returning))
    }
}
