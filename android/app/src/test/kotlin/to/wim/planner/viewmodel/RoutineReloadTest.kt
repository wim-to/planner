package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class RoutineReloadTest {
    @Test
    fun `opening Routines reloads only when the last load is a while ago`() {
        assertEquals(true, RoutineReload.due(0L, 1_000L))
        assertEquals(false, RoutineReload.due(1_000L, 1_000L + 60_000L))
        assertEquals(true, RoutineReload.due(1_000L, 1_000L + RoutineReload.MIN_MS))
    }
}
