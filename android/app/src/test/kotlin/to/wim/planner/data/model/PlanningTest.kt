package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlanningTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun at(day: String, hm: String) = Dates.parse("${day}T$hm:00", zone)!!

    private fun task(ps: String? = null, pe: String? = null, deadline: String? = null, id: String = "a".repeat(32), title: String = "T") =
        Task(id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/x-$id", projectId = "p1", sourceKey = "notion:db", title = title, planProp = "Plan", ps = ps, pe = pe, deadline = deadline)

    @Test
    fun `timed planning keeps its range and defaults to one hour`() {
        val p = Planning.planOf("2026-11-28T10:00:00+01:00", "2026-11-28T11:30:00+01:00", zone)!!
        assertEquals(90 * Dates.MINUTE, p.end - p.start)
        assertFalse(p.allDay)
        val one = Planning.planOf("2026-11-28T10:00:00+01:00", null, zone)!!
        assertEquals(Dates.HOUR, one.end - one.start)
    }

    @Test
    fun `all-day planning ends after its last day`() {
        val p = Planning.planOf("2026-11-28", "2026-11-30", zone)!!
        assertTrue(p.allDay)
        assertEquals(Dates.startOfDay(LocalDate.parse("2026-12-01"), zone), p.end)
        assertEquals(PlanValues("2026-11-28", "2026-11-30"), Planning.values(p, zone))
        assertEquals(PlanValues("2026-11-28", null), Planning.values(Planning.planOf("2026-11-28", null, zone), zone))
    }

    @Test
    fun `timed values are written as offset ISO`() {
        val v = Planning.values(Plan(at("2026-11-28", "14:15"), at("2026-11-28", "15:15"), false), zone)
        assertEquals("2026-11-28T14:15:00+01:00", v.ps)
        assertEquals("2026-11-28T15:15:00+01:00", v.pe)
        assertEquals(PlanValues(null, null), Planning.values(null, zone))
    }

    @Test
    fun `a task is in Taken when unplanned or planned before today`() {
        val now = at("2026-11-28", "12:00")
        assertTrue(Planning.inTaken(task(), now, zone))
        assertTrue(Planning.inTaken(task("2026-11-27T10:00:00+01:00"), now, zone))
        assertFalse(Planning.inTaken(task("2026-11-28T08:00:00+01:00"), now, zone))
        assertFalse(Planning.inTaken(task("2026-11-29"), now, zone))
    }

    @Test
    fun `snapping rounds to quarter hours`() {
        assertEquals(at("2026-11-28", "14:15"), Planning.snap(at("2026-11-28", "14:22"), zone))
        assertEquals(at("2026-11-28", "14:30"), Planning.snap(at("2026-11-28", "14:23"), zone))
        assertEquals(855, Planning.snapMinute(860))
        assertEquals(0, Planning.snapMinute(-20))
        assertEquals(24 * 60 - 15, Planning.snapMinute(24 * 60 + 5))
    }

    @Test
    fun `parse reads offsets, Z, local times and dates`() {
        assertEquals(at("2026-11-28", "10:00"), Dates.parse("2026-11-28T09:00:00.000Z", zone))
        assertEquals(at("2026-11-28", "10:00"), Dates.parse("2026-11-28T10:00:00+0100", zone))
        assertEquals(at("2026-11-28", "10:00"), Dates.parse("2026-11-28T10:00", zone))
        assertEquals(at("2026-11-28", "00:00"), Dates.parse("2026-11-28", zone))
        assertNull(Dates.parse("nonsense", zone))
    }

    @Test
    fun `tasks group by deadline in time order with planned ones apart`() {
        val today = LocalDate.parse("2026-11-25") // Wednesday
        val tasks = listOf(
            task(deadline = "2026-11-20", id = "1".repeat(32), title = "late"),
            task(deadline = "2026-11-25", id = "2".repeat(32), title = "today"),
            task(deadline = "2026-11-25", id = "3".repeat(32), title = "today planned", ps = "2026-11-25T10:00:00+01:00"),
            task(deadline = "2026-11-27", id = "4".repeat(32), title = "friday"),
            task(deadline = "2026-12-03", id = "5".repeat(32), title = "next week"),
            task(deadline = "2026-12-20", id = "6".repeat(32), title = "later"),
            task(id = "7".repeat(32), title = "none"),
        )
        val groups = TaskGrouping.group(tasks, today, listOf(today), 1, listOf("p1")) { it.ps != null }
        assertEquals(
            listOf(DeadlineGroup.Late, DeadlineGroup.Day(today), DeadlineGroup.ThisWeek, DeadlineGroup.NextWeek, DeadlineGroup.Later, DeadlineGroup.NoDeadline),
            groups.map { it.group },
        )
        assertEquals(listOf("today"), groups[1].open.map { it.title })
        assertEquals(listOf("today planned"), groups[1].planned.map { it.title })
    }

    @Test
    fun `tomorrow is its own group, also at the end of the week`() {
        val sunday = LocalDate.parse("2026-11-29")
        val tasks = listOf(
            task(deadline = "2026-11-30", id = "1".repeat(32), title = "monday"),
            task(deadline = "2026-12-02", id = "2".repeat(32), title = "wednesday"),
            task(deadline = "2026-12-07", id = "3".repeat(32), title = "week after"),
        )
        val groups = TaskGrouping.group(tasks, sunday, listOf(sunday), 1, listOf("p1")) { false }
        assertEquals(listOf(DeadlineGroup.Day(LocalDate.parse("2026-11-30")), DeadlineGroup.NextWeek, DeadlineGroup.Later), groups.map { it.group })
    }

    @Test
    fun `visible days and today come first, in time order`() {
        val saturday = LocalDate.parse("2026-11-28")
        val visible = listOf(LocalDate.parse("2026-12-01"))
        val tasks = listOf(
            task(deadline = "2026-12-03", id = "1".repeat(32), title = "thursday"),
            task(deadline = "2026-12-01", id = "2".repeat(32), title = "tuesday"),
            task(deadline = "2026-11-28", id = "3".repeat(32), title = "today"),
            task(deadline = "2026-11-30", id = "4".repeat(32), title = "monday"),
        )
        val groups = TaskGrouping.group(tasks, saturday, visible, 1, listOf("p1")) { false }
        assertEquals(
            listOf(DeadlineGroup.Day(saturday), DeadlineGroup.NextWeek, DeadlineGroup.Day(LocalDate.parse("2026-12-01"))),
            groups.map { it.group },
        )
        assertEquals(listOf("monday", "thursday"), groups[1].open.map { it.title })
    }

    @Test
    fun `week start follows the setting`() {
        val wed = LocalDate.parse("2026-11-25")
        assertEquals(LocalDate.parse("2026-11-23"), Dates.weekStartOf(wed, 1))
        assertEquals(LocalDate.parse("2026-11-22"), Dates.weekStartOf(wed, 7))
    }
}
