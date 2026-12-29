package to.wim.planner.ui.drag

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import java.time.LocalDate
import java.time.ZoneId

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
    fun `an item for several days starts as far from the finger as it was picked up`() {
        val drag = DragController()
        val friday = LocalDate.of(2026, 12, 18)
        drag.start(DragItem.EventItem(event), Offset.Zero, days = 2)
        assertEquals(LocalDate.of(2026, 12, 16), drag.startDay(friday))
        drag.cancel()
        // Held in minutes, as an event's bar; a block in the hours is never held a whole day in.
        drag.start(DragItem.EventItem(event), Offset.Zero, grab = 1440.0)
        assertEquals(LocalDate.of(2026, 12, 17), drag.startDay(friday))
        drag.cancel()
        drag.start(DragItem.EventItem(event), Offset.Zero, grab = 90.0)
        assertEquals(friday, drag.startDay(friday))
        drag.cancel()
        // The days win: a time slot of days is held in minutes and on a day.
        drag.start(DragItem.EventItem(event), Offset.Zero, grab = 2820.0, days = 2)
        assertEquals(LocalDate.of(2026, 12, 16), drag.startDay(friday))
    }

    @Test
    fun `on a place for whole days a night's task gets the day under the finger (audit 2026-12-29, round 7)`() {
        val drag = DragController()
        val zone = ZoneId.of("Europe/Brussels")
        val friday = LocalDate.of(2026, 12, 18)
        fun day(ps: String, pe: String): LocalDate {
            val task = Task(id = "t", kind = SourceKind.NOTION, url = "u", projectId = "p", sourceKey = "s", title = "t", statusGroup = "to_do", ps = ps, pe = pe)
            drag.start(DragItem.TaskItem(task, null), Offset.Zero, days = 1)
            return drag.wholeDay(friday, zone).also { drag.cancel() }
        }
        assertEquals(friday, day("2026-12-14T23:00:00+01:00", "2026-12-15T01:00:00+01:00"))
        // It keeps its days or its times there, so it goes by the day it is held at.
        assertEquals(friday.minusDays(1), day("2026-12-14", "2026-12-16"))
        assertEquals(friday.minusDays(1), day("2026-12-14T19:30:00+01:00", "2026-12-17T19:00:00+01:00"))
    }
}
