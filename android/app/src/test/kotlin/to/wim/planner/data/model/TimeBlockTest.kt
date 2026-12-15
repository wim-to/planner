package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** Tijd blokkeren (docs/redesign/step3.md section 4; Windows/web lib/timeBlock.test.js). */
class TimeBlockTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val projects = listOf(Project("p1", "Algemeen", "#3F51B5", slotCal = "slots"))
    private val settings = PlannerSettings(projects = projects)
    private fun at(hm: String) = Dates.parse("2026-11-28T$hm:00", zone)!!
    private fun iso(hm: String) = "2026-11-28T$hm:00+01:00"

    private fun task(ps: String?, pe: String? = null, project: String = "p1", done: Boolean = false) = Task(
        id = "t1", kind = SourceKind.NOTION, url = "https://www.notion.so/t1", projectId = project, sourceKey = "notion:db",
        title = "Taak", planProp = "Plan", ps = ps, pe = pe, statusGroup = if (done) "complete" else "to_do",
    )

    @Test fun `a task planned at a time with a project, not in a block, offers Tijd blokkeren`() {
        assertTrue(TimeBlock.offerTask(task(iso("09:00"), iso("10:00")), null, projects, zone))
        // In a block or meeting already, without a project, for the whole day, not planned or done: hidden.
        assertFalse(TimeBlock.offerTask(task(iso("09:00"), iso("10:00")), "slots|s1", projects, zone))
        assertFalse(TimeBlock.offerTask(task(iso("09:00"), iso("10:00"), project = "gone"), null, projects, zone))
        assertFalse(TimeBlock.offerTask(task("2026-11-28"), null, projects, zone))
        assertFalse(TimeBlock.offerTask(task(null), null, projects, zone))
        assertFalse(TimeBlock.offerTask(task(iso("09:00"), iso("10:00"), done = true), null, projects, zone))
    }

    @Test fun `a routine moment at a time with a project, not in a block, offers Tijd blokkeren`() {
        val r = Routine(id = "b".repeat(32), name = "Pil", project = "algemeen")
        assertTrue(TimeBlock.offerRoutine(r, "09:00", projects, inBlock = false))
        assertFalse(TimeBlock.offerRoutine(r, null, projects, inBlock = false))
        assertFalse(TimeBlock.offerRoutine(r, "09:00", projects, inBlock = true))
        assertFalse(TimeBlock.offerRoutine(r.copy(project = "Weg"), "09:00", projects, inBlock = false))
    }

    @Test fun `a block holds the open timed moment of its routines nearest its start, one block each`() {
        val r = Routine(id = "b".repeat(32), name = "Pil", project = "Algemeen")
        val desc = Slots.format("Algemeen", listOf("Pil" to "https://www.notion.so/Pil-${"b".repeat(32)}"))
        val block = CalEvent("slots", "s1", "Algemeen", description = desc, start = at("09:00"), end = at("11:00"), projectId = "p1")
        val later = block.copy(id = "s2", start = at("14:00"), end = at("15:00"))
        fun m(id: String, time: String?, state: String = "planned", day: String = "2026-11-28") = CalMoment(id, day, r, time, state, null)
        val moments = listOf(m("a", "08:00"), m("b", "10:00"), m("c", null), m("d", "09:00", "done"), m("e", "09:00", day = "2026-11-29"))
        // Nearest to 09:00 of the open timed ones that day: a (08:00) and b (10:00) tie, the first wins; the later block takes the other.
        assertEquals(mapOf("a" to block.key, "b" to later.key), TimeBlock.routineHosts(moments, listOf(later, block), settings, zone))
        assertEquals(emptyMap<String, String>(), TimeBlock.routineHosts(moments, listOf(block.copy(description = Slots.format("Algemeen", emptyList()))), settings, zone))
    }

    @Test fun `a routine is in a block that lists its Notion page that day`() {
        val r = Routine(id = "b".repeat(32), name = "Pil", project = "Algemeen")
        val desc = Slots.format("Algemeen", listOf("Pil" to "https://www.notion.so/Pil-${"b".repeat(32)}"))
        val block = CalEvent("slots", "s1", "Algemeen", description = desc, start = at("09:00"), end = at("11:00"), projectId = "p1")
        assertTrue(TimeBlock.routineInBlock(r, at("10:00"), listOf(block), settings, zone))
        // Another day, or a block without it: not in one.
        assertFalse(TimeBlock.routineInBlock(r, at("10:00") + 86_400_000L, listOf(block), settings, zone))
        val empty = block.copy(description = Slots.format("Algemeen", emptyList()))
        assertFalse(TimeBlock.routineInBlock(r, at("10:00"), listOf(empty), settings, zone))
    }
}
