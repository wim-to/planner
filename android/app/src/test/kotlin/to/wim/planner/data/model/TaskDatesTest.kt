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
    private val clickup = ClickUpSource("list", "1", "L")
    private val gtasks = GoogleTasksSource("l", "L")
    private val planner = DateModel(TaskDates.PLANNER, null, TaskDates.NOTION, "Deadline")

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
        val n = TaskDates.NOTION
        val sv = TaskDates.SERVICE
        val p = TaskDates.PLANNER
        val none = TaskDates.NONE
        assertEquals(DateModel(n, "Gepland", n, "Deadline"), TaskDates.model(notion, DateFields("Gepland", "Deadline")))
        assertEquals(DateModel(p, null, n, "Deadline"), TaskDates.model(notion, DateFields(null, "Deadline")))
        assertEquals(DateModel(n, "Gepland", none, null), TaskDates.model(notion, DateFields("Gepland", null)))
        // A database without date properties: both in Planner, so its tasks still show.
        assertEquals(DateModel(p, null, p, null), TaskDates.model(notion))
        assertEquals(DateModel(p, null, sv, "due_date"), TaskDates.model(clickup))
        assertEquals(DateModel(sv, "due_date", none, null), TaskDates.model(clickup.copy(dateIs = TaskSource.PLANNING)))
        assertTrue(TaskDates.model(clickup.copy(dateIs = TaskSource.PLANNING)).calendarOnly)
        // Google's date is the planning; Google's own deadline sorts it into the buckets.
        assertEquals(DateModel(sv, "date", sv, "deadline"), TaskDates.model(gtasks.copy(dateIs = TaskSource.DEADLINE)))
        assertEquals(DateModel(sv, "date", sv, "deadline"), TaskDates.model(gtasks))
    }

    @Test
    fun `each choice is stored so that it reads back, also for a property called none`() {
        val none = TaskDates.NONE
        val p = TaskDates.PLANNER
        val f = TaskDates::fieldChoice
        val cases = listOf(
            Triple(notion, f("Gepland"), f("Deadline")), Triple(notion, p, f("none")), Triple(notion, none, f("Deadline")),
            Triple(notion, none, p), Triple(notion, p, p), Triple(notion, f("Gepland"), p), Triple(notion, f("Gepland"), none),
            Triple(clickup, f("start_date"), f("due_date")), Triple(clickup, f("due_date"), f("start_date")), Triple(clickup, f("due_date"), p),
            Triple(clickup, f("start_date"), none), Triple(clickup, none, f("due_date")), Triple(clickup, p, p),
            Triple(gtasks, f("date"), none), Triple(gtasks, p, f("date")), Triple(gtasks, none, f("deadline")),
        )
        for ((src, planning, deadline) in cases) {
            val settings = PlannerSettings(projects = listOf(Project(id = "p", name = "P", color = "#3949AB", sources = listOf(TaskDates.withChoices(src, planning, deadline)))))
            val saved = SettingsCodec.decode(SettingsCodec.encode(settings)).projects.single().sources.single()
            val fields = (saved as? NotionSource)?.let { DateFields(it.planning, it.deadline) } ?: DateFields(null, null)
            assertEquals(DateChoices(planning, deadline), TaskDates.choices(saved, fields))
        }
    }

    @Test
    fun `an older version of the app that changes what ClickUp's date is wins`() {
        val src = TaskDates.withChoices(clickup, TaskDates.fieldChoice("start_date"), TaskDates.fieldChoice("due_date")) as ClickUpSource
        assertEquals(TaskSource.DEADLINE, src.dateIs)
        assertEquals(DateChoices(TaskDates.fieldChoice("due_date"), TaskDates.NONE), TaskDates.choices(src.copy(dateIs = TaskSource.PLANNING)))
        assertEquals(TaskSource.PLANNING, (TaskDates.withChoices(clickup, TaskDates.fieldChoice("due_date"), TaskDates.PLANNER) as ClickUpSource).dateIs)
    }

    @Test
    fun `settings that would show the tasks nowhere, or one field twice, read as something possible`() {
        val date = TaskDates.fieldChoice("date")
        fun read(plan: String, due: String) = TaskDates.choices(gtasks.copy(planFrom = plan, dueFrom = due))
        assertEquals(DateChoices(TaskDates.NONE, TaskDates.PLANNER), read("none", "none"))
        assertEquals(DateChoices(TaskDates.PLANNER, TaskDates.PLANNER), read("planner", "none"))
        assertEquals(DateChoices(date, TaskDates.NONE), read("date", "date"))
        assertEquals(DateChoices(date, TaskDates.fieldChoice("deadline")), read("x", "x"))
    }

    @Test
    fun `picking a field the other one uses swaps the two, so Google's deadline can be the planning`() {
        val date = TaskDates.fieldChoice("date")
        val deadline = TaskDates.fieldChoice("deadline")
        val google = DateChoices(date, deadline)
        assertEquals(DateChoices(deadline, date), TaskDates.pickPlanning(google, deadline))
        assertEquals(DateChoices(deadline, date), TaskDates.pickDeadline(google, date))
        assertEquals(DateChoices(date, TaskDates.PLANNER), TaskDates.pickDeadline(google, TaskDates.PLANNER))
        assertEquals(DateChoices(TaskDates.NONE, TaskDates.PLANNER), TaskDates.pickPlanning(DateChoices(TaskDates.PLANNER, TaskDates.PLANNER), TaskDates.NONE))
        val src = TaskDates.withChoices(gtasks, TaskDates.pickPlanning(google, deadline)) as GoogleTasksSource
        assertEquals(listOf("deadline", "date"), listOf(src.planFrom, src.dueFrom))
        val t = TaskDates.withModel(task(id = "g:x", kind = SourceKind.GTASKS, deadline = "2026-12-10").copy(gDeadline = "2026-12-12"), TaskDates.model(src), PlanningDoc())
        assertEquals(listOf("2026-12-12", null, "2026-12-10"), listOf(t.ps, t.pe, t.deadline))
    }

    @Test
    fun `the drop-downs grey what would leave the tasks nowhere`() {
        val none = TaskDates.NONE
        val p = TaskDates.PLANNER
        val start = TaskDates.fieldChoice("start_date")
        val due = TaskDates.fieldChoice("due_date")
        fun grey(planning: String, deadline: String) =
            TaskDates.options(clickup, DateChoices(planning, deadline)).let { o -> listOf(o.planning, o.deadline).map { l -> l.filter { !it.enabled }.map { it.value } } }
        assertEquals(listOf(none, p, start, due), TaskDates.options(clickup, DateChoices(p, due)).planning.map { it.value })
        assertEquals(listOf(emptyList(), listOf(none)), grey(p, due))
        assertEquals(listOf(emptyList<String>(), emptyList()), grey(start, due))
        assertEquals(listOf(listOf(none, p), emptyList()), grey(due, none))
        // A chosen property the database lost stays in the list.
        assertEquals(listOf(none, p, TaskDates.fieldChoice("Weg"), TaskDates.fieldChoice("Plan")), TaskDates.options(notion, DateChoices(TaskDates.fieldChoice("Weg"), p), listOf("Plan")).planning.map { it.value })
    }

    @Test
    fun `dates Planner keeps come from its planning document, and none shows nowhere`() {
        val doc = PlanningDoc(plans = mapOf("x" to PlanValues("2026-12-04", null)), deadlines = mapOf("x" to "2026-12-09T17:00:00+01:00"))
        val cu = task(id = "cu:x", kind = SourceKind.CLICKUP, deadline = "2026-12-20", deadlineFull = "2026-12-20").copy(startDate = "2026-12-15T09:00:00+01:00")
        val own = TaskDates.withModel(cu, DateModel(TaskDates.PLANNER, null, TaskDates.PLANNER, null), doc)
        assertEquals(listOf("2026-12-04", "2026-12-09", "2026-12-09T17:00:00+01:00"), listOf(own.ps, own.deadline, own.deadlineFull))
        val service = TaskDates.withModel(cu, DateModel(TaskDates.SERVICE, "start_date", TaskDates.SERVICE, "due_date"), doc)
        assertEquals(listOf("2026-12-15T09:00:00+01:00", "2026-12-20"), listOf(service.ps, service.deadline))
        val gone = TaskDates.withModel(cu.copy(ps = "2026-12-01"), DateModel(TaskDates.NONE, null, TaskDates.SERVICE, "start_date"), doc)
        assertEquals(listOf(null, "2026-12-15"), listOf(gone.ps, gone.deadline))
        // Removed, kept again and gone with the task.
        assertEquals(emptyMap<String, String>(), TaskDates.withDeadline(doc, cu, null).deadlines)
        assertEquals(mapOf("x" to "2026-12-24"), TaskDates.withDeadline(doc, cu, "2026-12-24").deadlines)
        assertEquals(emptyMap<String, String>(), TaskDates.withoutTask(doc, cu).deadlines)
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
        val t = TaskDates.withModel(task(deadline = "2026-12-10"), planner, PlanningDoc(plans))
        assertEquals("2026-12-04T09:00:00.000Z", t.ps)
        assertEquals("2026-12-10", t.deadline)
        assertEquals(TaskDates.PLANNER, t.planIn)
        // An older plan stored under the id without dashes is still found.
        val old = mapOf("0123456789abcdef0123456789abcdef" to PlanValues("2026-12-05", "2026-12-05"))
        assertEquals("2026-12-05", TaskDates.withModel(task(), planner, PlanningDoc(old)).ps)
        assertEquals("abc", TaskDates.planKey(task(id = "cu:abc", kind = SourceKind.CLICKUP)))
    }

    @Test
    fun `the service's date is the planning of a planning-only task, a moment gets an hour`() {
        val day = TaskDates.withModel(task(id = "gtasks:x", kind = SourceKind.GTASKS, deadline = "2026-12-10", deadlineFull = "2026-12-10"), DateModel(TaskDates.SERVICE, "date", TaskDates.NONE, null), PlanningDoc())
        assertEquals("2026-12-10", day.ps)
        assertNull(day.pe)
        assertNull(day.deadline)
        assertTrue(day.calendarOnly)
        val moment = TaskDates.withModel(task(id = "cu:x", kind = SourceKind.CLICKUP, deadline = "2026-12-10", deadlineFull = "2026-12-10T08:00:00Z"), DateModel(TaskDates.SERVICE, "due_date", TaskDates.NONE, null), PlanningDoc())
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
        val t = TaskDates.withModel(task(id = "gtasks:x", kind = SourceKind.GTASKS, deadline = "2026-12-10"), DateModel(TaskDates.SERVICE, "date", TaskDates.NONE, null), PlanningDoc(plans))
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
