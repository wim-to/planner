package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import to.wim.planner.data.model.PlanningColumns.Line

class PlanningColumnsTest {
    private val today = LocalDate.parse("2026-12-05")

    private fun item(key: String, start: Long = 0, allDay: Boolean = false) = AgendaItem(key, key, start, start + 60, allDay, null)

    private fun keys(col: List<Line>) = col.map { if (it is Line.Item) it.item.key else "# ${it.day.dayOfMonth}" }

    // Heights at font scale 1: heading 18 on top of a column, 28 below; event 42.
    @Test
    fun `the list runs on from the left column into the right one`() {
        val days = listOf(
            today to listOf(item("a"), item("b")),
            today.plusDays(1) to listOf(item("c"), item("d")),
        )
        // 18 + 42 + 42 = 102 fits the first column; the next heading with c (28 + 42) does not.
        val cols = PlanningColumns.flow(days, 2, 110f)
        assertEquals(listOf("# 5", "a", "b"), keys(cols[0]))
        assertEquals(listOf("# 6", "c", "d"), keys(cols[1]))
    }

    @Test
    fun `a day that runs on into the next column continues without its heading again`() {
        val days = listOf(today to listOf(item("a"), item("b"), item("c"), item("d")), today.plusDays(1) to listOf(item("e")))
        val cols = PlanningColumns.flow(days, 2, 110f)
        assertEquals(listOf("# 5", "a", "b"), keys(cols[0]))
        // c and d (42 each) on top, then the next day's heading with e no longer fits.
        assertEquals(listOf("c", "d"), keys(cols[1]))
    }

    @Test
    fun `today has no heading under a title that is today's date`() {
        val days = listOf(today to listOf(item("a")), today.plusDays(1) to listOf(item("b")))
        val col = PlanningColumns.flow(days, 1, 500f, noHeading = today).single()
        assertEquals(listOf("a", "# 6", "b"), keys(col))
    }

    @Test
    fun `what does not fit is left out, nothing scrolls`() {
        val days = (0L until 5L).map { today.plusDays(it) to listOf(item("e$it")) }
        val cols = PlanningColumns.flow(days, 2, 70f)
        assertEquals(listOf("# 5", "e0"), keys(cols[0]))
        assertEquals(listOf("# 6", "e1"), keys(cols[1]))
    }

    @Test
    fun `one column when narrow, and tasks take less room than events`() {
        val task = AgendaItem("t", "t", 0, 60, false, null, task = Task(
            id = "t", kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "s", title = "t", statusGroup = "to_do", planProp = "Plan",
        ))
        val days = listOf(today to listOf(task, task, task))
        val cols = PlanningColumns.flow(days, 1, 18f + 22f * 3)
        assertEquals(1, cols.size)
        assertEquals(4, cols[0].size)
        assertTrue(PlanningColumns.height(Line.Item(today, task), false) < PlanningColumns.height(Line.Item(today, item("e")), false))
    }

    @Test
    fun `an event grows a line per task under it, and the ongoing one by its tonal block`() {
        val t = Task(id = "t", kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "s", title = "t")
        val plain = PlanningColumns.height(Line.Item(today, item("e")), false)
        val withTasks = PlanningColumns.height(Line.Item(today, item("e").copy(tasks = listOf(t, t))), false)
        assertEquals(plain + 34f, withTasks)
        val ongoing = PlanningColumns.height(Line.Item(today, item("e", start = 100)), false, now = 120)
        assertEquals(plain + 10f, ongoing)
    }

    @Test
    fun `larger text takes more room`() {
        assertTrue(PlanningColumns.height(Line.Heading(today), false, 1.3f) > PlanningColumns.height(Line.Heading(today), false))
    }

    @Test
    fun `the now marker goes before the first timed item still to start`() {
        val items = listOf(item("allday", 0, allDay = true), item("running", 50), item("next", 200), item("later", 300))
        assertEquals(2, PlanningColumns.nowIndex(items, 100))
        assertEquals(4, PlanningColumns.nowIndex(items, 400))
        assertEquals(0, PlanningColumns.nowIndex(emptyList(), 100))
    }

    @Test
    fun `due tasks take the room their play button or second line needs, and only what fits is shown`() {
        assertEquals(40f, PlanningColumns.dueHeight(play = false))
        assertEquals(44f, PlanningColumns.dueHeight(play = true))
        assertEquals(2, PlanningColumns.fitting(listOf(32f, 44f, 32f), 100f))
        assertEquals(3, PlanningColumns.fitting(listOf(32f, 44f, 24f), 100f))
        assertEquals(0, PlanningColumns.fitting(listOf(120f), 100f))
    }

    @Test
    fun `two columns from 260 dp wide`() {
        assertFalse(PlanningColumns.twoColumns(250f))
        assertTrue(PlanningColumns.twoColumns(260f))
    }
}
