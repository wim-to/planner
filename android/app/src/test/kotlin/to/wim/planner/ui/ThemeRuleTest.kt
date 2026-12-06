package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every window of the app uses the same colours: each PlannerTheme call passes the Dynamic color
 * setting as well as the theme (Wim, 2026-12-06: the widget's "Taak voltooien?" was grey while the
 * app follows the wallpaper).
 */
class ThemeRuleTest {
    private val src = File("src/main/kotlin")

    @Test
    fun `every PlannerTheme call passes dynamic color`() {
        assertTrue("source folder not found", src.isDirectory)
        val calls = src.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            file.readLines().withIndex().filter { (_, l) -> "PlannerTheme(" in l && "fun PlannerTheme(" !in l }
                .map { (i, l) -> "${file.name}:${i + 1}: ${l.trim()}" }
        }.toList()
        assertTrue("no PlannerTheme call found", calls.isNotEmpty())
        val offenders = calls.filterNot(::passesDynamic)
        assertTrue("Pass the Dynamic color setting to PlannerTheme:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the rule finds a call without dynamic color`() {
        assertTrue(!passesDynamic("            PlannerTheme(theme) {"))
        assertTrue(passesDynamic("            PlannerTheme(settings.theme, view.dynamicColor) {"))
    }

    private fun passesDynamic(line: String): Boolean =
        Regex("""PlannerTheme\([^,)]+,\s*[^)]*[dD]ynamic""").containsMatchIn(line)
}
