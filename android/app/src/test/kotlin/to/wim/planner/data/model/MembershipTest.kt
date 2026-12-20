package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class MembershipTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val settings = PlannerSettings(projects = listOf(Project("p1", "Algemeen", "#3949AB", slotCal = "slots")))
    private val a = "a".repeat(32)
    private val b = "b".repeat(32)

    private fun at(hm: String) = Dates.parse("2026-11-28T$hm:00", zone)!!

    private fun iso(hm: String) = "2026-11-28T$hm:00+01:00"

    private fun task(id: String, ps: String?, pe: String?, title: String = id.take(3)) =
        Task(id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/x-$id", projectId = "p1", sourceKey = "notion:db", title = title, planProp = "Plan", ps = ps, pe = pe)

    private fun slot(desc: String, start: String = "09:00", end: String = "11:00") =
        CalEvent("slots", "s1", "Algemeen", description = desc, start = at(start), end = at(end))

    private fun meeting(start: String = "14:00", end: String = "15:00", declined: Boolean = false) = CalEvent(
        "work", "m1", "Overleg", start = at(start), end = at(end),
        attendees = listOf(Attendee("me@x", self = true, response = if (declined) "declined" else "accepted"), Attendee("you@x")),
    )

    @Test
    fun `slot tasks follow the description order and keep their own time inside it (Wim, 2026-12-19)`() {
        val desc = Slots.format("Algemeen", listOf("B" to "https://www.notion.so/$b", "A" to "https://www.notion.so/$a"))
        val tasks = listOf(task(a, iso("09:00"), iso("11:00")), task(b, iso("09:30"), iso("10:00")))
        val m = MembershipRules.compute(listOf(slot(desc)), tasks, settings, emptyMap(), zone)
        assertEquals(listOf(b, a), m.members["slots|s1"]!!.map { it.id })
        assertTrue(m.corrections.isEmpty())
    }

    @Test
    fun `a slot task planned outside the slot on its day is not in it and not planned back`() {
        val desc = Slots.format("Algemeen", listOf("A" to "https://www.notion.so/$a", "B" to "https://www.notion.so/$b"))
        val tasks = listOf(task(a, iso("10:30"), iso("11:30")), task(b, iso("08:00"), iso("08:30")))
        val m = MembershipRules.compute(listOf(slot(desc)), tasks, settings, emptyMap(), zone)
        assertTrue(m.members["slots|s1"]!!.isEmpty())
        assertEquals(null, m.hostOf[a])
        assertTrue(m.corrections.isEmpty())
    }

    @Test
    fun `a completed task leaves the slot in the calendar but stays among its done tasks (Wim, 2026-12-11)`() {
        val c = "c".repeat(32)
        val desc = Slots.format("Algemeen", listOf("A" to "https://www.notion.so/$a", "B" to "https://www.notion.so/$b", "C (gone)" to "https://www.notion.so/C-$c"), listOf(null, null, 30))
        val done = task(a, iso("09:00"), iso("11:00"), title = "A").copy(statusGroup = "complete")
        val open = task(b, iso("09:00"), iso("11:00"), title = "B")
        val m = MembershipRules.compute(listOf(slot(desc)), listOf(done, open), settings, emptyMap(), zone)
        assertEquals(listOf(b), m.members["slots|s1"]!!.map { it.id })
        assertEquals(null, m.hostOf[a])
        // Done and still loaded: the task itself; no longer loaded (done, after a reload): what the slot says.
        val finished = m.done["slots|s1"]!!
        assertEquals(listOf(a, c), finished.map { it.id })
        assertEquals(done, finished[0].task)
        assertEquals("C (gone)", finished[1].title)
        assertEquals("https://www.notion.so/C-$c", finished[1].url)
        assertEquals(null, finished[1].task)
    }

    @Test
    fun `an open google task joined through its own link stays open in the slot (2026-12-20)`() {
        // Google's link holds the web id, the task the API id: the slot must still find the open task.
        val g = task("gtasks:WGs3X3FSMm1WYjljVDRMdw", iso("10:00"), null, title = "Bellen")
            .copy(kind = SourceKind.GTASKS, url = "https://tasks.google.com/task/Xk7_qR2mVb9cT4Lw?sa=6")
        val desc = Slots.format("Algemeen", listOf(g.title to g.url))
        val m = MembershipRules.compute(listOf(slot(desc)), listOf(g), settings, emptyMap(), zone)
        assertEquals(listOf(g.id), m.members["slots|s1"]!!.map { it.id })
        assertEquals(null, m.done["slots|s1"])
    }

    @Test
    fun `a slot task planned on another day is not inside the slot`() {
        val desc = Slots.format("Algemeen", listOf("A" to "https://www.notion.so/$a"))
        val tasks = listOf(task(a, "2026-11-29T09:00:00+01:00", "2026-11-29T10:00:00+01:00"))
        val m = MembershipRules.compute(listOf(slot(desc)), tasks, settings, emptyMap(), zone)
        assertTrue(m.members["slots|s1"]!!.isEmpty())
    }

    @Test
    fun `meetings only hold explicitly linked tasks`() {
        val tasks = listOf(task(a, iso("14:00"), iso("15:00")), task(b, iso("14:00"), iso("15:00")))
        val links = mapOf("notion:$a" to MeetingLink("work", "m1"))
        val m = MembershipRules.compute(listOf(meeting()), tasks, settings, links, zone)
        assertEquals(listOf(a), m.members["work|m1"]!!.map { it.id })
        assertEquals(null, m.hostOf[b]) // same time, no link: a loose task
        assertTrue(m.corrections.isEmpty())
    }

    @Test
    fun `a linked task follows its moved meeting`() {
        val tasks = listOf(task(a, iso("14:00"), iso("15:00")))
        val m = MembershipRules.compute(listOf(meeting("16:00", "17:00")), tasks, settings, mapOf("notion:$a" to MeetingLink("work", "m1")), zone)
        assertEquals(Plan(at("16:00"), at("17:00"), false), m.corrections.single().second)
    }

    @Test
    fun `a linked task keeps its own time inside its event (Wim, 2026-12-20)`() {
        val tasks = listOf(task(a, iso("13:00"), iso("14:00")), task(b, iso("15:00"), iso("16:00")))
        val links = mapOf("notion:$a" to MeetingLink("work", "m1"), "notion:$b" to MeetingLink("work", "m1"))
        val m = MembershipRules.compute(listOf(meeting("10:15", "15:30")), tasks, settings, links, zone)
        assertEquals(listOf(a, b), m.members["work|m1"].orEmpty().map { it.id })
        // Inside it stays; reaching past the end it gets the event's times.
        assertEquals(b, m.corrections.single().first.id)
        assertEquals(Plan(at("10:15"), at("15:30"), false), m.corrections.single().second)
    }

    @Test
    fun `a linked task without a planning is out of the meeting and not planned back (issue 244)`() {
        val tasks = listOf(task(a, null, null))
        val m = MembershipRules.compute(listOf(meeting()), tasks, settings, mapOf("notion:$a" to MeetingLink("work", "m1")), zone)
        assertEquals(null, m.hostOf[a])
        assertTrue(m.members["work|m1"].isNullOrEmpty())
        assertTrue(m.corrections.isEmpty())
    }

    @Test
    fun `declined meetings drop the link and missing ones are reported`() {
        val tasks = listOf(task(a, iso("14:00"), iso("15:00")), task(b, iso("14:00"), iso("15:00")))
        val links = mapOf("notion:$a" to MeetingLink("work", "m1"), "notion:$b" to MeetingLink("work", "gone"))
        val m = MembershipRules.compute(listOf(meeting(declined = true)), tasks, settings, links, zone)
        assertEquals(listOf("notion:$a"), m.drop)
        assertEquals(mapOf("notion:$b" to MeetingLink("work", "gone")), m.missing)
    }

    @Test
    fun `meeting tasks are ordered by planning start then title`() {
        val tasks = listOf(task(a, iso("14:30"), iso("15:00"), "Zeta"), task(b, iso("14:00"), iso("15:00"), "Alfa"))
        val links = mapOf("notion:$a" to MeetingLink("work", "m1"), "notion:$b" to MeetingLink("work", "m1"))
        val m = MembershipRules.compute(listOf(meeting()), tasks, settings, links, zone)
        assertEquals(listOf(b, a), m.members["work|m1"]!!.map { it.id })
    }

    @Test
    fun `overlapping blocks sit side by side`() {
        val p = Overlap.place(
            listOf(
                Overlap.Item("x", at("09:00"), at("10:00")),
                Overlap.Item("y", at("09:30"), at("10:30")),
                Overlap.Item("z", at("10:00"), at("11:00")),
                Overlap.Item("w", at("12:00"), at("13:00")),
            ),
        )
        assertEquals(Placement(0, 2), p["x"])
        assertEquals(Placement(1, 2), p["y"])
        assertEquals(Placement(0, 2), p["z"])
        assertEquals(Placement(0, 1), p["w"])
    }

    @Test
    fun `meeting tasks follow their order numbers, then planning start, then title`() {
        val c = "c".repeat(32)
        val tasks = listOf(task(a, iso("14:00"), iso("15:00"), "Alfa"), task(b, iso("14:00"), iso("15:00"), "Beta"), task(c, iso("14:00"), iso("15:00"), "Gamma"))
        val old = mapOf("notion:$a" to MeetingLink("work", "m1"), "notion:$b" to MeetingLink("work", "m1"), "notion:$c" to MeetingLink("work", "m1"))
        assertEquals(listOf(a, b, c), MembershipRules.compute(listOf(meeting()), tasks, settings, old, zone).members["work|m1"]!!.map { it.id })
        val ordered = old + ("notion:$c" to MeetingLink("work", "m1", 0)) + ("notion:$a" to MeetingLink("work", "m1", 1))
        assertEquals(listOf(c, a, b), MembershipRules.compute(listOf(meeting()), tasks, settings, ordered, zone).members["work|m1"]!!.map { it.id })
    }

    @Test
    fun `placing a task in a meeting numbers all its tasks and keeps other meetings`() {
        val links = mapOf("k1" to MeetingLink("work", "m1", 0), "k2" to MeetingLink("work", "m1", 1), "k3" to MeetingLink("work", "m1", 2), "x" to MeetingLink("work", "m2", 5))
        // k1 dragged down between k2 and k3 (the line at row 2).
        val moved = MeetingOrder.place(links, "work", "m1", listOf("k1", "k2", "k3"), "k1", 2)
        assertEquals(listOf("k2", "k1", "k3"), moved.filterValues { it.ev == "m1" }.entries.sortedBy { it.value.o }.map { it.key })
        assertEquals(MeetingLink("work", "m2", 5), moved["x"])
        val added = MeetingOrder.place(links, "work", "m1", listOf("k1", "k2", "k3"), "new", 1)
        assertEquals(listOf("k1", "new", "k2", "k3"), added.filterValues { it.ev == "m1" }.entries.sortedBy { it.value.o }.map { it.key })
    }

    @Test
    fun `a link to a calendar that is not loaded is neither looked up nor dropped`() {
        val missing = mapOf("k1" to MeetingLink("work", "m1"), "k2" to MeetingLink("other-account", "m2"))
        assertEquals(mapOf("k1" to MeetingLink("work", "m1")), MembershipRules.checkable(missing, listOf("work", "slots")))
        assertEquals(emptyMap<String, MeetingLink>(), MembershipRules.checkable(missing, emptyList()))
    }
}
