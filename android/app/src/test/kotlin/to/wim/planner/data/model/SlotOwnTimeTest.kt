package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** A task keeps its own time inside its time slot (Wim, 2026-12-19); Windows/web: planning.test.js followSlot / inSlotWindow. */
class SlotOwnTimeTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun at(hm: String, day: Int = 21) = Dates.parse("2026-12-${day}T$hm:00", zone)!!

    private fun iso(hm: String, day: Int = 21) = "2026-12-${day}T$hm:00+01:00"

    private fun task(ps: String?, pe: String?, service: Boolean = false) = Task(
        id = "t1", kind = if (service) SourceKind.CLICKUP else SourceKind.NOTION, url = "https://x", projectId = "p1", sourceKey = "s",
        title = "T", planProp = "Plan", ps = ps, pe = pe, planWhere = if (service) TaskDates.SERVICE else TaskDates.NOTION,
    )

    private val s0 get() = at("10:00")
    private val s1 get() = at("17:00")

    @Test
    fun `inside the window means starting at or after the slot and ending by its end`() {
        assertTrue(Slots.inWindow(task(iso("15:00"), iso("16:00")), s0, s1, zone))
        assertTrue(Slots.inWindow(task(iso("10:00"), iso("17:00")), s0, s1, zone))
        assertFalse(Slots.inWindow(task(iso("16:30"), iso("17:30")), s0, s1, zone))
        assertFalse(Slots.inWindow(task(iso("09:30"), iso("10:30")), s0, s1, zone))
        assertFalse(Slots.inWindow(task("2026-12-21", null), s0, s1, zone))
        assertFalse(Slots.inWindow(task(null, null), s0, s1, zone))
        // Only a start: counted by its start.
        assertTrue(Slots.inWindow(task(iso("16:45"), null), s0, s1, zone))
        assertFalse(Slots.inWindow(task(iso("17:00"), null), s0, s1, zone))
    }

    @Test
    fun `own time is shown only when it differs from the slot's`() {
        assertNull(Slots.ownTime(task(iso("10:00"), iso("17:00")), s0, s1, zone))
        assertNull(Slots.ownTime(task(iso("10:00"), null, service = true), s0, s1, zone))
        assertEquals(at("15:00"), Slots.ownTime(task(iso("15:00"), iso("16:00")), s0, s1, zone)!!.start)
        assertTrue(Slots.ownTime(task(iso("15:00"), null), s0, s1, zone)!!.noEnd)
    }

    @Test
    fun `joining a slot keeps a time inside it, else gives the slot's times`() {
        assertEquals(Plan(at("15:00"), at("16:00"), false), Slots.joinPlan(task(iso("15:00"), iso("16:00")), s0, s1, zone))
        assertEquals(Plan(s0, s1, false), Slots.joinPlan(task(iso("18:00"), iso("19:00")), s0, s1, zone))
        assertEquals(Plan(s0, s1, false), Slots.joinPlan(task(null, null), s0, s1, zone))
    }

    @Test
    fun `undoing a shorter slot gives every task its own time back (audit 2026-12-23, round 6)`() {
        val s2 = at("12:00")
        val short = at("11:00")
        val was = listOf(Plan(s0, short, false), Plan(short, s2, false))
        val went = was.map { p -> Slots.Went(p, Slots.follow(task(Dates.offsetIso(p.start, zone), Dates.offsetIso(p.end, zone)), s0, s2, s0, short, zone)!!) }
        assertEquals(listOf(Plan(s0, short, false), Plan(s0, short, false)), went.map { it.now })
        val now = task(iso("10:00"), iso("11:00"))
        assertEquals(was, went.map { Slots.followBack(now, s0, short, s0, s2, zone, it) })
        // Planned otherwise since, or a move that is not an undo: as always.
        val other = task(iso("10:30"), iso("10:45"))
        assertEquals(Slots.follow(other, s0, short, s0, s2, zone), Slots.followBack(other, s0, short, s0, s2, zone, went[1]))
        assertEquals(Slots.follow(now, s0, short, s0, s2, zone), Slots.followBack(now, s0, short, s0, s2, zone, null))
    }

    @Test
    fun `a moved or resized slot takes its tasks along, inside its new window`() {
        val t = task(iso("15:00"), iso("16:00"))
        // An hour later.
        assertEquals(Plan(at("16:00"), at("17:00"), false), Slots.follow(t, s0, s1, at("11:00"), at("18:00"), zone))
        // Shortened to 10:00-15:30: pushed back in at the end.
        assertEquals(Plan(at("14:30"), at("15:30"), false), Slots.follow(t, s0, s1, s0, at("15:30"), zone))
        // The slot's times stay the slot's times; longer than the new slot: the slot's times.
        assertEquals(Plan(at("09:00"), at("12:00"), false), Slots.follow(task(iso("10:00"), iso("17:00")), s0, s1, at("09:00"), at("12:00"), zone))
        assertEquals(Plan(s0, at("12:00"), false), Slots.follow(task(iso("11:00"), iso("15:00")), s0, s1, s0, at("12:00"), zone))
        // Another day: the same time of day there.
        assertEquals(Plan(at("15:00", 22), at("16:00", 22), false), Slots.follow(t, s0, s1, at("10:00", 22), at("17:00", 22), zone))
        // Without an end it keeps having none.
        val open = Slots.follow(task(iso("15:00"), null, service = true), s0, s1, at("12:00"), at("19:00"), zone)!!
        assertEquals(at("17:00"), open.start)
        assertTrue(open.noEnd)
        assertNull(Slots.follow(task("2026-12-21", null), s0, s1, s0, s1, zone))
    }
}
