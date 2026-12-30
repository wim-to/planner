package to.wim.planner.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.WidgetLine

class WidgetBudgetTest {
    private val ten = { _: Int, _: String -> 10_000 }

    @Test
    fun `what fits stays whole`() {
        val days = listOf(listOf("a", "b"), listOf("c"))
        assertEquals(WidgetBudget.Cut(days, 0, 30_000 + 2 * WidgetBudget.HEAD), WidgetBudget.cut(days, 100_000, ten))
    }

    @Test
    fun `a list that is too heavy stops and counts the rest`() {
        val days = listOf(listOf("a", "b"), listOf("c", "d"), listOf("e"))
        val cut = WidgetBudget.cut(days, 35_000, ten)
        assertEquals(listOf(listOf("a", "b"), listOf("c")), cut.groups)
        assertEquals(2, cut.left)
        assertTrue(cut.weight <= 35_000)
    }

    @Test
    fun `no heading stays behind without a line`() {
        val cut = WidgetBudget.cut(listOf(listOf("a", "b"), listOf("c")), 25_000, ten)
        assertEquals(listOf(listOf("a", "b")), cut.groups)
        assertEquals(1, cut.left)
    }

    @Test
    fun `the first line always shows`() {
        assertEquals(listOf(listOf("a")), WidgetBudget.cut(listOf(listOf("a", "b")), 0, ten).groups)
        assertEquals(WidgetBudget.Cut(emptyList<List<String>>(), 0, 0), WidgetBudget.cut(emptyList(), 0, ten))
    }

    @Test
    fun `two full weeks stay under Android's limit however many sizes the launcher keeps`() {
        val item = AgendaItem(key = "k", title = "Overleg over het project", start = 0, end = 1, allDay = false, color = null)
        val days = List(14) { List(20) { item } }
        for (sizes in 1..4) {
            val cut = WidgetBudget.cut(days, WidgetBudget.perSize(sizes)) { _, a -> WidgetBudget.line(a, WidgetLine.Kind.EVENT) }
            assertTrue(cut.left > 0)
            assertTrue(cut.weight * sizes < WidgetBudget.TOTAL)
        }
    }

    @Test
    fun `a long title weighs more`() {
        fun weight(title: String) = WidgetBudget.line(AgendaItem(key = "k", title = title, start = 0, end = 1, allDay = false, color = null), WidgetLine.Kind.EVENT)
        assertEquals(2_000, weight("x".repeat(1_000)) - weight(""))
    }

    @Test
    fun `the tasks beside the agenda get what they need, at most half`() {
        assertEquals(90, WidgetBudget.agendaRoom(100, 10))
        assertEquals(50, WidgetBudget.agendaRoom(100, 400))
    }
}
