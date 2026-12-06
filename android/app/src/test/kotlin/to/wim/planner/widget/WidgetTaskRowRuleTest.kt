package to.wim.planner.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every task row in a widget starts with the same mark, `TaskMark` (docs/ui-rules.md, "Lists and
 * rows"): the circle in the project's colour, whether or not the task can be ticked off. Only the
 * tap depends on that, never the look, and a colour bar is an event's, never a task's (Wim,
 * 2026-12-06: a task that couldn't be ticked off showed an event's bar, one that could a circle
 * that sat further in).
 */
class WidgetTaskRowRuleTest {
    private val file = File("src/main/kotlin/to/wim/planner/widget/Widgets.kt")
    private val src by lazy { file.readText() }

    /** The source of the composable [name], from its signature to the closing brace at column 0. */
    private fun body(name: String): String {
        val start = src.indexOf("fun $name(")
        assertTrue("$name not found in Widgets.kt", start >= 0)
        val end = src.indexOf("\n}\n", start)
        return src.substring(start, end)
    }

    /** The task branch of AgendaLine, up to the next kind. */
    private fun agendaTaskBranch(): String {
        val line = body("AgendaLine")
        val start = line.indexOf("WidgetLine.Kind.TASK ->")
        val end = line.indexOf("WidgetLine.Kind.ALL_DAY ->")
        assertTrue("AgendaLine's task branch not found", start in 0 until end)
        return line.substring(start, end)
    }

    @Test
    fun `the task mark looks the same for every task`() {
        assertTrue("Widgets.kt not found", file.isFile)
        val mark = body("TaskMark")
        assertEquals("TaskMark draws its circle once, for every task", 1, Regex("""Image\(""").findAll(mark).count())
        assertTrue(mark.contains("R.drawable.ic_w_circle"))
        assertFalse("TaskMark has no colour bar", isBar(mark))
        assertFalse("TaskMark never hides the circle", Regex("""if \(!?tick\) \{|else \{""").containsMatchIn(mark))
    }

    @Test
    fun `every widget task row starts with TaskMark`() {
        val row = body("TaskRow")
        assertTrue("TaskRow starts with TaskMark", row.contains("TaskMark("))
        assertFalse("TaskRow has no colour bar", isBar(row))
        val task = agendaTaskBranch()
        assertTrue("A task line starts with TaskMark", task.contains("TaskMark("))
        assertFalse("A task line has no colour bar", isBar(task))
        assertFalse("The old tick-or-bar mark is gone", src.contains("TickOrBar"))
    }

    @Test
    fun `the rule finds a colour bar`() {
        assertTrue(isBar("""Box(GlanceModifier.width(4.dp).height(14.dp).cornerRadius(2.dp).background(tint(a.color))) {}"""))
        assertFalse(isBar("""GlanceModifier.size(TASK_MARK),"""))
    }

    /** An event's colour bar: a 4dp wide box filled with a colour. */
    private fun isBar(code: String): Boolean = Regex("""width\(4\.dp\)[^\n]*background\(""").containsMatchIn(code)
}
