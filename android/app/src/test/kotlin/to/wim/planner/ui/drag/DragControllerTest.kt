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
    fun anAllDayEventLandsAsFarBeforeTheFingerAsItWasPickedUp() {
        val drag = DragController()
        val day = LocalDate.of(2026, 12, 10)
        // Picked up on its third day.
        drag.start(DragItem.EventItem(event.copy(allDay = true)), Offset.Zero, Any(), grab = 2 * 1440.0)
        assertEquals(LocalDate.of(2026, 12, 8), drag.dropDay(day))
        val timed = DragController()
        timed.start(DragItem.EventItem(event), Offset.Zero, Any(), grab = 90.0)
        assertEquals(day, timed.dropDay(day))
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

    @Test
    fun aListLeavingDoesNotTakeAnotherListsTargetWithIt() {
        val drag = DragController()
        val first: (Offset) -> DropHit? = { DropHit.Taken }
        val second: (Offset) -> DropHit? = { DropHit.Routines }
        drag.register("taken", first)
        drag.register("taken", second)
        // The first list goes away after the second took the key over: the second stays a target.
        drag.unregister("taken", first)
        val src = Any()
        drag.start(DragItem.EventItem(event), Offset.Zero, src)
        assertEquals(DropHit.Routines, drag.hit)
        drag.cancel(src)
        drag.unregister("taken", second)
        drag.start(DragItem.EventItem(event), Offset.Zero, src)
        assertNull(drag.hit)
    }

    @Test
    fun aListScrolledUnderAStillFingerGivesTheNewHit() {
        val drag = DragController()
        var day = LocalDate.of(2026, 12, 3)
        drag.register("grid") { DropHit.AllDay(day) }
        val src = Any()
        drag.start(DragItem.EventItem(event), Offset(5f, 5f), src)
        day = LocalDate.of(2026, 12, 4)
        drag.refresh()
        assertEquals(DropHit.AllDay(LocalDate.of(2026, 12, 4)), drag.hit)
    }

    @Test
    fun onlyWhatLiesOverTheCalendarCovers() {
        val drag = DragController()
        drag.register("grid") { DropHit.AllDay(LocalDate.of(2026, 12, 3)) }
        drag.register("taken") { p -> if (p.y > 800f) DropHit.Taken else null }
        assertFalse(drag.covered(Offset(5f, 500f)))
        assertTrue(drag.covered(Offset(5f, 900f)))
    }

    @Test
    fun aDropAsksTheTargetsAgainWhereTheFingerIsAfterTheListScrolledOn() {
        val drag = DragController()
        val drops = mutableListOf<DropHit?>()
        drag.onDrop = { _, h -> drops += h }
        var day = LocalDate.of(2026, 12, 3)
        drag.register("grid") { DropHit.AllDay(day) }
        val src = Any()
        drag.start(DragItem.EventItem(event), Offset(1f, 1f), src)
        // The list scrolled on under a still finger and no refresh came yet: the drop goes where the finger is now.
        day = LocalDate.of(2026, 12, 4)
        drag.end(src)
        assertEquals(listOf<DropHit?>(DropHit.AllDay(LocalDate.of(2026, 12, 4))), drops)
    }

    @Test
    fun anItemLetGoWhereItWasLiftedIsOnlyHeld() {
        val drag = DragController()
        val drops = mutableListOf<DropHit?>()
        var held = 0
        drag.onDrop = { _, h -> drops += h }
        drag.register("grid") { DropHit.AllDay(LocalDate.of(2026, 12, 3)) }
        val src = Any()
        drag.start(DragItem.EventItem(event), Offset.Zero, src, day = LocalDate.of(2026, 12, 3)) { held++ }
        assertEquals(LocalDate.of(2026, 12, 3), drag.day)
        drag.moveTo(Offset(2f, 2f), src)
        // Another finger lifts: nothing.
        drag.release(Any(), 8f)
        assertTrue(drag.dragging)
        drag.release(src, 8f)
        assertEquals(1, held)
        assertFalse(drag.dragging)
        assertNull(drag.day)
        assertTrue(drops.isEmpty())
        // Moved away it drops, also when it came back.
        drag.start(DragItem.EventItem(event), Offset.Zero, src) { held++ }
        drag.moveTo(Offset(40f, 0f), src)
        drag.moveTo(Offset.Zero, src)
        drag.release(src, 8f)
        assertEquals(1, held)
        assertEquals(1, drops.size)
    }

    @Test
    fun heldOnSomethingLongEnoughItOpensOnce() {
        val drag = DragController()
        var opened = 0
        val hold = { _: Offset -> DragHold("grip", 800) { opened++ } }
        drag.registerHold("grip", hold)
        val src = Any()
        // Nothing dragged: nothing opens.
        assertFalse(drag.hold(0))
        drag.start(DragItem.EventItem(event), Offset.Zero, src)
        assertFalse(drag.hold(1000))
        assertFalse(drag.hold(1400))
        assertEquals("grip", drag.heldOn)
        assertEquals(0.5f, drag.heldFor, 0.01f)
        assertTrue(drag.hold(1800))
        assertNull(drag.heldOn)
        // Still on it: it has to leave first.
        for (t in 1816L..6000L step 16) assertFalse(drag.hold(t))
        assertEquals(1, opened)
        drag.cancel(src)
        assertEquals(0f, drag.heldFor, 0f)
    }

    @Test
    fun aHoldThatLeavesDoesNotTakeAnothersWithIt() {
        val drag = DragController()
        val first = { _: Offset -> DragHold("first", 100) {} }
        val second = { _: Offset -> DragHold("second", 100) {} }
        drag.registerHold("month", first)
        drag.registerHold("month", second)
        drag.unregisterHold("month", first)
        drag.start(DragItem.EventItem(event), Offset.Zero)
        drag.hold(0)
        assertEquals("second", drag.heldOn)
        drag.stop()
        assertFalse(drag.dragging)
        assertNull(drag.heldOn)
    }

    @Test
    fun whatLiesOverTheCalendarIsNotHeldOn() {
        val drag = DragController()
        drag.register("taken") { DropHit.Taken }
        drag.registerHold("grip") { DragHold("grip", 100) {} }
        drag.start(DragItem.EventItem(event), Offset.Zero)
        drag.hold(0)
        assertNull(drag.heldOn)
    }
}
