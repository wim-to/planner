package to.wim.planner.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A widget is drawn by [to.wim.planner.widget.Widgets.draw], which keeps the first picture the
 * composition makes. That picture must already use this phone's own values (the widget's own
 * calendars and projects, Taken's filters): with an empty start it ignored a widget's new choice
 * until the app was opened (Wim, 2026-12-07). So every widget reads them first (`deviceNow`).
 */
class WidgetFirstFrameRuleTest {
    // Unit tests run in the app module's folder.
    private val widgets = File("src/main/kotlin/to/wim/planner/widget/Widgets.kt").readText()

    @Test
    fun `no widget starts from empty device values`() {
        assertTrue(
            "A widget collects app.device.values from an empty map; start from deviceNow(app) instead",
            !Regex("""device\.values\.collectAsState\(\s*emptyMap\(\)\s*\)""").containsMatchIn(widgets),
        )
    }

    @Test
    fun `every widget that reads device values reads them before it draws`() {
        val collects = Regex("""device\.values\.collectAsState\(start\)""").findAll(widgets).count()
        val reads = Regex("""val start = deviceNow\(app\)""").findAll(widgets).count()
        assertTrue("No widget reads this phone's values; the rule looks at the wrong file", collects > 0)
        assertEquals("Each widget that follows device values reads them first with deviceNow(app)", collects, reads)
    }

    @Test
    fun `a widget receiver leaves goAsync to Glance`() {
        // Glance's onDeleted takes it first: a second one is null, and finishing that crashed Planner (2026-12-30).
        assertFalse("Widgets.kt calls goAsync()", Regex("""=\s*goAsync\(\)""").containsMatchIn(widgets))
    }

    @Test
    fun `a widget is made on one thread at a time`() {
        // On several threads Glance now and then hands over an empty widget (2026-12-30).
        assertEquals("runComposition is called outside Widgets.compose", 1, Regex("""\.runComposition\(""").findAll(widgets).count())
        assertTrue(widgets.contains("withContext(drawing) { widget.runComposition("))
        assertTrue(widgets.contains("val drawing = Dispatchers.Default.limitedParallelism(1)"))
    }

    @Test
    fun `a layout that gets rows added is emptied first`() {
        // Android applies a widget's next version to the views that are there: the rows of before stay otherwise.
        val filled = Regex("""\.addView\((R\.id\.\w+)""").findAll(widgets).map { it.groupValues[1] }.toSet()
        assertTrue("No layout gets rows added; the rule looks at the wrong file", filled.isNotEmpty())
        filled.forEach { assertTrue("$it is filled without removeAllViews", widgets.contains("removeAllViews($it)")) }
    }
}
