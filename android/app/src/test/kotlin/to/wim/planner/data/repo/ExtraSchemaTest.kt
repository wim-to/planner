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

    private val kept = listOf("p1" to "Opdracht A")

    @Test
    fun `option lists load fresh, and offline the list that loaded last is used`() = runBlocking {
        assertEquals(listOf("p2" to "B"), PlannerRepository.optionsOrKept(kept) { listOf("p2" to "B") })
        assertEquals(kept, PlannerRepository.optionsOrKept(kept) { throw IOException("offline") })
        assertEquals(kept, PlannerRepository.optionsOrKept(kept) { throw to.wim.planner.data.api.ApiException(null, 0, "offline") })
    }

    @Test
    fun `a refusal or no list from before still fails`() = runBlocking {
        val refused = runCatching { PlannerRepository.optionsOrKept(kept) { throw to.wim.planner.data.api.ApiException(null, 403, "no access") } }
        assertEquals(403, (refused.exceptionOrNull() as to.wim.planner.data.api.ApiException).code)
        assertEquals(true, runCatching { PlannerRepository.optionsOrKept(null) { throw IOException("offline") } }.isFailure)
    }
}
