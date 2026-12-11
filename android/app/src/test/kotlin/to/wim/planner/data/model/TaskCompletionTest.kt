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

    @Test
    fun `Notion ticks off with the first status of the Complete group`() {
        assertEquals("Klaar", TaskCompletion.notionDone(schema))
        assertNull(TaskCompletion.notionDone(schema.copy(props = listOf(PropDef("Status", "status", listOf(SelectOption("Te doen", group = "to_do")))))))
        assertNull(TaskCompletion.notionDone(null))
    }

    @Test
    fun `Notion ticks off with the done status even when On hold comes first in the Complete group`() {
        val held = schema.copy(
            props = listOf(
                PropDef(
                    "Status",
                    "status",
                    listOf(SelectOption("Niet gestart", "default", "to_do"), SelectOption("In uitvoering", "blue", "in_progress"), SelectOption("On hold", "gray", "complete"), SelectOption("Gereed", "green", "complete")),
                ),
            ),
        )
        assertEquals("Gereed", TaskCompletion.notionDone(held))
    }

    @Test
    fun `the done status is a done name, else green, else the first that is not on hold or cancelled`() {
        assertEquals("Done", TaskCompletion.pickDone(listOf(SelectOption("Geannuleerd"), SelectOption("Done"))))
        assertEquals("Shipped", TaskCompletion.pickDone(listOf(SelectOption("Archived", "gray"), SelectOption("Shipped", "green"))))
        assertEquals("Shipped", TaskCompletion.pickDone(listOf(SelectOption("Cancelled"), SelectOption("Paused"), SelectOption("Shipped"))))
        assertEquals("On hold", TaskCompletion.pickDone(listOf(SelectOption("On hold"), SelectOption("Wacht"))))
        assertEquals("Erledigt", TaskCompletion.pickDone(listOf(SelectOption("Erledigt"))))
        assertNull(TaskCompletion.pickDone(emptyList()))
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
