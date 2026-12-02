package to.wim.planner.ui.drag

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.CalEvent
import java.time.LocalDate

class DragControllerTest {
    private val event = CalEvent(id = "e1", calendarId = "c", title = "Overleg", start = 0L, end = 3_600_000L)

    @Test
    fun onlyTheSourceThatLiftedTheItemMovesAndDropsIt() {
        val drag = DragController()
        val drops = mutableListOf<DropHit?>()
        drag.onDrop = { _, h -> drops += h }
        drag.register("grid") { DropHit.AllDay(LocalDate.of(2026, 12, 3)) }
        val inner = Any()
        val outer = Any()
        assertTrue(drag.start(DragItem.EventItem(event), Offset(1f, 1f), inner))
        // The outer source sees the same long press: it can't start a second drag, nor cancel this one.
        assertFalse(drag.start(DragItem.EventItem(event), Offset(1f, 1f), outer))
        drag.cancel(outer)
        assertTrue(drag.dragging)
        drag.moveTo(Offset(5f, 5f), outer)
        assertEquals(Offset(1f, 1f), drag.position)
        drag.moveTo(Offset(9f, 9f), inner)
        assertEquals(Offset(9f, 9f), drag.position)
        drag.end(inner)
        assertFalse(drag.dragging)
        assertNull(drag.hit)
        assertEquals(listOf<DropHit?>(DropHit.AllDay(LocalDate.of(2026, 12, 3))), drops)
    }

    @Test
    fun movingAfterTheDragEndedLeavesNoHitBehind() {
        val drag = DragController()
        drag.register("grid") { DropHit.Taken }
        val src = Any()
        drag.start(DragItem.EventItem(event), Offset.Zero, src)
        drag.cancel(src)
        drag.moveTo(Offset(3f, 3f), src)
        assertNull(drag.hit)
    }

    @Test
    fun theCancelZoneWinsAndDropsNothing() {
        val drag = DragController()
        val drops = mutableListOf<DropHit?>()
        drag.onDrop = { _, h -> drops += h }
        drag.register("grid") { DropHit.Taken }
        drag.register("cancel") { p -> if (p.y < 10f) DropHit.Cancel else null }
        val src = Any()
        drag.start(DragItem.EventItem(event), Offset(0f, 50f), src)
        assertEquals(DropHit.Taken, drag.hit)
        drag.moveTo(Offset(0f, 5f), src)
        assertEquals(DropHit.Cancel, drag.hit)
        drag.end(src)
        assertEquals(listOf<DropHit?>(null), drops)
    }
}
