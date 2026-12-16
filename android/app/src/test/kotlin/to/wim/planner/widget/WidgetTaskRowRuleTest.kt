package to.wim.planner.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every task row in a widget starts with the same mark, `TaskMark` (docs/ui-rules.md, "Lists and
 * rows"): the app's tick circle in the task's colour, for every task, and a colour bar is an event's, never
 * a task's (Wim, 2026-12-06: a task that couldn't be ticked off showed an event's bar, one that
 * could a circle that sat further in). The circle does nothing of its own, and no widget control
 * smaller than Material's 48dp touch target reacts to a tap (Wim: "enkel als de knop groot genoeg
 * is moet het functioneel zijn").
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
        // The app's tick circle (Wim, 2026-12-16), drawn by TickMark: once, for every task.
        val mark = body("TaskMark")
        assertEquals("TaskMark draws its tick circle once, for every task", 1, Regex("""TickMark\(""").findAll(mark).count())
        assertFalse("TaskMark has no colour bar", isBar(mark))
        assertFalse("TaskMark never hides the circle", Regex("""if \(|else""").containsMatchIn(mark))
        assertFalse("TaskMark does nothing of its own: it is too small to tap", mark.contains("clickable("))
        val tick = body("TickMark")
        assertEquals("TickMark draws one picture", 1, Regex("""Image\(""").findAll(tick).count())
        assertTrue(tick.contains("TickBitmaps.of("))
        assertFalse("TickMark never hides the circle", Regex("""if \(|else""").containsMatchIn(tick))
        assertFalse("TickMark does nothing of its own: it is too small to tap", tick.contains("clickable("))
    }

    @Test
    fun `no widget button is smaller than the touch target`() {
        assertTrue(src.contains("val MIN_TAP = 48.dp"))
        val offenders = src.lines().withIndex().filter { (_, l) -> smallButton(l) }.map { (i, l) -> "Widgets.kt:${i + 1}: ${l.trim()}" }
        assertTrue("A widget button reacts only when it is at least MIN_TAP (48dp):\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `the rule finds a small button`() {
        assertTrue(smallButton("""GlanceModifier.size(40.dp).cornerRadius(20.dp).padding(8.dp).clickable(plus),"""))
        assertTrue(smallButton("""Box(GlanceModifier.width(8.dp).fillMaxHeight().clickable(Widgets.open(ctx, "tab:time"))) {"""))
        assertFalse(smallButton("""Box(GlanceModifier.size(MIN_TAP).clickable(plus), contentAlignment = Alignment.Center) {"""))
        assertFalse(smallButton("""Row(GlanceModifier.fillMaxWidth().height(17.dp).clickable(open), verticalAlignment = Alignment.CenterVertically) {"""))
    }

    /** A tappable box sized below 48dp in one direction (rows that fill the width are not buttons). */
    private fun smallButton(line: String): Boolean {
        if (".clickable(" !in line || "fillMaxWidth()" in line || "defaultWeight()" in line) return false
        val before = line.substringBefore(".clickable(")
        return Regex("""\.(size|width)\((\d+)\.dp\)""").findAll(before).any { it.groupValues[2].toInt() < 48 }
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
