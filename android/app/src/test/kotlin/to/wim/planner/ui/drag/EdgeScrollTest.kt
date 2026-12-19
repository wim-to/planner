package to.wim.planner.ui.drag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeScrollTest {
    @Test
    fun scrollsUpNearTheTopAndDownNearTheBottom() {
        assertTrue(EdgeScroll.step(110f, 100f, 1000f, 48f, 10f) < 0f)
        assertTrue(EdgeScroll.step(990f, 100f, 1000f, 48f, 10f) > 0f)
        assertEquals(0f, EdgeScroll.step(500f, 100f, 1000f, 48f, 10f), 0f)
    }

    @Test
    fun goesFasterTheCloserTheFingerIsToTheEnd() {
        val entering = EdgeScroll.step(1000f - 47f, 100f, 1000f, 48f, 10f)
        val atTheEnd = EdgeScroll.step(1000f, 100f, 1000f, 48f, 10f)
        assertTrue(entering in 2.4f..3f)
        assertEquals(10f, atTheEnd, 0.001f)
        assertEquals(-10f, EdgeScroll.step(100f, 100f, 1000f, 48f, 10f), 0.001f)
    }

    @Test
    fun staysPutOutsideTheVisiblePartOrWhenItIsTooShort() {
        // Over the all-day row above the hours, or the folded list below them: those take the drop.
        assertEquals(0f, EdgeScroll.step(90f, 100f, 1000f, 48f, 10f), 0f)
        assertEquals(0f, EdgeScroll.step(1010f, 100f, 1000f, 48f, 10f), 0f)
        assertEquals(0f, EdgeScroll.step(110f, 100f, 180f, 48f, 10f), 0f)
    }

    @Test
    fun theVisiblePartEndsWhereTheFoldedListCoversIt() {
        // The list covers the calendar from y 800 on; the hours run on under it to 1000.
        val bottom = EdgeScroll.coveredBottom(790f, 1000f, 5f, 48f) { it >= 800f }!!
        assertEquals(800f, bottom, 0f)
        assertTrue(EdgeScroll.step(790f, 100f, bottom, 48f, 10f) > 0f)
        assertEquals(1000f, EdgeScroll.coveredBottom(790f, 1000f, 5f, 48f) { false }!!, 0f)
        // Far above the list nothing is probed: the edge is not near.
        assertEquals(1000f, EdgeScroll.coveredBottom(300f, 1000f, 5f, 48f) { it >= 800f }!!, 0f)
        // The finger on the folded list itself: that takes the drop, nothing scrolls.
        assertNull(EdgeScroll.coveredBottom(850f, 1000f, 5f, 48f) { it >= 800f })
    }

    @Test
    fun passingThroughAnEdgeDoesNotScrollOnlyStayingThere() {
        assertFalse(EdgeScroll.dwelt(-1L, 5_000_000_000L))
        assertFalse(EdgeScroll.dwelt(1_000_000_000L, 1_100_000_000L))
        assertTrue(EdgeScroll.dwelt(1_000_000_000L, 1_000_000_000L + EdgeScroll.DWELL_NANOS))
    }
}
