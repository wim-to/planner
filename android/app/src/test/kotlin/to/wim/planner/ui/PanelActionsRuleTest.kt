package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every panel, sheet and full-screen form ends with the shared PanelActions (ui/components/Common.kt,
 * docs/ui-rules.md): screens pass PanelAction values, they never build Opslaan, Maken, Annuleren,
 * Wissen, Klaar, Verwijderen, Starten or Stoppen buttons themselves. A yes / no question (an
 * AlertDialog's own confirmButton and dismissButton) keeps Material's text buttons.
 */
class PanelActionsRuleTest {
    private val src = File("src/main/kotlin")

    private val button = Regex("""(?<![.\w])(Button|OutlinedButton|TextButton|FilledTonalButton|ElevatedButton)\(""")
    private val panelLabel = Regex("""R\.string\.(action_save|action_create|action_cancel|action_clear|action_done|action_delete|timer_discard|timer_start|timer_stop)\b""")

    /** Files whose buttons are no panel's: the Wanneer picker is a picker dialog, onboarding steps through pages. */
    private val allowed = setOf("ui/components/Common.kt", "ui/components/WhenPicker.kt", "ui/onboarding/Onboarding.kt")

    @Test
    fun `no screen builds its own panel buttons`() {
        assertTrue("source folder not found", src.isDirectory)
        val offenders = src.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            val path = file.relativeTo(src).invariantSeparatorsPath.substringAfter("to/wim/planner/")
            if (path in allowed) return@flatMap emptySequence()
            val lines = file.readLines()
            lines.indices.asSequence().filter { i -> button.containsMatchIn(lines[i]) }.mapNotNull { i ->
                val snippet = lines.subList(i, minOf(lines.size, i + 4)).joinToString("\n")
                when {
                    !panelLabel.containsMatchIn(snippet) -> null
                    inAlertDialog(lines, i) -> null
                    else -> "$path:${i + 1}: ${lines[i].trim()}"
                }
            }
        }.toList()
        assertTrue("Use PanelActions / PanelAction instead of own buttons:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the rule finds a hand-built button`() {
        val lines = listOf("    InputSheet(title = t, onDismiss = d) {", "        Button(onClick = save) { Text(stringResource(R.string.action_save)) }")
        assertTrue(button.containsMatchIn(lines[1]) && panelLabel.containsMatchIn(lines[1]) && !inAlertDialog(lines, 1))
    }

    /** A button on an AlertDialog's own confirmButton / dismissButton line, or inside an AlertDialog's call before the next function. */
    private fun inAlertDialog(lines: List<String>, at: Int): Boolean {
        if ("confirmButton =" in lines[at] || "dismissButton =" in lines[at]) return true
        for (j in at downTo maxOf(0, at - 15)) {
            val l = lines[j]
            if ("AlertDialog(" in l) return true
            if (Regex("""\bfun\s""").containsMatchIn(l) || "InputSheet(" in l || "FullScreenDialog(" in l) return false
        }
        return false
    }
}
