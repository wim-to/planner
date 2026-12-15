package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.api.NotionSchema
import java.io.IOException

/**
 * The timer forms read the extra fields from a fresh schema and, when Notion can't be reached, from
 * the one read last: otherwise a required field blocks Stop ("Velden nodig") while the form can't
 * show it (an AI tester was stuck there offline, 2026-12-10).
 */
class ExtraSchemaTest {
    private fun schema(name: String) = NotionSchema("db", name, "Naam", null, null, emptyList())

    @Test
    fun `a fresh schema wins over the one read last`() = runBlocking {
        assertEquals("nieuw", PlannerRepository.extraSchema(schema("oud")) { schema("nieuw") }?.name)
    }

    @Test
    fun `offline the schema read last is used`() = runBlocking {
        assertEquals("oud", PlannerRepository.extraSchema(schema("oud")) { throw IOException("offline") }?.name)
    }

    @Test
    fun `neither gives null, the form says the fields could not be loaded`() = runBlocking {
        assertNull(PlannerRepository.extraSchema(null) { throw IOException("offline") })
    }
}
