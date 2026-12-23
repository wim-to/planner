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
    fun `a deleted task leaves the planning document, its plan and its meeting link`() {
        val notion = task()
        val cu = task(id = "cu:86abc", kind = SourceKind.CLICKUP)
        val keep = PlanValues("2026-12-07", null)
        val doc = PlanningDoc(
            plans = mapOf("01234567-89ab-cdef-0123-456789abcdef" to keep, "0123456789abcdef0123456789abcdef" to keep, "86abc" to keep, "other" to keep),
            meetings = mapOf("notion:0123456789abcdef0123456789abcdef" to MeetingLink("c", "e"), "clickup:86abc" to MeetingLink("c", "e"), "gtasks:x" to MeetingLink("c", "e")),
        )
        val left = TaskDates.withoutTask(TaskDates.withoutTask(doc, notion), cu)
        assertEquals(setOf("other"), left.plans.keys)
        assertEquals(setOf("gtasks:x"), left.meetings.keys)
    }

    @Test
    fun `the date model of each kind of source`() {
        assertEquals(DateModel(TaskDates.NOTION, false), TaskDates.model(notion, DateFields("Gepland", "Deadline")))
        assertEquals(DateModel(TaskDates.PLANNER, false), TaskDates.model(notion, DateFields(null, "Deadline")))
        assertEquals(DateModel(TaskDates.NOTION, true), TaskDates.model(notion, DateFields("Gepland", null)))
        assertEquals(DateModel(TaskDates.PLANNER, false), TaskDates.model(ClickUpSource("list", "1", "L")))
        // Google's date is always the planning; Google's own deadline sorts it into the buckets.
        assertEquals(DateModel(TaskDates.SERVICE, false), TaskDates.model(GoogleTasksSource("l", "L", dateIs = TaskSource.DEADLINE)))
        assertEquals(DateModel(TaskDates.SERVICE, false), TaskDates.model(GoogleTasksSource("l", "L", dateIs = TaskSource.PLANNING)))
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
    fun `a Google Tasks task planned in Google shows Google's day, never a time of Planner's own`() {
        // Wim, 2026-12-04: what can't be written to the service is read-only; an old plan is ignored.
        val plans = mapOf("x" to PlanValues("2026-12-10T14:30:00+01:00", "2026-12-10T16:00:00+01:00"))
        val t = TaskDates.withModel(task(id = "gtasks:x", kind = SourceKind.GTASKS, deadline = "2026-12-10"), DateModel(TaskDates.SERVICE, true), plans)
        assertEquals("2026-12-10", t.ps)
        assertEquals(null, t.pe)
        assertEquals("2026-12-10", t.serviceDate)
    }

    @Test
    fun `a chosen date property the database lost is named, a guessed one is not`() {
        val src = NotionSource("db", "Taken", planning = "Plan", deadline = "Klaar", manual = true)
        assertEquals("Klaar", TaskDates.missingDateProp(src, listOf("Plan", "Due")))
        assertEquals(null, TaskDates.missingDateProp(src, listOf("Plan", "Klaar")))
        assertEquals(null, TaskDates.missingDateProp(src.copy(deadline = null), listOf("Plan")))
        assertEquals(null, TaskDates.missingDateProp(src.copy(manual = false), listOf("Due")))
    }
}
