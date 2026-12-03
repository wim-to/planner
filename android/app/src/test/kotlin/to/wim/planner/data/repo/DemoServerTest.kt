package to.wim.planner.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.PropDef
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Person
import to.wim.planner.data.model.SourceKind
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TaskProps
import to.wim.planner.data.model.o
import to.wim.planner.data.model.TimeEntry

class DemoServerTest {
    private fun ev(id: String, start: Long, end: Long) = CalEvent("c", id, id, start = start, end = end)

    private val server = DemoServer(
        PlannerData(
            events = listOf(ev("before", 0, 10), ev("across", 5, 25), ev("inside", 12, 18), ev("after", 30, 40)),
            entries = listOf(
                TimeEntry("old", "p", "", 2, 3),
                TimeEntry("now", "p", "", 15, 16),
                TimeEntry("running", "p", "", 1, null, running = true),
            ),
        ),
    )

    @Test
    fun aLoadGetsOnlyWhatLiesInItsWindowAndTheRunningTimer() {
        val (events, _, entries) = server.load(10, 20)
        assertEquals(listOf("across", "inside"), events.map { it.id })
        assertEquals(listOf("now", "running"), entries.map { it.id })
    }

    @Test
    fun theComingDaysForTheWidgets() {
        assertEquals(listOf("after"), server.ahead(30, 50).map { it.id })
    }

    @Test
    fun aNotionPageAsTheTaskDialogReadsIt() {
        val task = Task(
            "a1", SourceKind.NOTION, "u", "p", "notion:db", "Offerte", status = "Bezig",
            planProp = "Planning", deadlineProp = "Deadline", ps = "2026-12-03", deadline = "2026-12-05",
            people = listOf(Person("u1", "Wim")),
        )
        val schema = NotionSchema(
            "db", "Taken", "Naam", "Status", "status",
            listOf(PropDef("Status", "status"), PropDef("Planning", "date"), PropDef("Deadline", "date"), PropDef("Toegewezen", "people"), PropDef("Notitie", "rich_text")),
        )
        val props = server.page(task, schema).o("properties")
        assertEquals("Bezig", TaskProps.read("status", props.o("Status")))
        assertEquals("2026-12-05", TaskProps.read("date", props.o("Deadline")))
        assertEquals("2026-12-03", TaskProps.read("date", props.o("Planning")))
        assertEquals(listOf("u1"), TaskProps.read("people", props.o("Toegewezen")))
        assertEquals(null, props?.get("Notitie"))
        assertEquals(listOf(Person("u1", "Wim")), DemoServer(PlannerData(tasks = listOf(task, task))).people())
    }
}
