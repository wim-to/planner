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
}
