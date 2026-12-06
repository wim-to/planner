package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every list of things linked to an item (a slot's tasks, an event's tasks) is the shared
 * LinkedSection (ui/components/Common.kt, docs/design.md "Linked lists"): its heading and its + row
 * come from there, never from an own SectionTitle or TextButton, and an empty list shows only the
 * + row, never a "Nog geen taken." line.
 */
class LinkedSectionRuleTest {
    private val src = File("src/main/kotlin")
    private val res = File("src/main/res")

    /** The headings and add labels of the linked lists. */
    private val linked = Regex("""R\.string\.(meeting_tasks|slot_tasks|meeting_link_task|slot_add_task)\b""")

    @Test
    fun `linked lists use LinkedSection`() {
        assertTrue("source folder not found", src.isDirectory)
        val offenders = src.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            val path = file.relativeTo(src).invariantSeparatorsPath.substringAfter("to/wim/planner/")
            file.readLines().withIndex().filter { (_, l) -> offends(l) }.map { (i, l) -> "$path:${i + 1}: ${l.trim()}" }
        }.toList()
        assertTrue("Use LinkedSection for a linked list's heading and + row:\n" + offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `no empty-list sentence under a linked list`() {
        assertTrue("res folder not found", res.isDirectory)
        val left = res.walkTopDown().filter { it.isFile && it.name == "strings.xml" }.flatMap { f ->
            f.readLines().filter { Regex("""name="(meeting|slot)_no_tasks""").containsMatchIn(it) }.map { "${f.parentFile.name}: ${it.trim()}" }
        }.toList()
        assertTrue("An empty linked list shows only its + row:\n" + left.joinToString("\n"), left.isEmpty())
    }

    @Test
    fun `the rule finds a hand-built heading or add button`() {
        assertTrue(offends("""    SectionTitle(stringResource(R.string.meeting_tasks), place = Place.PLANNER)"""))
        assertTrue(offends("""        Text(stringResource(R.string.slot_add_task))"""))
        assertTrue(!offends("""    LinkedSection(stringResource(R.string.slot_tasks), stringResource(R.string.slot_add_task), onAdd = onAdd) {"""))
    }

    /** A line that names a linked list's heading or add label anywhere but in a LinkedSection call or a picker's title. */
    private fun offends(line: String): Boolean =
        linked.containsMatchIn(line) && "LinkedSection(" !in line && "title =" !in line
}
