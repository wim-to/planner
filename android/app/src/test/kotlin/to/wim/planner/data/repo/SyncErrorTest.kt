package to.wim.planner.data.repo

import org.junit.Assert.assertEquals
import to.wim.planner.data.auth.AccountStatus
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
        assertEquals(PlannerRepository.SIGNED_OUT, PlannerRepository.signedOutDetail(AccountStatus.EXPIRED, "HTTP 500"))
        assertEquals(PlannerRepository.ACCOUNTS_SYNC + "HTTP 500", PlannerRepository.signedOutDetail(AccountStatus.DISCONNECTED, "HTTP 500"))
        assertEquals(PlannerRepository.NOT_CONNECTED, PlannerRepository.signedOutDetail(AccountStatus.DISCONNECTED, null))
    }
}
