package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** The date model of task sources: the same cases as Windows' taskDates.test.js. */
class TaskDatesTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val notion = NotionSource("db", "Taken")

    private fun task(id: String = "0123456789abcdef0123456789abcdef", kind: SourceKind = SourceKind.NOTION, deadline: String? = null, deadlineFull: String? = null) =
        Task(id = id, kind = kind, url = "", projectId = "p", sourceKey = "k", title = "T", deadline = deadline, deadlineFull = deadlineFull)

    @Test
    fun `the date model of each kind of source`() {
        assertEquals(DateModel(TaskDates.NOTION, false), TaskDates.model(notion, DateFields("Gepland", "Deadline")))
        assertEquals(DateModel(TaskDates.PLANNER, false), TaskDates.model(notion, DateFields(null, "Deadline")))
        assertEquals(DateModel(TaskDates.NOTION, true), TaskDates.model(notion, DateFields("Gepland", null)))
        assertEquals(DateModel(TaskDates.PLANNER, false), TaskDates.model(ClickUpSource("list", "1", "L")))
        assertEquals(DateModel(TaskDates.PLANNER, false), TaskDates.model(GoogleTasksSource("l", "L", dateIs = TaskSource.DEADLINE)))
        assertEquals(DateModel(TaskDates.SERVICE, true), TaskDates.model(GoogleTasksSource("l", "L", dateIs = TaskSource.PLANNING)))
        assertEquals(DateModel(TaskDates.SERVICE, true), TaskDates.model(ClickUpSource("list", "1", "L", dateIs = TaskSource.PLANNING)))
    }

    @Test
    fun `a chosen source keeps exactly its choice, an older one the stored names or the guess`() {
        val dates = listOf("Gepland", "Deadline", "Gemaakt")
        assertEquals(DateFields(null, "Deadline"), TaskDates.sourceFields(notion.copy(manual = true, deadline = "Deadline"), dates))
        assertEquals(DateFields(null, null), TaskDates.sourceFields(notion.copy(manual = true, planning = "Weg"), dates))
        assertEquals(DateFields("Gepland", "Deadline"), TaskDates.sourceFields(notion, dates))
        assertEquals(DateFields("Gemaakt", "Deadline"), TaskDates.sourceFields(notion.copy(planning = "Gemaakt"), dates))
        // The deadline is never the planning property.
        assertEquals(DateFields("Gepland", null), TaskDates.sourceFields(notion.copy(deadline = "Gepland"), listOf("Gepland")))
    }

    @Test
    fun `a deadline-only task takes its plan from the plans document, under the dashed page id`() {
        val plans = mapOf("01234567-89ab-cdef-0123-456789abcdef" to PlanValues("2026-12-04T09:00:00.000Z", "2026-12-04T10:00:00.000Z"))
        val t = TaskDates.withModel(task(deadline = "2026-12-10"), DateModel(TaskDates.PLANNER, false), plans)
        assertEquals("2026-12-04T09:00:00.000Z", t.ps)
        assertEquals("2026-12-10", t.deadline)
        assertEquals(TaskDates.PLANNER, t.planIn)
        // An older plan stored under the id without dashes is still found.
        val old = mapOf("0123456789abcdef0123456789abcdef" to PlanValues("2026-12-05", "2026-12-05"))
        assertEquals("2026-12-05", TaskDates.withModel(task(), DateModel(TaskDates.PLANNER, false), old).ps)
        assertEquals("abc", TaskDates.planKey(task(id = "cu:abc", kind = SourceKind.CLICKUP)))
    }

    @Test
    fun `the service's date is the planning of a planning-only task, a moment gets an hour`() {
        val day = TaskDates.withModel(task(id = "gtasks:x", kind = SourceKind.GTASKS, deadline = "2026-12-10", deadlineFull = "2026-12-10"), DateModel(TaskDates.SERVICE, true), emptyMap())
        assertEquals("2026-12-10", day.ps)
        assertNull(day.pe)
        assertNull(day.deadline)
        assertTrue(day.calendarOnly)
        val moment = TaskDates.withModel(task(id = "cu:x", kind = SourceKind.CLICKUP, deadline = "2026-12-10", deadlineFull = "2026-12-10T08:00:00Z"), DateModel(TaskDates.SERVICE, true), emptyMap())
        val plan = Planning.planOf(moment, zone)!!
        assertEquals(Dates.HOUR, plan.end - plan.start)
    }

    @Test
    fun `calendar-only tasks stay out of the buckets`() {
        val a = task(id = "a")
        val b = task(id = "b").copy(calendarOnly = true)
        assertEquals(listOf("a"), TaskDates.bucketTasks(listOf(a, b)).map { it.id })
        assertEquals(false, TaskGrouping.inPanel(b, emptySet()))
    }

    @Test
    fun `a Google Tasks task keeps the time planned in Planner on Google's day`() {
        val plan = PlanValues("2026-12-10T14:30:00+01:00", "2026-12-10T16:00:00+01:00")
        assertEquals("2026-12-10T14:30:00+01:00" to "2026-12-10T16:00:00+01:00", TaskDates.withPlannerTime("2026-12-10", plan, zone))
        // Moved to another day in Google: the time comes along.
        assertEquals("2026-12-12T14:30:00+01:00" to "2026-12-12T16:00:00+01:00", TaskDates.withPlannerTime("2026-12-12", plan, zone))
        // No plan, or a whole-day plan: a whole day.
        assertEquals("2026-12-12" to null, TaskDates.withPlannerTime("2026-12-12", null, zone))
        assertEquals("2026-12-12" to null, TaskDates.withPlannerTime("2026-12-12", PlanValues("2026-12-10", null), zone))
        assertEquals(null to null, TaskDates.withPlannerTime(null, plan, zone))
    }
}
