package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Routine

class ScheduleRowsTest {
    private fun item(key: String, start: Long, allDay: Boolean = false) = AgendaItem(key, key, start, start + 60, allDay, null)
    private fun moment(id: String, time: String?) = CalMoment(id, "2026-12-28", Routine(name = id), time, "planned", null)

    private fun rows(items: List<AgendaItem>, moments: List<CalMoment>) =
        scheduleRows(items, moments) { m -> m.time?.substringBefore(':')?.toLong()?.times(60) }.map { if (it is AgendaItem) it.key else (it as CalMoment).id }

    @Test
    fun `whole-day routines come first, the others stand between the items by time`() {
        val items = listOf(item("holiday", 0, allDay = true), item("nine", 540), item("noon", 720))
        val moments = listOf(moment("whole day", null), moment("eight", "08:00"), moment("ten", "10:00"), moment("evening", "20:00"))
        assertEquals(listOf("whole day", "holiday", "eight", "nine", "ten", "noon", "evening"), rows(items, moments))
    }

    @Test
    fun `a routine at the same time comes after the item`() {
        assertEquals(listOf("nine", "routine"), rows(listOf(item("nine", 540)), listOf(moment("routine", "09:00"))))
        assertEquals(emptyList<String>(), rows(emptyList(), emptyList()))
    }
}
