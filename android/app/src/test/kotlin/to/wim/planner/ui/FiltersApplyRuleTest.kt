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

    /**
     * The calendar filter's calendars live on this device ([to.wim.planner.ui.calendar.CalendarModel.calHidden]),
     * not in the settings: a `remember` that uses what the filter changes but is keyed only on the
     * settings kept the old picture until a refresh (Wim, 2026-12-07). Key it on `viewSettings`.
     */
    @Test
    fun `what the calendar remembers follows the calendar filter`() {
        val files = File(ui, "calendar").listFiles { f -> f.extension == "kt" }!!.toList() + File(ui, "MainScreen.kt")
        val stale = mutableListOf<String>()
        files.forEach { f ->
            val code = f.readText()
            Regex("""remember\(([^{]*)\)\s*\{""").findAll(code).forEach { m ->
                val keys = m.groupValues[1]
                val body = block(code, m.range.last)
                val usesFilter = Regex("""viewSettings|::visible\b|\.visible\(""").containsMatchIn(body)
                if (usesFilter && !Regex("""viewSettings|calHidden""").containsMatchIn(keys)) stale += "${f.name}: remember($keys)"
            }
        }
        assertTrue("Keyed without the calendar filter, so a filter change shows only after a refresh: $stale", stale.isEmpty())
    }

    /** The `{ ... }` block opening at [open], braces matched. */
    private fun block(code: String, open: Int): String {
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return code.substring(open, i + 1)
            }
        }
        return code.substring(open)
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
