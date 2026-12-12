package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DeadlineLabelTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val now = LocalDateTime.of(2026, 12, 12, 10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun of(v: String?) = DeadlineLabel.of(v, now, zone)

    @Test fun `no deadline gives no label`() {
        assertNull(of(null))
        assertNull(of(""))
    }

    @Test fun `a day before today is late by whole days`() {
        val l = of("2026-12-08")!!
        assertEquals(DeadlineLabel.Kind.Late, l.kind)
        assertEquals(4, l.days)
        assertEquals(DeadlineLabel.Urgency.Late, l.urgency)
    }

    @Test fun `today without a time is not late yet`() {
        assertEquals(DeadlineLabel.Kind.Today, of("2026-12-12")!!.kind)
    }

    @Test fun `a time earlier today is late by 0 days, a time later today is today`() {
        val late = of("2026-12-12T09:00:00+01:00")!!
        assertEquals(DeadlineLabel.Kind.Late, late.kind)
        assertEquals(0, late.days)
        val soon = of("2026-12-12T17:00:00+01:00")!!
        assertEquals(DeadlineLabel.Kind.Today, soon.kind)
        assertEquals(true, soon.hasTime)
        assertEquals(DeadlineLabel.Urgency.Soon, soon.urgency)
    }

    @Test fun `tomorrow is soon, later days are neutral`() {
        assertEquals(DeadlineLabel.Kind.Tomorrow, of("2026-12-13")!!.kind)
        val later = of("2026-12-19")!!
        assertEquals(DeadlineLabel.Kind.Left, later.kind)
        assertEquals(7, later.days)
        assertEquals(DeadlineLabel.Urgency.Later, later.urgency)
    }
}
