package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards "Filters apply at once" in docs/ui-rules.md: the filter sheets (Agenda, Taken, Tijd) keep
 * no draft of their own. Every chip, checkbox, toggle and day goes to the ViewModel the moment it
 * changes, so the calendar and the lists follow while the sheet is open; Klaar only closes it.
 */
class FiltersApplyRuleTest {
    // Unit tests run in the app module's folder.
    private val ui = File("src/main/kotlin/to/wim/planner/ui")

    /** PanelFilterSheet.kt whole, and MainScreen's CalendarFilterSheet up to the next declaration. */
    private fun sources(): Map<String, String> {
        val main = File(ui, "MainScreen.kt").readText()
        val start = main.indexOf("private fun CalendarFilterSheet(")
        assertTrue("CalendarFilterSheet not found in MainScreen.kt", start >= 0)
        val end = Regex("""\n(private )?fun |\n@Composable""").find(main, start + 1)?.range?.first ?: main.length
        return mapOf(
            "PanelFilterSheet.kt" to File(ui, "tasks/PanelFilterSheet.kt").readText(),
            "CalendarFilterSheet" to main.substring(start, end),
        )
    }

    @Test
    fun `filter sheets keep no draft of their own`() {
        val drafts = sources().filter { (_, code) -> Regex("""\bmutableStateOf\(|\bmutableStateListOf\(|\bmutableStateMapOf\(""").containsMatchIn(code) }.keys
        assertTrue("A filter sheet keeps a draft until Klaar; write each change at once (docs/ui-rules.md): $drafts", drafts.isEmpty())
    }

    @Test
    fun `Klaar in a filter sheet only closes it`() {
        sources().forEach { (name, code) ->
            if ("action_done" in code) {
                assertTrue("$name: Klaar is onClick = onDismiss, nothing else", Regex("""PanelAction\(stringResource\(R\.string\.action_done\), onClick = onDismiss\)""").containsMatchIn(code))
            }
        }
    }
}
