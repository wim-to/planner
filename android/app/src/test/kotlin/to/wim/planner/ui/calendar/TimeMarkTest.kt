package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeMarkTest {
    @Test
    fun `a press alone marks one quarter hour`() {
        assertEquals(600..615, TimeMark.range(600, 600))
    }

    @Test
    fun `dragging down marks to the next quarter hour`() {
        assertEquals(600..690, TimeMark.range(600, 677))
    }

    @Test
    fun `dragging up marks from the finger to the end of the pressed quarter`() {
        assertEquals(525..615, TimeMark.range(600, 532))
    }

    @Test
    fun `the mark stays inside the day`() {
        assertEquals(1425..1440, TimeMark.range(1439, 2000))
        assertEquals(0..15, TimeMark.range(0, -50))
    }

    @Test
    fun `a tap in the hour column picks the hour whose label is nearest`() {
        assertEquals(9, TimeMark.hourAt(9 * 64f, 64f))
        assertEquals(9, TimeMark.hourAt(9 * 64f - 20f, 64f))
        assertEquals(9, TimeMark.hourAt(9 * 64f + 20f, 64f))
        assertEquals(0, TimeMark.hourAt(-5f, 64f))
        assertEquals(23, TimeMark.hourAt(24 * 64f, 64f))
    }
}
