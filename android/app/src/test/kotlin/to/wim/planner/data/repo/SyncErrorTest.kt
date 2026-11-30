package to.wim.planner.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncErrorTest {
    @Test
    fun `the sync error shows the first line of the reason, shortened`() {
        assertEquals("HTTP 500", PlannerRepository.syncReason("HTTP 500\nstack"))
        assertEquals("?", PlannerRepository.syncReason(null))
        assertEquals("?", PlannerRepository.syncReason("  "))
        assertEquals(120, PlannerRepository.syncReason("x".repeat(300)).length)
    }
}
