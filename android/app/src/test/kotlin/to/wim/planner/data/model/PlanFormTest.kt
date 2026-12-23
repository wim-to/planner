package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlanFormTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.of(2026, 12, 9)
    private val settings = PlannerSettings(projects = listOf(Project(id = "p1", name = "Van Dam", color = "#8e5cd9", slotCal = "slots")))

    private fun at(d: LocalDate, minute: Int) = Dates.at(d, minute, zone)
    private fun slot(id: String, d: LocalDate, startMin: Int, project: String = "Van Dam") =
        CalEvent("slots", id, project, description = "Tijdslot van de Planner\nProject: $project", start = at(d, startMin), end = at(d, startMin + 120))

    @Test
    fun `fields of a planning are empty, a whole day, or a day with start and end`() {
        assertEquals(PlanFields(null, null, null), PlanForm.of(null, zone))
        assertEquals(PlanFields(day, null, null), PlanForm.of(Plan(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1), zone), true), zone))
        assertEquals(PlanFields(day, 600, 690), PlanForm.of(Plan(at(day, 600), at(day, 690), false), zone))
        assertEquals(PlanFields(day, 1380, 1440), PlanForm.of(Plan(at(day, 1380), Dates.startOfDay(day.plusDays(1), zone), false), zone))
    }

    @Test
    fun `no day unplans, no start is the whole day`() {
        val saved = PlanFields(day, 600, 660)
        assertEquals(PlanChange.Unplan, PlanForm.change(saved, PlanFields(null, null, null), null, null, zone))
        val allDay = PlanForm.change(saved, PlanForm.withStart(saved, null), null, null, zone) as PlanChange.At
        assertTrue(allDay.plan.allDay)
        assertEquals(PlanChange.None, PlanForm.change(saved, saved.copy(), null, null, zone))
    }

    @Test
    fun `a start keeps the length, from the whole day it has no end, never past midnight`() {
        assertEquals(PlanFields(day, 840, 930), PlanForm.withStart(PlanFields(day, 600, 690), 840))
        assertEquals(PlanFields(day, 540, null), PlanForm.withStart(PlanFields(day, null, null), 540))
        assertEquals(PlanFields(day, 720, null), PlanForm.withStart(PlanFields(day, 600, null), 720))
        assertEquals(PlanFields(day, 1380, 1440), PlanForm.withStart(PlanFields(day, 1320, 1410), 1380))
        assertEquals(PlanFields(day.plusDays(1), 600, 690), PlanForm.withDay(PlanFields(day, 600, 690), day.plusDays(1)))
    }

    @Test
    fun `a start without an end is a moment that stores no end`() {
        val moment = PlanFields(day, 600, null)
        assertTrue(PlanForm.valid(moment))
        val change = PlanForm.change(PlanFields(day, 600, 660), moment, null, null, zone) as PlanChange.At
        assertTrue(change.plan.noEnd)
        assertEquals(at(day, 600), change.plan.start)
        assertEquals(null, Planning.values(change.plan, zone).pe)
        assertEquals(PlanChange.None, PlanForm.change(moment, moment.copy(), null, null, zone))
        assertEquals(moment, PlanForm.of(Plan(at(day, 600), at(day, 660), false), zone, noEnd = true))
        // A stored start without an end reads back as a moment, so undo or a move keeps no end.
        val stored = Planning.planOf(Dates.offsetIso(at(day, 600), zone), null, zone)!!
        assertTrue(stored.noEnd)
        assertEquals(null, Planning.values(stored, zone).pe)
    }

    @Test
    fun `an end at or before the start is not saved`() {
        val bad = PlanFields(day, 600, 540)
        assertFalse(PlanForm.valid(bad))
        assertFalse(PlanForm.valid(PlanFields(day, 600, 600)))
        assertEquals(PlanChange.None, PlanForm.change(PlanFields(null, null, null), bad, null, null, zone))
    }

    @Test
    fun `a slot picked puts the task into it and leaving it plans the task on its own`() {
        val s = slot("a", day, 600)
        val into = PlanForm.change(PlanFields(null, null, null), PlanFields(null, null, null), null, s, zone) as PlanChange.IntoSlot
        assertEquals(s.key, into.key)
        assertEquals(Plan(s.start, s.end, false), into.plan)
        // In the slot, nothing changed.
        val inSlot = PlanForm.of(Plan(s.start, s.end, false), zone)
        assertEquals(PlanChange.None, PlanForm.change(inSlot, inSlot, s.key, s, zone))
        // Out of it with the same times: still a planning of its own, which takes it out.
        assertEquals(PlanChange.At(Plan(s.start, s.end, false), leave = true), PlanForm.change(inSlot, inSlot, s.key, null, zone))
    }

    @Test
    fun `slot choices are the project's coming slots, soonest first, plus the current one`() {
        val now = at(LocalDate.of(2026, 12, 4), 540)
        val events = listOf(slot("c", day.plusDays(1), 540), slot("a", LocalDate.of(2026, 12, 3), 540), slot("b", day, 600), slot("x", day, 840, "Ander"))
        assertEquals(listOf("b", "c"), PlanForm.slotChoices(events, settings, "p1", now, null).map { it.id })
        assertEquals(listOf("a", "b", "c"), PlanForm.slotChoices(events, settings, "p1", now, events[1].key).map { it.id })
        assertEquals(emptyList<CalEvent>(), PlanForm.slotChoices(events, settings.copy(projects = settings.projects.map { it.copy(slotCal = null) }), "p1", now, null))
        // The other projects' coming slots, found by typing in the menu (Wim, 2026-12-20).
        val more = PlanForm.slotChoicesMore(events, settings, "p1", now).map { it.id }
        assertTrue("x" in more)
        assertTrue(more.none { it in setOf("a", "b", "c") })
    }

    /** A planning over midnight or several days could not be saved, or shrank to one day (audit 2026-12-22). */
    @Test
    fun `a planning that ends on a later day keeps its length`() {
        val night = PlanForm.of(Plan(at(day, 1380), at(day.plusDays(1), 60), false), zone)
        assertEquals(PlanFields(day, 1380, 60, 1, true), night)
        assertTrue(PlanForm.valid(night))
        assertEquals(PlanChange.None, PlanForm.change(night, night.copy(), null, null, zone))
        val moved = PlanForm.withDay(night, day.plusDays(3))
        assertEquals(PlanChange.At(Plan(at(day.plusDays(3), 1380), at(day.plusDays(4), 60), false)), PlanForm.change(night, moved, null, null, zone))
        // Another start keeps the two hours; another end is the first time that hour comes.
        assertEquals(PlanFields(day, 1200, 1320, 0, true), PlanForm.withStart(night, 1200))
        assertEquals(PlanFields(day, 1410, 90, 1, true), PlanForm.withStart(night, 1410))
        assertEquals(PlanFields(day, 1320, 1440, 0, true), PlanForm.withStart(night, 1320))
        assertEquals(PlanFields(day, 1380, 1410, 0, true), PlanForm.withEnd(night, 1410))
        assertEquals(PlanFields(day, 1380, 120, 1, true), PlanForm.withEnd(night, 120))
        // Step by step (the time dial) past midnight and back, or cleared and picked again: nothing is lost.
        assertEquals(night.copy(end = 15), PlanForm.withEnd(PlanForm.withEnd(PlanForm.withEnd(night, 1440), 1425), 15))
        assertEquals(night, PlanForm.withStart(PlanForm.withStart(night, 1320), 1380))
        val open = PlanForm.withEnd(night, null)
        assertEquals(true, PlanForm.plan(open, zone)?.noEnd)
        assertEquals(null, open.lastDay)
        assertEquals(night, PlanForm.withEnd(open, 60))
        assertEquals(null, PlanForm.withStart(night, null).lastDay)
        // Longer than a day: the last day stays when the hour changes.
        val long = PlanForm.of(Plan(at(day, 840), at(day.plusDays(2), 600), false), zone)
        assertEquals(PlanFields(day, 840, 600, 2), long)
        assertEquals(PlanFields(day, 840, 900, 2), PlanForm.withEnd(long, 900))
        assertEquals(day.plusDays(2), long.lastDay)
        val next = PlanForm.of(Plan(at(day, 600), at(day.plusDays(1), 720), false), zone)
        assertEquals(next, PlanForm.withEnd(PlanForm.withEnd(next, 540), 720))
    }

    @Test
    fun `whole days keep how many they are on another day`() {
        val plan = Plan(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(3), zone), true)
        val saved = PlanForm.of(plan, zone)
        assertEquals(PlanFields(day, null, null, 2), saved)
        assertEquals(3, PlanForm.wholeDays(plan, zone))
        val moved = PlanForm.change(saved, PlanForm.withDay(saved, day.plusDays(1)), null, null, zone)
        assertEquals(PlanChange.At(Plan(Dates.startOfDay(day.plusDays(1), zone), Dates.startOfDay(day.plusDays(4), zone), true)), moved)
    }
}
