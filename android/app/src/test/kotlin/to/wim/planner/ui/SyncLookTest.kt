package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.repo.LoadError

class SyncLookTest {
    private val away = LoadError(null, "Werk", offline = true, detail = null)
    private val broken = LoadError(null, "Werk", offline = false, detail = null)

    @Test
    fun `being offline is no error, a source that failed is`() {
        assertEquals(SyncLook.REFRESH, SyncLook.of(false, false, 0, emptyList()))
        assertEquals(SyncLook.OFFLINE, SyncLook.of(false, true, 2, listOf(away)))
        assertEquals(SyncLook.OFFLINE, SyncLook.of(false, false, 0, listOf(away)))
        assertEquals(SyncLook.FAILED, SyncLook.of(false, true, 0, listOf(away, broken)))
        assertEquals(SyncLook.WAITING, SyncLook.of(false, false, 1, emptyList()))
        assertEquals(SyncLook.BUSY, SyncLook.of(true, true, 1, listOf(broken)))
    }
}
