package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Routine
import java.time.LocalDateTime
import java.time.ZoneId

/** A day in Maand: routine moments among the other items, as on the PC. */
class ChipOrderTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun at(h: Int) = LocalDateTime.of(2026, 12, 14, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun item(key: String, from: Int, allDay: Boolean = false) = AgendaItem(key, key, at(from), at(from + 1), allDay, null)
    private fun moment(id: String, time: String?) = CalMoment(id, "2026-12-14", Routine(id = "r", name = "r"), time, "planned", null)

    @Test
    fun `a moment stands at its time, one for the whole day after the other whole days`() {
        val items = listOf<Any>(item("late", 15), moment("noon", "12:00"), item("early", 9), moment("whole", null), item("day", 0, allDay = true))
        assertEquals(
            listOf("day", "whole", "early", "noon", "late"),
            items.sortedWith(chipOrder(zone)).map { (it as? AgendaItem)?.key ?: (it as CalMoment).id },
        )
    }
}
