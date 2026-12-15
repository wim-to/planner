package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SourceColorsTest {
    private val notion = NotionSource(db = "db1", title = "Taken")
    private val gtasks = GoogleTasksSource(id = "l1", title = "Lijst")

    @Test
    fun `a source follows its project until it gets its own colour`() {
        val own = SourceColors.withColor(notion, "#33B679")
        val project = Project(id = "p", name = "P", color = "#039BE5", sources = listOf(own, gtasks))
        assertEquals("#33B679", SourceColors.taskColor(project, "notion:db1"))
        assertEquals("#039BE5", SourceColors.taskColor(project, "gtasks:l1"))
        assertEquals("#039BE5", SourceColors.taskColor(project, "unknown"))
        assertNull(SourceColors.taskColor(null, "notion:db1"))
    }

    @Test
    fun `clearing the colour removes the key and keeps other raw keys`() {
        val src = notion.copy(raw = JsonObject(mapOf("x" to JsonPrimitive(1), "color" to JsonPrimitive("#000000"))))
        val cleared = SourceColors.withColor(src, null)
        assertNull(SourceColors.color(cleared))
        assertFalse("color" in cleared.raw)
        assertEquals(JsonPrimitive(1), cleared.raw["x"])
        assertNull(SourceColors.color(SourceColors.withColor(src, "nope")))
    }

    @Test
    fun `the colour survives encode and decode`() {
        val project = Project(id = "p", name = "P", color = "#039BE5", sources = listOf(SourceColors.withColor(gtasks, "#F4511E")))
        val back = SettingsCodec.decode(SettingsCodec.encode(PlannerSettings(projects = listOf(project))))
        assertEquals("#F4511E", SourceColors.color(back.projects.single().sources.single()))
    }
}
