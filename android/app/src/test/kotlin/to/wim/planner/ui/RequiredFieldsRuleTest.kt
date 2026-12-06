package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.ui.components.requiredLabel
import java.io.File

/**
 * A required field is marked one way everywhere (Wim, 2026-12-06; Material 3): an asterisk after
 * its name, from the shared [requiredLabel] (ui/components/Common.kt), as Windows and the website
 * do with `<Field required>`. No form writes its own "*" or "… is verplicht" placeholder.
 */
class RequiredFieldsRuleTest {
    private val sources = File("src/main/kotlin/to/wim/planner/ui").walkTopDown()
        .filter { it.isFile && it.extension == "kt" && it.name != "Common.kt" }
        .toList()

    /** A hand-built mark: a string that ends in " *" or a "(required)"-style label. */
    private fun handMarks(src: String): List<String> =
        Regex(""""[^"\n]*\s\*"|_required_label|field_description_required|field_task_required""").findAll(src).map { it.value }.toList()

    @Test
    fun `no form marks a required field by hand`() {
        val found = sources.associate { it.name to handMarks(it.readText()) }.filterValues { it.isNotEmpty() }
        assertTrue("Use requiredLabel(): $found", found.isEmpty())
    }

    @Test
    fun `the rule sees a hand-built mark`() {
        assertEquals(1, handMarks("""val name = "${'$'}{d.name} *"""").size)
        assertEquals(0, handMarks("""val name = requiredLabel(d.name, d.required)""").size)
    }

    @Test
    fun `a required name ends in an asterisk`() {
        assertEquals("Beschrijving *", requiredLabel("Beschrijving"))
        assertEquals("Beschrijving", requiredLabel("Beschrijving", false))
    }
}
