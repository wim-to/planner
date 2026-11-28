package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class MembershipTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val settings = PlannerSettings(slotCal = "slots", projects = listOf(Project("p1", "Algemeen", "#3949AB")))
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
    fun `slot tasks follow the description order and its time`() {
        val desc = Slots.format("Algemeen", listOf("B" to "https://www.notion.so/$b", "A" to "https://www.notion.so/$a"))
        val tasks = listOf(task(a, iso("09:00"), iso("11:00")), task(b, iso("09:30"), iso("10:00")))
        val m = MembershipRules.compute(listOf(slot(desc)), tasks, settings, emptyMap(), zone)
        assertEquals(listOf(b, a), m.members["slots|s1"]!!.map { it.id })
        assertEquals(listOf(b), m.corrections.map { it.first.id })
        assertEquals(Plan(at("09:00"), at("11:00"), false), m.corrections[0].second)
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
}
