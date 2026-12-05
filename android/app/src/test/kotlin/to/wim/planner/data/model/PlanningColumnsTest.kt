package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlanningColumnsTest {
    private val today = LocalDate.parse("2026-12-05")

    private fun item(key: String, start: Long, allDay: Boolean = false) = AgendaItem(key, key, start, start + 60, allDay, null)

    @Test
    fun `today goes left, the coming days right`() {
        val days = listOf(
            today to listOf(item("a", 10)),
            today.plusDays(1) to listOf(item("b", 20)),
            today.plusDays(3) to listOf(item("c", 30)),
        )
        val split = PlanningColumns.split(days, today)
        assertEquals(listOf("a"), split.today.map { it.key })
        assertEquals(listOf(today.plusDays(1), today.plusDays(3)), split.later.map { it.first })
    }

    @Test
    fun `nothing left today leaves the left column empty`() {
        val split = PlanningColumns.split(listOf(today.plusDays(2) to listOf(item("b", 20))), today)
        assertTrue(split.today.isEmpty())
        assertEquals(1, split.later.size)
    }

    @Test
    fun `the now marker goes before the first timed item still to start`() {
        val items = listOf(item("allday", 0, allDay = true), item("running", 50), item("next", 200), item("later", 300))
        assertEquals(2, PlanningColumns.nowIndex(items, 100))
        assertEquals(4, PlanningColumns.nowIndex(items, 400))
        assertEquals(0, PlanningColumns.nowIndex(emptyList(), 100))
    }

    @Test
    fun `two columns from 260 dp wide`() {
        assertFalse(PlanningColumns.twoColumns(250f))
        assertTrue(PlanningColumns.twoColumns(260f))
    }
}
