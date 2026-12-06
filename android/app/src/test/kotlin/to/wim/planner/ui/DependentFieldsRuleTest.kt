package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A field that belongs to the field above it sits inside the shared Nested (ui/components/Common.kt),
 * indented as on Windows and the website (Wim, 2026-12-06): a status field's running and done
 * values, an extra field's default value, the assignee of "Alleen mijn taken" and Toggl's client or
 * project. "Titel verplicht" is the time database's first setting.
 */
class DependentFieldsRuleTest {
    private val editor = File("src/main/kotlin/to/wim/planner/ui/settings/ProjectEditor.kt")

    private val dependent = listOf("R.string.time_running_option", "R.string.time_done_option", "ExtraDefault(d,", "R.string.source_assignee_prop", "R.string.toggl_client", "R.string.toggl_project")

    @Test
    fun `dependent fields are nested`() {
        val src = editor.readText()
        val blocks = nestedBlocks(src)
        val loose = dependent.filter { key ->
            val at = src.indexOf(key)
            at < 0 || blocks.none { at in it }
        }
        assertTrue("Wrap these in Nested { }: $loose", loose.isEmpty())
    }

    @Test
    fun `the rule sees a field outside Nested`() {
        val src = "Nested { field(R.string.time_running_option) }\nfield(R.string.time_done_option)"
        val blocks = nestedBlocks(src)
        assertTrue(blocks.any { src.indexOf("time_running_option") in it })
        assertTrue(blocks.none { src.indexOf("time_done_option") in it })
    }

    @Test
    fun `title required comes first`() {
        val src = editor.readText()
        val title = src.indexOf("R.string.time_description_required")
        assertTrue(title in 0 until src.indexOf("R.string.time_date_prop"))
    }

    /** The ranges of every `Nested { … }` call, matched by braces. */
    private fun nestedBlocks(src: String): List<IntRange> = Regex("""\bNested \{""").findAll(src).map { m ->
        var depth = 0
        var end = src.length - 1
        for (i in m.range.last until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) { end = i; break }
            }
        }
        m.range.first..end
    }.toList()
}
