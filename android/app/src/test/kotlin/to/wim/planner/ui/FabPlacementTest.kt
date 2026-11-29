package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FabPlacementTest {
    @Test
    fun `plus rides up with the Taken sheet and never below its own place`() {
        assertEquals(0, FabPlacement.rise(2000, 300, 1700f))
        assertEquals(-400, FabPlacement.rise(2000, 300, 1300f))
        assertEquals(0, FabPlacement.rise(2000, 300, 1900f))
    }
}
