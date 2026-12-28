package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridZoomTest {
    @Test
    fun levelStaysWithinItsLimits() {
        assertEquals(GridZoom.MAX, GridZoom.clamp(10f), 0f)
        assertEquals(GridZoom.MIN, GridZoom.clamp(0.1f), 0f)
        assertEquals(1.5f, GridZoom.clamp(1.5f), 0f)
        assertEquals(1f, GridZoom.clamp(null), 0f)
        assertEquals(1f, GridZoom.clamp(Float.NaN), 0f)
        assertEquals(1f, GridZoom.clamp(-2f), 0f)
    }

    @Test
    fun zoomedOnlyWhenClearlyAwayFromNormal() {
        assertFalse(GridZoom.isZoomed(1f))
        assertFalse(GridZoom.isZoomed(1.005f))
        assertTrue(GridZoom.isZoomed(1.2f))
    }

    @Test
    fun normalHeightIsNotStored() {
        assertNull(GridZoom.encode(1f))
        assertEquals(2f, GridZoom.decode(GridZoom.encode(2f)), 0f)
        assertEquals(1f, GridZoom.decode(null), 0f)
        assertEquals(1f, GridZoom.decode("x"), 0f)
        assertEquals(GridZoom.MAX, GridZoom.decode("99"), 0f)
    }

    @Test
    fun timeUnderTheFingersStaysInPlace() {
        // 10:00 at 100 px below the top: hour 50 px, scrolled 400 (8:00 at the top), then 100 px an hour.
        val scroll = GridZoom.anchorScroll(400f, 100f, 50f, 100f)
        assertEquals(10f, (scroll + 100f) / 100f, 0.0001f)
        // Zooming out at the top never scrolls above the start of the day.
        assertEquals(0f, GridZoom.anchorScroll(0f, 0f, 100f, 50f), 0f)
        assertEquals(10f, GridZoom.anchorScroll(10f, 0f, 0f, 50f), 0f)
    }

    @Test
    fun aPinchCutShortIsStillKept() {
        assertTrue(GridZoom.unsaved(1.6f, 1f))
        assertFalse(GridZoom.unsaved(1f, 1f))
        // Beyond the limits both read the same level: nothing new to keep.
        assertFalse(GridZoom.unsaved(9f, 4f))
    }

    @Test
    fun `a pinch lays the grid out again only every step and at the limits`() {
        assertFalse(GridZoom.relayout(1f, 1.1f))
        assertTrue(GridZoom.relayout(1f, 1.2f))
        assertTrue(GridZoom.relayout(1f, 0.8f))
        assertTrue(GridZoom.relayout(3.8f, GridZoom.MAX))
        assertFalse(GridZoom.relayout(GridZoom.MAX, GridZoom.MAX))
    }

    @Test
    fun `the stretched grid stands where the next layout puts it`() {
        // Where a place 700 px down the grid shows, stretched and laid out again: the same spot.
        fun spots(scroll: Float, focus: Float, stretch: Float, most: Float): Pair<Float, Float> {
            val stretched = 700f * stretch - scroll + GridZoom.stretchShift(scroll, focus, stretch, most)
            val laidOut = 700f * stretch - GridZoom.anchorScroll(scroll, focus, 60f, 60f * stretch).coerceAtMost(most)
            return stretched to laidOut
        }
        for ((scroll, focus, stretch) in listOf(Triple(400f, 300f, 1.14f), Triple(400f, 300f, 0.9f), Triple(0f, 500f, 0.9f), Triple(900f, 0f, 1.1f))) {
            val (stretched, laidOut) = spots(scroll, focus, stretch, 950f)
            assertEquals(laidOut, stretched, 0.01f)
        }
        // The fingers keep their time in the middle of the day, and the day never leaves its top.
        assertEquals(-42f, GridZoom.stretchShift(400f, 300f, 1.06f, 2000f), 0.01f)
        assertEquals(0f, GridZoom.stretchShift(0f, 500f, 0.9f, 2000f), 0f)
    }
}
