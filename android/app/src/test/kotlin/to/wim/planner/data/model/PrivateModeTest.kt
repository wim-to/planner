package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.repo.PlannerData

/** Private mode (Wim, 2026-12-15); Windows: privateMode.test.js. */
class PrivateModeTest {
    private val settings = SettingsCodec.decode(
        PlannerJson.parseToJsonElement(
            """{"projects":[{"id":"p1","name":"Huis","color":"#039BE5","private":true,"routineCats":["Medicatie"]},{"id":"p2","name":"Werk","color":"#039BE5"}],
               "cal":{"prive@x":{"on":true,"private":true},"werk@x":{"on":true}}}""",
        ).jsonObject,
    )

    @Test
    fun `private comes from the project or the calendar`() {
        assertTrue(PrivateMode.any(settings))
        assertEquals(setOf("p1"), PrivateMode.projects(settings))
        assertTrue(PrivateMode.event(CalEvent("prive@x", "e1", "Tandarts", start = 0, end = 1), settings))
        assertTrue(PrivateMode.event(CalEvent("werk@x", "e2", "Klus", start = 0, end = 1, projectId = "p1"), settings))
        assertFalse(PrivateMode.event(CalEvent("werk@x", "e3", "Overleg", start = 0, end = 1, projectId = "p2"), settings))
        assertTrue(PrivateMode.routine(Routine(id = "r", name = "Pil", category = "Medicatie"), settings))
        assertFalse(PrivateMode.routine(Routine(id = "r2", name = "Lopen", category = "Sport"), settings))
        assertFalse(PrivateMode.any(SettingsCodec.decode(PlannerJson.parseToJsonElement("{}").jsonObject)))
    }

    @Test
    fun `mask hides titles and details of private items only`() {
        val data = PlannerData(
            events = listOf(
                CalEvent("prive@x", "e1", "Tandarts", start = 0, end = 1, description = "Gaatje", location = "Gent"),
                CalEvent("werk@x", "e2", "Overleg", start = 0, end = 1),
            ),
            tasks = listOf(
                Task(id = "t1", kind = SourceKind.NOTION, url = "", projectId = "p1", sourceKey = "k", title = "Kast"),
                Task(id = "t2", kind = SourceKind.NOTION, url = "", projectId = "p2", sourceKey = "k", title = "Offerte"),
            ),
        )
        val m = PrivateMode.mask(data, settings, "Privé")
        assertEquals(listOf("Privé", "Overleg"), m.events.map { it.title })
        assertEquals("", m.events[0].description)
        assertEquals("", m.events[0].location)
        assertEquals(listOf("Privé", "Offerte"), m.tasks.map { it.title })
    }

    @Test
    fun `private is written only once set`() {
        val back = SettingsCodec.encode(settings).toString()
        assertEquals(2, Regex("\"private\":true").findAll(back).count())
        val off = settings.copy(projects = settings.projects.map { it.copy(private = false) })
        val back2 = SettingsCodec.encode(off).toString()
        // p1 had the key, so it stays as false; p2 never had it.
        assertEquals(1, Regex("\"private\":false").findAll(back2).count())
        assertEquals(1, Regex("\"private\":true").findAll(back2).count())
    }
}
