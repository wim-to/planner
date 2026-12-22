package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A form can be open with typed text when something else opens another one: a reminder, a widget's "+"
 * or ▶, a task tapped in an event that lies over it. So MainScreen replaces an open event, task or time
 * entry only through `replacing` or `openTarget`, which ask "Wijzigingen weggooien?" first, or after
 * looking at `dirty` itself (audit 2026-12-22, rounds 16 and 20).
 */
class OpenFormRuleTest {
    private val main = File("src/main/kotlin/to/wim/planner/ui/MainScreen.kt")

    /** Another item put in an open form; null closes it, which is the form's own doing. */
    private val opens = Regex("""\b(eventTarget|taskOpen|entryOpen) = (?!null\b)""")

    @Test
    fun `a form with unsaved changes is never replaced without asking`() {
        assertTrue("MainScreen.kt not found", main.isFile)
        val offenders = offenders(main.readLines())
        assertTrue("Open it with replacing(...) or openTarget(...):\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the rule finds a form opened over another one`() {
        assertEquals(1, offenders(listOf("    val openTask = { t: Task -> taskPlan = false; taskOpen = t }")).size)
        assertEquals(1, offenders(listOf("vm.started.collect { e -> taskOpen = null; entryOpen = e }")).size)
        assertEquals(0, offenders(listOf("replacing(taskForm, false) {", "    taskPlan = false", "    taskOpen = t", "}")).size)
    }

    private fun offenders(lines: List<String>): List<String> = lines.withIndex().filter { (i, l) ->
        opens.containsMatchIn(l) && lines.subList(maxOf(0, i - 5), i + 1).none { "replacing(" in it || ".dirty" in it }
    }.map { (i, l) -> "${i + 1}: ${l.trim()}" }
}
