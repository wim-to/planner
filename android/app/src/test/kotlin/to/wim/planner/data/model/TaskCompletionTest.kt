package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.CuStatus
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.PropDef
import to.wim.planner.data.api.SelectOption

class TaskCompletionTest {
    private val schema = NotionSchema(
        id = "db",
        name = "Taken",
        titleProp = "Naam",
        statusProp = "Status",
        statusType = "status",
        props = listOf(
            PropDef(
                "Status",
                "status",
                listOf(SelectOption("Te doen", group = "to_do"), SelectOption("Bezig", group = "in_progress"), SelectOption("Klaar", "green", "complete"), SelectOption("Geannuleerd", group = "complete")),
            ),
        ),
    )

    private fun task(kind: SourceKind, status: String? = "Te doen", group: String = "to_do", listId: String? = "l1", gOnly: Boolean = false) =
        Task("t1", kind, "https://x", "p1", "notion:db", "Bellen", status = status, statusGroup = group, listId = listId, gOnly = gOnly)

    private val held = schema.copy(
        props = listOf(
            PropDef(
                "Status",
                "status",
                listOf(SelectOption("Niet gestart", "default", "to_do"), SelectOption("In uitvoering", "blue", "in_progress"), SelectOption("On hold", "gray", "complete"), SelectOption("Gereed", "green", "complete")),
            ),
        ),
    )

    @Test
    fun `Notion ticks off with the status chosen for the database, never a guess`() {
        assertEquals(listOf("On hold", "Gereed"), TaskCompletion.notionChoices(held))
        assertEquals("Gereed", TaskCompletion.notionDone(held, "Gereed"))
        // Several in the Complete group and none chosen: Planner asks.
        assertNull(TaskCompletion.notionDone(held, null))
        // A choice the database no longer has counts as none.
        assertNull(TaskCompletion.notionDone(held, "Klaar"))
        assertNull(TaskCompletion.notionDone(null, "Gereed"))
    }

    @Test
    fun `a Complete group with one status needs no choice`() {
        val one = schema.copy(props = listOf(PropDef("Status", "status", listOf(SelectOption("Te doen", group = "to_do"), SelectOption("Klaar", "green", "complete")))))
        assertEquals("Klaar", TaskCompletion.notionDone(one, null))
        assertNull(TaskCompletion.notionDone(schema.copy(props = listOf(PropDef("Status", "status", listOf(SelectOption("Te doen", group = "to_do"))))), null))
    }

    @Test
    fun `ticking off asks which status only while none is chosen`() {
        val t = task(SourceKind.NOTION)
        assertEquals(listOf("On hold", "Gereed"), TaskCompletion.askFor(t, held, NotionSource("db", "Taken")))
        assertEquals(emptyList<String>(), TaskCompletion.askFor(t, held, NotionSource("db", "Taken", doneStatus = "Gereed")))
        assertEquals(listOf("On hold", "Gereed"), TaskCompletion.askFor(t, held, NotionSource("db", "Taken", doneStatus = "Weg")))
        assertEquals(emptyList<String>(), TaskCompletion.askFor(task(SourceKind.CLICKUP), held, null))
        // Asking still lets it be ticked off.
        assertTrue(TaskCompletion.can(t, held))
    }

    @Test
    fun `ClickUp ticks off with the done status, else the closed one`() {
        val open = CuStatus("to do", "open")
        assertEquals("complete", TaskCompletion.clickUpDone(listOf(open, CuStatus("complete", "done"), CuStatus("closed", "closed")))?.name)
        assertEquals("closed", TaskCompletion.clickUpDone(listOf(open, CuStatus("closed", "closed")))?.name)
        assertNull(TaskCompletion.clickUpDone(listOf(open)))
    }

    @Test
    fun `only open tasks whose service can hold done get the tick`() {
        assertTrue(TaskCompletion.can(task(SourceKind.NOTION), schema))
        // No Complete status, or no status at all: read-only (spec, "Read-only where the service can't hold it").
        assertFalse(TaskCompletion.can(task(SourceKind.NOTION), schema.copy(statusProp = null)))
        assertFalse(TaskCompletion.can(task(SourceKind.NOTION), null))
        assertFalse(TaskCompletion.can(task(SourceKind.NOTION, "Klaar", "complete"), schema))
        assertTrue(TaskCompletion.can(task(SourceKind.CLICKUP), null))
        assertFalse(TaskCompletion.can(task(SourceKind.CLICKUP, group = "closed"), null))
        assertTrue(TaskCompletion.can(task(SourceKind.GTASKS), null))
        assertFalse(TaskCompletion.can(task(SourceKind.GTASKS, gOnly = true), null))
        assertFalse(TaskCompletion.can(task(SourceKind.GTASKS, listId = null), null))
    }

    @Test
    fun `Notion properties tick off and undo`() {
        val (fwd, back) = TaskCompletion.notionProps(schema, task(SourceKind.NOTION, "Bezig", "in_progress"), "Klaar")
        assertEquals("""{"Status":{"status":{"name":"Klaar"}}}""", fwd.toString())
        assertEquals("""{"Status":{"status":{"name":"Bezig"}}}""", back.toString())
    }
}
