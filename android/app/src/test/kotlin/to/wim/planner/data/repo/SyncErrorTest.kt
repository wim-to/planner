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

    @Test
    fun `only an expired account asks to sign in again`() {
        val S = to.wim.planner.data.auth.AccountStatus
        assertEquals(PlannerRepository.SIGNED_OUT, PlannerRepository.signedOutDetail(S.EXPIRED, "HTTP 500"))
        assertEquals(PlannerRepository.ACCOUNTS_SYNC + "HTTP 500", PlannerRepository.signedOutDetail(S.DISCONNECTED, "HTTP 500"))
        assertEquals(PlannerRepository.NOT_CONNECTED, PlannerRepository.signedOutDetail(S.DISCONNECTED, null))
    }
}
