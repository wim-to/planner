package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class NotifyRestoreTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-16")
    private fun at(h: Int, m: Int = 0) = Dates.at(day, h * 60 + m, zone)

    private fun reminder(id: String, kind: ReminderKind, whenMs: Long, allDay: Boolean = false, at: Long = whenMs) =
        Reminder(id, at, kind, "x", whenMs, allDay, "task:1")

    @Test fun `a snoozed routine moment does not repeat before its snooze is over`() {
        val first = reminder("rt:a:2026-12-16:08:00:0", ReminderKind.ROUTINE, at(8))
        val repeat1 = reminder("rt:a:2026-12-16:08:00:1", ReminderKind.ROUTINE, at(8), at = at(8, 30))
        val repeat2 = reminder("rt:a:2026-12-16:08:00:2", ReminderKind.ROUTINE, at(8), at = at(9))
        val other = reminder("rt:b:2026-12-16:08:00:1", ReminderKind.ROUTINE, at(8), at = at(8, 30))
        val task = reminder("plan:1:a", ReminderKind.PLANNING, at(8, 30))
        // Snoozed at 8:10, back at 8:40: the 8:30 repeat waits, the 9:00 one and other reminders come.
        val left = NotifyRestore.withoutSnoozed(listOf(repeat1, repeat2, other, task), listOf(first to at(8, 40)))
        assertEquals(listOf(repeat2, other, task), left)
        // A combined one stands for its parts.
        val grp = Reminder("grp:r:1:", at(8), ReminderKind.ROUTINE, "", at(8), false, "tab:routines", parts = listOf(first))
        assertEquals(listOf(repeat2, other, task), NotifyRestore.withoutSnoozed(listOf(repeat1, repeat2, other, task), listOf(grp to at(8, 40))))
        assertEquals(listOf(repeat1), NotifyRestore.withoutSnoozed(listOf(repeat1), emptyList()))
    }

    @Test fun `a task or routine that showed comes back for a day`() {
        val task = reminder("plan:1:a", ReminderKind.PLANNING, at(9))
        assertTrue(NotifyRestore.keep(task, at(9), at(20), zone))
        assertFalse(NotifyRestore.keep(task, at(9), at(9) + Dates.DAY, zone))
        assertTrue(NotifyRestore.keep(reminder("rt:a:2026-12-16:08:00:0", ReminderKind.ROUTINE, at(8)), at(8), at(12), zone))
    }

    @Test fun `an event comes back only until it starts, a whole-day one or a birthday until its day ends`() {
        val event = reminder("ev:k:15", ReminderKind.EVENT, at(10), at = at(9, 45))
        assertTrue(NotifyRestore.keep(event, at(9, 45), at(9, 55), zone))
        assertFalse(NotifyRestore.keep(event, at(9, 45), at(10, 5), zone))
        val allDay = reminder("ev:k:d", ReminderKind.EVENT, at(0), allDay = true, at = at(8))
        assertTrue(NotifyRestore.keep(allDay, at(8), at(23, 59), zone))
        assertFalse(NotifyRestore.keep(allDay, at(8), at(0) + Dates.DAY, zone))
        val birthday = reminder("ev:b:b0@540", ReminderKind.BIRTHDAY, at(0), allDay = true, at = at(9))
        assertTrue(NotifyRestore.keep(birthday, at(9), at(18), zone))
    }

    @Test fun `a snooze due while the phone was off comes right away`() {
        assertEquals(at(10), NotifyRestore.snoozeAt(at(10), at(9)))
        assertEquals(at(11) + Reminders.LATE_DELAY_MS, NotifyRestore.snoozeAt(at(10), at(11)))
    }

    private val pills = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00", "20:00")))
    private val pill8 = Reminder("rt:r1:2026-12-16:08:00:0", at(8), ReminderKind.ROUTINE, "Pillen", at(8), false, "routine:r1")
    private val pill8again = pill8.copy(id = "rt:r1:2026-12-16:08:00:1", at = at(8, 30))

    @Test fun `a routine reminder that never showed comes late, once, the latest of its moment`() {
        val late = NotifyRestore.lateRoutines(listOf(pill8, pill8again), emptyList(), emptySet(), at(8, 40)) { true }
        assertEquals(listOf(pill8again.id), late.map { it.id })
        assertEquals(at(8, 40) + Reminders.LATE_DELAY_MS, late.single().at)
    }

    @Test fun `no late routine reminder when one of its moment showed, is still to come, or the moment is done`() {
        val now = at(8, 40)
        assertTrue(NotifyRestore.lateRoutines(listOf(pill8), emptyList(), setOf(pill8.id), now) { true }.isEmpty())
        assertTrue(NotifyRestore.lateRoutines(listOf(pill8), listOf(pill8again.copy(at = at(9))), emptySet(), now) { true }.isEmpty())
        assertTrue(NotifyRestore.lateRoutines(listOf(pill8), emptyList(), emptySet(), now) { false }.isEmpty())
        // The very first time nothing is known about what showed: nothing late.
        assertTrue(NotifyRestore.lateRoutines(listOf(pill8), emptyList(), null, now) { true }.isEmpty())
        // Low supply and count reminders never come late.
        val supply = pill8.copy(id = "rt:r1:2026-12-16:08:00:s")
        assertTrue(NotifyRestore.lateRoutines(listOf(supply), emptyList(), emptySet(), now) { true }.isEmpty())
    }

    @Test fun `a routine moment's state decides whether its reminder comes back`() {
        val now = LocalDateTime.of(2026, 12, 16, 8, 30)
        assertEquals("open", NotifyRestore.momentState(pill8, listOf(pills), emptyList(), now))
        assertTrue(NotifyRestore.stillOpen(NotifyRestore.momentState(pill8, listOf(pills), emptyList(), now)))
        val done = RoutineLog("l1", "r1", "2026-12-16", "08:00", "done", 1)
        val state = NotifyRestore.momentState(pill8, listOf(pills), listOf(done), now)
        assertEquals("done", state)
        assertFalse(NotifyRestore.notTicked(state))
        assertFalse(NotifyRestore.notTicked(NotifyRestore.momentState(pill8, emptyList(), emptyList(), now)))
        assertFalse(NotifyRestore.notTicked(NotifyRestore.momentState(pill8, listOf(pills.copy(paused = true)), emptyList(), now)))
        // Missed (more than an hour late) still comes back after a restart, but never comes late.
        val later = LocalDateTime.of(2026, 12, 16, 9, 30)
        assertTrue(NotifyRestore.notTicked(NotifyRestore.momentState(pill8, listOf(pills), emptyList(), later)))
        assertFalse(NotifyRestore.stillOpen(NotifyRestore.momentState(pill8, listOf(pills), emptyList(), later)))
    }

    @Test fun `an event's reminder stands only while the event is there at that time`() {
        val r = Reminder("ev:c|e:10", at(9, 50), ReminderKind.EVENT, "x", at(10), false, "event:c|e")
        val e = CalEvent("c", "e", "x", start = at(10), end = at(11))
        val other = CalEvent("c", "o", "y", start = at(12), end = at(13))
        assertTrue(NotifyRestore.eventStands(r, listOf(e, other)) { true })
        assertFalse("moved", NotifyRestore.eventStands(r, listOf(e.copy(start = at(14), end = at(15)))) { true })
        assertFalse("declined", NotifyRestore.eventStands(r, listOf(e.copy(attendees = listOf(Attendee("me@x.be", self = true, response = "declined"))))) { true })
        assertFalse("deleted", NotifyRestore.eventStands(r, listOf(other)) { true })
        assertTrue("not loaded", NotifyRestore.eventStands(r, listOf(other)) { false })
        assertTrue("nothing loaded", NotifyRestore.eventStands(r, emptyList()) { true })
        val made = r.copy(target = "event:c|" + Outbox.TEMP + "1")
        assertTrue("made offline", NotifyRestore.eventStands(made, listOf(other)) { true })
        val whole = r.copy(allDay = true, whenMs = at(0))
        assertTrue("another time zone", NotifyRestore.eventStands(whole, listOf(e.copy(start = at(6), allDay = true))) { true })
        assertFalse(NotifyRestore.eventStands(whole, listOf(e.copy(start = at(0) + Dates.DAY, allDay = true))) { true })
    }

    @Test fun `a reminder of an event that was moved says the new time while no other is to come`() {
        val r = Reminder("ev:c|e:30", at(9, 30), ReminderKind.EVENT, "x", at(10), false, "event:c|e")
        val e = CalEvent("c", "e", "x", start = at(10, 5), end = at(11))
        assertEquals(at(10, 5), NotifyRestore.eventMoved(r, listOf(e), at(9, 40))?.whenMs)
        assertNull("its new reminder is still to come", NotifyRestore.eventMoved(r, listOf(e.copy(start = at(11), end = at(12))), at(9, 40)))
        assertNull("over", NotifyRestore.eventMoved(r, listOf(e.copy(start = at(9, 35))), at(9, 40)))
        assertNull("deleted", NotifyRestore.eventMoved(r, emptyList(), at(9, 40)))
        assertNull("declined", NotifyRestore.eventMoved(r, listOf(e.copy(attendees = listOf(Attendee("me@x.be", self = true, response = "declined")))), at(9, 40)))
    }

    @Test fun `a reminder nobody saw is over only when it was surely done or skipped`() {
        val now = LocalDateTime.of(2026, 12, 16, 12, 0)
        fun log(state: String) = listOf(RoutineLog("l", "r1", "2026-12-16", "08:00", state, 1))
        fun over(r: Reminder, routines: List<Routine>, logs: List<RoutineLog> = emptyList()) = NotifyRestore.over(r, emptyList(), routines, logs, now, 1)
        assertTrue(over(pill8, listOf(pills), log("done")))
        assertTrue(over(pill8, listOf(pills), log("skipped")))
        assertFalse("missed", over(pill8, listOf(pills)))
        assertFalse("routines not loaded, or gone", over(pill8, emptyList()))
        assertFalse("paused", over(pill8, listOf(pills.copy(paused = true))))
        assertFalse("task not loaded", over(pill8.copy(id = "plan:t1:x", target = "task:t1"), emptyList()))
        val both = pill8.copy(id = "grp:1", parts = listOf(pill8, pill8.copy(id = "rt:r2:2026-12-16:08:00:0")))
        assertFalse("one of two still open", over(both, listOf(pills, pills.copy(id = "r2")), log("done")))
    }

    @Test fun `a low supply is not over once the dose is ticked off, only once it is filled up`() {
        val now = LocalDateTime.of(2026, 12, 16, 12, 0)
        val low = Routine(id = "r1", name = "Pillen", supply = Supply(stock = 2.0, warnLeft = 5.0))
        val supply = pill8.copy(id = "rt:r1:2026-12-16:08:00:s")
        val taken = listOf(RoutineLog("l", "r1", "2026-12-16", "08:00", "done", 1))
        assertFalse(NotifyRestore.over(supply, emptyList(), listOf(low), taken, now, 1))
        assertTrue(NotifyRestore.over(supply, emptyList(), listOf(low.copy(supply = Supply(stock = 30.0, warnLeft = 5.0))), taken, now, 1))
        assertFalse("not loaded", NotifyRestore.over(supply, emptyList(), emptyList(), taken, now, 1))
        assertFalse("paused", NotifyRestore.over(supply, emptyList(), listOf(low.copy(paused = true)), taken, now, 1))
    }

    @Test fun `a supply or count reminder stands while it still says something true`() {
        val now = LocalDateTime.of(2026, 12, 16, 12, 0)
        val low = Routine(id = "r1", name = "Pillen", supply = Supply(stock = 2.0, warnLeft = 5.0))
        val supply = pill8.copy(id = "rt:r1:2026-12-16:09:00:s")
        val stands = { r: Reminder, x: Routine, logs: List<RoutineLog> -> NotifyRestore.routineStands(r, listOf(x), logs, now, 1) }
        assertTrue(stands(supply, low, emptyList()))
        assertFalse("restocked", stands(supply, low.copy(supply = Supply(stock = 30.0, warnLeft = 5.0)), emptyList()))
        assertFalse("paused", stands(supply, low.copy(paused = true), emptyList()))
        assertFalse("deleted", NotifyRestore.routineStands(supply, emptyList(), emptyList(), now, 1))
        val water = Routine(id = "r1", name = "Water", repeat = "count", count = 1, period = "day")
        val count = pill8.copy(id = "rt:r1:2026-12-16:18:00:c")
        assertTrue(stands(count, water, emptyList()))
        assertFalse("done", stands(count, water, listOf(RoutineLog("l", "r1", "2026-12-16", "", "done", 1))))
        assertFalse("ticked", stands(pill8, pills, listOf(RoutineLog("l", "r1", "2026-12-16", "08:00", "done", 1))))
        assertTrue(stands(pill8, pills, emptyList()))
    }

    @Test fun `a task's reminder goes when the task is planned or due at another time since`() {
        val t = Task(id = "t", kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "notion:db", title = "x", statusGroup = "to_do", planProp = "Plan", ps = "2026-12-16", deadline = "2026-12-18")
        fun r(id: String, kind: ReminderKind) = Reminder(id, at(9), kind, "x", at(9), true, "task:t")
        val plan = r("plan:t:2026-12-16", ReminderKind.PLANNING)
        assertTrue(NotifyRestore.taskStands(plan, t))
        assertFalse(NotifyRestore.taskStands(plan, t.copy(ps = "2026-12-20")))
        assertFalse(NotifyRestore.taskStands(plan, t.copy(statusGroup = "complete")))
        val timed = r("plan:t:2026-12-16T14:00:00+01:00", ReminderKind.PLANNING)
        assertTrue("as Notion writes it back", NotifyRestore.taskStands(timed, t.copy(ps = "2026-12-16T14:00:00.000+01:00")))
        assertFalse(NotifyRestore.taskStands(timed, t.copy(ps = "2026-12-16T15:00:00.000+01:00")))
        val late = r("late:t:2026-12-16:2026-12-17", ReminderKind.OVERDUE)
        assertTrue(NotifyRestore.taskStands(late, t))
        assertFalse(NotifyRestore.taskStands(late, t.copy(ps = null)))
        val due = r("due:t:2026-12-18", ReminderKind.DEADLINE)
        assertTrue(NotifyRestore.taskStands(due, t))
        assertFalse(NotifyRestore.taskStands(due, t.copy(deadline = null)))
    }
}
