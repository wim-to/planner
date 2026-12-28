package to.wim.planner.ui.drag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class QuarterTickTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 12, 28, h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a quarter ticks, the whole hour of the zone more firmly`() {
        assertEquals(QuarterTick.Tick.QUARTER, QuarterTick.of(at(9, 0), at(9, 15), zone))
        assertEquals(QuarterTick.Tick.HOUR, QuarterTick.of(at(9, 15), at(9, 0), zone))
    }

    @Test
    fun `staying on a time, coming onto the hours and leaving them don't tick`() {
        assertNull(QuarterTick.of(at(9, 0), at(9, 0), zone))
        assertNull(QuarterTick.of(null, at(9, 0), zone))
        assertNull(QuarterTick.of(at(9, 0), null, zone))
    }
}
