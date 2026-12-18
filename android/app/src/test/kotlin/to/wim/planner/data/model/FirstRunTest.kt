package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.auth.AccountStatus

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

    private val c = AccountStatus.CONNECTED
    private val input = FirstRun.Input(
        projects = 4,
        google = listOf(c, c),
        notion = listOf(c),
        clickup = emptyList(),
        toggl = listOf(c),
        calendar = FirstRun.Part.DONE,
        tasks = FirstRun.Part.BUSY,
        routines = FirstRun.Part.NONE,
        time = FirstRun.Part.BUSY,
    )

    @Test
    fun `the setup screen lists what came back and what still loads`() {
        val rows = FirstRun.rows(input)
        assertEquals(
            listOf(FirstRun.Item.SETTINGS, FirstRun.Item.GOOGLE, FirstRun.Item.NOTION, FirstRun.Item.TOGGL, FirstRun.Item.CALENDAR, FirstRun.Item.TASKS, FirstRun.Item.TIME),
            rows.map { it.item },
        )
        assertEquals(4, rows.first().count)
        assertEquals(2, rows.first { it.item == FirstRun.Item.GOOGLE }.count)
        // One account needs no count.
        assertEquals(null, rows.first { it.item == FirstRun.Item.NOTION }.count)
        assertFalse(FirstRun.finished(rows))
        assertEquals(5f / 7f, FirstRun.progress(rows), 0.001f)
    }

    @Test
    fun `an expired sign-in or a failed part holds nothing up`() {
        val rows = FirstRun.rows(input.copy(notion = listOf(c, AccountStatus.EXPIRED), tasks = FirstRun.Part.FAILED, time = FirstRun.Part.DONE))
        assertEquals(FirstRun.State.EXPIRED, rows.first { it.item == FirstRun.Item.NOTION }.state)
        assertEquals(FirstRun.State.FAILED, rows.first { it.item == FirstRun.Item.TASKS }.state)
        assertTrue(FirstRun.finished(rows))
        assertEquals(1f, FirstRun.progress(rows), 0.001f)
    }
}
