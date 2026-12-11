package to.wim.planner.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * No screen hands out a reference to a function of its own (`onConfirm = ::save`). Such a
 * reference counts as equal to every earlier one, whatever values it holds, so Compose can keep the
 * first one: "Opslaan" then saved the form as it was when the screen opened, and taking the
 * planning off a task did nothing (issue #244). A lambda (`{ save() }`) is new when its values are.
 */
class LocalFunctionReferenceRuleTest {
    private val src = File("src/main/kotlin/to/wim/planner/ui")

    /** `::name` with nothing before the colons: a function of the screen itself, not `Type::name` or `it::name`. */
    private val bare = Regex("""(?<![\w.)\]>?])::[a-z]\w*""")

    @Test
    fun `no screen passes a bare function reference`() {
        assertTrue("source folder not found", src.isDirectory)
        val offenders = src.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            file.readLines().withIndex().filter { (_, l) -> !l.trim().startsWith("//") && !l.trim().startsWith("*") && bare.containsMatchIn(l) }
                .map { (i, l) -> "${file.relativeTo(src).invariantSeparatorsPath}:${i + 1}: ${l.trim()}" }.asSequence()
        }.toList()
        assertTrue("Use a lambda ({ save() }) instead of a function reference:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the rule finds a bare reference and leaves others alone`() {
        assertTrue(bare.containsMatchIn("        onConfirm = ::save,"))
        assertTrue(bare.containsMatchIn("LoadFailed(text, onRetry = ::load)"))
        assertFalse(bare.containsMatchIn("list.map(Facets::pageKey)"))
        assertFalse(bare.containsMatchIn("var schema by form::schema"))
        assertFalse(bare.containsMatchIn("Task::class"))
    }
}
