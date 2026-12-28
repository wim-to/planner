package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * The structure fixes of 2026-12-15 (slot project by id, one way to recognise events, following
 * slots, pruning plans, old pages Ingepland). Twins of the web app's planning.test.js and
 * routineEvents.test.js.
 */
class StructureTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val settings = PlannerSettings(
        projects = listOf(
            Project("p1", "Algemeen", "#3949AB", slotCal = "slots"),
            Project("p2", "Klant", "#B5531C", slotCal = "klant"),
        ),
    )
    private val a = "a".repeat(32)

    private fun at(hm: String) = Dates.parse("2026-11-28T$hm:00", zone)!!
    private fun iso(hm: String) = "2026-11-28T$hm:00+01:00"
    private fun slot(desc: String, title: String = "Algemeen", cal: String = "slots", projectId: String? = null) =
        CalEvent(cal, "s1", title, description = desc, start = at("09:00"), end = at("11:00"), projectId = projectId)

    @Test
    fun `a slot's project comes from its id first, then its Project line, the title and its calendar`() {
        val desc = Slots.format("Algemeen", emptyList())
        // Renamed project: the id still finds it.
        assertEquals("p2", Slots.parse(slot(desc, projectId = "p2"), settings).projectId)
        assertEquals("p1", Slots.parse(slot(desc), settings).projectId)
        // A Project line no project has: none, not the calendar's project.
        assertNull(Slots.parse(slot(Slots.format("Ander", emptyList())), settings).projectId)
        // No line: the title, else the one project that keeps its slots in the calendar.
        assertEquals("p2", Slots.parse("", "Klant", settings).projectId)
        assertEquals("p2", Slots.parse("Tijdslot van de Planner\n", "Iets", settings, "klant").projectId)
        assertNull(Slots.parse("Tijdslot van de Planner\n", "Iets", settings, "elders").projectId)
    }

    @Test
    fun `the project property is the hidden plannerProject`() {
        val prop = Slots.projectProp("p1")["extendedProperties"]!!.jsonObject
        assertEquals("p1", prop["private"]!!.jsonObject[EventStyle.PROJECT]!!.jsonPrimitive.content)
    }

    @Test
    fun `events are recognised in one place`() {
        val desc = Slots.format("Algemeen", emptyList())
        assertEquals(EventKinds.Kind.SLOT, EventKinds.of(slot(desc), settings))
        assertEquals("p1", EventKinds.projectId(slot(desc), settings))
        val routine = CalEvent("slots", "r1", "Pil", start = at("08:00"), end = at("08:05"), routineId = "abc")
        assertEquals(EventKinds.Kind.ROUTINE, EventKinds.of(routine, settings))
        val meeting = CalEvent("work", "m1", "Overleg", start = at("14:00"), end = at("15:00"), attendees = listOf(Attendee("me@x", self = true), Attendee("you@x")))
        assertEquals(EventKinds.Kind.MEETING, EventKinds.of(meeting, settings))
        val plain = CalEvent("work", "e1", "Lunch", start = at("12:00"), end = at("13:00"), projectId = "p2")
        assertEquals(EventKinds.Kind.EVENT, EventKinds.of(plain, settings))
        assertEquals("p2", EventKinds.projectId(plain, settings))
    }

    @Test
    fun `a slot task with only a start counts by its start`() {
        val desc = Slots.format("Algemeen", listOf("A" to "https://www.notion.so/$a"))
        val task = Task(id = a, kind = SourceKind.NOTION, url = "https://www.notion.so/x-$a", projectId = "p1", sourceKey = "notion:db", title = "A", planProp = "Plan", ps = iso("09:00"), pe = null)
        val same = MembershipRules.compute(listOf(slot(desc)), listOf(task), settings, emptyMap(), zone)
        assertEquals(listOf(a), same.members["slots|s1"]!!.map { it.id })
        assertTrue(same.corrections.isEmpty())
        val inside = MembershipRules.compute(listOf(slot(desc)), listOf(task.copy(ps = iso("10:45"))), settings, emptyMap(), zone)
        assertEquals(listOf(a), inside.members["slots|s1"]!!.map { it.id })
        val before = MembershipRules.compute(listOf(slot(desc)), listOf(task.copy(ps = iso("08:30"))), settings, emptyMap(), zone)
        assertTrue(before.members["slots|s1"]!!.isEmpty())
        assertTrue(before.corrections.isEmpty())
    }

    @Test
    fun `only long-past plannings of tasks that are no longer loaded go`() {
        val today = LocalDate.of(2026, 12, 15)
        val plans = mapOf(
            "open" to PlanValues("2026-01-01", null),
            "goneLong" to PlanValues("2026-01-01T09:00:00+01:00", "2026-01-01T10:00:00+01:00"),
            "goneLongPlan" to PlanValues("2026-01-01", "2026-12-01"),
            "goneRecent" to PlanValues("2026-12-01", null),
            "unreadable" to PlanValues("??", null),
            "abcd-ef12" to PlanValues("2026-01-01", null),
        )
        val out = Planning.prunePlans(plans, listOf("open", "ABCDEF12"), today)
        assertEquals(setOf("open", "goneLongPlan", "goneRecent", "abcd-ef12"), out.keys)
        val kept = mapOf("open" to PlanValues("2026-01-01", null))
        assertSame(kept, Planning.prunePlans(kept, listOf("open"), today))
        // The deadlines Planner keeps go the same way.
        val deadlines = mapOf("open" to "2020-01-01", "gone" to "2020-01-01T10:00:00+01:00", "soon" to today.toString())
        assertEquals(setOf("open", "soon"), Planning.pruneDeadlines(deadlines, listOf("open"), today).keys)
    }

    @Test
    fun `old pages Ingepland are found, with whether an event already holds the moment`() {
        val r = Routines.normalize(Routine(id = "aaaa-bbbb", name = "Pil", times = listOf("08:00")))
        val logs = listOf(
            RoutineLog("p1", "aaaabbbb", "2026-12-14", "08:00", "planned"),
            RoutineLog("p2", "aaaabbbb", "2026-12-15", "08:00", "planned"),
            RoutineLog("p3", "aaaabbbb", "2026-12-15", "08:00", "done"),
            RoutineLog("tmp-1", "aaaabbbb", "2026-12-16", null, "planned"),
            RoutineLog("p4", "ccccdddd", "2026-12-16", null, "planned"),
        )
        val events = listOf(RoutineLog("ev:c|e", "aaaabbbb", "2026-12-15", "08:00", "planned"))
        val out = RoutineEvents.legacyPlanned(logs, listOf(r), events) { it.startsWith("tmp-") }
        assertEquals(listOf("p1" to false, "p2" to true), out.map { it.log.id to it.covered })
    }

    @Test
    fun `the top-level slot calendar of before is read into projects and no longer written`() {
        val doc = SettingsCodec.encode(PlannerSettings(projects = listOf(Project("p1", "Algemeen", "#3949AB", slotCal = "slots"))))
        assertNull(doc["slotCal"])
        assertTrue((doc["projects"] as kotlinx.serialization.json.JsonArray)[0] is JsonObject)
    }
}
